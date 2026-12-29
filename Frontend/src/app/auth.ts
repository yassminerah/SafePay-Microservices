import { computed, signal } from '@angular/core';
import Keycloak from 'keycloak-js';

const requiredRole = {
  compte: null,
  portefeuilles: 'CLIENT',
  paiements: 'CLIENT',
  cartes: 'CLIENT',
  admin: 'ADMIN',
  fraude: 'FRAUD_ANALYST',
} as const;

export type Page = keyof typeof requiredRole;
const pages = Object.keys(requiredRole) as Page[];

/** Le client navigateur est public : aucun secret Keycloak n'est embarqué ici. */
export class Auth {
  private publicKeycloakUrl = (window as Window & { __SAFEPAY_KEYCLOAK_URL__?: string }).__SAFEPAY_KEYCLOAK_URL__ || 'http://localhost:8099';
  private keycloak = new Keycloak({
    url: this.publicKeycloakUrl,
    realm: 'SafePay',
    clientId: 'safepay-frontend',
  });

  authenticated = signal(false);
  uid = signal('');
  email = signal('');
  profileError = signal('');
  private roles = signal<string[]>([]);
  readonly pages = computed(() => pages.filter(page => this.canOpen(page)));
  readonly home = computed(() => this.pages().find(page => page !== 'compte') ?? 'compte');

  canOpen(page: Page): boolean {
    const role = requiredRole[page];
    if (!role) return true;
    if (!this.authenticated() || !this.roles().includes(role)) return false;
    return role !== 'CLIENT' || !!this.uid();
  }

  private syncSession(): void {
    const jwt = this.keycloak.tokenParsed;
    const connected = !!this.keycloak.authenticated && !!jwt;
    this.authenticated.set(connected);
    this.email.set(connected ? String(jwt?.['email'] ?? '') : '');
    const assigned = jwt?.resource_access?.['user-service']?.roles ?? [];
    const realm = jwt?.realm_access?.roles ?? [];
    // Les clients inscrits peuvent recevoir CLIENT uniquement au niveau du royaume.
    // Un rôle métier explicite prime sur le rôle CLIENT par défaut du royaume.
    const roles = new Set([...assigned, ...realm.filter(r => r === 'ADMIN' || r === 'FRAUD_ANALYST')]);
    if (realm.includes('CLIENT') && !roles.has('ADMIN') && !roles.has('FRAUD_ANALYST')) {
      roles.add('CLIENT');
    }
    this.roles.set(connected ? [...roles] : []);
    if (!connected) this.uid.set('');
  }

  async initialize(): Promise<void> {
    if (window.location.protocol === 'https:' && !this.publicKeycloakUrl.startsWith('https://')) {
      throw new Error('Une URL publique HTTPS de Keycloak est requise pour ce déploiement.');
    }
    this.keycloak.onAuthRefreshSuccess = () => this.syncSession();
    this.keycloak.onAuthLogout = () => this.syncSession();
    const authenticated = await this.keycloak.init({
      onLoad: 'check-sso',
      checkLoginIframe: false,
      pkceMethod: 'S256',
    });
    this.syncSession();
    if (authenticated) await this.loadProfile();
  }

  login(): Promise<void> {
    return this.keycloak.login({ redirectUri: window.location.origin + window.location.pathname });
  }

  register(): Promise<void> {
    return this.keycloak.register({ redirectUri: window.location.origin + window.location.pathname });
  }

  logout(): Promise<void> {
    this.authenticated.set(false);
    this.roles.set([]);
    this.uid.set('');
    this.email.set('');
    return this.keycloak.logout({ redirectUri: window.location.origin + window.location.pathname });
  }

  async token(): Promise<string> {
    if (!this.keycloak.authenticated) throw new Error('Connexion Keycloak requise.');
    try {
      await this.keycloak.updateToken(30);
    } catch {
      this.authenticated.set(false);
      this.uid.set('');
      throw new Error('Session expirée. Reconnectez-vous.');
    }
    if (!this.keycloak.token) throw new Error('Jeton Keycloak indisponible.');
    return this.keycloak.token;
  }

  private async loadProfile(): Promise<void> {
    try {
      const response = await fetch('/api/users/me', {
        headers: { Authorization: `Bearer ${await this.token()}` },
      });
      if (!response.ok) throw new Error(`Profil utilisateur indisponible (${response.status}).`);
      const profile: { id: string } = await response.json();
      this.uid.set(profile.id);
    } catch (error) {
      this.profileError.set(error instanceof Error ? error.message : 'Profil utilisateur indisponible.');
    }
  }
}
