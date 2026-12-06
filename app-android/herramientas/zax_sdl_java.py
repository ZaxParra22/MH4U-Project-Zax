#!/usr/bin/env python3
"""MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): el Java de SDL del APK = el de SDL 3.4.20 tal cual
(release-3.4.20, f00dc919c, licencia zlib; hasta la 0.4.75 y la primera 0.5.0, 3.4.18) con dos cambios nuestros para mandos,
en SDLControllerManager.java:

  1. Un mando que Android ve como teclado (algunos mandos Bluetooth baratos solo dicen SOURCE_KEYBOARD) pero que tiene
     los botones A y B de un mando: se lee como mando (isDeviceSDLJoystick), y sus teclas van a SDL como las de un mando.
  2. Un mando (SOURCE_GAMEPAD) que no dice tener ninguno de A, B, X, Y (InputDevice.hasKeys; pasa con mandos que se hacen
     pasar por otra marca) se añade con los cuatro: sin ellos SDL no le hace mapa de mando y el juego no lo lee.

    python3 zax_sdl_java.py <java de SDL 3.4.20 (org/libsdl/app)> <salida (raíz del java: org/libsdl/app debajo)>
"""
import os
import shutil
import sys

CAMBIOS = [
    # 1) teclados con botones de mando
    ("""        return ((sources & InputDevice.SOURCE_CLASS_JOYSTICK) != 0 ||
                ((sources & InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD) ||
                ((sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD)
        );
    }
""",
     """        return ((sources & InputDevice.SOURCE_CLASS_JOYSTICK) != 0 ||
                ((sources & InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD) ||
                ((sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD) ||
                zaxTecladoMando(device)
        );
    }

    // MH4U-Project Zax: un «teclado» de verdad físico (no virtual; de Android 10 en adelante, conectado por fuera) que
    // tiene los botones A y B de un mando es un mando que Android no reconoce como tal. Se pregunta una vez por aparato.
    private static final android.util.SparseBooleanArray sZaxTecladosMando = new android.util.SparseBooleanArray();

    static boolean zaxTecladoMando(InputDevice device) {
        synchronized (sZaxTecladosMando) {
            int i = sZaxTecladosMando.indexOfKey(device.getId());
            if (i >= 0) return sZaxTecladosMando.valueAt(i);
            boolean mando = false;
            boolean deFuera = Build.VERSION.SDK_INT < 29 /* Android 10 (Q) */ || device.isExternal();
            if ((device.getSources() & InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD && !device.isVirtual() && deFuera) {
                boolean[] tiene = device.hasKeys(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B);
                mando = tiene.length == 2 && tiene[0] && tiene[1];
            }
            sZaxTecladosMando.put(device.getId(), mando);
            if (mando) Log.i(TAG, "MH4U-Zax: " + device.getName() + ": un teclado con botones de mando, leído como mando");
            return mando;
        }
    }
"""),
    # 2) los botones A, B, X, Y que el mando no dice tener
    ("""        boolean[] has_keys = joystickDevice.hasKeys(keys);
        for (int i = 0; i < keys.length; ++i) {
            if (has_keys[i]) {
                button_mask |= masks[i];
            }
        }
        return button_mask;
    }
""",
     """        boolean[] has_keys = joystickDevice.hasKeys(keys);
        for (int i = 0; i < keys.length; ++i) {
            if (has_keys[i]) {
                button_mask |= masks[i];
            }
        }
        // MH4U-Project Zax: un mando que no dice tener ninguno de A, B, X, Y los tiene igual (manda sus teclas): con
        // ellos SDL le hace su mapa de mando
        boolean mando = (joystickDevice.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || SDLControllerManager.zaxTecladoMando(joystickDevice);
        if (mando && (button_mask & 0xF) == 0) {
            button_mask |= 0xF;
            Log.i("SDLControllerManager", "MH4U-Zax: " + joystickDevice.getName() + " no dice tener A, B, X, Y: se añaden");
        }
        return button_mask;
    }
"""),
]


def main():
    origen, salida = sys.argv[1:3]
    destino = os.path.join(salida, "org", "libsdl", "app")
    if os.path.isdir(destino):
        shutil.rmtree(destino)
    os.makedirs(destino)
    for n in sorted(os.listdir(origen)):
        if n.endswith(".java"):
            shutil.copyfile(os.path.join(origen, n), os.path.join(destino, n))
    # (0.5.0) el Java y el libSDL3.so tienen que ser de la misma versión: SDLActivity no arranca si no coinciden
    actividad = open(os.path.join(destino, "SDLActivity.java"), encoding="utf-8").read()
    for parte, valor in (("MAJOR", 3), ("MINOR", 4), ("MICRO", 20)):
        if "SDL_%s_VERSION = %d;" % (parte, valor) not in actividad:
            raise SystemExit("el Java de SDL no es el de la 3.4.20 (SDL_%s_VERSION)" % parte)
    ruta = os.path.join(destino, "SDLControllerManager.java")
    texto = open(ruta, encoding="utf-8").read()
    for antes, despues in CAMBIOS:
        if texto.count(antes) != 1:
            raise SystemExit("el Java de SDL no es el que se espera (un cambio no encuentra su sitio)")
        texto = texto.replace(antes, despues)
    open(ruta, "w", encoding="utf-8").write(texto)
    print(len(os.listdir(destino)), "archivos de SDL en", destino, "con", len(CAMBIOS), "cambios nuestros")


if __name__ == "__main__":
    main()
