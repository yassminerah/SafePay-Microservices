import { Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Api } from './api';

@Component({
  imports: [FormsModule, DatePipe],
  template: `
  <div class="sp-page-head">
    <div>
      <h1>Paiements et transferts</h1>
      <p>Envoyez de l’argent en toute sécurité. Chaque opération passe par un contrôle antifraude avant tout débit.</p>
    </div>
  </div>

  <div class="sp-grid">
    <section class="sp-card sp-col-12">
      <div class="sp-card-head">
        <div>
          <h2>Envoyer de l’argent</h2>
          <p class="sp-card-subtitle">Vérification d’éligibilité, contrôle de solde et scoring antifraude inclus.</p>
        </div>
        <span class="sp-badge sp-badge-success">Analyse temps réel</span>
      </div>

      <form class="sp-form-grid" #f="ngForm" (ngSubmit)="envoyer(f.value)">
        <div class="sp-field">
          <label for="sp-src-wallet">Portefeuille source</label>
          <select id="sp-src-wallet" name="sourceWalletId" ngModel required aria-label="Portefeuille source">
            @for (w of wallets(); track w.id) {
              <option [value]="w.id">{{ w.balance }} {{ w.currency }}</option>
            }
          </select>
        </div>
        <div class="sp-field">
          <label for="sp-dst-wallet">Portefeuille destinataire (UUID)</label>
          <input id="sp-dst-wallet" name="destinationWalletId" ngModel required placeholder="ex. 33333333-3333-3333-3333-333333333333">
        </div>
        <div class="sp-field">
          <label for="sp-pay-amount">Montant</label>
          <input id="sp-pay-amount" class="sp-tabular" name="amount" type="number" min="0.01" step="0.01" ngModel required placeholder="0.00">
        </div>
        <div class="sp-field">
          <label for="sp-pay-currency">Devise</label>
          <select id="sp-pay-currency" name="currency" ngModel="TND">
            <option>TND</option>
            <option>EUR</option>
            <option>USD</option>
          </select>
        </div>
        <div class="sp-field">
          <label for="sp-pay-type">Type d’opération</label>
          <select id="sp-pay-type" name="paymentType" ngModel="TRANSFER">
            <option>TRANSFER</option>
            <option>PAYMENT</option>
          </select>
        </div>
        <div class="sp-field" style="justify-content:flex-end">
          <button type="submit" [disabled]="f.invalid">Envoyer l’opération</button>
        </div>
      </form>
    </section>

    <section class="sp-card sp-col-12">
      <div class="sp-card-head">
        <div>
          <h2>Historique des paiements</h2>
          <p class="sp-card-subtitle">Suivez le statut de vos paiements et transferts récents.</p>
        </div>
        <span class="sp-badge">{{ paiements().length }} transaction(s)</span>
      </div>

      <div class="sp-list">
        @for (p of paiements(); track p.id) {
          <div class="sp-row">
            <div class="sp-row-main">
              <span class="sp-row-icon" [class.is-alert]="p.status === 'REJECTED' || p.status === 'FAILED'" aria-hidden="true">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M7 17 17 7"/><path d="M8 7h9v9"/></svg>
              </span>
              <div class="sp-row-info">
                <div class="sp-row-title">
                  <span>{{ p.amount }} {{ p.currency }}</span>
                  <span class="sp-badge"
                        [class.sp-badge-success]="p.status === 'COMPLETED'"
                        [class.sp-badge-danger]="p.status === 'REJECTED' || p.status === 'FAILED'"
                        [class.sp-badge-warn]="p.status === 'PENDING' || p.status === 'PENDING_REVIEW'">
                    {{ p.status }}
                  </span>
                </div>
                <div class="sp-row-sub sp-tabular">{{ p.createdAt | date:'short' }} · vers <span class="sp-mono">{{ p.destinationWalletId }}</span></div>
              </div>
            </div>
            <div class="sp-amount sp-tabular">{{ p.amount }} {{ p.currency }}</div>
          </div>
        } @empty {
          <div class="sp-empty">
            <strong>Aucun paiement enregistré</strong>
            Vos futurs paiements et transferts apparaîtront ici.
          </div>
        }
      </div>
    </section>
  </div>`,
})
export class Paiements {
  api = inject(Api);
  wallets = signal<any[]>([]);
  paiements = signal<any[]>([]);
  constructor() {
    this.api.run(this.api.get('wallets/me?userId=' + this.api.uid()), w => this.wallets.set(w));
    this.charger();
  }
  charger() { this.api.run(this.api.get('payments?userId=' + this.api.uid()), p => this.paiements.set(p), this.api.message()); }
  envoyer(v: object) {
    this.api.run(this.api.post('payments', { ...v, userId: this.api.uid(), idempotencyKey: crypto.randomUUID() }), () => this.charger(), 'Paiement enregistré.');
  }
}

@Component({
  imports: [FormsModule],
  template: `
  <div class="sp-page-head">
    <div>
      <h1>Mes cartes virtuelles</h1>
      <p>Créez, gérez les plafonds et bloquez instantanément vos cartes virtuelles SafePay.</p>
    </div>
  </div>

  <div class="sp-grid">
    @for (c of cartes(); track c.id) {
      <article class="sp-card sp-card-hover sp-col-6">
        <div class="sp-bank-card" [class.is-blocked]="c.status !== 'ACTIVE'">
          <div class="sp-bank-card-top">
            <span class="sp-chip" aria-hidden="true"></span>
            <span class="sp-badge sp-badge-glass" [class.is-blocked]="c.status === 'BLOCKED'">{{ c.status }}</span>
          </div>
          <div class="sp-card-number">••••  ••••  ••••  {{ c.lastFourDigits }}</div>
          <div class="sp-card-meta">
            <div>
              <small>Expiration</small>
              <strong>{{ c.expiryMonth }}/{{ c.expiryYear }}</strong>
            </div>
            <div style="text-align:right">
              <small>Plafond ({{ c.limitPeriod }})</small>
              <strong>{{ c.spendingLimit }}</strong>
            </div>
          </div>
        </div>

        <div class="sp-card-controls">
          <div class="sp-card-control-bar">
            <span class="sp-row-sub">Action rapide sur la carte</span>
            @if (c.status === 'ACTIVE') {
              <button type="button" class="sp-btn-danger" (click)="basculer(c.id, 'block')">Bloquer la carte</button>
            }
            @if (c.status === 'BLOCKED') {
              <button type="button" class="sp-btn-success" (click)="basculer(c.id, 'unblock')">Débloquer la carte</button>
            }
          </div>

          <form class="sp-form-inline" #l="ngForm" (ngSubmit)="plafond(c.id, l.value)">
            <input style="flex:1 1 120px" class="sp-tabular" name="spendingLimit" type="number" min="0.01" ngModel required placeholder="Nouveau plafond" aria-label="Plafond">
            <select name="limitPeriod" ngModel="MONTHLY" aria-label="Période">
              <option>MONTHLY</option>
              <option>DAILY</option>
            </select>
            <button type="submit" class="sp-btn-secondary" [disabled]="l.invalid">Changer</button>
          </form>
        </div>
      </article>
    } @empty {
      <div class="sp-col-12 sp-empty">
        <strong>Aucune carte virtuelle</strong>
        Émettez votre première carte ci-dessous et associez-la à un portefeuille.
      </div>
    }

    <section class="sp-card sp-col-12">
      <div class="sp-card-head">
        <div>
          <h2>Nouvelle carte virtuelle</h2>
          <p class="sp-card-subtitle">Carte tokenisée sécurisée, sans numéro bancaire complet stocké.</p>
        </div>
      </div>
      <form class="sp-form-grid" #n="ngForm" (ngSubmit)="creer(n.value)">
        <div class="sp-field">
          <label for="sp-card-wallet">Portefeuille associé</label>
          <select id="sp-card-wallet" name="walletId" ngModel required aria-label="Portefeuille">
            @for (w of wallets(); track w.id) {
              <option [value]="w.id">{{ w.balance }} {{ w.currency }}</option>
            }
          </select>
        </div>
        <div class="sp-field">
          <label for="sp-card-limit">Plafond de dépense</label>
          <input id="sp-card-limit" class="sp-tabular" name="spendingLimit" type="number" min="0.01" ngModel required placeholder="ex. 1000">
        </div>
        <div class="sp-field">
          <label for="sp-card-period">Période du plafond</label>
          <select id="sp-card-period" name="limitPeriod" ngModel="MONTHLY">
            <option>MONTHLY</option>
            <option>DAILY</option>
          </select>
        </div>
        <div class="sp-field" style="justify-content:flex-end">
          <button type="submit" [disabled]="n.invalid">Créer la carte</button>
        </div>
      </form>
    </section>
  </div>`,
})
export class Cartes {
  api = inject(Api);
  wallets = signal<any[]>([]);
  cartes = signal<any[]>([]);
  constructor() {
    this.api.run(this.api.get('wallets/me?userId=' + this.api.uid()), w => this.wallets.set(w));
    this.charger();
  }
  charger() { this.api.run(this.api.get<any[]>('cards'), c => this.cartes.set(c.filter(x => x.userId === this.api.uid())), this.api.message()); }
  creer(v: object) { this.api.run(this.api.post('cards', { ...v, userId: this.api.uid() }), () => this.charger(), 'Carte créée.'); }
  basculer(id: string, action: string) { this.api.run(this.api.patch(`cards/${id}/${action}`), () => this.charger(), 'Carte mise à jour.'); }
  plafond(id: string, v: object) { this.api.run(this.api.put(`cards/${id}/limit`, v), () => this.charger(), 'Plafond modifié.'); }
}
