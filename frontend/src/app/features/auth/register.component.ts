import { CommonModule } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="auth-wrapper">
      <div class="card auth-card stack-md">
        <div>
          <h1 class="auth-title">Create LocalAid AI Account</h1>
          <p class="muted">Join as a Resident or Water Resource Provider</p>
        </div>

        @if (errorMessage()) {
          <div class="alert alert-error">{{ errorMessage() }}</div>
        }

        <form class="stack-sm" (ngSubmit)="submit()">
          <div class="form-field">
            <label for="name">Full Name / Organization</label>
            <input id="name" name="name" type="text" required [(ngModel)]="name" />
          </div>

          <div class="form-field">
            <label for="email">Email</label>
            <input id="email" name="email" type="email" required [(ngModel)]="email" />
          </div>

          <div class="form-field">
            <label for="phone">Phone (optional)</label>
            <input id="phone" name="phone" type="text" [(ngModel)]="phone" placeholder="+1-555-0100" />
          </div>

          <div class="form-field">
            <label for="role">Role</label>
            <select id="role" name="role" [(ngModel)]="role">
              <option value="RESIDENT">Resident (Report Disruptions)</option>
              <option value="PROVIDER">Resource Provider (Register Water Supply)</option>
            </select>
          </div>

          <div class="form-field">
            <label for="password">Password (min 8 chars)</label>
            <input id="password" name="password" type="password" required minlength="8" [(ngModel)]="password" />
          </div>

          <button class="btn btn-primary" type="submit" [disabled]="loading()">
            {{ loading() ? 'Creating account...' : 'Create Account' }}
          </button>
        </form>

        <p class="muted" style="margin: 0;">
          Already have an account? <a routerLink="/login">Sign in</a>
        </p>
      </div>
    </div>
  `,
  styles: [
    `
      .auth-wrapper {
        min-height: calc(100vh - 64px);
        display: flex;
        align-items: center;
        justify-content: center;
        padding: 1.5rem;
      }
      .auth-card {
        width: 100%;
        max-width: 440px;
      }
      .auth-title {
        margin: 0 0 0.25rem;
        font-size: 1.35rem;
      }
    `,
  ],
})
export class RegisterComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  name = '';
  email = '';
  phone = '';
  role: 'RESIDENT' | 'PROVIDER' = 'RESIDENT';
  password = '';

  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);

  submit(): void {
    this.errorMessage.set(null);
    this.loading.set(true);

    this.auth
      .register({
        name: this.name,
        email: this.email,
        password: this.password,
        role: this.role,
        phone: this.phone || undefined,
      })
      .subscribe({
        next: (res) => {
          this.loading.set(false);
          void this.router.navigate([this.auth.homeRouteForRole(res.user.role)]);
        },
        error: (err) => {
          this.loading.set(false);
          this.errorMessage.set(ApiService.extractError(err, 'Registration failed'));
        },
      });
  }
}

