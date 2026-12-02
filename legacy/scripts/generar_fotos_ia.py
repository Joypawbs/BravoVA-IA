#!/usr/bin/env python3
"""Genera fotos de estudio sin marca para el catálogo con la API de Gemini.

Una imagen por SKU: producto genérico, centrado, fondo blanco, sin logos ni texto.
La clave sale de la variable GEMINI_API_KEY (secreto de GitHub) y viaja en una
cabecera, nunca en la URL ni en el registro.

Uso: python3 scripts/generar_fotos_ia.py --salida fotos-ia [--skus BRV-001,ARC-010] [--limite 50]
"""
import argparse, base64, io, json, os, re, sys, time, urllib.request, urllib.error

from PIL import Image

CATALOGO = "bravova-ios/BravoVa/Resources/Datos/catalogo.json"
API = "https://generativelanguage.googleapis.com/v1beta"
MODELOS = ["gemini-2.5-flash-image", "gemini-2.0-flash-preview-image-generation"]

# Marcas que se quitan del nombre antes de pedir la imagen (además de la instrucción de no poner marcas)
MARCAS = r"\b(Bravo Pet|Bravo|Induveca|Aviva|Nescaf[ée]|Planeta Azul|Country Club|Coca-Cola|Rica|Malta Morena|La Famosa|" \
         r"Santo Domingo|Gerber|Nestum|Carnation|Hatuey|Guarina|Dino|Presidente|Brugal|Casillero del Diablo|Santa Helena|" \
         r"Gatorade|Lay's|Doritos|Planters|Suavitel|Downy|Fabuloso|Dove|Head & Shoulders|Colgate|Rexona|Pampers|Huggies|" \
         r"Babysec|Johnson's|Pringles|Haagen-Dazs|Bon|Ziploc|Dog Chow|Cat Chow|Pro Plan|Pedigree|Whiskas|Royal Canin|" \
         r"Excellent|Dentastix|Biscrok|Catit|NexGard|Frontline|Eco Clean|Kong|Taste of the Wild|Hill's|Science Diet|" \
         r"Diamond Naturals|Purina ONE|Purina|Eukanuba|Felix|Monge|Acana|Orijen|Nutra-Nuggets|Churu|Greenies|SmartBones|" \
         r"Sheba|Maicena|Tempranillo|Verdejo|Rueda|Navarra)\b"

PROMPT = (
    "Professional e-commerce studio product photo. Subject: a generic, UNBRANDED version of this supermarket "
    "product: \"{nombre}\" (store aisle: {pasillo}; size/presentation: {unidad}). "
    "Show exactly what the product is so a shopper recognizes it at a glance. If it is packaged, use plain "
    "packaging with no brand, no logo, no readable text and no labels. If it is fresh food, show the food itself. "
    "Single product (or one natural group, e.g. a bunch or a tray), perfectly centered, filling about 70% of a "
    "square 1:1 frame, on a pure white seamless background (#FFFFFF), soft diffused studio lighting, a very subtle "
    "soft shadow underneath, sharp focus, realistic, high detail. No people, no hands, no props, no watermark."
)


def llamar(modelo, cuerpo, clave):
    req = urllib.request.Request(f"{API}/models/{modelo}:generateContent", data=json.dumps(cuerpo).encode(),
                                 headers={"Content-Type": "application/json", "x-goog-api-key": clave})
    with urllib.request.urlopen(req, timeout=120) as r:
        return json.load(r)


def generar(producto, clave, modelo):
    nombre = re.sub(r"\s+", " ", re.sub(MARCAS, "", producto["name"], flags=re.I)).strip()
    texto = PROMPT.format(nombre=nombre, pasillo=producto["category"], unidad=producto.get("unit", ""))
    cuerpo = {"contents": [{"parts": [{"text": texto}]}],
              "generationConfig": {"responseModalities": ["TEXT", "IMAGE"]}}
    datos = llamar(modelo, cuerpo, clave)
    for cand in datos.get("candidates", []):
        for parte in cand.get("content", {}).get("parts", []):
            img = parte.get("inlineData") or parte.get("inline_data")
            if img and img.get("data"):
                return base64.b64decode(img["data"])
    raise RuntimeError("sin imagen en la respuesta: " + json.dumps(datos)[:300])


def guardar(png, ruta):
    im = Image.open(io.BytesIO(png)).convert("RGB")
    lado = min(im.size)  # recorte cuadrado centrado
    x, y = (im.width - lado) // 2, (im.height - lado) // 2
    im = im.crop((x, y, x + lado, y + lado)).resize((640, 640), Image.LANCZOS)
    im.save(ruta, "JPEG", quality=86, optimize=True, progressive=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--salida", default="fotos-ia")
    ap.add_argument("--skus", default="")
    ap.add_argument("--limite", type=int, default=0)
    a = ap.parse_args()
    clave = os.environ.get("GEMINI_API_KEY", "")
    if not clave:
        sys.exit("Falta GEMINI_API_KEY")
    cat = json.load(open(CATALOGO, encoding="utf-8"))
    productos = cat["bravoProducts"] + cat["arcaProducts"]
    if a.skus:
        quiero = set(s.strip() for s in a.skus.split(",") if s.strip())
        productos = [p for p in productos if p["sku"] in quiero]
    os.makedirs(a.salida, exist_ok=True)
    pendientes = [p for p in productos if not os.path.exists(os.path.join(a.salida, p["sku"] + ".jpg"))]
    if a.limite:
        pendientes = pendientes[: a.limite]

    # Elige el primer modelo de imagen que responda
    modelo = None
    for m in MODELOS:
        try:
            guardar(generar(pendientes[0], clave, m), os.path.join(a.salida, pendientes[0]["sku"] + ".jpg"))
            modelo = m
            print(f"MODELO {m} ok con {pendientes[0]['sku']}", flush=True)
            break
        except urllib.error.HTTPError as e:
            print(f"MODELO {m} HTTP {e.code}: {e.read().decode()[:300]}", flush=True)
        except Exception as e:  # noqa: BLE001
            print(f"MODELO {m} error: {e}", flush=True)
    if not modelo:
        sys.exit("Ningún modelo de imagen respondió")

    hechos, fallos = 1, []
    for p in pendientes[1:]:
        for intento in range(4):
            try:
                guardar(generar(p, clave, modelo), os.path.join(a.salida, p["sku"] + ".jpg"))
                hechos += 1
                print(f"OK {p['sku']} ({hechos}/{len(pendientes)})", flush=True)
                break
            except urllib.error.HTTPError as e:
                msg = e.read().decode()[:200]
                if e.code == 429 or e.code >= 500:
                    time.sleep(15 * (intento + 1))
                    continue
                fallos.append(p["sku"]); print(f"FALLA {p['sku']} HTTP {e.code}: {msg}", flush=True); break
            except Exception as e:  # noqa: BLE001
                print(f"reintento {p['sku']}: {e}", flush=True)
                time.sleep(5)
        else:
            fallos.append(p["sku"]); print(f"FALLA {p['sku']} tras 4 intentos", flush=True)
        time.sleep(2)
    print(f"FOTOS_IA hechas={hechos} fallos={len(fallos)} {','.join(fallos)}")


if __name__ == "__main__":
    main()
