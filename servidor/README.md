# Servidor de Bravo IA

Cloud Function (Firebase, 2.ª generación, `us-east1`) que se pone entre la app y Gemini.

**Para qué:** antes la clave de Gemini iba dentro de la IPA y del APK, que se publican en un repo público:
cualquiera podía sacarla y gastar el cupo. Ahora la clave vive solo aquí (Secret Manager) y la app
habla con este servidor.

```
App (iOS / Android) ──► bravia (Cloud Function) ──► Gemini
   reglas + catálogo        · App Check (vigilar / exigir)
   + mensaje + foto         · límite de consultas
                            · modelo, reglas y extras de Remote Config
                            · cambio de modelo si uno falla
```

## Qué manda la app y qué devuelve

`POST` con JSON `{ rules, context, schema, history: [{user, text}], prompt, image? }` y la cabecera
`X-Firebase-AppCheck`. Responde por eventos SSE: `data: {"text": "…"}` … `data: {"done": true, "model": "…"}`.
Si falla antes de responder, código HTTP + `{"error": {"code", "message"}}` con el mensaje ya en español.
`GET` responde 204 (la app calienta la conexión) y `GET ?estado` dice si está lista (lo usa `release.yml`).

## Cambiar cosas sin publicar (Remote Config → pestaña **Servidor**)

| Parámetro | Por defecto | Qué hace |
|---|---|---|
| `bravia_modelos` | `gemini-3.5-flash-lite,gemini-3.1-flash-lite,gemini-3.5-flash-lite` | Orden de intentos |
| `bravia_reglas` | vacío (las de la app) | Reemplaza las reglas de la asistente. El catálogo y el recetario los sigue poniendo la app |
| `bravia_extra` | vacío | Se añade al final como «INDICACIONES ADICIONALES» (promociones, avisos del día) |
| `bravia_max_tokens` | `1024` | Tope de respuesta (64 a 4096) |
| `bravia_temperatura` | vacío (la del modelo) | 0 a 2 |
| `bravia_appcheck` | `vigilar` | `vigilar`: atiende y anota quién no trae App Check. `exigir`: rechaza sin App Check válido |
| `bravia_activa` | `true` | `false` pone Bravo IA en pausa: la app responde con su motor local |
| `bravia_limite_10min` | `40` | Consultas por teléfono cada 10 min |
| `bravia_limite_10min_ip` | `120` | Consultas por IP cada 10 min cuando no hay App Check (más alto por las IP compartidas de las operadoras) |

Los cambios llegan en menos de un minuto.

## Desplegar (una sola vez, luego solo cuando cambie el código)

Requisitos: plan **Blaze** en el proyecto `gen-lang-client-0590253686` (Cloud Functions y Secret Manager
no existen en el plan gratis) y la CLI de Firebase (`npm i -g firebase-tools`, `firebase login`).

```sh
cd servidor
firebase functions:secrets:set GEMINI_API_KEY      # pega la clave NUEVA (ver «Rotar la clave»)
(cd functions && npm ci)
firebase deploy --only functions:bravia
curl "https://us-east1-gen-lang-client-0590253686.cloudfunctions.net/bravia?estado"   # {"ok":true,…}
```

## App Check

1. Consola de Firebase → **App Check** → registrar:
   - iOS (`com.aistudio.bravova.rdshop`): **App Attest**. Necesita el Team ID de una cuenta de Apple de pago;
     una IPA que el usuario firma con AltStore/Sideloadly con su propia cuenta probablemente no pase.
   - Android (`com.aistudio.bravova.rdshop`): **Play Integrity**. Necesita la app en Play Console (aunque no
     se publique allí) con el proyecto de Cloud vinculado, y la huella SHA-256 de la firma de lanzamiento.
     Para APK instalados desde GitHub, en la configuración de Play Integrity de App Check desmarca
     «PLAY_RECOGNIZED».
2. Tokens de depuración (App Check → Apps → menú ⋮ → *Administrar tokens de depuración*): uno para tu
   simulador o emulador y otro para el CI de iOS (secreto `APPCHECK_DEBUG_TOKEN` del repo).
3. Mira los registros de la función (`Consulta sin App Check válido`). Cuando las instalaciones reales
   pasen, cambia `bravia_appcheck` a `exigir`.

## Rotar la clave vieja

La clave que iba dentro de las versiones ya publicadas sigue en esas IPA/APK. Cuando la versión nueva esté
publicada: crea una clave nueva en Google AI Studio, ponla con `functions:secrets:set`, vuelve a desplegar y
**borra la vieja**. Las versiones viejas de la app pierden Bravo IA (responden con el motor local).

Revisa también que las claves de Firebase de la app (`GoogleService-Info.plist`, `google-services.json`)
no tengan permiso para *Generative Language API* (Google Cloud → APIs y servicios → Credenciales).

## Pruebas

```sh
cd servidor/functions && npm ci && npm test
```
