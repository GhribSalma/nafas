import { ReformerClientsComponent } from './pages/reformer-clients/reformer-clients.component';
import { NgModule } from '@angular/core';
import { RouterModule, Routes } from '@angular/router';
import { AdminCoachesComponent } from './pages/coaches/admin-coaches.component';
import { AdminCoursesComponent } from './pages/courses/admin-courses.component';
import { AdminPlanningComponent } from './pages/planning/admin-planning.component';

const routes: Routes = [
  {path: '', pathMatch: 'full', redirectTo: 'planning'},
  {path: 'planning', component: AdminPlanningComponent},
  {path: 'cours', component: AdminCoursesComponent},
  {path: 'coachs', component: AdminCoachesComponent},
  {path: 'clientes', component: ReformerClientsComponent},
];

@NgModule({imports: [RouterModule.forChild(routes)], exports: [RouterModule]})
export class AdminRoutingModule {}
