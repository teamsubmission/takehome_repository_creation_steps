import { Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Role } from './api/generated';
import { AuthService } from './core/auth.service';
import { ToastService } from './core/toast.service';
import { LabelPipe } from './shared/format';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, LabelPipe],
  template: `
    <header class="topbar">
      <a class="brand" [routerLink]="home()"><span class="logo">◆</span> ClaimFlow</a>
      @if (auth.user(); as user) {
        <nav>
          @switch (user.role) {
            @case (Role.CLAIMANT) {
              <a routerLink="/claimant" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">My claims</a>
              <a routerLink="/claimant/report" routerLinkActive="active">Report an incident</a>
            }
            @case (Role.HANDLER) {
              <a routerLink="/staff" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">Claims queue</a>
            }
            @case (Role.MANAGER) {
              <a routerLink="/manager" routerLinkActive="active">Dashboard</a>
              <a routerLink="/staff" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">Claims queue</a>
            }
          }
        </nav>
        <div class="who">
          <span>{{ user.name }}</span>
          <span class="chip">{{ user.role | label }} · {{ user.market ?? 'APAC' }}</span>
          <button class="link" (click)="auth.logout()">Sign out</button>
        </div>
      }
    </header>
    <main class="page"><router-outlet /></main>
    <div class="toasts" aria-live="polite">
      @for (t of toasts.toasts(); track t.id) {
        <div class="toast" [class.error]="t.kind === 'error'" (click)="toasts.dismiss(t.id)">{{ t.text }}</div>
      }
    </div>
  `,
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly toasts = inject(ToastService);
  protected readonly Role = Role;
  protected readonly home = computed(() => this.auth.homeFor(this.auth.role()));
}
