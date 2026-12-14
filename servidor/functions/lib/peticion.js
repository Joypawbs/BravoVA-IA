// Qué puede mandar la app y cómo se arma la petición a Gemini.
// Todo lo de aquí es puro (sin red) para poder probarlo con `npm test`.

/** Topes de tamaño: la app real queda muy por debajo; lo que pase de aquí no viene de BravoVa. */
export const LIMITS = {
  rules: 20_000,
  // 1.200 productos × ~90 caracteres ≈ 110.000; margen para el recetario
  context: 250_000,
  prompt: 40_000, // trae el "CATÁLOGO RELEVANTE" (hasta 250 productos) cuando el catálogo es grande
  historyTurns: 12,
  historyText: 6_000,
  schema: 4_000,
  imageBase64: 7_000_000, // ~5 MB de JPEG
};

export class BadRequest extends Error {}

const isStr = (v) => typeof v === "string";

/**
 * Valida el cuerpo que manda la app:
 * { rules, context, schema?, history: [{ user, text }], prompt, image? (JPEG en base64) }
 * `rules` son las reglas que trae la app; el servidor puede cambiarlas (Remote Config).
 */
export function parseRequest(body) {
  if (!body || typeof body !== "object") throw new BadRequest("Cuerpo vacío o no es JSON");
  const { rules = "", context = "", schema = null, history = [], prompt = "", image = null } = body;
  if (!isStr(rules) || rules.length > LIMITS.rules) throw new BadRequest("rules no válido");
  if (!isStr(context) || context.length > LIMITS.context) throw new BadRequest("context no válido");
  if (!isStr(prompt) || prompt.length > LIMITS.prompt) throw new BadRequest("prompt no válido");
  if (schema !== null && (!isStr(schema) || schema.length > LIMITS.schema)) throw new BadRequest("schema no válido");
  if (image !== null && (!isStr(image) || image.length > LIMITS.imageBase64 || !/^[A-Za-z0-9+/=]+$/.test(image))) {
    throw new BadRequest("image no válida");
  }
  if (!prompt && !image) throw new BadRequest("Falta el mensaje");
  if (!Array.isArray(history) || history.length > LIMITS.historyTurns) throw new BadRequest("history no válido");
  const turns = history.map((t) => {
    if (!t || typeof t.user !== "boolean" || !isStr(t.text) || t.text.length > LIMITS.historyText) {
      throw new BadRequest("Turno de history no válido");
    }
    return { user: t.user, text: t.text };
  });
  let parsedSchema = null;
  if (schema) {
    try {
      // JSON.parse conserva el orden de las claves de texto: "respuesta" sigue primero
      parsedSchema = JSON.parse(schema);
    } catch {
      throw new BadRequest("schema no es JSON");
    }
  }
  return { rules, context, schema: parsedSchema, history: turns, prompt, image };
}

/**
 * Instrucción de sistema: reglas (las del servidor si hay, si no las de la app) + catálogo y
 * recetario de la app + un añadido opcional del servidor (avisos, promociones, ajustes).
 * El prefijo queda estable entre consultas, así Gemini lo reutiliza de su caché.
 */
export function systemInstruction(req, cfg) {
  let s = (cfg.rules || req.rules).trimEnd();
  if (req.context) s += (s ? "\n\n" : "") + req.context.trimStart();
  if (cfg.extra) s += "\n\nINDICACIONES ADICIONALES:\n" + cfg.extra.trim();
  return s;
}

/** Cuerpo de streamGenerateContent. `withSchema` = false repite sin esquema si el modelo lo rechaza. */
export function geminiBody(req, cfg, { withSchema = true } = {}) {
  const parts = [];
  if (req.image) parts.push({ inlineData: { mimeType: "image/jpeg", data: req.image } });
  if (req.prompt) parts.push({ text: req.prompt });
  const contents = req.history.map((t) => ({ role: t.user ? "user" : "model", parts: [{ text: t.text }] }));
  contents.push({ role: "user", parts });

  const generationConfig = { maxOutputTokens: cfg.maxOutputTokens, responseMimeType: "application/json" };
  if (cfg.temperature !== null) generationConfig.temperature = cfg.temperature;
  if (withSchema && req.schema) generationConfig.responseJsonSchema = req.schema;

  const body = { contents, generationConfig };
  const sys = systemInstruction(req, cfg);
  if (sys) body.systemInstruction = { parts: [{ text: sys }] };
  return body;
}

/** Junta el texto de un evento SSE de Gemini (sin los "pensamientos"). null si no trae texto. */
export function textOf(json) {
  try {
    const parts = JSON.parse(json)?.candidates?.[0]?.content?.parts;
    if (!Array.isArray(parts)) return null;
    return parts.filter((p) => p?.thought !== true && typeof p?.text === "string").map((p) => p.text).join("");
  } catch {
    return null;
  }
}
