# Quién escribió cada línea del Motor Zax

Cuenta, línea por línea, qué es de CompaLarios18 (MH4UltimateDC), qué de khorne-hub (4u-native 1.0.2) y qué del Motor
Zax, y busca copias de khorne-hub en los archivos propios. El gráfico de `docs/khorne-vs-zax-*.png` sale de aquí.

- Una línea es de quien la escribió primero: lo que sigue igual a 4u-native 1.0.2 es de khorne-hub, salvo lo que
  MH4UltimateDC haya tenido alguna vez en ese archivo (toda su historia, todas sus ramas): eso es de CompaLarios18.
- Copia: tres líneas seguidas de código de verdad iguales a las de khorne-hub (importaciones, includes, llaves solas o
  un `return` solo no cuentan). En los archivos propios debe dar 0.
- Solo código (C/C++, Java, Python, shaders); sin `third_party` ni el Java de SDL.

## Uso

```sh
git clone --mirror https://github.com/CompaLarios18/MH4UltimateDC mh4udc.git
git -C mh4udc.git worktree add ../base 4eba137db0      # la rama native el 3-nov (la que tomó khorne-hub)
git -C mh4udc.git worktree add ../tip 4115c4ec47       # la rama native el 6-nov (la más nueva)
python3 -I cl_history.py mh4udc.git historia.pkl
python3 -I zax_autoria.py ../upstream/4u-native-1.0.2.zip motor base tip gestor autoria.json historia.pkl
python3 -I copias.py ../upstream/4u-native-1.0.2.zip motor gestor app_native/zax_pace_watch.c   # dónde se parece
```

## La app de hoy (`zax_app_hoy.py`, 0.4.74)

Lo mismo, solo con lo que va en el APK: el C/C++ de `libmain.so` (los fuentes del objetivo `main` y lo que incluyen,
como `zax_origen.py --apk`) más los lanzadores, y el Java de la app. No necesita la historia de MH4UltimateDC.

```sh
python3 -I motor/scripts/autoria/zax_app_hoy.py ../upstream/4u-native-1.0.2.zip motor/app_native ../apk/estuche/src/com/mh4u/projectzax docs/app-hoy.json
```
