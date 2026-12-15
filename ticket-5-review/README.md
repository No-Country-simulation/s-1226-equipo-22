# Propuesta de revisión para el ticket #5

Propuesta en Java 25 para revisar el modelo de carga de factores ambientales y las operaciones base del impacto. Se contrastó con `ARCHITECTURE.md` versión 1.3 en `develop`, que el propio documento define como fuente de verdad. No contiene factores numéricos ni inventa fuentes o datos de productos.

## Archivos

- `java/EcoShopEnvironmentalModel.java`: records y validaciones para los campos definidos en las tablas ambientales de Architecture 1.3: `emission_factor_sets`, `emission_factors`, `materials`, `country_distances` y `category_baselines`; también valida la entrada ambiental declarada por producto.
- `java/EcoShopEnvironmentalCalculator.java`: operaciones de materiales, empaque, transporte, huella declarada, clasificación y redondeo.

Los archivos Java usan identificadores en inglés que coinciden con sus clases. La documentación está en español, según `CONTRIBUTING.md`.

## Fórmulas implementadas

- Materiales: `E_materiales = Σ(masa_kg × FE_material)`.
- Empaque: `E_empaque = Σ(masa_kg × FE_material)`. Solo se omite cuando `no_packaging = true`.
- Masa transportada: `masa_total = Σ masa_materiales + Σ masa_empaque`.
- Transporte al país habilitado `c`: `E_transporte(c) = (masa_total / 1000) × D(origen, c, modo) × FE_transporte(modo)`.
- Total estimado: `E_total(c) = E_materiales + E_empaque + E_transporte(c)`.
- Huella declarada: `E_total(c) = declared_footprint_kg_co2e + E_transporte(c)`; la cifra declarada reemplaza el cálculo separado de materiales y empaque.
- Nivel: `r = E_total / línea_base`. Los umbrales se reciben como datos porque Architecture los sitúa en `impact_config`; sin línea base el resultado es `UNRATED`. `NEUTRAL` requiere certificación verificada y no vencida, y conserva la huella bruta.
- Redondeo: cálculo a 3 decimales y presentación a 2, `HALF_UP`.

`BigDecimal` mantiene la precisión decimal. La validación impide calcular sin materiales, sin una declaración explícita de ausencia de empaque, con masas no positivas, con datos de distancia incompatibles o mezclando versiones de factores.

## Decisiones de Architecture aplicadas

- Los únicos tipos de factor aceptados son `MATERIAL` y `TRANSPORT`. Sus unidades son `kg CO2e/kg` y `kg CO2e/t-km`.
- Los factores guardan `set_version`, `code`, `kind`, `unit`, `value`, `source_name`, `source_year` y `notes`. La licencia se verifica al cargar el conjunto y se deja constancia en el issue de carga; no se inventa una columna de licencia que no está en el esquema.
- Las distancias son datos administrados por el equipo, con origen, destino, modo y kilómetros. El método exige que la distancia coincida con el país de origen, destino y modo de la entrada.
- La arquitectura permite México y Argentina según configuración. Argentina está apagada por defecto en la demo; este código no fija un destino.
- `ImpactService` es el dueño del cálculo y el único que escribe `product_impact`. Este código es un ejercicio de dominio para revisión; todavía no es un servicio Spring integrado ni implementa persistencia.
- No agregué los campos extensos del estudio que no existen en el esquema de la arquitectura, como regiones, límites de ciclo de vida, licencias por factor, gases cubiertos o desglose detallado de sustancias.

## Diferencia que requiere decisión del equipo

El documento de modelo ambiental propone más actividades de fabricación y factores adicionales. Architecture 1.3 limita el cálculo almacenado a materiales, empaque y transporte, y ofrece `declared_footprint_kg_co2e` como alternativa para una cifra que incluye materiales y fabricación. Por eso esta propuesta no suma un término de fabricación separado ni incorpora `ENERGY`, `PROCESS`, `CHEMICAL` o `WASTE` como tipos activos. Alberto y Leandro pueden decidir si quieren cambiar Architecture antes de ampliar el modelo.

La relación entre `materials.code` y `emission_factors.code` debe confirmarse al cargar el conjunto, porque Architecture define ambas claves pero no especifica una tabla de correspondencia adicional. La calculadora actual las asocia por código para mostrar la operación.

También debe acordarse cómo guardar el desglose `kg_materials` y `kg_packaging` de `product_impact` cuando se usa una huella declarada: la arquitectura indica que esa cifra reemplaza el cálculo de materiales y empaque, pero no aclara en ese apartado qué valores se persisten para ambos componentes. El resultado de esta propuesta es un resumen de cálculo y no un registro listo para persistir.

## Flujo para subirlo a revisión

- Rama desde `develop`: `task/5-environmental-factor-model`.
- Título del PR: `[#5] Modelo de factores ambientales`.
- Ejemplo de commit: `feat: add environmental factor model`.
- Abrir el PR hacia `develop`, vincular el issue #5 y describir los cambios y su validación manual. La aprobación e integración quedan a cargo de otra persona, según `CONTRIBUTING.md`.

## Estado de entrega

Estos archivos están en una carpeta local fuera del repositorio Git conectado a esta conversación. No cambié GitHub ni subí archivos. Revisé el contenido de Architecture 1.3 y ajusté el modelo a su esquema y fórmulas; no ejecuté compilación ni pruebas. Para integrarlo como código de backend todavía hacen falta el paquete acordado, la integración con Spring/Maven y la validación de Alberto. Para el ticket de Producto también se deben preparar los datos iniciales con sus fuentes y revisión de licencias; este código no reemplaza esa carga de datos.
