import { test } from "node:test";
import assert from "node:assert/strict";
import { EventEmitter } from "node:events";
import { BadRequest, geminiBody, parseRequest, systemInstruction, textOf } from "../lib/peticion.js";
import { DEFAULTS, readConfig } from "../lib/config.js";
import { EMPTY, GeminiError, streamWithFallback } from "../lib/gemini.js";
import { createHandler } from "../lib/handler.js";
import { createLimiter } from "../lib/limite.js";

const cfg = (over = {}) => ({ ...readConfig(() => ""), ...over });
const schema = '{"type":"object","properties":{"respuesta":{"type":"string"},"productos":{"type":"array"}}}';
const baseReq = { rules: "REGLAS APP", context: "CATÁLOGO: BRV-001 | Arroz", schema, history: [{ user: true, text: "hola" }], prompt: "MENSAJE: arroz" };

// Respuesta SSE falsa de Gemini
function sse(texts, { status = 200 } = {}) {
  const enc = new TextEncoder();
  const lines = texts.map((t) => `data: ${JSON.stringify({ candidates: [{ content: { parts: [{ text: t }] } }] })}\r\n\r\n`);
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => `{"error":{"code":${status}}}`,
    body: (async function* () { for (const l of lines) yield enc.encode(l); })(),
  };
}
function fakeFetch(script) {
  const calls = [];
  const fn = async (url, init) => {
    calls.push({ url, body: init.body ? JSON.parse(init.body) : null });
    const next = script.shift();
    if (next instanceof Error) throw next;
    return next;
  };
  fn.calls = calls;
  return fn;
}
const silent = { info() {}, warn() {}, error() {} };
const opts = (fetchImpl) => ({ apiKey: "k", fetchImpl, lastDelayMs: 0, logger: silent });

async function collect(gen) {
  const out = [];
  for await (const e of gen) out.push(e);
  return out;
}

test("parseRequest acepta la consulta de la app y rechaza lo raro", () => {
  const r = parseRequest(baseReq);
  assert.deepEqual(Object.keys(r.schema.properties), ["respuesta", "productos"]);
  assert.throws(() => parseRequest({ ...baseReq, prompt: "" }), BadRequest);
  assert.throws(() => parseRequest({ ...baseReq, history: [{ user: "si", text: "x" }] }), BadRequest);
  assert.throws(() => parseRequest({ ...baseReq, image: "no es base64!" }), BadRequest);
  assert.throws(() => parseRequest({ ...baseReq, context: "x".repeat(300_000) }), BadRequest);
  assert.throws(() => parseRequest(null), BadRequest);
});

test("las reglas del servidor reemplazan a las de la app y el extra va al final", () => {
  const r = parseRequest(baseReq);
  assert.equal(systemInstruction(r, cfg()), "REGLAS APP\n\nCATÁLOGO: BRV-001 | Arroz");
  const s = systemInstruction(r, cfg({ rules: "REGLAS NUEVAS", extra: "Hoy hay 2x1 en arroz" }));
  assert.ok(s.startsWith("REGLAS NUEVAS\n\nCATÁLOGO"));
  assert.ok(s.endsWith("INDICACIONES ADICIONALES:\nHoy hay 2x1 en arroz"));
  assert.ok(!s.includes("REGLAS APP"));
});

test("geminiBody arma roles, esquema y tope de tokens", () => {
  const b = geminiBody(parseRequest({ ...baseReq, image: "QUJD" }), cfg());
  assert.deepEqual(b.contents.map((c) => c.role), ["user", "user"]);
  assert.equal(b.contents[1].parts[0].inlineData.data, "QUJD");
  assert.equal(b.generationConfig.maxOutputTokens, 1024);
  assert.ok(b.generationConfig.responseJsonSchema);
  assert.equal(b.generationConfig.temperature, undefined);
  assert.equal(geminiBody(parseRequest(baseReq), cfg(), { withSchema: false }).generationConfig.responseJsonSchema, undefined);
});

test("readConfig: valores por defecto, topes y modo de App Check", () => {
  const c = readConfig(() => "");
  assert.deepEqual(c.models, DEFAULTS.bravia_modelos.split(","));
  assert.equal(c.enforceAppCheck, false);
  assert.equal(c.active, true);
  const raw = { bravia_modelos: "gemini-x, ;rm -rf, gemini-y", bravia_max_tokens: "999999", bravia_appcheck: "EXIGIR", bravia_activa: "false", bravia_temperatura: "1.0" };
  const d = readConfig((k) => raw[k] ?? "");
  assert.deepEqual(d.models, ["gemini-x", "gemini-y"]);
  assert.equal(d.maxOutputTokens, 4096);
  assert.equal(d.enforceAppCheck, true);
  assert.equal(d.active, false);
  assert.equal(d.temperature, 1);
});

test("textOf ignora los pensamientos", () => {
  assert.equal(textOf('{"candidates":[{"content":{"parts":[{"text":"a","thought":true},{"text":"b"}]}}]}'), "b");
  assert.equal(textOf("basura"), null);
});

test("si el modelo principal da 503 se usa el de respaldo", async () => {
  const f = fakeFetch([sse([], { status: 503 }), sse(['{"respuesta":"Ho', 'la"}'])]);
  const out = await collect(streamWithFallback(parseRequest(baseReq), cfg({ models: ["a", "b"] }), opts(f)));
  assert.deepEqual(out, [{ text: '{"respuesta":"Ho' }, { text: 'la"}' }, { done: true, model: "b" }]);
  assert.match(f.calls[1].url, /models\/b:streamGenerateContent\?alt=sse$/);
});

test("un 400 con esquema se repite sin esquema en el mismo modelo", async () => {
  const f = fakeFetch([sse([], { status: 400 }), sse(["{}"])]);
  const out = await collect(streamWithFallback(parseRequest(baseReq), cfg({ models: ["a", "b"] }), opts(f)));
  assert.equal(out.at(-1).model, "a");
  assert.ok(f.calls[0].body.generationConfig.responseJsonSchema);
  assert.equal(f.calls[1].body.generationConfig.responseJsonSchema, undefined);
});

test("200 sin texto pasa al siguiente modelo; clave sin permiso corta enseguida", async () => {
  const f = fakeFetch([sse([]), sse(["ok"])]);
  const out = await collect(streamWithFallback(parseRequest(baseReq), cfg({ models: ["a", "b"] }), opts(f)));
  assert.equal(out.at(-1).model, "b");

  const g = fakeFetch([sse([], { status: 403 }), sse(["no debería llegar"])]);
  await assert.rejects(collect(streamWithFallback(parseRequest(baseReq), cfg({ models: ["a", "b"] }), opts(g))), (e) => e.code === 403);
  assert.equal(g.calls.length, 1);
});

test("todo falla: sale el último error", async () => {
  const f = fakeFetch([sse([]), sse([])]);
  await assert.rejects(collect(streamWithFallback(parseRequest(baseReq), cfg({ models: ["a", "b"] }), opts(f))), (e) => e instanceof GeminiError && e.code === EMPTY);
});

test("límite por clave", () => {
  const allow = createLimiter({ windowMs: 1000 });
  assert.equal(allow("x", 2, 0), true);
  assert.equal(allow("x", 2, 10), true);
  assert.equal(allow("x", 2, 20), false);
  assert.equal(allow("y", 2, 20), true);
  assert.equal(allow("x", 2, 1500), true);
});

// --- La función HTTP completa con req/res falsos ---

function fakeRes() {
  const res = new EventEmitter();
  Object.assign(res, {
    statusCode: 200, headers: {}, chunks: [], writableEnded: false, jsonBody: undefined,
    status(c) { this.statusCode = c; return this; },
    set(h) { Object.assign(this.headers, h); return this; },
    json(b) { this.jsonBody = b; this.writableEnded = true; return this; },
    write(s) { this.chunks.push(s); return true; },
    end() { this.writableEnded = true; return this; },
  });
  return res;
}
function fakeReq({ method = "POST", body = baseReq, headers = {}, query = {} } = {}) {
  const h = Object.fromEntries(Object.entries(headers).map(([k, v]) => [k.toLowerCase(), v]));
  return { method, body, query, ip: "1.2.3.4", get: (k) => h[k.toLowerCase()] };
}
function handlerWith({ fetchImpl, config = {}, appCheckOk = true } = {}) {
  return createHandler({
    getConfig: async () => cfg(config),
    verifyAppCheck: async () => { if (!appCheckOk) throw new Error("mal"); return { appId: "x" }; },
    getApiKey: () => "k",
    fetchImpl,
    logger: silent,
    streamOptions: { lastDelayMs: 0 },
  });
}

test("handler: consulta con App Check responde por eventos", async () => {
  const res = fakeRes();
  await handlerWith({ fetchImpl: fakeFetch([sse(['{"respuesta":"hola"}'])]) })(fakeReq({ headers: { "X-Firebase-AppCheck": "tok" } }), res);
  assert.equal(res.statusCode, 200);
  assert.match(res.headers["Content-Type"], /text\/event-stream/);
  assert.deepEqual(JSON.parse(res.chunks[0].slice(6)), { text: '{"respuesta":"hola"}' });
  assert.equal(JSON.parse(res.chunks[1].slice(6)).done, true);
});

test("handler: sin App Check se atiende en modo vigilar y se rechaza en modo exigir", async () => {
  const res = fakeRes();
  await handlerWith({ fetchImpl: fakeFetch([sse(["{}"])]) })(fakeReq(), res);
  assert.equal(res.statusCode, 200);

  const res2 = fakeRes();
  await handlerWith({ fetchImpl: fakeFetch([]), config: { enforceAppCheck: true }, appCheckOk: false })(fakeReq({ headers: { "X-Firebase-AppCheck": "falso" } }), res2);
  assert.equal(res2.statusCode, 401);
  assert.match(res2.jsonBody.error.message, /verificar/);
});

test("handler: errores antes del texto salen como HTTP con mensaje en español", async () => {
  const res = fakeRes();
  await handlerWith({ fetchImpl: fakeFetch([sse([], { status: 429 }), sse([], { status: 429 }), sse([], { status: 429 })]) })(fakeReq(), res);
  assert.equal(res.statusCode, 429);
  assert.match(res.jsonBody.error.message, /límite/);

  const bad = fakeRes();
  await handlerWith({ fetchImpl: fakeFetch([]) })(fakeReq({ body: { prompt: 5 } }), bad);
  assert.equal(bad.statusCode, 400);

  const paused = fakeRes();
  await handlerWith({ fetchImpl: fakeFetch([]), config: { active: false } })(fakeReq(), paused);
  assert.equal(paused.statusCode, 503);
});

test("handler: GET calienta (204) y GET ?estado revisa la clave", async () => {
  const warm = fakeRes();
  await handlerWith({ fetchImpl: fakeFetch([]) })(fakeReq({ method: "GET" }), warm);
  assert.equal(warm.statusCode, 204);

  const st = fakeRes();
  await handlerWith({ fetchImpl: fakeFetch([{ ok: true }]) })(fakeReq({ method: "GET", query: { estado: "" } }), st);
  assert.equal(st.statusCode, 200);
  assert.equal(st.jsonBody.appcheck, "vigilar");
});
