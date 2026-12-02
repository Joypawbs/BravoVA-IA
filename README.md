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

`tools/bravia_bench.py` (workflow *Brav IA (banco de pruebas)*) mide velocidad y relevancia con preguntas reales antes de cada cambio.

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
tools/                    Recorte de fotos (Vision) y banco de pruebas de Brav IA
.github/workflows/        Compilación con capturas, publicación y herramientas
```

## Compilar y publicar

| Workflow | Para qué |
|---|---|
| `ios-swift.yml` | Compila en el simulador, saca capturas de cada pantalla y comprueba que Brav IA responde con Gemini y que el catálogo carga completo |
| `release.yml` | Al subir una etiqueta `vX.Y.Z`: compila y publica `BravoVa-vX.Y.Z-ios-sin-firmar.ipa` (instalar con AltStore o Sideloadly). Android solo si se lanza a mano con `android: true` |
| `recortar-fotos.yml` | Quita el fondo de las fotos de estudio con Vision (rama `fotos-ia`) |
| `bravia-bench.yml` | Banco de pruebas de Brav IA |

La clave de Gemini vive solo en el secreto `GEMINI_API_KEY` del repositorio; nunca en el código.

## Fotos

Las 750 fotos son de estudio, generadas sin marcas y recortadas con la herramienta de Apple que separa el sujeto del fondo; se sirven como PNG transparentes desde la rama `fotos-ia`.

> El proyecto Kotlin Multiplatform anterior (`bravova/`) queda solo como referencia de Android.
