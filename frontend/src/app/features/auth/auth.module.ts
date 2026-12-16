import { CommonModule } from '@angular/common';
import { NgModule } from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { AuthRoutingModule } from './auth-routing.module';
import { CredentialsComponent } from './pages/credentials/credentials.component';
import { AccountComponent } from './pages/account/account.component';

@NgModule({
  declarations: [CredentialsComponent, AccountComponent],
  imports: [CommonModule, ReactiveFormsModule, AuthRoutingModule],
})
export class AuthModule {}
