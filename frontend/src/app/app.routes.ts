import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { roleGuard } from './core/guards/role.guard';
import { AdminConfigComponent } from './features/admin/config/admin-config.component';
import { AdminDashboardComponent } from './features/admin/dashboard/admin-dashboard.component';
import { AdminMappaComponent } from './features/admin/mappa/admin-mappa.component';
import { AdminTecniciComponent } from './features/admin/tecnici/admin-tecnici.component';
import { AdminTicketsComponent } from './features/admin/tickets/admin-tickets.component';
import { AttivaAccountComponent } from './features/auth/attiva/attiva-account.component';
import { LoginComponent } from './features/auth/login/login.component';
import { RegisterComponent } from './features/auth/register/register.component';
import { DashboardComponent } from './features/dashboard/dashboard.component';
import { LandingComponent } from './features/landing/landing.component';
import { MapComponent } from './features/map/map.component';
import { TicketDetailComponent } from './features/tickets/ticket-detail/ticket-detail.component';
import { TicketListComponent } from './features/tickets/ticket-list/ticket-list.component';

export const routes: Routes = [
  { path: '', pathMatch: 'full', component: LandingComponent },
  { path: 'login', component: LoginComponent },
  { path: 'register', component: RegisterComponent },
  { path: 'attiva', component: AttivaAccountComponent },
  {
    path: 'map',
    component: MapComponent,
    canActivate: [authGuard, roleGuard],
    data: { ruoli: ['STUDENTE', 'DOCENTE', 'TECNICO', 'ADMIN'] },
  },
  {
    path: 'dashboard',
    component: DashboardComponent,
    canActivate: [authGuard, roleGuard],
    data: { ruoli: ['TECNICO'] },
  },
  {
    // Lazy loading: FullCalendar resta nel chunk del calendario, fuori dal bundle iniziale
    path: 'calendario',
    loadComponent: () => import('./features/calendario/calendario.component').then((m) => m.CalendarioComponent),
    canActivate: [authGuard, roleGuard],
    data: { ruoli: ['TECNICO'] },
  },
  {
    path: 'admin',
    canActivate: [authGuard, roleGuard],
    data: { ruoli: ['ADMIN'] },
    children: [
      { path: '', component: AdminDashboardComponent },
      { path: 'mappa', component: AdminMappaComponent },
      { path: 'tecnici', component: AdminTecniciComponent },
      { path: 'tickets', component: AdminTicketsComponent },
      { path: 'config', component: AdminConfigComponent },
    ],
  },
  {
    path: 'tickets',
    component: TicketListComponent,
    canActivate: [authGuard],
  },
  {
    path: 'tickets/:id',
    component: TicketDetailComponent,
    canActivate: [authGuard],
  },
  { path: '**', redirectTo: '/login' },
];
