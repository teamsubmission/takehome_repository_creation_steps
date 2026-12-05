import { Routes } from '@angular/router';
import { Role } from './api/generated';
import { homeRedirect, roleGuard } from './core/role.guard';

/**
 * The app's URLs. One app, three areas, one per role:
 *   /claimant  my claims, report a claim, answer questions       (CLAIMANT)
 *   /staff     claims queue, claim detail with action panels      (HANDLER and MANAGER)
 *   /manager   exposure and team workload dashboard               (MANAGER)
 *
 * `loadComponent` / `loadChildren` with import(): the code for an area is only downloaded the first
 * time someone opens it ("lazy loading"). `canMatch: [roleGuard(...)]` stops a user from even loading
 * another role's area. That is a convenience for the UI; the real security is on the server.
 */
export const routes: Routes = [
  { path: 'login', loadComponent: () => import('./features/login/login').then((m) => m.Login) },
  {
    path: 'claimant',
    canMatch: [roleGuard(Role.CLAIMANT)],
    loadChildren: () => import('./features/claimant/claimant.routes').then((m) => m.CLAIMANT_ROUTES),
  },
  {
    path: 'staff',
    canMatch: [roleGuard(Role.HANDLER, Role.MANAGER)],
    loadChildren: () => import('./features/staff/staff.routes').then((m) => m.STAFF_ROUTES),
  },
  {
    path: 'manager',
    canMatch: [roleGuard(Role.MANAGER)],
    loadComponent: () => import('./features/manager/dashboard').then((m) => m.ManagerDashboard),
  },
  { path: '**', canMatch: [homeRedirect], children: [] },
];
