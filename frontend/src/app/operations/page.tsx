"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { WorkspaceLayout } from "@/components/workspace/WorkspaceLayout";
import { useAuth } from "@/providers/AuthProvider";
import {
  createOperationsApi, type BrandOrder, type Certification, type CertificationReview,
  type SupportRequest,
} from "@/lib/api/operations";
import styles from "./operations.module.css";

const sections = [
  { id: "shipments", label: "Envíos por marca" },
  { id: "certifications", label: "Revisión de certificaciones" },
  { id: "support", label: "Contacto humano" },
] as const;
type Section = typeof sections[number]["id"];
const reasons = [
  ["ILLEGIBLE", "Documento ilegible"],
  ["EXPIRED_DOCUMENT", "Documento vencido"],
  ["NOT_MATCHING_BRAND", "No coincide con la marca"],
  ["NOT_MATCHING_TYPE", "No coincide con el tipo"],
  ["OTHER", "Otro motivo"],
] as const;
const nextStatus: Record<string, "PROCESSING" | "SHIPPED" | "DELIVERED" | undefined> = {
  PENDING: "PROCESSING", PROCESSING: "SHIPPED", SHIPPED: "DELIVERED",
};
const statusLabel: Record<string, string> = {
  PENDING: "Pendiente", PROCESSING: "En preparación", SHIPPED: "Enviado",
  DELIVERED: "Entregado", CANCELLED: "Cancelado", PAID: "Pagado", REFUNDED: "Reembolsado",
};

export default function OperationsPage() {
  const auth = useAuth();
  return <OperationsContent key={auth.authenticated ? auth.user?.sub ?? "authenticated" : "anonymous"} />;
}

function OperationsContent() {
  const auth = useAuth();
  const api = useMemo(() => createOperationsApi(auth.getToken), [auth.getToken]);
  const [access, setAccess] = useState<Section[] | null>(null);
  const [section, setSection] = useState<Section>("shipments");
  const [orders, setOrders] = useState<BrandOrder[]>([]);
  const [certs, setCerts] = useState<Certification[]>([]);
  const [requests, setRequests] = useState<SupportRequest[]>([]);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [selected, setSelected] = useState<string | null>(null);
  const [documentUrl, setDocumentUrl] = useState("");
  const [reviewed, setReviewed] = useState(false);
  const [decision, setDecision] = useState<"APPROVE" | "REJECT">("APPROVE");
  const [reason, setReason] = useState("");
  const [explanation, setExplanation] = useState("");
  const [reply, setReply] = useState("");
  const [closureKey, setClosureKey] = useState("");
  const [tracking, setTracking] = useState("");

  const load = useCallback(async () => {
    const [brand, certification, support] = await Promise.all([
      api.brandOrders(), api.certifications(), api.support(),
    ]);
    const permitted: Section[] = [];
    const failures: string[] = [];
    if (brand.ok) { permitted.push("shipments"); setOrders(brand.data); }
    else if (brand.status !== 403) failures.push(brand.error);
    if (certification.ok) { permitted.push("certifications"); setCerts(certification.data); }
    else if (certification.status !== 403) failures.push(certification.error);
    if (support.ok) { permitted.push("support"); setRequests(support.data); }
    else if (support.status !== 403) failures.push(support.error);
    setAccess(permitted);
    setSection(current => permitted.includes(current) ? current : permitted[0] ?? current);
    setError(failures[0] ?? "");
  }, [api]);

  useEffect(() => {
    if (auth.ready && auth.authenticated) void Promise.resolve().then(load);
  }, [auth.ready, auth.authenticated, load]);

  function select(id: string | null) {
    setSelected(id); setDocumentUrl(""); setReviewed(false); setDecision("APPROVE");
    setReason(""); setExplanation(""); setReply(""); setTracking("");
    setClosureKey(id ? crypto.randomUUID() : ""); setError(""); setNotice("");
  }
  async function mutate(action: () => Promise<{ ok: true } | { ok: false; error: string }>) {
    setBusy(true); setError(""); setNotice("");
    const result = await action();
    if (result.ok) { select(null); setNotice("Operación registrada."); await load(); }
    else setError(result.error);
    setBusy(false);
  }
  async function openDocument(id: string) {
    setBusy(true); setError("");
    const result = await api.document(id);
    if (result.ok) setDocumentUrl(result.data.url);
    else setError(result.error);
    setBusy(false);
  }
  function submitReview(id: string) {
    let body: CertificationReview;
    if (decision === "APPROVE") body = { decision };
    else {
      if (reason === "OTHER" && explanation.trim()) body = { decision, reason, explanation: explanation.trim() };
      else if (reason === "ILLEGIBLE" || reason === "EXPIRED_DOCUMENT" ||
        reason === "NOT_MATCHING_BRAND" || reason === "NOT_MATCHING_TYPE") body = { decision, reason };
      else { setError("Selecciona un motivo y completa la explicación si corresponde."); return; }
    }
    void mutate(() => api.review(id, body));
  }

  if (!auth.configured) return <div className={styles.page}><h1>Panel de operaciones</h1><p>El inicio de sesión no está configurado.</p></div>;
  if (!auth.ready) return <div className={styles.page}><p role="status">Verificando sesión…</p></div>;
  if (!auth.authenticated) return <div className={styles.page}><h1>Panel de operaciones</h1><button onClick={() => void auth.login()}>Iniciar sesión</button></div>;
  if (!access) return <div className={styles.page}><p role="status">Consultando permisos…</p></div>;
  if (!access.length) return <div className={styles.page}><h1>Panel de operaciones</h1><p role={error ? "alert" : "status"}>{error || "No tienes permisos para acceder a estas operaciones."}</p><button onClick={() => void load()}>Reintentar</button></div>;
  return (
    <div className={styles.page}>
      <WorkspaceLayout title="Panel de operaciones" currentPath={`/operations#${section}`}
        links={sections.filter(s => access.includes(s.id)).map(s => ({ href: `/operations#${s.id}`, label: s.label }))}
        onNavigate={(href) => {
          const target = sections.find(s => href === `/operations#${s.id}`);
          if (target) { setSection(target.id); select(null); }
        }}>
        {error && <p role="alert">{error}</p>}
        {notice && <p role="status">{notice}</p>}
        {section === "shipments" && <section><h2>Envíos por marca</h2>
          {!orders.length && <p>No hay pedidos disponibles.</p>}
          {orders.map(order => {
            const shipment = order.fulfillment;
            const next = nextStatus[shipment.status];
            return <article className={styles.card} key={shipment.id}>
              <h3>{order.order_number} · {shipment.brand_name}</h3>
              <p>Pedido: {statusLabel[order.status] ?? order.status} · Envío: {statusLabel[shipment.status] ?? shipment.status}</p>
              <ul>{order.items.map(item => <li key={item.sku_id}>{item.name} · {item.quantity}</li>)}</ul>
              {shipment.tracking_code && <p>Seguimiento: {shipment.tracking_code}</p>}
              {next && order.status === "PAID" && (selected === shipment.id ? <div className={styles.form}>
                {next === "SHIPPED" && <label>Código de seguimiento (opcional)<input value={tracking} onChange={e => setTracking(e.target.value)} /></label>}
                <button disabled={busy} onClick={() => void mutate(() => api.updateShipment(shipment.id, next, next === "SHIPPED" ? tracking.trim() || undefined : undefined))}>Confirmar {statusLabel[next]}</button>
                <button disabled={busy} onClick={() => select(null)}>Cancelar</button>
              </div> : <button onClick={() => select(shipment.id)}>Avanzar a {statusLabel[next]}</button>)}
            </article>;
          })}
        </section>}
        {section === "certifications" && <section><h2>Certificaciones pendientes</h2>
          {!certs.length && <p>No hay certificaciones pendientes.</p>}
          {certs.map(cert => <article className={styles.card} key={cert.id}>
            <h3>{cert.type} · {cert.certificate_number ?? cert.id}</h3>
            <p>Marca: {cert.brand_id} · Emisor: {cert.issuer ?? "Sin informar"} · Vigencia: {cert.valid_until ?? "Sin informar"}</p>
            {selected !== cert.id ? <button onClick={() => select(cert.id)}>Revisar</button> : <div className={styles.form}>
              <button disabled={busy} onClick={() => void openDocument(cert.id)}>Solicitar documento temporal</button>
              {documentUrl && <><a href={documentUrl} target="_blank" rel="noreferrer">Abrir documento privado</a>
                <label><input type="checkbox" checked={reviewed} onChange={e => setReviewed(e.target.checked)} /> He revisado el documento</label></>}
              <label>Decisión<select value={decision} onChange={e => setDecision(e.target.value as "APPROVE" | "REJECT")}>
                <option value="APPROVE">Aprobar</option><option value="REJECT">Rechazar</option>
              </select></label>
              {decision === "REJECT" && <><label>Motivo<select value={reason} onChange={e => setReason(e.target.value)}>
                <option value="">Seleccionar</option>{reasons.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
              </select></label>{reason === "OTHER" && <label>Explicación<textarea value={explanation} onChange={e => setExplanation(e.target.value)} /></label>}</>}
              <button disabled={busy || !reviewed || (decision === "REJECT" && (!reason || (reason === "OTHER" && !explanation.trim())))} onClick={() => submitReview(cert.id)}>Registrar decisión</button>
              <button disabled={busy} onClick={() => select(null)}>Cancelar</button>
            </div>}
          </article>)}
        </section>}
        {section === "support" && <section><h2>Solicitudes de contacto</h2>
          {!requests.length && <p>No hay solicitudes disponibles.</p>}
          {requests.map(request => <article className={styles.card} key={request.id}>
            <h3>{request.name} · {request.status === "OPEN" ? "Abierta" : "Cerrada"}</h3>
            <p>{request.email}</p><p className={styles.message}>{request.message}</p>
            {request.status === "OPEN" && (selected === request.id ? <div className={styles.form}>
              <label>Respuesta por correo<textarea value={reply} onChange={e => setReply(e.target.value)} /></label>
              <button disabled={busy || !reply.trim()} onClick={() => void mutate(() => api.close(request.id, { response: reply.trim(), idempotency_key: closureKey }))}>Cerrar y encolar respuesta</button>
              <button disabled={busy} onClick={() => select(null)}>Cancelar</button>
            </div> : <button onClick={() => select(request.id)}>Responder y cerrar</button>)}
          </article>)}
        </section>}
      </WorkspaceLayout>
    </div>
  );
}
