import { Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Api } from './api';
import { Actions } from './action-dialog';

@Component({
  selector: 'sp-admin-resources', imports: [DatePipe, DecimalPipe, FormsModule],
  template: `
  <section class="sp-card" style="margin-top:24px">
    <div class="sp-card-head"><div><h2>Administration des portefeuilles</h2>
      <p class="sp-card-subtitle">Le blocage conserve les fonds. Un déblocage exige un motif de résolution et un compte éligible.</p></div>
      <button type="button" class="sp-btn-secondary" (click)="charger()">Actualiser les ressources</button></div>
    @if (error()) { <p role="alert">{{ error() }}</p> }
    <div class="sp-list">
      @for (w of wallets(); track w.id) {
        <article class="sp-row" style="flex-wrap:wrap">
          <div class="sp-row-info"><strong>{{ w.label || 'Portefeuille' }} · {{ w.balance | number:'1.2-2' }} {{ w.currency }}</strong>
            <div class="sp-row-sub sp-mono">{{ w.id }}</div><div class="sp-row-sub">Titulaire {{ w.userId }} · {{ w.status }}</div>
            @if (w.blockReason) { <div class="sp-state-note">{{ w.blockReason }} · {{ w.blockedAt | date:'short' }}</div> }
          </div>
          <div class="sp-controls-group">
            @if (w.status === 'ACTIVE') { <button type="button" class="sp-btn-secondary" (click)="walletAction(w, 'block')">Bloquer</button> }
            @if (w.status === 'BLOCKED') { <button type="button" class="sp-btn-success" (click)="walletAction(w, 'unblock')">Résoudre et débloquer</button> }
            @if (w.status !== 'CLOSED') { <button type="button" class="sp-btn-danger" [disabled]="w.balance !== 0 || w.status === 'BLOCKED'" (click)="walletAction(w, 'close')">Clôturer</button> }
            <button type="button" class="sp-btn-secondary" (click)="history(w.id)">Voir les motifs et l’historique</button>
          </div>
        </article>
      } @empty { <p>{{ loading() ? 'Chargement…' : 'Aucun portefeuille chargé.' }}</p> }
    </div>
    @if (events(); as rows) {
      <h3>Historique des décisions sur le portefeuille</h3>
      @for (e of rows; track e.id) { <p>{{ e.createdAt | date:'short' }} · {{ e.action }} · {{ e.reason }}<br><small>Auteur : {{ e.actor }}</small></p> }
      @if (!rows.length) { <p>Aucun changement de statut historisé.</p> }
    }
  </section>
  <section class="sp-card" style="margin-top:24px">
    <div class="sp-card-head"><div><h2>Administration des cartes</h2>
      <p class="sp-card-subtitle">Les règles de compte, de portefeuille et de réservation restent obligatoires.</p></div></div>
    <div class="sp-list">
      @for (c of cards(); track c.id) {
        <article class="sp-row" style="flex-wrap:wrap">
          <div class="sp-row-info"><strong>Carte •••• {{ c.lastFourDigits }} · {{ c.status }}</strong>
            <div class="sp-row-sub">Titulaire {{ c.userId }} · Plafond {{ c.spendingLimit }} ({{ c.limitPeriod }})</div></div>
          <div class="sp-controls-group">
            @if (c.status === 'ACTIVE') { <button type="button" class="sp-btn-secondary" (click)="cardAction(c, 'block')">Bloquer la carte</button> }
            @if (c.status === 'BLOCKED') { <button type="button" class="sp-btn-success" (click)="cardAction(c, 'unblock')">Débloquer la carte</button> }
            @if (c.status !== 'TERMINATED') { <button type="button" class="sp-btn-danger" (click)="cardAction(c, 'terminate')">Résilier la carte</button> }
          </div>
          @if (c.status !== 'TERMINATED') {
            <form class="sp-form-inline" #limit="ngForm" (ngSubmit)="setLimit(c.id, limit.value)">
              <input name="spendingLimit" type="number" min="0.01" step="0.01" ngModel required aria-label="Nouveau plafond administrateur">
              <select name="limitPeriod" ngModel="MONTHLY" aria-label="Période du plafond administrateur"><option>MONTHLY</option><option>DAILY</option></select>
              <button type="submit" class="sp-btn-secondary" [disabled]="limit.invalid">Modifier le plafond</button>
            </form>
          }
        </article>
      } @empty { <p>{{ loading() ? 'Chargement…' : 'Aucune carte chargée.' }}</p> }
    </div>
  </section>`,
})
export class AdminResources {
  api = inject(Api); actions = inject(Actions);
  wallets = signal<any[]>([]); cards = signal<any[]>([]);
  loading = signal(true); error = signal(''); events = signal<any[] | null>(null);
  constructor() { this.charger(); }
  charger() {
    this.loading.set(true); this.error.set('');
    this.api.run(this.api.get<any[]>('admin/wallets'), w => { this.wallets.set(w); this.loading.set(false); }, '',
      () => { this.loading.set(false); this.error.set('Les portefeuilles n’ont pas pu être chargés.'); });
    this.api.run(this.api.get<any[]>('admin/cards'), c => this.cards.set(c));
  }
  history(id: string) { this.api.run(this.api.get<any[]>(`admin/wallets/${id}/status-history`), e => this.events.set(e)); }
  walletAction(w: any, action: string) {
    const close = action === 'close';
    this.actions.open({ title: close ? 'Clôture administrative' : action === 'block' ? 'Blocage administratif' : 'Résoudre le blocage',
      description: close ? 'Le solde doit être nul, les cartes résiliées et les opérations en cours résolues. La clôture est définitive.' :
        action === 'block' ? 'Le solde et l’historique sont conservés. Indiquez le motif du blocage.' :
        'Confirmez la résolution du motif de blocage. Le compte doit être actif avec un KYC vérifié.',
      reason: true, irreversible: close,
      call: reason => close ? this.api.delete(`admin/wallets/${w.id}`, { reason }) : this.api.patch(`admin/wallets/${w.id}/${action}`, { reason }),
      done: () => { this.events.set(null); this.charger(); }, success: 'Statut du portefeuille enregistré.' });
  }
  cardAction(c: any, action: string) {
    const terminate = action === 'terminate';
    this.actions.open({ title: terminate ? 'Résilier la carte •••• ' + c.lastFourDigits : 'Modifier le statut de la carte',
      description: terminate ? 'La carte sera définitivement désactivée si aucune autorisation n’est en cours.' : 'Les contrôles du compte et du portefeuille seront appliqués.',
      irreversible: terminate, call: () => terminate ? this.api.delete(`admin/cards/${c.id}`) : this.api.patch(`admin/cards/${c.id}/${action}`),
      done: () => this.charger(), success: 'Carte mise à jour.' });
  }
  setLimit(id: string, value: object) { this.api.run(this.api.put(`admin/cards/${id}/limit`, value), () => this.charger(), 'Plafond enregistré.'); }
}
