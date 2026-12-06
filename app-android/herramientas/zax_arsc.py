#!/usr/bin/env python3
"""MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): el resources.arsc del APK, escrito por nosotros.

La app casi no usa recursos de Android (su interfaz es la página web del lanzador y las vistas de Java): solo su icono
y su nombre, que el manifiesto pide por número (@0x7f010000 el icono, @0x7f020000 el nombre). Esta tabla los da:

    python3 zax_arsc.py <salida> [paquete] [nombre de la app]

    0x7f010000  drawable/zax_app  -> res/drawable/zax_app.png
    0x7f020000  string/app_name   -> el nombre de la app
"""
import struct
import sys

PAQUETE_ID = 0x7F


def cadenas(lista, utf8):
    """Un ResStringPool: en UTF-8 (sus largos en caracteres y en bytes) o en UTF-16."""
    datos, posiciones = b"", []
    for s in lista:
        posiciones.append(len(datos))
        if utf8:
            u = s.encode("utf-8")
            largo = lambda n: bytes([n]) if n < 0x80 else bytes([0x80 | (n >> 8), n & 0xFF])
            datos += largo(len(s)) + largo(len(u)) + u + b"\0"
        else:
            u = s.encode("utf-16le")
            n = len(u) // 2
            datos += (struct.pack("<H", n) if n < 0x8000 else struct.pack("<HH", 0x8000 | (n >> 16), n & 0xFFFF)) + u + b"\0\0"
    while len(datos) % 4:
        datos += b"\0"
    cabecera = 28 + 4 * len(lista)
    return (struct.pack("<HHIIIIII", 0x0001, 28, cabecera + len(datos), len(lista), 0, 0x100 if utf8 else 0, cabecera, 0)
            + b"".join(struct.pack("<I", p) for p in posiciones) + datos)


def tabla(paquete, nombre_app):
    # (tipo, nombre, valor): los valores de texto y las rutas de archivo van en las cadenas globales
    entradas = [("drawable", "zax_app", "res/drawable/zax_app.png"), ("string", "app_name", nombre_app)]
    tipos = []
    for t, _, _ in entradas:
        if t not in tipos:
            tipos.append(t)
    globales = [v for t, _, v in entradas if t == "string"] + [v for t, _, v in entradas if t != "string"]  # (textos, y luego rutas)
    claves = [n for _, n, _ in entradas]
    trozos = b""
    for numero, t in enumerate(tipos, 1):
        de_este = [(i, n) for i, (tt, n, _) in enumerate(entradas) if tt == t]
        # ResTable_typeSpec: el tipo, cuántas entradas, y lo que cambia cada una con la configuración (nada)
        trozos += struct.pack("<HHIBBHI", 0x0202, 16, 16 + 4 * len(de_este), numero, 0, 1, len(de_este)) + b"\0" * 4 * len(de_este)
        # ResTable_type con la configuración por defecto (64 bytes, todo cero salvo su tamaño)
        inicio = 84 + 4 * len(de_este)
        cuerpo = b"".join(struct.pack("<I", 16 * k) for k in range(len(de_este)))
        for i, n in de_este:
            # ResTable_entry (8 bytes: tamaño, banderas, clave) y su Res_value: una cadena (0x03) de las globales
            cuerpo += struct.pack("<HHI", 8, 0, claves.index(n)) + struct.pack("<HBBI", 8, 0, 0x03, globales.index(entradas[i][2]))
        configuracion = struct.pack("<I", 64) + b"\0" * 60
        trozos += struct.pack("<HHIBBHII", 0x0201, 84, 84 + len(cuerpo), numero, 0, 0, len(de_este), inicio) + configuracion + cuerpo
    nombre = paquete.encode("utf-16le")[:254].ljust(256, b"\0")
    de_tipos, de_claves = cadenas(tipos, False), cadenas(claves, True)
    cab = 288
    paquete_bytes = (struct.pack("<HHII", 0x0200, cab, cab + len(de_tipos) + len(de_claves) + len(trozos), PAQUETE_ID) + nombre
                     + struct.pack("<IIIII", cab, 0, cab + len(de_tipos), 0, 0) + de_tipos + de_claves + trozos)
    valores = cadenas(globales, True)
    return struct.pack("<HHII", 0x0002, 12, 12 + len(valores) + len(paquete_bytes), 1) + valores + paquete_bytes


if __name__ == "__main__":
    salida = sys.argv[1]
    paquete = sys.argv[2] if len(sys.argv) > 2 else "com.motorzax.mh4u"
    nombre_app = sys.argv[3] if len(sys.argv) > 3 else "MH4U-Project Zax"
    open(salida, "wb").write(tabla(paquete, nombre_app))
