# BravoVa para Android: paridad con iOS

App nativa en Kotlin y Jetpack Compose (`bravova-android/`). Es el mismo diseño de la app de iOS, con
**desenfoque (Haze)** donde iOS usa Liquid Glass. Usa el mismo catálogo (los JSON de
`bravova-ios/BravoVa/Resources/Datos`), las mismas claves de guardado y la misma arquitectura hexagonal.

| iOS (Swift) | Android (Kotlin) | Estado |
|---|---|---|
| Domain/Models, Text, Weighing, Cart, Favorites, ShoppingLists, Addresses, Orders, RecipeScaling, SharedCart | domain/ | Hecho |
| Domain/BravIaEngine | domain/BravIaEngine.kt (con pruebas) | Hecho |
| Nube/RemoteContent, ProductPatching | domain/RemoteContent.kt, app/RemoteUpdates.kt | Hecho |
| Adapters/Catalog, UserDefaultsStore, RemoteContentReader, Connectivity | adapters/Catalog.kt, Storage.kt, Connectivity.kt | Hecho |
| Adapters/BraviaServer | core: adapters/BraviaServer.kt (+ AppCheckProviders en app/src/debug y app/src/release) | Hecho |
| Adapters/ProductPhotos (fotos y recorte) | adapters/ProductPhotos.kt, ProductCutout.kt | Hecho |
| Adapters/Haptics (Core Haptics) | adapters/Haptics.kt (composiciones de vibración) | Hecho |
| Adapters/Notifier + Live Activity | adapters/Notifier.kt (avisos con AlarmManager y notificación en curso) | Hecho |
| Adapters/CurrentLocation, búsqueda de Apple Maps | adapters/Places.kt (ubicación y Geocoder) | Hecho |
| Face ID al confirmar | adapters/DeviceAuth.kt (huella, rostro o PIN del teléfono) | Hecho |
| Adapters/Dictation | Reconocedor de voz del sistema (no pide permiso de micrófono) | Hecho |
| Adapters/AuthService (Google, Apple) | adapters/AuthService.kt (Google con Credential Manager + Firebase Auth), ui/SignIn.kt | Hecho (Google; Apple no) |
| App/AppState, Router, RemoteUpdates | app/ | Hecho |
| UI/Kit (Theme, Brand, Formatting, botones, listas agrupadas) | ui/kit/ (Theme, Glass, Controls, Navigation, Map) | Hecho |
| UI/HomeView, HomeExtras | ui/Home.kt | Hecho |
| UI/CatalogView, SearchContent | ui/Catalog.kt, Search.kt | Hecho |
| UI/ProductDetailView, ProductExtras, QuickView | ui/ProductDetail.kt, Products.kt | Hecho |
| UI/CartView, CartExtras, CheckoutView | ui/Cart.kt, Checkout.kt | Hecho |
| UI/AccountView, ListsView, SettingsView, NoticesView, FavoritesView | ui/Account.kt | Hecho |
| UI/AddressesView | ui/Addresses.kt (mapa de OpenStreetMap) | Hecho |
| UI/TrackingView, AddToOrderView | ui/Tracking.kt | Hecho |
| UI/BravIaView, BravIaModel | ui/BravIa.kt, BravIaModel.kt | Hecho |
| UI/BravisimaView (Code 128 con CoreImage) | ui/Bravisima.kt, domain/Code128.kt (con pruebas) | Hecho |
| UI/ScannerView (VisionKit) | ui/Scanner.kt (CameraX + ML Kit, en el teléfono) | Hecho |
| UI/WelcomeView | ui/Welcome.kt | Hecho |
| UI/EasterEggs, EasterOverlay, ChipSynth | ui/easter/, adapters/ChipSynth.kt | Hecho |
| BravoWidgets (widgets) | widgets/Widgets.kt (Glance) | Hecho |
| Atajos del ícono, enlaces bravova:// | res/xml/shortcuts.xml, intent-filter | Hecho |

## Lo que cambia en Android (y por qué)

| En iOS | En Android | Por qué |
|---|---|---|
| Apple Maps (mapa, ruta y búsqueda) | Mapa de OpenStreetMap; búsqueda con el Geocoder del teléfono | Sin Google Maps no hace falta clave de API |
| Ruta en carro de Apple Maps para el tiempo de llegada | Distancia en línea recta × 1.3 a 25 km/h (mínimo 5 min) | No hay servicio de rutas sin clave; la pantalla dice que es un estimado |
| Iniciar sesión con Google o Apple | Solo Google, con la hoja de cuentas del teléfono | «Iniciar sesión con Apple» en Android necesita configurar Apple en Firebase (Services ID y clave), que iOS no usa |
| SF Pro (fuente del sistema) | Inter, con su eje óptico y el espaciado dinámico que imita al de SF | La licencia de SF Pro no permite usarla fuera de equipos Apple |
| Live Activity y Dynamic Island | Notificación en curso con la barra de progreso | Es lo equivalente en Android |
| Brillo al máximo con el código grande | Igual, con el brillo de la ventana | — |

## Liquid Glass → desenfoque

| Donde iOS usa vidrio | En Android |
|---|---|
| Barra de pestañas | Barra inferior desenfocada sobre el contenido |
| Barra de arriba (sin franja, el contenido se desvanece al pasar) | Desenfoque progresivo: fuerte arriba y nada abajo |
| Botones de la barra: grupo de la derecha en una cápsula, atrás y cerrar en círculo | Cápsula y círculo desenfocados |
| Menús (tienda, orden, listas, Bravo IA, selectores) | Menú desenfocado de esquinas grandes, ícono a la derecha y marca a la izquierda, crece desde el botón |
| Barras de abajo con la acción principal (Continuar, Confirmar, Añadir al carrito) | Barra desenfocada de borde a borde |
| Composer y botones de Bravo IA, burbujas flotantes (carrito, sumar al pedido, escáner) | Cápsula desenfocada |
| `.glassProminent` (botón principal) | Rojo de la marca, sólido |
| `.glass` (botón secundario) | Cápsula desenfocada |
| El logo | Sin vidrio ni desenfoque (igual que iOS) |

El desenfoque real usa Android 12 o superior. En versiones anteriores, la misma superficie queda
translúcida, sin desenfoque.

## Probar

```
cd bravova-android
./gradlew :app:testDebugUnitTest      # pruebas del dominio (Code 128, texto y motor de Bravo IA)
./gradlew :app:assembleDebug          # APK de prueba
```

La firma de lanzamiento sale de los secretos `BRAVOVA_KEYSTORE_BASE64` y `BRAVOVA_KEYSTORE_PASSWORD` (CI) o de
`local.properties` (`BRAVOVA_KEYSTORE_FILE` y `BRAVOVA_KEYSTORE_PASSWORD_FILE`, fuera del repo).

La app ya no lleva clave de Gemini: Bravo IA pasa por el servidor (`servidor/`). La versión publicada
se identifica con Play Integrity (App Check); la de prueba, con el token de depuración que pongas en
`bravova-android/local.properties` (`APPCHECK_DEBUG_TOKEN`, que no se sube). Si el servidor no responde,
Bravo IA responde con el motor local y lo dice en cada respuesta.
