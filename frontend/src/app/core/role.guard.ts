import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { Role } from './models';

export const roleGuard = (allowedRoles: Role[]): CanActivateFn => {
  return () => {
    const auth = inject(AuthService);
    const router = inject(Router);

    if (!auth.isAuthenticated()) {
      return router.createUrlTree(['/login']);
    }

    const currentRole = auth.userRole();
    if (currentRole && allowedRoles.includes(currentRole)) {
      return true;
    }

    return router.createUrlTree([auth.homeRouteForRole(currentRole)]);
  };
};

