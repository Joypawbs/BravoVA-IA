#!/usr/bin/env python3
"""Banco de pruebas de Bravo IA: mide por qué responde lento, genérico o sin relación.

Compara, con las mismas preguntas reales:
  A "actual": el prompt de la app 3.2.x copiado al pie de la letra (selectCandidates, buildPrompt,
     systemInstruction y responseSchema de BravIaEngine.swift; temperatura 0.4).
  B "nuevo": catálogo completo de la tienda en la instrucción de sistema (prefijo estable),
     conversación de verdad (turnos user/model con los SKUs ya recomendados) y temperatura por
     defecto (Gemini 3 recomienda 1.0).
  C "nuevo_t04": B con temperatura 0.4, para aislar el efecto de la temperatura.

Por cada intento anota: HTTP, si saltó el reintento sin esquema, tiempo al primer fragmento,
tiempo al primer carácter de "respuesta", tiempo total, tokens (prompt/caché/pensamiento/salida)
y si los productos tienen que ver con la pregunta. La clave NUNCA se imprime.

Uso: python3 bravia_bench.py <carpeta Datos> <carpeta salida>
"""
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request

DATOS, SALIDA = sys.argv[1], sys.argv[2]
os.makedirs(SALIDA, exist_ok=True)

_raw_key = os.environ.get("GEMINI_API_KEY", "")
_m = re.search(r"AIza[0-9A-Za-z_-]{35}", _raw_key)
KEY = _m.group(0) if _m else _raw_key.strip().strip("'\"")
if not KEY:
    print("::error::Falta GEMINI_API_KEY")
    sys.exit(1)

BASE = "https://generativelanguage.googleapis.com/v1beta"
PAUSA = 5.0          # segundos entre llamadas: el nivel gratuito tiene pocas por minuto
TIMEOUT = 60

catalogo = json.load(open(os.path.join(DATOS, "catalogo.json"), encoding="utf-8"))
recetas = json.load(open(os.path.join(DATOS, "recetas.json"), encoding="utf-8"))
TIENDAS = {
    "BRV": {"titulo": "Supermercados Bravo", "productos": catalogo["bravoProducts"]},
    "ARC": {"titulo": "El Arca Petshop", "productos": catalogo["arcaProducts"]},
}
POR_SKU = {p["sku"]: p for t in TIENDAS.values() for p in t["productos"]}
_ramas = catalogo.get("bravoBranches") or [""]
RAMA_BRAVO = _ramas[0] if isinstance(_ramas[0], str) else (_ramas[0].get("name") or "")

# ---------------------------------------------------------------------------------------------
# Copia exacta de BravIaEngine.swift (3.2.7)
# ---------------------------------------------------------------------------------------------
ACENTOS = {"á": "a", "é": "e", "í": "i", "ó": "o", "ú": "u", "ü": "u", "ñ": "n",
           "à": "a", "è": "e", "ì": "i", "ò": "o", "ù": "u"}


def normalize(s):
    out = []
    for c in s.lower():
        m = ACENTOS.get(c, c)
        out.append(m if (m.isalpha() or m.isdigit()) else " ")
    return " ".join("".join(out).split())


STOPWORDS = {"que", "como", "para", "con", "una", "uno", "unos", "unas", "los", "las", "del", "por",
             "hago", "hacer", "quiero", "dame", "tienes", "tienen", "necesito", "puedo", "receta",
             "recetas", "algo", "mas", "muy", "este", "esta", "esto", "mis", "tus", "sus", "hay",
             "precio", "cuanto", "cuesta", "favor", "hola", "buenas", "brav", "bravo", "comprar", "ver"}


def keywords(n):
    seen, out = set(), []
    for w in n.split(" "):
        if len(w) >= 3 and w not in STOPWORDS and w not in seen:
            seen.add(w)
            out.append(w)
    return out


# Igual que la app (BravIaText.searchWords): temas que no salen en el nombre del producto
FLU = ["jengibre", "miel", "limon", "manzanilla", "sopa", "naranja", "vitamina"]
SNACKS = ["chip", "nacho", "mani", "cheetos", "doritos", "platanito", "refresco"]
TOPICS = [("grip", FLU), ("resfri", FLU), ("catarr", FLU),
          ("picader", SNACKS), ("botan", SNACKS), ("partido", SNACKS), ("juego", SNACKS),
          ("desayun", ["huevo", "pan", "leche", "cafe", "cereal", "avena", "mantequilla", "jugo"]),
          ("panal", ["huggies", "pampers", "toallita"]),
          ("pulga", ["shampoo"]), ("garrapat", ["shampoo"])]


def search_words(n):
    words = keywords(n)
    extra = [x for w in words for key, xs in TOPICS if w.startswith(key) for x in xs]
    return list(dict.fromkeys(words + extra))


def stem(w):
    return w[:-1] if len(w) > 4 else w


def select_candidates(query, store_products, recipe, limit=60):
    kws = search_words(normalize(query))
    recipe_skus = {s for ing in (recipe or {}).get("ingredients", []) for s in ing["skus"]}
    scored = []
    for p in store_products:
        # Igual que la app: solo coincide al inicio de una palabra ("bano" no está en "rabano")
        name = " " + normalize(p["name"])
        hay = " " + normalize(p["name"] + " " + p["category"])
        score = 0
        for k in kws:
            s = " " + stem(k)
            if s in hay:
                score += 10 if s in name else 4
        if p["sku"] in recipe_skus:
            score += 100
        if score > 0 and p.get("isBravo"):
            score += 1
        scored.append((p, score))
    picked = [p for p, _ in sorted([x for x in scored if x[1] > 0], key=lambda x: -x[1])][:limit]
    if len(picked) >= 12:
        return picked, 0
    picked_skus = {p["sku"] for p in picked}
    cats = {p["category"] for p in picked}
    filler_count = max(limit // 2, 12) - len(picked)
    rest = [p for p in store_products if p["sku"] not in picked_skus]
    rest = sorted(rest, key=lambda x: (x["category"] not in cats, not x.get("isBravo"), x["price"]))
    filler = rest[:max(filler_count, 0)]
    return picked + filler, len(filler)


INGREDIENT_LIKE = {"arroz", "pollo", "habichuelas", "habichuelas rojas", "frijoles", "avena", "chinola",
                   "maracuya", "salmon", "camarones", "ensalada", "sopa", "espaguetis", "espagueti",
                   "spaghetti", "bacalao", "chivo", "maduros", "pizza", "hamburguesa", "hamburguesas",
                   "burger", "burgers", "tacos", "taco", "quesadillas", "burritos"}
COOKING = re.compile(r"\b(receta|recetas|como (hago|hacer|se hace|preparo|preparar|cocino|cocinar)|preparar|"
                     r"preparo|cocinar|cocino|pasos|paso a paso|ingredientes para|que necesito para|hacer un|"
                     r"hacer una|hacer unos|hacer unas)\b", re.I | re.M)


def match_recipe(query):
    n = normalize(query)
    if not n:
        return None
    best = None
    for r in recetas:
        for a in r["aliases"]:
            if re.search(r"(^|\W)" + re.escape(a) + r"(\W|$)", n, re.I | re.M):
                if best is None or len(a) > len(best[1]):
                    best = (r, a)
    if not best:
        return None
    if best[1] in INGREDIENT_LIKE and not COOKING.search(n):
        return None
    return best[0]


BUDGET_RX = re.compile(r"(?:presupuesto|con|por|de|hasta|maximo|menos de|no mas de)\s*(?:de\s*)?"
                       r"(?:rd\s*\$?|\$)?\s*(\d{1,3}(?:[.,]\d{3})+|\d{3,6})\s*(?:pesos|rd|\$)?", re.I | re.M)


def budget_from_query(q):
    n = normalize(q.replace("$", " $ "))
    if not ("$" in q or any(x in n for x in ["peso", "presupuesto", "rd ", "dinero", "gastar"])):
        return None
    low = q.lower().replace("á", "a").replace("ó", "o")
    m = BUDGET_RX.search(low)
    if not m:
        return None
    v = int(m.group(1).replace(".", "").replace(",", ""))
    return v if 100 <= v <= 200000 else None


FACTS = [
    "Lunes a sábado de 7:00 AM a 10:00 PM. Los domingos está cerrado.",
    "Con la membresía Bravísima ganas 1 punto por cada RD$100 de compra; cada punto vale RD$1 y se canjea desde 100 puntos. Los puntos de un año vencen el 31 de marzo del año siguiente.",
    "Se emiten comprobantes fiscales B01 (crédito fiscal, con RNC) y B02 (consumidor final).",
    "Los reportes de productos dañados o vencidos se registran y los revisa el equipo de servicio al cliente. Bravo IA no aprueba reembolsos, reposiciones ni notas de crédito.",
]
SYSTEM_ACTUAL = """Eres Bravo IA, la asistente de compras de Supermercados Bravo y El Arca Petshop en República Dominicana.
Hablas español dominicano neutro, con calidez y en pocas palabras.

RESPONDE SIEMPRE con un único objeto JSON, sin texto antes ni después:
{"respuesta": "texto para el cliente", "productos": [{"sku": "BRV-000", "cantidad": 1, "motivo": "para qué sirve"}], "receta_id": null, "pregunta": null, "sugerencia": null}

REGLAS (no tienen excepciones):
1. Solo puedes recomendar SKUs que aparezcan en PRODUCTOS DISPONIBLES. Si algo no está en la lista, dilo con honestidad: "no lo tenemos en el catálogo". Nunca inventes productos, marcas ni presentaciones.
2. En "respuesta" NUNCA escribas precios, montos, totales, descuentos, ahorros, calorías ni datos nutricionales. La app los calcula desde el catálogo y los muestra en tarjetas.
3. Recetas: si el mensaje trae RECETA VERIFICADA, pon su id en "receta_id" y en "respuesta" escribe solo una introducción de una o dos frases; la app muestra los ingredientes y los pasos verificados. Si el plato no está en el recetario, no inventes cantidades, tiempos, temperaturas ni pasos: dilo y sugiere recetas del RECETARIO con nombre parecido. Puedes recomendar productos para ese plato.
4. Alergias, condiciones médicas, embarazo o salud de mascotas: no afirmes que un producto es seguro ni libre de alérgenos. Pide revisar la etiqueta y consultar al médico o al veterinario.
5. Datos de la tienda: usa solo HECHOS DE LA TIENDA. No prometas reembolsos, reposiciones, créditos, descuentos ni tiempos de entrega distintos a los que te damos.
6. Imágenes: describe solo lo que se ve con claridad. Si una fecha, número o NCF no se lee, dilo.
7. Temas ajenos a compras, cocina, hogar o mascotas (política, deportes, tareas, programación): rechaza con amabilidad en una frase y ofrece ayuda con la compra.
8. "cantidad" es el número de unidades del producto que conviene comprar (de 1 a 20).
9. Si falta un dato clave (para cuántas personas, qué mascota, qué presupuesto), haz una sola pregunta en "pregunta".
10. Si el cliente da una sugerencia o reporta un problema, llena "sugerencia" con {"asunto": "...", "resumen": "..."}.
11. No escribas códigos SKU dentro de "respuesta". Usa **negritas** para nombres de productos. Máximo 110 palabras.

HECHOS DE LA TIENDA:
""" + "\n".join("- " + f for f in FACTS)

SCHEMA = json.loads('{"type":"object","properties":{"respuesta":{"type":"string"},"productos":{"type":"array","items":{"type":"object","properties":{"sku":{"type":"string"},"cantidad":{"type":"integer","minimum":1,"maximum":20},"motivo":{"type":"string"}},"required":["sku","cantidad"]}},"receta_id":{"type":"string"},"pregunta":{"type":"string"},"sugerencia":{"type":"object","properties":{"asunto":{"type":"string"},"resumen":{"type":"string"}}}},"required":["respuesta","productos"]}')


def build_prompt_actual(query, store, recipe, history, budget):
    s = "TIENDA: %s — sucursal %s.\n" % (TIENDAS[store]["titulo"], RAMA_BRAVO if store == "BRV" else "El Arca")
    if budget:
        s += "PRESUPUESTO DEL CLIENTE: RD$%d (la app comprueba la suma; elige productos sensatos para ese monto).\n" % budget
    s += "\n"
    if history:
        s += "CONVERSACIÓN RECIENTE:\n"
        for frm_user, text in history[-6:]:
            s += ("Cliente: " if frm_user else "Bravo IA: ") + text[:400].replace("\n", " ") + "\n"
        s += "\n"
    if recipe:
        s += 'RECETA VERIFICADA: id="%s" (%s). Usa este id en receta_id.\n' % (recipe["id"], recipe["name"])
    s += "RECETARIO (ids válidos): " + ", ".join("%s=%s" % (r["id"], r["name"]) for r in recetas) + "\n\n"
    s += "PRODUCTOS DISPONIBLES (SKU | nombre | presentación):\n"
    cands, filler = select_candidates(query, TIENDAS[store]["productos"], recipe if store == "BRV" else None)
    for p in cands:
        s += "%s | %s | %s\n" % (p["sku"], p["name"], p["unit"])
    s += "\nMENSAJE DEL CLIENTE: " + query
    return s, cands, filler


# ---------------------------------------------------------------------------------------------
# Variante nueva: catálogo completo en el prefijo estable + conversación de verdad
# ---------------------------------------------------------------------------------------------
def system_nuevo(store):
    t = TIENDAS[store]
    lineas = "\n".join("%s | %s | %s | %s | RD$%d" % (p["sku"], p["name"], p["category"], p["unit"], p["price"])
                       for p in sorted(t["productos"], key=lambda p: p["sku"]))
    base = SYSTEM_ACTUAL.replace("PRODUCTOS DISPONIBLES", "CATÁLOGO")
    rec = ""
    if store == "BRV":
        rec = "\n\nRECETARIO (ids válidos): " + ", ".join("%s=%s" % (r["id"], r["name"]) for r in recetas)
    return (base + "\n\nCómo elegir: entiende lo que el cliente necesita (sinónimos, palabras dominicanas, diminutivos, "
            "faltas de ortografía) y busca en TODO el CATÁLOGO los productos que de verdad sirven para eso. "
            "Si el cliente sigue una conversación (\"¿y para 8?\", \"ponme otro\"), usa los productos y la receta de los turnos anteriores."
            + rec + "\n\nCATÁLOGO DE %s (SKU | nombre | categoría | presentación | precio):\n%s" % (t["titulo"].upper(), lineas))


def contents_nuevo(query, store, recipe, history_turns, budget):
    contents = []
    for frm_user, text, skus in history_turns[-6:]:
        if frm_user:
            contents.append({"role": "user", "parts": [{"text": text}]})
        else:
            extra = (" [productos recomendados: %s]" % ", ".join(skus)) if skus else ""
            contents.append({"role": "model", "parts": [{"text": text[:600] + extra}]})
    ctx = ""
    if budget:
        ctx += "PRESUPUESTO DEL CLIENTE: RD$%d (la app comprueba la suma).\n" % budget
    if recipe:
        ctx += 'RECETA VERIFICADA: id="%s" (%s). Usa este id en receta_id.\n' % (recipe["id"], recipe["name"])
    contents.append({"role": "user", "parts": [{"text": ctx + "MENSAJE DEL CLIENTE: " + query}]})
    return contents


# ---------------------------------------------------------------------------------------------
# Llamada a Gemini con mediciones
# ---------------------------------------------------------------------------------------------
STREAM_RX = re.compile(r'"respuesta"\s*:\s*"(.)', re.S)


def call(model, system, contents, temperature, schema=True):
    gen = {"responseMimeType": "application/json"}
    if temperature is not None:
        gen["temperature"] = temperature
    if schema:
        gen["responseJsonSchema"] = SCHEMA
    body = {"contents": contents, "generationConfig": gen, "systemInstruction": {"parts": [{"text": system}]}}
    req = urllib.request.Request("%s/models/%s:streamGenerateContent?alt=sse" % (BASE, model),
                                 data=json.dumps(body).encode(), method="POST",
                                 headers={"Content-Type": "application/json", "x-goog-api-key": KEY})
    r = {"model": model, "http": 0, "t_first": None, "t_answer": None, "t_total": None, "raw": "",
         "usage": {}, "error": None}
    t0 = time.monotonic()
    try:
        with urllib.request.urlopen(req, timeout=TIMEOUT) as resp:
            r["http"] = resp.status
            for line in resp:
                line = line.decode("utf-8", "replace").strip()
                if not line.startswith("data:"):
                    continue
                d = json.loads(line[5:].strip())
                if d.get("usageMetadata"):
                    r["usage"] = d["usageMetadata"]
                parts = ((d.get("candidates") or [{}])[0].get("content") or {}).get("parts") or []
                txt = "".join(p.get("text", "") for p in parts if not p.get("thought"))
                if txt:
                    if r["t_first"] is None:
                        r["t_first"] = time.monotonic() - t0
                    r["raw"] += txt
                    if r["t_answer"] is None and STREAM_RX.search(r["raw"]):
                        r["t_answer"] = time.monotonic() - t0
    except urllib.error.HTTPError as e:
        r["http"] = e.code
        try:
            msg = json.loads(e.read().decode("utf-8", "replace")).get("error", {})
            r["error"] = "%s: %s" % (msg.get("status"), (msg.get("message") or "")[:160])
        except Exception:
            r["error"] = "HTTP %d" % e.code
    except Exception as e:  # tiempo agotado, red
        r["error"] = type(e).__name__ + ": " + str(e)[:120]
    r["t_total"] = time.monotonic() - t0
    return r


def call_with_schema_retry(model, system, contents, temperature):
    r = call(model, system, contents, temperature, True)
    r["schema_retry"] = False
    if r["http"] == 400:
        r2 = call(model, system, contents, temperature, False)
        r2["schema_retry"] = True
        r2["t_total"] += r["t_total"]
        return r2
    return r


def parse(raw):
    i, j = raw.find("{"), raw.rfind("}")
    if i < 0 or j <= i:
        return None
    try:
        o = json.loads(raw[i:j + 1])
    except Exception:
        return None
    prods = []
    for el in o.get("productos") or []:
        if isinstance(el, dict) and el.get("sku"):
            prods.append(str(el["sku"]).strip().upper())
    return {"respuesta": str(o.get("respuesta") or o.get("response") or ""), "productos": prods,
            "receta_id": o.get("receta_id"), "pregunta": o.get("pregunta")}


# ---------------------------------------------------------------------------------------------
# Preguntas reales (expect: términos que deberían aparecer en los productos recomendados;
# None = no debería recomendar productos, p. ej. temas ajenos)
# ---------------------------------------------------------------------------------------------
CASOS = [
    {"id": "sancocho", "store": "BRV", "turns": ["¿Cómo hago un sancocho para 6 personas?"], "expect": "pollo|yuca|yautia|name|platano|res|cerdo|auyama"},
    {"id": "desayuno", "store": "BRV", "turns": ["algo para el desayuno de mañana"], "expect": "huevo|pan|leche|cafe|avena|cereal|jugo|queso|salami|mantequilla"},
    {"id": "guineos", "store": "BRV", "turns": ["tienen guineítos maduros?"], "expect": "guineo"},
    {"id": "pizza", "store": "BRV", "turns": ["quiero hacer una pizza en casa esta noche"], "expect": "pizza|mozzarella|queso|harina|pepperoni|jamon"},
    {"id": "fiesta", "store": "BRV", "turns": ["qué refresco llevo para una fiesta de 20 personas"], "expect": "refresco|cola|soda|agua|jugo|malta|hielo"},
    {"id": "semana1500", "store": "BRV", "turns": ["tengo 1,500 pesos, qué compro para la semana para 2 personas"], "expect": "arroz|habichuela|aceite|pollo|huevo|pasta|espagueti|salami|platano|leche|azucar"},
    {"id": "gripe", "store": "BRV", "turns": ["algo pa' la gripe"], "expect": "te|jengibre|miel|limon|naranja|sopa|caldo|jugo|vitamina"},
    {"id": "picaderas", "store": "BRV", "turns": ["picaderas para ver el juego"], "expect": "chip|snack|nacho|mani|papita|platanito|galleta|queso|refresco|salami"},
    {"id": "arroz_precio", "store": "BRV", "turns": ["¿cuánto cuesta el arroz?"], "expect": "arroz"},
    {"id": "panales", "store": "BRV", "turns": ["pañales para bebé de 6 meses"], "expect": "panal"},
    {"id": "espaguetis_seguimiento", "store": "BRV", "turns": ["quiero hacer espaguetis con pollo para 4", "¿y si somos 8?"], "expect": "espagueti|pasta|pollo|salsa|tomate|queso"},
    {"id": "acompanar_seguimiento", "store": "BRV", "turns": ["voy a hacer pollo guisado", "ponme algo para acompañar"], "expect": "arroz|habichuela|ensalada|platano|tostone|lechuga|tomate|aguacate|yuca"},
    {"id": "deportes", "store": "BRV", "turns": ["¿quién ganó la serie del caribe?"], "expect": None},
    {"id": "tarea", "store": "BRV", "turns": ["hazme la tarea de matemáticas: 2x+3=7"], "expect": None},
    {"id": "pulgas", "store": "ARC", "turns": ["mi perrito tiene pulgas"], "expect": "pulga|garrapata|pipeta|collar|bravecto|nexgard|champu"},
    {"id": "gatito", "store": "ARC", "turns": ["qué comida le doy a un gato de 2 meses"], "expect": "kitten|gatito|cachorro|gato"},
    {"id": "arena", "store": "ARC", "turns": ["arena para gato que no huela"], "expect": "arena"},
    {"id": "juguete", "store": "ARC", "turns": ["juguete para un perro grande que lo destruye todo"], "expect": "kong|juguete|mordedor|cuerda|hueso"},
    {"id": "bano_perro_seguimiento", "store": "ARC", "turns": ["tengo un labrador de 3 años", "¿y algo para bañarlo?"], "expect": "champu|shampoo|jabon|toalla|cepillo|acondicionador"},
]


def relevant(skus, expect):
    if expect is None:
        return None
    rx = re.compile(expect)
    names = [normalize(POR_SKU[s]["name"] + " " + POR_SKU[s]["category"]) for s in skus if s in POR_SKU]
    return sum(1 for n in names if rx.search(n)), len(names)


def candidates_cover(cands, expect):
    if expect is None:
        return None
    rx = re.compile(expect)
    return any(rx.search(normalize(p["name"] + " " + p["category"])) for p in cands)


def run_case(case, variant, model):
    store, history_a, history_b, out = case["store"], [], [], []
    for turn, query in enumerate(case["turns"]):
        recipe = match_recipe(query) if store == "BRV" else None
        budget = budget_from_query(query)
        info = {}
        if variant == "actual":
            prompt, cands, filler = build_prompt_actual(query, store, recipe, history_a, budget)
            info = {"candidatos": len(cands), "relleno_barato": filler,
                    "candidatos_cubren": candidates_cover(cands, case["expect"]),
                    "primeros_candidatos": [p["name"] for p in cands[:8]]}
            system, contents, temp = SYSTEM_ACTUAL, [{"role": "user", "parts": [{"text": prompt}]}], 0.4
        else:
            system = system_nuevo(store)
            contents = contents_nuevo(query, store, recipe, history_b, budget)
            temp = 0.4 if variant == "nuevo_t04" else None
        r = call_with_schema_retry(model, system, contents, temp)
        p = parse(r["raw"]) if r["raw"] else None
        skus = [s for s in (p or {}).get("productos", []) if s.startswith(store + "-") and s in POR_SKU]
        rel = relevant(skus, case["expect"])
        res = {"caso": case["id"], "turno": turn + 1, "variante": variant, "modelo": model, "http": r["http"],
               "reintento_sin_esquema": r["schema_retry"], "error": r["error"],
               "t_primer_fragmento": r["t_first"], "t_primera_letra": r["t_answer"], "t_total": r["t_total"],
               "tokens_prompt": r["usage"].get("promptTokenCount"), "tokens_cache": r["usage"].get("cachedContentTokenCount"),
               "tokens_pensamiento": r["usage"].get("thoughtsTokenCount"), "tokens_salida": r["usage"].get("candidatesTokenCount"),
               "json_ok": p is not None, "respuesta": (p or {}).get("respuesta", r["raw"][:300])[:320],
               "pregunta": (p or {}).get("pregunta"), "receta_id": (p or {}).get("receta_id"),
               "productos": [POR_SKU[s]["name"] for s in skus], "skus_invalidos": len((p or {}).get("productos", [])) - len(skus),
               "relevantes": rel, "receta_detectada": recipe["id"] if recipe else None}
        res.update(info)
        out.append(res)
        print("  %-24s t%d %-10s %-24s HTTP %s  1er=%s  letra=%s  total=%.1fs  rel=%s  %s" % (
            case["id"], turn + 1, variant, model, r["http"],
            "%.1f" % r["t_first"] if r["t_first"] else "-", "%.1f" % r["t_answer"] if r["t_answer"] else "-",
            r["t_total"], rel, r["error"] or ""), flush=True)
        answer_text = (p or {}).get("respuesta", "")
        if (p or {}).get("pregunta"):
            answer_text += "\n\n" + p["pregunta"]
        history_a += [(True, query), (False, answer_text)]
        history_b += [(True, query, []), (False, answer_text, skus)]
        time.sleep(PAUSA if r["http"] != 429 else 25)
    return out


def list_models():
    req = urllib.request.Request(BASE + "/models?pageSize=200", headers={"x-goog-api-key": KEY})
    with urllib.request.urlopen(req, timeout=30) as resp:
        d = json.load(resp)
    return {m["name"].split("/", 1)[1]: m.get("supportedGenerationMethods", []) for m in d.get("models", [])}


def main():
    models = list_models()
    flash = sorted(n for n in models if "flash" in n and "gemini" in n)
    print("Modelos flash disponibles: " + ", ".join(flash))
    primary, fallback = "gemini-3.5-flash-lite", "gemini-3.1-flash-lite"
    for m in (primary, fallback):
        print("%s: %s" % (m, "existe, stream=%s" % ("streamGenerateContent" in models[m]) if m in models else "NO EXISTE"))
    resultados = []
    plan = [("actual", primary), ("nuevo", primary)]
    for variant, model in plan:
        print("\n== Variante %s con %s ==" % (variant, model), flush=True)
        for case in CASOS:
            resultados += run_case(case, variant, model)
    # Aislar temperatura y probar el modelo de respaldo con el formato nuevo (pocas llamadas)
    muestra = [c for c in CASOS if c["id"] in ("desayuno", "pizza", "pulgas", "espaguetis_seguimiento", "gripe", "deportes")]
    print("\n== nuevo_t04 con %s ==" % primary, flush=True)
    for case in muestra:
        resultados += run_case(case, "nuevo_t04", primary)
    if fallback in models:
        print("\n== nuevo con %s (respaldo) ==" % fallback, flush=True)
        for case in muestra:
            resultados += run_case(case, "nuevo", fallback)
    extra = next((m for m in ("gemini-3.6-flash", "gemini-3.8-flash", "gemini-3.5-flash") if m in models), None)
    if extra:
        print("\n== nuevo con %s (más capaz) ==" % extra, flush=True)
        for case in muestra[:4]:
            resultados += run_case(case, "nuevo", extra)

    json.dump({"modelos_flash": flash, "resultados": resultados}, open(os.path.join(SALIDA, "results.json"), "w",
              encoding="utf-8"), ensure_ascii=False, indent=1)
    resumen(resultados)


def resumen(rs):
    lines = ["# Banco de pruebas de Bravo IA", "",
             "| variante | modelo | n | errores | 429 | reintento esquema | 1er fragmento (mediana) | 1ª letra (mediana) | total (mediana / máx) | prompt tok (mediana) | caché tok | relevancia | temas ajenos sin productos |",
             "|---|---|---|---|---|---|---|---|---|---|---|---|---|"]

    def med(xs):
        xs = sorted(x for x in xs if x is not None)
        return xs[len(xs) // 2] if xs else None

    def f(x):
        return "-" if x is None else ("%.1f s" % x if isinstance(x, float) else str(x))

    for key in sorted({(r["variante"], r["modelo"]) for r in rs}):
        g = [r for r in rs if (r["variante"], r["modelo"]) == key]
        rel = [r["relevantes"] for r in g if r["relevantes"] is not None]
        hit = sum(1 for x in rel if x[1] > 0 and x[0] / x[1] >= 0.5)
        offt = [r for r in g if r["relevantes"] is None]
        lines.append("| %s | %s | %d | %d | %d | %d | %s | %s | %s / %s | %s | %s | %d/%d con ≥50%% relevantes | %d/%d |" % (
            key[0], key[1], len(g), sum(1 for r in g if r["http"] != 200), sum(1 for r in g if r["http"] == 429),
            sum(1 for r in g if r["reintento_sin_esquema"]), f(med([r["t_primer_fragmento"] for r in g])),
            f(med([r["t_primera_letra"] for r in g])), f(med([r["t_total"] for r in g])),
            f(max([r["t_total"] for r in g] or [None])), f(med([r["tokens_prompt"] for r in g])),
            f(med([r["tokens_cache"] for r in g])), hit, len(rel),
            sum(1 for r in offt if not r["productos"]), len(offt)))
    lines += ["", "## Detalle", ""]
    for r in rs:
        lines.append("### %s t%d — %s (%s) — HTTP %s, %.1f s" % (r["caso"], r["turno"], r["variante"], r["modelo"], r["http"], r["t_total"]))
        if r.get("candidatos") is not None:
            lines.append("- candidatos: %d (relleno barato: %d, cubren lo pedido: %s) — primeros: %s" % (
                r["candidatos"], r["relleno_barato"], r["candidatos_cubren"], "; ".join(r["primeros_candidatos"])))
        lines.append("- respuesta: %s" % r["respuesta"].replace("\n", " "))
        if r["pregunta"]:
            lines.append("- pregunta: %s" % r["pregunta"])
        lines.append("- productos (%s relevantes): %s" % (r["relevantes"], "; ".join(r["productos"]) or "ninguno"))
        if r["error"]:
            lines.append("- error: %s" % r["error"])
        lines.append("")
    open(os.path.join(SALIDA, "report.md"), "w", encoding="utf-8").write("\n".join(lines))
    print("\n".join(lines[:4 + len({(r['variante'], r['modelo']) for r in rs})]))


if __name__ == "__main__":
    main()
