import { bootstrapApplication } from '@angular/platform-browser';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withHashLocation, Routes, CanActivateFn, Router } from '@angular/router';
import { inject } from '@angular/core';
import { App } from './app/app';
import { Api, userHeader } from './app/api';
import { Compte, Portefeuilles } from './app/client';
import { Paiements, Cartes } from './app/operations';
import { Admin, Fraude } from './app/back-office';

const connecte: CanActivateFn = () => !!inject(Api).uid() || inject(Router).parseUrl('/compte');
const routes: Routes = [
  { path: 'compte', component: Compte },
  ...Object.entries({ portefeuilles: Portefeuilles, paiements: Paiements, cartes: Cartes, admin: Admin, fraude: Fraude })
    .map(([path, component]) => ({ path, component, canActivate: [connecte] })),
  { path: '**', redirectTo: 'portefeuilles' },
];
bootstrapApplication(App, {
  providers: [provideRouter(routes, withHashLocation()), provideHttpClient(withInterceptors([userHeader]))],
}).catch(console.error);
