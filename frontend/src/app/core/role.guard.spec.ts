import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, provideRouter, RouterStateSnapshot, UrlTree } from '@angular/router';
import { AuthService } from './auth.service';
import { roleGuard } from './role.guard';

describe('roleGuard', () => {
  const dummyRoute = {} as ActivatedRouteSnapshot;
  const dummyState = {} as RouterStateSnapshot;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([])],
    });
  });

  afterEach(() => {
    localStorage.clear();
  });

  it('redirects unauthenticated users to /login', () => {
    TestBed.overrideProvider(AuthService, {
      useValue: {
        isAuthenticated: () => false,
        userRole: () => null,
        homeRouteForRole: () => '/login',
      },
    });

    const result = TestBed.runInInjectionContext(() => roleGuard(['ADMIN'])(dummyRoute, dummyState));
    expect(result instanceof UrlTree).toBe(true);
    expect((result as UrlTree).toString()).toBe('/login');
  });

  it('allows matching role and redirects mismatched role to its own dashboard', () => {
    TestBed.overrideProvider(AuthService, {
      useValue: {
        isAuthenticated: () => true,
        userRole: () => 'RESIDENT',
        homeRouteForRole: () => '/resident',
      },
    });

    const allowed = TestBed.runInInjectionContext(() => roleGuard(['RESIDENT'])(dummyRoute, dummyState));
    expect(allowed).toBe(true);

    const denied = TestBed.runInInjectionContext(() => roleGuard(['ADMIN'])(dummyRoute, dummyState));
    expect(denied instanceof UrlTree).toBe(true);
    expect((denied as UrlTree).toString()).toBe('/resident');
  });
});
