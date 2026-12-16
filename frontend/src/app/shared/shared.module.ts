import { AdminNotificationsComponent } from '../features/admin/components/admin-notifications/admin-notifications.component';
import { CommonModule } from '@angular/common';
import { NgModule } from '@angular/core';
import { RouterModule } from '@angular/router';
import { FooterComponent } from './components/footer/footer.component';
import { NavbarComponent } from './components/navbar/navbar.component';

@NgModule({
  declarations: [FooterComponent, NavbarComponent],
  imports: [CommonModule, RouterModule, AdminNotificationsComponent],
  exports: [FooterComponent, NavbarComponent]
})
export class SharedModule {}
