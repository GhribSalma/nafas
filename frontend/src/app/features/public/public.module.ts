import { CommonModule } from '@angular/common';
import { NgModule } from '@angular/core';
import { HomePageComponent } from './pages/home/home-page.component';
import { PlanningPageComponent } from './pages/planning/planning-page.component';
import { PublicRoutingModule } from './public-routing.module';

@NgModule({
  declarations: [HomePageComponent, PlanningPageComponent],
  imports: [CommonModule, PublicRoutingModule]
})
export class PublicModule {}
