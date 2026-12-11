# EcoShop — Estándares de Repositorio y Flujo de Contribución

**v1.2** · 10 de diciembre de 2026 · Documento técnico · Organización `No-Country-simulation` · Repositorio público `s-1226-equipo-22`

> Este documento define el flujo de contribución de EcoShop para su monorepo y sus squads. Establece las ramas, revisiones, controles de integración continua y despliegues del prototipo. La fuente de verdad técnica es `ARCHITECTURE.md`; su contrato OpenAPI correspondiente está en `docs/api/`.

## 1. Estructura del repositorio

EcoShop utiliza una arquitectura **monorepo**, con separación lógica por componente:

| Carpeta | Contenido |
| --- | --- |
| `/backend` | Java 25 · Spring Boot 4.1.3 · GraalVM nativo · Maven · Flyway (solo SQL) |
| `/frontend` | Next.js (exportación estática) · React · TypeScript · Material UI · pnpm |
| `/ai-core` | Python 3.12 o superior · FastAPI · Pydantic · Gemini |
| `/docs` | Arquitectura, contratos API, diagramas, ADR, runbooks |
| `/test-data` | Datos sintéticos para pruebas del MVP |
| `/.github` | Workflows, plantillas de issues y PR, `CODEOWNERS` |

Los archivos de `/test-data` deberán utilizar únicamente **datos sintéticos**. No se incluirá información personal real de clientes, marcas ni terceros.

**Estructura de `/docs`**

```text
docs/
├── architecture/      # ADRs y diagramas de apoyo
├── api/               # openapi.yaml, ai-core.openapi.yaml
├── product/           # BRIEF, PRD, ROADMAP, RISKS
├── design/            # DESIGN.md, capturas de pantalla
├── runbooks/          # desplegar, revertir, restaurar backup, reautorizar Gmail
└── team/              # acuerdos de trabajo, retrospectivas
```

**Archivos de la raíz:** `README.md`, `ARCHITECTURE.md`, `CONTRIBUTING.md` (este documento), `AGENTS.md`, `DESIGN.md`, `.gitignore`, `.editorconfig` y `.env.example` (solo valores falsos).

## 2. Estrategia de ramas

El repositorio utiliza una estrategia de ramas simplificada. Las ramas de trabajo nacen desde `develop`, regresan mediante Pull Request y las versiones estables se promueven posteriormente a `main`. Los arreglos urgentes de la demo estable usan `hotfix/*`.

```text
feature/*   fix/*   task/*
        \     |     /
          develop  ──────────►  integración / demo de trabajo
             ↓
           main    ──────────►  versión estable de la demo
             ↑
         hotfix/*
```

### 2.1 `main`

Rama estable de la **demo**: recibe versiones listas para demostraciones e hitos. El nombre `production` del entorno de GitHub no convierte el prototipo en un servicio comercial. No se realizan cambios de desarrollo directamente sobre ella. Recibe cambios desde `develop` mediante Pull Request y, en emergencias, desde `hotfix/*`.

### 2.2 `develop`

Rama principal de integración (desarrollo). Las ramas de trabajo se crean a partir de `develop` y regresan a ella mediante Pull Request.

### 2.3 Tipos de ramas de trabajo

| Tipo | Uso | Ejemplo |
| --- | --- | --- |
| `feature/*` | Nuevas funcionalidades del producto. | `feature/12-product-catalog` |
| `fix/*` | Corrección de defectos o comportamientos incorrectos. | `fix/18-stock-reservation` |
| `task/*` | Configuración, infraestructura, documentación, contratos, datos de prueba y otras tareas técnicas. | `task/1-init-backend` |
| `hotfix/*` | Corrección urgente en la versión estable de la demo. Nace de `main`. | `hotfix/57-payment-webhook` |

Los cambios puramente documentales utilizan normalmente `task/*`. Si la documentación forma parte de la corrección de un defecto del sistema, puede utilizarse `fix/*`.

## 3. Nomenclatura de ramas

Formato general:

```text
feature/<issue>-<descripcion-corta>
fix/<issue>-<descripcion-corta>
task/<issue>-<descripcion-corta>
hotfix/<issue>-<descripcion-corta>
```

Los nombres deberán:

- incluir el número del issue correspondiente;
- usar letras minúsculas y *kebab-case*;
- evitar espacios, tildes y caracteres especiales;
- mantener una descripción corta y clara.

No se utilizarán identificadores manuales adicionales como `EC-01`; se utilizará directamente el número generado por GitHub.

## 4. Convención de commits

Se utilizará una versión simplificada de *Conventional Commits*:

| Prefijo | Uso |
| --- | --- |
| `feat:` | Nueva funcionalidad. |
| `fix:` | Corrección de un defecto. |
| `docs:` | Cambios únicamente de documentación. |
| `test:` | Creación o modificación de pruebas. |
| `refactor:` | Modificación interna sin cambiar comportamiento. |
| `chore:` | Configuración, dependencias, Docker, workflows, tooling o mantenimiento. |

```text
feat: implement product catalog endpoint
fix: release stock when order expires
docs: update branching strategy
test: add late payment scenario
refactor: simplify impact calculation
chore: configure native image build
```

Los *scopes* como `feat(backend):` o `fix(frontend):` son opcionales.

### 4.1 Reglas para commits

- Cada commit debe representar un cambio coherente y utilizar un mensaje descriptivo.
- Evitar mensajes como `cambios`, `update`, `arreglo`, `final`, `ahora si` o `wip`.
- **No incluir secretos, tokens, credenciales, claves API ni información sensible.**
- Evitar mezclar trabajo de issues diferentes dentro del mismo commit cuando sea posible.
- No se exige un único commit por issue; pueden existir varios commits durante el desarrollo.

## 5. Pull Requests

Todo cambio destinado a `develop` o `main` deberá ingresar mediante Pull Request.

### 5.1 Título

```text
[#<issue>] <descripción>
[#1] Inicializar servicio backend con Spring Boot
[#12] Implementar catálogo de productos
```

### 5.2 Cuerpo

Como mínimo:

```markdown
Issue: #<número>

## Qué cambia
Descripción breve del trabajo realizado.

## Cómo se validó
Comandos ejecutados y su resultado (ver sección 6.1).

## Contratos
- [ ] No cambia contratos compartidos
- [ ] Cambia contratos y se acordó en el hilo (enlace)
```

El PR deberá vincularse **manualmente** con su issue mediante la sección *Development* de GitHub. No se dependerá de expresiones como `Closes #1` para PR hacia `develop`, ya que `main` es la rama por defecto del repositorio.

## 6. Integración hacia `develop`

- Pull Request obligatorio.
- Al menos **1 aprobación**.
- Si se agregan nuevos commits, las aprobaciones anteriores dejan de ser válidas.
- Se bloquean la eliminación de la rama y los *force-push*.
- Se permiten *Merge* y *Squash*.
- *Rebase* no está permitido.
- **Los checks que estén configurados como obligatorios deben estar en verde:** `backend-tests`, `frontend-tests`, `ai-core-tests` y `contract-lint`.
- No se exige *Code Owners* ni resolución técnica obligatoria de todos los comentarios.

Los comentarios que señalen errores, problemas de integración o cambios en contratos compartidos deberán atenderse antes del merge. Las sugerencias menores pueden quedar como mejoras posteriores si el equipo lo acuerda.

### 6.1 Validación local antes de abrir el PR

Aunque la integración continua ejecuta las pruebas, cada integrante las ejecuta primero en su carpeta y pega el resultado en "Cómo se validó":

| Carpeta | Comandos |
| --- | --- |
| `backend/` | `./mvnw test` |
| `frontend/` | `pnpm exec tsc --noEmit`, `pnpm exec eslint .`, `pnpm exec vitest run` |
| `ai-core/` | `ruff check .`, `pytest -q` |
| `docs/api/` | `spectral lint docs/api/openapi.yaml` y `spectral lint docs/api/ai-core.openapi.yaml` |

### 6.2 Integración continua (GitHub Actions)

El workflow inicial `ci-pr.yml` se configura con esta inicialización. Los workflows de despliegue y backup descritos en el Anexo B siguen siendo objetivo, no están activos. Un check solo es obligatorio cuando existe y está seleccionado en las reglas de rama. Los contratos OpenAPI aún no incluidos se crean en la inicialización del repositorio antes del primer endpoint; el primer PR que toque contratos agrega ambos archivos de API.

- El workflow objetivo `ci-pr.yml` correrá en cada PR y validará solo las carpetas que cambiaron. Un PR que solo toca documentación no ejecuta las pruebas de componentes que no cambiaron. Los checks requeridos son agregadores que siempre se ejecutan y reportan éxito explícito cuando su componente no fue afectado.
- El check objetivo `contract-lint` incluye `oasdiff`; un cambio incompatible falla. La etiqueta `contract-breaking` y el acuerdo en el hilo documentan la decisión, pero no omiten ni hacen pasar el check automáticamente. La estrategia de versionado debe ajustarse a ARCHITECTURE.md.
- Los nombres de checks específicos de componentes se incorporarán a reglas de rama solo después de que dichos componentes y checks existan y hayan ejecutado correctamente.

## 7. Integración hacia `main`

- Pull Request obligatorio.
- Al menos **1 aprobación**.
- Si se agregan nuevos commits, las aprobaciones anteriores dejan de ser válidas.
- Se bloquean la eliminación de la rama y los *force-push*.
- Los mismos checks que se hayan configurado como obligatorios en la sección 6.
- El **único método permitido es Merge**. *Squash* y *Rebase* no están permitidos.

Los cambios de `develop` hacia `main` se realizan **por hitos**, cuando exista una versión suficientemente estable para una demostración o entrega del hackathon. El merge final deberá ser coordinado por un **Tech Lead**.

El PR `develop → main` no deberá abrirse prematuramente mientras sigan entrando cambios relevantes de los squads para el mismo hito, salvo acuerdo del equipo.

## 8. Ciclo de vida de una tarea

```text
Issue
  ↓
Rama desde develop
  ↓
Implementación y commits
  ↓
Pruebas locales (sección 6.1)
  ↓
Pull Request hacia develop (checks en verde)
  ↓
Revisión y aprobación
  ↓
Merge hacia develop
  ↓
Cerrar issue
  ↓
Eliminar rama de trabajo
```

Una tarea se considera **terminada** cuando su implementación está correctamente integrada y validada en `develop`. No es necesario esperar a que llegue a `main`, ya que esa rama se actualiza por hitos.

## 9. Cambios que afecten contratos compartidos

Los cambios que modifiquen endpoints, DTO, estructuras de datos, estados, enums, contratos Backend ↔ IA Core, contratos Backend ↔ Frontend, el esquema de la base de datos u otras interfaces compartidas deberán comunicarse y acordarse **previamente** en el hilo de GitHub Discussions:

**Arquitectura y Contratos API**

No será suficiente comunicar un cambio únicamente por mensaje privado a otro integrante.

Además, el cambio de contrato se hace en **un solo PR** que actualiza juntos `ARCHITECTURE.md`, los archivos OpenAPI y el código afectado. Si cambia uno y no los otros, el PR no se aprueba.

## 10. Convención de idioma

- Documentación, issues y Pull Requests: **español**.
- Nombres de ramas y mensajes de commit: **inglés**.
- Identificadores de código, endpoints, enums y variables: conservar el idioma y nomenclatura definidos en la arquitectura y los contratos técnicos.

## 11. Hotfix (arreglo urgente en la demo estable)

1. Crear un issue con la etiqueta `hotfix` y avisar en el hilo del equipo.
2. Crear `hotfix/<issue>-<descripcion>` **desde `main`**.
3. Corregir el defecto con una prueba que lo reproduzca.
4. Abrir PR hacia `main` (método *Merge*, 1 aprobación, checks en verde, coordinado por un Tech Lead).
5. Desplegar la demo estable con la aprobación habitual del Tech Lead.
6. Crear una nueva versión de parche (por ejemplo `v1.2.1`).
7. **El mismo día,** abrir un PR `main → develop` para que la corrección no se pierda.

## 12. Despliegue y entornos

| Qué | Cómo se despliega | Quién |
| --- | --- | --- |
| Frontend | Objetivo: Cloudflare Pages construye desde GitHub con `main` estable y vistas previas desde `develop`/PR. Requiere enlazar y configurar el servicio. | Pendiente |
| Backend | Pendiente del workflow de despliegue, servicios, secretos y aprobación definidos en la arquitectura. | No activo |
| IA Core | Pendiente de configuración de servicio, secretos y workflow. | No activo |
| Base de datos | Migraciones Flyway (SQL) aplicadas al arrancar el backend. | Automático |

- **Desarrollo:** el servicio de Render despliega `develop` con credenciales de **prueba** de Mercado Pago. **Para la demo estable**, el Tech Lead cambia `DEPLOY_SOURCE_BRANCH` a `main` y conserva las credenciales de prueba (lista del Anexo C de la arquitectura). El entorno GitHub `production` solo controla la aprobación del despliegue de demo; no se configura como tienda comercial.
- Los despliegues de la demo estable se limitan a **hitos o hotfixes**, no a cada PR.
- **Rollback:** volver a desplegar la imagen anterior con su *digest* (Render permite volver a los despliegues anteriores). Las imágenes antiguas **no se borran** de GHCR. Una migración debe ser compatible hacia atrás para poder revertir.
- Las variables de entorno y secretos viven **solo** en Render, Cloudflare Pages y GitHub Secrets.

## 13. Secretos y seguridad del repositorio

Como el repositorio es **público**, cualquier secreto subido por error queda expuesto de inmediato.

- Activar en *Settings → Code security*: **Secret scanning**, **Push protection** y **Dependabot alerts**.
- `.env` está en `.gitignore`; `.env.example` contiene únicamente valores falsos y comentarios.
- Si un secreto llega a Git: **rotarlo de inmediato** en la plataforma correspondiente (borrar el commit no es suficiente) y avisar al Tech Lead.
- Los volcados de base de datos **siempre** se cifran antes de guardarlos como artefactos.
- La clave privada de cifrado de backups solo la guarda el Tech Lead, fuera de GitHub.

## 14. Releases y versionado

Se usa versionado semántico (`MAYOR.MENOR.PARCHE`): MAYOR si se rompe compatibilidad, MENOR si se agregan funciones, PARCHE si se corrigen errores.

Al fusionar un hito en `main`, el Tech Lead crea el *tag* y el *release* en GitHub con notas de cambios:

```bash
gh release create v1.0.0 --target main --generate-notes --title "v1.0.0"
```

## 15. Backups y operación

- El workflow diario de backup es una medida objetivo descrita en la arquitectura; no se habilita hasta disponer de base de datos, almacenamiento, secretos y proceso de restauración.
- La restauración se prueba antes de la demo final y después solo si el prototipo sigue activo.
- Los runbooks (`docs/runbooks/`) cubren: desplegar, revertir, restaurar un backup, reautorizar la cuenta de Gmail y habilitar un país nuevo.

## 16. Issues, tablero y etiquetas

### 16.1 Issues atómicos

Un ticket = una rama = un PR, con alcance que pueda completarse en un día o menos. La plantilla acordada por el equipo se incorporará a `.github/ISSUE_TEMPLATE/` cuando se publique. El formulario deberá solicitar contexto, alcance (qué **SÍ** y qué **NO**), criterios de aceptación, documentos por leer y dependencias. Hasta que las plantillas estén en el repositorio, crear issues con esa información en el cuerpo; no se afirma que ya existan formularios.

### 16.2 Tablero (GitHub Projects)

El Project **ECO-SHOP** existente está asociado al repositorio `No-Country-simulation/s-1226-equipo-22`. Su configuración se conserva; esta sección la documenta, no prescribe recrearla ni cambiarla.

- **Estados visibles:** `Backlog`, `Ready`, `In progress`, `In review`, `Done`.
- **Campos visibles:** `Status`, `Sub-issues progress`, `Priority` (Urgent, High, Medium, Low), `Size`, `Estimate`, `Start date` y `Target date`.
- **Automatizaciones observadas:** Auto-add to project filtra issues abiertos de este repositorio; Item added to project pone el item en `Backlog`; Pull request linked to issue cambia el estado del issue vinculado a `In progress`; Item closed pone el issue o PR cerrado en `Done`; Auto-close issue cierra el issue al pasar a `Done`. El workflow `Pull request merged` también aparece habilitado. El filtro de autoagregado no incluye PR por sí solos.
- **Vistas existentes:** `Backlog`, `Priority board`, `Team items`, `Roadmap` y `My items`.
- **Límites visibles:** Backlog 5, In progress 3 e In review 5. Las demás columnas no muestran límite.
- **Definiciones de trabajo:** `Ready` = tiene criterios de aceptación y dependencias resueltas. `Done` = integrado y validado en `develop`.

### 16.3 Etiquetas

`front`, `back`, `cloud`, `ai`, `docs`, `bug`, `chore`, `hotfix`, `contract-breaking`, `blocked`, `priority:high`.

## 17. Revisión de Pull Requests

1. Obtener el estado **actual** de las ramas, el issue vinculado, `ARCHITECTURE.md` vigente, el diff, los resultados de pruebas y los comentarios previos.
2. Revisar **todos** los archivos antes de pedir correcciones; no revelar hallazgos por goteo.
3. Contrastar con los criterios de aceptación y el alcance del issue.
4. Cada hallazgo indica severidad (**Bloqueante**, **Importante** o **Mejora**), archivo y líneas, y un comentario listo para copiar.
5. Revisión estática primero; no afirmar que algo se ejecutó si solo se leyó.
6. Cierre con una revisión general: `APPROVE`, `COMMENT` o `REQUEST CHANGES`.
7. Nadie aprueba su propio PR. Un PR se revisa en menos de 24 horas.
8. Una IA puede ayudar a revisar, pero **no publica** comentarios por sí sola: los publica una persona.

## 18. Equipos y `CODEOWNERS`

Los nombres de equipo y sus slugs deben verificarse con la organización `No-Country-simulation` antes de añadir un archivo `CODEOWNERS`. Los identificadores `@ecoshop-app/...` del borrador previo no corresponden al propietario de este repositorio. Hasta confirmar los slugs, no incluir referencias de equipo inventadas ni exigir Code Owners.

`CODEOWNERS` asigna revisores automáticos; no se exige su aprobación como regla de rama.

## 19. Configuración inicial del repositorio

Se hace una sola vez, por el Tech Lead.

1. El repositorio existente es `No-Country-simulation/s-1226-equipo-22`; no crear otra organización o repositorio para este proyecto.
2. `main` es la rama por defecto y `develop` ya existe. Crear ramas de trabajo desde `develop`.
3. Permitir *Merge* y *Squash*, **no** *Rebase*, y activar el borrado automático de ramas tras el merge.
4. Crear dos *rulesets* (*Settings → Rules → Rulesets*):

| Ajuste | `develop` | `main` |
| --- | --- | --- |
| Restringir eliminación | Sí | Sí |
| Bloquear *force-push* | Sí | Sí |
| Exigir Pull Request | Sí | Sí |
| Aprobaciones requeridas | 1 | 1 |
| Invalidar aprobaciones con nuevos commits | Sí | Sí |
| Métodos de merge permitidos | Merge, Squash | Solo Merge |
| Exigir *Code Owners* | No | No |
| Checks requeridos | `backend-tests`, `frontend-tests`, `ai-core-tests`, `contract-lint` | Los mismos |

5. Crear los entornos `develop` y `production` en *Settings → Environments*; `production` representa la demo estable y requiere al Tech Lead como revisor obligatorio.
6. Cargar los secretos: `RENDER_DEPLOY_HOOK_BACKEND`, `RENDER_DEPLOY_HOOK_AI_CORE` y la clave pública de cifrado de backups. Definir la variable `DEPLOY_SOURCE_BRANCH = develop`.
7. Activar GitHub Discussions y crear el hilo **Arquitectura y Contratos API**.
8. Activar *Secret scanning*, *Push protection* y *Dependabot alerts*.
9. El Project ECO-SHOP ya existe y queda configurado como se describe en la sección 16; no recrearlo ni cambiar sus ajustes.
10. Mantener `ARCHITECTURE.md` y `CONTRIBUTING.md` en la raíz. Añadir contratos, plantillas y CODEOWNERS cuando estén definidos; verificar slugs de equipos antes de activar CODEOWNERS.
11. Abrir un PR de prueba para validar reglas, checks y automatizaciones.

## 20. Definition of Ready y Definition of Done

**Un ticket entra a *Ready* si:** tiene criterios de aceptación, alcance SÍ y NO, documentos que debe leer y dependencias resueltas.

**Un ticket pasa a *Done* si:** el código está integrado en `develop`, las pruebas y los checks pasan, el PR fue aprobado, la documentación y los contratos afectados se actualizaron y el issue se cerró.
