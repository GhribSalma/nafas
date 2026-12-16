import { TestBed } from '@angular/core/testing';
import { HomePageComponent } from './features/public/pages/home/home-page.component';

describe('HomePageComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [HomePageComponent],
    }).compileComponents();
  });

  it('should render the Nafas home page', () => {
    const fixture = TestBed.createComponent(HomePageComponent);
    fixture.detectChanges();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('h1')?.textContent).toContain('Nafas Pilates by Azza');
  });
});
