import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { AuthService } from './core/auth.service';
import { routes } from './app.routes';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter(routes), provideHttpClient()],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('should render LocalAid AI header brand', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('.brand')?.textContent).toContain('LocalAid AI');
  });

  it('should map each role to its dedicated workspace route', () => {
    const auth = TestBed.inject(AuthService);
    expect(auth.homeRouteForRole('RESIDENT')).toBe('/resident');
    expect(auth.homeRouteForRole('PROVIDER')).toBe('/provider');
    expect(auth.homeRouteForRole('ADMIN')).toBe('/admin');
  });
});
