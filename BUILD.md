# Building MH4U-Project Zax

How the APK of a version is made from this repository. English first, Spanish below.

The game is never part of a build: no ROM, no update, no recompiled library, no saves. Neither is the signing key.

## What you need

| For | Tool |
|---|---|
| The engine (`libmain.so` and its companions) | Windows, CMake (the one that comes with Visual Studio), Android NDK r29 (29.0.14206865) or r27c |
| The app's code (DEX) | JDK 17, `android.jar` of platform 35, `d8.jar` of build-tools 36.0.0 |
| Putting the APK together and signing it | Python 3, `apksigner.jar` of build-tools 36.0.0, your own keystore |

## Steps

1. **Engine.** Put `herramientas-pc/COMPILAR-MOTOR-0475.bat` next to `Project-ZAX-port/` and run it there (it works
   from its own folder). It builds `Project-ZAX-port/motor` for arm64 and leaves in `build\motor`: `libmain.so`,
   `libzaxpy.so`, `libzaxzig.so`, the four hook libraries and `librerias.txt` with their SHA-256.
2. **App code.** `app-android/estuche/armar_dex.sh <output folder>` compiles `app-android/estuche/src`
   (everything in `com.mh4u.projectzax`) together with SDL's Java and turns it into the DEX.
3. **APK.** `COD=<internal code> VER=<version> sh app-android/armar_apk.sh <folder with the libraries of step 1>`
   checks those libraries against `librerias.txt`, builds the manifest and the resources with the tools in
   `app-android/herramientas/`, adds the assets of `app-android/base-apk/assets`, and signs the result.
4. **Publish.** Create a release on GitHub with that `.apk` attached. The repository then writes `version.json` and
   updates the page by itself (`tools/`, `.github/workflows/version.yml`).

## Known limits

- The APK scripts work from their own folder. What lives outside the repository is given through the environment:
  `ANDROID_JAR`, `D8_JAR`, `APKSIGNER_JAR`, and for the signature `ZAX_KEYSTORE`, `ZAX_KS_PASS`, `ZAX_KEY_ALIAS`,
  `ZAX_KEY_PASS`. Checked on 6-12-2026: built from a fresh clone, the APK came out byte for byte the same as the
  published one (code 225).
- `libmain.so` is not in the repository: it is built in step 1. The other precompiled libraries are in
  `app-android/libs-precompiladas/`.

## On GitHub

The **Build** workflow (`.github/workflows/build.yml`) does steps 1 to 3 on GitHub's own machines, from this repository
alone: `tools/build_engine.sh` builds the engine on Linux with NDK r29 (the Linux twin of `COMPILAR-MOTOR-0475.bat`),
then the APK scripts run. It starts on every push to `dev` that touches the code, or by hand from the Actions tab, and
leaves the APK as an artifact of the run. First run, 6-12-2026: engine in 11 minutes, APK with every check passed.

- With the signing key in the repository's secrets (`ZAX_KEYSTORE_BASE64`, `ZAX_KEYSTORE_PASSWORD`, `ZAX_KEY_ALIAS`,
  `ZAX_KEY_PASSWORD`) the APK carries the real signature. Without them it is signed with a throwaway key, only to prove
  that it builds: that APK cannot be installed over the published app.
- The engine built on GitHub is not byte for byte the PC's (another machine builds it); it has not been tried on a phone.

---

# Cómo se arma MH4U-Project Zax

Cómo sale el APK de una versión a partir de este repositorio.

El juego nunca entra en una compilación: ni ROM, ni update, ni biblioteca recompilada, ni partidas. Tampoco la llave de
firma.

## Qué hace falta

| Para | Herramienta |
|---|---|
| El motor (`libmain.so` y sus compañeras) | Windows, CMake (el que viene con Visual Studio), Android NDK r29 (29.0.14206865) o r27c |
| El código de la app (DEX) | JDK 17, `android.jar` de la plataforma 35, `d8.jar` de build-tools 36.0.0 |
| Armar el APK y firmarlo | Python 3, `apksigner.jar` de build-tools 36.0.0, tu propia llave |

## Pasos

1. **Motor.** Pon `herramientas-pc/COMPILAR-MOTOR-0475.bat` junto a `Project-ZAX-port/` y ejecútalo ahí (trabaja
   desde su propia carpeta). Compila `Project-ZAX-port/motor` para arm64 y deja en `build\motor`: `libmain.so`,
   `libzaxpy.so`, `libzaxzig.so`, las cuatro bibliotecas de ganchos y `librerias.txt` con sus SHA-256.
2. **Código de la app.** `app-android/estuche/armar_dex.sh <carpeta de salida>` compila `app-android/estuche/src`
   (todo en `com.mh4u.projectzax`) junto con el Java de SDL y lo convierte en el DEX.
3. **APK.** `COD=<código interno> VER=<versión> sh app-android/armar_apk.sh <carpeta con las bibliotecas del paso 1>`
   comprueba esas bibliotecas con `librerias.txt`, hace el manifiesto y los recursos con las herramientas de
   `app-android/herramientas/`, añade los assets de `app-android/base-apk/assets` y firma el resultado.
4. **Publicar.** Crea una release en GitHub con ese `.apk` adjunto. El repositorio escribe solo `version.json` y
   actualiza la página (`tools/`, `.github/workflows/version.yml`).

## Límites conocidos

- Los guiones del APK trabajan desde su propia carpeta. Lo que vive fuera del repositorio se da por el entorno:
  `ANDROID_JAR`, `D8_JAR`, `APKSIGNER_JAR`, y para la firma `ZAX_KEYSTORE`, `ZAX_KS_PASS`, `ZAX_KEY_ALIAS`,
  `ZAX_KEY_PASS`. Comprobado el 6-12-2026: armado desde un clon nuevo, el APK salió byte a byte igual al publicado
  (código 225).
- `libmain.so` no está en el repositorio: sale del paso 1. Las demás bibliotecas precompiladas están en
  `app-android/libs-precompiladas/`.

## En GitHub

El flujo **Build** (`.github/workflows/build.yml`) hace los pasos 1 a 3 en las máquinas de GitHub, solo con este
repositorio: `tools/build_engine.sh` compila el motor en Linux con el NDK r29 (el gemelo en Linux de
`COMPILAR-MOTOR-0475.bat`) y después corren los guiones del APK. Arranca con cada cambio de código que llega a `dev`, o
a mano desde la pestaña Actions, y deja el APK como artefacto de la ejecución. Primera vez, 6-12-2026: motor en 11
minutos, APK con todas las comprobaciones pasadas.

- Con la llave de firma en los secretos del repositorio (`ZAX_KEYSTORE_BASE64`, `ZAX_KEYSTORE_PASSWORD`,
  `ZAX_KEY_ALIAS`, `ZAX_KEY_PASSWORD`) el APK lleva la firma de verdad. Sin ellos se firma con una llave de usar y
  tirar, solo para demostrar que compila: ese APK no se puede instalar encima de la app publicada.
- El motor compilado en GitHub no es byte a byte el de la PC (lo compila otra máquina); no se ha probado en un teléfono.
