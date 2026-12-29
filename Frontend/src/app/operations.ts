import { Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Api } from './api';
import { Actions } from './action-dialog';

interface Quote { currency: string; rate: number; amount: number }
interface Wallet { id: string; currency: string; balance: number; status: string }

@Component({
  imports: [FormsModule, DatePipe, DecimalPipe],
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
          <h2>{{ change() ? 'Convertir mes devises' : 'Envoyer de l’argent' }}</h2>
          <p class="sp-card-subtitle">Vérification d’éligibilité, contrôle de solde et scoring antifraude inclus.</p>
        </div>
        <span class="sp-badge sp-badge-success">Analyse temps réel</span>
      </div>

      <div class="sp-controls-group" style="margin-bottom: 1rem">
        <button type="button" [disabled]="busy()" [class.sp-btn-secondary]="change()"
                (click)="mode(false)">Envoyer de l’argent</button>
        <button type="button" [disabled]="busy()" [class.sp-btn-secondary]="!change()"
                (click)="mode(true)">Convertir entre mes portefeuilles</button>
      </div>
      @if (change()) {
        <form class="sp-form-grid" #fx="ngForm" (ngSubmit)="preview()" (input)="invalidate()">
          <div class="sp-field">
            <label for="fx-from">Portefeuille à débiter</label>
            <select id="fx-from" name="from" [ngModel]="fromId" (ngModelChange)="chooseSource($event)" required [disabled]="busy()">
              <option value="">Choisir le portefeuille source</option>
              @for (w of available(); track w.id) {
                <option [value]="w.id">{{ w.currency }} · Solde {{ w.balance | number:'1.2-2' }}</option>
              }
            </select>
          </div>
          <div class="sp-field">
            <label for="fx-to">Portefeuille à créditer</label>
            <select id="fx-to" name="to" [(ngModel)]="toId" (ngModelChange)="invalidate()" required [disabled]="busy()">
              <option value="">Choisir la devise à recevoir</option>
              @for (w of available(); track w.id) {
                @if (w.id !== fromId) {
                  <option [value]="w.id">{{ w.currency }} · Solde {{ w.balance | number:'1.2-2' }}</option>
                }
              }
            </select>
          </div>
          <div class="sp-field">
            <label for="fx-amount">Montant à débiter ({{ source()?.currency }})</label>
            <input id="fx-amount" name="amount" type="number" min="0.01" step="0.01" required
                   [max]="source()?.balance ?? 0" [(ngModel)]="amount" (ngModelChange)="invalidate()" [disabled]="busy()">
            @if (amount && amount > (source()?.balance ?? 0)) { <small>Solde insuffisant.</small> }
          </div>
          <div class="sp-field">
            <label for="fx-country">Pays de l’opération</label>
            <select id="fx-country" name="country" [(ngModel)]="country" (ngModelChange)="invalidate()" [disabled]="busy()">
              <option value="TN">Tunisie</option><option value="FR">France</option><option value="US">États-Unis</option>
            </select>
          </div>
          @if (available().length < 2) {
            <p class="sp-field-full">Ouvrez un deuxième portefeuille actif dans une autre devise depuis Portefeuilles.</p>
          }
          @if (quote(); as q) {
            <div class="sp-field-full sp-card" aria-live="polite">
              <strong>Taux de démonstration · 1 {{ source()?.currency }} ≈ {{ q.rate | number:'1.2-6' }} {{ q.currency }}</strong>
              <p>À débiter : {{ amount | number:'1.2-2' }} {{ source()?.currency }}</p>
              <h2>À recevoir : {{ q.amount | number:'1.2-2' }} {{ q.currency }}</h2>
              <small>Le montant crédité est arrondi au centime inférieur. Le taux sera revérifié avant le débit.</small>
            </div>
            <button type="button" class="sp-btn-secondary" [disabled]="busy()" (click)="invalidate()">Modifier</button>
            <button type="button" [disabled]="busy() || fx.invalid" (click)="confirmExchange()">Confirmer la conversion</button>
          } @else {
            <button type="submit" [disabled]="busy() || fx.invalid || !fromId || !toId || !amount || amount <= 0">
              {{ busy() ? 'Calcul en cours…' : 'Voir le taux et le montant à recevoir' }}
            </button>
          }
        </form>
      } @else {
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
        <div class="sp-field">
          <label for="sp-pay-country">Pays de l’opération</label>
          <select id="sp-pay-country" name="country" ngModel="TN"><option value="TN">Tunisie</option><option value="FR">France</option><option value="US">États-Unis</option></select>
        </div>
        <div class="sp-field">
          <label for="sp-pay-card">Carte virtuelle (facultatif)</label>
          @if (cartesIndisponibles()) {
            <small>Cartes indisponibles. Vous pouvez payer depuis votre portefeuille.</small>
          }
          <select id="sp-pay-card" name="cardId" ngModel="">
            <option value="">Payer depuis le portefeuille</option>
            @for (c of cartes(); track c.id) {
              @if (c.status === 'ACTIVE') { <option [value]="c.id">Carte •••• {{ c.lastFourDigits }} · plafond {{ c.spendingLimit }} {{ c.limitPeriod }}</option> }
            }
          </select>
        </div>
        <div class="sp-field" style="justify-content:flex-end">
          <button type="submit" [disabled]="f.invalid || busy()">Envoyer l’opération</button>
        </div>
      </form>
      }
    </section>

    <section class="sp-card sp-col-12">
      <div class="sp-card-head"><div><h2>Mes alertes de sécurité</h2>
        <p class="sp-card-subtitle">Alertes liées uniquement à vos opérations. La décision appartient à l’analyste fraude.</p></div>
        <button type="button" class="sp-btn-secondary" (click)="actualiser()">Actualiser</button></div>
      <div class="sp-list">
        @for (a of alertes(); track a.id) {
          <div class="sp-row"><div class="sp-row-info"><strong>Paiement {{ a.paymentId }}</strong>
            <div class="sp-row-sub">{{ a.createdAt | date:'short' }} · {{ a.status }} · {{ a.decision || 'En revue' }}</div></div></div>
        } @empty { <div class="sp-empty">Aucune alerte pour vos opérations.</div> }
      </div>
    </section>

    <section class="sp-card sp-col-12">
      <div class="sp-card-head">
        <div>
          <h2>Historique des paiements</h2>
          <p class="sp-card-subtitle">Suivez le statut de vos paiements et transferts récents.</p>
        </div>
        <button type="button" class="sp-btn-secondary" (click)="actualiser()">Actualiser les opérations</button>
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
                  @if (p.exchange) { <span>→ {{ p.exchange.amount | number:'1.2-2' }} {{ p.exchange.currency }}</span> }
                  <span class="sp-badge"
                        [class.sp-badge-success]="p.status === 'COMPLETED'"
                        [class.sp-badge-danger]="p.status === 'REJECTED' || p.status === 'FAILED'"
                        [class.sp-badge-warn]="p.status === 'PENDING' || p.status === 'PENDING_REVIEW'">
                    {{ p.status === 'PENDING_REVIEW' ? 'En attente de l’analyste fraude' : p.status }}
                  </span>
                </div>
                @if (p.status === 'PENDING_REVIEW') {
                  <div class="sp-row-sub">Aucun débit avant validation. Ne renvoyez pas cette opération.</div>
                  <div class="sp-row-sub sp-mono">Paiement {{ p.id }}</div>
                }
                <div class="sp-row-sub sp-tabular">{{ p.createdAt | date:'short' }} · vers <span class="sp-mono">{{ p.destinationWalletId }}</span></div>
              </div>
            </div>
            <div class="sp-controls-group">
              <div class="sp-amount sp-tabular">{{ p.amount }} {{ p.currency }}</div>
              @if (p.status === 'PENDING') { <button type="button" class="sp-btn-secondary" (click)="reprendre(p.id)">Vérifier et reprendre</button> }
              @if (p.status === 'PENDING' || p.status === 'PENDING_REVIEW') {
                <button type="button" class="sp-btn-secondary" (click)="annuler(p.id)">Annuler la demande</button>
              }
            </div>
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
  actions = inject(Actions);
  reprendre(id: string) {
    this.api.run(this.api.post(`payments/${id}/retry`, {}), () => this.actualiser(), 'Vérification du paiement terminée.');
  }
  annuler(id: string) {
    this.actions.open({ title: 'Annuler la demande de paiement',
      description: 'L’annulation sera confirmée après vérification auprès de Wallet. Un transfert déjà exécuté reste enregistré et ne sera pas remboursé par cette action.',
      call: () => this.api.post(`payments/${id}/cancel`, {}), done: () => this.actualiser(), success: 'Demande annulée. Historique conservé.' });
  }
  wallets = signal<Wallet[]>([]);
  change = signal(false);
  busy = signal(false);
  quote = signal<Quote | null>(null);
  fromId = '';
  toId = '';
  amount: number | null = null;
  country = 'TN';
  available() { return this.wallets().filter(w => w.status === 'ACTIVE' && ['TND','USD','EUR'].includes(w.currency)); }
  source() { return this.available().find(w => w.id === this.fromId); }
  mode(change: boolean) {
    this.change.set(change);
    this.invalidate();
    this.chooseSource(this.available().find(w => w.balance > 0)?.id ?? '');
  }
  chooseSource(id: string) {
    this.fromId = id;
    if (this.toId === id) this.toId = '';
    this.invalidate();
  }
  invalidate() { this.quote.set(null); }
  preview() {
    if (this.busy() || this.quote() || !this.amount || !this.fromId || !this.toId) return;
    this.busy.set(true);
    const query = new URLSearchParams({ sourceWalletId: this.fromId,
      destinationWalletId: this.toId, amount: String(this.amount) });
    this.api.run(this.api.get<Quote>('wallets/exchange-quote?' + query),
      q => { this.quote.set(q); this.busy.set(false); }, '', () => this.busy.set(false));
  }
  confirmExchange() {
    const exchange = this.quote();
    if (!exchange || this.busy() || !this.source()) return;
    this.envoyer({ sourceWalletId: this.fromId, destinationWalletId: this.toId, amount: this.amount,
      currency: this.source()!.currency, paymentType: 'TRANSFER', country: this.country, exchange });
  }
  cartes = signal<any[]>([]);
  cartesIndisponibles = signal(false);
  paiements = signal<any[]>([]);
  alertes = signal<any[]>([]);
  constructor() {
    this.chargerSoldes();
    this.api.get<any[]>('cards').subscribe({
      next: c => this.cartes.set(c),
      error: () => this.cartesIndisponibles.set(true),
    });
    this.charger();
    this.chargerAlertes();
  }
  chargerSoldes() { this.api.run(this.api.get<Wallet[]>('wallets/me?userId=' + this.api.uid()), w => this.wallets.set(w)); }
  charger() { this.api.run(this.api.get('payments?userId=' + this.api.uid()), p => this.paiements.set(p)); }
  chargerAlertes() { this.api.run(this.api.get('fraud/alerts/me'), a => this.alertes.set(a)); }
  actualiser() { this.chargerSoldes(); this.charger(); this.chargerAlertes(); }
  envoyer(v: object) {
    if (this.busy()) return;
    this.busy.set(true);
    const deviceKey = 'safepay:device-id';
    let deviceId = localStorage.getItem(deviceKey);
    if (!deviceId) { deviceId = crypto.randomUUID(); localStorage.setItem(deviceKey, deviceId); }
    const body: any = { ...v, deviceId, userId: this.api.uid() };
    if (!body.cardId) delete body.cardId;
    const storageKey = `safepay:payment:${JSON.stringify(body)}`;
    const key = sessionStorage.getItem(storageKey) ?? crypto.randomUUID();
    sessionStorage.setItem(storageKey, key);
    this.api.run(this.api.postWithIdempotencyKey<any>('payments', body, key),
      payment => {
        this.busy.set(false);
        this.invalidate();
        sessionStorage.removeItem(storageKey);
        this.actualiser();
        const status = payment.status;
        this.api.messageType.set(status === 'COMPLETED' ? 'SUCCESS' :
          status === 'PENDING_REVIEW' ? 'WARNING' : status === 'PENDING' ? 'INFO' : 'ERROR');
        this.api.message.set(status === 'COMPLETED' ? 'Transaction autorisée.' :
          status === 'PENDING_REVIEW' ? 'En attente de l’analyste fraude. Aucun débit effectué. Ne renvoyez pas l’opération.' :
          status === 'PENDING' ? 'Transaction en cours de vérification.' :
          status === 'REJECTED' ? 'Transaction refusée pour des raisons de sécurité.' :
          payment.failureReason === 'INSUFFICIENT_BALANCE' ? 'Votre solde est insuffisant.' :
          'Transaction non exécutée.');
      }, '',
      e => {
        this.busy.set(false);
        if (e.status === 503 || e.status === 504 || e.status === 0) {
          this.api.message.set('Confirmation indisponible. Actualisez l’historique avant de réessayer.');
        }
        if (e.status >= 400 && e.status < 500 && e.status !== 408) {
          sessionStorage.removeItem(storageKey);
          this.invalidate();
        }
      });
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
    @if (chargementCartes()) {
      <div class="sp-col-12 sp-empty" role="status">Chargement des cartes…</div>
    } @else if (erreurCartes()) {
      <div class="sp-col-12 sp-empty" role="alert">
        <strong>{{ erreurCartes() }}</strong>
        <button type="button" class="sp-btn-secondary" (click)="charger()">Réessayer</button>
      </div>
    } @else {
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

          @if (c.status !== 'TERMINATED') {
          <form class="sp-form-inline" #l="ngForm" (ngSubmit)="plafond(c.id, l.value)">
            <input style="flex:1 1 120px" class="sp-tabular" name="spendingLimit" type="number" min="0.01" ngModel required placeholder="Nouveau plafond" aria-label="Plafond">
            <select name="limitPeriod" ngModel="MONTHLY" aria-label="Période">
              <option>MONTHLY</option>
              <option>DAILY</option>
            </select>
            <button type="submit" class="sp-btn-secondary" [disabled]="l.invalid">Changer</button>
          </form>
          <button type="button" class="sp-btn-danger" style="margin-top:12px" (click)="resilier(c)">Résilier définitivement</button>
          } @else { <p class="sp-state-note">Carte résiliée définitivement. Ses opérations restent dans l’historique.</p> }
        </div>
      </article>
    } @empty {
      <div class="sp-col-12 sp-empty">
        <strong>Aucune carte virtuelle</strong>
        Émettez votre première carte ci-dessous et associez-la à un portefeuille.
      </div>
    }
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
        @if (!wallets().length) { <p class="sp-field-full sp-state-note">Aucun portefeuille actif disponible. Un portefeuille bloqué ou clôturé ne peut pas recevoir une nouvelle carte.</p> }
        <div class="sp-field">
          <label for="sp-card-period">Période du plafond</label>
          <select id="sp-card-period" name="limitPeriod" ngModel="MONTHLY">
            <option>MONTHLY</option>
            <option>DAILY</option>
          </select>
        </div>
        <div class="sp-field" style="justify-content:flex-end">
          <button type="submit" [disabled]="n.invalid || chargementCartes() || erreurCartes()">Créer la carte</button>
        </div>
      </form>
    </section>
  </div>`,
})
export class Cartes {
  api = inject(Api);
  actions = inject(Actions);
  resilier(c: any) {
    this.actions.open({ title: 'Résilier la carte •••• ' + c.lastFourDigits,
      description: 'Cette carte ne pourra plus être utilisée ou réactivée. Les autorisations de paiement en cours doivent être résolues avant la résiliation.',
      irreversible: true, call: () => this.api.delete(`cards/${c.id}`), done: () => this.charger(), success: 'Carte résiliée. Historique conservé.' });
  }
  chargementCartes = signal(true);
  erreurCartes = signal('');
  wallets = signal<any[]>([]);
  cartes = signal<any[]>([]);
  constructor() {
    this.api.run(this.api.get('wallets/me?userId=' + this.api.uid()), w => this.wallets.set(w.filter((wallet: any) => wallet.status === 'ACTIVE')));
    this.charger();
  }
  charger() {
    this.chargementCartes.set(true);
    this.erreurCartes.set('');
    this.api.get<any[]>('cards').subscribe({
      next: cards => {
        this.cartes.set(cards.filter(c => c.userId === this.api.uid()));
        this.chargementCartes.set(false);
      },
      error: e => {
        this.erreurCartes.set(e.status === 403 ? 'Accès aux cartes refusé pour ce compte.' :
          e.status === 401 ? 'Session expirée. Reconnectez-vous.' : 'Chargement des cartes indisponible.');
        this.chargementCartes.set(false);
      },
    });
  }
  creer(v: object) { this.api.run(this.api.post('cards', { ...v, userId: this.api.uid() }), () => this.charger(), 'Carte créée.'); }
  basculer(id: string, action: string) { this.api.run(this.api.patch(`cards/${id}/${action}`), () => this.charger(), 'Carte mise à jour.'); }
  plafond(id: string, v: object) { this.api.run(this.api.put(`cards/${id}/limit`, v), () => this.charger(), 'Plafond modifié.'); }
}
