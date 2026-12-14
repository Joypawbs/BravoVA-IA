// Servidor de Bravo IA (Cloud Functions de Firebase, 2.ª generación).
// La clave de Gemini vive aquí como secreto (Secret Manager) y ya no va dentro de la app.
// Modelos, reglas y límites se cambian en Remote Config (ver lib/config.js) sin publicar nada.
//
// Despliegue (una vez, desde servidor/):
//   firebase functions:secrets:set GEMINI_API_KEY
//   cd functions && npm install && cd .. && firebase deploy --only functions:bravia:bravia

import { initializeApp } from "firebase-admin/app";
import { getAppCheck } from "firebase-admin/app-check";
import { getRemoteConfig } from "firebase-admin/remote-config";
import { defineSecret } from "firebase-functions/params";
import { onRequest } from "firebase-functions/v2/https";
import * as logger from "firebase-functions/logger";
import { remoteConfigReader } from "./lib/config.js";
import { createHandler } from "./lib/handler.js";

initializeApp();

const geminiKey = defineSecret("GEMINI_API_KEY");

const handler = createHandler({
  getConfig: remoteConfigReader(getRemoteConfig, logger),
  verifyAppCheck: (token) => getAppCheck().verifyToken(token),
  getApiKey: () => geminiKey.value().trim(),
  logger,
});

export const bravia = onRequest(
  {
    secrets: [geminiKey],
    // Carolina del Sur: la región más cercana a República Dominicana
    region: "us-east1",
    timeoutSeconds: 120,
    memory: "256MiB",
    // Tope de gasto si alguien abusa: como mucho 10 instancias a la vez
    maxInstances: 10,
    concurrency: 80,
    // La app llama sin cuenta de Google: la protección es App Check + límites, no IAM
    invoker: "public",
  },
  handler,
);
