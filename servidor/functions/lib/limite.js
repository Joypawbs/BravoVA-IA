// Límite de consultas en memoria (por instancia del servidor). No es exacto entre instancias,
// pero corta a quien dispare miles de consultas con un mismo token o desde una misma IP.

export function createLimiter({ windowMs = 10 * 60_000, maxKeys = 50_000 } = {}) {
  const hits = new Map(); // clave → { start, count }
  return function allow(key, max, now = Date.now()) {
    let h = hits.get(key);
    if (!h || now - h.start >= windowMs) {
      if (hits.size >= maxKeys) {
        for (const [k, v] of hits) if (now - v.start >= windowMs) hits.delete(k);
        if (hits.size >= maxKeys) hits.clear();
      }
      h = { start: now, count: 0 };
      hits.set(key, h);
    }
    h.count += 1;
    return h.count <= max;
  };
}
