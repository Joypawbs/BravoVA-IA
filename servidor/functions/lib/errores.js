// Mensajes que ve el cliente en la app. Nunca llevan la clave ni detalles internos.
import { EMPTY, TIMEOUT } from "./gemini.js";

/** De un error de Gemini al { status, message } que recibe la app. */
export function publicError(err) {
  const code = err?.code;
  if (code === 429) return { status: 429, message: "Bravo IA alcanzó el límite de consultas. Prueba en un minuto." };
  if (code === EMPTY) return { status: 502, message: "Gemini no devolvió texto." };
  if (code === TIMEOUT || code === 500 || code === 502 || code === 503 || code === 504) {
    return { status: 503, message: "Gemini está saturado en este momento. Prueba de nuevo en unos segundos." };
  }
  if (code === 401 || code === 403) {
    return { status: 502, message: "Bravo IA no está disponible ahora mismo. Ya estamos revisándolo." };
  }
  if (code === 400) return { status: 400, message: "Gemini no pudo leer la consulta. Prueba a escribirla de otra forma." };
  return { status: 502, message: "Bravo IA no pudo responder ahora mismo." };
}

export const MESSAGES = {
  appCheck: "Bravo IA no pudo verificar esta app. Actualízala o reinstálala desde el enlace oficial.",
  limit: "Hiciste muchas consultas seguidas. Prueba de nuevo en unos minutos.",
  paused: "Bravo IA está en pausa por mantenimiento. Mientras tanto te ayudo con el catálogo.",
  badRequest: "La consulta no tiene el formato esperado. Actualiza la app.",
};
