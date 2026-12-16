import { ReformerClientsComponent } from './pages/reformer-clients/reformer-clients.component';
import { CommonModule } from '@angular/common';
import { NgModule } from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { AdminRoutingModule } from './admin-routing.module';
import { AdminCoachesComponent } from './pages/coaches/admin-coaches.component';
import { AdminCoursesComponent } from './pages/courses/admin-courses.component';
import { AdminPlanningComponent } from './pages/planning/admin-planning.component';

@NgModule({
  declarations: [AdminCoursesComponent, AdminPlanningComponent, AdminCoachesComponent, ReformerClientsComponent],
  imports: [CommonModule, ReactiveFormsModule, AdminRoutingModule],
})
export class AdminModule {}
