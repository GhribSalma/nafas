import { inject, NgModule } from '@angular/core';
import { CanActivateFn, Router, RouterModule, Routes } from '@angular/router';
import { catchError, map, of, switchMap } from 'rxjs';
import { AuthService } from './auth.service';
import { CredentialsComponent } from './pages/credentials/credentials.component';
import { AccountComponent } from './pages/account/account.component';

const requireAccount: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return auth.refresh().pipe(
    map(profile => profile ? true : router.createUrlTree(['/connexion'])),
    catchError(() => of(router.createUrlTree(['/connexion']))),
  );
};

const requireAdmin: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return auth.refresh().pipe(
    switchMap(profile => {
      if (!profile) {
        return of(router.createUrlTree(['/connexion']));
      }
      if (profile.role !== 'ADMIN') {
        return of(router.createUrlTree(['/mon-compte']));
      }
      return auth.adminAccess().pipe(
        map(() => true),
        catchError(() => of(router.createUrlTree(['/mon-compte']))),
      );
    }),
    catchError(() => of(router.createUrlTree(['/connexion']))),
  );
};

const routes: Routes = [
  {path: 'connexion', component: CredentialsComponent},
  {path: 'inscription', component: CredentialsComponent, data: {register: true}},
  {path: 'mot-de-passe-oublie', component: CredentialsComponent, data: {forgot: true}},
  {path: 'reinitialiser-mot-de-passe', component: CredentialsComponent, data: {reset: true}},
  {path: 'mon-compte', component: AccountComponent, canActivate: [requireAccount]},
  {
    path: 'admin',
    canActivate: [requireAdmin],
    loadChildren: () => import('../admin/admin.module').then(module => module.AdminModule),
  },
];

@NgModule({imports: [RouterModule.forChild(routes)], exports: [RouterModule]})
export class AuthRoutingModule {}
