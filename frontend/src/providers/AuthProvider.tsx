"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import type { Auth0Client as Auth0ClientType, User } from "@auth0/auth0-spa-js";
import { authConfig } from "@/config/auth";
import { SessionExpiredError } from "@/lib/api/session";

export type AuthState = {
  /** Hay configuración de identidad disponible en el build. */
  configured: boolean;
  /** La verificación inicial de sesión terminó. */
  ready: boolean;
  authenticated: boolean;
  user?: User;
  login: () => Promise<void>;
  logout: () => Promise<void>;
  getToken: () => Promise<string>;
};

const AuthContext = createContext<AuthState | null>(null);

const CALLBACK_PATH = "/account";
const SCOPE = "openid profile email";

function isRedirectCallback(search: string) {
  const params = new URLSearchParams(search);
  return params.has("code") && params.has("state");
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const clientRef = useRef<Promise<Auth0ClientType> | null>(null);
  const [ready, setReady] = useState(!authConfig);
  const [user, setUser] = useState<User | undefined>();

  // El SDK se carga de forma dinámica (solo cliente) para no engrosar el
  // bundle inicial y para no tocar `window` durante el prerenderizado estático.
  const getClient = useCallback(() => {
    if (!authConfig) {
      return Promise.reject(new Error("La identidad no está configurada."));
    }
    if (!clientRef.current) {
      const config = authConfig;
      clientRef.current = import("@auth0/auth0-spa-js").then(
        ({ Auth0Client }) =>
          new Auth0Client({
            domain: config.domain,
            clientId: config.clientId,
            // Los tokens se mantienen en memoria: nunca en localStorage
            // (ARCHITECTURE §13.1).
            cacheLocation: "memory",
            useRefreshTokens: true,
            authorizationParams: {
              audience: config.audience,
              scope: SCOPE,
              redirect_uri: `${window.location.origin}${CALLBACK_PATH}`,
            },
          }),
      );
    }
    return clientRef.current;
  }, []);

  useEffect(() => {
    if (!authConfig) return;
    let active = true;
    (async () => {
      try {
        const client = await getClient();
        if (isRedirectCallback(window.location.search)) {
          await client.handleRedirectCallback();
          window.history.replaceState(
            {},
            document.title,
            window.location.pathname,
          );
        }
        if (await client.isAuthenticated()) {
          const current = await client.getUser();
          if (active) setUser(current);
        }
      } catch {
        // Callback fallido o sesión ausente: se continúa sin sesión iniciada.
      } finally {
        if (active) setReady(true);
      }
    })();
    return () => {
      active = false;
    };
  }, [getClient]);

  const login = useCallback(async () => {
    const client = await getClient();
    await client.loginWithRedirect({
      authorizationParams: {
        redirect_uri: `${window.location.origin}${CALLBACK_PATH}`,
      },
    });
  }, [getClient]);

  const logout = useCallback(async () => {
    const client = await getClient();
    setUser(undefined);
    await client.logout({
      logoutParams: { returnTo: `${window.location.origin}/` },
    });
  }, [getClient]);

  const getToken = useCallback(async () => {
    let token: string | undefined;
    try {
      token = await (await getClient()).getTokenSilently();
    } catch (error) {
      // Un error con código OAuth de Auth0 significa que no hay una sesión
      // reutilizable. Los fallos de red o de timeout no traen código y se
      // propagan como tales para no pedir al usuario que vuelva a entrar.
      if (typeof (error as { error?: unknown } | null)?.error === "string") {
        throw new SessionExpiredError();
      }
      throw error;
    }
    if (!token) throw new SessionExpiredError();
    return token;
  }, [getClient]);

  const value = useMemo<AuthState>(
    () => ({
      configured: Boolean(authConfig),
      ready,
      authenticated: Boolean(user),
      user,
      login,
      logout,
      getToken,
    }),
    [ready, user, login, logout, getToken],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth debe usarse dentro de AuthProvider.");
  }
  return context;
}
