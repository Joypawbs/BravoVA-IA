#!/usr/bin/env python3
"""Banco de pruebas de Bravo IA: mide velocidad y relevancia con preguntas reales, enviando a Gemini
exactamente lo que envían las apps.

Para no volver a desfasarse, el banco NO lleva una copia del prompt: lo lee del código de las apps.
  - De BravIaEngine.swift y BravIaEngine.kt: las reglas (instrucción de sistema), los HECHOS DE LA
    TIENDA, el esquema de respuesta, MAX_QTY, FULL_CATALOG_LIMIT y RELEVANT_LIMIT.
  - De GeminiClient.swift y GeminiClient.kt: el modelo principal, el de respaldo y maxOutputTokens.
Si iOS y Android no dicen lo mismo, el banco se detiene con un error antes de gastar consultas:
el motor está duplicado a mano y esta es la alarma de que se separó.

La lógica (elegir candidatos, detectar receta y presupuesto, armar el historial, limpiar el texto)
sí es una traducción a Python de BravIaEngine.swift; cada función dice de cuál viene.

Por cada intento anota: HTTP, si saltó el reintento sin esquema, tiempo al primer fragmento,
tiempo al primer carácter de "respuesta", tiempo total, tokens (prompt/caché/pensamiento/salida)
y si los productos tienen que ver con la pregunta. La clave NUNCA se imprime.

Uso: python3 bravia_bench.py <carpeta Datos> <carpeta salida> [--solo-paridad]
"""
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request

RAIZ = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
SWIFT_ENGINE = os.path.join(RAIZ, "bravova-ios/BravoVa/Domain/BravIaEngine.swift")
KOTLIN_ENGINE = os.path.join(RAIZ, "bravova-android/core/src/main/kotlin/com/aistudio/bravova/domain/BravIaEngine.kt")
SWIFT_CLIENT = os.path.join(RAIZ, "bravova-ios/BravoVa/Adapters/GeminiClient.swift")
KOTLIN_CLIENT = os.path.join(RAIZ, "bravova-android/core/src/main/kotlin/com/aistudio/bravova/adapters/GeminiClient.kt")


# ---------------------------------------------------------------------------------------------
# Lo que envían las apps, leído de su código
# ---------------------------------------------------------------------------------------------
def _leer(path):
    return open(path, encoding="utf-8").read()


def _uno(rx, texto, que):
    m = re.search(rx, texto, re.S)
    if not m:
        print("::error::No encontré %s en el código de la app; el banco necesita actualizarse." % que)
        sys.exit(1)
    return m.group(1)


def _trim_indent(s):
    """Igual que trimIndent() de Kotlin: quita la primera y la última línea en blanco y la sangría común."""
    lines = s.split("\n")
    if lines and not lines[0].strip():
        lines = lines[1:]
    if lines and not lines[-1].strip():
        lines = lines[:-1]
    sangria = min((len(l) - len(l.lstrip(" ")) for l in lines if l.strip()), default=0)
    return "\n".join(l[sangria:] if l.strip() else "" for l in lines)


def contrato_swift():
    eng, cli = _leer(SWIFT_ENGINE), _leer(SWIFT_CLIENT)
    facts_src = _uno(r"enum StoreFacts \{(.*?)\n\}", eng, "StoreFacts en Swift")
    consts = dict(re.findall(r'static let (\w+) = "((?:[^"\\]|\\.)*)"', facts_src))
    orden = [x.strip() for x in _uno(r"static let all = \[([^\]]*)\]", facts_src, "StoreFacts.all en Swift").split(",")]
    facts = [consts[k] for k in orden]
    max_qty = int(_uno(r"static let maxQty = (\d+)", eng, "maxQty en Swift"))
    # Cadena multilínea de Swift: se quita la sangría de las comillas de cierre
    cuerpo = _uno(r'(?:private )?static let rules = """\n(.*?)\n( *)"""', eng, "las reglas en Swift")
    cierre = re.search(r'(?:private )?static let rules = """\n.*?\n( *)"""', eng, re.S).group(1)
    reglas = "\n".join(l[len(cierre):] if l.startswith(cierre) else l.lstrip(" ") for l in cuerpo.split("\n"))
    interp = '\\(StoreFacts.all.map { "- \\($0)" }.joined(separator: "\\n"))'
    if interp not in reglas:
        print("::error::Las reglas de Swift ya no terminan con los HECHOS DE LA TIENDA como antes; actualiza el banco.")
        sys.exit(1)
    reglas = reglas.replace(interp, "\n".join("- " + f for f in facts))
    schema = _uno(r'static let responseSchema = """\n\s*(\{.*?\})\s*\n\s*"""', eng, "responseSchema en Swift")
    schema = schema.replace("\\(maxQty)", str(max_qty))
    return {
        "reglas": reglas,
        "schema": schema,
        "max_qty": max_qty,
        "full_catalog_limit": int(_uno(r"static let fullCatalogLimit = (\d+)", eng, "fullCatalogLimit en Swift")),
        "relevant_limit": int(_uno(r"static let relevantLimit = (\d+)", eng, "relevantLimit en Swift")),
        "modelo_principal": _uno(r'static let primaryModel = "([^"]+)"', cli, "primaryModel en Swift"),
        "modelo_respaldo": _uno(r'static let fallbackModel = "([^"]+)"', cli, "fallbackModel en Swift"),
        "max_output_tokens": int(_uno(r"var maxOutputTokens = (\d+)", cli, "maxOutputTokens en Swift")),
        "temperatura": None if not re.search(r"var temperature: Double\? = \d", cli) else "fijada",
    }


def contrato_kotlin():
    eng, cli = _leer(KOTLIN_ENGINE), _leer(KOTLIN_CLIENT)
    facts_src = _uno(r"object StoreFacts \{(.*?)\n\}", eng, "StoreFacts en Kotlin")
    consts = dict(re.findall(r'const val (\w+) = "((?:[^"\\]|\\.)*)"', facts_src))
    orden = [x.strip() for x in _uno(r"val all = listOf\(([^)]*)\)", facts_src, "StoreFacts.all en Kotlin").split(",")]
    facts = [consts[k] for k in orden]
    max_qty = int(_uno(r"const val MAX_QTY = (\d+)", eng, "MAX_QTY en Kotlin"))
    reglas = _trim_indent(_uno(r'(?:private )?val RULES = """(.*?)"""\.trimIndent\(\)', eng, "RULES en Kotlin"))
    if not re.search(r'"""\.trimIndent\(\) \+ "\\n" \+ StoreFacts\.all\.joinToString\("\\n"\) \{ "- \$it" \}', eng):
        print("::error::RULES de Kotlin ya no termina con los HECHOS DE LA TIENDA como antes; actualiza el banco.")
        sys.exit(1)
    reglas += "\n" + "\n".join("- " + f for f in facts)
    schema = _uno(r'val RESPONSE_SCHEMA = """(\{.*?\})"""', eng, "RESPONSE_SCHEMA en Kotlin").replace("$MAX_QTY", str(max_qty))
    return {
        "reglas": reglas,
        "schema": schema,
        "max_qty": max_qty,
        "full_catalog_limit": int(_uno(r"const val FULL_CATALOG_LIMIT = (\d+)", eng, "FULL_CATALOG_LIMIT en Kotlin")),
        "relevant_limit": int(_uno(r"const val RELEVANT_LIMIT = (\d+)", eng, "RELEVANT_LIMIT en Kotlin")),
        "modelo_principal": _uno(r'const val PRIMARY_MODEL = "([^"]+)"', cli, "PRIMARY_MODEL en Kotlin"),
        "modelo_respaldo": _uno(r'const val FALLBACK_MODEL = "([^"]+)"', cli, "FALLBACK_MODEL en Kotlin"),
        "max_output_tokens": int(_uno(r"maxOutputTokens: Int = (\d+)", cli, "maxOutputTokens en Kotlin")),
        "temperatura": None if "temperature" not in cli else "fijada",
    }


def contrato_de_las_apps():
    ios, android = contrato_swift(), contrato_kotlin()
    distintos = [k for k in ios if ios[k] != android[k]]
    if distintos:
        for k in distintos:
            print("::error::iOS y Android no envían lo mismo a Gemini: '%s' es distinto." % k)
            if k == "reglas":
                a, b = ios[k].split("\n"), android[k].split("\n")
                for i, (x, y) in enumerate(zip(a, b)):
                    if x != y:
                        print("  primera línea distinta (%d):\n    iOS:     %s\n    Android: %s" % (i + 1, x, y))
                        break
                else:
                    print("  iOS tiene %d líneas y Android %d" % (len(a), len(b)))
            else:
                print("  iOS: %s\n  Android: %s" % (ios[k], android[k]))
        sys.exit(1)
    if ios["temperatura"] is not None:
        print("::warning::La app fija una temperatura; el banco usa la del modelo. Revisa call().")
    json.loads(ios["schema"])  # que sea JSON válido
    return ios


APP = contrato_de_las_apps()
print("Contrato iOS = Android: reglas (%d caracteres), esquema, límites %d/%d, modelos %s y %s, maxOutputTokens %d" % (
    len(APP["reglas"]), APP["full_catalog_limit"], APP["relevant_limit"], APP["modelo_principal"],
    APP["modelo_respaldo"], APP["max_output_tokens"]))
if "--solo-paridad" in sys.argv:
    sys.exit(0)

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
RECETA_POR_ID = {r["id"]: r for r in recetas}
TIENDAS = {
    "BRV": {"titulo": "Supermercados Bravo", "productos": catalogo["bravoProducts"]},
    "ARC": {"titulo": "El Arca Petshop", "productos": catalogo["arcaProducts"]},
}
POR_SKU = {p["sku"]: p for t in TIENDAS.values() for p in t["productos"]}


# ---------------------------------------------------------------------------------------------
# Traducción de BravIaEngine.swift (BravIaText, selectCandidates, matchRecipe, budgetFromQuery,
# systemInstruction, turnPrompt, relevantCatalog, historyTurns, sanitize, ground)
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


# BravIaText.searchWords: temas que no salen en el nombre del producto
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


def select_candidates(query, store_products, recipe, limit=60, extra_skus=()):
    kws = search_words(normalize(query))
    extra = set(extra_skus)
    recipe_skus = {s for ing in (recipe or {}).get("ingredients", []) for s in ing["skus"]}
    scored = []
    for p in store_products:
        # Solo coincide al inicio de una palabra ("bano" no está en "rabano")
        name = " " + normalize(p["name"])
        hay = " " + normalize(p["name"] + " " + p["category"])
        score = 0
        for k in kws:
            s = " " + stem(k)
            if s in hay:
                score += 10 if s in name else 4
        if p["sku"] in recipe_skus:
            score += 100
        if p["sku"] in extra:
            score += 6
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


PREFIX_BUDGET_RX = re.compile(r"(?:presupuesto|tope|con|por|de|hasta|maximo|menos de|no mas de|tengo)\s*:?\s*(?:de\s*|es\s*|son\s*)?"
                              r"(?:rd\s*\$?|\$)?\s*(\d{1,3}(?:[.,]\d{3})+|\d{3,6})(?:[.,]00)?\s*(?:pesos|rd|\$)?", re.I | re.M)
EXPLICIT_MONEY_RX = re.compile(r"(?:(?:rd\s*\$|\$)\s*(\d{1,3}(?:[.,]\d{3})+|\d{3,6})|(\d{1,3}(?:[.,]\d{3})+|\d{3,6})\s*pesos\b)(?:[.,]00)?",
                               re.I | re.M)


def budget_from_query(q):
    cleaned = re.sub(r"(?:[.,]00)\b", "", q)
    n = normalize(cleaned.replace("$", " $ "))
    if not ("$" in cleaned or any(x in n for x in ["peso", "presupuesto", "tope", "rd ", "dinero", "gastar"])):
        return None
    low = cleaned.lower().replace("á", "a").replace("ó", "o")
    m = EXPLICIT_MONEY_RX.search(low)
    g = (m.group(1) or m.group(2)) if m else None
    if g is None:
        m2 = PREFIX_BUDGET_RX.search(low)
        g = m2.group(1) if m2 else None
    if g is None:
        return None
    v = int(g.replace(".", "").replace(",", ""))
    return v if 100 <= v <= 200000 else None


EXPLICIT_PEOPLE_RX = re.compile(r"\b(?:para|somos|seremos|de|familia de)\s+(\d{1,2})\s*(?:personas?|gentes?|comensales?|invitados?|"
                                r"porciones?|adultos?|ninos?)\b", re.I | re.M)
SHORT_PEOPLE_RX = re.compile(r"\b(?:somos|seremos|para)\s+(\d{1,2})\b(?:\s*(?:$|[?!.,]|y\b|o\b))", re.I | re.M)


def people_from_query(q):
    n = normalize(q)
    m = EXPLICIT_PEOPLE_RX.search(n) or SHORT_PEOPLE_RX.search(n)
    v = int(m.group(1)) if m else None
    return v if v and 1 <= v <= 60 else None


RECIPE_FOLLOW_UP_RX = re.compile(r"\b(doble|triple|mitad|misma receta|esa receta|porciones?|ingredientes?|pasos?|menos|sin\s+\w+|"
                                 r"cambia|sustituy|reemplaz|agrega|quita|ponme|aumenta|reduce)\b", re.I | re.M)


def is_recipe_follow_up(q):
    return people_from_query(q) is not None or RECIPE_FOLLOW_UP_RX.search(normalize(q)) is not None


# RecipeScaling.swift: ajusta el número con que empieza cada cantidad
FRACCIONES = [("¼", 0.25), ("½", 0.5), ("¾", 0.75)]
CONTABLES = {"cucharada", "cucharadita", "taza", "diente", "ramita", "rama", "mediana", "sobre",
             "lata", "astilla", "lonja", "hoja", "atado", "grano", "paquete", "litro"}
ENTEROS = {"", "diente", "ramita", "rama", "mediana", "sobre", "lata", "astilla", "lonja", "hoja", "atado", "grano"}


def _leading_number(s):
    i, digits = 0, ""
    fr = dict(FRACCIONES)
    while i < len(s) and ((s[i].isdigit() and s[i] not in fr) or s[i] == "."):
        digits += s[i]
        i += 1
    try:
        value = float(digits) if digits else 0.0
    except ValueError:
        return None
    if i < len(s) and s[i] in fr:
        value += fr[s[i]]
        i += 1
    elif not digits:
        return None
    return (value, s[i:].strip()) if value > 0 else None


def _format(v):
    ent = int(v)
    ch = next((c for c, x in FRACCIONES if abs(x - (v - ent)) < 0.01), "")
    return ch if ent == 0 and ch else "%d%s" % (ent, ch)


def _singular(w):
    w = w.lower()
    if w in CONTABLES:
        return w
    return w[:-1] if w.endswith("s") and w[:-1] in CONTABLES else w


def _swift_round(x):
    return float(int(x + 0.5)) if x >= 0 else -float(int(-x + 0.5))


def _scale_single(amount, factor):
    ln = _leading_number(amount)
    if not ln:
        return amount
    value, rest = ln
    if any(c.isdigit() for c in re.sub(r"\([^)]*\)", "", rest)):
        return amount
    words = rest.split(" ", 1) if rest else []
    unit = _singular(words[0]) if words else ""
    countable = unit in CONTABLES
    key = unit if countable else ("" if not words else "medida")
    raw = value * factor
    whole = key in ENTEROS and value == _swift_round(value)
    scaled = max(1.0, _swift_round(raw)) if whole else max(0.25, _swift_round(raw * 4) / 4)
    if not countable:
        return _format(scaled) + ("" if not rest else " " + rest)
    return " ".join([_format(scaled), unit + "s" if scaled > 1 else unit] + words[1:])


def scale_amount(amount, factor):
    if factor == 1:
        return amount
    parts = amount.split(" o ")
    if len(parts) > 1 and all(_leading_number(x.strip()) for x in parts):
        return " o ".join(_scale_single(x.strip(), factor) for x in parts)
    return _scale_single(amount, factor)


def scaled_recipe(r, people):
    if not people or people <= 0 or people == r["servings"]:
        return r
    f = people / r["servings"]
    return dict(r, servings=people, ingredients=[dict(i, amount=scale_amount(i["amount"], f)) for i in r["ingredients"]])


# Weighing.swift: lo que tiene precio por libra en estos pasillos se despacha al peso ("Por libra")
PASILLOS_AL_PESO = {"Frutas y vegetales", "Víveres", "Pollo y aves", "Pescados y mariscos", "Embutidos", "Lácteos"}


def unit_text(p):
    por_libra = re.match(r"^(1\s*)?lb$", p["unit"], re.I) is not None
    al_peso = p.get("byWeight")
    if al_peso is None:
        al_peso = p["category"] in PASILLOS_AL_PESO
    return "Por libra" if por_libra and al_peso else p["unit"]


def catalog_line(p):
    return "%s | %s | %s | %s | RD$%d" % (p["sku"], p["name"], p["category"], unit_text(p), p["price"])


def es_grande(store):
    """Más de FULL_CATALOG_LIMIT productos: el catálogo va por mensaje, no en la instrucción."""
    return len(TIENDAS[store]["productos"]) > APP["full_catalog_limit"]


_instrucciones = {}


def system_instruction(store):
    if store in _instrucciones:
        return _instrucciones[store]
    t = TIENDAS[store]
    s = APP["reglas"]
    if store == "BRV":
        s += "\n\nRECETARIO (ids válidos): " + ", ".join("%s=%s" % (r["id"], r["name"]) for r in recetas)
    if es_grande(store):
        s += ("\n\nCATÁLOGO: tiene miles de productos; cada mensaje trae los que vienen al caso en CATÁLOGO "
              "RELEVANTE. Recomienda solo SKUs de esa lista.")
    else:
        s += "\n\nCATÁLOGO DE %s (SKU | nombre | categoría | presentación | precio):\n" % t["titulo"].upper()
        s += "\n".join(catalog_line(p) for p in sorted(t["productos"], key=lambda p: p["sku"]))
    _instrucciones[store] = s
    return s


def turn_prompt(query, recipe, budget, people):
    s = ""
    if budget:
        s += "PRESUPUESTO DEL CLIENTE: RD$%d (la app comprueba la suma).\n" % budget
    if recipe:
        shown = scaled_recipe(recipe, people)
        s += 'RECETA VERIFICADA: id="%s" (%s, %d porciones). Usa este id en receta_id.\n' % (
            recipe["id"], shown["name"], shown["servings"])
        resumen = ["%s %s" % (i["amount"], i["name"]) for i in shown["ingredients"] if not i.get("pantry")]
        if resumen:
            s += ("CANTIDADES AJUSTADAS PARA %d PORCIONES: %s. En productos usa múltiplos exactos según presentación "
                  "(Por libra en 0.5 lb o paquetes necesarios).\n" % (shown["servings"], ", ".join(resumen)))
        faltan = [i for i in shown["ingredients"]
                  if not i.get("pantry") and not i.get("optional") and all(x not in POR_SKU for x in i["skus"])]
        if faltan:
            s += ("INGREDIENTES SIN SKU PROPIO EN LA RECETA (incluye un sustituto del catálogo en productos si aplica, "
                  "o avisa al cliente): " + ", ".join("%s %s" % (i["amount"], i["name"]) for i in faltan) + ".\n")
    return s + "MENSAJE DEL CLIENTE: " + query


def relevant_catalog(products):
    return ("CATÁLOGO RELEVANTE (SKU | nombre | categoría | presentación | precio):\n"
            + "".join(catalog_line(p) + "\n" for p in products) + "\n")


def prompt_del_turno(query, store, recipe, budget, people, previous_skus):
    """BravIaRequest.prompt: con catálogo grande, los RELEVANT_LIMIT productos más relevantes van delante."""
    turn = turn_prompt(query, recipe, budget, people)
    if not es_grande(store):
        return turn, None, 0
    cands, filler = select_candidates(query, TIENDAS[store]["productos"], recipe, APP["relevant_limit"], previous_skus)
    return relevant_catalog(cands) + turn, cands, filler


def history_turns(messages):
    """messages: [(from_user, text, skus, receta mostrada)]. Últimos 6, roles alternos, termina en el modelo."""
    turns = []
    for from_user, text, skus, recipe in [m for m in messages if m[1].strip()][-6:]:
        extra = ""
        if not from_user:
            if recipe:
                extra += " [receta: %s (%d porciones)]" % (recipe["id"], recipe["servings"])
            if skus:
                extra += " [productos recomendados: %s]" % ", ".join(skus)
        t = text[:600] + extra
        if turns and turns[-1][0] == from_user:
            turns[-1] = (from_user, turns[-1][1] + "\n" + t)
        elif turns or from_user:
            turns.append((from_user, t))
    if turns and turns[-1][0]:
        turns.pop()
    return [{"role": "user" if u else "model", "parts": [{"text": t}]} for u, t in turns]


_F = re.I | re.M
SKU_RX = re.compile(r"\s*[\[(]?\s*(?:SKU\s*:?\s*)?\b(?:BRV|ARC)-\d+\b\s*[\])]?", _F)
MONEY_RX = re.compile(r"\s*[—–\-:]?\s*\(?\s*(?:RD\s?\$|\$|DOP\s?)\s*\d[\d.,]*(?:\s*(?:pesos|c/u|cada uno))?\s*\)?", _F)
PESOS_RX = re.compile(r"\s*\(?\b\d[\d.,]*\s*pesos\b\)?", _F)
KCAL_RX = re.compile(r"\s*[—–\-:]?\s*\(?\s*~?\d[\d.,]*\s*(?:kcal|calor[ií]as|cal\b)\s*\)?", _F)
DATA_LINE_RX = re.compile(r"^\W*(?:subtotal|total|ahorro|margen|retorno|precio|costo|cashback)\b", _F)


def sanitize(text):
    lines = []
    for original in text.replace("\r", "").split("\n"):
        had = any(r.search(original) for r in (MONEY_RX, KCAL_RX, PESOS_RX))
        line = original
        for r in (SKU_RX, MONEY_RX, PESOS_RX, KCAL_RX):
            line = r.sub("", line)
        line = re.sub(r"\(\s*\)", "", line)
        line = re.sub(r"\s*[—–]\s*(?=[—–,.;]|$)", "", line, flags=_F)
        line = re.sub(" {2,}", " ", line).rstrip()
        visible = re.sub(r"[*_•#>\-\s:]", "", line)
        if had and DATA_LINE_RX.search(line):
            continue
        if had and len(visible) < 3:
            continue
        lines.append(line)
    return re.sub("\n{3,}", "\n\n", "\n".join(lines)).strip()


def ground(parsed, store, matched_recipe, people):
    """Texto, SKUs y receta que la app muestra (y que vuelven en el historial). Las cantidades no se calculan."""
    recipe = matched_recipe or RECETA_POR_ID.get((parsed or {}).get("receta_id") or "")
    model_skus = list(dict.fromkeys(s for s in (parsed or {}).get("productos", [])
                                    if s.startswith(store + "-") and s in POR_SKU))
    skus = model_skus
    if recipe and store == "BRV":
        de_receta = []
        for ing in recipe["ingredients"]:
            if ing.get("pantry") or ing.get("optional"):
                continue
            sku = next((s for s in ing["skus"] if s in POR_SKU), None)
            if sku and sku not in de_receta:
                de_receta.append(sku)
        skus = de_receta + [s for s in model_skus if s not in de_receta]
    text = sanitize((parsed or {}).get("respuesta", ""))
    if recipe and not text:
        text = "Aquí tienes la receta verificada de **%s**." % recipe["name"]
    q = (parsed or {}).get("pregunta")
    if q:
        text = sanitize(q) if not text else text + "\n\n" + sanitize(q)
    return text, skus, model_skus, (scaled_recipe(recipe, people) if recipe else None)


# ---------------------------------------------------------------------------------------------
# Llamada a Gemini con mediciones (mismo cuerpo que GeminiClient: sin temperatura, maxOutputTokens)
# ---------------------------------------------------------------------------------------------
STREAM_RX = re.compile(r'"respuesta"\s*:\s*"(.)', re.S)
_SCHEMA_MARCA = "__BRAVIA_SCHEMA__"


def call(model, system, contents, schema=True):
    gen = {"maxOutputTokens": APP["max_output_tokens"], "responseMimeType": "application/json"}
    if schema:
        gen["responseJsonSchema"] = _SCHEMA_MARCA
    body = json.dumps({"contents": contents, "generationConfig": gen, "systemInstruction": {"parts": [{"text": system}]}})
    # Como la app: el esquema va como texto literal para conservar el orden de las claves
    body = body.replace('"%s"' % _SCHEMA_MARCA, APP["schema"])
    req = urllib.request.Request("%s/models/%s:streamGenerateContent?alt=sse" % (BASE, model),
                                 data=body.encode(), method="POST",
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


def call_with_schema_retry(model, system, contents):
    """Como GeminiClient.stream: si el modelo rechaza el esquema con 400, se repite sin él."""
    r = call(model, system, contents, True)
    r["schema_retry"] = False
    if r["http"] == 400:
        r2 = call(model, system, contents, False)
        r2["schema_retry"] = True
        r2["t_total"] += r["t_total"]
        return r2
    return r


def parse(raw):
    """BravIaEngine.parseReply: respuesta, productos (sku), receta_id y pregunta."""
    i, j = raw.find("{"), raw.rfind("}")
    if i < 0 or j <= i:
        return None
    try:
        o = json.loads(raw[i:j + 1])
    except Exception:
        return None
    answer = o.get("respuesta") if o.get("respuesta") is not None else o.get("response")
    if not isinstance(answer, (str, int, float)):
        return None
    prods = []
    for el in o.get("productos") or []:
        if isinstance(el, dict) and el.get("sku"):
            prods.append(str(el["sku"]).strip().upper())

    def opcional(v):
        v = None if v is None else str(v)
        return None if v is None or not v.strip() or v == "null" else v

    pregunta = opcional(o.get("pregunta"))
    respuesta = str(answer) if pregunta is None else strip_trailing_questions(str(answer))
    return {"respuesta": respuesta, "productos": prods,
            "receta_id": opcional(o.get("receta_id")), "pregunta": pregunta}


def strip_trailing_questions(answer):
    """BravIaEngine.stripTrailingQuestions: la pregunta de seguimiento va aparte, en "pregunta"."""
    text = answer.strip()
    while text.endswith("?") and "¿" in text:
        rest = text[:text.rindex("¿")].strip()
        if not rest:
            break
        text = rest
    return text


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


def run_case(case, model):
    store, mensajes, out = case["store"], [], []
    for turn, query in enumerate(case["turns"]):
        # BravIaRequest.init: receta directa, o la del turno anterior si es un seguimiento ("¿y para 8?")
        direct = match_recipe(query) if store == "BRV" else None
        prior = next((m[3] for m in reversed(mensajes) if not m[0] and m[3]), None)
        prior_base = RECETA_POR_ID.get(prior["id"]) if prior else None
        follow_up = direct is None and store == "BRV" and prior_base is not None and is_recipe_follow_up(query)
        recipe = direct or (prior_base if follow_up else None)
        people = people_from_query(query)
        if people is None and follow_up and prior["servings"] != prior_base["servings"]:
            people = prior["servings"]
        budget = budget_from_query(query)
        previous_skus = list(dict.fromkeys(x for m in [m for m in mensajes if not m[0]][-3:] for x in m[2]))
        prompt, cands, filler = prompt_del_turno(query, store, recipe, budget, people, previous_skus)
        contents = history_turns(mensajes) + [{"role": "user", "parts": [{"text": prompt}]}]
        r = call_with_schema_retry(model, system_instruction(store), contents)
        p = parse(r["raw"]) if r["raw"] else None
        texto, skus_mostrados, skus_modelo, receta_mostrada = ground(p, store, recipe, people)
        rel = relevant(skus_modelo, case["expect"])
        res = {"caso": case["id"], "turno": turn + 1, "modelo": model, "http": r["http"],
               "reintento_sin_esquema": r["schema_retry"], "error": r["error"],
               "t_primer_fragmento": r["t_first"], "t_primera_letra": r["t_answer"], "t_total": r["t_total"],
               "tokens_prompt": r["usage"].get("promptTokenCount"), "tokens_cache": r["usage"].get("cachedContentTokenCount"),
               "tokens_pensamiento": r["usage"].get("thoughtsTokenCount"), "tokens_salida": r["usage"].get("candidatesTokenCount"),
               "json_ok": p is not None, "respuesta": (texto if p else r["raw"][:300])[:320],
               "pregunta": (p or {}).get("pregunta"), "receta_id": (p or {}).get("receta_id"),
               "productos": [POR_SKU[s]["name"] for s in skus_modelo],
               "skus_invalidos": len((p or {}).get("productos", [])) - len(skus_modelo),
               "relevantes": rel, "receta_detectada": recipe["id"] if recipe else None}
        if cands is not None:
            res.update({"candidatos": len(cands), "relleno_barato": filler,
                        "candidatos_cubren": candidates_cover(cands, case["expect"]),
                        "primeros_candidatos": [c["name"] for c in cands[:8]]})
        out.append(res)
        print("  %-24s t%d %-24s HTTP %s  1er=%s  letra=%s  total=%.1fs  rel=%s  %s" % (
            case["id"], turn + 1, model, r["http"],
            "%.1f" % r["t_first"] if r["t_first"] else "-", "%.1f" % r["t_answer"] if r["t_answer"] else "-",
            r["t_total"], rel, r["error"] or ""), flush=True)
        # Lo que queda en el chat de la app y vuelve como historial en el turno siguiente
        mensajes += [(True, query, [], None), (False, texto, skus_mostrados, receta_mostrada)]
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
    primary, fallback = APP["modelo_principal"], APP["modelo_respaldo"]
    for m in (primary, fallback):
        print("%s: %s" % (m, "existe, stream=%s" % ("streamGenerateContent" in models[m]) if m in models else "NO EXISTE"))
    for store in TIENDAS:
        print("%s: %d productos, catálogo %s" % (store, len(TIENDAS[store]["productos"]),
                                                "por mensaje (%d relevantes)" % APP["relevant_limit"] if es_grande(store)
                                                else "completo en la instrucción"))
    resultados = []
    print("\n== App con %s (principal) ==" % primary, flush=True)
    for case in CASOS:
        resultados += run_case(case, primary)
    # El respaldo y un modelo más capaz, con pocas llamadas
    muestra = [c for c in CASOS if c["id"] in ("desayuno", "pizza", "pulgas", "espaguetis_seguimiento", "gripe", "deportes")]
    if fallback in models:
        print("\n== App con %s (respaldo) ==" % fallback, flush=True)
        for case in muestra:
            resultados += run_case(case, fallback)
    extra = next((m for m in ("gemini-3.6-flash", "gemini-3.8-flash", "gemini-3.5-flash") if m in models), None)
    if extra:
        print("\n== App con %s (más capaz, para comparar) ==" % extra, flush=True)
        for case in muestra[:4]:
            resultados += run_case(case, extra)

    json.dump({"modelos_flash": flash, "contrato": {k: v for k, v in APP.items() if k != "reglas"},
               "resultados": resultados},
              open(os.path.join(SALIDA, "results.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    resumen(resultados)


def resumen(rs):
    lines = ["# Banco de pruebas de Bravo IA", "",
             "Prompt, esquema, límites y modelos leídos de las apps (iOS = Android).", "",
             "| modelo | n | errores | 429 | reintento esquema | 1er fragmento (mediana) | 1ª letra (mediana) | total (mediana / máx) | prompt tok (mediana) | caché tok | relevancia | temas ajenos sin productos |",
             "|---|---|---|---|---|---|---|---|---|---|---|---|"]

    def med(xs):
        xs = sorted(x for x in xs if x is not None)
        return xs[len(xs) // 2] if xs else None

    def f(x):
        return "-" if x is None else ("%.1f s" % x if isinstance(x, float) else str(x))

    modelos = list(dict.fromkeys(r["modelo"] for r in rs))
    for modelo in modelos:
        g = [r for r in rs if r["modelo"] == modelo]
        rel = [r["relevantes"] for r in g if r["relevantes"] is not None]
        hit = sum(1 for x in rel if x[1] > 0 and x[0] / x[1] >= 0.5)
        offt = [r for r in g if r["relevantes"] is None]
        lines.append("| %s | %d | %d | %d | %d | %s | %s | %s / %s | %s | %s | %d/%d con ≥50%% relevantes | %d/%d |" % (
            modelo, len(g), sum(1 for r in g if r["http"] != 200), sum(1 for r in g if r["http"] == 429),
            sum(1 for r in g if r["reintento_sin_esquema"]), f(med([r["t_primer_fragmento"] for r in g])),
            f(med([r["t_primera_letra"] for r in g])), f(med([r["t_total"] for r in g])),
            f(max([r["t_total"] for r in g] or [None])), f(med([r["tokens_prompt"] for r in g])),
            f(med([r["tokens_cache"] for r in g])), hit, len(rel),
            sum(1 for r in offt if not r["productos"]), len(offt)))
    lines += ["", "## Detalle", ""]
    for r in rs:
        lines.append("### %s t%d — %s — HTTP %s, %.1f s" % (r["caso"], r["turno"], r["modelo"], r["http"], r["t_total"]))
        if r.get("candidatos") is not None:
            lines.append("- candidatos: %d (relleno barato: %d, cubren lo pedido: %s) — primeros: %s" % (
                r["candidatos"], r["relleno_barato"], r["candidatos_cubren"], "; ".join(r["primeros_candidatos"])))
        lines.append("- respuesta: %s" % r["respuesta"].replace("\n", " "))
        lines.append("- productos (%s relevantes): %s" % (r["relevantes"], "; ".join(r["productos"]) or "ninguno"))
        if r["error"]:
            lines.append("- error: %s" % r["error"])
        lines.append("")
    open(os.path.join(SALIDA, "report.md"), "w", encoding="utf-8").write("\n".join(lines))
    print("\n".join(lines[:6 + len(modelos)]))


if __name__ == "__main__":
    main()
