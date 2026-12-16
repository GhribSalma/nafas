import { HttpClient } from '@angular/common/http';
import { Component, computed, DestroyRef, effect, ElementRef, inject, OnDestroy, OnInit, signal, viewChild, viewChildren } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';

type Kind = 'BOOKED' | 'FULL' | 'CANCELLED' | 'PLACE_FREED';

interface Notification {
  id: number;
  kind: Kind;
  sessionId: number;
  courseName: string;
  participantName: string;
  startsAt: string;
  remainingPlaces: number;
  firstWaitingName: string | null;
  read: boolean;
}

interface Feed {
  items: Notification[];
  unread: number;
}

const ENDPOINT = '/api/admin/notifications';

@Component({
  selector: 'app-admin-notifications',
  imports: [RouterLink],
  templateUrl: './admin-notifications.component.html',
  styleUrl: './admin-notifications.component.scss',
})
export class AdminNotificationsComponent implements OnInit, OnDestroy {
  private readonly http = inject(HttpClient);
  private readonly destroyRef = inject(DestroyRef);
  private readonly notificationList = viewChild<ElementRef<HTMLUListElement>>('notificationList');
  private readonly unreadRows = viewChildren<ElementRef<HTMLLIElement>>('unreadRow');
  private readonly pendingReads = new Set<number>();
  private socket?: WebSocket;
  private reconnectTimer?: ReturnType<typeof setTimeout>;
  private refreshTimer?: ReturnType<typeof setInterval>;
  private audio?: AudioContext;
  private loaded = false;
  private loading = false;
  private queued = false;
  private queuedLive = false;
  private destroyed = false;

  protected readonly feed = signal<Feed>({items: [], unread: 0});
  protected readonly unread = computed(() => this.feed().unread);
  protected readonly open = signal(false);
  protected readonly online = signal(false);
  protected readonly sound = signal(false);
  protected readonly error = signal('');
  protected readonly labels: Record<Kind, string> = {
    BOOKED: 'Nouvelle réservation',
    FULL: 'Séance complète',
    CANCELLED: 'Réservation annulée',
    PLACE_FREED: 'Place libérée · cliente à contacter',
  };

  constructor() {
    effect(onCleanup => {
      const list = this.notificationList()?.nativeElement;
      const rows = this.unreadRows();
      if (!list || !rows.length) return;

      const observer = new IntersectionObserver(entries => {
        for (const entry of entries) {
          if (entry.intersectionRatio < 0.6) continue;

          const row = entry.target as HTMLLIElement;
          observer.unobserve(row);
          this.markRead(Number(row.dataset['notificationId']));
        }
      }, {root: list, threshold: 0.6});
      rows.forEach(row => observer.observe(row.nativeElement));
      onCleanup(() => observer.disconnect());
    });
  }

  ngOnInit(): void {
    this.refresh();
    this.connect();
    this.refreshTimer = setInterval(() => this.refresh(), 45000);
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    clearTimeout(this.reconnectTimer);
    clearInterval(this.refreshTimer);
    this.socket?.close();
    void this.audio?.close().catch(() => {});
  }

  protected togglePanel(): void {
    this.open.update(open => !open);
    if (this.open()) this.refresh();
  }

  protected async toggleSound(): Promise<void> {
    if (this.sound()) {
      this.sound.set(false);
      return;
    }
    try {
      this.audio ??= new AudioContext();
      await this.audio.resume();
      this.sound.set(this.audio.state === 'running');
      this.play(1);
    } catch {
      this.error.set('Le navigateur n’a pas pu activer le son.');
    }
  }

  protected markRead(id: number): void {
    if (this.pendingReads.has(id) || !this.feed().items.some(item => item.id === id && !item.read)) return;

    this.pendingReads.add(id);
    this.http.put<void>(ENDPOINT + '/read', null, {params: {id}})
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          this.pendingReads.delete(id);
          this.refresh();
        },
        error: () => {
          this.pendingReads.delete(id);
          this.error.set('Impossible de marquer la notification comme lue.');
        },
      });
  }

  protected sessionDate(value: string): string {
    const date = new Date(value.replace(/Z$/, '') + 'Z');
    return new Intl.DateTimeFormat('fr-TN', {
      weekday: 'long', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', timeZone: 'UTC',
    }).format(date);
  }

  private connect(): void {
    if (this.destroyed) return;
    const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
    const socket = new WebSocket(protocol + '//' + location.host + ENDPOINT + '/socket');
    this.socket = socket;
    socket.onopen = () => {
      this.online.set(true);
      this.refresh();
    };
    socket.onmessage = event => {
      if (event.data === 'refresh') this.refresh(true);
    };
    socket.onclose = () => {
      this.online.set(false);
      if (!this.destroyed) this.reconnectTimer = setTimeout(() => this.connect(), 5000);
    };
  }

  private refresh(live = false): void {
    if (this.loading) {
      this.queued = true;
      this.queuedLive ||= live;
      return;
    }
    this.loading = true;
    this.http.get<Feed>(ENDPOINT).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        if (this.loaded && (live || this.queuedLive)) {
          const previous = new Set(this.feed().items.map(item => item.id));
          const arrivals = result.items.filter(item => !item.read && !previous.has(item.id));
          this.play(arrivals.length);
        }
        this.loaded = true;
        this.feed.set(result);
        this.error.set('');
        this.finishRefresh();
      },
      error: () => {
        this.error.set('Impossible de charger les notifications.');
        this.finishRefresh();
      },
    });
  }

  private finishRefresh(): void {
    this.loading = false;
    if (!this.queued) return;
    const live = this.queuedLive;
    this.queued = false;
    this.queuedLive = false;
    this.refresh(live);
  }

  private play(count: number): void {
    const audio = this.audio;
    if (!this.sound() || !audio || audio.state !== 'running') return;
    for (let index = 0; index < count; index++) {
      const start = audio.currentTime + index * 0.22;
      const tone = audio.createOscillator();
      const volume = audio.createGain();
      tone.frequency.value = 740;
      volume.gain.setValueAtTime(0.07, start);
      volume.gain.exponentialRampToValueAtTime(0.001, start + 0.16);
      tone.connect(volume).connect(audio.destination);
      tone.start(start);
      tone.stop(start + 0.17);
      tone.onended = () => {
        tone.disconnect();
        volume.disconnect();
      };
    }
  }
}
