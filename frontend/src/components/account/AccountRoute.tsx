"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Button from "@mui/material/Button";
import { EmptyState } from "@/components/feedback/EmptyState/EmptyState";
import {
  createAccountApi,
  type Address,
  type AddressCreate,
  type Profile,
  type ProfileUpdate,
} from "@/lib/api/account";
import { useAuth } from "@/providers/AuthProvider";
import { AccountDetails } from "./AccountDetails";

/**
 * Ruta /account: guarda de sesión en cliente, carga del perfil y las
 * direcciones desde `/api/v1/me` y manejo de errores y sesión expirada.
 */
export function AccountRoute() {
  const { configured, ready, authenticated, login, logout, getToken } =
    useAuth();
  const api = useMemo(() => createAccountApi(getToken), [getToken]);
  const [profile, setProfile] = useState<Profile>();
  const [addresses, setAddresses] = useState<Address[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const [sessionExpired, setSessionExpired] = useState(false);
  const started = useRef(false);

  useEffect(() => {
    if (!ready || !authenticated || started.current) return;
    started.current = true;
    let active = true;
    (async () => {
      setBusy(true);
      const saved = await api.upsertProfile();
      if (!active) return;
      if (!saved.ok) {
        setBusy(false);
        if (saved.status === 401) setSessionExpired(true);
        else setError(saved.error);
        return;
      }
      setProfile(saved.data);
      const listed = await api.listAddresses();
      if (!active) return;
      if (listed.ok) setAddresses(listed.data);
      else if (listed.status === 401) setSessionExpired(true);
      else setError(listed.error);
      setBusy(false);
    })();
    return () => {
      active = false;
    };
  }, [ready, authenticated, api]);

  const updateProfile = useCallback(
    async (value: ProfileUpdate) => {
      setError(undefined);
      setBusy(true);
      const result = await api.updateProfile(value);
      setBusy(false);
      if (result.ok) {
        setProfile(result.data);
        return true;
      }
      if (result.status === 401) setSessionExpired(true);
      else setError(result.error);
      return false;
    },
    [api],
  );

  const createAddress = useCallback(
    async (value: AddressCreate) => {
      setError(undefined);
      setBusy(true);
      const result = await api.createAddress(value);
      setBusy(false);
      if (result.ok) {
        setAddresses((current) => [...current, result.data]);
        return true;
      }
      if (result.status === 401) setSessionExpired(true);
      else setError(result.error);
      return false;
    },
    [api],
  );

  const deleteAddress = useCallback(
    async (id: string) => {
      setError(undefined);
      setBusy(true);
      const result = await api.deleteAddress(id);
      setBusy(false);
      if (result.ok) {
        setAddresses((current) => current.filter((item) => item.id !== id));
        return true;
      }
      if (result.status === 401) setSessionExpired(true);
      else setError(result.error);
      return false;
    },
    [api],
  );

  if (!configured) {
    return (
      <EmptyState
        title="Cuenta no habilitada"
        message="El inicio de sesión todavía no está configurado en este entorno."
      />
    );
  }

  if (!ready) {
    return (
      <EmptyState
        title="Verificando tu sesión"
        message="Espera un momento mientras comprobamos tu acceso."
      />
    );
  }

  if (sessionExpired) {
    return (
      <EmptyState
        title="Sesión expirada"
        message="Tu sesión caducó por seguridad. Vuelve a iniciar sesión para continuar."
        actionLabel="Iniciar sesión"
        onAction={() => void login()}
      />
    );
  }

  if (!authenticated) {
    return (
      <EmptyState
        title="Inicia sesión"
        message="Accede con tu cuenta para ver y administrar tus datos y direcciones de entrega."
        actionLabel="Iniciar sesión"
        onAction={() => void login()}
      />
    );
  }

  if (!profile) {
    return error ? (
      <EmptyState title="No se pudo cargar tu cuenta" message={error} />
    ) : (
      <EmptyState
        title="Cargando tu cuenta"
        message="Estamos obteniendo tus datos y direcciones."
      />
    );
  }

  return (
    <>
      <AccountDetails
        profile={profile}
        addresses={addresses}
        busy={busy}
        error={error}
        onUpdateProfile={updateProfile}
        onCreateAddress={createAddress}
        onDeleteAddress={deleteAddress}
      />
      <Button
        variant="outlined"
        color="inherit"
        sx={{ mt: 3 }}
        onClick={() => void logout()}
      >
        Cerrar sesión
      </Button>
    </>
  );
}
