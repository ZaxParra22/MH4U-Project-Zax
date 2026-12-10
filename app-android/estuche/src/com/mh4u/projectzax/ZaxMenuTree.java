// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.ArrayList;
import java.util.List;

/** Three linked lists. Rows have stable identifiers independent of presentation and icon artwork. */
final class ZaxMenuTree {
    static final class Entry {
        final String name,key,icon,detail;
        String art;  // (0.4.65d) its picture in assets/menu-iconos, named by ZaxMenuArtNames; null keeps the stamp
        final List<Entry> children=new ArrayList<>();
        Entry(String name,String key,String icon,String detail){
            this.name=name;this.key=key;this.icon=icon;this.detail=detail;
        }
        Entry add(String name,String key,String icon,String detail){
            Entry e=new Entry(name,key,icon,detail);children.add(e);return e;
        }
        Entry group(String name,String key){return add(name,key,key,"");}
        void item(String name,String key,String detail){add(name,key,key,detail);}
    }
    private final Entry root=new Entry("","","","");
    private final int[] selected=new int[3];
    /** (0.2.0-beta 135, Zax: «la propuesta 4») «Rápidos», the first section: up to eight settings the player pinned. */
    static final int QUICK_MAX=8;
    static final String QUICK_HELP="quick_help";
    private Entry quick,quickGroup;
    private final java.util.Map<String,Entry> byKey=new java.util.LinkedHashMap<>();
    ZaxMenuTree(){this(null);}
    /** @param pinned the pinned keys in order, or null for no «Rápidos» (its switch off) */
    ZaxMenuTree(List<String> pinned){
        // (0.2.0-beta 135, Zax: «nuestro menú así como lo tenemos, quiero solo la reorganización») six sections instead of
        // fourteen, each setting with its own key as before: Imagen goes into Gráficos; Presentación and the screen's rate
        // into Rendimiento; Cámara into Controles; HUD, the screen's indicators and the touch screen into Pantalla y HUD;
        // Funciones, Mods, Texturas and Partidas into Juego; Sonido, Red, Capturas, the menu's own look, the test bench
        // and Acerca de into Sistema
        // (135, Zax: «el tema de red que esté en un solo apartado, a la cabeza de todos los ajustes») Red first: the network's
        // page, its indicator, the connection's state and the room's chats
        // (135, Zax: «la propuesta 4») Rápidos, Red, Controles, Gráficos y rendimiento (with Pantalla y HUD), Juego, Sistema
        if(pinned!=null){quick=root.group("Rápidos","quick");quickGroup=quick.group("Fijados","quick");}
        Entry network=root.group("Red","network");
        Entry controls=root.group("Controles","controls");
        Entry graphics=root.group("Gráficos y rendimiento","graphics"),performance=graphics,hud=graphics;
        Entry game=root.group("Juego","functions"),system=root.group("Sistema","more");
        Entry g=graphics.group("Calidad","graphics");
        g.add("Calidad gráfica","quality_profile","graphics","Ocho niveles, de ×0.75 a ×3, uno por cada paso de resolución, con su suavizado de bordes, nitidez y FPS según tu pantalla (30 hasta Bajo +, 60 en Medio, 90 o 120 desde Alto si tu pantalla los da). Si tu teléfono no llega a toda la escala, los niveles se reparten en la que tiene. Ninguno toca los efectos. Automático, solo si lo eliges.");  // (0.0.5c: the table Zax approved)
        g.add("Resolución interna","render_scale","scale","La escena se dibuja siempre a la escala elegida, tal cual (elegirla apaga la resolución dinámica). Más opciones: escala propia en el pueblo.");
        g.add("Resolución dinámica","dynamic_scale","scale","Un intervalo de escalas y un objetivo de fluidez para que la resolución se adapte a la escena: baja solo cuando el juego no llega al objetivo.");
        g.add("Escalado suave","smooth_scale","textures","Interpola los píxeles al ampliar la escena. Desactívalo para mantener más marcados sus bordes.");
        g.add("Nitidez del escalado","sharpness","sharpness","Gradúa el contraste entre píxeles al ampliar la escena con escalado suave.");
        g.add("Suavizado de bordes","antialiasing","edges","Reduce los dientes de sierra en los contornos del juego.");
        // (0.4.52, Zax: «que no haya diente de sierra o pixelado sin necesidad de subir la resolución») the engine's own pass
        g.add("Pulido de bordes","edge_smooth","edge_polish","Alisa los escalones de los bordes del mundo 3D a la resolución que ya tienes, sin subirla. No toca los indicadores ni las letras. Es un pase más para la gráfica: viene desactivado y, si te quita fluidez, apágalo.");
        // (0.2.0-beta, Zax: «que se quede como opción en ajustes gráficos, y que no esté activo predeterminadamente»)
        g.add("Reconstrucción de bordes","edge_rebuild","edge_rebuild","Al ampliar la escena de una resolución baja, convierte los escalones de sus bordes en líneas y curvas limpias, sin desenfocarla. Funciona con Escalado suave activado. Es trabajo extra para la gráfica: viene desactivada y puede quitar fluidez.");
        g.add("Trama de color","dither","dither","Recupera el patrón de tramado de la imagen original.");
        g.add("Relieve 3D","depth_focus","stereo","Tiene su propio interruptor. Activado, hace lo que el 3D de la consola sin su pantalla ni infrarrojo: al inclinar el teléfono, el juego dibuja sus propios modelos desde un punto de vista apenas distinto y lo lejano y lo cercano se desplazan según su profundidad, como al mirar por una ventana. Lo que está al centro queda quieto y el HUD no se mueve. No añade capas ni retoca la imagen: con el teléfono quieto se ve el juego tal cual, y casi no cuesta rendimiento. Su barra gradúa cuánto se mueve. Los botones de gama solo ajustan la calidad del brillo y de la profundidad de campo del motor. Desactivado no toca nada.");
        g.add("Acabado low poly","facet_style","textures","Tiene su propio interruptor. Activado, dibuja el material y la iluminación por cara de los triángulos del escenario y del cazador, y su barra gradúa el acabado. Desactivado no toca la imagen.");
        g=graphics.group("Iluminación","lighting");
        g.item("Resplandor","bloom","Una barra: 0 sin resplandor, 100 muy intenso, estable a cualquier resolución; debajo, si incluir el original del juego.");
        g.item("Distorsión por calor","haze","Permite el efecto de calor de MH4U en las zonas que lo utilizan.");
        // (0.4.65c, Zax: «shadow que esté debajo de lighting») Sombras, its own group under Iluminación: its three parts
        // as settings, each with its value beside it, all opening the Sombras page
        g=graphics.add("Sombras","shadow_group","shadows","");
        g.add("Intensidad","shadows","shadows","De 0 (sin sombras) a 100 (negro intenso); 50 es como el juego.");
        g.add("Resolución","shadow_scale","scale","Su propia resolución, de ×1 a ×4, aparte de la del juego.");
        g.add("Bordes","shadow_edges","edges","Cinco bordes: del juego, suaves, muy suaves, detalladas y procedural.");
        g=graphics.group("Enfoque y movimiento","motion");
        g.item("Desenfoque de movimiento","motion_blur","Un interruptor para la estela de lo que se mueve; activado, su barra gradúa su largo (100 %: como el juego).");
        g.item("Profundidad de campo","depth_of_field","Un interruptor para el desenfoque del juego y el del motor; activado, su barra gradúa el del motor (0: solo el del juego), que suaviza lo plano y lejano y no depende del Relieve 3D.");
        g.item("Desenfoque radial","radial_blur","Permite el efecto de velocidad que se extiende desde el centro.");
        g=performance.group("Presentación","frame_pacing");
        g.add("Sincronización vertical","vsync","frame_pacing","Consulta cómo sincroniza el motor la presentación de los fotogramas.");
        g.add("Límite de FPS","fps_limit","frame_pacing","Elige cuántos fotogramas por segundo puede producir el juego. Debajo, el ritmo de FPS parejo.");
        // (0.2.0-beta 97, Zax: «que también el paso parejo esté en ajustes»)
        // (137, Zax) the steady pace lives on «Límite de FPS»'s page now (ZaxRadial.frameRate)
        // (137, Zax: «quita su botón, es código del motor que cumple su función») the threads' placing is always on
        g.add("Contador de FPS","fps_counter","wave","Muestra FPS, tiempo de fotograma y gráfica durante la partida. Tócalo y queda solo el número. Jugando no se mueve: su sitio se cambia en «Editar elementos del juego».");
        // (0.2.0-beta 96, Zax approved docs/propuestas/2026-11-29-tipo-de-control-*.png and -mandos-*.png)
        g=controls.add("Tipo de control","control_types","buttons","");
        // (135, Zax: «simplifícalo») four rows for the five sections of the controls' screen (ZaxControlScreen): the quick
        // switch is on «Elegir tipo»'s page, the colour on «Estilo de los botones», the controller's four pages are one
        g.add("Elegir tipo","control_type","buttons","Zax Control o Control básico, y el cambio rápido. Cada tipo guarda su propia distribución.");
        // (0.0.5c review) «Perfiles» (Custom's profiles) gone with the Custom type: Zax Control and Control básico keep theirs
        g.add("Macros y botones nuevos","custom_lab","setting","Crea un botón que pulsa uno, varios a la vez o una serie en orden (macro), y se dibuja en la pantalla. Pruébalo antes de colocarlo.");
        g.add("Estilo de los botones","button_color","setting","Carga un .zip con tus dibujos de botones: guarda la plantilla, dibuja tus botones y cárgala. Los botones son blancos y negros.");
        g=controls.add("Mandos","gamepads","keyboard","");
        g.add("Mandos","gamepad_test","stick_mode","El mando conectado: probar y calibrar, su estilo y botones, sus ajustes y los de la caza, en una sola página.");
        g=controls.group("Movimiento","movement");
        g.item("Modo de palanca","stick_mode","Elige dónde comienza el movimiento táctil. Puedes fijar la palanca o hacer que siga el punto de contacto.");
        g.item("Zona muerta","dead_zone","Porcentaje central que ignora los pequeños desplazamientos del pulgar.");
        g.add("Carrera","carreraModo","movement","Elige si la carrera empieza estirando la palanca hacia el icono de correr, con su botón o con ambos. Inclinar la palanca a fondo solo camina.");
        g.add("Enganchar carrera","carreraEnganche","lock","Deja puesto el candado: la carrera sigue al levantar el dedo y la palanca marca el rumbo. Toca el corredor para soltarlo; en solo palanca, repite el gesto.");
        g.add("Inicio de carrera","carreraUmbral","stick_mode","Tramo entre la palanca y el icono de correr en el que empieza la carrera.");
        g.add("Umbral de enganche","engancheUmbral","lock","Tramo entre la palanca y el icono de correr a partir del cual queda puesto el candado.");
        g=controls.group("Botones","buttons");
        g.item("Ajustar botones","edit_hud","Tamaño, opacidad, área táctil y posición de tus botones en un solo sitio, sobre el juego. Toca un botón para ajustarlo (el panel se pone al otro lado para no taparlo) o elige Todos para cambiarlos a la vez. Sin ninguno elegido, el panel se esconde.");  // (0.0.5c: size and opacity are in it, no rows of their own)
        // (0.2.0-beta) «Botones vivos», with its animations and the charge's vibration on its page
        g.item("Botones vivos","live_buttons","Los botones de combate cambian solos según el arma, su modo y lo que acabas de hacer: el nivel de la carga, el golpe que sigue, lo que hacen mientras cubres, los medidores y las cuentas del arma. Desactivado, quedan los de siempre.");
        // (0.2.0-beta 122, Zax: «hagamos un panel donde estará ataques y en él una lista de las armas») ZaxAtaques
        g.add("Ataques","attacks","attacks","La lista de las armas y cómo ataca cada una. Gran espada: su cadena nueva en la tecla de Ataque, con tus botones vivos: Tajo cargado, que avanza con el golpe; mantenla otra vez (dos cargas), Tajo cargado absoluto: la espada se clava delante, el cazador carga su peso, se impulsa apoyado en ella, da la vuelta por encima, sigue adelante y cae en un golpe pesado, con destello de fuego, vibración y pausa de impacto. La patada va en su propio botón. Tajo horizontal, Ascendente y Bloqueo siguen en sus teclas.");
        g.item("Visibilidad de controles","clean_view","Oculta o recupera los controles táctiles. El engranaje se queda siempre en pantalla para volver a abrir el menú.");
        g=controls.group("Teclado","keyboard");
        g.item("Entrada de nombre","keyboard","El teclado del port se abre en la vista principal cuando el juego solicita texto.");
        Entry indicadores=hud.group("Indicadores","indicators");g=indicadores;
        g.item("Anclar a los bordes","hud_edges","Mantiene los indicadores en los lados de la imagen panorámica.");
        // (0.4.38) «Monstruos en el mapa» is part of the port now, on always: no switch in the menu
        g=hud.group("Distribución","edit_hud");
        g.add("Editar elementos del juego","hud_layout","edit_hud","Mueve y cambia el tamaño de las barras, el mapa y los demás indicadores durante la partida.");
        // (171, Zax: «en HUD que haya un atajo para el HUD de controles sin quitar el otro apartado de controles») the
        // button editor from the HUD section too: the same editor (ZaxRadial: hud_buttons), Controles keeps its own row
        g.add("Ajustar los botones","hud_buttons","edit_hud","Atajo a «Ajustar botones»: tamaño, opacidad y posición de tus botones sobre la escena. Es el mismo editor de Controles › Botones, que sigue en su sitio.");
        // (0.4.51, Zax approved docs/propuestas/2026-11-25-nuestra-pantalla-menus.png) the player's own places for the
        // menus the game draws on the main screen (ZaxMenuPlaces)
        g.add("Colocar los menús del juego","menu_places","edit_hud","Con un menú del juego abierto: mueve, agranda, achica u oculta cada bloque que el juego dibuja en la pantalla. El juego lo sigue dibujando y lo sigues tocando donde lo pongas. Se aplica al momento y se guarda.");
        Entry camara=controls.group("Cámara","camera");g=camara;g.item("Campo de visión","fov","Ajusta el ángulo vertical de la cámara 3D. El 100 % corresponde al encuadre original.");
        g=camara;
        g.add("Giro horizontal","camaraX","camera","Ajusta la respuesta horizontal al arrastrar en el lado derecho.");
        g.add("Giro vertical","camaraY","camera","Ajusta la respuesta vertical de la cámara.");
        g.add("Umbral del arrastre","camaraZona","target","Distancia mínima antes de que empiece a girar la cámara.");
        g=graphics.group("Color","colour");g.item("Brillo","brightness","Aclara u oscurece la imagen del juego. Cero es el valor neutro.");
        g.add("Calibrar imagen","calibration","calibration","Compara los cuadros oscuros y claros y ajusta los niveles. Mantén pulsado Ver original para comparar la escena.");
        g.item("Contraste","contrast","Ajusta la diferencia entre tonos claros y oscuros. Cero es neutro.");
        g.item("Saturación","saturation","Controla la intensidad de los colores. Cero es neutro.");
        // (0.4.46, Zax approved docs/propuestas/2026-11-24-funciones-menu.png) what the port added, its own section: each
        // with its stamp, its switch (off at the start) and a text that names the port's buttons by their pictures
        // ({name}: ZaxIconText). Their pages: ZaxRadial.functionEditor.
        g=game.add("En la caza","fn_hunt","target","");
        g.add("Recoger seguido","gather_hold","gather_hold","Mantén {gather} {carve} {mine} y sigues recogiendo, tallando o minando sin volver a pulsar.");
        g.add("Patada","kick","kick","{patada} sale en la caza con el arma enfundada y da la patada del juego, la del panel táctil.");
        // (0.0.7 prueba 404, Zax: «un mod de primera persona con interruptor en Añadidos») the engine's first_person
        g.add("Primera persona","first_person","first_person","En la caza, la cámara se pone en los ojos del cazador: ves sus manos y sus pies y todo lo que tiene delante. Mira hacia donde mueves la cámara de siempre, con los límites de una cabeza: arriba, abajo y a los lados lo necesario. Apagado, la cámara vuelve a la del juego.");
        // (0.0.7 prueba 422, Zax: «en el pueblo no se puede mover la cámara… haz un mod para que sea posible»)
        g.add("Cámara libre en el pueblo","town_camera","camera","Donde la cámara del juego no se deja mover (el pueblo, la sala de reunión y otros lugares fuera de la misión), arrastra en la zona de cámara para girarla alrededor del cazador, en tercera persona o en primera persona. Apagado, la cámara queda como la del juego.");
        // (0.0.7 prueba 419, Zax approved the page) the first person's own settings, on its page
        g.add("Amplitud de la vista","fp_fov","first_person","Abre la vista en primera persona para que entren en pantalla las manos, el arma y los pies. Normal, Amplio o Muy amplio.");
        g.add("Movimiento de cabeza","fp_shake","first_person","Cuánto se sacude la vista con la cabeza del cazador al caminar, correr o golpear. Al 100 % se ve todo su movimiento; más bajo, la vista es más tranquila.");
        g.add("Mirada libre","fp_free","first_person","Arrastra la cámara para mirar alrededor desde los ojos del cazador, sin cortar el movimiento de su cabeza.");
        g.add("Volver la mirada al correr","fp_return","first_person","Al moverte sin tocar la cámara, la mirada regresa al frente: Nunca, Suave o Rápido.");
        g.add("Altura de los ojos","fp_eye","first_person","Sube o baja los ojos del cazador, para cascos altos o bajos.");
        g.add("Tercera persona al fijar","fp_lock_third","first_person","Mientras fijas a un monstruo, vuelve la cámara del juego; al soltar el fijado, regresa la primera persona.");
        g.add("Canciones del cuerno","horn_songs","horn_songs","Con un cuerno de caza en la misión, sus canciones a la derecha, bajo el mapa: sus notas, su nombre y las que vas tocando encendidas; en verde la que tiene su efecto activo.");
        // (0.4.59, Zax) the port's own health and stamina bars in place of the game's, with their three looks
        // (171, Zax: «la barra de vida de los monstruos, ponerlos en funciones adicionales, y con su interruptor») the
        // monsters' bars (the engine's monster_health_bar: on unless turned off; zax_caza.cpp draws them)
        g.add("Barra de vida de los monstruos","monster_health_bar","vitals_bars","En la misión, la vida de cada monstruo grande, dibujada por el port. Su lugar y su tamaño se cambian en HUD › «Editar elementos del juego». Apagado, no se dibuja.");
        g.add("Barra de vida","vitals_bars","vitals_bars","En la misión, tu vida y tu estamina dibujadas por el port en el lugar de las del juego. Tipo de barra (Estilo Rise o Estilo Wilds) y sus efectos.");
        // (0.2.0-beta, Zax: «crea una opción donde va la barra de vida, a su abajo barra de objetos… para activar y
        // desactivar, intégralo») the item selection with MHXX's pieces, off at the start
        g.add("Barra de objetos","xx_items","xx_items","En la caza, desliza desde un extremo de la barra de objetos: se despliega la tira con tu bolsa y el objeto que queda al centro pasa a la barra al soltar. Con las piezas doradas del estilo XX, ya incluidas. Viene desactivada.");
        // (Zax: «ahí quiero ver el añadido del menú radial que tenemos») the port's item wheel («Rueda de objetos», key
        // wheel) moved here under the bar, named «Menú radial»; the MHXX pieces and the four wheels, a switch on its page
        g.add("Fijar objetivo","lock_mode","target","El botón redondo de fijar, en la caza. «Del port»: la cámara sigue al monstruo fijado y a la parte que elijas. No apunta sola: los disparos salen hacia donde mira el cazador, y un golpe solo se gira hacia la parte fijada cuando atacas de cerca. «Clásico»: un toque hace lo de la consola, un pulso corto de L, sin la fijación del port.");
        // (171, Zax: «ponlo como función adicional para activar esa mecánica o no»)
        g.add("Beber en marcha","drink_walk","fn_hunt","Con una poción o comida, el cazador puede caminar o correr mientras la toma. La bebida dura lo mismo que en el juego. Apagado, se queda quieto como en el juego original.");
        g.add("Menú radial","wheel","wheel","Mantén {rueda} en la caza: salen tus ocho objetos alrededor del dedo; desliza hasta uno y suelta para usarlo (si llevas el arma fuera, primero la envaina). Solo salen los objetos que tienes: una casilla cuyo objeto no llevas queda vacía. Con mando, mantener el hombro izquierdo (L1 / LB) la abre y la palanca derecha elige. En su página: el tipo de rueda (Integrado o Estilo XX, con sus piezas ya incluidas), cuatro presets con nombre y sus ocho objetos de tu bolsa o tu baúl.");
        // (135, Zax: «el filo de Rise… que esté para activar y quitar filo de arma»; 171: «el filo de World se quita para siempre»)
        g.add("Filo del arma","weapon_sharpness","weapon_sharpness","Cambia el medidor de filo del juego por el del port: Filo Rise, una barra de filo inspirada en Monster Hunter Rise. Apagado, vuelve el medidor del juego.");
        g.add("Cámara suave","smooth_camera","smooth_camera","Al deslizar en la zona de cámara, y con la palanca derecha de un mando, gira suave y en cualquier dirección. Siempre activa.");
        g=game.add("En el pueblo","fn_town","map","");
        // (0.0.6, Zax: «el árbol de armas se quita y se elimina») its row removed: the Smithy shows the game's own list
        g.add("Armadura superpuesta","layered_gear","layered_gear","En el pueblo sale {capas}: cada pieza que llevas puede verse como otra de las tuyas, o sin pieza. Las estadísticas son las de tu equipo; los demás jugadores ven tu equipo real.");
        g.add("Materiales raros","rare_exchange","rare_exchange","En el pueblo sale {materiales}: entregas materiales comunes de un monstruo y recibes uno raro en tu cofre.");
        g=game.add("Diálogos y escenas","fn_talk","chat","");
        g.add("Diálogo rápido","talk_fast","talk_fast","En una conversación sale {dialogo-rapido}: mientras lo mantienes, el texto pasa solo; al final del mensaje espera a que lo cierres tú.");
        g.add("Saltar la presentación","skip_intro","skip_intro","{saltar} también salta la entrada del monstruo cuando el juego lo permite. Siempre activo.");
        g=game.group("Mods","mods");
        g.add("Gestionar mods","manage_mods","mods","Añade modificaciones con el navegador del port y revisa su activación, orden y conflictos.");
        g=game.group("Texturas","textures");
        g.add("Paquetes de texturas","texture_packs","textures","Marca en el navegador del port las carpetas de texturas y el motor las lee en su sitio, sin copiarlas. Elige qué carpetas de cada paquete se usan y su prioridad; se aplica al momento.");
        g=game.add("Partidas","saves","folder","");
        g.add("Gestionar partidas","manage_saves","folder","Tu partida y sus copias con icono, nombre y descripción. Importa y exporta con el navegador del port, haz copias, restaura o borra; los cambios de la partida en uso se aplican al volver a abrir el juego.");
        // (0.4.46, Zax) what the port added from other mods is the port's own now: Menú › Funciones, not here
        g=system.group("Sonido","mix");g.item("Volumen del juego","volume","Ajusta el volumen de la mezcla del juego en este dispositivo.");
        g.item("Reverberación","reverb","Activa el efecto de reverberación del procesador de audio.");
        g=network.group("Red y servidores","network");
        g.add("Red y servidores","net_room","network","Enciende o apaga la red, mira los servidores con su gente y su ping, y entra en una sala con un toque.");
        g.add("Indicador de red","net_hud","network","Muestra la red junto a la hora: en blanco cuando estás en línea, en verde dentro de una sala con su gente y su ping, y tachada con la red apagada.");
        g.item("Estado de conexión","network","Muestra el transporte activo y la validación de Internet que informa Android.");
        g=network.group("Chat","chat");
        // (0.4.68, Zax: «chat B») the room's chat: a column at the right of the game, with quick replies (ZaxChat)
        g.add("Chat de la sala","room_chat","chat","Abre el chat a la derecha del juego: los mensajes de la sala, respuestas rápidas y la barra para escribir. El juego sigue a su lado.");
        // (0.4.72, Zax: «chat de voz», his choice B) the room's voice with the microphone open (ZaxVoz, zax_voz.cpp)
        g.add("Chat de voz","voice_chat","chat","Habla con tu sala con el micro abierto: tu voz sale solo cuando hablas, y un toque en «Micro abierto» la silencia. Solo se oyen quienes juegan con este port y tienen el chat de voz encendido. Mejor con audífonos.");
        g.add("Esperar al jugador que se traba","net_sync","network","Si otro jugador del port se traba un momento, tu juego lo espera en vez de dejarlo atrás. Viene apagado: en salas lejanas hace esperar al juego.");
        Entry menu=system;
        g=menu.group("Capturas","camera");
        g.add("Captura de pantalla","capture_scene","camera","Guarda la escena actual en un PNG dentro de las capturas de la app.");
        g.add("Incluir controles","capture_controls","controls","Incluye los controles táctiles del port en el PNG del juego.");
        Entry pantalla=hud.group("Pantalla","screen");g=pantalla;
        g.add("Mostrar pantalla inferior","original_panel","screen","Muestra u oculta el panel táctil original manteniendo los controles propios del port.");
        g.add("Orientación","orientation","gyro","Elige el sentido horizontal de la ventana. Automática sigue la orientación que pide el juego.");
        g=pantalla;  // (135: one «Pantalla», the screen's own rows together)
        g.add("Pantalla encendida","keep_awake","brightness","Activa una solicitud adicional para mantener encendida la pantalla durante el juego. Desactivada sigue el comportamiento normal del juego y de Android.");
        g.add("Frecuencia de pantalla","display_rate","frame_pacing","Solicita un modo de refresco disponible con la resolución actual. Android decide la frecuencia efectiva.");
        g=indicadores;  // (the screen's own: battery, temperature, the time)
        g.add("Batería","battery_hud","battery","Muestra el porcentaje de batería que comunica Android en la escena.");
        g.add("Temperatura de batería","battery_temp","temperature","Muestra los grados comunicados por el sensor de la batería. Aparece un guion si el dispositivo no ofrece el dato.");
        g.add("Hora","clock_hud","clock","Muestra la hora local con el formato de hora del dispositivo.");
        g.add("Posición del bloque","telemetry_corner","edit_hud","Selecciona la esquina de los indicadores de hora, batería y red.");
        g=menu.group("Apariencia y respuesta","controls");
        g.add("Mostrar Rápidos","quick_menu","quick","Pon «Rápidos» al inicio del menú con tus ajustes fijados. Mantén pulsado un ajuste en cualquier apartado para fijarlo o quitarlo (hasta 8). Apagado, el menú empieza en Red.");
        // (0.0.5c review) «Posición del menú» gone: the menu fills the whole screen since 308 (C2), it has no edge to anchor to
        g.add("Animaciones reducidas","reduce_fx","motion","Desactiva la animación de foco de este menú.");
        g.add("Vibración de navegación","menu_haptics","vibration","Elige la respuesta háptica de navegación en este menú. Respeta los ajustes hápticos de Android.");
        // (0.4.39) not in a private test build (ZaxBuild.PRUEBA_PRIVADA, Zax 24/11): back in any build that is shared
        if(!ZaxBuild.PRUEBA_PRIVADA){
            g=menu.group("Acerca de","info");
            g.item("Créditos y licencias","credits","Consulta la autoría y las licencias de los componentes del port.");
        }
        Entry bench=system;
        g=bench.group("Escritura","keyboard");
        g.add("Probar teclado","keyboard_preview","keyboard_preview","Prueba las teclas sin cambiar el nombre del cazador.");
        // (0.4.39) the log of this session and the two before, to send without a cable (beta 0.1.0, Zax: «no quiero que
        // nada se genere en txt»: to the clipboard, no file)
        g=bench.group("Registro","folder");
        g.add("Registro detallado","log_detail","folder","Apagado, el registro guarda solo errores, avisos y el resumen de cada minuto, y el teléfono trabaja menos. Enciéndelo cuando te pidan un registro completo para revisar un problema.");
        g.add("Copiar registro","save_log","folder","Copia el final del registro de esta sesión y de las dos anteriores para pegarlo donde quieras. No crea archivos. Solo texto de la app.");
        // the order of Gráficos y rendimiento's groups: the picture first, then the pace, then the screen and the HUD
        order(graphics,"Calidad","Iluminación","Sombras","Enfoque y movimiento","Color","Presentación","Pantalla","Indicadores","Distribución");
        ZaxMenuArtNames.name(root);
        // (0.2.0-beta 151, Zax: «Red, HUB, Pantalla, Gráficos, Controles, Añadidos, Sistema, Sonido, Partida, Mod, Textura,
        // Extra», docs/propuestas/2026-12-03-menu-12-secciones.png) the twelve sections: every row as it was (its key, its
        // text, its picture), each in the place of what it does; «Extra» with the project's community links
        regroup();
        for(int c=0;c<root.children.size();c++){Entry cat=root.children.get(c);if(cat==quick)continue;
            for(Entry grp:cat.children)for(Entry e:grp.children)if(!byKey.containsKey(e.key))byKey.put(e.key,e);}
        if(quick!=null){quick.art="quick";quickGroup.art="quick";setPinned(pinned);}
        reset();
    }
    /** Sections, then each group as {name, picture, row names...}; the rows are the ones built above, found by name. */
    private static final Object[][] LAYOUT={
        {"Red","network","network",new String[][]{
            {"Red y servidores","net_room","Red y servidores","Indicador de red","Estado de conexión"},
            {"Chat","room_chat","Chat de la sala","Chat de voz","Esperar al jugador que se traba"}}},
        {"HUD","hud","hud",new String[][]{
            {"Indicadores","indicators","Contador de FPS","Hora","Batería","Temperatura de batería","Posición del bloque","Anclar a los bordes"},
            {"Distribución","layout","Editar elementos del juego","Colocar los menús del juego","Mostrar pantalla inferior"},  // (0.0.4: the menus' placing screen in HUD, not lost in Sistema › Otros)
            {"Botones","buttons","Ajustar los botones"}}},  // (171: the shortcut to the button editor)
        {"Pantalla","screen","screen",new String[][]{
            {"Imagen","colour","Brillo","Calibrar imagen","Contraste","Saturación"},
            {"Dispositivo","screen_group","Orientación","Pantalla encendida","Frecuencia de pantalla"}}},
        {"Gráficos","graphics","graphics",new String[][]{
            {"Gráficos","quality","Sincronización vertical","Límite de FPS","Calidad gráfica","Resolución interna","Resolución dinámica"},
            {"Escalado y bordes","antialiasing","Escalado suave","Nitidez del escalado","Suavizado de bordes","Pulido de bordes","Reconstrucción de bordes","Trama de color"},
            {"Sombras","shadow_group","Intensidad","Resolución","Bordes"},
            {"Efectos","lighting","Resplandor","Distorsión por calor","Desenfoque de movimiento","Profundidad de campo","Desenfoque radial"},
            {"Estilo visual","facet_style","Relieve 3D","Acabado low poly"}}},
        {"Controles","controls","controls",new String[][]{
            {"Tipo de control","controls","Elegir tipo","Mandos"},
            {"Botones","buttons","Ajustar botones","Estilo de los botones","Visibilidad de controles","Macros y botones nuevos"},
            {"Combate","fn_hunt","Botones vivos","Ataques","Patada"},
            {"Objetos","xx_items","Recoger seguido"},
            {"Movimiento","movement","Modo de palanca","Zona muerta","Carrera","Enganchar carrera","Inicio de carrera","Umbral de enganche"},
            {"Cámara","camera_drag","Campo de visión","Giro horizontal","Giro vertical","Umbral del arrastre","Cámara suave"},
            {"Teclado","keyboard","Entrada de nombre","Probar teclado"}}},
        // (171, Zax, 6-12: «en el menú, en Añadidos va Barra de objetos y Barras de caza») the hunt's bars (from HUD) and
        // the item bar (from Controles › Objetos) are things the port adds: with the other additions
        {"Añadidos","functions","functions",new String[][]{
            {"Barras de caza","vitals_bars","Barra de vida","Barra de vida de los monstruos","Filo del arma","Canciones del cuerno"},
            {"Fijar objetivo","fn_hunt","Fijar objetivo"},
            {"Beber en marcha","fn_hunt","Beber en marcha"},
            {"Primera persona","first_person","Primera persona","Amplitud de la vista","Movimiento de cabeza","Mirada libre",
             "Volver la mirada al correr","Altura de los ojos","Tercera persona al fijar"},  // (0.0.7 prueba 404, 419)  // (171)  // (171, 6-12: its own setting: the port's lock or a pulse of L)
            {"Menú radial","wheel","Menú radial"},  // (171, 6-12: its colour, its size and the item box's switch are on its page)
            {"Pueblo","fn_town","Cámara libre en el pueblo"}}},  // (0.0.6: «Árbol de armas» removed; a group left empty is not shown)
        {"Sistema","more","more",new String[][]{
            {"Capturas","captures","Captura de pantalla","Incluir controles"},
            {"Menú","appearance","Mostrar Rápidos","Animaciones reducidas","Vibración de navegación"},
            {"Registro","log","Registro detallado","Copiar registro"},
            {"Acerca de","info","Créditos y licencias"}}},
        {"Sonido","sound","sound",new String[][]{
            {"Sonido","mix","Volumen del juego","Reverberación"}}},
        {"Partida","saves","saves",new String[][]{
            {"Partidas","saves","Gestionar partidas"}}},
        {"Mod","mods","mods_group",new String[][]{
            {"Mods","mods_group","Gestionar mods"}}},
        {"Textura","textures","packs",new String[][]{
            {"Texturas","packs","Paquetes de texturas"}}},
        {"Extra","extra","room",new String[][]{
            {"Comunidad","room"}}}};
    /** (171, Zax, 6-12-2026: «se quita del menú pero no sus funciones, ya que lo estaremos corrigiendo más adelante: la
     *  barra de objetos, materiales raros y la armadura superpuesta, diálogos rápidos, saltar presentación») Rows that
     *  are out of the menu for now: what each does stays as the player left it; only its row is not shown (nor in
     *  «Sistema › Otros», nor in «Rápidos»). */
    private static final java.util.Set<String> FUERA_DEL_MENU=new java.util.HashSet<>(java.util.Arrays.asList(
        "Barra de objetos","Materiales raros","Armadura superpuesta","Diálogo rápido","Saltar la presentación"));
        // (0.0.3, Zax: «trae de nuevo el hub de interfaz con el que sacamos la pantalla inferior, quiero corregir muchas
        // cosas») «Colocar los menús del juego» is back in the menu (171 had taken its row out)
    /** (151) The project's pages, in «Extra › Comunidad»: name, key, picture, address, text. */
    static final String[][] LINKS={
        {"Facebook · ProjectZax","link_facebook","comunidad_facebook","https://www.facebook.com/profile.php?id=61596238375162",
            "Abre la página de ProjectZax en Facebook: novedades, videos y versiones nuevas."},
        {"Canal de WhatsApp","link_whatsapp","comunidad_whatsapp","https://whatsapp.com/channel/0029VbDl1fa7T8bOPMjdA60p",
            "Abre el canal de WhatsApp de ProjectZax para recibir los avisos."},
        {"GitHub · MH4U-Project Zax","link_github","comunidad_github","https://github.com/ZaxParra22/MH4U-Project-Zax",
            "Abre el código del port (GPL) y sus versiones en GitHub."},
        // (0.0.7 prueba 423, Zax: «creé Ko-fi», with its icon)
        {"Ko-fi · ProjectZax","link_kofi","comunidad_kofi","https://ko-fi.com/projectzax",
            "Abre la página de ProjectZax en Ko-fi para apoyar el proyecto."}};
    static String linkOf(String key){for(String[] l:LINKS)if(l[1].equals(key))return l[3];return null;}
    private void regroup(){
        java.util.Map<String,Entry> rows=new java.util.LinkedHashMap<>();
        for(Entry cat:root.children){if(cat==quick)continue;for(Entry grp:cat.children)for(Entry e:grp.children)rows.putIfAbsent(e.name,e);}
        // (0.0.6, Zax: «lo que te mencioné quita del menú, se siguen mostrando esas opciones») out of the menu before the
        // sections take their rows: removed after them, a row a section named was already in it and stayed
        rows.keySet().removeAll(FUERA_DEL_MENU);
        // (0.0.6, Zax: «Colocar los menús del juego: eso se quita pero no se elimina») out of the menu in every build; its
        // code stays (ZaxMenuPlaces), and a published build keeps the base's places (ZaxMigraciones.lugaresDeLaBase)
        // (0.0.6 prueba 350, Zax: «android con el colocar menu del juego el que ocultamos, quiero hacer unas correcciones»)
        // back in a test build (debuggable, for Zax), where his own places are kept; a published one still leaves it out
        if(!ZaxBuild.depurable)rows.remove("Colocar los menús del juego");
        List<Entry> sections=new ArrayList<>();
        if(quick!=null)sections.add(quick);
        for(Object[] sec:LAYOUT){
            Entry section=new Entry((String)sec[0],(String)sec[1],(String)sec[1],"");section.art=(String)sec[2];
            for(String[] g:(String[][])sec[3]){
                Entry group=new Entry(g[0],g[1],g[1],"");group.art=g[1];
                for(int i=2;i<g.length;i++){Entry e=rows.remove(g[i]);if(e!=null)group.children.add(e);}
                if("Comunidad".equals(g[0]))for(String[] l:LINKS){Entry e=group.add(l[0],l[1],"network",l[4]);e.art=l[2];}
                if(!group.children.isEmpty())section.children.add(group);
            }
            if(!section.children.isEmpty())sections.add(section);
        }
        rows.keySet().removeAll(FUERA_DEL_MENU);  // (171: out of the menu for now, not lost by mistake)

        // (whatever a later version adds and this list doesn't name yet: never lost, in Sistema › Otros)
        if(!rows.isEmpty())for(Entry sec:sections)if("Sistema".equals(sec.name)){
            Entry others=new Entry("Otros","more","more","");others.art="more";others.children.addAll(rows.values());sec.children.add(others);
        }
        root.children.clear();root.children.addAll(sections);
    }
    private static void order(Entry parent,String... names){
        List<Entry> sorted=new ArrayList<>();
        for(String n:names)for(Entry e:parent.children)if(e.name.equals(n)&&!sorted.contains(e))sorted.add(e);
        for(Entry e:parent.children)if(!sorted.contains(e))sorted.add(e);
        parent.children.clear();parent.children.addAll(sorted);
    }
    /** Whether a setting can be pinned: any row with its own key but the ones that only open a screen of the menu. */
    boolean pinnable(String key){return byKey.containsKey(key)&&!QUICK_HELP.equals(key)&&!"quick_menu".equals(key);}
    boolean hasQuick(){return quick!=null;}
    boolean inQuick(){return quick!=null&&selected[0]==0;}
    /** «Rápidos»'s rows again: copies of the pinned settings, each with its picture; one help row when there is none. */
    void setPinned(List<String> pinned){
        if(quickGroup==null)return;
        quickGroup.children.clear();
        for(String k:pinned){Entry o=byKey.get(k);if(o==null||quickGroup.children.size()>=QUICK_MAX)continue;
            Entry c=quickGroup.add(o.name,o.key,o.icon,o.detail);c.art=o.art;}
        if(quickGroup.children.isEmpty()){
            Entry h=quickGroup.add("Mantén pulsado un ajuste para fijarlo",QUICK_HELP,"quick",
                "Mantén pulsado cualquier ajuste del menú y queda fijado aquí con su estrella. Caben 8. Para quitarlo, mantenlo pulsado otra vez.");
            h.art="quick";
        }
        if(selected[0]==0){int n=values(2).size();if(selected[1]!=0)selected[1]=0;if(selected[2]>=n)selected[2]=Math.max(0,n-1);}
    }
    /** The key's place outside «Rápidos» (its own section), or in it when it is only there. */
    /** (0.0.5c, Zax's guide) the section a setting is in (outside «Rápidos»), and the name of a section or a setting. */
    String sectionOf(String key){
        for(Entry cat:root.children){if(cat==quick)continue;
            for(Entry g:cat.children)for(Entry e:g.children)if(e.key.equals(key))return cat.key;}
        return null;
    }
    String nameOf(String key){
        for(Entry cat:root.children){if(cat.key.equals(key))return cat.name;
            for(Entry g:cat.children)for(Entry e:g.children)if(e.key.equals(key))return e.name;}
        return null;
    }
    int sectionIndex(String key){
        for(int c=0;c<root.children.size();c++)if(root.children.get(c).key.equals(key))return c;
        return -1;
    }
    boolean followOutside(String key){
        for(int c=0;c<root.children.size();c++){
            if(root.children.get(c)==quick)continue;
            List<Entry> groups=root.children.get(c).children;
            for(int g=0;g<groups.size();g++)for(int i=0;i<groups.get(g).children.size();i++){
                if(groups.get(g).children.get(i).key.equals(key)){choose(0,c);choose(1,g);choose(2,i);return true;}
            }
        }
        return false;
    }
    List<Entry> values(int level){
        if(level==0)return root.children;
        if(level==1)return root.children.get(selected[0]).children;
        return values(1).get(selected[1]).children;
    }
    boolean follow(String key){
        for(int c=0;c<root.children.size();c++){
            List<Entry> groups=root.children.get(c).children;
            for(int g=0;g<groups.size();g++)for(int i=0;i<groups.get(g).children.size();i++){
                if(groups.get(g).children.get(i).key.equals(key)){
                    choose(0,c);choose(1,g);choose(2,i);return true;
                }
            }
        }
        return false;
    }
    void reset(){follow("quality_profile");}
    int at(int level){return selected[level];}
    Entry focus(int level){return values(level).get(selected[level]);}
    void choose(int level,int index){
        int safe=Math.max(0,Math.min(index,values(level).size()-1));
        if(selected[level]==safe)return;
        selected[level]=safe;
        for(int i=level+1;i<3;i++)selected[i]=0;
    }
    int first(int level){
        return Math.max(0,Math.min(at(level)-1,values(level).size()-4));
    }
    int visible(int level){return Math.min(4,values(level).size());}
}
