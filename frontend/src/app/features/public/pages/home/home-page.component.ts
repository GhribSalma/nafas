import { Component } from '@angular/core';

@Component({
  selector: 'app-home-page',
  standalone: false,
  templateUrl: './home-page.component.html',
  styleUrl: './home-page.component.scss'
})
export class HomePageComponent {
  protected readonly mapsUrl = 'https://www.google.com/maps/search/?api=1&query=Royaume+Fitness+Nabeul&query_place_id=ChIJe8uVvhuZAhMRYDAsy2qpM4E';
  protected readonly facebookUrl = 'https://www.facebook.com/574746955720315/';
}
