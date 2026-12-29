import { bootstrapApplication } from '@angular/platform-browser';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withHashLocation, Routes, CanActivateFn, Router } from '@angular/router';
import { inject } from '@angular/core';
import { App } from './app/app';
import { bearerHeader } from './app/api';
import { Auth, Page } from './app/auth';
import { Compte, Portefeuilles } from './app/client';
import { Paiements, Cartes } from './app/operations';
import { Admin, Fraude } from './app/back-office';

const autorise: CanActivateFn = route => {
  const session = inject(Auth);
  return session.canOpen(route.routeConfig!.path as Page) || inject(Router).parseUrl('/compte');
};
const routes: Routes = [
  { path: 'compte', component: Compte },
  ...Object.entries({ portefeuilles: Portefeuilles, paiements: Paiements, cartes: Cartes, admin: Admin, fraude: Fraude })
    .map(([path, component]) => ({ path, component, canActivate: [autorise] })),
  { path: '**', redirectTo: () => inject(Auth).home() },
];
const auth = new Auth();
auth.initialize().then(() => bootstrapApplication(App, {
  providers: [
    { provide: Auth, useValue: auth },
    provideRouter(routes, withHashLocation()),
    provideHttpClient(withInterceptors([bearerHeader])),
  ],
})).catch(error => {
  console.error(error);
  document.querySelector('app-root')!.textContent = 'Connexion à Keycloak indisponible. Vérifiez que le service fonctionne, puis rechargez la page.';
});
