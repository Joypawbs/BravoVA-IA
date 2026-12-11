// La función HTTP de Bravo IA, sin Firebase dentro (las dependencias llegan por parámetro)
// para poder probarla con `npm test`.
//
// POST  → consulta. Responde por eventos SSE:  data: {"text": "..."}  …  data: {"done": true, "model": "..."}
//         Si falla antes del primer texto: código HTTP + {"error": {"code", "message"}}.
//         Si falla a mitad: un último evento  data: {"error": {...}}.
// GET   → 204 (la app "calienta" la conexión al abrir Bravo IA).
// GET ?estado → 200/503 con {ok, activa, appcheck, modelos}: lo usa el CI antes de publicar.

import { createHash } from "node:crypto";
import { BadRequest, parseRequest } from "./peticion.js";
import { keyWorks, streamWithFallback } from "./gemini.js";
import { MESSAGES, publicError } from "./errores.js";
import { createLimiter } from "./limite.js";

export function createHandler({ getConfig, verifyAppCheck, getApiKey, fetchImpl = fetch, logger, limiter = createLimiter(), streamOptions = {} }) {
  let keyCheck = { at: 0, ok: false };

  const sendError = (res, status, message) => res.status(status).json({ error: { code: status, message } });

  return async function bravia(req, res) {
    if (req.method === "GET") {
      if (req.query?.estado === undefined) return void res.status(204).end();
      const cfg = await getConfig();
      if (Date.now() - keyCheck.at > 5 * 60_000) keyCheck = { at: Date.now(), ok: await keyWorks(getApiKey(), fetchImpl) };
      const ok = cfg.active && keyCheck.ok;
      return void res.status(ok ? 200 : 503).json({
        ok, activa: cfg.active, clave: keyCheck.ok, appcheck: cfg.enforceAppCheck ? "exigir" : "vigilar", modelos: cfg.models,
      });
    }
    if (req.method !== "POST") return void sendError(res, 405, "Método no permitido");

    const cfg = await getConfig();
    const platform = String(req.get("X-Bravia-Plataforma") || "?").slice(0, 20);

    // 1. App Check: el token dice que la consulta viene de BravoVa y no de un script
    let device = null;
    const token = req.get("X-Firebase-AppCheck");
    if (token) {
      try {
        await verifyAppCheck(token);
        // El token se reutiliza ~1 h en el mismo teléfono: sirve de clave para el límite
        device = createHash("sha256").update(token).digest("hex").slice(0, 24);
      } catch (e) {
        logger.warn("App Check no válido", { platform, error: String(e?.code || e) });
      }
    }
    if (!device) {
      logger.info("Consulta sin App Check válido", { platform, enforce: cfg.enforceAppCheck });
      if (cfg.enforceAppCheck) return void sendError(res, 401, MESSAGES.appCheck);
    }

    if (!cfg.active) return void sendError(res, 503, MESSAGES.paused);

    // 2. Límite de consultas (por teléfono si hay App Check; si no, por IP, más alto por las IP compartidas)
    const ip = String(req.get("x-forwarded-for") || "").split(",")[0].trim() || req.ip || "sin-ip";
    const allowed = device ? limiter(`d:${device}`, cfg.limitPerDevice) : limiter(`ip:${ip}`, cfg.limitPerIp);
    if (!allowed) {
      logger.warn("Límite de consultas", { platform, byDevice: Boolean(device) });
      return void sendError(res, 429, MESSAGES.limit);
    }

    // 3. La consulta
    let parsed;
    try {
      parsed = parseRequest(req.body);
    } catch (e) {
      if (e instanceof BadRequest) {
        logger.warn("Consulta mal formada", { platform, error: e.message });
        return void sendError(res, 400, MESSAGES.badRequest);
      }
      throw e;
    }

    // 4. Gemini por fragmentos; si el cliente se va, se corta la llamada a Google
    const ctrl = new AbortController();
    res.on("close", () => { if (!res.writableEnded) ctrl.abort(new Error("cliente desconectado")); });
    let streaming = false;
    const started = Date.now();
    try {
      for await (const event of streamWithFallback(parsed, cfg, { apiKey: getApiKey(), fetchImpl, signal: ctrl.signal, logger, ...streamOptions })) {
        if (!streaming) {
          res.status(200).set({ "Content-Type": "text/event-stream; charset=utf-8", "Cache-Control": "no-cache, no-transform", "X-Accel-Buffering": "no" });
          res.flushHeaders?.();
          streaming = true;
        }
        res.write(`data: ${JSON.stringify(event)}\n\n`);
        if (event.done) logger.info("Bravo IA respondió", { platform, model: event.model, ms: Date.now() - started });
      }
      res.end();
    } catch (e) {
      if (ctrl.signal.aborted) return;
      const pub = publicError(e);
      logger.error("Bravo IA falló", { platform, code: e?.code ?? String(e), started: Boolean(e?.started) });
      if (streaming) {
        res.write(`data: ${JSON.stringify({ error: { code: pub.status, message: pub.message } })}\n\n`);
        res.end();
      } else {
        sendError(res, pub.status, pub.message);
      }
    }
  };
}
