# BravoVa

![iOS](https://img.shields.io/badge/iOS-26%2B-black?logo=apple)
![Swift](https://img.shields.io/badge/Swift-SwiftUI-F05138?logo=swift&logoColor=white)
![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-3DDC84?logo=android&logoColor=white)
![IA](https://img.shields.io/badge/Brav%20IA-Gemini-4285F4?logo=googlegemini&logoColor=white)
![Arquitectura](https://img.shields.io/badge/arquitectura-hexagonal-6E40C9)

App de compras para **Supermercados Bravo** y **El Arca Petshop** (República Dominicana): catálogo oficial completo (4,710 productos de Bravo y 1,140 de El Arca) con las fotos de la app oficial, carrito, listas, pedidos con seguimiento en vivo, tarjeta **Bravísima** con puntos que se canjean al pagar e historial de puntos, y el asistente **Bravo IA**.

Desde la **4.0** la app es **100 % Swift / SwiftUI** (iOS 26, Liquid Glass). Desde la **4.2** cada versión publica dos IPA: **BravoVa** y **BravDev**, la app para administrarla.

**Android** vuelve como app nativa en **Kotlin y Jetpack Compose** (`bravova-android/`): las mismas pantallas, funciones y catálogo que iOS, con **desenfoque (Haze)** en las barras donde iOS usa Liquid Glass. Desde la **4.7** habla el idioma de Android sin perder la esencia de iOS: barra de pestañas flotante con indicador de Material 3, interruptores y selectores de Material 3, flecha de atrás con el título a la izquierda, listas como los ajustes de Android 16 (cada fila separada por un hueco, íconos en círculos tonales) y botones flotantes y buscadores en vidrio esmerilado como el de Android 16. El pago vuelve a ser el de la app original: Google Pay (Android), Apple Pay (iOS) o tarjeta de crédito o débito, sin pago contra entrega; el cobro lo hace Bravo. Con la misma cuenta de Google, los pedidos (y con ellos los puntos Bravísima) se sincronizan entre iPhone y Android por Cloud Firestore. El asistente se llama Bravo IA y su lista de productos lleva fotos; Android usa la letra Google Sans Flex redondeada, y las dos apps tienen una interfaz más espaciosa. Se ve en la misma proporción que en el iPhone (en teléfonos más anchos todo se agranda hasta igualar los 402 puntos del iPhone) y vibra en los mismos momentos, con el motor háptico del teléfono. La paridad archivo por archivo está en [`docs/android-paridad.md`](docs/android-paridad.md). Desde la **4.5**, **BravDev también es app de Android** (`bravova-android/bravdev/`), con las mismas cuatro pestañas y el mismo candado, y cada versión publica dos APK.

**BravoVa Expressive** (`bravova-android/expressive/`, desde la **4.8**) es una vista previa escondida: la misma compra rediseñada solo con **Material 3 Expressive** para Android 17 en adelante. Se llega por un huevo de pascua de BravoVa (escribe «expressive» en un buscador o en Bravo IA) y su APK sale en cada publicación. Comparte con BravoVa el módulo `:core`. Por ahora no se desarrolla más; el plan está en [`docs/plan-material-expressive.md`](docs/plan-material-expressive.md).

## BravDev y la nube

BravDev cambia precios, nombres, etiquetas, productos ocultos, la venta por libra, el costo del envío y el aviso de Inicio (pestaña **Tienda**), y los publica como un único `contenido.json` en el repositorio de datos **`Joypawbs/BravoVa-datos`** (separado del código, a propósito). BravoVa lo lee de la CDN pública de GitHub y lo aplica sin reinstalar.

| Pieza | Qué hace |
|---|---|
| `Nube/RemoteContent.swift` | El formato publicado (con `revision`) y su validación: SKUs del catálogo, precio > 0, textos con tope. Lo comparten las dos apps |
| `Adapters/RemoteContentReader.swift` | `RemoteContentPort` de BravoVa: lee `raw.githubusercontent.com` sin claves y guarda la última copia buena en disco |
| `App/RemoteUpdates.swift` | Al arrancar espera hasta 1 s: si llega, la tienda abre con los cambios; si no, se aplica en el próximo arranque |
| `BravDev/App/DevStore.swift` | Borrador y última revisión conocida guardados en el iPhone; publica con el `sha` del archivo (409 = otro publicó: recarga sin perder lo editado) |
| `BravDev/Nube/TokenVault.swift` | El token de GitHub solo en el llavero (`WhenPasscodeSetThisDeviceOnly`: se borra si el iPhone se queda sin código), nunca en registros |
| `BravDev/Seguridad/AppLock.swift` | Candado de la app: Face ID o Touch ID con el código del iPhone de respaldo, al abrir y al volver del fondo. Sin código en el iPhone, BravDev no abre. `LockWindow` lo pone en su propia ventana, encima de hojas y diálogos |
| `bravdev/` (Android) | La misma BravDev en Kotlin y Compose. Toma de BravoVa solo los archivos que no dependen de nada más (modelos, `RemoteContent`, venta por libra, texto, colores de marca y `Money`), archivo por archivo como el target de iOS. El token va cifrado con una clave del llavero de Android que no sale del teléfono y sin copias de seguridad; el candado pide huella, cara o el PIN del teléfono (sin bloqueo de pantalla no abre) y en el selector de apps solo se ve una tapa lisa. Escribe el mismo JSON que iOS (`schema`, `products` y la fecha sin fracciones de segundo, que Swift exige) |

El token es *fine-grained*, limitado a `BravoVa-datos` con **Contents: lectura y escritura**: aunque se pierda el iPhone, no puede tocar el código de la app. Desde la **4.2.1**, BravDev además se bloquea: con el iPhone desbloqueado en otras manos no se puede abrir ni publicar, y en el selector de apps solo se ve una tapa lisa. En la **4.2.2** sus campos de texto tienen «Ocultar teclado» (y se cierra deslizando hacia abajo). Lo que cambia la app (pantallas, funciones) sigue necesitando una IPA nueva, y los pedidos siguen siendo locales.

En la **4.3** el JSON gana dos campos opcionales sin cambiar de esquema (`schema` sigue en 1): `byWeight` por producto y `deliveryFees` por tienda (0 a RD$2.000; sin publicar, BravoVa dice «Se confirma al entregar» y nunca inventa un monto). Las versiones anteriores los ignoran, pero un BravDev viejo los borraría al publicar: hay que instalar las dos IPA de la 4.3.

## Bravo IA

El asistente responde con Gemini y nunca inventa datos: el modelo solo elige productos por SKU y recetas verificadas; precios, totales e ingredientes los pone la app desde el catálogo.

| Qué hace | Cómo |
|---|---|
| Entiende sinónimos y dominicanismos ("guineítos", "pa' la gripe") | Con miles de productos, cada mensaje lleva a Gemini los 250 que vienen al caso (sinónimos incluidos) y solo puede recomendar SKUs de esa lista |
| Sigue la conversación ("¿y para 8?") | Historial real en turnos, con los SKUs ya recomendados |
| Responde en ~1 s y se ve mientras escribe | Prefijo estable (caché implícita de Gemini), esquema con `respuesta` primero |
| No se queda colgada | 10 s sin datos = siguiente modelo; reintento tras 503; tope de salida |

| Recetas para otra cantidad de personas ("sancocho para 6") | La app escala solo el número inicial de cada cantidad: ¼ ½ ¾, unidades enteras cuando la original lo era y plural/singular correcto |

`tools/bravia_bench.py` (workflow *Bravo IA (banco de pruebas)*) mide velocidad y relevancia con preguntas reales antes de cada cambio.

## Identidad y diseño

Los colores de marca no cambian (`UI/Kit/Brand.swift`); todo lo demás sale de `UI/Kit/Theme.swift`, así cada pantalla se ve y se mueve igual.

| Pieza | Qué es |
|---|---|
| `Motion` | Tres muelles: `snappy` (carrito y botones), `smooth` (navegar, cambiar de tienda), `bouncy` (logros). Con *Reducir movimiento* todo pasa a fundidos |
| `Radius` / `Space` | 3 radios de esquina (14 · 20 · 26) y espacios en múltiplos de 4 |
| `surface()` · `pressable()` | Tarjeta con relieve y botón que se hunde al tocarlo |
| `Carousel` · `SectionHeader` | El carrusel y el encabezado de sección de toda la app |
| Zoom (`ProductZoom.swift`) | La ficha del producto crece desde la tarjeta tocada (iOS 26) |
| `Adapters/Haptics.swift` | Core Haptics: un patrón propio por momento (carrito, pedido, tienda, Bravo IA…), respetando *Ajustes › Vibraciones* |

El icono (`AppIcon.icon`, Icon Composer) tiene 3 grupos de vidrio poco translúcidos para que los bordes salgan nítidos: la "b" del carrito, las ruedas y la hoja, y tres destellos blancos. El de BravDev (`BravDev/AppIcon.icon`, vista previa en `docs/iconos/bravdev.png`) es un plano técnico en rojo con la "b" en dos piezas planas (asta y bucle): el vidrio lo pone iOS.

## Carrito y pedidos

**Sin conexión:** un pedido hecho sin internet queda *Esperando conexión* (`Order.waiting`) y `Adapters/Connectivity.swift` (NWPathMonitor) lo confirma solo al volver la red: el seguimiento y los avisos cuentan desde ese momento (`Order.startedAt`). BravoVa no tiene servidor de pedidos, así que no se presenta como "enviado a la tienda".

Mientras compras, la barra "Ver carrito" (artículos y total) queda sobre las pestañas de Inicio y Catálogo. Cada tienda tiene su propio carrito: lo de Bravo y lo de El Arca no se mezclan en un mismo pedido, y si la otra tienda tiene productos pendientes el carrito avisa y deja cambiar con un toque. Cada pedido se guarda con su tienda y su sucursal; "Volver a pedir" cambia a esa tienda primero. Los avisos y el pedido en vivo de la pantalla de bloqueo se quitan al borrar el pedido.

Desde la **4.3**, a partir de lo que más se repite en las reseñas de la app original:

| Qué | Dónde |
|---|---|
| **Por libra.** Frutas, vegetales, carnes, pescados, embutidos y quesos con precio por libra se piden de ½ en ½ lb, con total aproximado (se pesa al preparar). BravDev lo cambia por producto | `Domain/Weighing.swift` (`SaleUnit`) |
| **Cantidades en su unidad.** Carrito, listas y pedidos guardan `Double` (unidades o libras): lo guardado antes como entero se lee igual, sin migrar | `Domain/Cart.swift`, `Orders.swift`, `ShoppingLists.swift` |
| **Nota por producto** («maduros», «sin grasa») con ideas según el pasillo; tocar un producto del carrito abre su ficha | `UI/CartView.swift`, `UI/CartExtras.swift` |
| **Compartir el carrito.** Texto para WhatsApp y un enlace (`docs/carrito.html` en GitHub Pages → `bravova://carrito?c=BRV-001*2,BRV-085*1.5`). Solo SKUs y cantidades; quien lo abre lo revisa antes de sumarlo | `Domain/SharedCart.swift` |
| **Direcciones guardadas** con referencia y la puerta marcada en el mapa (tocar, buscar lo escrito o la ubicación actual). Cada pedido dice a cuál va; el seguimiento usa ese punto | `Domain/Addresses.swift`, `UI/AddressesView.swift` |
| **Código de entrega** de 4 cifras por pedido. Hoy solo lo ve el cliente: la tienda no lo pide porque BravoVa no le envía los pedidos | `Order.pin` |
| **«Se me olvidó algo»** suma productos al pedido mientras se prepara (marcados «Añadido después») | `UI/AddToOrderView.swift` |
| **Total con envío** cuando BravDev lo publica | `CheckoutView` |

## Se te está acabando (recompra inteligente)

Con los pedidos de verdad, BravoVa aprende cada cuánto compras cada producto y te lo sugiere antes de que se acabe. Todo se calcula en el teléfono, sin servidor y sin IA, y nunca se inventa: con una sola compra no hay sugerencia.

| Qué | Cómo |
|---|---|
| **Ritmo por producto** | Días por unidad entre una compra y la siguiente (mediana, para que un viaje atrasado no lo desvíe). Llevar el doble alarga la espera. Compras a menos de 2 días son el mismo viaje («se me olvidó algo») |
| **Tarjeta en Inicio** | «Se te está acabando» desde 2 días antes: cada producto con su cantidad de costumbre (+1, +1½ lb), **Agregar todo** de un toque y **Ahora no** (lo esconde media vuelta de su ciclo). No sale lo que ya está en el carrito ni lo que se dejó de comprar (más de un ciclo sin pedirlo) |
| **Aviso** | Un solo aviso programado a la vez, a las 10 am del día en que algo pasa a «se te está acabando», con botón **Añadir al carrito** (`bravova://reponer?tienda=bravo&agregar=1`). Se recalcula al abrir la app y con cada pedido; se apaga en *Cuenta › Avisos* |
| **Dónde** | `Domain/Restock.swift` y `domain/Restock.kt` (mismo cálculo, pruebas en `RestockTest.kt`) |

## Búsqueda

Sin tildes ni mayúsculas y por todas las palabras ("arroz 5 lb", "leche evaporada"): el catálogo guarda un índice normalizado que se calcula una sola vez, así escribir no recalcula miles de nombres en cada tecla. Primero lo que empieza con lo buscado; se puede filtrar por pasillo, por **Marca Bravo** (solo sale cuando los resultados mezclan la marca propia con otras) y ordenar por precio.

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
│   ├── Domain/           Modelos, carrito, listas, pedidos, motor de Bravo IA y Ports.swift
│   ├── Adapters/         Gemini, Firebase Auth, catálogo JSON, fotos, avisos, dictado, almacenamiento
│   ├── UI/               Pantallas (UI/Kit: componentes y marca)
│   └── Resources/Datos/  catálogo, recetas, descripciones y fotos (JSON)
├── BravoWidgets/         Widgets y Live Activity del pedido
├── Shared/               Tipos compartidos con los widgets
├── Nube/                 Contenido publicado desde BravDev (compartido por las dos apps)
└── BravDev/              App de administración: App/, Nube/ (GitHub y llavero), Seguridad/ (Face ID), UI/ y su icono
bravova-android/          Android (Kotlin + Compose): core/ (domain/, adapters/, app/ y el arranque Bootstrap, compartidos), app/ (BravoVa: ui/ con vidrio de Haze, widgets/ con Glance), expressive/ (BravoVa Expressive: ui/ solo con Material 3 Expressive) y bravdev/ (BravDev para Android)
tools/                    Fotos (recorte oficial con Vision) y banco de pruebas de Bravo IA
docs/notas-de-version/    Notas de cada versión (release.yml publica la de la etiqueta)
docs/                     Diseño de la app Swift e investigación previa
.github/workflows/        Compilación con capturas, publicación y herramientas
legacy/                   Código anterior solo como referencia (no se compila)
```

| En `legacy/` | Qué era |
|---|---|
| `android-kmp/` | App Kotlin Multiplatform (Android) hasta la 3.x; la de ahora es `bravova-android/` |
| `web/` | Réplica web |
| `scripts/`, `github-scripts/`, `fotos-busqueda/` | Herramientas de fotos y catálogo de la 3.x |
| `workflows/` | Workflows de Android y web que ya no corren |

## Compilar y publicar

| Workflow | Para qué |
|---|---|
| `ios-swift.yml` | En cada PR o a mano: compila BravoVa y BravDev en el simulador, saca capturas de cada pantalla de las dos y comprueba que Bravo IA responde con Gemini y que el catálogo carga completo |
| `release.yml` | Al subir una etiqueta `vX.Y.Z`: compila y publica `BravoVa-vX.Y.Z-ios-sin-firmar.ipa` y `BravDev-vX.Y.Z-ios-sin-firmar.ipa` (instalar con AltStore o Sideloadly) y `BravoVa-vX.Y.Z-android.apk` y `BravDev-vX.Y.Z-android.apk`, firmados con la clave de los secretos `BRAVOVA_KEYSTORE_BASE64` y `BRAVOVA_KEYSTORE_PASSWORD`, con las notas de `docs/notas-de-version/vX.Y.Z.md` |
| `android.yml` | En cada PR que toque Android o el catálogo, o a mano: pruebas del dominio de las dos apps, APK de prueba de BravoVa y BravDev, y capturas de cada pestaña de las dos en un emulador (dice si Bravo IA respondió con Gemini o sin IA) |
| `recortar-fotos.yml` | A mano: recorta con Vision la foto principal de cada producto y la guarda como `recorte/<SKU>.webp` en la rama `fotos-ia` |
| `bravia-bench.yml` | Banco de pruebas de Bravo IA: a mano y en PRs que tocan el motor o el banco |

La clave de Gemini vive solo en el secreto `GEMINI_API_KEY` del repositorio; nunca en el código.

## Fotos

Desde la **4.6** el catálogo es el **oficial**: 5,850 productos (4,710 de Bravo y 1,140 de El Arca) con nombre, precio, sección, venta por unidad o por libra y número de artículo de la app oficial (SKU `BRV-<número>` / `ARC-<número>`). Sus fotos (9,865: la principal y las del carrusel de la ficha, `<SKU>-2.jpg`…) viven en la rama `fotos-ia`, carpeta `oficial/`, como JPEG de 600 px con fondo blanco; `fotos.json` da la principal y `fotos_extra.json` las demás. La app les quita el fondo y las centra, con un umbral estricto (solo el blanco casi puro del borde, y los huecos grandes de ese mismo blanco) para no comerse los empaques blancos. Las tarjetas de Inicio miden 170 de ancho con foto de 170×150. Las descripciones (`descripciones.json`) se escriben solo con datos de la ficha oficial —nombre, presentación, sección, forma de venta y marca Bravo—, sin inventar ingredientes ni beneficios. Las recetas apuntan a productos reales; si el catálogo no tiene uno que corresponda (carne de res, chivo…), el ingrediente queda sin botón de compra.

A las fotos oficiales les hace el recorte un CI de macOS con Vision (`recortar-fotos.yml`, a mano): quita el fondo de la foto principal y la deja centrada sobre un cuadrado transparente, y la guarda como `fotos-ia/recorte/<SKU>.webp` (solo la principal, no las del carrusel). Las apps bajan ese recorte primero; si no existe (Vision falló o es un producto nuevo), bajan el JPG y lo recortan al vuelo como antes. Ya no se empaqueta ninguna foto en la app. `ProductPhotos` busca en este orden: memoria → recorte oficial → disco → internet (lo bajado queda en disco). Los datos de nutrición (Open Food Facts) usan el código de barras de la foto original del catálogo.
