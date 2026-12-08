import { Routes } from '@angular/router';
import { roleGuard } from './core/role.guard';
import { AdminDashboardComponent } from './features/admin/admin-dashboard.component';
import { LoginComponent } from './features/auth/login.component';
import { RegisterComponent } from './features/auth/register.component';
import { ProviderDashboardComponent } from './features/provider/provider-dashboard.component';
import { ResidentDashboardComponent } from './features/resident/resident-dashboard.component';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'login' },
  { path: 'login', component: LoginComponent },
  { path: 'register', component: RegisterComponent },
  {
    path: 'resident',
    component: ResidentDashboardComponent,
    canActivate: [roleGuard(['RESIDENT'])],
  },
  {
    path: 'provider',
    component: ProviderDashboardComponent,
    canActivate: [roleGuard(['PROVIDER'])],
  },
  {
    path: 'admin',
    component: AdminDashboardComponent,
    canActivate: [roleGuard(['ADMIN'])],
  },
  { path: '**', redirectTo: 'login' },
];
