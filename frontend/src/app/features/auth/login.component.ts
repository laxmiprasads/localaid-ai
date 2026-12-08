import { CommonModule } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="auth-wrapper">
      <div class="card auth-card stack-md">
        <div>
          <h1 class="auth-title">Sign in to LocalAid AI</h1>
          <p class="muted">Water Supply Disruption &amp; Resource Coordination Platform</p>
        </div>

        @if (errorMessage()) {
          <div class="alert alert-error">{{ errorMessage() }}</div>
        }

        <form class="stack-sm" (ngSubmit)="submit()">
          <div class="form-field">
            <label for="email">Email</label>
            <input id="email" name="email" type="email" required [(ngModel)]="email" placeholder="you@example.com" />
          </div>

          <div class="form-field">
            <label for="password">Password</label>
            <input id="password" name="password" type="password" required [(ngModel)]="password" />
          </div>

          <button class="btn btn-primary" type="submit" [disabled]="loading()">
            {{ loading() ? 'Signing in...' : 'Sign In' }}
          </button>
        </form>

        <div class="demo-box">
          <div class="muted" style="font-weight: 600; margin-bottom: 0.45rem;">Quick-fill Demo Accounts</div>
          <div class="demo-actions">
            <button type="button" class="btn btn-secondary btn-sm" (click)="fillDemo('resident@localaid.dev', 'Resident@123')">
              Resident
            </button>
            <button type="button" class="btn btn-secondary btn-sm" (click)="fillDemo('provider@localaid.dev', 'Provider@123')">
              Resource Provider
            </button>
            <button type="button" class="btn btn-secondary btn-sm" (click)="fillDemo('admin@localaid.dev', 'Admin@1234')">
              Administrator
            </button>
          </div>
        </div>

        <p class="muted" style="margin: 0;">
          Need an account? <a routerLink="/register">Register as Resident or Provider</a>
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
        max-width: 420px;
      }
      .auth-title {
        margin: 0 0 0.25rem;
        font-size: 1.35rem;
      }
      .demo-box {
        padding-top: 0.75rem;
        border-top: 1px solid var(--border-color);
      }
      .demo-actions {
        display: flex;
        gap: 0.5rem;
        flex-wrap: wrap;
      }
    `,
  ],
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  email = '';
  password = '';
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);

  fillDemo(email: string, password: string): void {
    this.email = email;
    this.password = password;
    this.errorMessage.set(null);
  }

  submit(): void {
    this.errorMessage.set(null);
    this.loading.set(true);

    this.auth.login(this.email, this.password).subscribe({
      next: (res) => {
        this.loading.set(false);
        void this.router.navigate([this.auth.homeRouteForRole(res.user.role)]);
      },
      error: (err) => {
        this.loading.set(false);
        this.errorMessage.set(ApiService.extractError(err, 'Invalid credentials'));
      },
    });
  }
}

