import { Routes } from '@angular/router';

export const STAFF_ROUTES: Routes = [
  { path: '', loadComponent: () => import('./queue').then((m) => m.ClaimsQueue) },
  { path: 'claims/:id', loadComponent: () => import('../claims/claim-detail').then((m) => m.ClaimDetailPage) },
];
