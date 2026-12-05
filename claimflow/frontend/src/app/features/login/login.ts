import { Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { DevAuthService, DevUser, Role } from '../../api/generated';
import { AuthService } from '../../core/auth.service';

/** Local demo sign-in: pick a seeded user. Replaced by the IdP login page in a real deployment. */
@Component({
  selector: 'app-login',
  template: `
    <section class="login">
      <h1>Sign in as a demo user</h1>
      <p class="muted">Local profile only. In production this is the corporate identity provider.</p>
      @for (group of groups(); track group.role) {
        <h2>{{ group.title }}</h2>
        <div class="user-grid">
          @for (u of group.users; track u.id) {
            <button class="user-card" (click)="signIn(u)" [disabled]="busy()">
              <strong>{{ u.name }}</strong>
              <span class="muted">{{ u.description }}</span>
            </button>
          }
        </div>
      }
    </section>
  `,
})
export class Login {
  private readonly devAuth = inject(DevAuthService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly users = signal<DevUser[]>([]);
  protected readonly busy = signal(false);

  protected readonly groups = computed(() => [
    { role: Role.CLAIMANT, title: 'Claimants', users: this.users().filter((u) => u.role === Role.CLAIMANT) },
    { role: Role.HANDLER, title: 'Claims handlers', users: this.users().filter((u) => u.role === Role.HANDLER) },
    { role: Role.MANAGER, title: 'Claims managers', users: this.users().filter((u) => u.role === Role.MANAGER) },
  ]);

  constructor() {
    this.devAuth.listDevUsers().subscribe((users) => this.users.set(users));
  }

  protected signIn(user: DevUser): void {
    this.busy.set(true);
    this.auth.login(user.id).subscribe({
      next: () => this.router.navigateByUrl(this.auth.homeFor(user.role)),
      error: () => this.busy.set(false),
    });
  }
}
