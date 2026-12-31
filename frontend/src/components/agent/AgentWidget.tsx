"use client";

import Script from "next/script";
import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { apiClient } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { agentContactEmail, turnstileSiteKey } from "@/config/public";
import agentPrivacy from "@/data/chat-privacy.json";
import SiteIcon from "@/components/layout/SiteIcon";
import styles from "./AgentWidget.module.css";

type ChatMessage = { role: "user" | "assistant"; text: string; status?: "ANSWERED" | "NEEDS_HUMAN" | "FALLBACK" };
type AgentResponse = components["schemas"]["AgentChatResponse"];

declare global {
  interface Window {
    turnstile?: {
      render: (
        target: HTMLElement,
        options: {
          sitekey: string;
          theme: "auto";
          callback: (token: string) => void;
          "error-callback": () => void;
          "expired-callback": () => void;
        },
      ) => string;
      reset: (widgetId?: string) => void;
      remove: (widgetId: string) => void;
    };
  }
}

const MAX_HISTORY = 6;
const DEADLINE_MS = 20_000;

function errorMessage(status: number) {
  if (status === 403) return "No se pudo validar Turnstile. Completa de nuevo la verificación e inténtalo otra vez.";
  if (status === 429) return "Llegaste al límite temporal de mensajes. Espera un momento e inténtalo de nuevo.";
  if (status === 422) return "El agente no está habilitado para este país en la configuración actual.";
  if (status >= 500) return "El agente no está disponible ahora. Puedes volver a intentarlo o consultar el canal de contacto.";
  return "No se pudo enviar el mensaje. Revisa el texto e inténtalo de nuevo.";
}

export default function AgentWidget() {
  const [open, setOpen] = useState(false);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [draft, setDraft] = useState("");
  const [sessionToken, setSessionToken] = useState<string | null>(null);
  const [captchaToken, setCaptchaToken] = useState<string | null>(null);
  const [captchaError, setCaptchaError] = useState(false);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");
  const requiresCaptcha = !sessionToken;
  const panelRef = useRef<HTMLElement>(null);
  const launcherRef = useRef<HTMLButtonElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);
  const captchaRef = useRef<HTMLDivElement>(null);
  const widgetId = useRef<string | null>(null);
  const activeRequest = useRef<AbortController | null>(null);

  const closeWidget = useCallback(() => {
    activeRequest.current?.abort();
    activeRequest.current = null;
    setOpen(false);
    setMessages([]);
    setDraft("");
    setSessionToken(null);
    setCaptchaToken(null);
    setSending(false);
    setError("");
    launcherRef.current?.focus();
  }, []);

  const renderCaptcha = useCallback(() => {
    if (!turnstileSiteKey || !window.turnstile || !captchaRef.current || widgetId.current) return;
    setCaptchaError(false);
    widgetId.current = window.turnstile.render(captchaRef.current, {
      sitekey: turnstileSiteKey,
      theme: "auto",
      callback: (token) => {
        setCaptchaToken(token);
        setCaptchaError(false);
      },
      "error-callback": () => {
        setCaptchaToken(null);
        setCaptchaError(true);
      },
      "expired-callback": () => setCaptchaToken(null),
    });
  }, []);

  useEffect(() => {
    if (!open) {
      return;
    }
    inputRef.current?.focus();
    function closeOnEscape(event: KeyboardEvent) {
      if (event.key === "Escape") closeWidget();
    }
    window.addEventListener("keydown", closeOnEscape);
    if (requiresCaptcha && turnstileSiteKey && window.turnstile) renderCaptcha();
    return () => {
      window.removeEventListener("keydown", closeOnEscape);
      if (widgetId.current && window.turnstile) window.turnstile.remove(widgetId.current);
      widgetId.current = null;
    };
  }, [closeWidget, open, renderCaptcha, requiresCaptcha]);

  useEffect(() => {
    if (open) panelRef.current?.scrollTo({ top: panelRef.current.scrollHeight, behavior: "smooth" });
  }, [messages, error, open]);

  async function sendMessage(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const message = draft.trim();
    if (!message || sending || message.length > 500) return;
    if (!sessionToken && (!turnstileSiteKey || !captchaToken)) {
      setError(turnstileSiteKey ? "Completa la verificación de seguridad para iniciar el chat." : "El chat se habilitará cuando se configure Turnstile.");
      return;
    }

    const history = messages
      .filter((item) => item.role === "user" || item.status !== "FALLBACK")
      .slice(-MAX_HISTORY)
      .map(({ role, text }) => ({ role, text }));
    setSending(true);
    setError("");
    setMessages((current) => [...current, { role: "user", text: message }]);
    setDraft("");
    const controller = new AbortController();
    activeRequest.current = controller;
    const timeout = window.setTimeout(() => {
      controller.abort(new DOMException("El plazo de espera se agotó.", "TimeoutError"));
    }, DEADLINE_MS);
    try {
      const request = apiClient.POST("/api/v1/agent/chat", {
        body: {
          session_token: sessionToken,
          turnstile_token: sessionToken ? null : captchaToken,
          country: "MX",
          message,
          history,
        },
        signal: controller.signal,
      });
      const { data, error: apiError, response } = await request;
      if (!response.ok || apiError || !data) {
        if (response.status === 403 && apiError?.error?.code === "CAPTCHA_FAILED" && sessionToken) {
          setSessionToken(null);
          setCaptchaToken(null);
          setCaptchaError(false);
          throw new Error("La sesión del chat expiró. Completa otra vez la verificación de seguridad y reenvía tu mensaje.");
        }
        throw new Error(errorMessage(response.status));
      }
      const result = data as AgentResponse;
      setSessionToken(result.session_token);
      setMessages((current) => [
        ...current,
        { role: "assistant", text: result.answer, status: result.status },
      ]);
    } catch (cause) {
      if (controller.signal.aborted && controller.signal.reason?.name !== "TimeoutError") return;
      const timedOut = controller.signal.reason?.name === "TimeoutError" ||
        (cause instanceof DOMException && cause.name === "TimeoutError");
      setError(timedOut
        ? "El agente tardó demasiado en responder. Inténtalo de nuevo o consulta el canal de contacto."
        : cause instanceof Error ? cause.message : "No se pudo conectar con el agente.");
      setMessages((current) => current.filter((item, index) => !(index === current.length - 1 && item.role === "user" && item.text === message)));
      setDraft(message);
      if (!sessionToken && widgetId.current && window.turnstile) {
        setCaptchaToken(null);
        window.turnstile.reset(widgetId.current);
      }
    } finally {
      window.clearTimeout(timeout);
      if (activeRequest.current === controller) activeRequest.current = null;
      setSending(false);
    }
  }

  return (
    <>
      <button
        ref={launcherRef}
        className={styles.launcher}
        type="button"
        aria-expanded={open}
        aria-controls="ecoshop-agent-panel"
        onClick={() => (open ? closeWidget() : setOpen(true))}
      >
        <SiteIcon name="leaf" />
        <span>{open ? "Cerrar asistente" : "¿Necesitas ayuda?"}</span>
      </button>
      {open && (
        <section
          ref={panelRef}
          className={styles.panel}
          id="ecoshop-agent-panel"
          role="dialog"
          aria-modal="false"
          aria-labelledby="ecoshop-agent-title"
        >
          <header className={styles.header}>
            <div className={styles.identity}>
              <span className={styles.avatar} aria-hidden="true"><SiteIcon name="leaf" /></span>
              <div><h2 id="ecoshop-agent-title">Asistente EcoShop</h2><p>Ayuda en español</p></div>
            </div>
            <button className={styles.close} type="button" aria-label="Cerrar asistente" onClick={closeWidget}>×</button>
          </header>
          <p className={styles.privacy}>{agentPrivacy.chatPrivacy}</p>
          <div className={styles.transcript} aria-live="polite" aria-relevant="additions text">
            {messages.length === 0 && <p className={styles.welcome}>¡Hola! Puedo ayudarte con productos, su impacto estimado y preguntas frecuentes.</p>}
            {messages.map((item, index) => (
              <article className={item.role === "user" ? styles.userMessage : styles.assistantMessage} key={`${index}-${item.role}`}>
                {item.status === "FALLBACK" && <strong className={styles.fallbackLabel}>Respuesta de respaldo · no verificada</strong>}
                <p>{item.text}</p>
                {item.status === "NEEDS_HUMAN" && <p className={styles.handoffNote}>Puedes contactar al equipo por este canal. Este enlace abre tu correo; no envía una solicitud desde EcoShop.</p>}
                {item.status && item.status !== "ANSWERED" && <a className={styles.contact} href={`mailto:${agentContactEmail}`}>Hablar con una persona<span>{agentContactEmail}</span></a>}
              </article>
            ))}
            {sending && <p className={styles.loading} role="status">El asistente está respondiendo…</p>}
            {error && <p className={styles.error} role="alert">{error}</p>}
          </div>
          {!sessionToken && turnstileSiteKey && <div className={styles.captcha} ref={captchaRef} aria-label="Verificación de seguridad Turnstile" />}
          {!sessionToken && captchaError && <p className={styles.captchaError} role="alert">Turnstile no pudo cargar. Comprueba tu conexión e inténtalo de nuevo.</p>}
          {!sessionToken && !turnstileSiteKey && <p className={styles.configuration} role="status">El asistente estará disponible cuando se configure la clave pública de Turnstile.</p>}
          <form className={styles.composer} onSubmit={sendMessage}>
            <label className={styles.srOnly} htmlFor="agent-message">Escribe tu pregunta</label>
            <textarea
              ref={inputRef}
              id="agent-message"
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              placeholder="Escribe tu pregunta…"
              maxLength={500}
              rows={2}
              disabled={sending || !turnstileSiteKey}
              onKeyDown={(event) => {
                if (event.key === "Enter" && !event.shiftKey) {
                  event.preventDefault();
                  event.currentTarget.form?.requestSubmit();
                }
              }}
            />
            <button type="submit" aria-label="Enviar mensaje" disabled={sending || !draft.trim() || (!sessionToken && (!turnstileSiteKey || !captchaToken))}>
              {sending ? "…" : "Enviar"}
            </button>
          </form>
          <p className={styles.footer}>No se conserva una transcripción como historial. El Backend puede conservar mensajes redactados y métricas de interacción hasta 30 días.</p>
        </section>
      )}
      {open && turnstileSiteKey && <Script src="https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit" strategy="afterInteractive" onReady={renderCaptcha} onError={() => setCaptchaError(true)} />}
    </>
  );
}
