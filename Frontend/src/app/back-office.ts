import { Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Api } from './api';

@Component({
  template: `
  <div class="sp-page-head">
    <div>
      <h1>Administration des utilisateurs</h1>
      <p>Supervisez les comptes SafePay, ajustez les statuts d’accès et validez les dossiers KYC.</p>
    </div>
  </div>

  <div class="sp-grid">
    <section class="sp-card sp-col-12">
      <div class="sp-card-head">
        <div>
          <h2>Répertoire des utilisateurs</h2>
          <p class="sp-card-subtitle">La suspension d’un compte déclenche automatiquement le gel des portefeuilles et cartes.</p>
        </div>
        <span class="sp-badge">{{ users().length }} compte(s)</span>
      </div>

      <div class="sp-list">
        @for (u of users(); track u.id) {
          <div class="sp-row">
            <div class="sp-row-main">
              <span class="sp-row-icon" [class.is-alert]="u.accountStatus === 'SUSPENDED' || u.accountStatus === 'CLOSED'" aria-hidden="true">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="8" r="4"/><path d="M4 20c1.5-4 5-6 8-6s6.5 2 8 6"/></svg>
              </span>
              <div class="sp-row-info">
                <div class="sp-row-title">
                  <span>{{ u.firstName }} {{ u.lastName }}</span>
                  <span class="sp-badge"
                        [class.sp-badge-success]="u.accountStatus === 'ACTIVE'"
                        [class.sp-badge-danger]="u.accountStatus === 'SUSPENDED' || u.accountStatus === 'CLOSED'">
                    {{ u.accountStatus }}
                  </span>
                  <span class="sp-badge"
                        [class.sp-badge-success]="u.kycStatus === 'VERIFIED'"
                        [class.sp-badge-warn]="u.kycStatus === 'PENDING'"
                        [class.sp-badge-danger]="u.kycStatus === 'REJECTED'">
                    KYC {{ u.kycStatus }}
                  </span>
                </div>
                <div class="sp-row-sub">{{ u.email }}</div>
              </div>
            </div>

            <div class="sp-controls-group">
              <label class="sp-inline-label">
                <span>Statut du compte</span>
                <select #s (change)="changer(u.id, 'status', { status: s.value })">
                  @for (v of statuts; track v) {
                    <option [selected]="v === u.accountStatus">{{ v }}</option>
                  }
                </select>
              </label>
              <label class="sp-inline-label">
                <span>Statut KYC</span>
                <select #k (change)="changer(u.id, 'kyc', { kycStatus: k.value })">
                  @for (v of kyc; track v) {
                    <option [selected]="v === u.kycStatus">{{ v }}</option>
                  }
                </select>
              </label>
            </div>
          </div>
        } @empty {
          <div class="sp-empty">
            <strong>Aucun utilisateur chargé</strong>
            Vérifiez votre authentification administrateur et la disponibilité du service User.
          </div>
        }
      </div>
    </section>
  </div>`,
})
export class Admin {
  api = inject(Api);
  users = signal<any[]>([]);
  statuts = ['ACTIVE', 'SUSPENDED', 'CLOSED'];
  kyc = ['PENDING', 'VERIFIED', 'REJECTED'];
  constructor() { this.charger(); }
  charger() { this.api.run(this.api.get('admin/users'), u => this.users.set(u), this.api.message()); }
  changer(id: string, champ: string, body: object) { this.api.run(this.api.patch(`admin/users/${id}/${champ}`, body), () => this.charger(), 'Utilisateur mis à jour.'); }
}

@Component({
  imports: [DatePipe],
  template: `
  <div class="sp-page-head">
    <div>
      <h1>Centre de sécurité et fraude</h1>
      <p>Examinez les transactions signalées par le moteur antifraude et enregistrez vos décisions de revue.</p>
    </div>
  </div>

  <div class="sp-grid">
    <div class="sp-col-12 sp-alert-banner" role="region" aria-label="Zone de surveillance critique">
      <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" style="flex-shrink:0;margin-top:2px" aria-hidden="true">
        <path d="M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/>
        <line x1="12" y1="9" x2="12" y2="13"/>
        <line x1="12" y1="17" x2="12.01" y2="17"/>
      </svg>
      <div>
        <strong>Zone critique — Revue humaine obligatoire</strong>
        <p>Toute transaction jugée suspecte reste suspendue (aucun débit effectué) jusqu’à approbation ou rejet explicite de l’analyste fraude.</p>
      </div>
    </div>

    <section class="sp-card sp-col-12">
      <div class="sp-card-head">
        <div>
          <h2>Alertes de fraude</h2>
          <p class="sp-card-subtitle">Les décisions sont historisées et transmises au service de paiement.</p>
        </div>
        <span class="sp-badge sp-badge-danger">{{ alertes().length }} alerte(s)</span>
      </div>

      <div class="sp-list">
        @for (a of alertes(); track a.id) {
          <div class="sp-row">
            <div class="sp-row-main">
              <span class="sp-row-icon" [class.is-alert]="a.status !== 'RESOLVED'" [class.is-credit]="a.status === 'RESOLVED'" aria-hidden="true">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/></svg>
              </span>
              <div class="sp-row-info">
                <div class="sp-row-title">
                  <span>{{ a.alertType }}</span>
                  <span class="sp-badge"
                        [class.sp-badge-success]="a.status === 'RESOLVED' && a.decision === 'APPROVED'"
                        [class.sp-badge-danger]="a.status !== 'RESOLVED' || a.decision === 'REJECTED'">
                    {{ a.status }}
                  </span>
                  @if (a.decision) {
                    <span class="sp-badge" [class.sp-badge-success]="a.decision === 'APPROVED'" [class.sp-badge-danger]="a.decision === 'REJECTED'">{{ a.decision }}</span>
                  }
                </div>
                <div class="sp-row-sub sp-tabular">{{ a.createdAt | date:'short' }} · {{ a.reason || 'En attente de décision analyste' }}</div>
              </div>
            </div>

            @if (a.status !== 'RESOLVED') {
              <div class="sp-controls-group">
                <input #m placeholder="Motif de décision" maxlength="500" aria-label="Motif de décision">
                <button type="button" class="sp-btn-success" (click)="decider(a.id, 'APPROVED', m.value)">Approuver</button>
                <button type="button" class="sp-btn-danger" (click)="decider(a.id, 'REJECTED', m.value)">Rejeter</button>
              </div>
            }
          </div>
        } @empty {
          <div class="sp-empty">
            <strong>Aucune alerte active</strong>
            Toutes les vérifications antifraude sont actuellement conformes.
          </div>
        }
      </div>
    </section>
  </div>`,
})
export class Fraude {
  api = inject(Api);
  alertes = signal<any[]>([]);
  constructor() { this.charger(); }
  charger() { this.api.run(this.api.get('admin/fraud/alerts'), a => this.alertes.set(a), this.api.message()); }
  decider(id: string, decision: string, reason: string) { this.api.run(this.api.patch(`admin/fraud/alerts/${id}/decision`, { decision, reason }), () => this.charger(), 'Décision enregistrée.'); }
}
