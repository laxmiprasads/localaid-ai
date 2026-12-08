import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';
import { API_BASE_URL } from './api-config';
import { AuthService } from './auth.service';

describe('AuthService', () => {
  let service: AuthService;
  let httpMock: HttpTestingController;
  let router: Router;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpMock.verify();
    localStorage.clear();
  });

  it('persists JWT and user profile on login and clears on logout', () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    service.login('admin@localaid.dev', 'Admin@1234').subscribe();

    const req = httpMock.expectOne(`${API_BASE_URL}/auth/login`);
    expect(req.request.method).toBe('POST');
    req.flush({
      token: 'jwt-abc',
      tokenType: 'Bearer',
      user: { id: 3, name: 'Alex Rivera', email: 'admin@localaid.dev', role: 'ADMIN' },
    });

    expect(service.isAuthenticated()).toBe(true);
    expect(service.userRole()).toBe('ADMIN');
    expect(localStorage.getItem('localaid_token')).toBe('jwt-abc');

    service.logout();
    expect(service.isAuthenticated()).toBe(false);
    expect(localStorage.getItem('localaid_token')).toBeNull();
    expect(navSpy).toHaveBeenCalledWith(['/login']);
  });
});
