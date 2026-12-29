import { Injectable, inject, signal } from '@angular/core';
import {
    HttpClient,
    HttpErrorResponse,
    HttpInterceptorFn
} from '@angular/common/http';
import { Observable, from, switchMap } from 'rxjs';
import { Auth } from './auth';

@Injectable({ providedIn: 'root' })
export class Api {
    private http = inject(HttpClient);
    private auth = inject(Auth);

    uid = this.auth.uid;
    message = signal('');
    messageType = signal<'SUCCESS' | 'WARNING' | 'INFO' | 'ERROR'>('INFO');

    get<T = any>(path: string) {
        return this.http.get<T>('/api/' + path);
    }

    post<T = any>(path: string, body: unknown) {
        return this.http.post<T>('/api/' + path, body);
    }

    postWithIdempotencyKey<T = any>(
        path: string,
        body: unknown,
        key: string
    ) {
        return this.http.post<T>('/api/' + path, body, {
            headers: { 'Idempotency-Key': key }
        });
    }

    put(path: string, body: unknown) {
        return this.http.put('/api/' + path, body);
    }

    delete<T = any>(path: string, body?: unknown) {
        return this.http.delete<T>('/api/' + path, { body });
    }

    patch(path: string, body: unknown = {}) {
        return this.http.patch('/api/' + path, body);
    }

    /** Convertit les erreurs backend en messages utilisateur. */
    private resolveErrorMessage(e: unknown): string {
        if (!(e instanceof HttpErrorResponse)) {
            return e instanceof Error
                ? e.message
                : 'Une erreur inattendue est survenue.';
        }

        if (e.status === 403) return 'Votre compte ne dispose pas des droits nécessaires pour cette action.';
        if (e.status === 401) return 'Session expirée. Reconnectez-vous.';
        const body = e.error;

        switch (body?.failureReason) {
            case 'INSUFFICIENT_BALANCE':
                return 'Votre solde est insuffisant.';

            case 'SAME_WALLET_TRANSFER':
                return 'Vous ne pouvez pas effectuer un transfert vers votre propre portefeuille.';

            case 'WALLET_REFUSED_HTTP_409':
                return 'Le portefeuille a refusé cette opération en raison d’un conflit.';

            case 'WALLET_REFUSED_HTTP_422':
                return 'Le portefeuille a refusé cette opération.';

            case 'FRAUD_REJECTED':
                return 'Transaction refusée pour des raisons de sécurité.';
        }

        if (e.status === 0) {
            return 'Impossible de contacter le serveur. Vérifiez votre connexion.';
        }

        if (typeof body?.message === 'string' && body.message.trim()) {
            return body.message;
        }

        if (typeof body?.detail === 'string' && body.detail.trim()) {
            return body.detail;
        }

        return e.message || `Erreur ${e.status} : vérifiez le service.`;
    }

    /** Exécute un appel et affiche le résultat ou l'erreur. */
    run<T>(
        call: Observable<T>,
        then: (r: T) => void,
        ok = '',
        onError?: (error: any) => void
    ) {
        call.subscribe({
            next: r => {
                if (ok) {
                    this.message.set(ok);
                    this.messageType.set('SUCCESS');
                }
                then(r);
            },
            error: e => {
                this.messageType.set('ERROR');
                this.message.set(this.resolveErrorMessage(e));
                onError?.(e);
            },
        });
    }
}

/** Envoie un jeton à jour uniquement aux appels de la passerelle locale. */
export const bearerHeader: HttpInterceptorFn = (req, next) => {
    if (!req.url.startsWith('/api/')) {
        return next(req);
    }

    const auth = inject(Auth);

    return from(auth.token()).pipe(
        switchMap(token =>
            next(req.clone({
                setHeaders: {
                    Authorization: `Bearer ${token}`
                }
            }))
        ),
    );
};
