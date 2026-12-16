import { Component, signal } from '@angular/core';

interface GalleryPhoto {
  src: string;
  alt: string;
  caption: string;
}

interface ClientReview {
  quote: string;
  author: string;
  source: string;
  initials: string;
}

@Component({
  selector: 'app-home-page',
  standalone: false,
  templateUrl: './home-page.component.html',
  styleUrl: './home-page.component.scss'
})
export class HomePageComponent {
  protected readonly galleryIndex = signal(0);
  protected readonly reviewIndex = signal(0);
  protected readonly galleryPhotos: readonly GalleryPhoto[] = [
    {
      src: '/images/nafas-studio-reformer.jpg',
      alt: 'Vue d’ensemble de la salle Reformer du studio Nafas Pilates.',
      caption: 'Vue de la salle Reformer'
    },
    {
      src: '/images/salle.png',
      alt: 'Les arches éclairées et les miroirs de la salle du studio.',
      caption: 'Les arches et les miroirs'
    },
    {
      src: '/images/studionafas.jpg',
      alt: 'Espace d’accueil du studio Nafas avec son logo au mur.',
      caption: 'L’accueil du studio'
    },
    {
      src: '/images/salle2png.png',
      alt: 'Vue d’ensemble de la salle et de ses appareils de Pilates.',
      caption: 'Vue de la salle et des appareils'
    }
  ];
  protected readonly clientReviews: readonly ClientReview[] = [
    {
      quote: 'Le studio est magnifique, bien équipé et la coach hyper attentionnée. Peu importe votre niveau, elle saura s’adapter à votre potentiel et vos objectifs.',
      author: 'Cliente du studio',
      source: 'Février 2026',
      initials: 'N'
    },
    {
      quote: 'Un studio propre et agréable, avec des cours qui donnent envie de revenir.',
      author: 'Sophia J.',
      source: 'Avis Google',
      initials: 'S'
    },
    {
      quote: 'Un bel espace, une équipe accueillante et une ambiance chaleureuse.',
      author: 'Myriam',
      source: 'Avis Google',
      initials: 'M'
    },
    {
      quote: 'Un studio bien entretenu, avec des séances adaptées à tous les niveaux.',
      author: 'Sandra',
      source: 'Avis Google',
      initials: 'S'
    }
  ];

  protected selectGalleryPhoto(index: number): void {
    if (Number.isInteger(index) && index >= 0 && index < this.galleryPhotos.length) {
      this.galleryIndex.set(index);
    }
  }

  protected previousGalleryPhoto(): void {
    this.galleryIndex.update((index) => (index - 1 + this.galleryPhotos.length) % this.galleryPhotos.length);
  }

  protected nextGalleryPhoto(): void {
    this.galleryIndex.update((index) => (index + 1) % this.galleryPhotos.length);
  }

  protected selectReview(index: number): void {
    if (Number.isInteger(index) && index >= 0 && index < this.clientReviews.length) {
      this.reviewIndex.set(index);
    }
  }

  protected previousReview(): void {
    this.reviewIndex.update((index) => (index - 1 + this.clientReviews.length) % this.clientReviews.length);
  }

  protected nextReview(): void {
    this.reviewIndex.update((index) => (index + 1) % this.clientReviews.length);
  }

  protected handleGalleryKeydown(event: KeyboardEvent): void {
    if (event.key === 'ArrowLeft') {
      event.preventDefault();
      this.previousGalleryPhoto();
    } else if (event.key === 'ArrowRight') {
      event.preventDefault();
      this.nextGalleryPhoto();
    }
  }

  protected handleReviewKeydown(event: KeyboardEvent): void {
    if (event.key === 'ArrowLeft') {
      event.preventDefault();
      this.previousReview();
    } else if (event.key === 'ArrowRight') {
      event.preventDefault();
      this.nextReview();
    }
  }
}
