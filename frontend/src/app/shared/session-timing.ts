export type SessionTiming = 'IN_PROGRESS' | 'COMPLETED';

export function getSessionTiming(
  startsAt: string,
  durationMinutes: number,
  now = getTunisDateTimeNow(),
): SessionTiming | null {
  const start = startsAt.slice(0, 19);
  if (start > now) {
    return null;
  }

  const [date, time] = start.split('T');
  const [year, month, day] = date.split('-').map(Number);
  const [hour, minute, second] = time.split(':').map(Number);
  const end = new Date(Date.UTC(year, month - 1, day, hour, minute, second) +
    durationMinutes * 60_000).toISOString().slice(0, 19);

  return now < end ? 'IN_PROGRESS' : 'COMPLETED';
}

export function getTunisDateTimeNow(): string {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Africa/Tunis',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date());
  const part = (type: Intl.DateTimeFormatPartTypes) =>
    parts.find(item => item.type === type)?.value ?? '';
  return `${part('year')}-${part('month')}-${part('day')}T${part('hour')}:${part('minute')}:${part('second')}`;
}
