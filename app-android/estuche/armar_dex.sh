#!/bin/sh
# MH4U-Project Zax (0.4.74: «quiero mi base apk»): el classes.dex del APK, solo de fuentes nuestras y del Java de SDL
# 3.4.20 con nuestros dos cambios (herramientas/zax_sdl_java.py).  Uso: armar_dex.sh <salida>
set -e
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
# (0.0.1 · repositorio) lo de fuera se da por el entorno: ANDROID_JAR, D8_JAR y, si no es el de ../sdl3-java, SDL_JAVA
E=$(cd "$(dirname "$0")" && pwd); O="$1"; A=${ANDROID_JAR:?falta ANDROID_JAR (platforms/android-35/android.jar)}
D8=${D8_JAR:?falta D8_JAR (build-tools/36.0.0/lib/d8.jar)}
[ -n "$O" ] || { echo "uso: armar_dex.sh <salida>"; exit 1; }
# (0.5.0) el de la versión oficial SDL3-3.4.20.tar.gz (la misma que compila COMPILAR-MOTOR.bat en la PC)
# (el mismo Java, con su licencia, viaja en ../sdl3-java)
SDL=${SDL_JAVA:-$E/../sdl3-java/org/libsdl/app}
python3 "$E/../herramientas/zax_sdl_java.py" "$SDL" "$E/src" >/dev/null
rm -rf "$O"; mkdir -p "$O/classes" "$O/dex"
find "$E/src" -name "*.java" | LC_ALL=C sort | sed 's/.*/"&"/' > "$O/fuentes.txt"
if ! javac --release 17 -XDstringConcat=inline -encoding UTF-8 -Xlint:-options -cp "$A" -d "$O/classes" @"$O/fuentes.txt" > "$O/javac.log" 2>&1; then
    cat "$O/javac.log"; echo "javac falló: no se empaqueta nada"; exit 1
fi
grep -v "^Note:" "$O/javac.log" || true
(cd "$O/classes" && python3 - <<'PY'
import zipfile, os
with zipfile.ZipFile('../classes.jar', 'w') as jar:
    for raiz, _, nombres in sorted(os.walk('.')):
        for n in sorted(nombres):
            if n.endswith('.class'):
                p = os.path.join(raiz, n); jar.write(p, os.path.relpath(p, '.').replace(os.sep, '/'))
PY
)
java -cp "$D8" com.android.tools.r8.D8 --min-api 28 --lib "$A" --output "$O/dex" "$O/classes.jar"
ls -la "$O/dex"
