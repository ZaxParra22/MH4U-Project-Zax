// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * (0.0.5c, Zax: «crea un bot que, según lo que quiera hacer el usuario, le indique y le guíe cómo hacerlo con un globo de
 * texto en tiempo real… que el bot se llame Zax… lleno de datos para cubrir cualquier ayuda, en inglés y español») Zax,
 * the port's guide. A topic is a list of steps; the steps that ask for something in the menu (open it, a section, a
 * setting, its page) are checked against the menu as it is, several times a second: done, the next comes by itself;
 * undone again (the player went elsewhere), the guide goes back to it. A step that explains waits for «Siguiente». The
 * globe stands beside what it points at, which is outlined; «Llévame» does the step for the player.
 */
final class ZaxGuia {
    private ZaxGuia() {}
    static String L(String es, String en) { return ZaxLang.english() ? en : es; }

    // ── steps ─────────────────────────────────────────────────────────────────────────────────────────────────────
    static final int MENU = 0, SECTION = 1, SETTING = 2, OPEN = 3, SAY = 4;
    static final class Step {
        final int kind; final String key, es, en, target;
        Step(int kind, String key, String es, String en, String target) { this.kind = kind; this.key = key; this.es = es; this.en = en; this.target = target; }
    }
    /** The setting `key` reached: the menu open, its section, the setting chosen. */
    private static Step[] go(String key) {
        return new Step[]{new Step(MENU, null, null, null, null), new Step(SECTION, key, null, null, null), new Step(SETTING, key, null, null, null)};
    }
    private static Step open(String key) { return new Step(OPEN, key, null, null, null); }
    private static Step say(String es, String en) { return new Step(SAY, null, es, en, null); }
    private static Step say(String es, String en, String target) { return new Step(SAY, null, es, en, target); }

    static final class Topic {
        final String id, es, en, sumEs, sumEn, words; final Step[] steps;
        Topic(String id, String es, String en, String sumEs, String sumEn, String words, Object... parts) {
            this.id = id; this.es = es; this.en = en; this.sumEs = sumEs; this.sumEn = sumEn; this.words = words;
            List<Step> all = new ArrayList<>();
            for (Object p : parts) {
                if (p instanceof Step) all.add((Step) p);
                else for (Step s : (Step[]) p) all.add(s);
            }
            steps = all.toArray(new Step[0]);
        }
        String title() { return L(es, en); }
        String summary() { return L(sumEs, sumEn); }
    }

    // ── what Zax knows (ES / EN) ──────────────────────────────────────────────────────────────────────────────────
    static final Topic[] TOPICS = {
        new Topic("partida", "Poner tu partida desde otro lugar", "Bring your save from somewhere else",
            "Trae la partida de otro teléfono, de un emulador o de una copia, y ponla en uso.",
            "Bring the save from another phone, an emulator or a backup, and put it in use.",
            "partida guardado save importar import traer mover copiar otro telefono emulador azahar citra respaldo backup restaurar restore archivo carpeta",
            go("manage_saves"),
            say("Aquí se gestiona todo lo de tus partidas: la que está en uso y sus copias, con su icono, nombre y fecha. Nada se borra sin preguntarte.",
                "Everything about your saves lives here: the one in use and its copies, with icon, name and date. Nothing is deleted without asking you.", "set:manage_saves"),
            open("manage_saves"),
            say("Toca «Importar». Se abre el navegador del port: busca la carpeta o el archivo de tu otra partida (de otro teléfono, de Azahar o Citra, o el que exportaste antes) y elígelo.",
                "Tap «Import». The port's browser opens: find the folder or file of your other save (from another phone, from Azahar or Citra, or one you exported before) and pick it.", "text:Importar"),
            say("La partida entra como copia, sin tocar la tuya. Para jugarla, toca esa copia y luego «Restaurar»: se pone en uso al volver a abrir el juego, y la de ahora queda guardada como copia.",
                "The save comes in as a copy, without touching yours. To play it, tap that copy and then «Restore»: it goes in use the next time the game opens, and the current one is kept as a copy."),
            say("Consejo: antes de traer una partida, toca «Copia ahora» para tener un respaldo de la tuya. Y con «Exportar» la llevas a otro teléfono.",
                "Tip: before bringing a save, tap «Back up now» to keep a copy of yours. And «Export» takes it to another phone.")),
        new Topic("fps", "Ajustar los FPS", "Set the FPS",
            "Cuántos fotogramas por segundo hace el juego: 30, 60, 90, 120, 140, 165, 240 o sin límite.",
            "How many frames per second the game makes: 30, 60, 90, 120, 140, 165, 240 or unlimited.",
            "fps fotogramas frames cuadros fluidez fluido smooth lag lento rendimiento performance limite limit 60 120 240",
            go("fps_limit"),
            say("Cambia el valor con las flechas ◀ ▶ de la fila. Todos son cuadros reales del juego, no inventados. «Sin límite»: tan rápido como pueda tu teléfono.",
                "Change the value with the row's ◀ ▶ arrows. They are all the game's real frames, none made up. «Unlimited»: as fast as your phone can go.", "set:fps_limit"),
            say("Debajo están sus añadidos: «Liberar FPS» (pasar de los Hz de tu pantalla) y «Ritmo de FPS» (bajar solo a un ritmo parejo si el teléfono no llega). Se cambian con un toque.",
                "Under it are its extras: «Unlock FPS» (going past your screen's Hz) and «FPS pacing» (dropping by itself to an even pace when the phone can't keep up). One tap changes them.", "set:fps_limit"),
            say("El juego ya muestra el cambio. Cuando te guste, toca «Aplicar»; si no, «Descartar» lo deja como estaba.",
                "The game already shows the change. When you like it, tap «Apply»; if not, «Discard» puts it back.", "zax:apply")),
        new Topic("liberar", "¿Para qué sirve Liberar FPS?", "What does Unlock FPS do?",
            "Deja que el juego haga más cuadros que los Hz de tu pantalla, o los limita a ellos.",
            "Lets the game make more frames than your screen's Hz, or caps them there.",
            "liberar unlock fps hz pantalla screen refresco refresh tope cap calor heat bateria battery",
            go("fps_limit"),
            say("Activado (de fábrica): el juego hace todos los cuadros del límite que elijas aunque pase de los Hz de tu pantalla, y el contador los cuenta. Se siente más rápido al tocar.",
                "On (the default): the game makes every frame of the limit you choose even past your screen's Hz, and the counter counts them. Touch feels quicker.", "set:fps_limit"),
            say("Apagado: el límite se queda en los Hz de la pantalla (240 en una de 120 Hz da 120). Menos calor y menos batería. Con «Ritmo de FPS» activado, el tope siempre es el de la pantalla.",
                "Off: the limit stays at the screen's Hz (240 on a 120 Hz screen gives 120). Less heat and battery. With «FPS pacing» on, the cap is always the screen's.")),
        new Topic("ritmo", "Ritmo de FPS: FPS parejos sin tirones", "FPS pacing: even FPS, no stutter",
            "Si tu teléfono no sostiene el límite, baja solo al ritmo parejo más alto que sí sostiene.",
            "If your phone can't hold the limit, it drops by itself to the highest even pace it can hold.",
            "ritmo pacing parejo even tirones stutter estable stable saltos",
            go("fps_limit"),
            say("«Ritmo de FPS» está debajo de «Límite de FPS». Úsalo si notas tirones: prefiere 60 parejos a 90 que suben y bajan. Su tope es el de tu pantalla.",
                "«FPS pacing» is under «FPS limit». Use it if you notice stutter: it prefers a steady 60 over 90 going up and down. Its cap is your screen's.", "set:fps_limit")),
        new Topic("calidad", "Calidad gráfica en un toque", "Graphics quality in one tap",
            "Niveles listos que ponen la resolución, los bordes, la nitidez y las sombras de una vez.",
            "Ready levels that set resolution, edges, sharpness and shadows at once.",
            "calidad quality grafica graphics preset nivel level bajo medio alto low medium high ultra custom",
            go("quality_profile"),
            say("Cada nivel pone su resolución (de ×0.75 a ×3), el suavizado de bordes, la nitidez y sus FPS según tu pantalla: 30 hasta Bajo +, 60 en Medio y 90 o 120 desde Alto. Si tu teléfono no llega a toda la escala, los niveles se reparten en la que tiene. No toca los efectos. «Custom» es lo que tú has ajustado a mano.",
                "Each level sets its resolution (×0.75 to ×3), edge smoothing, sharpness and its FPS by your screen: 30 up to Low +, 60 in Medium and 90 or 120 from High. If your phone does not reach the whole scale, the levels are spread over the one it has. It doesn't touch the effects. «Custom» is what you set by hand.", "set:quality_profile"),
            say("Si el teléfono se calienta o va lento, baja un nivel. Después puedes afinar a mano en «Resolución interna».",
                "If the phone gets hot or slow, go down a level. Then you can fine-tune by hand in «Internal resolution».")),
        new Topic("resolucion", "Resolución interna y su porcentaje", "Internal resolution and its percentage",
            "A qué escala se dibuja la escena: el multiplicador y la barra de porcentaje para afinarlo.",
            "The scale the scene is drawn at: the multiplier and the percentage bar to fine-tune it.",
            "resolucion resolution interna internal escala scale multiplicador multiplier porcentaje percent nitido sharp borroso blurry pixelado pixelated nitidez 2x 3x",
            go("render_scale"),
            say("«Multiplicador»: la escena se dibuja a esa escala del 3DS (×1 es la original, ×2 el doble…). Más alto = más nítido, más trabajo y más calor.",
                "«Multiplier»: the scene is drawn at that scale of the 3DS (×1 is the original, ×2 twice…). Higher = sharper, more work and more heat.", "set:render_scale"),
            say("«Porcentaje»: afina el multiplicador del 25 al 300 %, de 5 en 5 con las flechas. Ej.: ×2 al 75 % queda entre ×1 y ×2. Elegir una escala apaga la resolución dinámica.",
                "«Percentage»: fine-tunes the multiplier from 25 to 300 %, 5 at a time with the arrows. E.g.: ×2 at 75 % sits between ×1 and ×2. Choosing a scale turns dynamic resolution off.", "set:render_scale"),
            say("Su página completa (toca otra vez la fila) tiene más: todas las escalas en botones y una escala propia para el pueblo, donde no se pelea.",
                "Its full page (tap the row again) has more: every scale as a button and a scale of its own for the village, where there's no fighting.", "set:render_scale")),
        new Topic("dinamica", "Resolución dinámica: cuándo usarla", "Dynamic resolution: when to use it",
            "La resolución baja sola en las escenas pesadas para mantener la fluidez.",
            "Resolution drops by itself in heavy scenes to keep things smooth.",
            "dinamica dynamic resolucion resolution automatica auto fluidez objetivo target baja",
            go("dynamic_scale"),
            say("Le das un intervalo de escalas y un objetivo de fluidez: solo baja la resolución cuando el juego no llega al objetivo, y vuelve a subir cuando puede. Ideal si tu teléfono va justo.",
                "You give it a range of scales and a smoothness target: it only lowers resolution when the game misses the target, and raises it again when it can. Ideal if your phone is just short.", "set:dynamic_scale"),
            say("Si eliges una escala fija en «Resolución interna», la dinámica se apaga sola.",
                "If you pick a fixed scale in «Internal resolution», dynamic turns itself off.")),
        new Topic("bordes", "Quitar dientes de sierra y pixelado", "Remove jaggies and pixelation",
            "Suavizado, pulido y reconstrucción de bordes, escalado suave y su nitidez.",
            "Edge smoothing, polishing and rebuilding, smooth scaling and its sharpness.",
            "bordes edges dientes sierra jaggies aliasing antialiasing suavizado pixelado pixel nitidez sharpness escalado smooth pulido reconstruccion",
            go("antialiasing"),
            say("«Suavizado de bordes» reduce los dientes de sierra en los contornos. «Pulido de bordes» alisa los escalones del mundo 3D sin subir la resolución. «Reconstrucción de bordes» convierte los escalones en líneas limpias al ampliar.",
                "«Edge smoothing» reduces jaggies on outlines. «Edge polish» smooths the 3D world's steps without raising resolution. «Edge rebuild» turns steps into clean lines when upscaling.", "set:antialiasing"),
            say("«Escalado suave» interpola al ampliar (apágalo si prefieres píxeles marcados) y «Nitidez del escalado» gradúa su contraste. Cada pase extra pide algo más al teléfono.",
                "«Smooth scaling» interpolates when upscaling (turn it off if you like crisp pixels) and «Scaling sharpness» sets its contrast. Every extra pass asks a bit more of the phone.")),
        new Topic("calor", "El teléfono se calienta o gasta mucha batería", "The phone gets hot or drains battery",
            "Los ajustes que más bajan el calor sin estropear la partida.",
            "The settings that lower heat the most without spoiling the game.",
            "calor heat caliente hot bateria battery temperatura temperature ahorro save lento slow bajar lower",
            go("fps_limit"),
            say("1) Pon el límite en 60 FPS. 2) Apaga «Liberar FPS». 3) Enciende «Ritmo de FPS». Es lo que más baja el calor.",
                "1) Set the limit to 60 FPS. 2) Turn «Unlock FPS» off. 3) Turn «FPS pacing» on. That lowers heat the most.", "set:fps_limit"),
            go("quality_profile"),
            say("Después baja un nivel de «Calidad gráfica», o usa «Resolución dinámica». La temperatura de la batería se puede ver junto a la hora (HUD › Indicadores).",
                "Then go down a «Graphics quality» level, or use «Dynamic resolution». The battery temperature can be shown next to the clock (HUD › Indicators).", "set:quality_profile")),
        new Topic("vsync", "Sincronización vertical", "Vertical sync",
            "Cómo entrega el motor cada cuadro a la pantalla.",
            "How the engine hands each frame to the screen.",
            "vsync sincronizacion vertical sync tearing cortes pantalla",
            go("vsync"),
            say("Muestra cómo sincroniza el motor la presentación de los cuadros con tu pantalla. Si ves la imagen cortada en dos al girar la cámara, revisa que esté activada.",
                "It shows how the engine syncs frame presentation with your screen. If the picture looks split in two when turning the camera, check it is on.", "set:vsync")),
        new Topic("botones", "Tamaño, opacidad y sitio de tus botones", "Size, opacity and place of your buttons",
            "«Ajustar botones»: todo en un solo panel, sobre la escena.",
            "«Adjust buttons»: all in one panel, over the scene.",
            "botones buttons mover move editor colocar place tamano size opacidad opacity transparencia ajustar adjust layout hud controles touch tactil",
            go("edit_hud"),
            say("Toca otra vez para abrirlo. Toca un botón y sale su panel al otro lado: tamaño, opacidad, área táctil y posición. «Todos» los cambia a la vez. Cada tipo de control guarda su propia distribución.",
                "Tap again to open it. Tap a button and its panel shows on the other side: size, opacity, touch area and position. «All» changes them at once. Each control type keeps its own layout.", "set:edit_hud"),
            open("edit_hud"),
            say("Arrastra los botones a su sitio o usa las flechas de Posición. Toca la escena para esconder el panel y pulsa Guardar al terminar.", "Drag the buttons into place or use the Position arrows. Tap the scene to hide the panel and press Save when done.")),
        new Topic("tipo", "Cambiar el tipo de control", "Change the control type",
            "Zax Control o Control básico, y el cambio rápido entre ellos.",
            "Zax Control or Basic control, and the quick switch between them.",
            "tipo control type clasico classic 3ds custom zax perfil profile cambio rapido",
            go("control_type"),
            say("Zax Control: botones que cambian según el arma. Control básico: los botones de la 3DS, a los que puedes asignar macros y ponerles tu skin. Cada tipo guarda su distribución.",
                "Zax Control: buttons that change with the weapon. Basic control: the 3DS buttons, which you can give macros and your own skin. Each type keeps its layout.", "set:control_type")),
        new Topic("mando", "Conectar y probar un mando", "Connect and test a controller",
            "Prueba, calibra y ajusta tu mando y sus botones para la caza.",
            "Test, calibrate and tune your controller and its buttons for the hunt.",
            "mando gamepad controller joystick bluetooth xbox playstation calibrar calibrate botones",
            go("gamepad_test"),
            say("Conecta el mando por Bluetooth o cable. Toca otra vez «Mandos» y se abre el probador a pantalla completa. Debajo de la fila tienes Ajuste automático, Símbolos en pantalla, Asignar botones y Ajuste a mano.",
                "Connect the controller by Bluetooth or cable. Tap «Controllers» again and the full-screen tester opens. Under the row you have Automatic tuning, On-screen symbols, Assign buttons and Manual tuning.", "set:gamepad_test")),
        new Topic("hud", "Mover las barras, el mapa y los indicadores", "Move the bars, the map and the indicators",
            "Coloca y cambia el tamaño de los elementos del juego durante la partida.",
            "Place and resize the game's elements during play.",
            "hud barras bars mapa map indicadores indicators vida health mover move tamano size elementos",
            go("hud_layout"),
            say("Abre su página y arrastra cada elemento (vida, mapa, objetos, el contador de FPS…). Cambia el tamaño con los dedos.",
                "Open its page and drag each element (health, map, items, the FPS counter…). Resize with your fingers.", "set:hud_layout")),
        new Topic("menus", "Colocar los menús del juego", "Place the game's menus",
            "Mueve o esconde los bloques que el juego dibuja (lo que iba en la pantalla inferior).",
            "Move or hide the blocks the game draws (what was on the bottom screen).",
            "menus colocar place pantalla inferior bottom screen bloques blocks cofre box tienda shop mover",
            go("menu_places"),
            say("Con un menú del juego abierto, mueve, agranda, achica u oculta cada bloque. El juego lo sigue dibujando y lo tocas donde lo pongas.",
                "With a game menu open, move, enlarge, shrink or hide each block. The game keeps drawing it and you touch it where you put it.", "set:menu_places")),
        new Topic("inferior", "Mostrar la pantalla inferior original", "Show the original bottom screen",
            "Enciende o apaga el panel táctil original de la consola.",
            "Turn the console's original touch panel on or off.",
            "pantalla inferior bottom screen panel tactil touch original segunda second",
            go("original_panel"),
            say("Activado muestra el panel táctil original junto a los controles del port. Apagado, sus piezas útiles siguen en la pantalla principal.",
                "On shows the original touch panel beside the port's controls. Off, its useful pieces stay on the main screen.", "set:original_panel")),
        new Topic("linea", "Jugar en línea con amigos", "Play online with friends",
            "Enciende la red, elige servidor y entra en una sala.",
            "Turn the network on, pick a server and join a room.",
            "linea online red network amigos friends sala room servidor server multijugador multiplayer ping internet",
            go("net_room"),
            say("En su página enciendes la red, ves los servidores con su gente y su ping, y entras en una sala con un toque. Tus amigos deben entrar en la misma sala.",
                "On its page you turn the network on, see the servers with their people and ping, and join a room with one tap. Your friends must join the same room.", "set:net_room"),
            open("net_room"),
            say("Elige el servidor con menos ping y entra en la sala. Luego, en el juego, ve a la Sala de reunión en línea.",
                "Pick the server with the lowest ping and join the room. Then, in the game, go to the online Gathering Hall.")),
        new Topic("voz", "Chat de voz y chat de la sala", "Voice chat and room chat",
            "Habla con tu sala o escríbele, sin salir del juego.",
            "Talk to your room or write to it, without leaving the game.",
            "voz voice chat microfono microphone hablar talk escribir mensajes messages audio",
            go("voice_chat"),
            say("Activa «Chat de voz»: tu voz sale solo cuando hablas, y un toque en «Micro abierto» la silencia. Se oye entre jugadores de este port en la misma sala. Mejor con audífonos.",
                "Turn «Voice chat» on: your voice goes out only when you speak, and a tap on «Mic open» mutes it. It's heard between players of this port in the same room. Better with headphones.", "set:voice_chat"),
            say("«Chat de la sala» abre los mensajes a la derecha del juego, con respuestas rápidas.",
                "«Room chat» opens the messages at the right of the game, with quick replies.")),
        new Topic("mods", "Añadir mods", "Add mods",
            "Instala modificaciones y revisa su orden y conflictos.",
            "Install modifications and check their order and conflicts.",
            "mods mod modificaciones modifications instalar install conflictos",
            go("manage_mods"),
            say("En su página añades mods con el navegador del port y ves cuáles están activos, en qué orden y si chocan entre sí.",
                "On its page you add mods with the port's browser and see which are active, in what order, and whether they clash.", "set:manage_mods")),
        new Topic("texturas", "Paquetes de texturas", "Texture packs",
            "Usa texturas HD sin copiarlas: el motor las lee en su sitio.",
            "Use HD textures without copying them: the engine reads them in place.",
            "texturas textures hd paquetes packs graficos mejorar",
            go("texture_packs"),
            say("Marca en el navegador las carpetas de texturas; eliges qué carpetas de cada paquete se usan y su prioridad.",
                "Mark the texture folders in the browser; you choose which folders of each pack are used and their priority.", "set:texture_packs")),
        new Topic("radial", "Menú radial de objetos", "Radial item menu",
            "Tus ocho objetos alrededor del dedo durante la caza.",
            "Your eight items around your finger during the hunt.",
            "radial rueda wheel objetos items pociones potions caza hunt presets",
            go("wheel"),
            say("Mantén su botón en la caza: salen tus ocho objetos; desliza hasta uno y suelta para usarlo. En su página eliges el tipo de rueda, cuatro presets y sus objetos.",
                "Hold its button in the hunt: your eight items appear; slide to one and let go to use it. On its page you choose the wheel type, four presets and their items.", "set:wheel")),
        new Topic("camara", "Cámara y campo de visión", "Camera and field of view",
            "Ángulo de la cámara y la respuesta al arrastrar.",
            "The camera's angle and how it responds to dragging.",
            "camara camera vision fov campo field angulo angle giro rotate sensibilidad sensitivity arrastre drag",
            go("fov"),
            say("«Campo de visión» abre o cierra el ángulo (100 % es el original). En el mismo apartado ajustas el giro horizontal, el vertical y el umbral del arrastre.",
                "«Field of view» widens or narrows the angle (100 % is the original). In the same section you set horizontal and vertical turn and the drag threshold.", "set:fov")),
        new Topic("fijar", "Fijar tus ajustes en Rápidos", "Pin your settings in Quick",
            "Tus ajustes más usados al inicio del menú.",
            "Your most used settings at the top of the menu.",
            "fijar pin rapidos quick favoritos favorites estrella star atajo",
            say("Mantén pulsado cualquier ajuste: le sale una estrella y queda en «Rápidos», al inicio del menú (hasta 8). Para quitarlo, mantenlo pulsado otra vez.",
                "Hold any setting: it gets a star and stays in «Quick», at the top of the menu (up to 8). To unpin it, hold it again.")),
        new Topic("captura", "Hacer una captura de pantalla", "Take a screenshot",
            "Guarda la escena en un PNG, con o sin los controles.",
            "Saves the scene as a PNG, with or without the controls.",
            "captura screenshot foto photo imagen image png guardar",
            go("capture_scene"),
            say("Tócalo otra vez: el menú se cierra y se guarda la escena. Con «Incluir controles» salen también los botones del port.",
                "Tap it again: the menu closes and the scene is saved. With «Include controls» the port's buttons show too.", "set:capture_scene")),
        new Topic("color", "Brillo, contraste y color", "Brightness, contrast and color",
            "Ajusta la imagen del juego a tu pantalla.",
            "Fit the game's picture to your screen.",
            "brillo brightness contraste contrast color saturacion saturation oscuro dark claro calibrar calibrate imagen",
            go("brightness"),
            say("Brillo, contraste y saturación: cero es el valor neutro. «Calibrar imagen» compara cuadros oscuros y claros; mantén «Ver original» para comparar.",
                "Brightness, contrast and saturation: zero is neutral. «Calibrate picture» compares dark and light squares; hold «See original» to compare.", "set:brightness")),
        new Topic("aplicar", "Aplicar o descartar cambios", "Apply or discard changes",
            "Cómo funcionan «Aplicar», «Descartar» y «Deshacer».",
            "How «Apply», «Discard» and «Undo» work.",
            "aplicar apply descartar discard deshacer undo cambios changes guardar save",
            say("Al cambiar un valor, el juego ya lo muestra y la fila lleva un punto (•). Abajo verás cuántos cambios hay sin aplicar.",
                "When you change a value, the game already shows it and the row carries a dot (•). Below you'll see how many changes are not applied.", "zax:apply"),
            say("«Aplicar» los deja así. «Descartar» vuelve todo a como estaba. Si sales o cambias de apartado sin aplicar, te pregunto qué hacer. «Deshacer» quita el último cambio.",
                "«Apply» keeps them. «Discard» puts everything back. If you leave or change section without applying, I ask what to do. «Undo» removes the last change.", "zax:apply")),
        new Topic("reporte", "Reportar un problema", "Report a problem",
            "Cuéntanos qué pasó, con una captura marcada si quieres.",
            "Tell us what happened, with a marked screenshot if you want.",
            "reporte report problema problem error bug fallo crash cierra registro log ayuda captura dibujar",
            say("Toca «Reporte»: describe qué pasó, añade la captura de la escena si quieres y márcala con el lápiz para señalar justo el problema. Se guarda con el registro y lo puedes enviar.",
                "Tap «Report»: describe what happened, add the scene's screenshot if you want and mark it with the pen to point at the problem. It is saved with the log and you can send it.", "zax:report")),
        new Topic("idioma", "Cambiar el idioma", "Change the language",
            "Español o inglés para toda la app.",
            "Spanish or English for the whole app.",
            "idioma language ingles english espanol spanish",
            say("El idioma se elige en el lanzador del port (ES · EN), antes de jugar, y vale para toda la app: menús, avisos y esta ayuda.",
                "The language is chosen in the port's launcher (ES · EN), before playing, and applies to the whole app: menus, notices and this help.")),
    };

    /** The topics for what was typed, best first; all of them when nothing was typed. */
    private static boolean ofrecido(Topic t) { return ZaxBuild.depurable || !t.id.equals("menus"); }  // (0.0.6: out of the menu, its topic too; in a test build both are back)
    static List<Topic> search(String query) {
        List<Topic> out = new ArrayList<>();
        String q = plain(query);
        // (0.0.6) «Colocar los menús del juego» only in a test build: published, its topic is not offered either
        if (q.isEmpty()) { for (Topic t : TOPICS) if (ofrecido(t)) out.add(t); return out; }
        String[] words = q.split("\\s+");
        List<int[]> scored = new ArrayList<>();
        for (int i = 0; i < TOPICS.length; i++) {
            Topic t = TOPICS[i];
            if (!ofrecido(t)) continue;
            String title = plain(t.es + " " + t.en), keys = plain(t.words), sum = plain(t.sumEs + " " + t.sumEn);
            int score = 0;
            for (String w : words) {
                if (w.length() < 2) continue;
                if (title.contains(w)) score += 3;
                if (keys.contains(w)) score += 2;
                if (sum.contains(w)) score += 1;
            }
            if (score > 0) scored.add(new int[]{score, i});
        }
        scored.sort((a, b) -> a[0] != b[0] ? b[0] - a[0] : a[1] - b[1]);
        for (int[] s : scored) out.add(TOPICS[s[1]]);
        return out;
    }
    private static String plain(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(java.util.Locale.ROOT), Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "").replaceAll("[^a-z0-9 ]", " ").trim();
    }

    // ── the guide running ─────────────────────────────────────────────────────────────────────────────────────────
    private static Overlay running;
    static void start(Activity a, Topic t) {
        stop();
        FrameLayout host = a.findViewById(android.R.id.content);
        if (host == null) return;
        running = new Overlay(a, t);
        host.addView(running, new FrameLayout.LayoutParams(-1, -1));
        running.tick();
    }
    static void stop() { if (running != null) { running.finish(); running = null; } }
    static boolean active() { return running != null; }

    private static final class Overlay extends FrameLayout {
        final Activity game; final Topic topic; final Handler handler = new Handler(Looper.getMainLooper());
        int current, barrier, opensAtStep = -1; boolean ended;
        final LinearLayout bubble; final TextView step, body; final Button back, doIt, next, quit;
        final Paint dim = new Paint(), ring = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF target = new RectF(); boolean hasTarget; final Rect tmp = new Rect();
        View revealed;
        final Runnable loop = new Runnable() { public void run() { if (!ended) { tick(); handler.postDelayed(this, 200); } } };

        Overlay(Activity a, Topic t) {
            super(a); game = a; topic = t; setWillNotDraw(false); setClickable(false); setFocusable(false);
            float d = a.getResources().getDisplayMetrics().density;
            dim.setColor(0x55000000); ring.setColor(0xffffffff); ring.setStyle(Paint.Style.STROKE); ring.setStrokeWidth(2.5f * d);
            fill.setColor(0xffffffff);
            bubble = new LinearLayout(a); bubble.setOrientation(LinearLayout.VERTICAL); bubble.setClickable(true);
            bubble.setBackgroundColor(0xffffffff); int p = dp(14); bubble.setPadding(p, dp(10), p, dp(10));
            LinearLayout head = new LinearLayout(a); head.setGravity(Gravity.CENTER_VERTICAL);
            TextView badge = new TextView(a); badge.setText("Z"); badge.setTextColor(0xffffffff); badge.setBackgroundColor(0xff000000);
            badge.setGravity(Gravity.CENTER); badge.setTypeface(Typeface.DEFAULT_BOLD); badge.setTextSize(15);
            head.addView(badge, new LinearLayout.LayoutParams(dp(26), dp(26)));
            step = new TextView(a); step.setTextColor(0xff505050); step.setTextSize(12); step.setPadding(dp(8), 0, 0, 0);
            head.addView(step, new LinearLayout.LayoutParams(0, -2, 1));
            quit = small(L("Salir", "Quit"), false); quit.setOnClickListener(v -> stop());
            head.addView(quit, new LinearLayout.LayoutParams(-2, dp(28)));
            bubble.addView(head, new LinearLayout.LayoutParams(-1, -2));
            body = new TextView(a); body.setTextColor(0xff000000); body.setTextSize(15); body.setLineSpacing(dp(2), 1f);
            body.setPadding(0, dp(8), 0, dp(10));
            bubble.addView(body, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout buttons = new LinearLayout(a); buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            back = small(L("Atrás", "Back"), false); back.setOnClickListener(v -> { if (current > 0) { current--; acks(); tick(); } });
            doIt = small(L("Llévame", "Take me"), false); doIt.setOnClickListener(v -> perform());
            next = small(L("Siguiente", "Next"), true); next.setOnClickListener(v -> advance());
            LinearLayout.LayoutParams g = new LinearLayout.LayoutParams(-2, dp(34)); g.leftMargin = dp(8);
            buttons.addView(back, new LinearLayout.LayoutParams(-2, dp(34)));
            buttons.addView(doIt, g); buttons.addView(next, new LinearLayout.LayoutParams(g));
            bubble.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
            addView(bubble, new FrameLayout.LayoutParams(Math.min(dp(380), a.getResources().getDisplayMetrics().widthPixels - dp(32)), -2));
            handler.postDelayed(loop, 200);
        }
        int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
        Button small(String text, boolean main) {
            Button b = new Button(game); b.setAllCaps(false); b.setText(text); b.setTextSize(13); b.setMinWidth(0); b.setMinimumWidth(0);
            b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(12), 0, dp(12), 0); b.setStateListAnimator(null);
            android.graphics.drawable.GradientDrawable s = new android.graphics.drawable.GradientDrawable(); s.setCornerRadius(0);
            if (main) { s.setColor(0xff000000); b.setTextColor(0xffffffff); b.setTypeface(Typeface.DEFAULT_BOLD); }
            else { s.setColor(0xffffffff); s.setStroke(dp(1), 0xff000000); b.setTextColor(0xff000000); }
            b.setBackground(s); return b;
        }
        // (0.0.5c review: no leaks) its own clock stops with the view, also when the game's screen closes mid-guide
        @Override protected void onDetachedFromWindow() {
            ended = true; handler.removeCallbacksAndMessages(null);
            if (running == this) running = null;
            super.onDetachedFromWindow();
        }
        void finish() {
            ended = true; handler.removeCallbacksAndMessages(null);
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        }
        Step stepAt(int i) { return topic.steps[i]; }
        boolean[] acked = new boolean[64];
        void acks() { for (int i = current; i < acked.length; i++) acked[i] = false; }
        void advance() {
            if (current < topic.steps.length && stepAt(current).kind == SAY) acked[current] = true;
            if (current + 1 >= topic.steps.length && done(current)) { finishWithThanks(); return; }
            if (stepAt(current).kind != SAY) { perform(); return; }
            current++; tick();
        }
        void finishWithThanks() {
            stop();
            android.widget.Toast.makeText(game, L("Zax: ¡listo! Si necesitas algo más, toca «Asistente de ajustes».", "Zax: done! If you need anything else, tap «Settings assistant»."), android.widget.Toast.LENGTH_SHORT).show();
        }
        ZaxRadial menu() { ZaxRadial r = ZaxRadial.live; return r != null && r.isShown() ? r : null; }
        /** Whether step i holds now. */
        boolean done(int i) {
            Step s = stepAt(i); ZaxRadial r = menu();
            switch (s.kind) {
                case MENU: return r != null;
                case SECTION: { String sec = r == null ? null : r.sectionOf(s.key); return r != null && sec != null && sec.equals(r.focusKey(0)); }
                case SETTING: return r != null && s.key.equals(r.focusKey(2));
                case OPEN: return (r != null && r.editingKey(s.key)) || (opensAtStep == i && s.key.equals(ZaxRadial.lastOpened) && r == null);
                default: return acked[i];
            }
        }
        /** «Llévame»: the step done for the player. */
        void perform() {
            Step s = stepAt(current); ZaxRadial r = menu();
            switch (s.kind) {
                case MENU: if (game instanceof ZaxJuego) ((ZaxJuego) game).abrirAjustes(); break;
                case SECTION: if (r != null) { String sec = r.sectionOf(s.key); if (sec != null) r.guideSection(sec); } break;
                case SETTING: if (r != null) r.guideSetting(s.key); break;
                case OPEN: if (r != null) { opensAtStep = current; ZaxRadial.lastOpened = null; r.guideOpen(s.key); } break;
                default: acked[current] = true;
            }
            tick();
        }
        void tick() {
            if (ended) return;
            if (getParent() instanceof ViewGroup) {
                ViewGroup p = (ViewGroup) getParent();
                if (p.getChildAt(p.getChildCount() - 1) != this) bringToFront();
            }
            // what was done and is undone again: back to it (never before a page or screen already opened)
            for (int i = barrier; i < current; i++) {
                int k = stepAt(i).kind;
                if ((k == MENU || k == SECTION || k == SETTING) && !done(i)) { current = i; acks(); break; }
            }
            // what is already done: on to the next, by itself
            while (current < topic.steps.length && stepAt(current).kind != SAY && done(current)) {
                if (stepAt(current).kind == OPEN) barrier = current + 1;
                current++;
            }
            if (current < topic.steps.length && stepAt(current).kind == OPEN && opensAtStep != current) {
                opensAtStep = current; ZaxRadial.lastOpened = null;
            }
            if (current >= topic.steps.length) { finishWithThanks(); return; }
            show();
        }
        String text(Step s) {
            ZaxRadial r = menu();
            switch (s.kind) {
                case MENU: return L("Abre el menú del port: toca el engranaje ⚙.", "Open the port's menu: tap the gear ⚙.");
                case SECTION: {
                    String sec = r == null ? null : r.sectionOf(s.key), name = sec == null ? "" : r.nameOf(sec);
                    return L("En «Categoría», toca «" + name + "».", "Under «Category», tap «" + name + "».");
                }
                case SETTING: {
                    String name = r == null ? s.key : r.nameOf(s.key);
                    return L("Ahora toca «" + name + "». Un toque lo elige y muestra su descripción a la derecha.",
                             "Now tap «" + name + "». One tap selects it and shows its description on the right.");
                }
                case OPEN: {
                    String name = r == null ? s.key : r.nameOf(s.key);
                    return L("Toca otra vez «" + name + "» para abrir su página.", "Tap «" + name + "» again to open its page.");
                }
                default: return L(s.es, s.en);
            }
        }
        String targetOf(Step s) {
            switch (s.kind) {
                case MENU: return "gear";
                case SECTION: { ZaxRadial r = menu(); String sec = r == null ? null : r.sectionOf(s.key); return sec == null ? null : "cat:" + sec; }
                case SETTING: case OPEN: return "set:" + s.key;
                default: return s.target;
            }
        }
        void show() {
            Step s = stepAt(current);
            int total = topic.steps.length;
            step.setText(L("Zax · ", "Zax · ") + topic.title() + "  ·  " + (current + 1) + "/" + total);
            body.setText(text(s));
            back.setVisibility(current > 0 ? VISIBLE : GONE);
            doIt.setVisibility(s.kind == SAY ? GONE : VISIBLE);
            boolean last = current == total - 1;
            next.setText(last ? L("Listo", "Done") : L("Siguiente", "Next"));
            next.setVisibility(s.kind == SAY ? VISIBLE : GONE);
            locate(targetOf(s));
            place();
            invalidate();
        }
        void locate(String key) {
            hasTarget = false;
            if (key == null) return;
            int[] me = new int[2]; getLocationOnScreen(me);
            if (key.equals("gear")) {
                int[] g = ZaxMotorControls.gearBox(game);
                if (g != null) { target.set(g[0] - me[0], g[1] - me[1], g[2] - me[0], g[3] - me[1]); hasTarget = true; }
                return;
            }
            View root = game.findViewById(android.R.id.content), v = null;
            if (key.startsWith("text:")) v = byText(root, ZaxLang.t(key.substring(5)));
            else if (root != null) v = root.findViewWithTag(key);
            if (v == null || !v.isShown() || v.getWidth() == 0) return;
            if (v != revealed) { revealed = v; v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), false); }
            if (!v.getGlobalVisibleRect(tmp)) return;
            int[] at = new int[2]; v.getLocationOnScreen(at);
            target.set(at[0] - me[0], at[1] - me[1], at[0] - me[0] + v.getWidth(), at[1] - me[1] + v.getHeight());
            hasTarget = true;
        }
        View byText(View v, String text) {
            if (v == this) return null;
            if (v instanceof TextView && v.isShown() && text.contentEquals(((TextView) v).getText().toString().trim())) return v;
            if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = byText(((ViewGroup) v).getChildAt(i), text); if (f != null) return f;
            }
            return null;
        }
        void place() {
            int w = getWidth(), h = getHeight(); if (w == 0) { post(this::place); return; }
            bubble.measure(MeasureSpec.makeMeasureSpec(bubble.getLayoutParams().width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST));
            int bw = bubble.getMeasuredWidth(), bh = bubble.getMeasuredHeight(), gap = dp(16), m = dp(10);
            float x, y;
            if (!hasTarget) { x = (w - bw) / 2f; y = h - bh - dp(56); }
            else {
                x = target.centerX() - bw / 2f;
                if (target.bottom + gap + bh < h - m) y = target.bottom + gap;
                else if (target.top - gap - bh > m) y = target.top - gap - bh;
                else {
                    y = target.centerY() - bh / 2f;
                    x = target.right + gap + bw < w - m ? target.right + gap : target.left - gap - bw;
                }
            }
            x = Math.max(m, Math.min(w - bw - m, x)); y = Math.max(m, Math.min(h - bh - m, y));
            bubble.setX(x); bubble.setY(y);
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (!hasTarget) return;
            float pad = dp(4);
            RectF r = new RectF(target.left - pad, target.top - pad, target.right + pad, target.bottom + pad);
            Path veil = new Path(); veil.setFillType(Path.FillType.EVEN_ODD);
            veil.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW); veil.addRect(r, Path.Direction.CW);
            c.drawPath(veil, dim); c.drawRect(r, ring);
            // the pointer from the globe to what it points at
            float bx = bubble.getX(), by = bubble.getY(), bw = bubble.getWidth(), bh = bubble.getHeight();
            if (bw == 0) return;
            float tx = Math.max(bx + dp(16), Math.min(bx + bw - dp(16), r.centerX())), s = dp(9);
            Path tip = new Path();
            if (by >= r.bottom) { tip.moveTo(tx - s, by); tip.lineTo(tx + s, by); tip.lineTo(tx, by - s * 1.4f); }
            else if (by + bh <= r.top) { tip.moveTo(tx - s, by + bh); tip.lineTo(tx + s, by + bh); tip.lineTo(tx, by + bh + s * 1.4f); }
            else {
                float ty = Math.max(by + dp(16), Math.min(by + bh - dp(16), r.centerY()));
                if (bx >= r.right) { tip.moveTo(bx, ty - s); tip.lineTo(bx, ty + s); tip.lineTo(bx - s * 1.4f, ty); }
                else { tip.moveTo(bx + bw, ty - s); tip.lineTo(bx + bw, ty + s); tip.lineTo(bx + bw + s * 1.4f, ty); }
            }
            tip.close(); c.drawPath(tip, fill);
        }
    }
}
