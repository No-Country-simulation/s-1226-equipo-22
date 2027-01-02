"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { WorkspaceLayout } from "@/components/workspace/WorkspaceLayout";
import { ProductImage } from "@/components/ProductImage/ProductImage";
import { imageKitEndpoint } from "@/config/public";
import { useAuth } from "@/providers/AuthProvider";
import {
  createCatalogAdminApi,
  type BrandView,
  type Category,
  type ImageInput,
  type ImpactResult,
  type ProductView,
} from "@/lib/api/catalog-admin";
import type { components } from "@/lib/api/schema";
import type { ApiResult } from "@/lib/api/account";
import styles from "./workspace.module.css";

type Schemas = components["schemas"];
type WorkspaceRole = "platform" | "brand" | "registration";
type Section = "brands" | "products" | "shipping";
type FormEvent = React.FormEvent<HTMLFormElement>;

const statusText: Record<BrandView["status"], string> = {
  PENDING_APPROVAL: "Pendiente de aprobación",
  ACTIVE: "Activa",
  REJECTED: "Rechazada",
  SUSPENDED: "Suspendida",
};
const productStatus: Record<ProductView["status"], string> = {
  DRAFT: "Borrador",
  ACTIVE: "Publicado",
  ARCHIVED: "Archivado",
};
const transportOptions: Array<{ value: NonNullable<Schemas["ImpactInputs"]["transport_mode"]>; label: string }> = [
  { value: "ROAD", label: "Terrestre" },
  { value: "SEA", label: "Marítimo" },
  { value: "AIR", label: "Aéreo" },
  { value: "RAIL", label: "Ferroviario" },
];

function parseMaterials(value: string): Schemas["MaterialInput"][] {
  return value.split("\n").map(line => line.trim()).filter(Boolean).map(line => {
    const [material_code, amount] = line.split(",").map(part => part.trim());
    const mass_kg = Number(amount);
    if (!material_code || !Number.isFinite(mass_kg) || mass_kg <= 0) {
      throw new Error("Cada material debe usar el formato CÓDIGO,kg y una masa mayor que cero.");
    }
    return { material_code: material_code.toUpperCase(), mass_kg };
  });
}

function showResult<T>(result: ApiResult<T>, onSuccess: (data: T) => void, setError: (value: string) => void) {
  if (result.ok) onSuccess(result.data);
  else setError(result.error);
}

export default function WorkspacePage() {
  const auth = useAuth();
  return <WorkspaceContent key={auth.authenticated ? auth.user?.sub ?? "authenticated" : "anonymous"} />;
}

function WorkspaceContent() {
  const auth = useAuth();
  const api = useMemo(() => createCatalogAdminApi(auth.getToken), [auth.getToken]);
  const [role, setRole] = useState<WorkspaceRole | null>(null);
  const [brand, setBrand] = useState<BrandView | null>(null);
  const [brands, setBrands] = useState<BrandView[]>([]);
  const [selectedBrand, setSelectedBrand] = useState("");
  const [products, setProducts] = useState<ProductView[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [section, setSection] = useState<Section>("products");
  const [selectedProduct, setSelectedProduct] = useState<ProductView | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [ownerInvitation, setOwnerInvitation] = useState("");

  const loadWorkspace = useCallback(async () => {
    setError("");
    const [platform, profile, categoryResult] = await Promise.all([
      api.listPlatformBrands(), api.getBrandProfile(), api.categories(),
    ]);
    if (categoryResult.ok) setCategories(categoryResult.data.categories ?? []);
    if (platform.ok) {
      setRole("platform");
      setBrands(platform.data);
      setSelectedBrand(current => current && platform.data.some(item => item.id === current)
        ? current : platform.data[0]?.id ?? "");
      return;
    }
    if (platform.status !== 403 && platform.status !== 404) {
      setError(platform.error);
      return;
    }
    if (profile.ok) {
      setRole("brand");
      setBrand(profile.data);
      return;
    }
    if (profile.status === 403 || profile.status === 404) {
      setRole("registration");
      return;
    }
    setError(profile.error);
  }, [api]);

  const loadProducts = useCallback(async () => {
    if (role === "platform" && selectedBrand) {
      const result = await api.listPlatformProducts(selectedBrand);
      if (result.ok) setProducts(result.data);
      else setError(result.error);
    } else if (role === "brand") {
      const result = await api.listBrandProducts();
      if (result.ok) setProducts(result.data);
      else setError(result.error);
    }
  }, [api, role, selectedBrand]);

  useEffect(() => {
    if (auth.ready && auth.authenticated) void Promise.resolve().then(loadWorkspace);
  }, [auth.ready, auth.authenticated, loadWorkspace]);
  useEffect(() => {
    if (role === "platform" || role === "brand") void Promise.resolve().then(loadProducts);
  }, [role, loadProducts]);

  async function refreshProducts() {
    setSelectedProduct(null);
    await loadProducts();
  }

  async function submitRegistration(event: FormEvent) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setBusy(true); setError(""); setNotice("");
    const result = await api.registerBrand({
      name: String(form.get("name") ?? "").trim(),
      slug: String(form.get("slug") ?? "").trim() || undefined,
      description: String(form.get("description") ?? "").trim() || undefined,
    });
    if (result.ok) {
      setBrand(result.data); setRole("brand"); setNotice("Solicitud de empresa enviada. La plataforma debe aprobarla antes de publicar productos.");
    } else setError(result.error);
    setBusy(false);
  }

  async function submitPlatformBrand(event: FormEvent) {
    event.preventDefault();
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    setBusy(true); setError(""); setNotice(""); setOwnerInvitation("");
    const result = await api.createPlatformBrand({
      name: String(form.get("name") ?? "").trim(),
      slug: String(form.get("slug") ?? "").trim() || undefined,
      description: String(form.get("description") ?? "").trim() || undefined,
      owner_email: String(form.get("owner_email") ?? "").trim(),
    });
    if (result.ok) {
      setOwnerInvitation(result.data.owner_invitation?.token ?? "");
      setNotice(`Se creó ${result.data.brand.name}. Comparte la invitación con la persona propietaria.`);
      formElement.reset();
      await loadWorkspace();
    } else setError(result.error);
    setBusy(false);
  }

  async function transitionBrand(target: BrandView["status"]) {
    if (!selectedBrand) return;
    setBusy(true); setError(""); setNotice("");
    const result = await api.updatePlatformBrand(selectedBrand, { status: target });
    if (result.ok) {
      setBrands(current => current.map(item => item.id === result.data.id ? result.data : item));
      setNotice(`Estado actualizado: ${statusText[result.data.status]}.`);
    } else setError(result.error);
    setBusy(false);
  }

  if (!auth.configured) return <main className={styles.page}><h1>Espacio de catálogo</h1><p>El inicio de sesión no está configurado.</p></main>;
  if (!auth.ready) return <main className={styles.page}><p role="status">Verificando sesión…</p></main>;
  if (!auth.authenticated) return <main className={styles.page}><section className={styles.signIn}><p className={styles.eyebrow}>ECOSHOP · GESTIÓN</p><h1>Espacio de catálogo</h1><p>Administra marcas y productos desde un espacio seguro.</p><button className={styles.primary} onClick={() => void auth.login()}>Iniciar sesión</button></section></main>;
  if (!role) return <main className={styles.page}><p role={error ? "alert" : "status"}>{error || "Cargando tu espacio de trabajo…"}</p>{error && <button onClick={() => void loadWorkspace()}>Reintentar</button>}</main>;

  const links = role === "platform"
    ? [{ href: "/workspace#brands", label: "Empresas" }, { href: "/workspace#products", label: "Productos" }]
    : role === "brand"
      ? [{ href: "/workspace#products", label: "Productos" }, { href: "/workspace#shipping", label: "Perfil de marca" }]
      : [];
  const currentPath = `/workspace#${section}`;
  const selectedBrandValue = brands.find(item => item.id === selectedBrand);

  return <div className={styles.page}>
    <WorkspaceLayout title={role === "platform" ? "Catálogo de plataforma" : role === "brand" ? "Espacio de marca" : "Registro de empresa"}
      links={links} currentPath={currentPath} onNavigate={href => {
        const target = href.endsWith("#brands") ? "brands" : href.endsWith("#shipping") ? "shipping" : "products";
        setSection(target); setError(""); setNotice(""); setSelectedProduct(null);
      }}>
      {error && <p className={styles.alert} role="alert">{error}</p>}
      {notice && <p className={styles.notice} role="status">{notice}</p>}
      {role === "registration" && <section className={styles.panel}>
        <p className={styles.eyebrow}>REGISTRO DE EMPRESA</p><h2>Solicita un espacio de marca</h2>
        <p className={styles.intro}>Tu marca quedará pendiente de aprobación. Mientras tanto, puedes preparar el registro; la publicación se habilita cuando la plataforma apruebe la empresa.</p>
        <form className={styles.form} onSubmit={submitRegistration}>
          <label>Nombre de la empresa<input name="name" required maxLength={120} /></label>
          <label>Identificador web <span>(opcional)</span><input name="slug" pattern="[a-z0-9]+(?:-[a-z0-9]+)*" placeholder="se-deriva-del-nombre" /></label>
          <label>Descripción<textarea name="description" rows={4} maxLength={2000} /></label>
          <button className={styles.primary} disabled={busy}>{busy ? "Enviando…" : "Enviar solicitud"}</button>
        </form>
      </section>}

      {role === "platform" && section === "brands" && <section className={styles.stack}>
        <div className={styles.heading}><div><p className={styles.eyebrow}>PLATAFORMA</p><h2>Empresas</h2><p>Revisa el estado y habilita marcas para publicar productos.</p></div><span className={styles.count}>{brands.length} empresas</span></div>
        {ownerInvitation && <div className={styles.invitation} role="status"><strong>Token de invitación de un solo uso</strong><code>{ownerInvitation}</code><p>Compártelo con la persona propietaria de forma segura antes de cerrar esta sesión.</p><button type="button" onClick={() => { void navigator.clipboard.writeText(ownerInvitation).then(() => setNotice("Token copiado al portapapeles.")); }}>Copiar token</button></div>}
        <div className={styles.columns}>
          <section className={styles.panel} aria-labelledby="brand-list-heading">
            <h3 id="brand-list-heading">Solicitudes y marcas</h3>
            {brands.length === 0 ? <p className={styles.empty}>Todavía no hay empresas registradas.</p> : <ul className={styles.brandList}>
              {brands.map(item => <li key={item.id}><button className={selectedBrand === item.id ? styles.selectedBrand : ""} onClick={() => { setSelectedBrand(item.id); setSection("brands"); }}>
                <span><strong>{item.name}</strong><small>/{item.slug}</small></span><span className={`${styles.status} ${styles[item.status.toLowerCase()]}`}>{statusText[item.status]}</span>
              </button></li>)}
            </ul>}
          </section>
          <section className={styles.panel} aria-labelledby="brand-action-heading">
            <h3 id="brand-action-heading">{selectedBrandValue ? selectedBrandValue.name : "Registrar empresa"}</h3>
            {selectedBrandValue ? <>
              <p className={styles.meta}>Identificador: /{selectedBrandValue.slug}</p>
              <p>{selectedBrandValue.description || "Sin descripción."}</p>
              <p className={styles.statusLine}>Estado actual: <strong>{statusText[selectedBrandValue.status]}</strong></p>
              <div className={styles.actions}>
                {selectedBrandValue.status === "PENDING_APPROVAL" && <><button className={styles.primary} disabled={busy} onClick={() => void transitionBrand("ACTIVE")}>Aprobar empresa</button><button disabled={busy} onClick={() => void transitionBrand("REJECTED")}>Rechazar</button></>}
                {selectedBrandValue.status === "ACTIVE" && <button disabled={busy} onClick={() => void transitionBrand("SUSPENDED")}>Suspender</button>}
                {selectedBrandValue.status === "SUSPENDED" && <button className={styles.primary} disabled={busy} onClick={() => void transitionBrand("ACTIVE")}>Reactivar</button>}
              </div>
            </> : <form className={styles.form} onSubmit={submitPlatformBrand}>
              <p className={styles.intro}>Crea una marca activa e invita a su persona propietaria. El token de invitación aparece una sola vez.</p>
              <label>Nombre de la empresa<input name="name" required maxLength={120} /></label>
              <label>Identificador web <span>(opcional)</span><input name="slug" pattern="[a-z0-9]+(?:-[a-z0-9]+)*" /></label>
              <label>Correo de la persona propietaria<input name="owner_email" type="email" required /></label>
              <label>Descripción<textarea name="description" rows={3} maxLength={2000} /></label>
              <button className={styles.primary} disabled={busy}>{busy ? "Creando…" : "Crear empresa"}</button>
            </form>}
          </section>
        </div>
      </section>}

      {role === "brand" && section === "shipping" && <BrandProfile api={api} brand={brand} onSaved={value => { setBrand(value); setNotice("Perfil de marca actualizado."); }} onError={setError} />}

      {(role === "brand" || role === "platform") && section === "products" && <section className={styles.stack}>
        <div className={styles.heading}><div><p className={styles.eyebrow}>{role === "platform" ? "PLATAFORMA" : brand?.name.toUpperCase()}</p><h2>Productos</h2><p>{role === "platform" ? "Administra el catálogo de cualquier empresa." : "Prepara, publica y actualiza los productos de tu marca."}</p></div>
          <button className={styles.primary} onClick={() => setSelectedProduct({
            id: "", brand_id: role === "platform" ? selectedBrand : brand?.id ?? "", category_id: "", slug: "", name: "", description: "", status: "DRAFT", created_at: "", updated_at: "", images: [], skus: [], materials: [], no_packaging: true,
          })} disabled={role === "platform" && !selectedBrand}>Nuevo producto</button>
        </div>
        {role === "platform" && <label className={styles.brandPicker}>Empresa<select value={selectedBrand} onChange={event => { setSelectedBrand(event.target.value); setSelectedProduct(null); }}>
          {brands.map(item => <option key={item.id} value={item.id}>{item.name} · {statusText[item.status]}</option>)}
        </select></label>}
        {role === "brand" && brand?.status !== "ACTIVE" && <div className={styles.callout}><strong>{statusText[brand?.status ?? "PENDING_APPROVAL"]}</strong><span>La publicación se habilitará cuando la plataforma apruebe tu empresa.</span></div>}
        {selectedProduct ? <ProductEditor key={`${selectedProduct.id}-${selectedProduct.updated_at}`} product={selectedProduct} creationMode={role} categories={categories} api={api} onBack={() => setSelectedProduct(null)} onSaved={product => {
          setSelectedProduct(product); setProducts(current => current.some(item => item.id === product.id) ? current.map(item => item.id === product.id ? product : item) : [product, ...current]);
        }} onRemoved={refreshProducts} onError={setError} onNotice={setNotice} /> : <ProductList products={products} busy={busy} onSelect={setSelectedProduct} />}
      </section>}
    </WorkspaceLayout>
  </div>;
}

function ProductList({ products, busy, onSelect }: { products: ProductView[]; busy: boolean; onSelect: (product: ProductView) => void }) {
  if (!products.length) return <section className={styles.emptyState}><span aria-hidden="true">✳</span><h3>Tu catálogo comienza aquí</h3><p>Crea un producto, agrega su información y prepáralo para publicar.</p></section>;
  return <div className={styles.productGrid}>
    {products.map(product => <article className={styles.productCard} key={product.id}>
      <div className={styles.productThumb}>{product.images?.[0] ? <ProductThumbnail path={product.images[0].file_path} alt={product.images[0].alt} /> : <span aria-hidden="true">◈</span>}</div>
      <div className={styles.productInfo}><div className={styles.productTop}><span className={`${styles.status} ${styles[product.status.toLowerCase()]}`}>{productStatus[product.status]}</span><small>/{product.slug}</small></div><h3>{product.name}</h3><p>{product.description || "Agrega una descripción para tu producto."}</p><div className={styles.productMeta}><span>{product.images?.length ?? 0} imágenes</span><span>{product.skus?.length ?? 0} variantes</span></div><button className={styles.textButton} disabled={busy} onClick={() => onSelect(product)}>Gestionar producto <span aria-hidden="true">→</span></button></div>
    </article>)}
  </div>;
}

function ProductThumbnail({ path, alt }: { path: string; alt: string }) {
  return <ProductImage filePath={path} alt={alt} variant="thumbnail" />;
}

function ProductEditor({ product: initial, creationMode, categories, api, onBack, onSaved, onRemoved, onError, onNotice }: {
  product: ProductView;
  creationMode: "platform" | "brand";
  categories: Category[];
  api: ReturnType<typeof createCatalogAdminApi>;
  onBack: () => void;
  onSaved: (product: ProductView) => void;
  onRemoved: () => void;
  onError: (error: string) => void;
  onNotice: (notice: string) => void;
}) {
  const [product, setProduct] = useState(initial);
  const [busy, setBusy] = useState(false);
  const [impact, setImpact] = useState<ImpactResult | null>(null);
  const isNew = !product.id;
  const editable = product.status !== "ACTIVE";

  async function saveBasics(event: FormEvent) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setBusy(true); onError("");
    if (isNew) {
      const body: Schemas["ProductCreate"] = {
        name: String(form.get("name") ?? "").trim(),
        slug: String(form.get("slug") ?? "").trim() || undefined,
        description: String(form.get("description") ?? "").trim() || undefined,
        category_id: String(form.get("category_id") ?? ""),
      };
      const result = creationMode === "platform"
        ? product.brand_id
          ? await api.createPlatformProduct(product.brand_id, body)
          : { ok: false as const, status: 400, error: "Selecciona una empresa antes de crear el producto." }
        : await api.createBrandProduct(body);
      showResult(result, value => { setProduct(value); onSaved(value); onNotice("Borrador creado. Completa impacto, imágenes y variantes antes de publicar."); }, onError);
    } else {
      const result = await api.updateProduct(product.id, {
        name: String(form.get("name") ?? "").trim(),
        description: String(form.get("description") ?? "").trim() || undefined,
        category_id: String(form.get("category_id") ?? ""),
      });
      showResult(result, value => { setProduct(value); onSaved(value); onNotice("Datos del producto guardados."); }, onError);
    }
    setBusy(false);
  }

  async function saveImpact(event: FormEvent) {
    event.preventDefault();
    if (!product.id) { onError("Guarda primero el borrador del producto."); return; }
    const form = new FormData(event.currentTarget);
    setBusy(true); onError("");
    try {
      const noPackaging = form.get("no_packaging") === "on";
      const declared = String(form.get("declared_footprint") ?? "").trim();
      const result = await api.setImpactInputs(product.id, {
        materials: parseMaterials(String(form.get("materials") ?? "")),
        packaging: noPackaging ? [] : parseMaterials(String(form.get("packaging") ?? "")),
        origin_country: String(form.get("origin_country") ?? "").trim().toUpperCase(),
        transport_mode: String(form.get("transport_mode") ?? "ROAD") as Schemas["ImpactInputs"]["transport_mode"],
        no_packaging: noPackaging,
        declared_footprint_kg_co2e: declared ? Number(declared) : undefined,
      });
      showResult(result, value => { setProduct(value); onSaved(value); onNotice("Datos ambientales guardados."); }, onError);
    } catch (failure) { onError(failure instanceof Error ? failure.message : "Revisa los datos ambientales."); }
    setBusy(false);
  }

  async function previewImpact() {
    if (!product.id) { onError("Guarda primero el borrador del producto."); return; }
    setBusy(true); onError("");
    const result = await api.previewImpact(product.id, "MX");
    showResult(result, setImpact, onError);
    setBusy(false);
  }

  async function lifecycle(action: "publish" | "archive" | "reopen") {
    setBusy(true); onError("");
    const result = action === "publish" ? await api.publishProduct(product.id)
      : action === "archive" ? await api.archiveProduct(product.id) : await api.reopenProduct(product.id);
    showResult(result, value => { setProduct(value); onSaved(value); onNotice(`Producto ${productStatus[value.status].toLowerCase()}.`); }, onError);
    setBusy(false);
  }

  async function removeProduct() {
    if (!window.confirm("¿Eliminar este borrador? La acción no se puede deshacer.")) return;
    setBusy(true); onError("");
    const result = await api.deleteProduct(product.id);
    if (result.ok) { onNotice("Borrador eliminado."); onRemoved(); } else onError(result.error);
    setBusy(false);
  }

  return <div className={styles.editor}>
    <div className={styles.editorHeading}><button className={styles.backButton} onClick={onBack}>← Volver a productos</button><div><span className={`${styles.status} ${styles[product.status.toLowerCase()]}`}>{isNew ? "Nuevo borrador" : productStatus[product.status]}</span><h3>{isNew ? "Crear producto" : product.name}</h3></div>
      {!isNew && <div className={styles.actions}>{product.status === "DRAFT" && <button className={styles.primary} disabled={busy} onClick={() => void lifecycle("publish")}>Publicar</button>}{product.status === "ARCHIVED" && <button className={styles.primary} disabled={busy} onClick={() => void lifecycle("reopen")}>Reabrir borrador</button>}{product.status !== "ARCHIVED" && <button disabled={busy} onClick={() => void lifecycle("archive")}>Archivar</button>}{product.status === "DRAFT" && <button className={styles.danger} disabled={busy} onClick={() => void removeProduct()}>Eliminar borrador</button>}</div>}
    </div>
    <div className={styles.editorSections}>
      <section className={styles.panel} aria-labelledby="product-data-heading"><div className={styles.sectionTitle}><span className={styles.step}>01</span><div><h4 id="product-data-heading">Información del producto</h4><p>Datos comerciales y de presentación</p></div></div>
        <form className={styles.form} onSubmit={saveBasics}>
          <label>Nombre del producto<input name="name" defaultValue={product.name} required maxLength={180} disabled={!editable} /></label>
          <label>Identificador web<input name="slug" defaultValue={product.slug} pattern="[a-z0-9]+(?:-[a-z0-9]+)*" disabled={!isNew} /></label>
          <label>Categoría<select name="category_id" defaultValue={product.category_id ?? ""} required disabled={!editable}><option value="">Selecciona una categoría</option>{categories.filter(category => category.id && category.name).map(category => <option key={category.id} value={category.id}>{category.name}</option>)}</select></label>
          <label>Descripción<textarea name="description" defaultValue={product.description ?? ""} rows={4} maxLength={4000} disabled={!editable} /></label>
          <button className={styles.primary} disabled={busy || !editable}>{isNew ? "Crear borrador" : "Guardar información"}</button>
        </form>
      </section>
      <ImpactEditor product={product} editable={editable} busy={busy} onSave={saveImpact} onPreview={previewImpact} impact={impact} />
      <ImageGalleryEditor product={product} editable={!isNew} api={api} onSaved={value => { setProduct(value); onSaved(value); }} onError={onError} onNotice={onNotice} />
      <SkuEditor product={product} api={api} onSaved={value => { setProduct(value); onSaved(value); }} onError={onError} onNotice={onNotice} />
    </div>
    {busy && <p className={styles.saving} role="status">Guardando cambios…</p>}
  </div>;
}

function ImpactEditor({ product, editable, busy, onSave, onPreview, impact }: {
  product: ProductView; editable: boolean; busy: boolean; onSave: (event: FormEvent) => void; onPreview: () => void; impact: ImpactResult | null;
}) {
  const materials = (product.materials ?? []).filter(item => !item.packaging).map(item => `${item.material_code},${item.mass_kg ?? ""}`).join("\n");
  const packaging = (product.materials ?? []).filter(item => item.packaging).map(item => `${item.material_code},${item.mass_kg ?? ""}`).join("\n");
  return <section className={styles.panel} aria-labelledby="impact-heading"><div className={styles.sectionTitle}><span className={styles.step}>02</span><div><h4 id="impact-heading">Impacto ambiental</h4><p>Datos de origen, transporte y materiales</p></div></div>
    <form className={styles.form} onSubmit={onSave}>
      <div className={styles.row}><label>País de origen<input name="origin_country" defaultValue={product.origin_country ?? "MX"} maxLength={2} pattern="[A-Za-z]{2}" disabled={!editable} required /></label><label>Transporte<select name="transport_mode" defaultValue={product.transport_mode ?? "ROAD"} disabled={!editable}>{transportOptions.map(option => <option key={option.value} value={option.value}>{option.label}</option>)}</select></label></div>
      <label>Materiales <span>(código,kg por renglón; usa los códigos del catálogo ambiental)</span><textarea name="materials" defaultValue={materials} rows={3} placeholder="PP_RECYCLED,0.15" disabled={!editable} /></label>
      <label>Huella declarada antes del transporte <span>(opcional, kg CO₂e)</span><input name="declared_footprint" type="number" min="0" step="0.001" defaultValue={product.declared_footprint_kg_co2e ?? ""} disabled={!editable} /></label>
      <label className={styles.check}><input name="no_packaging" type="checkbox" defaultChecked={product.no_packaging ?? false} disabled={!editable} /> El producto no usa embalaje</label>
      <label>Embalaje <span>(código,kg por renglón)</span><textarea name="packaging" defaultValue={packaging} rows={2} placeholder="PAPER,0.02" disabled={!editable} /></label>
      <div className={styles.actions}><button className={styles.primary} disabled={busy || !editable || !product.id}>Guardar datos ambientales</button><button type="button" disabled={busy || !product.id} onClick={onPreview}>Previsualizar impacto (MX)</button></div>
      {impact && <div className={styles.impactResult} role="status"><strong>Vista previa para México</strong><p>Huella estimada: {impact.footprint_kg_co2e ?? "No disponible"} kg CO₂e</p><p>Calidad: {impact.quality ?? "—"} · Nivel: {impact.level ?? "—"}</p></div>}
    </form>
  </section>;
}

function ImageGalleryEditor({ product, editable, api, onSaved, onError, onNotice }: {
  product: ProductView; editable: boolean; api: ReturnType<typeof createCatalogAdminApi>; onSaved: (product: ProductView) => void; onError: (error: string) => void; onNotice: (notice: string) => void;
}) {
  const [images, setImages] = useState<ImageInput[]>(() => (product.images ?? []).map(item => ({ file_id: item.file_id, file_path: item.file_path, width: item.width ?? undefined, height: item.height ?? undefined, alt: item.alt, position: item.position })));
  const [busy, setBusy] = useState(false);
  async function uploadFiles(files: FileList | null) {
    if (!files?.length) return;
    const selected = [...files];
    const allowed = ["image/jpeg", "image/png", "image/webp", "image/avif"];
    const invalid = selected.find(file => !allowed.includes(file.type) || file.size > 5_242_880);
    if (invalid) {
      onError(`${invalid.name}: se admite JPEG, PNG, WebP o AVIF de hasta 5 MiB.`);
      return;
    }
    setBusy(true); onError("");
    try {
      const uploaded: ImageInput[] = [];
      for (const file of selected) {
        const credentials = await api.imageUploadAuth(product.id);
        if (!credentials.ok) throw new Error(credentials.error);
        const payload = new FormData();
        payload.set("file", file);
        payload.set("fileName", file.name);
        payload.set("token", credentials.data.token);
        payload.set("expire", String(credentials.data.expire));
        payload.set("signature", credentials.data.signature);
        payload.set("publicKey", credentials.data.publicKey);
        payload.set("folder", credentials.data.folder);
        payload.set("checks", credentials.data.checks);
        payload.set("useUniqueFileName", "true");
        const response = await fetch("https://upload.imagekit.io/api/v1/files/upload", { method: "POST", body: payload });
        const body = await response.json() as { fileId?: string; filePath?: string; width?: number; height?: number; message?: string };
        if (!response.ok || !body.fileId || !body.filePath) {
          throw new Error(body.message || `ImageKit no pudo subir ${file.name}.`);
        }
        uploaded.push({ file_id: body.fileId, file_path: body.filePath, width: body.width, height: body.height,
          alt: file.name.replace(/\.[^.]+$/, "").replace(/[-_]+/g, " "), position: images.length + uploaded.length + 1 });
      }
      setImages(current => [...current, ...uploaded]);
      onNotice(`${uploaded.length} imagen${uploaded.length === 1 ? "" : "es"} subida${uploaded.length === 1 ? "" : "s"} a ImageKit. Guarda la galería para asociarla al producto.`);
    } catch (failure) {
      onError(failure instanceof Error ? failure.message : "No se pudo subir la imagen a ImageKit.");
    } finally {
      setBusy(false);
    }
  }
  function setImage(index: number, key: keyof ImageInput, value: string | number | null) {
    setImages(current => current.map((item, itemIndex) => itemIndex === index ? { ...item, [key]: value } : item));
  }
  async function addExisting(event: FormEvent) {
    event.preventDefault();
    if (!product.id) return;
    const form = new FormData(event.currentTarget);
    let path = String(form.get("file_path") ?? "").trim();
    const fileId = String(form.get("file_id") ?? "").trim();
    const alt = String(form.get("alt") ?? "").trim();
    if (/^https:\/\//i.test(path)) {
      try {
        const imageUrl = new URL(path);
        const endpoint = imageKitEndpoint ? new URL(imageKitEndpoint) : null;
        if (!endpoint || imageUrl.origin !== endpoint.origin || !imageUrl.pathname.startsWith(`${endpoint.pathname}/`)) {
          onError("La URL debe pertenecer al endpoint público de ImageKit configurado para EcoShop."); return;
        }
        path = imageUrl.pathname.slice(endpoint.pathname.length);
      } catch {
        onError("La URL de ImageKit no es válida."); return;
      }
    }
    if (!path.startsWith("/") || path.startsWith("//") || !fileId || !alt) { onError("Usa un file_id, una ruta de ImageKit que comience con / y texto alternativo."); return; }
    setImages(current => [...current, { file_id: fileId, file_path: path, alt, position: current.length + 1 }]);
    event.currentTarget.reset();
  }
  async function save() {
    setBusy(true); onError("");
    const normalized = images.map((image, index) => ({ ...image, position: index + 1 }));
    const result = await api.replaceImages(product.id, normalized);
    showResult(result, value => { setImages((value.images ?? []).map(item => ({ file_id: item.file_id, file_path: item.file_path, width: item.width ?? undefined, height: item.height ?? undefined, alt: item.alt, position: item.position }))); onSaved(value); onNotice("Galería de imágenes guardada."); }, onError);
    setBusy(false);
  }
  function move(index: number, direction: -1 | 1) {
    const target = index + direction;
    if (target < 0 || target >= images.length) return;
    setImages(current => { const next = [...current]; [next[index], next[target]] = [next[target], next[index]]; return next; });
  }
  return <section className={styles.panel} aria-labelledby="gallery-heading"><div className={styles.sectionTitle}><span className={styles.step}>03</span><div><h4 id="gallery-heading">Imágenes y galería</h4><p>Ordena la galería, elige imagen principal y define textos alternativos</p></div></div>
    {!product.id ? <p className={styles.inlineHint}>Guarda el borrador para agregar imágenes.</p> : <>
      {images.length === 0 ? <p className={styles.empty}>Aún no hay imágenes. Un producto publicado necesita al menos una.</p> : <ol className={styles.imageList}>
        {images.map((image, index) => <li className={styles.imageRow} key={`${image.file_id}-${index}`}>
          <div className={styles.imagePreview}><ProductImage filePath={image.file_path} alt={image.alt} variant="thumbnail" /></div>
          <div className={styles.imageFields}><strong>{index === 0 ? "Imagen principal" : `Imagen ${index + 1}`}</strong><code>{image.file_path}</code><label>Texto alternativo<input value={image.alt} onChange={event => setImage(index, "alt", event.target.value)} required disabled={!editable} /></label><div className={styles.actions}><button type="button" disabled={!editable || index === 0} onClick={() => move(index, -1)} aria-label={`Mover imagen ${index + 1} hacia arriba`}>Subir</button><button type="button" disabled={!editable || index === images.length - 1} onClick={() => move(index, 1)} aria-label={`Mover imagen ${index + 1} hacia abajo`}>Bajar</button><button type="button" className={styles.danger} disabled={!editable} onClick={() => setImages(current => current.filter((_, itemIndex) => itemIndex !== index))}>Quitar</button></div></div>
        </li>)}
      </ol>}
      {editable && <div className={styles.addImageForm}>
        <h5>Subir imagen desde el dispositivo</h5>
        <p className={styles.inlineHint}>JPEG, PNG, WebP o AVIF · máximo 5 MiB por archivo. La subida se realiza directamente a ImageKit.</p>
        <label>Selecciona una o varias imágenes<input type="file" accept="image/jpeg,image/png,image/webp,image/avif" multiple disabled={busy} onChange={event => { void uploadFiles(event.currentTarget.files); event.currentTarget.value = ""; }} /></label>
        <form onSubmit={event => void addExisting(event)}><h5>Registrar una imagen existente de ImageKit</h5><div className={styles.row}><label>file_id<input name="file_id" required /></label><label>Ruta o URL pública de ImageKit<input name="file_path" placeholder="/products/.../imagen.webp" required /></label></div><p className={styles.inlineHint}>Al guardar, EcoShop conserva solo el identificador y la ruta; no almacena la URL completa ni el archivo.</p><label>Texto alternativo<input name="alt" required maxLength={500} /></label><button type="submit">Agregar a la galería</button></form>
      </div>}
      <button className={styles.primary} disabled={!editable || busy} onClick={() => void save()}>{busy ? "Procesando…" : "Guardar galería"}</button>
    </>}
  </section>;
}

function SkuEditor({ product, api, onSaved, onError, onNotice }: {
  product: ProductView; api: ReturnType<typeof createCatalogAdminApi>; onSaved: (product: ProductView) => void; onError: (error: string) => void; onNotice: (notice: string) => void;
}) {
  const [busy, setBusy] = useState(false);
  async function addSku(event: FormEvent) {
    event.preventDefault();
    if (!product.id) return;
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    let attributes: Record<string, unknown>;
    try { attributes = JSON.parse(String(form.get("attributes") ?? "{}")) as Record<string, unknown>; }
    catch { onError("Los atributos deben ser un objeto JSON válido."); return; }
    setBusy(true); onError("");
    const result = await api.createSku(product.id, {
      sku_code: String(form.get("sku_code") ?? "").trim(),
      attributes,
      stock_on_hand: Number(form.get("stock_on_hand") ?? 0),
      active: true,
      prices: [{ country: String(form.get("country") ?? "MX").trim().toUpperCase(), currency: String(form.get("currency") ?? "MXN").trim().toUpperCase(), amount: Number(form.get("amount") ?? 0) }],
    });
    if (result.ok) {
      const updated = await api.getProduct(product.id);
      if (updated.ok) onSaved(updated.data);
      onNotice("Variante y precio agregados."); formElement.reset();
    } else onError(result.error);
    setBusy(false);
  }
  async function updateStock(id: string, stock: number) {
    setBusy(true); onError("");
    const result = await api.updateSkuStock(id, stock);
    if (result.ok) { const updated = await api.getProduct(product.id); if (updated.ok) onSaved(updated.data); onNotice("Inventario actualizado; las unidades reservadas se conservaron."); }
    else onError(result.error);
    setBusy(false);
  }
  async function updateActive(id: string, active: boolean) {
    setBusy(true); onError("");
    const result = await api.updateSku(id, { active });
    if (result.ok) { const updated = await api.getProduct(product.id); if (updated.ok) onSaved(updated.data); onNotice("Estado de variante actualizado."); }
    else onError(result.error);
    setBusy(false);
  }
  async function updateAttributes(id: string, event: FormEvent) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    let attributes: Record<string, unknown>;
    try { attributes = JSON.parse(String(form.get("attributes") ?? "{}")) as Record<string, unknown>; }
    catch { onError("Los atributos deben ser un objeto JSON válido."); return; }
    setBusy(true); onError("");
    const result = await api.updateSku(id, { attributes });
    if (result.ok) { const updated = await api.getProduct(product.id); if (updated.ok) onSaved(updated.data); onNotice("Atributos de variante actualizados."); }
    else onError(result.error);
    setBusy(false);
  }
  async function removeSku(id: string, skuCode: string) {
    if (!window.confirm(`¿Eliminar la variante ${skuCode}? Las variantes vinculadas a pedidos no se pueden eliminar.`)) return;
    setBusy(true); onError("");
    const result = await api.deleteSku(id);
    if (result.ok) { const updated = await api.getProduct(product.id); if (updated.ok) onSaved(updated.data); onNotice("Variante eliminada."); }
    else onError(result.error);
    setBusy(false);
  }
  async function savePrice(sku: Schemas["SkuView"], event: FormEvent) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const country = String(form.get("country") ?? "MX").trim().toUpperCase();
    const currency = String(form.get("currency") ?? "MXN").trim().toUpperCase();
    const amount = Number(form.get("amount") ?? 0);
    setBusy(true); onError("");
    const prices = [
      ...sku.prices.filter(price => price.country !== country).map(price => ({ country: price.country, currency: price.currency, amount: Number(price.amount) })),
      { country, currency, amount },
    ];
    const result = await api.replaceSkuPrices(sku.id, prices);
    if (result.ok) { const updated = await api.getProduct(product.id); if (updated.ok) onSaved(updated.data); onNotice("Precio actualizado."); }
    else onError(result.error);
    setBusy(false);
  }
  return <section className={styles.panel} aria-labelledby="sku-heading"><div className={styles.sectionTitle}><span className={styles.step}>04</span><div><h4 id="sku-heading">Variantes, precios e inventario</h4><p>Administra SKU y disponibilidad sin alterar unidades reservadas</p></div></div>
    {!product.id ? <p className={styles.inlineHint}>Guarda el borrador para agregar variantes.</p> : <>
      {(product.skus ?? []).length > 0 && <div className={styles.skuList}>{product.skus?.map(sku => <article className={styles.skuCard} key={sku.id}><div className={styles.skuHeader}><div><strong>{sku.sku_code}</strong><span>{Object.entries(sku.attributes ?? {}).map(([key, value]) => `${key}: ${String(value)}`).join(" · ") || "Sin atributos"}</span></div><span className={`${styles.status} ${sku.active ? styles.active : styles.archived}`}>{sku.active ? "Activo" : "Inactivo"}</span></div><p className={styles.stockLine}>Disponible: {sku.available_quantity} · Reservado: {sku.stock_reserved} · En mano: {sku.stock_on_hand}</p><div className={styles.skuEdit}><label>Stock físico<input aria-label={`Stock físico para ${sku.sku_code}`} type="number" min={sku.stock_reserved} defaultValue={sku.stock_on_hand} onBlur={event => { const value = Number(event.target.value); if (value !== sku.stock_on_hand && value >= sku.stock_reserved) void updateStock(sku.id, value); }} disabled={busy} /></label><button disabled={busy} onClick={() => void updateActive(sku.id, !sku.active)}>{sku.active ? "Desactivar" : "Activar"} variante</button><button className={styles.danger} disabled={busy} onClick={() => void removeSku(sku.id, sku.sku_code)}>Eliminar variante</button></div><form className={styles.priceForm} onSubmit={event => void updateAttributes(sku.id, event)}><label className={styles.attributesField}>Atributos de variante (JSON)<input name="attributes" defaultValue={JSON.stringify(sku.attributes ?? {})} /></label><button disabled={busy}>Guardar atributos</button></form>{sku.prices.map((price, index) => <form className={styles.priceForm} key={`${price.country}-${index}`} onSubmit={event => void savePrice(sku, event)}><label>País<input name="country" aria-label={`País del precio ${sku.sku_code}`} defaultValue={price.country} maxLength={2} required /></label><label>Moneda<input name="currency" aria-label={`Moneda del precio ${sku.sku_code}`} defaultValue={price.currency} maxLength={3} required /></label><label>Precio<input name="amount" aria-label={`Precio para ${sku.sku_code}`} type="number" min="0" step="0.01" defaultValue={price.amount} required /></label><button disabled={busy}>Guardar precio</button></form>)}<form className={styles.priceForm} onSubmit={event => void savePrice(sku, event)}><label>Nuevo país<input name="country" aria-label={`Nuevo país de precio para ${sku.sku_code}`} maxLength={2} required /></label><label>Moneda<input name="currency" aria-label={`Nueva moneda de precio para ${sku.sku_code}`} maxLength={3} required /></label><label>Precio<input name="amount" aria-label={`Nuevo precio para ${sku.sku_code}`} type="number" min="0" step="0.01" required /></label><button disabled={busy}>Agregar precio</button></form></article>)}</div>}
      <form className={styles.addSkuForm} onSubmit={event => void addSku(event)}><h5>Agregar variante</h5><div className={styles.row}><label>Código SKU<input name="sku_code" required maxLength={100} /></label><label>Atributos <span>(JSON)</span><input name="attributes" defaultValue="{}" /></label></div><div className={styles.row}><label>Inventario inicial<input name="stock_on_hand" type="number" min="0" defaultValue="0" required /></label><label>Precio<input name="amount" type="number" min="0" step="0.01" required /></label></div><div className={styles.row}><label>País<input name="country" defaultValue="MX" maxLength={2} required /></label><label>Moneda<input name="currency" defaultValue="MXN" maxLength={3} required /></label></div><button className={styles.primary} disabled={busy}>Agregar variante</button></form>
    </>}
  </section>;
}

function BrandProfile({ api, brand, onSaved, onError }: {
  api: ReturnType<typeof createCatalogAdminApi>; brand: BrandView | null; onSaved: (brand: BrandView) => void; onError: (error: string) => void;
}) {
  const [busy, setBusy] = useState(false);
  const [rates, setRates] = useState<Schemas["ShippingRateView"][]>([]);
  const [rateMessage, setRateMessage] = useState("");
  useEffect(() => { void api.getShippingRates().then(result => { if (result.ok) setRates(result.data); else onError(result.error); }); }, [api, onError]);
  async function saveProfile(event: FormEvent) {
    event.preventDefault(); const form = new FormData(event.currentTarget); setBusy(true); onError("");
    const result = await api.updateBrandProfile({ name: String(form.get("name") ?? "").trim(), description: String(form.get("description") ?? "").trim() || undefined });
    showResult(result, onSaved, onError); setBusy(false);
  }
  async function saveRates(event: FormEvent) {
    event.preventDefault(); const form = new FormData(event.currentTarget); setBusy(true); onError(""); setRateMessage("");
    const country = String(form.get("country") ?? "").trim().toUpperCase();
    const amount = Number(form.get("amount") ?? 0); const threshold = String(form.get("free_over") ?? "").trim();
    const result = await api.replaceShippingRates({ rates: [...rates.filter(rate => rate.country !== country).map(rate => ({ country: rate.country, amount: Number(rate.amount), free_over: rate.free_over ? Number(rate.free_over) : undefined })), { country, amount, free_over: threshold ? Number(threshold) : undefined }] });
    if (result.ok) { setRates(result.data); setRateMessage("Tarifa actualizada."); } else onError(result.error);
    setBusy(false);
  }
  return <section className={styles.stack}><div className={styles.heading}><div><p className={styles.eyebrow}>PERFIL</p><h2>Perfil y envíos</h2><p>Información visible de la marca y tarifas por país.</p></div></div>
    <section className={styles.panel}><h3>Perfil de marca</h3><form className={styles.form} onSubmit={saveProfile}><label>Nombre<input name="name" defaultValue={brand?.name ?? ""} required /></label><label>Descripción<textarea name="description" defaultValue={brand?.description ?? ""} rows={4} /></label><button className={styles.primary} disabled={busy}>Guardar perfil</button></form></section>
    <section className={styles.panel}><h3>Tarifas de envío</h3>{rateMessage && <p role="status">{rateMessage}</p>}{rates.length > 0 && <ul className={styles.rateList}>{rates.map(rate => <li key={rate.id}><span>{rate.country}</span><span>${rate.amount}</span><span>Gratis desde {rate.free_over ? `$${rate.free_over}` : "—"}</span></li>)}</ul>}<form className={styles.form} onSubmit={saveRates}><div className={styles.row}><label>País<input name="country" maxLength={2} pattern="[A-Za-z]{2}" required /></label><label>Envío<input name="amount" type="number" min="0" step="0.01" required /></label><label>Envío gratis desde <span>(opcional)</span><input name="free_over" type="number" min="0" step="0.01" /></label></div><button disabled={busy}>Guardar tarifa</button></form></section>
  </section>;
}
