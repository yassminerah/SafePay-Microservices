import { Component, Injectable, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { Api } from './api';

type Action = {
  title: string; description: string; success: string; reason?: boolean; irreversible?: boolean;
  call: (reason: string) => Observable<unknown>; done: () => void;
};

@Injectable({ providedIn: 'root' })
export class Actions {
  private api = inject(Api);
  pending = signal<Action | null>(null);
  busy = signal(false);
  error = signal('');
  reason = '';
  understood = false;
  open(action: Action) {
    this.reason = ''; this.understood = false; this.error.set(''); this.pending.set(action);
  }
  cancel() { if (!this.busy()) this.pending.set(null); }
  confirm() {
    const action = this.pending();
    if (!action || this.busy() || (action.reason && !this.reason.trim()) || (action.irreversible && !this.understood)) return;
    this.busy.set(true); this.error.set('');
    this.api.run(action.call(this.reason.trim()), () => {
      this.busy.set(false); this.pending.set(null); action.done();
    }, action.success, () => { this.busy.set(false); this.error.set(this.api.message()); });
  }
}

@Component({
  selector: 'sp-action-dialog', imports: [FormsModule],
  template: `@if (actions.pending(); as action) {
    <div class="sp-dialog-backdrop">
      <section class="sp-card sp-action-dialog" role="dialog" aria-modal="true" aria-labelledby="sp-action-title">
        <h2 id="sp-action-title">{{ action.title }}</h2><p>{{ action.description }}</p>
        <form #form="ngForm" (ngSubmit)="actions.confirm()">
          @if (action.reason) {
            <div class="sp-field"><label for="sp-action-reason">Motif ou résolution</label>
              <textarea id="sp-action-reason" name="reason" [(ngModel)]="actions.reason" required maxlength="500" rows="3"></textarea></div>
          }
          @if (action.irreversible) {
            <label class="sp-confirm-check"><input type="checkbox" name="understood" [(ngModel)]="actions.understood" required>
              J’ai compris que cette opération est définitive. L’historique sera conservé.</label>
          }
          @if (actions.error()) { <p role="alert" class="sp-action-error">{{ actions.error() }}</p> }
          <div class="sp-controls-group" style="margin-top:20px">
            <button type="button" class="sp-btn-secondary" (click)="actions.cancel()" [disabled]="actions.busy()">Annuler</button>
            <button type="submit" [disabled]="form.invalid || actions.busy() || (action.reason && !actions.reason.trim())">
              {{ actions.busy() ? 'Vérification en cours…' : 'Confirmer' }}</button>
          </div>
        </form>
      </section>
    </div>
  }`,
})
export class ActionDialog { actions = inject(Actions); }
