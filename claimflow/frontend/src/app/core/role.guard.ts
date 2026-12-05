import { inject } from '@angular/core';
import { CanMatchFn, Router } from '@angular/router';
import { Role } from '../api/generated';
import { AuthService } from './auth.service';

/**
 * Usage in app.routes.ts: `canMatch: [roleGuard(Role.MANAGER)]`.
 * If the user's role is allowed, the route matches; otherwise they are redirected to their own home page.
 *
 * Route-level gate so each role's lazy bundle is only loaded for that role. This is UX, not security:
 * the API enforces every rule independently.
 */
export function roleGuard(...roles: Role[]): CanMatchFn {
  return () => {
    const auth = inject(AuthService);
    const role = auth.role();
    return role !== null && roles.includes(role) ? true : inject(Router).parseUrl(auth.homeFor(role));
  };
}

export const homeRedirect: CanMatchFn = () => {
  const auth = inject(AuthService);
  return inject(Router).parseUrl(auth.homeFor(auth.role()));
};
