import { Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Api } from './api';
import { Auth } from './auth';
import { Actions } from './action-dialog';

@Component({
  imports: [FormsModule],
  template: `
  @if (auth.authenticated()) {
    <div class="sp-page-head">
      <div>
        <h1>Profil et paramètres</h1>
        <p>Consultez vos informations personnelles, votre statut d’identité KYC et l’état de votre compte SafePay.</p>
      </div>
      <button type="button" class="sp-btn-secondary" (click)="auth.logout()">Se déconnecter</button>
    </div>

    @if (!api.uid()) {
      <section class="sp-card" style="max-width:680px">
        <div class="sp-card-head"><div><h2>Créer mon profil SafePay</h2>
          <p class="sp-card-subtitle">Votre compte Keycloak est créé. Complétez votre profil pour accéder aux portefeuilles et paiements.</p></div></div>
        <form class="sp-form-grid" #profil="ngForm" (ngSubmit)="creerProfil(profil.value)">
          <div class="sp-field"><label for="sp-first-name">Prénom</label><input id="sp-first-name" name="firstName" ngModel required></div>
          <div class="sp-field"><label for="sp-last-name">Nom</label><input id="sp-last-name" name="lastName" ngModel required></div>
          <div class="sp-field"><label for="sp-register-email">E-mail Keycloak</label><input id="sp-register-email" name="email" type="email" [ngModel]="auth.email()" required></div>
          <div class="sp-field"><label for="sp-register-phone">Téléphone</label><input id="sp-register-phone" name="phoneNumber" ngModel></div>
          <div class="sp-field sp-field-full"><button type="submit" [disabled]="profil.invalid">Créer mon profil</button></div>
        </form>
      </section>
    }
    @if (api.uid()) {
    <div class="sp-grid">
      @if (auth.profileError()) {
        <div class="sp-col-12 sp-empty" role="alert">{{ auth.profileError() }}</div>
      }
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
          <span class="sp-badge sp-badge-success">{{ me()?.accountStatus || '—' }}</span>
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
            <button type="submit" [disabled]="t.invalid || me()?.accountStatus === 'CLOSED'">Enregistrer les modifications</button>
          </div>
        </form>
      </section>
    </div>
    }
  } @else {
    <div class="sp-page-head">
      <div>
        <h1>Bienvenue sur SafePay</h1>
        <p>Connectez-vous avec Keycloak pour accéder à votre compte SafePay.</p>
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
              <h2>Connexion sécurisée</h2>
              <p class="sp-card-subtitle">Votre mot de passe est saisi sur la page Keycloak.</p>
            </div>
          </div>
          <button type="button" (click)="auth.login()">Se connecter avec Keycloak</button>
          <button type="button" class="sp-btn-secondary" style="margin-top:12px" (click)="auth.register()">Créer un compte</button>
        </section>
      </div>
    </div>
  }`,
})
export class Compte {
  api = inject(Api);
  auth = inject(Auth);
  me = signal<any>(null);
  constructor() { this.charger(); }
  charger() { if (this.auth.authenticated()) this.api.run(this.api.get('users/me'), u => { this.me.set(u); this.auth.uid.set(u.id); }); }
  modifier(v: object) { this.api.run(this.api.patch('users/me', v), () => this.charger(), 'Téléphone enregistré.'); }
  creerProfil(v: object) { this.api.run(this.api.post('users', v), (u: any) => {
    this.auth.uid.set(u.id); this.auth.profileError.set(''); this.me.set(u);
  }, 'Profil créé. Une vérification KYC est nécessaire avant les opérations.'); }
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
        <span>Portefeuille(s) conservé(s)</span>
      </div>
    </section>

    @for (w of wallets(); track w.id) {
      <article class="sp-card sp-card-hover sp-col-6 sp-wallet-item">
        <div class="sp-wallet-top">
          <div>
            <span class="sp-card-subtitle">Solde disponible</span>
            @if (w.label) { <h3>{{ w.label }}</h3> }
            <div class="sp-balance sp-tabular">{{ w.balance | number:'1.2-2' }}<span class="sp-balance-currency">{{ w.currency }}</span></div>
            <div class="sp-row-sub sp-mono" style="margin-top:6px">{{ w.id }}</div>
          </div>
          <span class="sp-badge" [class.sp-badge-success]="w.status === 'ACTIVE'" [class.sp-badge-danger]="w.status === 'BLOCKED'">{{ w.status }}</span>
        </div>

        <div class="sp-wallet-actions">
          <form class="sp-form-inline" style="flex:1 1 240px" #f="ngForm" (ngSubmit)="alimenter(w.id, f.value.amount)">
            <input style="flex:1 1 130px" name="amount" type="number" min="0.01" step="0.01" ngModel required placeholder="Montant" aria-label="Montant à alimenter">
            <button type="submit" class="sp-btn-success" [disabled]="f.invalid || w.status !== 'ACTIVE'">Alimenter</button>
          </form>
          <button type="button" class="sp-btn-secondary" (click)="historique(w.id)">Historique</button>
        </div>
        @if (w.status === 'BLOCKED') {
          <p class="sp-state-note">Portefeuille bloqué. {{ w.blockReason || 'Un contrôle administratif est nécessaire.' }}
            Le déblocage est réservé à l’administrateur.</p>
        }
        @if (w.status === 'CLOSED') { <p class="sp-state-note">Clôturé définitivement. Le solde et l’historique restent consultables.</p> }
        @if (w.status !== 'CLOSED') {
          <form class="sp-form-inline" #labelForm="ngForm" (ngSubmit)="renommer(w.id, labelForm.value.label)" style="margin-top:16px">
            <input name="label" [ngModel]="w.label || ''" required maxlength="80" placeholder="Nom du portefeuille" aria-label="Nom du portefeuille">
            <button type="submit" class="sp-btn-secondary" [disabled]="labelForm.invalid">Enregistrer le nom</button>
          </form>
          <div class="sp-resource-tools">
            @if (w.status === 'ACTIVE') {
              <button type="button" class="sp-btn-secondary" (click)="bloquer(w)">Bloquer ce portefeuille</button>
              <button type="button" class="sp-btn-danger" (click)="cloturer(w)" [disabled]="w.balance !== 0">Clôturer ce portefeuille</button>
            }
          </div>
          @if (w.balance !== 0) { <p class="sp-row-sub">La clôture exige un solde nul et aucune opération en cours.</p> }
        }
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
  actions = inject(Actions);
  wallets = signal<any[]>([]);
  mouvements = signal<any[] | null>(null);
  constructor() { this.charger(); }
  charger() { this.api.run(this.api.get('wallets/me?userId=' + this.api.uid()), w => this.wallets.set(w)); }
  renommer(id: string, label: string) {
    if (!label?.trim()) return;
    this.api.run(this.api.patch(`wallets/${id}`, { label: label.trim() }), () => this.charger(), 'Nom du portefeuille enregistré.');
  }
  bloquer(w: any) {
    this.actions.open({ title: 'Bloquer ce portefeuille',
      description: `Le solde de ${w.balance} ${w.currency} sera conservé. Les nouvelles opérations seront refusées. Seul un administrateur pourra lever le blocage.`,
      reason: true, call: reason => this.api.patch(`wallets/${w.id}/block`, { reason }),
      done: () => this.charger(), success: 'Portefeuille bloqué. Solde et historique conservés.' });
  }
  cloturer(w: any) {
    this.actions.open({ title: 'Clôturer ce portefeuille',
      description: 'La clôture est définitive. Le service vérifiera le solde nul, les opérations en attente et la résiliation des cartes associées.',
      irreversible: true, call: () => this.api.delete(`wallets/${w.id}`), done: () => this.charger(),
      success: 'Portefeuille clôturé. Historique conservé.' });
  }
  creer(v: object) { this.api.run(this.api.post('wallets', { ...v, userId: this.api.uid() }), () => this.charger(), 'Portefeuille créé.'); }
  alimenter(id: string, amount: number) {
    const storageKey = `safepay:topup:${this.api.uid()}:${id}:${amount}`;
    const operationId = sessionStorage.getItem(storageKey) ?? crypto.randomUUID();
    sessionStorage.setItem(storageKey, operationId);
    this.api.run(this.api.post(`wallets/${id}/top-up`, { amount, operationId }),
      () => { sessionStorage.removeItem(storageKey); this.mouvements.set(null); this.charger(); },
      'Portefeuille alimenté.',
      e => { if (e.status >= 400 && e.status < 500 && e.status !== 408) sessionStorage.removeItem(storageKey); });
  }
  historique(id: string) { this.api.run(this.api.get(`wallets/${id}/transactions`), p => this.mouvements.set(p.content)); }
}
