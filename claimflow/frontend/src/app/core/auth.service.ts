import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, tap } from 'rxjs';
import { DevAuthService, DevUser, Role, TokenResponse } from '../api/generated';

interface Session {
  token: string;
  user: DevUser;
  expiresAt: number;
}

const STORAGE_KEY = 'claimflow.session';

/**
 * Keeps track of who is signed in.
 *
 * Signals (`signal`, `computed`) are Angular's reactive values: anything in a template that reads
 * `auth.user()` re-renders automatically when the session changes. No manual subscriptions needed.
 *
 * The session (token + user) is saved in sessionStorage, so a page refresh keeps you signed in but
 * closing the tab signs you out. Expired tokens are discarded on load.
 *
 * Holds the signed-in user. Locally the token comes from the dev issuer; in production this would be
 * an OIDC client (Keycloak / Entra ID) and nothing else in the app would change: everything reads
 * `user()` / `token()`.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly devAuth = inject(DevAuthService);
  private readonly router = inject(Router);
  private readonly session = signal<Session | null>(this.restore());

  readonly user = computed(() => this.session()?.user ?? null);
  readonly token = computed(() => this.session()?.token ?? null);
  readonly role = computed(() => this.session()?.user.role ?? null);
  readonly isRegional = computed(() => this.role() === Role.MANAGER && !this.session()?.user.market);

  /** Demo sign-in: asks the backend's dev endpoint for a JWT for the chosen seeded user. */
  login(userId: string): Observable<TokenResponse> {
    return this.devAuth.issueDevToken({ userId }).pipe(
      tap((t) => {
        const session = { token: t.accessToken, user: t.user, expiresAt: Date.now() + t.expiresIn * 1000 };
        sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
        this.session.set(session);
      }),
    );
  }

  logout(): void {
    sessionStorage.removeItem(STORAGE_KEY);
    this.session.set(null);
    this.router.navigateByUrl('/login');
  }

  /** Landing page per role, used after sign-in and when someone opens a page their role can't use. */
  homeFor(role: Role | null): string {
    switch (role) {
      case Role.CLAIMANT:
        return '/claimant';
      case Role.MANAGER:
        return '/manager';
      case Role.HANDLER:
        return '/staff';
      default:
        return '/login';
    }
  }

  private restore(): Session | null {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const session = JSON.parse(raw) as Session;
    return session.expiresAt > Date.now() ? session : null;
  }
}
