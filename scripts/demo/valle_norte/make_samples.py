#!/usr/bin/env python3
"""Draws the FICTITIOUS sample documents of the Grupo Valle Norte demo (docs/demo/valle-norte-samples/).

Needs Pillow, which the repository does not depend on: run it from a throwaway virtualenv
(`python3 -m venv /tmp/vn && /tmp/vn/bin/pip install pillow && /tmp/vn/bin/python scripts/demo/valle_norte/make_samples.py`).
The PNGs are committed, so nobody needs to run this to give the demo; it is here so they can be redrawn.

Every image says FICTICIO in its own content. Nothing here is a real company, person, RUC or plate:
the RUCs are 2099900xxxx (valid check digit, unassigned prefix), the plates VNx-xxx, the phones +51 900 ...

The numbers of the invoice are the ones the TMS estimates for the two trips it bills (VNV-H002-1 and
VNV-H008-1, Carga Express del Norte, Lima Norte; rate card CEN-PEN: S/ 150 + S/ 2.00/km + S/ 15 per extra
stop + 8 % fuel). Every line matches the estimate except the fuel surcharge, billed at 15 %: registered
with «Leer con IA» and matched, the invoice ends in DISCREPANCY on FUEL_SURCHARGE (the scene of the demo).
"""
import pathlib
from PIL import Image, ImageDraw, ImageFont

OUT = pathlib.Path(__file__).resolve().parents[3] / "docs" / "demo" / "valle-norte-samples"
FONTS = pathlib.Path("/System/Library/Fonts/Supplemental")


def font(size, bold=False):
    for name in (("Arial Bold.ttf" if bold else "Arial.ttf"), "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"):
        for base in (FONTS, pathlib.Path("/usr/share/fonts/truetype/dejavu")):
            if (base / name).exists():
                return ImageFont.truetype(str(base / name), size)
    return ImageFont.load_default()


def txt(d, xy, text, **kwargs):
    """Text in near-black unless a colour is given (Pillow's default ink on RGB is white)."""
    kwargs.setdefault("fill", (20, 20, 20))
    d.text(xy, text, **kwargs)


def watermark(img, text="FICTICIO - DEMO"):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    f = font(110, True)
    d.text((img.width // 2, img.height // 2), text, font=f, fill=(200, 30, 30, 45), anchor="mm")
    layer = layer.rotate(28, center=(img.width // 2, img.height // 2))
    return Image.alpha_composite(img.convert("RGBA"), layer).convert("RGB")


def box(d, xy, width=2, fill=None):
    d.rectangle(xy, outline=(30, 30, 30), width=width, fill=fill)


def money(v):
    return f"{v:,.2f}"


def invoice():
    img = Image.new("RGB", (1240, 1754), "white")
    d = ImageDraw.Draw(img)
    # Issuer
    txt(d, (70, 70), "CARGA EXPRESS DEL NORTE", font=font(38, True), fill=(20, 40, 90))
    txt(d, (70, 120), "Transporte de carga por carretera - Lima y Callao", font=font(22))
    txt(d, (70, 152), "Av. Ficticia 123, Independencia, Lima (dirección ficticia)", font=font(20))
    txt(d, (70, 180), "Tel. +51 900 100 013 · trafico@cargaexpressnorte.example", font=font(20))
    # RUC box
    box(d, (800, 60, 1170, 230), 3)
    txt(d, (985, 95), "R.U.C. N° 20999000402", font=font(26, True), anchor="mm")
    d.rectangle((802, 120, 1168, 170), fill=(20, 40, 90))
    txt(d, (985, 145), "FACTURA ELECTRÓNICA", font=font(26, True), fill="white", anchor="mm")
    txt(d, (985, 200), "F001-000123", font=font(32, True), anchor="mm")
    # Customer
    box(d, (70, 260, 1170, 400), 1)
    rows = [("Señor(es):", "GRUPO VALLE NORTE (prospecto ficticio)"), ("R.U.C.:", "20999000101"),
            ("Dirección:", "Antigua Panamericana Sur km 33,5, Lurín (ficticia)"),
            ("Fecha de emisión:", "30/11/2026"), ("Moneda:", "SOLES (PEN)   ·   Forma de pago: Crédito 15 días")]
    for i, (k, v) in enumerate(rows):
        txt(d, (90, 272 + i * 25), k, font=font(20, True))
        txt(d, (300, 272 + i * 25), v, font=font(20))
    # Lines
    y = 430
    header = ["Cant.", "Unid.", "Descripción", "P. unit.", "Importe"]
    xs = [80, 170, 260, 900, 1050]
    d.rectangle((70, y, 1170, y + 40), fill=(225, 230, 240))
    for x, h in zip(xs, header):
        txt(d, (x, y + 9), h, font=font(20, True))
    lines = [
        (1, "SERV", "Flete base - viaje VNV-H002-1 (Lima Norte)", 150.00, 150.00),
        (20.475, "KM", "Recorrido - viaje VNV-H002-1", 2.00, 40.95),
        (3, "UND", "Paradas de reparto adicionales - viaje VNV-H002-1", 15.00, 45.00),
        (1, "SERV", "Recargo por combustible 15 % - viaje VNV-H002-1", 35.39, 35.39),
        (1, "SERV", "Flete base - viaje VNV-H008-1 (Lima Norte)", 150.00, 150.00),
        (31.529, "KM", "Recorrido - viaje VNV-H008-1", 2.00, 63.06),
        (3, "UND", "Paradas de reparto adicionales - viaje VNV-H008-1", 15.00, 45.00),
        (1, "SERV", "Recargo por combustible 15 % - viaje VNV-H008-1", 38.71, 38.71),
    ]
    y += 50
    for qty, unit, desc, price, amount in lines:
        txt(d, (xs[0], y), f"{qty:g}", font=font(20))
        txt(d, (xs[1], y), unit, font=font(20))
        txt(d, (xs[2], y), desc, font=font(20))
        txt(d, (xs[3] + 110, y), money(price), font=font(20), anchor="ra")
        txt(d, (xs[4] + 110, y), money(amount), font=font(20), anchor="ra")
        y += 38
        d.line((70, y - 6, 1170, y - 6), fill=(220, 220, 220))
    subtotal = round(sum(line[4] for line in lines), 2)
    igv = round(subtotal * 0.18, 2)
    total = round(subtotal + igv, 2)
    detraction = round(total * 0.04, 2)
    y += 20
    for label, value, bold in (("Op. gravada", subtotal, False), ("IGV 18 %", igv, False), ("IMPORTE TOTAL S/", total, True)):
        txt(d, (860, y), label, font=font(22, bold))
        txt(d, (1160, y), money(value), font=font(22, bold), anchor="ra")
        y += 34
    txt(d, (80, y - 90), "SON: SEISCIENTOS SETENTA CON 37/100 SOLES", font=font(20, True))
    y += 30
    box(d, (70, y, 1170, y + 150), 2, fill=(255, 248, 225))
    txt(d, (90, y + 15), "OPERACIÓN SUJETA AL SISTEMA DE PAGO DE OBLIGACIONES TRIBUTARIAS (SPOT)", font=font(21, True))
    txt(d, (90, y + 50), f"Detracción 4 % (código 027 - servicio de transporte de carga): S/ {money(detraction)}", font=font(20))
    txt(d, (90, y + 80), "Cta. de detracciones Banco de la Nación N° 00-000-000000 (FICTICIA)", font=font(20))
    txt(d, (90, y + 110), f"Neto a pagar al proveedor: S/ {money(round(total - detraction, 2))}", font=font(20, True))
    y += 190
    txt(d, (70, y), "Representación impresa de la factura electrónica. Consulte en www.sunat.gob.pe (NO: documento ficticio).",
           font=font(18))
    txt(d, (70, y + 30), "DOCUMENTO FICTICIO PARA LA DEMO DE TMS BY EBIM. No tiene validez tributaria.", font=font(20, True),
           fill=(180, 20, 20))
    img = watermark(img)
    img.save(OUT / "factura-F001-000123.png", optimize=True)
    return subtotal, igv, total, detraction


def remission_guide():
    img = Image.new("RGB", (1240, 1754), "white")
    d = ImageDraw.Draw(img)
    txt(d, (70, 70), "GRUPO VALLE NORTE", font=font(38, True), fill=(11, 110, 79))
    txt(d, (70, 120), "Distribución de consumo masivo (empresa ficticia)", font=font(22))
    txt(d, (70, 152), "CD Callao: Av. Néstor Gambetta 5200, Callao (dirección ficticia)", font=font(20))
    box(d, (780, 60, 1170, 230), 3)
    txt(d, (975, 95), "R.U.C. N° 20999000101", font=font(26, True), anchor="mm")
    d.rectangle((782, 120, 1168, 175), fill=(11, 110, 79))
    txt(d, (975, 135), "GUÍA DE REMISIÓN", font=font(22, True), fill="white", anchor="mm")
    txt(d, (975, 160), "ELECTRÓNICA - REMITENTE", font=font(22, True), fill="white", anchor="mm")
    txt(d, (975, 205), "T001-00004587", font=font(32, True), anchor="mm")
    sections = [
        ("Fecha de emisión", "01/12/2026"), ("Fecha de inicio de traslado", "01/12/2026"),
        ("Motivo de traslado", "01 - Venta"), ("Modalidad de transporte", "01 - Transporte público"),
        ("Punto de partida", "Av. Néstor Gambetta 5200, Callao - CD Callao"),
        ("Punto de llegada", "Av. Túpac Amaru (dirección ficticia), Carabayllo, Lima"),
        ("Destinatario", "SUPERMERCADOS EL PROGRESO (cliente ficticio) - RUC 20999000500"),
        ("Transportista", "CARGA EXPRESS DEL NORTE - RUC 20999000402"),
        ("Vehículo (placa)", "VN3-309"),
        ("Conductor", "Henry Torres Demo - DNI 49990301 - Licencia Q49990301"),
        ("Pedido", "Pedido del ERP PV-xxxxxxxx-NOR-13 (Lima Norte)"),
    ]
    y = 270
    for k, v in sections:
        txt(d, (80, y), k + ":", font=font(21, True))
        txt(d, (420, y), v, font=font(21), fill=(180, 20, 20) if k.startswith("Vehículo") else (20, 20, 20))
        y += 36
    box(d, (70, 262, 1170, y + 6), 1)
    y += 40
    d.rectangle((70, y, 1170, y + 40), fill=(225, 240, 232))
    for x, h in zip((80, 220, 420, 1000), ("Código", "Cantidad", "Descripción", "Peso (kg)")):
        txt(d, (x, y + 9), h, font=font(20, True))
    y += 50
    for code, qty, desc, kg in (("VN-ARZ-5K", 8, "Arroz extra 5 kg x 5 (fardo)", 202.4),
                                ("VN-LEC-400", 11, "Leche evaporada 400 g x 48 (caja)", 222.2)):
        txt(d, (80, y), code, font=font(20))
        txt(d, (220, y), f"{qty} CJ", font=font(20))
        txt(d, (420, y), desc, font=font(20))
        txt(d, (1150, y), f"{kg:.1f}", font=font(20), anchor="ra")
        y += 36
    txt(d, (80, y + 10), "Peso bruto total: 424.6 kg   ·   Bultos: 19", font=font(21, True))
    y += 80
    # The plate (VN3-309) is deliberately not the one of the trip on the road (VN3-302): the guide does not
    # say so - finding it is the job of «Verificar guía con IA» (docs/demo/VALLE_NORTE_DEMO.md).
    txt(d, (80, y), "Representación impresa de la guía de remisión electrónica remitente.", font=font(19))
    txt(d, (80, y + 32), "DOCUMENTO FICTICIO PARA LA DEMO DE TMS BY EBIM - sin validez ante SUNAT.", font=font(21, True),
        fill=(180, 20, 20))
    img = watermark(img)
    img.save(OUT / "guia-remision-T001-00004587-placa-distinta.png", optimize=True)


def signed_cargo():
    img = Image.new("RGB", (1240, 1000), (250, 250, 246))
    d = ImageDraw.Draw(img)
    txt(d, (70, 60), "CARGO DE RECEPCIÓN", font=font(40, True))
    txt(d, (70, 115), "Guía de remisión T001-00004587 · Factura relacionada F001-00078123 (ficticias)", font=font(22))
    rows = [("Cliente", "Supermercados El Progreso (cliente ficticio) - Carabayllo"),
            ("Transportista", "Carga Express del Norte - placa VN3-302"),
            ("Fecha y hora de recepción", "01/12/2026  11:42"),
            ("Recibido por", "Encargada de recepción (nombre ficticio)  ·  DNI 4999xxxx"),
            ("Observaciones", "Conforme. 19 bultos recibidos, sin daños.")]
    y = 180
    for k, v in rows:
        txt(d, (80, y), k + ":", font=font(24, True))
        txt(d, (460, y), v, font=font(24))
        y += 48
    # A signature: a hand-drawn looking polyline.
    points = [(140, 640), (180, 590), (210, 660), (250, 585), (285, 650), (320, 600), (345, 640), (390, 610),
              (420, 640), (470, 600), (520, 630), (560, 615)]
    d.line(points, fill=(20, 40, 140), width=5, joint="curve")
    d.line((120, 680, 600, 680), fill=(60, 60, 60), width=2)
    txt(d, (360, 700), "Firma del cliente", font=font(22), anchor="ma")
    # A stamp.
    d.ellipse((760, 520, 1100, 800), outline=(170, 30, 30), width=6)
    txt(d, (930, 610), "RECIBIDO", font=font(44, True), fill=(170, 30, 30), anchor="mm")
    txt(d, (930, 670), "01 DIC 2026", font=font(28, True), fill=(170, 30, 30), anchor="mm")
    txt(d, (930, 720), "FICTICIO", font=font(24, True), fill=(170, 30, 30), anchor="mm")
    txt(d, (70, 900), "DOCUMENTO FICTICIO PARA LA DEMO DE TMS BY EBIM.", font=font(22, True), fill=(180, 20, 20))
    img = watermark(img, "FICTICIO")
    img.save(OUT / "cargo-firmado-T001-00004587.png", optimize=True)


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    print("factura F001-000123: subtotal, IGV, total, detracción =", invoice())
    remission_guide()
    signed_cargo()
    print("listo:", sorted(p.name for p in OUT.glob("*.png")))
