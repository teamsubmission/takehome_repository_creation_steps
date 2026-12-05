import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter, Router, UrlTree } from '@angular/router';
import { beforeEach, describe, expect, it } from 'vitest';
import { Role } from '../api/generated';
import { roleGuard } from './role.guard';

function signInAs(role: Role) {
  sessionStorage.setItem('claimflow.session', JSON.stringify({
    token: 't', expiresAt: Date.now() + 60_000, user: { id: 'u', name: 'Test', role, market: 'SG' },
  }));
}

describe('roleGuard', () => {
  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient()] });
  });

  it('lets a matching role into its area', () => {
    signInAs(Role.CLAIMANT);
    const result = TestBed.runInInjectionContext(() => roleGuard(Role.CLAIMANT)({} as never, [], {} as never));
    expect(result).toBe(true);
  });

  it('redirects other roles to their own home', () => {
    signInAs(Role.HANDLER);
    const result = TestBed.runInInjectionContext(() => roleGuard(Role.MANAGER)({} as never, [], {} as never));
    expect(TestBed.inject(Router).serializeUrl(result as UrlTree)).toBe('/staff');
  });

  it('sends anonymous users to login', () => {
    const result = TestBed.runInInjectionContext(() => roleGuard(Role.CLAIMANT)({} as never, [], {} as never));
    expect(TestBed.inject(Router).serializeUrl(result as UrlTree)).toBe('/login');
  });
});
