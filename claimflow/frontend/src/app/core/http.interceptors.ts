import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';
import { ToastService } from './toast.service';

/**
 * Runs before EVERY request the app makes. It adds:
 *  - Authorization: Bearer <JWT>  so the backend knows who you are
 *  - X-Correlation-Id: <uuid>     a random id the backend writes into every log line for this request
 *                                 and returns in error responses. An error toast shows "(ref 1a2b3c4d)";
 *                                 search the backend logs for it to find exactly what happened.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const token = inject(AuthService).token();
  const headers: Record<string, string> = { 'X-Correlation-Id': crypto.randomUUID() };
  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }
  return next(req.clone({ setHeaders: headers }));
};

/**
 * Runs when a request FAILS. The backend always answers errors in the same JSON shape
 * ("problem details": title, detail, code, correlationId), so one handler can show them all:
 *  - 401 (token expired or missing): sign out and go back to the login page
 *  - anything else: show the server's `detail` text in a red toast, plus the short ref id
 *
 * Turns RFC 9457 problem details into a readable message. The server's `detail` is shown as-is: the
 * backend owns the wording of business-rule failures, the UI does not duplicate the rules.
 */
export const problemInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const toasts = inject(ToastService);
  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      if (error.status === 401 && !req.url.includes('/api/v1/dev/')) {
        toasts.error('Your session has expired. Please sign in again.');
        auth.logout();
      } else {
        const problem = error.error ?? {};
        const fieldErrors = Array.isArray(problem.errors)
          ? ' — ' + problem.errors.map((e: { field: string; message: string }) => `${e.field} ${e.message}`).join('; ')
          : '';
        const text = (problem.detail ?? problem.title ?? error.message) + fieldErrors;
        const ref = problem.correlationId ? ` (ref ${String(problem.correlationId).slice(0, 8)})` : '';
        toasts.error(error.status === 0 ? 'Cannot reach the server.' : text + ref);
      }
      return throwError(() => error);
    }),
  );
};
