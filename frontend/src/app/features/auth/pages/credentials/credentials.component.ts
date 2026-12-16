import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize, Observable } from 'rxjs';
import { AuthService, Profile } from '../../auth.service';

@Component({
  standalone: false,
  templateUrl: './credentials.component.html',
  styleUrl: './credentials.component.scss',
})
export class CredentialsComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly builder = inject(FormBuilder).nonNullable;

  protected readonly register = this.route.snapshot.data['register'] === true;
  protected readonly forgot = this.route.snapshot.data['forgot'] === true;
  protected readonly resetting = this.route.snapshot.data['reset'] === true;
  protected readonly resetToken = new URLSearchParams(this.route.snapshot.fragment ?? '').get('token') ?? '';
  protected readonly validResetToken = /^[A-Za-z0-9_-]{43}$/.test(this.resetToken);
  protected readonly created = this.route.snapshot.queryParamMap.get('inscription') === 'ok';
  protected readonly returnTo = this.route.snapshot.queryParamMap.get('returnTo');
  protected readonly pending = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected readonly form = this.builder.group({
    phoneE164: [this.register ? '+216' : '', this.register ? [Validators.required, Validators.pattern(/^\+[1-9]\d{7,14}$/)] : []],
    prenom: ['', this.register ? [Validators.required, Validators.maxLength(50)] : []],
    username: ['', this.register ? [Validators.required, Validators.maxLength(50)] : []],
    email: ['', this.resetting ? [] : [Validators.required, Validators.email, Validators.maxLength(100)]],
    password: ['', this.forgot ? [] : this.register || this.resetting ?
      [Validators.required, Validators.minLength(8), Validators.maxLength(72)] : [Validators.required]],
    confirmPassword: ['', this.resetting ? [Validators.required, Validators.maxLength(72)] : []],
  });

  protected submit(): void {
    if (this.form.invalid || this.pending()) {
      return;
    }
    const details = this.form.getRawValue();
    if ((this.register || this.resetting) && new TextEncoder().encode(details.password).length > 72) {
      this.error.set('Le mot de passe est trop long.');
      return;
    }

    this.error.set('');
    this.success.set('');

    if (this.forgot) {
      this.pending.set(true);
      this.auth.requestPasswordReset(details.email).pipe(finalize(() => this.pending.set(false))).subscribe({
        next: () => this.success.set('Si un compte est associé à cette adresse, un lien de réinitialisation sera envoyé.'),
        error: () => this.error.set('La demande n’a pas pu être envoyée. Réessayez dans quelques instants.'),
      });
      return;
    }

    if (this.resetting) {
      if (!this.validResetToken) {
        this.error.set('Ce lien de réinitialisation est invalide ou expiré. Demandez-en un nouveau.');
        return;
      }
      if (details.password !== details.confirmPassword) {
        this.error.set('Les deux mots de passe ne correspondent pas.');
        return;
      }
      this.pending.set(true);
      this.auth.resetPassword(this.resetToken, details.password)
        .pipe(finalize(() => this.pending.set(false)))
        .subscribe({
          next: () => this.success.set('Votre mot de passe a été modifié. Vous pouvez maintenant vous connecter.'),
          error: (error: HttpErrorResponse) => {
            this.error.set(error.status === 400
              ? 'Ce lien de réinitialisation est invalide ou expiré. Demandez-en un nouveau.'
              : 'La modification du mot de passe a échoué. Réessayez.');
          },
        });
      return;
    }

    this.pending.set(true);
    const action: Observable<void | Profile | null> = this.register ? this.auth.register(details) : this.auth.login(details.email, details.password);
    action.pipe(finalize(() => this.pending.set(false))).subscribe({
      next: profile => {
        if (this.register) {
          void this.router.navigate(['/connexion'], {
            queryParams: {
              inscription: 'ok',
              ...(this.returnTo && isPlanningReturnUrl(this.returnTo) ? {returnTo: this.returnTo} : {}),
            },
          });
        } else if (profile) {
          const returnTo = this.route.snapshot.queryParamMap.get('returnTo');
          if (returnTo && isPlanningReturnUrl(returnTo)) {
            void this.router.navigateByUrl(returnTo);
          } else {
            void this.router.navigate([profile.role === 'ADMIN' ? '/admin' : '/mon-compte']);
          }
        } else {
          this.error.set('La session n’a pas été établie. Vérifiez les paramètres des cookies.');
        }
      },
      error: (error: HttpErrorResponse) => {
        const message = error.status === 401 ? 'Email ou mot de passe incorrect.' :
          error.status === 409 ? 'Un compte existe déjà avec cet email.' :
          error.status === 400 ? 'Vérifiez les informations saisies.' :
          'Le service est momentanément indisponible. Réessayez.';
        this.error.set(message);
      },
    });
  }
}

function isPlanningReturnUrl(value: string): boolean {
  return value === '/planning' || value.startsWith('/planning?') || value.startsWith('/planning#');
}
