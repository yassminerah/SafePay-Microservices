import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpInterceptorFn } from '@angular/common/http';
import { Observable } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class Api {
  private http = inject(HttpClient);
  uid = signal(localStorage.getItem('uid') ?? '');
  message = signal('');

  connecter(id: string) { this.uid.set(id); localStorage.setItem('uid', id); }

  get<T = any>(path: string) { return this.http.get<T>('/api/' + path); }
  post<T = any>(path: string, body: unknown) { return this.http.post<T>('/api/' + path, body); }
  put(path: string, body: unknown) { return this.http.put('/api/' + path, body); }
  patch(path: string, body: unknown = {}) { return this.http.patch('/api/' + path, body); }

  /** Exécute un appel et affiche le résultat ou l'erreur. */
  run<T>(call: Observable<T>, then: (r: T) => void, ok = '') {
    call.subscribe({
      next: r => { this.message.set(ok); then(r); },
      error: e => this.message.set(e.error?.message ?? e.error?.detail ?? `Erreur ${e.status} : vérifiez le service.`),
    });
  }
}

/** Temporaire, avant Keycloak : identifie l'utilisateur par X-User-Id. */
export const userHeader: HttpInterceptorFn = (req, next) => {
  const id = inject(Api).uid();
  return next(id ? req.clone({ setHeaders: { 'X-User-Id': id } }) : req);
};
