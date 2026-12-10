<p align="center"><img src="media/portada.png" alt="MH4U-Project Zax 0.0.7 · Motor Zax 0.1.0" width="100%"></p>

<p align="center"><b>Unofficial fan-made version. Distributed only through GitHub.</b></p>

## // Platforms

<p align="center">
<a href="#android"><img src="media/android.png" alt="Android: available, 0.0.7" width="32%"></a>
<a href="#pc"><img src="media/pc.png" alt="PC: coming soon" width="32%"></a>
<a href="#switch"><img src="media/switch.png" alt="Switch: coming soon" width="32%"></a>
</p>

<a id="android"></a>

## // Android

**Available · 0.0.7** · Android 9 or later · 64-bit (arm64)

**[Download MH4U-Project-Zax-0.0.7.apk](https://github.com/ZaxParra22/MH4U-Project-Zax/releases/latest)**

**What's new in 0.0.7:** <!--notes-en-->First person and free camera in town (Add-ons); in the game's menus a tap is a tap and the green arrows, the Guildmarm's too, turn the page as the cross does, and L/R switch the quest info by touch; Arena and Smithy by touch; radial menu without infinite consumables and with a notice for the items taken from the item box; drinking on the move only on the run; Leave and Restart in the menu, which ask whether you saved, and a notice to restart after restoring a save or changing textures; Donate (Ko-fi); new factory layout.<!--/notes-en-->

> **🧭 Meet Zax, the guide.** In the port's menu (the gear), tap **Settings assistant** and choose what you want to do:
> Zax appears in a balloon beside the right spot and walks you through it step by step, in real time, in English or
> Spanish. **Every option of the menu, explained one by one: [TUTORIAL.md](TUTORIAL.md#english).**

The official version is downloaded only from this repository, under **Releases**. Any other page, link or profile using this name is an impersonation.

### Setup

The app does not include the game. You use your own copy of Monster Hunter 4 Ultimate, dumped from your own console and decrypted.

**What you need**

| File | What it is |
|---|---|
| Game: `.cci`, `.3ds` or `.cia` | Your copy of the game: USA or Europe. |
| Update: `.cia` | Its update: **1.3.0** for USA, **1.1.0** for Europe. Same region as the game. |
| `libmh4u_code_projectzax.so` | The game's code, made from your copy for this port. |
| `libmh4u_code_projectzax.id` | The identity of that library. It always goes together with its `.so`. |

The last two are not downloaded anywhere: the app makes them from your game («Recompile»). Keep them: with them, next time the game is ready in a moment.

**Steps**

1. Put the game and its update in the same folder on the phone.
2. Open MH4U-Project Zax. In **Game files**, tap **＋ Add folder** and allow that folder.
3. The app recognizes the files of the folder and puts each one in its place, under **Selection**. If one is missing there, tap it and press **Add file**.
4. The first time: press **Recompile**. The first recompilation downloads Python and Zig (about 101 MB) and takes a while. When it ends, `libmh4u_code_projectzax.so` and `libmh4u_code_projectzax.id` are left in that same folder, beside the game.
5. If you already have those two files (from an earlier recompilation made with this same version): leave the four in the same folder and press **Use the prepared game**.
6. Press **Play**.

**If something does not match**

- «The game and the update are from different regions»: both must be USA, or both Europe.
- A `.so` and an `.id` made with another version of the app are not accepted: recompile with this one.
- The `.so` and the `.id` are a pair: do not mix the ones of different recompilations.

<a id="pc"></a>

## // PC

**Coming soon.** The same base, on desktop.

<a id="switch"></a>

## // Switch

**Coming soon.** The port, on console too.

## // Source

The code this port is built from lives in this repository.

| Folder | What it holds |
|---|---|
| `Project-ZAX-port/` | The engine and the native app (C and C++), with their licences and credits |
| `app-android/` | The Android app: Java, the launcher's assets, the manifest and the scripts that put the APK together |
| `herramientas-pc/` | PC tools: compiling the engine and the bridge with the phone |
| `tools/` · `.github/` | What keeps this page and `version.json` up to date |

Not here, on purpose: the game, the signing key and the compiled engine library (it is built from this code and travels inside the APK).

## // Zax's own work

<p align="center"><img src="media/obra.png" alt="Own launcher, Zax the guide, port menu, controls, Live buttons, hunt bars, single screen, radial menu, network, recompilation, Motor Zax, English and Spanish" width="100%"></p>

## // Credits

**MH4U-Project Zax 0.0.7 · Motor Zax 0.1.0**

Unofficial fan-made version. Distributed only through GitHub.

### 1. Author

**Zax**, author of the project. github.com/ZaxParra22

Zax's own work:

- The app and its launcher (game files, built-in file browser, news, language, update).
- The port's menu and its whole interface.
- The controls: Zax Control and Basic control, with their macros and new buttons.
- The Live buttons of the 14 weapons.
- Rise sharpness (the port's sharpness gauge).
- The hunt bars: health and stamina (Rise style and Wilds style) and the monster's bar.
- Its own single screen and the editor to place the game's menus and HUD.
- The radial item menu.
- The network: rooms, servers, room chat and voice chat.
- Recompilation on the phone.
- Motor Zax: its own layer over the runtime, performance, shaders and graphics improvements.

### 3. What the engine runs on

- **MH4UltimateDC**, static recompiler. GPL-3.0 or later.
- **Azahar and Citra**: parts of the runtime and the open-source system archives.

### 4. Network

- **Rokk, MHGURecomp** (MIT licence): the relay server the rooms use.
- The public room list of the Azahar and Citra community.

### 5. Third-party libraries

- SDL3, Opus, Dear ImGui, Vulkan Headers, volk, VulkanMemoryAllocator, glslang, plume, fmt, ENet, inih, LodePNG, bc7enc, xxHash, CityHash, HIDAPI, libadrenotools, libsecp256k1, Zstandard, Basis Universal and FSR 1.
- Montserrat and Crimson Text fonts.
- Python and Zig, which the recompilation downloads on the phone.

The full licences of each one go below the credits, in the app.

### 6. If you modify or share this port

- Keep these credits and put «MH4U-Project Zax, by Zax (github.com/ZaxParra22)» on the first line of yours.
- A modified version must say that it is one and must not present itself as the official one.
- The official version is downloaded only from GitHub: github.com/ZaxParra22/MH4U-Project-Zax

**Protection of the name and the title**

- The name «Zax», the title «MH4U-Project Zax», «Motor Zax» and the Z emblem identify only this project and its author (github.com/ZaxParra22).
- No one may present themselves as Zax, as the author, or as the official version.
- A copy or modified version may not use this title, this emblem or this icon: it must carry another name and another icon, and say which project it comes from.
- Removing, hiding or changing these credits is not allowed.
- The only official account is github.com/ZaxParra22. Any other page, link or profile using this name is an impersonation.

### 7. Legal notice

Monster Hunter 4 Ultimate is the property of Capcom. This project is not affiliated with Capcom or Nintendo, and it does not include or distribute anything of the game: everyone uses their own copy.

### Licence list (below the credits)

Each entry is the licence text of something that goes inside the APK.

| Title shown | What it is |
| --- | --- |
| BasisUniversal.txt | Reading of the HD texture packs |
| bc7enc.txt | Texture compression |
| CityHash.txt | Hash calculation |
| CrimsonText-OFL.txt | The typeface of the damage numbers |
| DearImGui.txt | The engine's internal interface |
| ENet.txt | The rooms' network connection |
| fmt.txt | The engine's text formatting |
| Fonts.txt | The game's Montserrat font |
| FSR1.txt | AMD's FSR 1 upscaling |
| glslang.txt | Shader compiler |
| HIDAPI.txt | Controllers |
| inih.txt | Reading of the settings file |
| libadrenotools.txt | Loading of a custom GPU driver |
| libsecp256k1.txt | Cryptography |
| LodePNG.txt | PNG images |
| Opus.txt | Voice chat audio |
| plume.txt | Drawing library |
| Recompilar-herramientas.txt | Python and Zig, which the recompilation downloads |
| SDL3.txt | Window, audio and input |
| SystemArchives.txt | Open-source system archives (Azahar) |
| THIRD_PARTY_NOTICES.txt | General third-party notices |
| volk.txt | Vulkan |
| Vulkan-Headers.txt | Vulkan |
| VulkanMemoryAllocator.txt | Vulkan |
| xxHash.txt | Hash calculation |
| ZAX-ADDITIONAL-TERMS.txt | This project's additional terms (ZaxParra22) |
| Zstandard.txt | Data compression |

<details>
<summary><b>Español</b></summary>

**Versión no oficial hecha por fans. Solo se distribuye por GitHub.**

**Android** disponible (0.0.7) · **PC** próximamente · **Switch** próximamente

**Novedades de la 0.0.7:** <!--notes-es-->Primera persona y cámara libre en el pueblo (Añadidos); en los menús del juego un toque es un toque y las flechas verdes, también las de la encargada, pasan de página como la cruceta, y L/R cambian la información de la misión al tocarlas; Arena y Herrería al tacto; menú radial sin consumibles infinitos y con aviso de los objetos que salen del baúl; beber en marcha solo al correr; Salir y Reiniciar en el menú, que preguntan si guardaste, y aviso para reiniciar al restaurar partida o cambiar texturas; Donar (Ko-fi); nueva distribución de fábrica.<!--/notes-es-->

> **🧭 Conoce a Zax, la guía.** En el menú del port (el engranaje), toca **Asistente de ajustes** y elige qué quieres
> hacer: Zax aparece en un globo junto al sitio justo y te lleva paso a paso, en tiempo real, en español o en inglés.
> **Cada opción del menú, explicada una por una: [TUTORIAL.md](TUTORIAL.md#espanol).**

### Descarga

La versión oficial solo se descarga desde este repositorio, en **Releases**. Cualquier otra página, enlace o perfil que use este nombre es una suplantación.

### Puesta en marcha

La app no incluye el juego. Se usa tu propia copia de Monster Hunter 4 Ultimate, sacada de tu consola y descifrada.

**Qué necesitas**

| Archivo | Qué es |
|---|---|
| Juego: `.cci`, `.3ds` o `.cia` | Tu copia del juego: de América (USA) o de Europa. |
| Update: `.cia` | Su actualización: **1.3.0** para América, **1.1.0** para Europa. De la misma región que el juego. |
| `libmh4u_code_projectzax.so` | El código del juego, hecho a partir de tu copia para este port. |
| `libmh4u_code_projectzax.id` | La identidad de esa biblioteca. Va siempre junto a su `.so`. |

Los dos últimos no se descargan de ningún sitio: los crea la app a partir de tu juego («Recompilar»). Guárdalos: con ellos, la próxima vez el juego queda listo en un momento.

**Pasos**

1. Pon el juego y su update en una misma carpeta del teléfono.
2. Abre MH4U-Project Zax. En **Archivos del juego**, toca **＋ Añadir carpeta** y autoriza esa carpeta.
3. La app reconoce los archivos de la carpeta y pone cada uno en su lugar, en **Selección**. Si falta alguno ahí, tócalo y pulsa **Añadir archivo**.
4. La primera vez: pulsa **Recompilar**. La primera recompilación descarga Python y Zig (unos 101 MB) y tarda un rato. Al terminar, `libmh4u_code_projectzax.so` y `libmh4u_code_projectzax.id` quedan en esa misma carpeta, junto al juego.
5. Si ya tienes esos dos archivos (de una recompilación anterior hecha con esta misma versión): deja los cuatro en la misma carpeta y pulsa **Usar juego preparado**.
6. Pulsa **Jugar**.

**Si algo no coincide**

- «Juego y update son de regiones distintas»: los dos tienen que ser de América, o los dos de Europa.
- Un `.so` y un `.id` hechos con otra versión de la app no se aceptan: recompila con esta.
- El `.so` y el `.id` son pareja: no mezcles los de recompilaciones distintas.

### Código

El código con el que se arma este port está en este repositorio.

| Carpeta | Qué lleva |
|---|---|
| `Project-ZAX-port/` | El motor y la app nativa (C y C++), con sus licencias y créditos |
| `app-android/` | La app de Android: Java, los assets del lanzador, el manifiesto y los guiones que arman el APK |
| `herramientas-pc/` | Herramientas de PC: compilar el motor y el puente con el teléfono |
| `tools/` · `.github/` | Lo que mantiene al día esta página y `version.json` |

No va aquí, a propósito: el juego, la llave de firma y la biblioteca compilada del motor (sale de este código y viaja dentro del APK).

### Créditos

**MH4U-Project Zax 0.0.7 · Motor Zax 0.1.0**

Versión no oficial hecha por fans. Solo se distribuye por GitHub.

#### 1. Autor

**Zax**, autor del proyecto. github.com/ZaxParra22

Es obra propia de Zax:

- La app y su lanzador (archivos del juego, explorador integrado, novedades, idioma, actualización).
- El menú del port y toda su interfaz.
- Los controles: Zax Control y Control básico, con sus macros y botones nuevos.
- Los Botones vivos de las 14 armas.
- El Filo Rise (el medidor de filo del port).
- Las barras de caza: vida y estamina (Estilo Rise y Estilo Wilds) y la barra del monstruo.
- La pantalla única propia y el editor para colocar los menús y el HUD del juego.
- El menú radial de objetos.
- La red: salas, servidores, chat de sala y chat de voz.
- La recompilación en el teléfono.
- El Motor Zax: su capa propia sobre el runtime, el rendimiento, los shaders y las mejoras gráficas.

#### 3. Sobre qué corre el motor

- **MH4UltimateDC**,recompilador estático. GPL-3.0 o posterior.
- **Azahar y Citra**: partes del runtime y los archivos de sistema de código abierto.

#### 4. Red

- **Rokk, MHGURecomp** (licencia MIT): el servidor de enlace que usan las salas.
- La lista pública de salas de la comunidad de Azahar y Citra.

#### 5. Bibliotecas de terceros

- SDL3, Opus, Dear ImGui, Vulkan Headers, volk, VulkanMemoryAllocator, glslang, plume, fmt, ENet, inih, LodePNG, bc7enc, xxHash, CityHash, HIDAPI, libadrenotools, libsecp256k1, Zstandard, Basis Universal y FSR 1.
- Fuentes Montserrat y Crimson Text.
- Python y Zig, que la recompilación descarga en el teléfono.

Las licencias completas de cada una van debajo de los créditos, como ahora.

#### 6. Si modificas o compartes este port

- Conserva estos créditos y pon «MH4U-Project Zax, de Zax (github.com/ZaxParra22)» en la primera línea de los tuyos.
- Una versión modificada debe decir que lo es y no presentarse como la oficial.
- La versión oficial solo se descarga desde GitHub: github.com/ZaxParra22/MH4U-Project-Zax

**Protección del nombre y del título**

- El nombre «Zax», el título «MH4U-Project Zax», «Motor Zax» y el emblema Z identifican solo a este proyecto y a su autor (github.com/ZaxParra22).
- Nadie puede presentarse como Zax, ni como el autor, ni como la versión oficial.
- Una copia o versión modificada no puede usar este título, este emblema ni este icono: debe llevar otro nombre y otro icono, y decir de qué proyecto parte.
- No se permite quitar, ocultar ni cambiar estos créditos.
- La única cuenta oficial es github.com/ZaxParra22. Cualquier otra página, enlace o perfil que use este nombre es una suplantación.

#### 7. Aviso legal

Monster Hunter 4 Ultimate es propiedad de Capcom. Este proyecto no está afiliado a Capcom ni a Nintendo, y no incluye ni distribuye nada del juego: cada quien usa su propia copia.

#### Lista de licencias (debajo de los créditos)

Cada entrada es el texto de licencia de algo que va dentro del APK.

| Título que se ve | De qué es |
| --- | --- |
| BasisUniversal.txt | Lectura de los packs de texturas HD |
| bc7enc.txt | Compresión de texturas |
| CityHash.txt | Cálculo de huellas (hash) |
| CrimsonText-OFL.txt | La letra de las cifras de daño |
| DearImGui.txt | Interfaz interna del motor |
| ENet.txt | Conexión de red de las salas |
| fmt.txt | Formato de texto del motor |
| Fonts.txt | Fuente Montserrat del juego |
| FSR1.txt | Escalado FSR 1 de AMD |
| glslang.txt | Compilador de shaders |
| HIDAPI.txt | Mandos |
| inih.txt | Lectura del archivo de ajustes |
| libadrenotools.txt | Carga del driver de GPU propio |
| libsecp256k1.txt | Criptografía |
| LodePNG.txt | Imágenes PNG |
| Opus.txt | Audio del chat de voz |
| plume.txt | Biblioteca de dibujo |
| Recompilar-herramientas.txt | Python y Zig, que baja la recompilación |
| SDL3.txt | Ventana, audio y entrada |
| SystemArchives.txt | Archivos de sistema de código abierto (Azahar) |
| THIRD_PARTY_NOTICES.txt | Avisos generales de terceros |
| volk.txt | Vulkan |
| Vulkan-Headers.txt | Vulkan |
| VulkanMemoryAllocator.txt | Vulkan |
| xxHash.txt | Cálculo de huellas (hash) |
| ZAX-ADDITIONAL-TERMS.txt | Tus términos adicionales (ZaxParra22) |
| Zstandard.txt | Compresión de datos |

</details>

<!-- page: 0.0.7 · 0.1.0 -->
