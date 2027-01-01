"use client";

import { useState, type FormEvent } from "react";
import Link from "next/link";
import type { components } from "@/lib/api/schema";
import { EmptyState } from "@/components/feedback/EmptyState/EmptyState";
import styles from "./AccountDetails.module.css";

type Profile = components["schemas"]["Profile"];
type Address = components["schemas"]["Address"];
type AddressCreate = components["schemas"]["AddressCreate"];
type ProfileUpdate = components["schemas"]["ProfileUpdate"];

type Props = {
  profile: Profile;
  addresses: Address[];
  busy?: boolean;
  error?: string;
  onUpdateProfile: (value: ProfileUpdate) => Promise<boolean>;
  onCreateAddress: (value: AddressCreate) => Promise<boolean>;
  onDeleteAddress: (id: string) => Promise<boolean>;
};

const addressFields = [
  { name: "recipient_name", label: "Destinatario", maxLength: 120 },
  { name: "line1", label: "Calle y número", maxLength: 200 },
  { name: "line2", label: "Información adicional", maxLength: 200, optional: true },
  { name: "city", label: "Ciudad o municipio", maxLength: 120 },
  { name: "state_region", label: "Estado", maxLength: 120 },
  { name: "postal_code", label: "Código postal", maxLength: 20 },
  { name: "phone", label: "Teléfono", type: "tel", maxLength: 30 },
] as const;

// Presentation only. The caller owns data loading, persistence and errors.
export function AccountDetails({
  profile, addresses, busy = false, error,
  onUpdateProfile, onCreateAddress, onDeleteAddress,
}: Props) {
  const [tab, setTab] = useState<"addresses" | "profile">("addresses");
  const [adding, setAdding] = useState(false);
  const [deleting, setDeleting] = useState<string | null>(null);

  async function submitAddress(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const value: AddressCreate = {
      recipient_name: String(data.get("recipient_name") ?? "").trim(),
      line1: String(data.get("line1") ?? "").trim(),
      line2: String(data.get("line2") ?? "").trim(),
      city: String(data.get("city") ?? "").trim(),
      state_region: String(data.get("state_region") ?? "").trim(),
      postal_code: String(data.get("postal_code") ?? "").trim(),
      phone: String(data.get("phone") ?? "").trim(),
      country: "MX",
    };
    if (await onCreateAddress(value)) setAdding(false);
  }

  async function submitProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const display_name = String(data.get("display_name") ?? "").trim();
    if (display_name) await onUpdateProfile({ display_name });
  }

  async function confirmDelete(id: string) {
    if (await onDeleteAddress(id)) setDeleting(null);
  }

  return (
    <section className={styles.account} aria-label="Cuenta de cliente">
      <header className={styles.header}>
        <h1>Hola, {profile.display_name || profile.email}</h1>
        <p>{profile.email}</p>
        <Link className={styles.ordersLink} href="/account/orders">Ver historial de pedidos</Link>
        <Link className={styles.ordersLink} href="/operations">Panel de operaciones</Link>
        <nav aria-label="Datos de cuenta" className={styles.tabs}>
          <button type="button" aria-current={tab === "addresses" ? "page" : undefined}
            onClick={() => setTab("addresses")}>Mis direcciones</button>
          <button type="button" aria-current={tab === "profile" ? "page" : undefined}
            onClick={() => setTab("profile")}>Datos de cuenta</button>
        </nav>
      </header>
      {error && <p role="alert" className={styles.error}>{error}</p>}
      <div className={styles.columns}>
        <section className={styles.panel}>
          {tab === "profile" ? (
            <>
              <h2>Datos de cuenta</h2>
              <form onSubmit={submitProfile} className={styles.form}>
                <label>Nombre visible
                  <input name="display_name" defaultValue={profile.display_name ?? ""}
                    required maxLength={120} pattern={".*\\S.*"} />
                </label>
                <label>Correo electrónico
                  <input value={profile.email} readOnly />
                </label>
                <button disabled={busy} type="submit">Guardar cambios</button>
              </form>
            </>
          ) : (
            <>
              <h2>Mis direcciones de entrega</h2>
              <p>Administra tus direcciones de envío en México.</p>
              {!adding && <button className={styles.primary} type="button" disabled={busy}
                onClick={() => setAdding(true)}>+ Agregar nueva dirección</button>}
              {adding && (
                <form onSubmit={submitAddress} className={styles.form}>
                  <h3>Nueva dirección</h3>
                  {addressFields.map((field) => (
                    <label key={field.name}>{field.label}
                      <input name={field.name}
                        type={"type" in field ? field.type : "text"}
                        required={! ("optional" in field)}
                        pattern={"optional" in field ? undefined : ".*\\S.*"}
                        maxLength={"maxLength" in field ? field.maxLength : undefined} />
                    </label>
                  ))}
                  <div className={styles.actions}>
                    <button className={styles.primary} disabled={busy} type="submit">Guardar dirección</button>
                    <button disabled={busy} type="button" onClick={() => setAdding(false)}>Cancelar</button>
                  </div>
                </form>
              )}
              {addresses.length === 0 && !adding && (
                <EmptyState title="Sin direcciones" message="Agrega una dirección para tus entregas." />
              )}
              <div className={styles.list}>
                {addresses.map((address) => (
                  <article className={styles.card} key={address.id}>
                    <h3>{address.recipient_name}</h3>
                    <p>{address.line1}</p>
                    {address.line2 && <p>{address.line2}</p>}
                    <p>{address.city}, {address.state_region} · {address.postal_code}</p>
                    <p>País: {address.country} · Teléfono: {address.phone}</p>
                    {deleting === address.id ? (
                      <div className={styles.actions}>
                        <span>¿Eliminar esta dirección?</span>
                        <button type="button" disabled={busy} onClick={() => confirmDelete(address.id)}>Confirmar eliminación</button>
                        <button type="button" disabled={busy} onClick={() => setDeleting(null)}>Cancelar</button>
                      </div>
                    ) : (
                      <button type="button" disabled={busy} onClick={() => setDeleting(address.id)}>Eliminar</button>
                    )}
                  </article>
                ))}
              </div>
            </>
          )}
        </section>
        <aside className={styles.panel}>
          <h2>Direcciones en México</h2>
          <div className={styles.note}>
            <h3>Datos de entrega</h3>
            <p>Incluye el nombre del destinatario, calle y número, ciudad, estado, código postal y teléfono.</p>
          </div>
          <div className={styles.note}>
            <h3>Compra</h3>
            <p>Las direcciones guardadas están disponibles para seleccionar durante la compra.</p>
          </div>
        </aside>
      </div>
    </section>
  );
}
