import { Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Api } from './api';

@Component({
  imports: [FormsModule],
  template: `
  @if (api.uid()) {
    <div class="sp-page-head">
      <div>
        <h1>Profil et paramètres</h1>
        <p>Consultez vos informations personnelles, votre statut d’identité KYC et l’état de votre compte SafePay.</p>
      </div>
      <button type="button" class="sp-btn-secondary" (click)="api.connecter('')">Se déconnecter</button>
    </div>

    <div class="sp-grid">
      <section class="sp-col-12 sp-hero">
        <div>
          <span class="sp-hero-kicker">Compte sécurisé</span>
          <h2>{{ me()?.firstName }} {{ me()?.lastName }}</h2>
          <p>{{ me()?.email }}</p>
        </div>
        <div class="sp-hero-stat">
          <span class="sp-badge sp-badge-glass">KYC : {{ me()?.kycStatus || '—' }}</span>
          <span class="sp-badge sp-badge-glass" style="margin-left:8px">Compte : {{ me()?.accountStatus || '—' }}</span>
        </div>
      </section>

      <section class="sp-card sp-col-7">
        <div class="sp-card-head">
          <div>
            <h2>Informations du profil</h2>
            <p class="sp-card-subtitle">Identifiants associés à votre espace client SafePay.</p>
          </div>
          <span class="sp-badge sp-badge-success">{{ me()?.accountStatus || 'ACTIF' }}</span>
        </div>
        <div class="sp-kv-list">
          <div class="sp-kv">
            <small>Adresse e-mail</small>
            <strong>{{ me()?.email || 'Chargement…' }}</strong>
          </div>
          <div class="sp-kv">
            <small>Vérification KYC</small>
            <strong>{{ me()?.kycStatus || '—' }}</strong>
          </div>
          <div class="sp-kv" style="grid-column: 1 / -1">
            <small>Identifiant unique (UUID)</small>
            <strong class="sp-mono">{{ api.uid() }}</strong>
          </div>
        </div>
      </section>

      <section class="sp-card sp-col-5">
        <div class="sp-card-head">
          <div>
            <h2>Modifier le téléphone</h2>
            <p class="sp-card-subtitle">Utilisé pour les alertes et confirmations sensibles.</p>
          </div>
        </div>
        <form class="sp-form-grid" #t="ngForm" (ngSubmit)="modifier(t.value)">
          <div class="sp-field sp-field-full">
            <label for="sp-phone-edit">Nouveau numéro de téléphone</label>
            <input id="sp-phone-edit" name="phoneNumber" ngModel required placeholder="+216 20 123 456">
          </div>
          <div class="sp-field sp-field-full">
            <button type="submit">Enregistrer les modifications</button>
          </div>
        </form>
      </section>
    </div>
  } @else {
    <div class="sp-page-head">
      <div>
        <h1>Bienvenue sur SafePay</h1>
        <p>Connectez-vous ou créez votre compte sécurisé pour gérer vos portefeuilles, paiements et cartes virtuelles.</p>
      </div>
    </div>

    <div class="sp-auth-wrap">
      <aside class="sp-auth-aside">
        <div>
          <span class="sp-hero-kicker">Plateforme certifiée</span>
          <h2>La banque numérique conçue pour votre tranquillité d’esprit</h2>
          <p>Chaque paiement et transfert est vérifié automatiquement avant tout mouvement de fonds.</p>
        </div>
        <ul class="sp-trust-list">
          <li>
            <span class="sp-trust-check" aria-hidden="true">✓</span>
            <span>Contrôle antifraude automatique en temps réel avant chaque débit</span>
          </li>
          <li>
            <span class="sp-trust-check" aria-hidden="true">✓</span>
            <span>Cartes virtuelles tokenisées sans exposition de numéro bancaire</span>
          </li>
          <li>
            <span class="sp-trust-check" aria-hidden="true">✓</span>
            <span>Historique complet, lisible et vérifiable de chaque opération</span>
          </li>
        </ul>
      </aside>

      <div class="sp-auth-forms">
        <section class="sp-card">
          <div class="sp-card-head">
            <div>
              <h2>Se connecter (mode démo)</h2>
              <p class="sp-card-subtitle">Saisissez l’identifiant UUID de votre compte utilisateur.</p>
            </div>
            <span class="sp-badge">Accès rapide</span>
          </div>
          <form class="sp-form-inline" #c="ngForm" (ngSubmit)="connecter(c.value.id)">
            <div class="sp-field" style="flex:1 1 280px">
              <label for="sp-login-id">Identifiant (UUID)</label>
              <input id="sp-login-id" name="id" ngModel required placeholder="ex. 11111111-1111-1111-1111-111111111111">
            </div>
            <button type="submit">Se connecter</button>
          </form>
        </section>

        <section class="sp-card">
          <div class="sp-card-head">
            <div>
              <h2>Créer un compte</h2>
              <p class="sp-card-subtitle">Renseignez vos coordonnées pour ouvrir un espace SafePay.</p>
            </div>
          </div>
          <form class="sp-form-grid" #f="ngForm" (ngSubmit)="creer(f.value)">
            <div class="sp-field">
              <label for="sp-first">Prénom</label>
              <input id="sp-first" name="firstName" ngModel required placeholder="Prénom">
            </div>
            <div class="sp-field">
              <label for="sp-last">Nom</label>
              <input id="sp-last" name="lastName" ngModel required placeholder="Nom">
            </div>
            <div class="sp-field">
              <label for="sp-email">E-mail</label>
              <input id="sp-email" name="email" type="email" ngModel required placeholder="nom@safepay.tn">
            </div>
            <div class="sp-field">
              <label for="sp-phone">Téléphone</label>
              <input id="sp-phone" name="phoneNumber" ngModel required placeholder="+216 20 000 000">
            </div>
            <div class="sp-field sp-field-full">
              <label for="sp-role">Rôle souhaité</label>
              <select id="sp-role" name="role" ngModel="CLIENT">
                <option>CLIENT</option>
                <option>ADMIN</option>
                <option>FRAUD_ANALYST</option>
              </select>
            </div>
            <div class="sp-field sp-field-full">
              <button type="submit" [disabled]="f.invalid">Créer le compte</button>
            </div>
          </form>
        </section>
      </div>
    </div>
  }`,
})
export class Compte {
  api = inject(Api);
  me = signal<any>(null);
  constructor() { this.charger(); }
  charger() { if (this.api.uid()) this.api.run(this.api.get('users/me'), u => this.me.set(u)); }
  connecter(id: string) { this.api.connecter(id); this.charger(); }
  creer(v: object) { this.api.run(this.api.post('users', v), u => this.connecter(u.id), 'Compte créé.'); }
  modifier(v: object) { this.api.run(this.api.patch('users/me', v), () => this.charger(), 'Téléphone enregistré.'); }
}

@Component({
  imports: [FormsModule, DatePipe, DecimalPipe],
  template: `
  <div class="sp-page-head">
    <div>
      <h1>Mes portefeuilles</h1>
      <p>Consultez vos soldes en temps réel, alimentez vos comptes et suivez vos mouvements récents.</p>
    </div>
  </div>

  <div class="sp-grid">
    <section class="sp-col-12 sp-hero">
      <div>
        <span class="sp-hero-kicker">Tableau de bord · SafePay</span>
        <h2>Gestion de vos soldes</h2>
        <p>Toutes les opérations sont traçables, idempotentes et protégées contre le double débit.</p>
      </div>
      <div class="sp-hero-stat">
        <strong>{{ wallets().length }}</strong>
        <span>Portefeuille(s) actif(s)</span>
      </div>
    </section>

    @for (w of wallets(); track w.id) {
      <article class="sp-card sp-card-hover sp-col-6 sp-wallet-item">
        <div class="sp-wallet-top">
          <div>
            <span class="sp-card-subtitle">Solde disponible</span>
            <div class="sp-balance sp-tabular">{{ w.balance | number:'1.2-2' }}<span class="sp-balance-currency">{{ w.currency }}</span></div>
            <div class="sp-row-sub sp-mono" style="margin-top:6px">{{ w.id }}</div>
          </div>
          <span class="sp-badge" [class.sp-badge-success]="w.status === 'ACTIVE'" [class.sp-badge-danger]="w.status === 'BLOCKED'">{{ w.status }}</span>
        </div>

        <div class="sp-wallet-actions">
          <form class="sp-form-inline" style="flex:1 1 240px" #f="ngForm" (ngSubmit)="alimenter(w.id, f.value.amount)">
            <input style="flex:1 1 130px" name="amount" type="number" min="0.01" step="0.01" ngModel required placeholder="Montant" aria-label="Montant à alimenter">
            <button type="submit" class="sp-btn-success" [disabled]="f.invalid">Alimenter</button>
          </form>
          <button type="button" class="sp-btn-secondary" (click)="historique(w.id)">Historique</button>
        </div>
      </article>
    } @empty {
      <div class="sp-col-12 sp-empty">
        <strong>Aucun portefeuille pour le moment</strong>
        Créez votre premier portefeuille ci-dessous en choisissant une devise.
      </div>
    }

    @if (mouvements(); as liste) {
      <section class="sp-card sp-col-12">
        <div class="sp-card-head">
          <div>
            <h2>Mouvements récents</h2>
            <p class="sp-card-subtitle">Journal chronologique des crédits et débits du portefeuille sélectionné.</p>
          </div>
          <span class="sp-badge">{{ liste.length }} opération(s)</span>
        </div>
        <div class="sp-list">
          @for (m of liste; track m.id) {
            <div class="sp-row">
              <div class="sp-row-main">
                <span class="sp-row-icon" [class.is-credit]="m.type === 'CREDIT'" aria-hidden="true">
                  @if (m.type === 'CREDIT') {
                    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M12 19V5"/><path d="m5 12 7-7 7 7"/></svg>
                  } @else {
                    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5v14"/><path d="m19 12-7 7-7-7"/></svg>
                  }
                </span>
                <div class="sp-row-info">
                  <div class="sp-row-title">{{ m.type === 'CREDIT' ? 'Crédit reçu' : 'Débit effectué' }}</div>
                  <div class="sp-row-sub sp-tabular">{{ m.createdAt | date:'short' }}</div>
                </div>
              </div>
              <div style="text-align:right">
                <div class="sp-amount sp-tabular" [class.is-credit]="m.type === 'CREDIT'">{{ m.type === 'CREDIT' ? '+' : '−' }}{{ m.amount }}</div>
                <div class="sp-row-sub sp-tabular">Solde : {{ m.balanceAfter }}</div>
              </div>
            </div>
          } @empty {
            <div class="sp-empty">
              <strong>Aucun mouvement</strong>
              Ce portefeuille ne contient encore aucune transaction.
            </div>
          }
        </div>
      </section>
    }

    <section class="sp-card sp-col-12">
      <div class="sp-card-head">
        <div>
          <h2>Nouveau portefeuille</h2>
          <p class="sp-card-subtitle">Ouvrez un portefeuille électronique multi-devises instantanément.</p>
        </div>
      </div>
      <form class="sp-form-inline" #n="ngForm" (ngSubmit)="creer(n.value)">
        <div class="sp-field" style="min-width:180px">
          <label for="sp-new-currency">Devise</label>
          <select id="sp-new-currency" name="currency" ngModel="TND">
            <option>TND</option>
            <option>EUR</option>
            <option>USD</option>
          </select>
        </div>
        <button type="submit">Créer le portefeuille</button>
      </form>
    </section>
  </div>`,
})
export class Portefeuilles {
  api = inject(Api);
  wallets = signal<any[]>([]);
  mouvements = signal<any[] | null>(null);
  constructor() { this.charger(); }
  charger() { this.api.run(this.api.get('wallets/me?userId=' + this.api.uid()), w => this.wallets.set(w), this.api.message()); }
  creer(v: object) { this.api.run(this.api.post('wallets', { ...v, userId: this.api.uid() }), () => this.charger(), 'Portefeuille créé.'); }
  alimenter(id: string, amount: number) {
    this.api.run(this.api.post(`wallets/${id}/top-up`, { amount, operationId: crypto.randomUUID() }), () => { this.mouvements.set(null); this.charger(); }, 'Portefeuille alimenté.');
  }
  historique(id: string) { this.api.run(this.api.get(`wallets/${id}/transactions`), p => this.mouvements.set(p.content)); }
}
