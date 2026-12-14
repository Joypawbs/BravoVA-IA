// Llamada a Gemini por fragmentos (SSE) con cambio de modelo si uno falla ANTES de responder.
// Es la misma lógica que tenían las apps (GeminiAssistant), ahora en un solo sitio.

import { geminiBody, textOf } from "./peticion.js";

const API = "https://generativelanguage.googleapis.com/v1beta/models";

export class GeminiError extends Error {
  constructor(code, body = "", started = false) {
    super(`Gemini ${code}`);
    this.code = code; // HTTP de Google, o EMPTY / TIMEOUT
    this.body = body;
    this.started = started; // ya se envió texto al cliente
  }
  /** Clave sin permiso o mal puesta: probar otro modelo no sirve */
  get permanent() {
    return this.code === 400 || this.code === 401 || this.code === 403;
  }
}
export const EMPTY = -2;
export const TIMEOUT = -3;

const sleep = (ms, signal) =>
  new Promise((resolve, reject) => {
    const t = setTimeout(resolve, ms);
    signal?.addEventListener("abort", () => { clearTimeout(t); reject(signal.reason); }, { once: true });
  });

/**
 * Un intento contra un modelo. Rinde cada texto nuevo. Sin bytes en `idleMs` se da por caído.
 */
async function* attempt({ model, body, apiKey, fetchImpl, signal, idleMs, totalMs }) {
  const ctrl = new AbortController();
  const abort = (why) => ctrl.abort(why);
  signal?.addEventListener("abort", () => abort(signal.reason), { once: true });
  let idle = setTimeout(() => abort(new GeminiError(TIMEOUT)), idleMs);
  const total = setTimeout(() => abort(new GeminiError(TIMEOUT)), totalMs);
  const bump = () => { clearTimeout(idle); idle = setTimeout(() => abort(new GeminiError(TIMEOUT)), idleMs); };
  try {
    let res;
    try {
      res = await fetchImpl(`${API}/${encodeURIComponent(model)}:streamGenerateContent?alt=sse`, {
        method: "POST",
        headers: { "Content-Type": "application/json", "x-goog-api-key": apiKey },
        body: JSON.stringify(body),
        signal: ctrl.signal,
      });
    } catch (e) {
      throw ctrl.signal.reason instanceof GeminiError ? ctrl.signal.reason : signal?.aborted ? e : new GeminiError(503, String(e));
    }
    if (!res.ok) {
      const text = (await res.text().catch(() => "")).slice(0, 600);
      throw new GeminiError(res.status, text);
    }
    const decoder = new TextDecoder();
    let buffer = "";
    try {
      for await (const chunk of res.body) {
        bump();
        buffer += decoder.decode(chunk, { stream: true });
        let nl;
        while ((nl = buffer.indexOf("\n")) >= 0) {
          const line = buffer.slice(0, nl).replace(/\r$/, "");
          buffer = buffer.slice(nl + 1);
          if (!line.startsWith("data:")) continue;
          const text = textOf(line.slice(5).trim());
          if (text) yield text;
        }
      }
    } catch (e) {
      throw ctrl.signal.reason instanceof GeminiError ? ctrl.signal.reason : e;
    }
    if (buffer.startsWith("data:")) {
      const text = textOf(buffer.slice(5).trim());
      if (text) yield text;
    }
  } finally {
    clearTimeout(idle);
    clearTimeout(total);
  }
}

/**
 * Prueba los modelos en orden. Rinde { text } y al final { done, model }.
 * Si falla antes del primer texto se pasa al siguiente modelo; si falla después, el error sale
 * con `started = true` (no se repite con otro modelo para no duplicar texto).
 * Un 400 con esquema se repite una vez sin esquema en el mismo modelo.
 */
export async function* streamWithFallback(req, cfg, { apiKey, fetchImpl = fetch, signal, idleMs = 10_000, totalMs = 30_000, lastDelayMs = 1_200, logger } = {}) {
  let lastError = new GeminiError(EMPTY);
  for (const [i, model] of cfg.models.entries()) {
    if (i > 0 && i === cfg.models.length - 1) await sleep(lastDelayMs, signal); // los 503 suelen ser picos breves
    const tries = req.schema ? [true, false] : [false];
    for (const withSchema of tries) {
      let started = false;
      try {
        const body = geminiBody(req, cfg, { withSchema });
        for await (const text of attempt({ model, body, apiKey, fetchImpl, signal, idleMs, totalMs })) {
          started = true;
          yield { text };
        }
        if (!started) throw new GeminiError(EMPTY); // 200 sin texto: filtro de seguridad o corte
        yield { done: true, model };
        return;
      } catch (e) {
        if (signal?.aborted) throw e;
        const err = e instanceof GeminiError ? e : new GeminiError(503, String(e));
        err.started = started;
        if (started) throw err;
        lastError = err;
        logger?.warn("Gemini falló", { model, code: err.code, withSchema, body: err.body.slice(0, 300) });
        if (err.code === 400 && withSchema) continue; // repetir sin esquema
        break;
      }
    }
    if (lastError.permanent) break;
  }
  throw lastError;
}

/** ¿La clave sirve? (lista de modelos, no gasta cupo). Para el chequeo del CI antes de publicar. */
export async function keyWorks(apiKey, fetchImpl = fetch) {
  try {
    const res = await fetchImpl(`${API}?pageSize=1`, { headers: { "x-goog-api-key": apiKey }, signal: AbortSignal.timeout(8_000) });
    return res.ok;
  } catch {
    return false;
  }
}
