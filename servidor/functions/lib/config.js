// Ajustes de Bravo IA que se cambian sin publicar la app ni el servidor: Remote Config
// (consola de Firebase → Remote Config → pestaña "Servidor"). Si un parámetro no existe o está
// vacío se usa el valor de aquí.

export const DEFAULTS = {
  // Principal, respaldo y otra vez el principal (los 503 suelen ser picos breves)
  bravia_modelos: "gemini-3.5-flash-lite,gemini-3.1-flash-lite,gemini-3.5-flash-lite",
  // Reglas de la asistente. Vacío = las que trae la app (BravIaEngine.rules / RULES)
  bravia_reglas: "",
  // Texto que se añade al final de la instrucción (avisos, promociones del día...)
  bravia_extra: "",
  bravia_max_tokens: 1024,
  // Vacío = el valor del modelo (Gemini 3 recomienda no bajar de 1.0)
  bravia_temperatura: "",
  // "vigilar": se registra quién no trae App Check pero se atiende; "exigir": se rechaza
  bravia_appcheck: "vigilar",
  // false = Bravo IA en pausa: la app responde con su motor local
  bravia_activa: true,
  // Consultas por dispositivo (o por IP si no hay App Check) cada 10 minutos
  bravia_limite_10min: 40,
  bravia_limite_10min_ip: 120,
};

const MAX_TOKENS_CAP = 4096;

/**
 * Convierte los valores crudos (Remote Config o DEFAULTS) en la configuración que usa el servidor.
 * `get(name)` devuelve un string ("" si no hay valor).
 */
export function readConfig(get) {
  const str = (k) => {
    const v = get(k);
    return typeof v === "string" && v.trim() !== "" ? v.trim() : String(DEFAULTS[k]);
  };
  const int = (k, min, max) => {
    const n = Number.parseInt(str(k), 10);
    return Number.isFinite(n) ? Math.min(Math.max(n, min), max) : DEFAULTS[k];
  };
  const models = str("bravia_modelos").split(",").map((m) => m.trim()).filter((m) => /^[a-z0-9.\-]+$/i.test(m));
  const t = Number.parseFloat(str("bravia_temperatura"));
  return {
    models: models.length ? models : DEFAULTS.bravia_modelos.split(","),
    rules: get("bravia_reglas")?.trim() ?? "",
    extra: get("bravia_extra")?.trim() ?? "",
    maxOutputTokens: int("bravia_max_tokens", 64, MAX_TOKENS_CAP),
    temperature: Number.isFinite(t) ? Math.min(Math.max(t, 0), 2) : null,
    enforceAppCheck: str("bravia_appcheck").toLowerCase() === "exigir",
    active: str("bravia_activa").toLowerCase() !== "false",
    limitPerDevice: int("bravia_limite_10min", 1, 10_000),
    limitPerIp: int("bravia_limite_10min_ip", 1, 100_000),
  };
}

/** Lector de Remote Config con caché de 60 s. Si Remote Config falla, usa lo último bueno o DEFAULTS. */
export function remoteConfigReader(getRemoteConfig, logger, ttlMs = 60_000) {
  let template = null;
  let nextLoad = 0;
  let last = readConfig(() => "");
  return async function current() {
    // Una lectura por minuto como mucho, también si falla (no se reintenta en cada consulta)
    if (Date.now() < nextLoad) return last;
    nextLoad = Date.now() + ttlMs;
    try {
      if (!template) template = await getRemoteConfig().getServerTemplate({ defaultConfig: DEFAULTS });
      else await template.load();
      const evaluated = template.evaluate();
      last = readConfig((k) => evaluated.getString(k));
    } catch (e) {
      logger.warn("Remote Config no disponible; se usa la última configuración", { error: String(e) });
    }
    return last;
  };
}
