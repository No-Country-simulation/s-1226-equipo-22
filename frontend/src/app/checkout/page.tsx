"use client";

import Link from "next/link";
import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  type FormEvent,
} from "react";
import { useRouter } from "next/navigation";
import { useDemoCart } from "@/components/cart/DemoCart";
import {
  createCheckoutApi,
  formatMoney,
  type Address,
  type AddressCreate,
  type CheckoutRequest,
  type Order,
  type Quote,
} from "@/lib/api/checkout";
import { livePrices } from "@/lib/catalog";
import { useAuth } from "@/providers/AuthProvider";
import styles from "./Checkout.module.css";

export default function CheckoutPage() {
  const cart = useDemoCart();
  const router = useRouter();
  const { configured, ready, authenticated, login, getToken, user } = useAuth();
  const api = useMemo(() => createCheckoutApi(getToken), [getToken]);
  const [addresses, setAddresses] = useState<Address[]>([]);
  const [addressId, setAddressId] = useState("");
  const [quote, setQuote] = useState<Quote>();
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const [recotized, setRecotized] = useState(false);
  const [stockAvailable, setStockAvailable] = useState<Record<string, number>>(
    {},
  );
  const [stockNeedsReview, setStockNeedsReview] = useState(false);
  const [newAddress, setNewAddress] = useState(false);
  const [reload, setReload] = useState(0);
  const [termsAccepted, setTermsAccepted] = useState(false);

  useEffect(() => {
    if (!ready || !authenticated) return;
    let active = true;
    api.listAddresses().then((result) => {
      if (!active) return;
      if (result.ok) {
        const ownCountryAddresses = result.data.filter(
          (item) => item.country === "MX",
        );
        setAddresses(ownCountryAddresses);
        setAddressId((current) => current || ownCountryAddresses[0]?.id || "");
      } else setError(result.error);
    });
    return () => {
      active = false;
    };
  }, [api, ready, authenticated]);

  useEffect(() => {
    if (!cart.lines.length || !addressId || !authenticated) {
      void Promise.resolve().then(() => setQuote(undefined));
      return;
    }
    let active = true;
    void Promise.resolve()
      .then(() => {
        if (active) {
          setLoading(true);
          setError(undefined);
        }
        return api.quote(
          cart.lines.map(({ product, quantity }) => ({
            sku_id: product.skuId ?? product.id,
            quantity,
          })),
          addressId,
        );
      })
      .then(async (result) => {
        if (!active) return;
        if (result.ok) {
          setQuote(result.data);
          setStockAvailable({});
          setStockNeedsReview(false);
        } else {
          setQuote(undefined);
          setError(result.error);
          if (result.code === "INSUFFICIENT_STOCK") {
            setStockNeedsReview(true);
            const currentStock = await livePrices(
              cart.lines.map(({ product }) => product.skuId ?? product.id),
            ).catch(() => []);
            if (active)
              setStockAvailable(
                Object.fromEntries(
                  currentStock.flatMap((item) =>
                    typeof item.available_quantity === "number"
                      ? [[item.sku_id ?? "", item.available_quantity]]
                      : [],
                  ),
                ),
              );
          }
        }
        setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [api, addressId, authenticated, cart.lines, reload]);

  const saveAddress = useCallback(
    async (event: FormEvent<HTMLFormElement>) => {
      event.preventDefault();
      const data = new FormData(event.currentTarget);
      const value: AddressCreate = {
        recipient_name: String(data.get("recipient_name") ?? "").trim(),
        line1: String(data.get("line1") ?? "").trim(),
        line2: String(data.get("line2") ?? "").trim() || undefined,
        city: String(data.get("city") ?? "").trim(),
        state_region: String(data.get("state_region") ?? "").trim(),
        postal_code: String(data.get("postal_code") ?? "").trim(),
        phone: String(data.get("phone") ?? "").trim(),
        country: "MX",
      };
      setBusy(true);
      setError(undefined);
      const result = await api.createAddress(value);
      setBusy(false);
      if (result.ok) {
        setAddresses((current) => [...current, result.data]);
        setAddressId(result.data.id);
        setNewAddress(false);
        setRecotized(false);
      } else setError(result.error);
    },
    [api],
  );

  const pay = useCallback(async () => {
    if (
      !quote ||
      quote.shipping_pending ||
      !addressId ||
      !quote.totals.shipping ||
      !quote.totals.total ||
      !termsAccepted
    )
      return;
    const body: CheckoutRequest = {
      country: "MX",
      items: cart.lines.map(({ product, quantity }) => ({
        sku_id: product.skuId ?? product.id,
        quantity,
      })),
      shipping_address_id: addressId,
      payment_provider: "MERCADO_PAGO",
      expected_items: quote.items.map(
        ({ sku_id, quantity, unit_price, line_total }) => ({
          sku_id,
          quantity,
          unit_price,
          line_total,
        }),
      ),
      expected_shipping: quote.totals.shipping,
      expected_total: { amount: quote.totals.total, currency: quote.currency },
    };
    setBusy(true);
    setError(undefined);
    const serializedBody = JSON.stringify(body);
    let savedAttempt: { body: string; key: string } | undefined;
    try {
      savedAttempt = JSON.parse(
        window.sessionStorage.getItem("ecoshop.checkout.idempotency") ?? "null",
      ) as { body: string; key: string } | undefined;
    } catch {
      savedAttempt = undefined;
    }
    const key =
      savedAttempt?.body === serializedBody && savedAttempt.key
        ? savedAttempt.key
        : crypto.randomUUID();
    window.sessionStorage.setItem(
      "ecoshop.checkout.idempotency",
      JSON.stringify({ body: serializedBody, key }),
    );
    const result = await api.checkout(body, key);
    if (result.ok) {
      window.sessionStorage.removeItem("ecoshop.checkout.idempotency");
      cart.clear();
      const order: Order = result.data;
      if (order.payment?.redirect_url)
        window.location.assign(order.payment.redirect_url);
      else {
        setBusy(false);
        setError(
          "El pedido se creó, pero el proveedor no devolvió un enlace de pago. Consulta el pedido para revisar su estado.",
        );
        router.push(
          `/account/orders/detail?order=${encodeURIComponent(order.id)}`,
        );
      }
      return;
    }
    setBusy(false);
    if (
      result.code === "PRICE_CHANGED" ||
      result.code === "INSUFFICIENT_STOCK"
    ) {
      window.sessionStorage.removeItem("ecoshop.checkout.idempotency");
      setRecotized(true);
      setError(
        result.code === "PRICE_CHANGED"
          ? "Cambió el precio, el envío o el total. Revisa el desglose actualizado y confirma otra vez."
          : result.error,
      );
      if (result.code === "PRICE_CHANGED") setReload((value) => value + 1);
      else {
        setStockNeedsReview(true);
        const currentStock = await livePrices(
          body.items.map((item) => item.sku_id),
        ).catch(() => []);
        setStockAvailable(
          Object.fromEntries(
            currentStock.flatMap((item) =>
              typeof item.available_quantity === "number"
                ? [[item.sku_id ?? "", item.available_quantity]]
                : [],
            ),
          ),
        );
      }
    } else setError(result.error);
  }, [api, addressId, cart, quote, router, termsAccepted]);

  const applyAvailableStock = useCallback(() => {
    for (const [skuId, available] of Object.entries(stockAvailable)) {
      const current = cart.lines.find(
        (line) => (line.product.skuId ?? line.product.id) === skuId,
      )?.quantity;
      if (current !== undefined && available < current)
        cart.setQuantity(skuId, available);
    }
    setStockAvailable({});
    setStockNeedsReview(false);
    setRecotized(true);
    setError(undefined);
    setLoading(true);
    setReload((value) => value + 1);
  }, [cart, stockAvailable]);

  const checkAvailableStock = useCallback(async () => {
    const currentStock = await livePrices(
      cart.lines.map(({ product }) => product.skuId ?? product.id),
    ).catch(() => []);
    const available = Object.fromEntries(
      currentStock.flatMap((item) =>
        typeof item.available_quantity === "number"
          ? [[item.sku_id ?? "", item.available_quantity]]
          : [],
      ),
    );
    setStockAvailable(available);
    if (!Object.keys(available).length)
      setError(
        "No se pudo consultar la disponibilidad. Intenta revisar el stock de nuevo.",
      );
  }, [cart.lines]);

  if (!ready)
    return (
      <main className={`catalog ${styles.page}`}>
        <p role="status">Verificando tu sesión…</p>
      </main>
    );
  if (!configured)
    return (
      <main className={`catalog ${styles.page}`}>
        <h1>Checkout no disponible</h1>
        <p>El inicio de sesión no está configurado en este entorno.</p>
      </main>
    );
  if (!authenticated)
    return (
      <main className={`catalog ${styles.page}`}>
        <h1>Inicia sesión para continuar</h1>
        <p>El checkout requiere una sesión de cliente.</p>
        <button
          className={styles.primary}
          type="button"
          onClick={() => void login()}
        >
          Iniciar sesión
        </button>
      </main>
    );
  if (!cart.lines.length)
    return (
      <main className={`catalog ${styles.page}`}>
        <h1>Tu carrito está vacío</h1>
        <Link href="/catalog">Volver al catálogo</Link>
      </main>
    );

  const accountName = user?.name ?? "";
  const selectedAddress = addresses.find((address) => address.id === addressId);
  const quoteItems = new Map(
    (quote?.items ?? []).map((item) => [item.sku_id, item]),
  );
  return (
    <main className={`catalog ${styles.page}`}>
      <p className={styles.breadcrumb}>
        <Link href="/">Inicio</Link> › <Link href="/cart">Carrito</Link> ›
        Dirección y cotización
      </p>
      <nav className={styles.steps} aria-label="Pasos de compra">
        <span>✓ 1. Carrito</span>
        <strong>2. Dirección y cotización</strong>
        <span>3. Pago y checkout</span>
        <span>4. Confirmación</span>
      </nav>
      <div className={styles.columns}>
        <section className={styles.panel}>
          <h1>Dirección de envío y cotización</h1>
          <p className={styles.intro}>
            Selecciona o agrega una dirección para que el Backend cotice el
            envío y el total.
          </p>
          <h2>1. Datos del destinatario</h2>
          {addresses.length ? (
            <>
              <label className={styles.field}>
                Dirección de entrega
                <select
                  value={addressId}
                  onChange={(event) => {
                    setAddressId(event.target.value);
                    setRecotized(false);
                  }}
                >
                  <option value="">Selecciona una dirección</option>
                  {addresses.map((address) => (
                    <option key={address.id} value={address.id}>
                      {address.recipient_name} · {address.line1}, {address.city}
                    </option>
                  ))}
                </select>
              </label>
              {selectedAddress && (
                <p className={styles.addressSummary}>
                  {selectedAddress.recipient_name} · {selectedAddress.phone}
                  <br />
                  {selectedAddress.line1}
                  {selectedAddress.line2
                    ? `, ${selectedAddress.line2}`
                    : ""}, {selectedAddress.city},{" "}
                  {selectedAddress.state_region} · {selectedAddress.postal_code}
                  <br />
                  {user?.email}
                </p>
              )}
            </>
          ) : (
            <p className={styles.notice}>
              Agrega una dirección para cotizar el envío.
            </p>
          )}
          <button
            className={styles.secondary}
            type="button"
            onClick={() => setNewAddress((value) => !value)}
          >
            {newAddress
              ? "Cancelar"
              : addresses.length
                ? "+ Agregar dirección"
                : "+ Agregar nueva dirección"}
          </button>
          {newAddress && (
            <form className={styles.form} onSubmit={saveAddress}>
              <h3>Nueva dirección · México</h3>
              <label>
                Nombre completo
                <input
                  name="recipient_name"
                  defaultValue={accountName}
                  required
                  maxLength={120}
                />
              </label>
              <label>
                Calle y número
                <input name="line1" required maxLength={200} />
              </label>
              <label>
                Información adicional (opcional)
                <input name="line2" maxLength={200} />
              </label>
              <div className={styles.formGrid}>
                <label>
                  Colonia / ciudad
                  <input name="city" required maxLength={120} />
                </label>
                <label>
                  Estado
                  <input name="state_region" required maxLength={120} />
                </label>
                <label>
                  Código postal
                  <input name="postal_code" required maxLength={20} />
                </label>
                <label>
                  Teléfono
                  <input name="phone" type="tel" required maxLength={30} />
                </label>
              </div>
              <button className={styles.primary} type="submit" disabled={busy}>
                Guardar y cotizar
              </button>
            </form>
          )}
          {addressId && (
            <section className={styles.shipping}>
              <h2>2. Método de envío</h2>
              <p>
                El costo de envío se cotiza en tiempo real por el Backend según
                tu dirección y los productos.
              </p>
              {loading && <p role="status">Actualizando cotización…</p>}
              {quote && (
                <p className={styles.shippingPrice}>
                  Envío cotizado{" "}
                  <strong>
                    {formatMoney(quote.totals.shipping, quote.currency)}
                  </strong>
                </p>
              )}
            </section>
          )}
          <section className={styles.payment}>
            <h2>3. Método de pago</h2>
            <strong>Mercado Pago (Checkout Pro)</strong>
            <p>
              Serás redirigido de manera segura a Mercado Pago. El estado del
              pago se confirmará consultando al Backend.
            </p>
            <label className={styles.terms}>
              <input
                type="checkbox"
                checked={termsAccepted}
                onChange={(event) => setTermsAccepted(event.target.checked)}
              />{" "}
              Acepto los{" "}
              <Link href="/information#aviso">
                Términos de uso y el Aviso de privacidad
              </Link>{" "}
              de EcoShop México.
            </label>
          </section>
        </section>
        <aside className={styles.panel} aria-label="Resumen de cotización">
          <h2>Resumen de cotización</h2>
          <ul className={styles.items}>
            {cart.lines.map(({ product, quantity }) => {
              const skuId = product.skuId ?? product.id;
              const item = quoteItems.get(skuId);
              const available = stockAvailable[skuId];
              return (
                <li key={skuId}>
                  <div>
                    <strong>
                      {product.name} ({product.brand}) × {quantity}
                    </strong>
                    <span>
                      {item
                        ? `${formatMoney(item.unit_price, quote?.currency ?? "MXN")} c/u · ${formatMoney(item.line_total, quote?.currency ?? "MXN")}`
                        : "Consultando precio…"}
                    </span>
                  </div>
                  {available !== undefined && (
                    <p className={styles.stockNotice}>
                      {available
                        ? `Ahora hay ${available} ${available === 1 ? "unidad disponible" : "unidades disponibles"}.`
                        : "Este producto ya no tiene unidades disponibles."}
                    </p>
                  )}
                </li>
              );
            })}
          </ul>
          <p className={styles.amount}>
            <span>Subtotal productos</span>
            <strong>
              {formatMoney(quote?.totals.items, quote?.currency ?? "MXN")}
            </strong>
          </p>
          <p className={styles.amount}>
            <span>Costo de envío</span>
            <strong>
              {quote?.shipping_pending || !quote
                ? "Por calcular"
                : formatMoney(quote.totals.shipping, quote.currency)}
            </strong>
          </p>
          <p className={styles.total}>
            <span>Total de la cotización</span>
            <strong>
              {formatMoney(quote?.totals.total, quote?.currency ?? "MXN")}
            </strong>
          </p>
          <section className={styles.impact}>
            <h3>Impacto ambiental estimado</h3>
            <strong>
              {quote?.impact_summary.footprint_kg_co2e
                ? `${quote.impact_summary.footprint_kg_co2e} kg CO₂e`
                : "No disponible"}
            </strong>
            <p>
              {quote?.impact_summary.method_note ??
                "El impacto lo determina el Backend."}
            </p>
          </section>
          {error && (
            <p role="alert" className={styles.error}>
              {error}
            </p>
          )}
          {stockNeedsReview && (
            <button
              className={styles.secondary}
              type="button"
              onClick={() =>
                Object.keys(stockAvailable).length
                  ? applyAvailableStock()
                  : void checkAvailableStock()
              }
            >
              {Object.keys(stockAvailable).length
                ? "Actualizar cantidades al stock actual"
                : "Volver a consultar disponibilidad"}
            </button>
          )}
          <button
            className={styles.primary}
            type="button"
            disabled={
              busy ||
              loading ||
              stockNeedsReview ||
              !quote ||
              quote.shipping_pending ||
              !addressId ||
              !termsAccepted
            }
            onClick={() => void pay()}
          >
            {busy
              ? "Preparando pago…"
              : recotized
                ? "Confirmar nuevos importes y pagar →"
                : "Continuar al pago →"}
          </button>
          <small>
            Al confirmar, el Backend vuelve a validar precio, stock y envío
            antes de crear tu pedido.
          </small>
        </aside>
      </div>
      <Link className={styles.back} href="/cart">
        ← Regresar al carrito
      </Link>
    </main>
  );
}
