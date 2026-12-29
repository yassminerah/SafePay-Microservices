import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Api } from './api';
import { Auth } from './auth';
import { ActionDialog } from './action-dialog';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, ActionDialog],
  template: `
  <input type="checkbox" id="sp-nav-toggle" class="sp-nav-toggle" aria-label="Ouvrir ou fermer le menu">
  <div class="sp-shell">
    <aside class="sp-sidebar" aria-label="Navigation principale">
      <a class="sp-brand" [routerLink]="'/' + auth.home()">
        <span class="sp-brand-mark" aria-hidden="true">
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>
            <path d="m9 12 2 2 4-4"/>
          </svg>
        </span>
        <span class="sp-brand-text">
          <strong>SafePay</strong>
          <span>Banque numérique</span>
        </span>
      </a>

      <div class="sp-nav-label">Espace personnel</div>
      <nav class="sp-nav">
        @for (p of auth.pages(); track p) {
          <a class="sp-nav-link" [routerLink]="p" routerLinkActive="on">
            @switch (p) {
              @case ('compte') {
                <svg viewBox="0 0 24 24" fill="none" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="8" r="4"/><path d="M4 20c1.5-4 5-6 8-6s6.5 2 8 6"/></svg>
              }
              @case ('portefeuilles') {
                <svg viewBox="0 0 24 24" fill="none" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 7a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7z"/><path d="M16 12h2"/></svg>
              }
              @case ('paiements') {
                <svg viewBox="0 0 24 24" fill="none" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M7 17 17 7"/><path d="M8 7h9v9"/></svg>
              }
              @case ('cartes') {
                <svg viewBox="0 0 24 24" fill="none" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="2" y="5" width="20" height="14" rx="2"/><path d="M2 10h20"/></svg>
              }
              @case ('admin') {
                <svg viewBox="0 0 24 24" fill="none" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/></svg>
              }
              @default {
                <svg viewBox="0 0 24 24" fill="none" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>
              }
            }
            <span>{{ p[0].toUpperCase() + p.slice(1) }}</span>
          </a>
        }
      </nav>

      <div class="sp-sidebar-foot">
        <div class="sp-trust-row">
          <span class="sp-trust-dot" aria-hidden="true"></span>
          <span>Protection active</span>
        </div>
        <small>API Gateway centralisée · Surveillance antifraude en temps réel.</small>
      </div>
    </aside>

    <label for="sp-nav-toggle" class="sp-backdrop" aria-hidden="true"></label>

    <div class="sp-main-col">
      <header class="sp-topbar">
        <div class="sp-topbar-left">
          <label for="sp-nav-toggle" class="sp-menu-btn" aria-label="Menu">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><line x1="3" y1="6" x2="21" y2="6"/><line x1="3" y1="12" x2="21" y2="12"/><line x1="3" y1="18" x2="21" y2="18"/></svg>
          </label>
          <span class="sp-topbar-title">SafePay · Espace sécurisé</span>
        </div>
        <div class="sp-topbar-right">
          <span class="sp-status-chip">
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/></svg>
            Passerelle sécurisée
          </span>
          <a class="sp-profile-pill" routerLink="/compte">
            <span class="sp-avatar" aria-hidden="true">SP</span>
            <span>{{ auth.authenticated() ? 'Mon compte' : 'Connexion' }}</span>
          </a>
        </div>
      </header>

      <main class="sp-content">
        <router-outlet />
      </main>
      <sp-action-dialog />
    </div>
  </div>

  <div id="msg" role="status" aria-live="polite" [attr.data-type]="api.messageType()" title="Cliquer pour fermer" (click)="api.message.set('')">{{ api.message() }}</div>`,
})
export class App {
  api = inject(Api);
  auth = inject(Auth);
}
