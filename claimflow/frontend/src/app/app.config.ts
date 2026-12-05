import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { routes } from './app.routes';
import { provideApi } from './api/generated';
import { authInterceptor, problemInterceptor } from './core/http.interceptors';

/**
 * App-wide setup (Angular's "providers"): routing, HTTP and the generated API client.
 *
 * Every HTTP call goes through two interceptors, in order (see core/http.interceptors.ts):
 *   authInterceptor    adds "Authorization: Bearer <token>" and an X-Correlation-Id
 *   problemInterceptor shows API errors as a toast message
 */
export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    provideHttpClient(withInterceptors([authInterceptor, problemInterceptor])),
    // Same-origin: the dev server proxy / nginx forwards /api to the backend.
    provideApi(''),
  ],
};
