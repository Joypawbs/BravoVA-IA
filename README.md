# BravoVa

![iOS](https://img.shields.io/badge/iOS-26%2B-black?logo=apple)
![Swift](https://img.shields.io/badge/Swift-SwiftUI-F05138?logo=swift&logoColor=white)
![IA](https://img.shields.io/badge/Brav%20IA-Gemini-4285F4?logo=googlegemini&logoColor=white)
![Arquitectura](https://img.shields.io/badge/arquitectura-hexagonal-6E40C9)

App de compras para **Supermercados Bravo** y **El Arca Petshop** (República Dominicana): catálogo de 750 productos con fotos de estudio, carrito, listas, pedidos con seguimiento en vivo, tarjeta **Bravísima** y el asistente **Brav IA**.

Desde la **4.0** la app es **100 % Swift / SwiftUI** (iOS 26, Liquid Glass) y cada versión publica solo la **IPA**.

## Brav IA

El asistente responde con Gemini y nunca inventa datos: el modelo solo elige productos por SKU y recetas verificadas; precios, totales e ingredientes los pone la app desde el catálogo.

| Qué hace | Cómo |
|---|---|
| Entiende sinónimos y dominicanismos ("guineítos", "pa' la gripe") | Gemini ve el **catálogo completo** de la tienda, no una preselección por palabras |
| Sigue la conversación ("¿y para 8?") | Historial real en turnos, con los SKUs ya recomendados |
| Responde en ~1 s y se ve mientras escribe | Prefijo estable (caché implícita de Gemini), esquema con `respuesta` primero |
| No se queda colgada | 10 s sin datos = siguiente modelo; reintento tras 503; tope de salida |

| Recetas para otra cantidad de personas ("sancocho para 6") | La app escala solo el número inicial de cada cantidad: ¼ ½ ¾, unidades enteras cuando la original lo era y plural/singular correcto |

`tools/bravia_bench.py` (workflow *Brav IA (banco de pruebas)*) mide velocidad y relevancia con preguntas reales antes de cada cambio.

## Identidad y diseño

Los colores de marca no cambian (`UI/Kit/Brand.swift`); todo lo demás sale de `UI/Kit/Theme.swift`, así cada pantalla se ve y se mueve igual.

| Pieza | Qué es |
|---|---|
| `Motion` | Tres muelles: `snappy` (carrito y botones), `smooth` (navegar, cambiar de tienda), `bouncy` (logros). Con *Reducir movimiento* todo pasa a fundidos |
| `Radius` / `Space` | 3 radios de esquina (14 · 20 · 26) y espacios en múltiplos de 4 |
| `surface()` · `pressable()` | Tarjeta con relieve y botón que se hunde al tocarlo |
| `Carousel` · `SectionHeader` | El carrusel y el encabezado de sección de toda la app |
| Zoom (`ProductZoom.swift`) | La ficha del producto crece desde la tarjeta tocada (iOS 26) |
| `Adapters/Haptics.swift` | Core Haptics: un patrón propio por momento (carrito, pedido, tienda, Brav IA…), respetando *Ajustes › Vibraciones* |

El icono (`AppIcon.icon`, Icon Composer) tiene 3 grupos de vidrio poco translúcidos para que los bordes salgan nítidos: la "b" del carrito, las ruedas y la hoja, y tres destellos blancos.

## Carrito y pedidos

**Sin conexión:** un pedido hecho sin internet queda *Esperando conexión* (`Order.waiting`) y `Adapters/Connectivity.swift` (NWPathMonitor) lo confirma solo al volver la red: el seguimiento y los avisos cuentan desde ese momento (`Order.startedAt`). BravoVa no tiene servidor de pedidos, así que no se presenta como "enviado a la tienda".

Mientras compras, la barra "Ver carrito" (artículos y total) queda sobre las pestañas de Inicio y Catálogo. Cada tienda tiene su propio carrito: lo de Bravo y lo de El Arca no se mezclan en un mismo pedido, y si la otra tienda tiene productos pendientes el carrito avisa y deja cambiar con un toque. Cada pedido se guarda con su tienda y su sucursal; "Volver a pedir" cambia a esa tienda primero. Los avisos y el pedido en vivo de la pantalla de bloqueo se quitan al borrar el pedido.

## Búsqueda

Sin tildes ni mayúsculas y por todas las palabras ("arroz 5 lb", "leche evaporada"): el catálogo guarda un índice normalizado que se calcula una sola vez, así escribir no recalcula 750 nombres en cada tecla. Primero lo que empieza con lo buscado; se puede filtrar por pasillo y ordenar por precio.

## Arquitectura

Hexagonal (puertos y adaptadores): el dominio no sabe de dónde vienen ni a dónde van los datos.

```mermaid
flowchart LR
  UI["UI/ (SwiftUI)"] --> App["App/ (estado y navegación)"]
  App --> Domain["Domain/ (reglas + puertos)"]
  Adapters["Adapters/ (UserDefaults, Gemini, Firebase, fotos, notificaciones)"] -. implementan .-> Domain
```

```
bravova-ios/
├── project.yml           Proyecto (XcodeGen): cada carpeta entra sola
├── BravoVa/
│   ├── App/              Arranque, estado global, enlaces bravova:// y atajos
│   ├── Domain/           Modelos, carrito, listas, pedidos, motor de Brav IA y Ports.swift
│   ├── Adapters/         Gemini, Firebase Auth, catálogo JSON, fotos, avisos, dictado, almacenamiento
│   ├── UI/               Pantallas (UI/Kit: componentes y marca)
│   └── Resources/Datos/  catálogo, recetas, descripciones y fotos (JSON)
├── BravoWidgets/         Widgets y Live Activity del pedido
└── Shared/               Tipos compartidos con los widgets
tools/                    Fotos (recorte con Vision y empaquetado en la app) y banco de pruebas de Brav IA
docs/notas-de-version/    Notas de cada versión (release.yml publica la de la etiqueta)
docs/                     Diseño de la app Swift e investigación previa
.github/workflows/        Compilación con capturas, publicación y herramientas
legacy/                   Código anterior solo como referencia (no se compila)
```

| En `legacy/` | Qué era |
|---|---|
| `android-kmp/` | App Kotlin Multiplatform (Android) hasta la 3.x |
| `web/` | Réplica web |
| `scripts/`, `github-scripts/`, `fotos-busqueda/` | Herramientas de fotos y catálogo de la 3.x |
| `workflows/` | Workflows de Android y web que ya no corren |

## Compilar y publicar

| Workflow | Para qué |
|---|---|
| `ios-swift.yml` | En cada PR o a mano: compila en el simulador, saca capturas de cada pantalla y comprueba que Brav IA responde con Gemini y que el catálogo carga completo |
| `release.yml` | Al subir una etiqueta `vX.Y.Z`: compila y publica solo `BravoVa-vX.Y.Z-ios-sin-firmar.ipa` (instalar con AltStore o Sideloadly), con las notas de `docs/notas-de-version/vX.Y.Z.md` |
| `recortar-fotos.yml` | A mano: quita el fondo de las fotos de estudio con Vision (rama `fotos-ia`) |
| `bravia-bench.yml` | Banco de pruebas de Brav IA: a mano y en PRs que tocan el motor o el banco |

La clave de Gemini vive solo en el secreto `GEMINI_API_KEY` del repositorio; nunca en el código.

## Fotos

Las 750 fotos son de estudio, generadas sin marcas y recortadas con la herramienta de Apple que separa el sujeto del fondo; viven como PNG transparentes en la rama `fotos-ia`. `tools/preparar_fotos.sh` (en ambos workflows, antes de XcodeGen) las baja a 512 px, las comprime con pngquant y las mete en la app, así se ven sin conexión desde el primer arranque. `ProductPhotos` busca en este orden: memoria → app → disco → internet (lo bajado queda en disco). Los datos de nutrición (Open Food Facts) usan el código de barras de la foto original del catálogo.
