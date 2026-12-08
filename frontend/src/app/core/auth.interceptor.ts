import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { API_BASE_URL } from './api-config';
import { AuthService } from './auth.service';

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const token = auth.token();
  const isBackendRequest = req.url.startsWith(API_BASE_URL);

  const authReq =
    token &&
    isBackendRequest &&
    !req.url.includes('/api/auth/login') &&
    !req.url.includes('/api/auth/register')
      ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } })
      : req;

  return next(authReq).pipe(
    catchError((err: HttpErrorResponse) => {
      if (
        err.status === 401 &&
        isBackendRequest &&
        auth.isAuthenticated() &&
        !req.url.includes('/api/auth/')
      ) {
        auth.logout();
      }
      return throwError(() => err);
    })
  );
};

