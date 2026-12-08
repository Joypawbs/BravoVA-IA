# Plan: BravoVa Expressive (app de prueba en Material 3 Expressive)

App de prueba para Android 17 y 18, rediseñada por completo con Material 3 Expressive
siguiendo la investigación de Google (design.google, «Expressive Material Design»).
Se instala junto a BravoVa, sin reemplazarla.

## Decisiones (8 de diciembre de 2026)

- **Código compartido:** módulo `:core` con el dominio y los datos; BravoVa y la app de
  prueba lo usan. Nada duplicado.
- **Color:** paleta Material generada con el rojo Bravo (#E21C1B) como semilla y el naranja
  (#F5B335) como acento. Claro y oscuro. Los colores de marca no cambian.
- **Alcance:** todo de una vez: las 5 pestañas y todas las hojas.
- **Inicio del trabajo:** hoy a las 6:00 p. m., cuando se reinicia el límite semanal.

## Lo que dice la guía de Google y cómo se aplica

| Hallazgo de la investigación | En BravoVa Expressive |
|---|---|
| Lo importante se encuentra hasta 4 veces más rápido con tamaño, color y contención | «Ver carrito», «Agregar» y «Pagar» grandes, contenidos, en color secundario y cerca del pulgar |
| Ejemplo de Gmail: «Enviar» grande sobre el teclado en vez de un ícono arriba | En Bravo IA, «Enviar» grande junto al campo; en el carrito, «Pagar» fijo abajo |
| Quitar etiquetas de texto empeoró la usabilidad | Todos los botones conservan su texto; nada de solo íconos en acciones clave |
| Cambiar una lista conocida por una cuadrícula de arte empeoró la usabilidad | Catálogo, búsqueda y carrito mantienen patrones conocidos; la expresión va en Inicio, promociones y acciones clave |
| La contención de alto contraste ayudó a personas con baja visión o movilidad | Grupos en tarjetas con contraste claro, objetivos táctiles de 48 dp o más |
| Una minoría prefiere versiones más calmadas | Ajuste «Movimiento reducido» que usa el esquema de movimiento estándar |

## Arquitectura

1. **`:core`** (biblioteca Android, Kotlin): sale de `app/.../domain` y `app/.../adapters`
   (catálogo, fotos, carrito, pedidos, puntos, sincronización con Firestore, Bravo IA).
   Puertos e implementaciones como hoy, sin cadenas de `if`. Sus pruebas se mudan con él.
2. **`:app`** (BravoVa): depende de `:core`. Sin cambios visibles; se verifica con sus pruebas
   y en el Pixel antes de seguir.
3. **`:expressive`** (nueva app):
   - `applicationId` `com.aistudio.bravova.expressive`, nombre «BravoVa Expressive»;
   - `minSdk` de Android 17 y `targetSdk` de Android 18;
   - Compose Material 3 con las API Expressive: `MaterialExpressiveTheme`,
     `MotionScheme.expressive()`, `MaterialShapes`;
   - ícono adaptable con la misma b, hoja y destellos.

## Pantallas

- **Navegación:** barra inferior Expressive con etiquetas y retroceso predictivo en toda la app.
- **Inicio:**
  - barra superior grande y flexible que se encoge al desplazar;
  - carrusel de promociones con formas que se transforman;
  - «Lo del día» con tarjetas de distintos tamaños;
  - botón grande de carrito.
- **Catálogo:**
  - lista de pasillos conocida;
  - filtros como grupo de botones conectados;
  - cuadrícula de productos estándar con tarjetas contenidas.
- **Ficha de producto:**
  - foto grande con transición compartida desde la tarjeta;
  - botón dividido «Agregar» con selector de cantidad o de libras.
- **Carrito:**
  - «Pagar» grande, fijo y en color secundario;
  - notas y cantidades con controles de 48 dp.
- **Bravo IA:**
  - barra de herramientas flotante con campo, micrófono, foto y «Enviar» grande;
  - indicador de carga Expressive (formas que cambian) mientras piensa;
  - lista de productos con fotos, como ahora.
- **Bravísima:** tarjeta de membresía con forma Expressive y puntos en tipografía enfatizada.
- **Cuenta:** grupos contenidos (Compras, Ajustes) y menú de botón flotante para acciones rápidas.
- **Hojas:** escáner, seguimiento de pedido, carrito compartido, bienvenida y huevos de pascua, todas rediseñadas.

## Tipografía y movimiento

- Google Sans Flex con la escala enfatizada de Material 3 Expressive.
- Resortes del esquema expresivo en todas las transiciones; el estándar si el sistema pide
  menos movimiento.

## Verificación

- Pruebas unitarias de `:core` y de `:app` después de la extracción.
- Compilar `:app`, `:bravdev` y `:expressive`; `./gradlew --stop` después de cada compilación.
- Capturas en el Pixel con Android 18 beta (por `adb` y scrcpy), en claro y oscuro, de cada pantalla.
- Medir el arranque en frío de BravoVa antes y después de la extracción a `:core`.

## Fuera de esta entrega

- No se publica en GitHub Releases ni se toca el flujo de publicación sin «publica».
- No hay versión de iOS de esta app.

## Al terminar

README y notas de versión actualizados.
