'use strict';
// (Motor Zax 0.4.64, Zax: «un botón sutil para cambiar de idioma e implementa el inglés») El idioma del lanzador: el
// español en que están escritas las páginas, o el inglés. Este archivo pasa a inglés lo que la página muestra, también
// lo que archivo.js escribe después (un MutationObserver), y devuelve el español cuando el jugador vuelve a él. La
// elección se guarda (zax-idioma); la primera vez manda el idioma del teléfono. Un par «ES · EN» discreto, junto al tema.
(() => {
  const EN = {
    'Igual en cualquier celular': 'The same on every phone', 'Los menús, el HUD y los botones quedan en el mismo lugar que en la distribución oficial, en cualquier tamaño de pantalla: en las más angostas se ven un poco más pequeños y nada se corta ni se encima; en las más anchas, lo de los costados va a los bordes. Siempre llena la pantalla, sin bordes negros.': 'The menus, the HUD and the buttons stay where the official layout puts them, on any screen size: on narrower screens they look a little smaller and nothing is cut or overlaps; on wider ones, what is at the sides goes to the edges. It always fills the screen, with no black bars.', 'Sin golpes dirigidos solos': 'No self-aimed blows', 'La cámara puede seguir al monstruo, pero tus ataques ya no giran solos hacia él: el cazador golpea hacia donde lo mandas. El disparo del arco tampoco se dirige solo.': "The camera can follow the monster, but your attacks no longer turn to it by themselves: the hunter strikes where you send him. The bow's shot is not aimed by itself either.", 'Cámara más ágil en misión': 'Quicker camera in quests', 'Al arrastrar la cámara mientras te mueves en una misión, gira un poco más rápido.': 'Dragging the camera while you move in a quest turns it a little faster.', 'Distribución de fábrica al día': 'Factory layout updated', '150 bloques de los menús del juego, colocados como en la distribución oficial.': "150 blocks of the game's menus, placed as in the official layout.",
    'Créditos': 'Credits', 'Créditos y licencias': 'Credits and licences', 'Cerrar': 'Close',
    'Créditos completos de Project ZAX': 'Project ZAX full credits',
    'La app y su Motor Zax son de Zax. El motor corre el juego sobre el runtime nativo y el recompilador estático de MH4UltimateDC (CompaLarios18 y colaboradores), que traen partes de Azahar y Citra. Lo que el motor necesita y MH4UltimateDC aún no tiene (las pantallas desde el renderer, la RomFS de tus archivos) es de Zax. Versión modificada, no oficial.':
      'The app and its Motor Zax are Zax\'s. The engine runs the game on the native runtime and the static recompiler of MH4UltimateDC (CompaLarios18 and contributors), which carry parts of Azahar and Citra. What the engine needs and MH4UltimateDC doesn\'t have yet (the screens from the renderer, the RomFS from your files) is Zax\'s. Modified version, not the official one.',
    'Créditos completos de MH4U-Project Zax': 'MH4U-Project Zax full credits',
    // index.html
    'Archivos del juego': 'Game files', '☼ Claro': '☼ Light', '☾ Oscuro': '☾ Dark', 'Tema': 'Theme',
    'Ubicación': 'Location', 'Volver': 'Back', 'Subir un nivel': 'Up one level',
    'Ninguna carpeta seleccionada': 'No folder selected', 'Ubicaciones': 'Locations', 'Cancelar': 'Cancel',
    '＋ Añadir carpeta': '＋ Add folder', 'Acceso al teléfono': 'Phone access', 'Almacenamiento interno': 'Internal storage', 'Todo en la pantalla principal': 'Everything on the main screen', 'La pantalla inferior pasa a la principal: el mapa, los objetos, Ayuda y Solo/multijugador van por separado y cada uno se coloca donde quieras.': 'The bottom screen moves to the main one: the map, the items, Help and Solo/multiplayer each go apart and each one goes where you want.', 'Menú nuevo a toda la pantalla': 'New full-screen menu', 'Categorías, ajustes por subgrupos y una descripción grande. Un toque dice qué hace y el segundo lo abre; los valores se cambian en la misma fila, con Aplicar, Descartar y un aviso si sales sin aplicar.': 'Categories, settings in subgroups and a large description. One tap tells what it does and the second opens it; values change in the same row, with Apply, Discard and a warning if you leave without applying.', 'Asistente de ajustes y Reporte': 'Settings assistant and Report', 'Zax te guía paso a paso con un globo, en tiempo real. En Reporte describes un problema, sacas una captura o pones una imagen, y dibujas sobre ella.': 'Zax guides you step by step with a speech bubble, in real time. In Report you describe a problem, take a screenshot or put an image, and draw on it.', 'Menús del juego al tacto': 'Game menus by touch', 'El baúl, las tiendas, la forja y los demás menús responden al toque en toda la casilla, con flechas de página y botones en pantalla. El primer toque responde, puedes tocar seguido y al salir y volver a entrar; el Sí / No de guardar también va al toque.': 'The item box, the shops, the forge and the other menus answer a tap on the whole cell, with page arrows and on-screen buttons. The first tap answers, you can tap again and again, also after leaving and coming back; the save\'s Yes / No answers a tap too.', 'Mandos': 'Controllers', 'Probar mando a pantalla completa, ajuste automático, símbolos de PlayStation, Xbox o Nintendo, el menú se maneja con el mando y Select + Start abre el menú del port.': 'Full-screen controller test, automatic tuning, PlayStation, Xbox or Nintendo symbols, the menu works with the controller and Select + Start opens the port\'s menu.', 'Zax Control y Control básico': 'Zax Control and Basic control', 'Dos tipos de controles, cada uno con su distribución. «Ajustar botones» reúne tamaño, opacidad y posición en un solo panel que nunca tapa el botón, con guías para alinear.': 'Two control types, each with its own layout. «Adjust buttons» brings size, opacity and position together in one panel that never covers the button, with guides to line them up.', 'Calidad para cada teléfono': 'Quality for every phone', 'Ocho niveles, de ×0.75 a ×3, repartidos en la escala de tu teléfono y según su gráfica (Adreno, Mali, Immortalis, PowerVR, Xclipse o Maleoon), con FPS según tu pantalla (30, 60, 90 o 120) y un aviso sobre FPS, calor y calidad.': 'Eight levels, from ×0.75 to ×3, spread over your phone\'s scale and by its GPU (Adreno, Mali, Immortalis, PowerVR, Xclipse or Maleoon), with FPS by your screen (30, 60, 90 or 120) and a notice about FPS, heat and quality.', 'Beber en marcha': 'Drinking on the move', 'Usar un objeto corriendo o con la carrera bloqueada ya no te frena: si caminas, camina; si corres, corre, sin pausas, y las piernas se quedan quietas si no te mueves.': 'Using an item while running or with the run locked no longer stops you: walk and it walks, run and it runs, with no pauses, and the legs stay still if you don\'t move.', 'Launcher guiado': 'Guided launcher', 'Eliges cómo jugar (sin recompilar o recompilando) y los pasos te marcan con partículas qué tocar. Juego solo .cci y update solo .cia; la tarjeta SD y las memorias USB aparecen en Ubicaciones.': 'You choose how to play (without recompiling or recompiling) and the steps mark with sparks what to tap. Game .cci only and update .cia only; the SD card and USB memories show in Locations.', 'Inicio directo': 'Straight to play', 'Con todo instalado, el launcher abre con el logo y «Jugar»; abajo, Novedades, Actualizar, Copiar registro y Enviar reporte.': 'With everything installed, the launcher opens with the logo and «Play»; below, News, Update, Copy the log and Send report.', 'Arco y ballestas': 'Bow and bowguns', 'Apuntar arriba y abajo ya no está invertido. Mientras apuntas o disparas puedes deslizar el dedo a otro botón y combinarlos.': 'Aiming up and down is no longer inverted. While you aim or shoot you can slide your finger to another button and combine them.', 'Distribución oficial': 'Official layout', 'Las piezas del juego en la pantalla principal y los bloques de sus menús vienen colocados igual para todos, con los botones, accesos rápidos y campo de visión (100 %) de fábrica.': 'The game\'s pieces on the main screen and its menu blocks come placed the same for everyone, with the factory buttons, quick settings and field of view (100 %).', 'Más estable': 'More stable', 'Revisión completa: sin fugas de memoria ni procesos que quedaban activos, sin seguimiento de recursos en segundo plano, bordes rectos en blanco y negro y todo en español e inglés.': 'Full review: no memory leaks or processes left running, no resource tracking in the background, straight edges in black and white and everything in Spanish and English.', 'Carpeta': 'Folder', 'Update': 'Update', 'Juego': 'Game', 'Sin recompilar': 'Without recompiling', 'Ahora no': 'Not now', 'Enviar reporte': 'Send report', 'Donar': 'Donate', 'Primera persona': 'First person', 'En Añadidos › Primera persona ves la caza desde los ojos del cazador: la vista sigue su cabeza al correr, rodar y golpear, y se ven sus manos, brazos y armadura. Seis ajustes, cada uno con su Restablecer.': 'In Add-ons › First person you see the hunt through the hunter\'s eyes: the view follows his head as he runs, rolls and strikes, and his hands, arms and armour show. Six settings, each with its own Reset.', 'Cámara libre en el pueblo': 'Free camera in town', 'En Añadidos › Pueblo, donde el juego no deja girar la cámara, ahora la giras con el dedo, en tercera o en primera persona.': 'In Add-ons › Town, where the game does not let the camera turn, you now turn it with your finger, in third or first person.', 'Un toque es un toque': 'A tap is a tap', 'En los menús del juego cada toque es una pulsación, aunque el dedo se quede: el primero elige y el segundo avanza. Las flechas verdes, también las de la encargada, pasan de página como la cruceta izquierda y derecha.': 'In the game\'s menus each tap is one press, however long the finger stays: the first one chooses and the second goes ahead. The green arrows, the Guildmarm\'s too, turn the page as the cross\'s left and right do.', 'Arena y Herrería al tacto': 'Arena and Smithy by touch', 'En la Arena eliges el equipo tocando cada botón y cada arma. En la Herrería, sus piezas de la pantalla inferior pasan a la principal, con X e Y junto a los avisos del juego, sin fondo naranja y el arma dentro de su recuadro.': 'At the Arena you choose the equipment by tapping each button and each weapon. At the Smithy its bottom-screen pieces come to the main one, with X and Y beside the game\'s hints, no orange backdrop and the weapon inside its frame.', 'Menú radial': 'Radial menu', 'Sin consumibles infinitos. Con «Usar objetos del baúl», en el pueblo, el menú avisa cuando un objeto sale del baúl y cuántos quedan.': 'No infinite consumables. With «Use items from the item box», in town, the menu tells you when an item comes out of the box and how many are left.', 'Beber en marcha': 'Drinking on the move', 'El cazador avanza mientras bebe solo si empezó a beber corriendo; caminando, bebe en su sitio.': 'The hunter moves while drinking only if he began drinking on the run; walking, he drinks where he stands.', 'Salir y Reiniciar': 'Leave and Restart', 'En el menú, encima de Reporte, «Salir» y «Reiniciar» preguntan antes si guardaste tu partida. Al restaurar una partida o cambiar las texturas, un aviso te ofrece reiniciar para cargarlas.': 'In the menu, over Report, «Leave» and «Restart» ask first whether you saved your game. When you restore a save or change the textures, a notice offers to restart to load them.', 'Distribución de fábrica nueva': 'New factory layout', 'Los 147 bloques de los menús del juego y el botón de fijar vienen colocados como en la distribución oficial. El chat y el micrófono se mueven en cuanto los arrastras; el chat es más oscuro y su teclado va delante.': 'The 147 blocks of the game\'s menus and the lock button come placed as in the official layout. The chat and the microphone move as soon as you drag them; the chat is darker and its keyboard goes in front.', 'Apoya el proyecto': 'Support the project', '«Donar» en el inicio, sobre «Enviar reporte», y Ko-fi en Extra › Comunidad, para apoyar a ProjectZax.': '«Donate» on the start screen, over «Send report», and Ko-fi in Extra › Community, to support ProjectZax.', 'Más estable': 'More stable', 'Fuera los registros de medición de las pruebas: el registro solo guarda avisos, errores y resúmenes.': 'The test builds\' measures are out of the log: it keeps only warnings, errors and summaries.', 'Juego (.cci)': 'Game (.cci)', 'Update (.cia)': 'Update (.cia)', 'Juego .cci': 'Game .cci', 'Update .cia': 'Update .cia', 'Archivos ya preparados: .so + .id': 'Files already prepared: .so + .id', 'Con tu juego .cci y el update .cia': 'With your .cci game and the .cia update', '¿Cómo quieres jugar?': 'How do you want to play?', 'Elige una vez y te guío paso a paso. Puedes cambiarlo después, junto a los pasos.': 'Choose once and I will guide you step by step. You can change it later, beside the steps.', 'Hay una versión nueva: actualiza la app antes de jugar.': 'A new version is out: update the app before playing.', 'Toca «Ubicaciones» y abre la carpeta donde está tu copia (también en la tarjeta SD).': 'Tap «Locations» and open the folder with your copy (the SD card too).', 'Toca «Añadir archivo».': 'Tap «Add file».', 'Toca tu juego (.cci).': 'Tap your game (.cci).', 'Toca el update (.cia).': 'Tap the update (.cia).', 'Toca la biblioteca (.so).': 'Tap the library (.so).', 'Toca su identidad (.id).': 'Tap its identity (.id).', 'Busca tu juego (.cci): ábrelo desde «Ubicaciones», también en la tarjeta SD.': 'Find your game (.cci): open it from «Locations», the SD card too.', 'Busca el update (.cia) en tus carpetas.': 'Find the update (.cia) in your folders.', 'Busca la biblioteca (.so) preparada en tus carpetas.': 'Find the prepared library (.so) in your folders.', 'Busca su identidad (.id), junto a la biblioteca.': 'Find its identity (.id), beside the library.', 'Toca «Recompilar». La primera vez descarga unos 101 MB y tarda unos minutos.': 'Tap «Recompile». The first time it downloads about 101 MB and takes a few minutes.', 'Toca «Usar juego preparado» para instalarlo.': 'Tap «Use the prepared game» to install it.', 'Todo listo: toca «Jugar».': 'All set: tap «Play».', 'Juego y update deben ser de la misma región, con su .so y su .id.': 'Game and update must be of the same region, with their .so and .id.', 'Juego y update deben ser de la misma región.': 'Game and update must be of the same region.', 'Este archivo no sirve como juego: el juego va en .cci (los .3ds y los juegos en .cia no se aceptan).': 'This file does not work as the game: the game goes in .cci (.3ds files and games in .cia are not taken).', 'El update va en .cia.': 'The update goes in .cia.', 'Tarjeta SD': 'SD card', 'Tarjeta SD 2': 'SD card 2', 'Memoria USB': 'USB memory', 'Memoria USB 2': 'USB memory 2', 'Carpeta de la app': 'App folder',
    'Autoriza una carpeta para usarla también en partida o configura el acceso al almacenamiento interno.':
      'Allow a folder to use it in game too, or set up access to the internal storage.',
    'Autorizar una carpeta': 'Allow a folder', 'Abrir ajuste de acceso': 'Open the access setting',
    'Selección': 'Selection', 'Archivos añadidos': 'Added files', 'Quitar archivo': 'Remove file',
    'Calcular huellas': 'Compute fingerprints', 'Buscar en esta carpeta': 'Search this folder',
    'Cambiar orden': 'Change the order', 'Actualizar carpeta': 'Refresh the folder', 'Actualizar': 'Refresh',
    'Contenido de la carpeta': 'Folder contents', 'Añadir archivo': 'Add file',
    'Añade la carpeta que contiene tu copia.': 'Add the folder that holds your copy.',
    'Listo para jugar: el juego, el update, la biblioteca y su .id de esta carpeta son los instalados.': 'Ready to play: the game, the update, the library and its .id of this folder are the installed ones.',
    'Recompilar': 'Recompile', 'Usar juego preparado': 'Use the prepared game', 'Precargar shaders': 'Preload shaders', 'Importar lista de shaders': 'Import shader list', 'Exportar shaders': 'Export shaders',
    'Jugar': 'Play', 'Reintentar recompilación': 'Retry the recompilation', 'Etapas de recompilación': 'Recompilation stages',
    'Copia': 'Copy', 'Herramientas': 'Tools', 'Extracción': 'Extraction', 'Traducción': 'Translation',
    'Compilación': 'Compilation', 'Instalación': 'Installation', 'Progreso de la etapa': 'Stage progress',
    'Pausar': 'Pause', 'Cancelar lectura': 'Cancel reading', 'Idioma': 'Language',
    // archivo.js
    'Recompilando': 'Recompiling', 'Preparando instalación': 'Preparing the installation', 'Añadir carpeta': 'Add folder',
    'Ningún archivo añadido': 'No file added', 'Usar esta carpeta': 'Use this folder', 'Archivo añadido': 'File added',
    'Sustituir archivo': 'Replace file', 'Juego y update son de regiones distintas.': 'The game and the update are from different regions.',
    'Shaders precargados ✓': 'Shaders preloaded ✓', 'Reanudar': 'Resume',
    'Archivo retirado de la selección.': 'File removed from the selection.', 'Sin coincidencias.': 'No matches.',
    'Carpeta vacía.': 'Empty folder.', 'Aquí aparecerán tus archivos.': 'Your files will show here.',
    'Anterior': 'Previous', 'Siguiente': 'Next',
    'Abre una carpeta y elige los archivos de tu copia.': 'Open a folder and pick the files of your copy.',
    'Archivos seleccionados para comprobar el juego preparado.': 'Files selected to check the prepared game.',
    'Comprobando cabecera…': 'Checking the header…',
    'Con mod de código: la biblioteca y su .id tienen que ser las hechas con ese mod.':
      'With a code mod: the library and its .id must be the ones made with that mod.',
    'Con mod de código: la recompilación lo incluye y tarda más.': 'With a code mod: the recompilation includes it and takes longer.',
    'Instalación verificada.': 'Installation verified.',
    'La primera recompilación descarga Python y Zig (aprox. 101 MB).': 'The first recompilation downloads Python and Zig (about 101 MB).',
    'Juego (.cci / .3ds / .cia)': 'Game (.cci / .3ds / .cia)', 'libmh4u_code_projectzax.so (opcional)': 'libmh4u_code_projectzax.so (optional)',
    'libmh4u_code_projectzax.id (opcional)': 'libmh4u_code_projectzax.id (optional)',
    'El código del juego (.so y su .id) se prepara en la PC con el recompilador del port de PC, o en el teléfono con «Recompilar» cuando vuelva. Añade aquí su .so y su .id.':
      "The game's code (the .so and its .id) is made on the PC with the PC port's recompiler, or on the phone with «Recompile» once it is back. Add its .so and its .id here.",
    'En esta versión el código del juego se prepara en la PC, con el recompilador del port de PC: pon su .so y su .id junto al juego y pulsa «Usar juego preparado».':
      "In this version the game's code is made on the PC, with the PC port's recompiler: put its .so and its .id beside the game and press «Use the prepared game».",
    'Este .id es de una biblioteca de la 0.4.x. En esta versión, prepara la biblioteca en la PC con el recompilador del port de PC y pon su .so y su .id junto al juego.':
      "This .id is of a 0.4.x library. In this version, make the library on the PC with the PC port's recompiler and put its .so and its .id beside the game.",
    'Este .id es de otra versión de las herramientas: prepara la biblioteca de nuevo con el recompilador del port de PC.':
      "This .id is of another version of the tools: make the library again with the PC port's recompiler.",
    'Este .id es de las herramientas de PC (MH4UltimateDC): en esta versión la biblioteca se hace con «Recompilar».':
      "This .id is from the PC tools (MH4UltimateDC): in this version the library is made with «Recompile».",
    'Mod de código añadido. Añade también el juego y su update.': 'Code mod added. Add the game and its update too.',
    'Para usar el juego preparado, añade la biblioteca y su .id.': 'To use the prepared game, add the library and its .id.',
    'Reanudando recompilación': 'Resuming the recompilation',
    // (0.4.75) a stop said once; (beta 0.1.0) «Copiar registro» to the clipboard, the fingerprints in the page
    'Copiar registro': 'Copy the log', 'El motor se detuvo.': 'The engine stopped.',
    'No se abrió el juego.': 'The game did not open.', 'No se pudo completar.': 'It could not be completed.',
    'El motor se detuvo con un error.': 'The engine stopped with an error.',
    'La recompilación no terminó.': 'The recompilation did not finish.',
    'Copiando el registro…': 'Copying the log…', 'Registro copiado: pégalo donde quieras.': 'Log copied: paste it wherever you like.',
    'Aún no hay registro que copiar.': 'There is no log to copy yet.',
    'Huellas calculadas.': 'Fingerprints computed.', 'Lectura cancelada.': 'Reading cancelled.',
    'No se pudo completar el proceso.': 'The process could not be completed.',
    'Hay una recompilación interrumpida. Puedes reintentarla.': 'There is an interrupted recompilation. You can retry it.',
    'La recompilación se detuvo en «Copia». Lo que ya hizo se guarda.': 'The recompilation stopped at «Copy». What it already did is kept.',
    'La recompilación se detuvo en «Herramientas». Lo que ya hizo se guarda.': 'The recompilation stopped at «Tools». What it already did is kept.',
    'La recompilación se detuvo en «Extracción». Lo que ya hizo se guarda.': 'The recompilation stopped at «Extraction». What it already did is kept.',
    'La recompilación se detuvo en «Traducción». Lo que ya hizo se guarda.': 'The recompilation stopped at «Translation». What it already did is kept.',
    'La recompilación se detuvo en «Compilación». Lo que ya hizo se guarda.': 'The recompilation stopped at «Compilation». What it already did is kept.',
    'La recompilación se detuvo en «Instalación». Lo que ya hizo se guarda.': 'The recompilation stopped at «Installation». What it already did is kept.',
    // carga-shaders.html
    'Preparando shaders': 'Preparing shaders', 'Leyendo la lista de shaders': 'Reading the shader list', 'Jugar ya': 'Play now',
    'Guardados': 'Saved', 'Nuevos': 'New', 'Listo': 'Done', 'shaders listos': 'shaders ready',
    'cargados de la caché': 'loaded from the cache', 'generados ahora': 'made now',
    'Solo tarda así tras una actualización o si se borró la caché; después el juego va fluido.':
      'It only takes this long after an update or if the cache was cleared; afterwards the game runs smoothly.',
    'Cargando los shaders guardados': 'Loading the saved shaders', 'Detener': 'Stop',
    'Deteniendo: termina el shader en curso': 'Stopping: the current shader finishes',
    'El juego no se inicia: solo se compilan sus shaders. Al terminar vuelves a «Archivos del juego».':
      'The game does not start: only its shaders are compiled. When it ends you go back to «Game files».',
    'Generando los shaders que faltan': 'Making the missing shaders', 'Precargando shaders': 'Preloading shaders',
    'Preparando los shaders base': 'Preparing the base shaders',
    // (0.2.0-beta 135) the version's news (novedades.js)
    // (0.2.0-beta 155)
    'Novedades de la 155': 'News in 155',
    'Pantalla inferior en la principal': 'The lower screen on the main one',
    'Mapa del mundo, Tarjeta, Gestos y Amigos se ven y se tocan arriba.': 'World Map, Guild Card, Gestures and Friends are seen and touched up top.',
    'Fijar y Señal del juego': "The game's Target and Signal",
    'Fijar y Señal, recorte limpio': 'Target and Signal, clean cut',
    'Piezas del pueblo de verdad sueltas': 'Town pieces truly apart',
    'Mapa del mundo, Menú y el letrero de abajo ya se mueven solos y su recuadro coincide con ellos.': 'World map, Menu and the bottom sign now move on their own and their frame matches them.',
    'Mapa del mundo, Cazadores a sueldo y Menú se tocan donde están.': 'World map, Hunters for hire and Menu answer a touch where they are.',
    'Mapa del mundo por partes': 'World map in pieces',
    'Su fondo, el mapa, sus iconos y el botón Atrás se colocan cada uno por su lado; el fondo se puede ocultar.': 'Its background, the map, its icons and the Back button are placed each on its own; the background can be hidden.',
    'Ya no sale el icono redondo: queda el panel del juego.': "The round icon no longer shows: the game's panel stays.",
    'Fijar limpio y Señal clásica': 'Clean Target and classic Signal',
    'Fijar solo con el icono del monstruo; la Señal, con su panel completo.': "Target with only the monster's icon; the Signal, with its whole panel.",
    'Adiós al círculo de fijar': 'Goodbye to the target circle',
    'El botón redondo con el monstruo ya no sale: fijas con el panel del juego.': "The round button with the monster no longer shows: you lock on with the game's panel.",
    'Crear personaje despejado': 'Clear character creation',
    'Aceptar y Atrás del juego ya no tapan las flechas ni el teclado; usa ✓ y ↶.': "The game's Accept and Back no longer cover the arrows or the keyboard; use ✓ and ↶.",
    'Mapa del mundo, Menú y el letrero de abajo se mueven solos y su recuadro coincide.': 'World map, Menu and the bottom sign move on their own and their frame matches.',
    'Su fondo, el mapa, sus iconos y el botón Atrás se colocan cada uno por su lado.': 'Its background, the map, its icons and the Back button are placed each on its own.',
    'Teclado partido': 'Split keyboard',
    'Límite de FPS sin el tope de la pantalla': "FPS limit without the screen's cap",
    'Un límite por encima de los Hz de la pantalla (240 en una de 120 Hz) ya se cumple: el juego hace todos esos cuadros y el contador los cuenta. Con «Ritmo de FPS» activado, el tope sigue siendo el de la pantalla.': "A limit above the screen's Hz (240 on a 120 Hz one) is now kept: the game makes all those frames and the counter counts them. With «FPS pace» on, the top is still the screen's.",
    'La mano se vuelve nube de diálogo': 'The hand turns into a speech bubble',
    'Cuando alguien te habla en plena misión, el botón de la mano pasa a ser la nube de diálogo hasta que termina.': 'When someone talks to you in the middle of a quest, the hand button becomes the speech bubble until it ends.',
    "Tus botones ya no se restablecen": "Your buttons no longer reset",
    "La colocación de todos los botones se guarda al salir: también los añadidos después (cruceta, rueda, mapa, Señal, patada…) y los de un tipo de control propio. Antes solo se guardaban los quince primeros.": "The place of every button is saved when you leave: also the ones added later (pad, wheel, map, Signal, kick…) and those of a control type of your own. Before, only the first fifteen were saved.",
    "Añadidos: barras de caza y barra de objetos": "Add-ons: hunt bars and item bar",
    "En el menú, «Barras de caza» (vida, filo, canciones) y «Barra de objetos» están ahora en Añadidos. Y sobre las pantallas de carga ya no aparece la cruceta.": "In the menu, \"Hunt bars\" (health, sharpness, songs) and \"Item bar\" are now under Add-ons. And the pad no longer shows over loading screens.",
    "Clásico 3DS: palanca a juego y seguro de carrera": "Classic 3DS: matching stick and run lock",
    "En Clásico 3DS la palanca es un disco oscuro como las demás teclas, y junto a ella hay un seguro de carrera: tócalo y queda en blanco mientras corres solo. Los botones que crees muestran las letras de lo que envían (A+B, Y+A…), sin iconos.": "In Classic 3DS the stick is a dark disc like the other keys, and next to it there is a run lock: tap it and it stays white while you keep running. The buttons you create show the letters of what they send (A+B, Y+A…), with no pictures.",
    "Vuelve el botón de fijar al monstruo": "The lock-on button is back",
    "El botón redondo de fijar está otra vez en la caza: la cámara sigue al monstruo, y mientras está fijado tus ataques van hacia donde tú los mandes, no se giran solos.": "The round lock-on button is in the hunt again: the camera follows the monster, and while it is locked your attacks go where you send them; they are not turned for you.",
    "El Filo World se retira": "World sharpness is retired",
    "El medidor de filo estilo World ya no está en el port. «Filo del arma» es ahora un solo interruptor: Filo Rise o el medidor del juego. Si lo tenías puesto, pasas a Filo Rise.": "The World-style sharpness gauge is no longer in the port. “Weapon sharpness” is now a single switch: Rise sharpness or the game’s gauge. If you had it on, you move to Rise sharpness.",
    "Versión no oficial hecha por fans. Solo se distribuye por GitHub.": "Unofficial version made by fans. It is distributed only through GitHub.",
    "1. Autor": "1. Author",
    ", autor del proyecto. github.com/ZaxParra22": ", author of the project. github.com/ZaxParra22",
    "Es obra propia de Zax:": "Zax's own work:",
    "La app y su lanzador (archivos del juego, explorador integrado, novedades, idioma, actualización).": "The app and its launcher (game files, built-in explorer, news, language, update).",
    "El menú del port y toda su interfaz.": "The port's menu and its whole interface.",
    "Los controles: Zax Control y Control básico, con sus macros y botones nuevos.": "The controls: Zax Control and Basic control, with their macros and new buttons.",
    "Los Botones vivos de las 14 armas.": "The Live buttons of the 14 weapons.",
    "El Filo Rise (el medidor de filo del port).": "Rise sharpness (the port's sharpness gauge).",
    "Las barras de caza: vida y estamina (Estilo Rise y Estilo Wilds) y la barra del monstruo.": "The hunt bars: health and stamina (Rise style and Wilds style) and the monster's bar.",
    "La pantalla única propia y el editor para colocar los menús y el HUD del juego.": "Its own single screen and the editor to place the game's menus and HUD.",
    "El menú radial de objetos.": "The radial item menu.",
    "La red: salas, servidores, chat de sala y chat de voz.": "The network: rooms, servers, room chat and voice chat.",
    "La recompilación en el teléfono.": "The recompilation on the phone.",
    "El Motor Zax: su capa propia sobre el runtime, el rendimiento, los shaders y las mejoras gráficas.": "Motor Zax: its own layer over the runtime, the performance, the shaders and the graphics improvements.",
    "3. Sobre qué corre el motor": "3. What the engine runs on",
    ",recompilador estático. GPL-3.0 o posterior.": ",static recompiler. GPL-3.0 or later.",
    "Azahar y Citra": "Azahar and Citra",
    ": partes del runtime y los archivos de sistema de código abierto.": ": parts of the runtime and the open-source system archives.",
    "4. Red": "4. Network",
    "(licencia MIT): el servidor de enlace que usan las salas.": "(MIT licence): the relay server the rooms use.",
    "La lista pública de salas de la comunidad de Azahar y Citra.": "The public room list of the Azahar and Citra community.",
    "5. Bibliotecas de terceros": "5. Third-party libraries",
    "SDL3, Opus, Dear ImGui, Vulkan Headers, volk, VulkanMemoryAllocator, glslang, plume, fmt, ENet, inih, LodePNG, bc7enc, xxHash, CityHash, HIDAPI, libadrenotools, libsecp256k1, Zstandard, Basis Universal y FSR 1.": "SDL3, Opus, Dear ImGui, Vulkan Headers, volk, VulkanMemoryAllocator, glslang, plume, fmt, ENet, inih, LodePNG, bc7enc, xxHash, CityHash, HIDAPI, libadrenotools, libsecp256k1, Zstandard, Basis Universal and FSR 1.",
    "Fuentes Montserrat y Crimson Text.": "Montserrat and Crimson Text fonts.",
    "Python y Zig, que la recompilación descarga en el teléfono.": "Python and Zig, which the recompilation downloads on the phone.",
    "Las licencias completas de cada una van debajo de los créditos, como ahora.": "The full licences of each one go below the credits, as now.",
    "6. Si modificas o compartes este port": "6. If you modify or share this port",
    "Conserva estos créditos y pon «MH4U-Project Zax, de Zax (github.com/ZaxParra22)» en la primera línea de los tuyos.": "Keep these credits and put «MH4U-Project Zax, by Zax (github.com/ZaxParra22)» on the first line of yours.",
    "Una versión modificada debe decir que lo es y no presentarse como la oficial.": "A modified version must say that it is one and not present itself as the official one.",
    "La versión oficial solo se descarga desde GitHub.": "The official version is downloaded only from GitHub.",
    "(falta el enlace nuevo)": "(the new link is missing)",
    "Protección del nombre y del título": "Protection of the name and the title",
    "El nombre «Zax», el título «MH4U-Project Zax», «Motor Zax» y el emblema Z identifican solo a este proyecto y a su autor (github.com/ZaxParra22).": "The name «Zax», the title «MH4U-Project Zax», «Motor Zax» and the Z emblem identify only this project and its author (github.com/ZaxParra22).",
    "Nadie puede presentarse como Zax, ni como el autor, ni como la versión oficial.": "Nobody may present themselves as Zax, as the author, or as the official version.",
    "Una copia o versión modificada no puede usar este título, este emblema ni este icono: debe llevar otro nombre y otro icono, y decir de qué proyecto parte.": "A copy or modified version may not use this title, this emblem or this icon: it must carry another name and another icon, and say which project it starts from.",
    "No se permite quitar, ocultar ni cambiar estos créditos.": "Removing, hiding or changing these credits is not allowed.",
    "La única cuenta oficial es github.com/ZaxParra22. Cualquier otra página, enlace o perfil que use este nombre es una suplantación.": "The only official account is github.com/ZaxParra22. Any other page, link or profile using this name is an impersonation.",
    "7. Aviso legal": "7. Legal notice",
    "Monster Hunter 4 Ultimate es propiedad de Capcom. Este proyecto no está afiliado a Capcom ni a Nintendo, y no incluye ni distribuye nada del juego: cada quien usa su propia copia.": "Monster Hunter 4 Ultimate is the property of Capcom. This project is not affiliated with Capcom or Nintendo, and it neither includes nor distributes anything of the game: everyone uses their own copy.",
    "El botón «Créditos» del inicio y «Acerca de» en el menú del port abren la página de créditos, con el texto nuevo del proyecto.": "The «Credits» button on the start page and «About» in the port's menu open the credits page, with the project's new text.",
    "Contador de FPS sin «1% low»": "FPS counter without «1% low»",
    "El contador muestra los FPS, el tiempo de fotograma y su gráfica; la cifra «1% low» ya no sale.": "The counter shows the FPS, the frame time and its graph; the «1% low» figure is gone.",
    "Contador de FPS renovado": "FPS counter renewed",
    "Sin marco, sin «1% low» y sin líneas de límite: el número y la gráfica se comportan como siempre, y el verde de la gráfica es una rejilla fina con los bordes degradados. Tócalo y queda solo el número; tócalo otra vez y vuelve todo.": "No frame, no «1% low» and no limit lines: the number and the graph behave as always, and the graph's green is a fine grid with fading borders. Tap it and only the number stays; tap again and it all comes back.",
    "Armadura superpuesta, en pausa": "Layered armour, on hold",
    "El botón y la opción de la armadura superpuesta no salen por ahora. Lo que tenías guardado se conserva para cuando vuelva.": "The layered armour's button and option are hidden for now. What you had saved is kept for when it returns.",
    "Una instalación nueva arranca con la distribución de Zax tal como la tiene hoy: botones y perfiles, HUD, los menús del juego recolocados con su zona táctil, menú radial y las funciones que tiene encendidas. Los gráficos no se copian: arranca en el nivel de calidad que le toca a tu teléfono, con todos los efectos y estilos visuales apagados para que los enciendas tú. Si ya tienes tus ajustes, no se toca nada.": "A new install starts with Zax's layout as he has it today: buttons and profiles, HUD, the game's menus in their new places with their touch areas, radial menu and the functions he has switched on. Graphics are not copied: it starts on the quality level that suits your phone, with every effect and visual style off for you to turn on. If you already have your settings, nothing is touched.",
    "Calidad gráfica: niveles nuevos": "Graphics quality: new levels",
    "Cada nivel pone su resolución (×1 a ×3), bordes, nitidez y sombras, con FPS sin límite, y ya no toca los efectos. Si cambias algo a mano, el nivel pasa a «Custom».": "Each level sets its resolution (×1 to ×3), edges, sharpness and shadows, with unlimited FPS, and no longer touches the effects. If you change something by hand, the level becomes «Custom».",
    "Beber en marcha: camina desde el primer trago": "Drink on the move: walks from the first drink",
    "Las piernas caminan o corren desde la primera bebida de la cacería, y la bebida dura lo mismo que en el juego.": "The legs walk or run from the first drink of the hunt, and the drink lasts as long as in the game.",
    "Conversaciones que preguntan: izquierda y derecha": "Conversations that ask: left and right",
    "Cuando una conversación se queda esperando tu respuesta (como el «Sí / No» del Caravanero), salen las flechas de izquierda y derecha para elegir. Se van en cuanto sigues la conversación.": "When a conversation is left waiting for your answer (like the Caravaneer's «Yes / No»), the left and right arrows come up to choose. They go as soon as you move the conversation on.",
    "Toda la escala de resolución": "The whole resolution scale",
    "«Resolución interna» ofrece la escala completa en todos los teléfonos, desde ×0.5. En los que empezaba en ×3 (por un fallo de su controlador gráfico), ahora puedes bajar; ahí mismo se explica qué puede pasar por debajo de ×3.": "«Internal resolution» offers the whole scale on every phone, from ×0.5. On those where it began at ×3 (because of a fault of their graphics driver), you can now go lower; what may happen below ×3 is explained right there.",
    "Instalación nueva: red y voz apagadas": "New install: network and voice off",
    "Una instalación nueva arranca con la red, «Entrar solo al jugar» y el chat de voz apagados, para que cada quien los encienda.": "A new install starts with the network, «Join by itself when playing» and the voice chat off, for each player to turn on.",
    "Barra de vida de los monstruos, con su interruptor": "Monsters' health bar, with its switch",
    "En Añadidos › Barras de caza: enciende o apaga la vida de los monstruos. Su lugar y su tamaño siguen en HUD › «Editar elementos del juego».": "In Additions › Hunt bars: turn the monsters' health on or off. Its place and size are still in HUD › «Edit the game's elements».",
    "Fijar objetivo ya no apunta solo": "Lock on no longer aims by itself",
    "Con la fijación del port, los disparos de arco y ballestas ya no se giran solos hacia el monstruo. Un golpe solo se gira cuando atacas de cerca, y va a la parte fijada (cabeza, cola, pata), no al centro.": "With the port's lock, bow and bowgun shots are no longer turned to the monster by themselves. A blow is turned only when you attack from near, and it goes to the locked part (head, tail, leg), not to the middle.",
    "Contador de FPS fijo al jugar": "FPS counter fixed while playing",
    "Jugando ya no se arrastra: su sitio se cambia en HUD › «Editar elementos del juego». Un toque sigue dejándolo en solo el número.": "It is no longer dragged while playing: its place is changed in HUD › «Edit the game's elements». A tap still leaves only the number.",
    "En HUD hay un apartado «Botones» con «Ajustar los botones»: abre el mismo editor de Controles › Botones, que sigue en su sitio. «Colocar los menús del juego» queda oculto en esta versión.": "HUD has a «Buttons» section with «Adjust the buttons»: it opens the same editor as Controls › Buttons, which stays where it was. «Place the game's menus» is hidden in this version.",
    "Al tocar el icono de chat, los mensajes salen en el centro con el teclado del port listo para escribir. Tocar un lugar vacío o el icono vuelve a la partida.": "Tapping the chat icon brings the messages to the middle with the port's keyboard ready to write. Tapping an empty place or the icon goes back to the game.",
    "Fijar objetivo, con su propio ajuste": "Lock on target, with its own setting",
    "En Añadidos › Fijar objetivo eliges cómo se comporta el botón redondo: «Del port» (la cámara sigue al monstruo) o «Clásico» (un toque es un pulso corto de L, como en la consola).": "Under Add-ons › Lock on target you choose how the round key behaves: «The port's» (the camera follows the monster) or «Classic» (a tap is a short press of L, as on the console).",
    "Diálogo rápido en cada conversación": "Fast dialog in every conversation",
    "El botón de diálogo rápido sale siempre al hablar, con cualquier tipo de control. El seguro de carrera de Clásico 3DS nace junto a la palanca y se ve en el editor.": "The fast dialog key always shows while talking, with every control type. The Classic 3DS run lock starts by the stick and shows in the editor.",
    "Aceptar y Atrás del puesto de misiones se mueven": "Accept and Back at the quest counter can be moved",
    "En «Colocar los menús del juego», las placas Aceptar y Atrás del puesto de misiones son piezas propias: tócalas y arrástralas.": "In «Place the game's menus», the Accept and Back plates of the quest counter are pieces of their own: tap and drag them.",
    "Clásico 3DS: palanca fija y botones propios": "Classic 3DS: fixed stick and its own buttons",
    "La palanca de Clásico 3DS está siempre a la vista y no cambia de sitio; su seguro de carrera es solo suyo. Los botones que creas con un tipo de control salen solo con ese tipo.": "The Classic 3DS stick is always in sight and never changes place; its run lock is its own. The buttons you make with a control type show only with that type.",
    "Chat de la sala más ligero": "A lighter room chat",
    "Sin placa sobre el juego: un degradado suave, solo los mensajes, y se escribe con el teclado del port.": "No plaque over the game: a soft fade, only the messages, and you write with the port's keyboard.",
    "Servidores que no se pierden": "Servers that cannot be lost",
    "Los servidores del port ya no se pueden quitar por error, y una lista que no responde lo dice, con «Reintentar».": "The port's servers can no longer be removed by mistake, and a list that does not answer says so, with «Retry».",
    "Idioma al abrir, aviso oficial y actualización": "Language at start, official notice and updates",
    "Con el chat de voz, el sonido del juego baja al 50 % mientras alguien habla y vuelve solo al callar. Se ajusta en Chat de voz › «Volumen del juego mientras alguien habla»; 100 lo deja como está.": "With voice chat, the game's sound goes down to 50 % while someone speaks and comes back by itself when they stop. Set it in Voice chat › «Game volume while someone speaks»; 100 leaves it as it is.",
    "Más servidores de 3DS en línea": "More 3DS servers online",
    "En línea › Servidores muestra también las salas públicas de otros juegos de 3DS, en su propio grupo «Otras salas de 3DS», debajo de las de Monster Hunter. Se puede entrar en cualquiera que no esté llena; ahí solo te encuentras con quien también juegue MH4U.": "Online › Servers also shows the public rooms of other 3DS games, in their own group «Other 3DS rooms», below Monster Hunter's. Any room that is not full can be entered; there you only meet those who also play MH4U.",
    "En Añadidos › Menú radial eliges su color, el color de su rayo y su tamaño. Con «Usar objetos del baúl» encendido, un objeto de la rueda que no llevas sale de tu baúl al elegirlo, uno cada vez. Viene apagado.": "Under Add-ons › Radial menu you choose its colour, the colour of its ray and its size. With \"Use items from the item box\" on, an item of the wheel that you do not carry comes out of your item box when you choose it, one at a time. It starts off.",
    "Inicio y Crear personaje sin cruceta": "Title and character creation without the pad",
    "Desde que arranca el juego, en el título, las partidas y Crear personaje ya no sale la cruceta: sus menús responden al dedo, también los cuadros de Sí / No del título. En Crear personaje tampoco salen ✓ ni ↶ mientras estén Aceptar y Atrás del juego.": "From the moment the game starts, on the title, the saves and character creation the pad no longer shows: their menus answer your finger, the title's Yes / No windows too. In character creation ✓ and ↶ do not show either while the game's own Accept and Back are up.",
    "L y R de «Categoría» al tacto": "L and R of «Category» by touch",
    "En Crear personaje toca la L o la R del letrero para cambiar de categoría; las pestañas de página responden donde las coloques.": "In character creation tap the L or the R of the sign to change category; the page tabs answer wherever you put them.",
    "Barra Estilo Wilds renovada": "Wilds style bar renewed",
    "La vida y la estamina miden lo que tienes y ya no se ven estiradas: crecen al comer y la línea gris marca el tope. La vida es un trenzado que se abre con el daño; en vida crítica se aprieta y parpadea en rojo, y un golpe que te deja en crítico dispara la alarma: lenguas de fuego que saltan de la barra.": "Health and stamina measure what you have and no longer look stretched: they grow when you eat and the grey line marks the limit. Health is a braid that opens up as you take damage; at critical health it tightens and flashes red, and a hit that leaves you critical sets off the alarm: tongues of fire leaping out of the bar.",
    'Saltar en los vídeos de la historia': "Skip on the story's videos",
    'En las cinemáticas y en los vídeos se quitan todos los botones: solo quedan «Saltar» y el engranaje.': 'On cutscenes and videos every button goes away: only «Skip» and the gear stay.',
    'El engranaje nunca desaparece': 'The gear never goes away',
    'Aunque apagues «Visibilidad de controles», el engranaje se queda en pantalla para volver al menú.': 'Even with «Controls visibility» off, the gear stays on screen to get back to the menu.',
    'Diálogos y mensajes como piezas': 'Dialogs and messages as pieces',
    'Los «¿Quieres…? Sí / No», los mensajes y la descripción del título se colocan en «Colocar los menús»; el fondo oscuro del diálogo ya no tapa la pantalla.': "The «Do you want…? Yes / No» dialogs, the messages and the title's description are placed in «Place the menus»; the dialog's dark backdrop no longer covers the screen.",
    'Piezas ocultas a mano': 'Hidden pieces at hand',
    'En «Colocar los menús» sale el botón «Ocultos» con la lista de lo que escondiste, para volver a mostrarlo.': 'In «Place the menus» the «Hidden» button lists what you hid, to show it again.',
    'Después de crear al cazador': 'After creating the hunter',
    'La pantalla «Paneles táctiles» (Tipo A / Tipo B) también se ve en la principal y se coloca por piezas.': 'The «Touch panels» screen (Type A / Type B) also shows on the main screen and is placed by pieces.',
    'Aceptar y Atrás vuelven como piezas': 'Accept and Back return as pieces',
    'En Crear personaje los botones Aceptar y Atrás del juego se ven y se colocan (u ocultan) en «Colocar los menús».': "In Character creation the game's Accept and Back buttons show and are placed (or hidden) in «Place the menus».",
    'Varón y Mujer por separado': 'Male and Female apart',
    'En la pantalla de Sexo cada tarjeta se mueve y cambia de tamaño sola; el cursor y el toque van con ella.': 'On the Sex screen each card moves and resizes on its own; the cursor and the touch go with it.',
    'Crear personaje no se desordena al cancelar': 'Character creation no longer scrambles on cancel',
    'Cancelar y volver a crear ya no manda las opciones fuera de su sitio.': 'Cancelling and creating again no longer sends the choices out of place.',
    'Cada pantalla de Crear personaje con su orden': 'Each Character creation screen keeps its own order',
    'Las listas de Ropa, Cara, Peinado… ya no heredan dónde pusiste las opciones del menú principal; tienen sus propias casillas.': "The Clothes, Face, Hairstyle… lists no longer inherit where you put the main menu's choices; they have their own slots.",
    'Más piezas para colocar': 'More pieces to place',
    'Tipos, Cambiar color, Páginas, Paleta, Color elegido, Reset y Girar se colocan en «Colocar los menús».': 'Types, Change colour, Pages, Palette, Chosen colour, Reset and Rotate are placed in «Place the menus».',
    'Cuadrícula para colocar': 'Grid for placing',
    'En «Colocar los menús»: cuadrícula con su centro, tercios y esquinas; con el imán las piezas se pegan al centro, a los márgenes, a otras piezas y al mismo espacio.': 'In «Place the menus»: a grid with its centre, thirds and corners; with the magnet the pieces stick to the centre, the margins, other pieces and the same spacing.',
    'Varias piezas a la vez': 'Several pieces at once',
    'Con «Varias» eliges piezas, las mueves juntas y las alineas o repartes con sus botones.': 'With «Several» you choose pieces, move them together and line them up or spread them with its buttons.',
    'Cada opción de Crear personaje se mueve sola': 'Each Character creation choice moves on its own',
    'Nombre, Sexo, Piel… cada recuadro lleva su icono fijado dentro, y su toque va donde lo dejas.': 'Name, Sex, Skin… each box carries its icon fixed inside, and its touch goes where you leave it.',
    'La barra negra del mensaje se mueve': 'The black message bar moves',
    'El mensaje de abajo de Crear personaje se coloca por su lado.': 'The message at the bottom of Character creation is placed on its own.',
    'El engranaje sigue con el teclado': 'The gear stays with the keyboard',
    'Al escribir el nombre el botón de ajustes ya no desaparece.': 'While typing the name, the settings button no longer disappears.',
    'Las teclas a los lados para los pulgares; el nombre, alineado en la placa roja del juego.': "The keys at the sides for your thumbs; the name, lined up on the game's red plate.",
    'Crear personaje por partes': 'Character creation in pieces',
    'Sus opciones, el mensaje y la placa se colocan cada uno por su lado en «Colocar los menús».': 'Its choices, the message and the plate are placed each on its own in «Place the menus».',
    'Las teclas a los lados para los pulgares; el nombre se escribe sobre la placa roja del juego.': "The keys at the sides for your thumbs; the name is written on the game's red plate.",
    'Fijar limpio': 'Clean Target',
    'Solo el icono del monstruo, sin la placa larga ni el borde rojo; se toca sobre el icono.': "Only the monster's icon, no long plate or red border; you tap on the icon.",
    'Sin el círculo de fijar': 'No target circle',
    'El icono redondo de la cámara de objetivo ya no sale: queda el panel del juego.': "The round target camera icon no longer shows: the game's panel stays.",
    'Señal clásica': 'Classic Signal',
    'La Señal vuelve a ser el panel del juego completo, como botón.': "The Signal is the game's whole panel again, as a button.",
    'Menú y Búsqueda de cazador sueltos': 'Menu and Hunter search apart',
    'Los dos verdes del pueblo se mueven cada uno por su lado.': "The town's two green pieces move each on its own.",
    'Botones que responden': 'Buttons that answer',
    'Las piezas movidas, como el Mapa del mundo, se tocan aunque queden encima de otra.': 'Moved pieces, like the World map, answer a touch even over another one.',
    'Fijar en la pantalla principal': 'Target on the main screen',
    'Solo el retrato del monstruo, sin recuadro; se mueve con la vida y la estamina.': "Only the monster's portrait, no square; it moves with health and stamina.",
    'Estados del monstruo, como el juego': "Monster states, as in the game",
    'Morado si está colérico; se opaca si se fue de zona y más si fue cazado; la mira marca al fijado.': 'Purple when enraged; dimmed when it left the area and more when hunted; the crosshair marks the locked one.',
    'Señal como botón': 'Signal as a button',
    'Solo sus anillos, sin recuadro ni flecha; tócala para usarla.': 'Only its rings, no square or arrow; tap it to use it.',
    'Mapa del mundo, Tarjeta del gremio, Gestos, Amigos y Búsqueda de cazador se ven y se tocan arriba.': 'World map, Guild Card, Gestures, Friends and Hunter search are shown and touched on top.',
    'Letrero, nombre del lugar, Cazadores a sueldo y Mapa del mundo, cada uno por su lado.': 'Sign, place name, Hunters for hire and World map, each on its own.',
    'El botón de rango del tablero de misiones, como en la consola.': "The quest board's rank button, as on the console.",
    'Se ve solo mientras lo tocas, con un fundido suave.': 'Shown only while you touch it, with a soft fade.',
    'Flechas « » y cargas limpias': 'Arrows « » and clean loads',
    'Flechas en el título y al crear personaje; nada del pueblo encima de la carga.': 'Arrows on the title and character creation; nothing from the town over the loading screen.',
    'Solo el recuadro oscuro, el monstruo y la señal; más pequeños y sin placa crema.': 'Only the dark square, the monster and the signal; smaller and with no cream plate.',
    'Sus recuadros en la principal; se mueven con la vida y la estamina.': 'Their squares on the main screen; they move with health and stamina.',
    'Piezas del pueblo sueltas': "The town's pieces apart",
    'Letrero, nombre, Cazadores a sueldo y Mapa del mundo, cada uno por su lado.': 'Sign, name, Hunters for Hire and World Map, each on its own.',
    'Alto y Bajo del propio juego': "The game's own High and Low",
    'El botón de rango del tablero, como en la consola.': "The board's rank button, as on the console.",
    'Joystick que aparece': 'A stick that shows up',
    'Se ve solo mientras lo tocas.': 'Seen only while you touch it.',
    'Flechas « » al empezar': '« » arrows at the start',
    'En el título, al elegir partida y al crear personaje.': 'On the title, the save choice and the character creation.',
    'Cargas limpias': 'Clean loadings',
    'Las piezas del pueblo no quedan sobre la pantalla de carga.': "The town's pieces don't stay over the loading screen.",
    'Novedades de la 135': 'News in 135', 'Novedades': 'News', 'Tus ajustes, tal cual': 'Your settings, as they are',
    'La resolución que eliges no baja sola.': 'The resolution you choose does not go down by itself.',
    'Solo con su botón': 'Only with its own switch', 'Resolución dinámica y paso parejo vienen apagados.': 'Dynamic resolution and even pacing come off.',
    'Pantalla superior más ligera': 'A lighter top screen', 'La misma imagen con menos trabajo de la GPU.': 'The same picture with less work for the GPU.',
    'Menos espera por cuadro': 'Less wait for each frame',
    'Si el juego no llega a su ritmo, cada imagen sale en cuanto está lista.': 'When the game cannot keep its pace, each picture goes out as soon as it is ready.',
    'Shaders': 'Shaders', 'La precarga compila toda tu lista guardada.': 'The preload builds your whole saved list.',
    'Biblioteca del juego': 'Game library', 'Solo libmh4u_code_projectzax.so y su .id.': 'Only libmh4u_code_projectzax.so and its .id.',
    'Tema oscuro': 'Dark theme', 'Un solo tema, dentro y fuera del juego.': 'One theme, inside and outside the game.',
    // (0.2.0-beta 171) the language's two options, the official distribution notice and the update (entrada.js)
    "Aviso de distribución oficial": "Official distribution notice",
    "MH4U-Project Zax solo se distribuye por GitHub.": "MH4U-Project Zax is distributed only through GitHub.",
    "Su único canal de distribución es el repositorio oficial del proyecto en GitHub. El proyecto no reconoce ni respalda las copias obtenidas por cualquier otro medio.": "Its sole distribution channel is the project's official GitHub repository. The project does not recognise or support copies obtained by any other means.",
    "Si usted descargó esta copia desde enlaces de MediaFire, acortadores de enlaces u otros sitios similares, no es posible garantizar su integridad ni su seguridad: se recomienda eliminarla y utilizar una copia segura del repositorio oficial.": "If you downloaded this copy from MediaFire links, link shorteners or similar sites, its integrity and safety cannot be guaranteed: we recommend deleting it and using a safe copy from the official repository.",
    "Si además realizó un pago por ella, solicite la devolución de su dinero a quien se la proporcionó.": "If you also made a payment for it, request a refund from whoever provided it.",
    "Este aviso se muestra una vez por versión.": "This notice is shown once per version.",
    "Ir al repositorio oficial": "Go to the official repository",
    "Aceptar": "Accept",
    "Buscar actualización": "Check for updates",
    "Buscando actualización…": "Checking for updates…",
    "Descargar en GitHub": "Download on GitHub",
    "No se pudo comprobar. Revise su conexión e inténtelo de nuevo.": "Could not check. Check your connection and try again.",
    // (0.2.0-beta 135) only the game library of now
    // (0.0.1) the update the app fetches and installs itself, and its dialog (entrada.js)
    "Nueva versión disponible": "New version available", "Actualizar ahora": "Update now", "Más tarde": "Later",
    "Solo desde el repositorio oficial de GitHub.": "Only from the official GitHub repository.",
    "Se descarga desde el repositorio oficial de GitHub.": "It is downloaded from the official GitHub repository.",
    "Instalando…": "Installing…", "Instalación cancelada.": "Installation cancelled.",
    "Activa «Permitir de esta fuente» para MH4U-Project Zax y vuelve: la instalación sigue sola.": "Turn on «Allow from this source» for MH4U-Project Zax and come back: the installation carries on by itself.",
    "Toca «Instalar» en la pantalla de Android.": "Tap «Install» on Android's screen.",
    "Confirma la instalación cuando Android la pida.": "Confirm the installation when Android asks.",
    "No se pudo actualizar desde la app. Descárgala en GitHub.": "It could not be updated from the app. Download it on GitHub.",
    // (0.0.1) Zax's message, once, before the official notice (entrada.js)
    "Mensaje de Zax": "Message from Zax", "Un mensaje de Zax": "A message from Zax",
    "Disculpas por la espera, y gracias.": "Sorry for the wait, and thank you.",
    "Gracias a toda la comunidad de Zax por su apoyo y su paciencia.": "Thank you to the whole Zax community for your support and your patience.",
    "Y a quienes recién se unen: bienvenidos a la familia.": "And to those who are just joining: welcome to the family.",
    "Este mensaje se muestra una sola vez.": "This message is shown only once.",
    "Continuar": "Continue",
    // (0.0.1) the first public version's sheet (novedades.js)
    "Primera versión pública": "First public version",
    "MH4U-Project Zax 0.0.1 reúne todo el trabajo hecho hasta hoy. Desde aquí, cada versión nueva cuenta sus cambios en esta hoja.": "MH4U-Project Zax 0.0.1 gathers all the work done until today. From here on, each new version tells its changes on this sheet.",
    "Idioma, aviso oficial y actualización": "Language, official notice and update",
    "La primera vez eliges Español o English y lees un mensaje de Zax, que sale una sola vez. Después viene el aviso de distribución oficial (solo por GitHub), una vez por versión. Cuando sale una versión nueva, la app lo dice al abrirla y con una notificación, y con «Actualizar ahora» la baja del repositorio oficial y la instala.": "The first time you choose Español or English and read a message from Zax, shown only once. Then comes the official distribution notice (GitHub only), once per version. When a new version is out, the app says so when you open it and with a notification, and «Update now» fetches it from the official repository and installs it.",
    "Créditos y licencias, a la vista": "Credits and licences, in sight",
    "El botón «Créditos» del inicio y «Acerca de» en el menú del port abren la página de créditos y licencias.": "The «Credits» button at the start and «About» in the port's menu open the credits and licences page.",
    "Base de fábrica de Zax": "Zax's factory base",
    "Una instalación nueva arranca con la distribución de Zax: botones y perfiles, HUD, los menús del juego ya colocados con su zona táctil, menú radial y sus funciones. Si ya tienes tus ajustes, no se toca nada.": "A fresh install starts with Zax's layout: buttons and profiles, HUD, the game's menus already placed with their touch zone, radial menu and its functions. If you already have your settings, nothing is touched.",
    "Arranque limpio: efectos, red y voz apagados": "A clean start: effects, network and voice off",
    "En una instalación nueva los gráficos arrancan en el nivel que le toca a tu teléfono, con todos los efectos y estilos visuales apagados. La red, «Entrar solo al jugar» y el chat de voz también vienen apagados, para que los enciendas tú.": "On a fresh install the graphics start at the level that suits your phone, with every effect and visual style off. The network, «Join by itself when playing» and the voice chat come off too, for you to turn on.",
    "Calidad gráfica por niveles": "Graphics quality by levels",
    "Cada nivel pone su resolución, bordes, nitidez y sombras, y no toca los efectos ni tu límite de FPS. Si cambias algo a mano, el nivel pasa a «Custom».": "Each level sets its resolution, edges, sharpness and shadows, and leaves the effects and your FPS limit alone. If you change something by hand, the level becomes «Custom».",
    "En línea, más simple y por grupos": "Online, simpler and in groups",
    "Arriba: Pegar invitación, Salas, Crear sala, Unirse, Amigos, Bandeja y Servidores. En Salas salen primero las de los jugadores del port, con borde anaranjado y su etiqueta, y se filtran por Del port, Públicas, Otras de 3DS, Amigos y Local.": "At the top: Paste invitation, Rooms, Create room, Join, Friends, Inbox and Servers. In Rooms, the port players' rooms come first, with an orange border and their label, and can be filtered by Port, Public, Other 3DS, Friends and Local.",
    "Invitaciones: copiar y pegar": "Invitations: copy and paste",
    "Dentro de una sala con vacantes, o al crear la tuya, «Copiar invitación» y «Compartir…» mandan un mensaje con su código. Quien lo copia abre En línea y entra con un toque en «Pegar invitación», o lo escribe en «Unirse», que también acepta una dirección.": "Inside a room with free places, or when you create yours, «Copy invitation» and «Share…» send a message with its code. Whoever copies it opens Online and joins with one tap on «Paste invitation», or types it in «Join», which also takes an address.",
    "Abriendo la precarga de shaders…": "Opening the shader preload…",
    "Espera un momento: el motor todavía se está preparando. Vuelve a tocar «Precargar shaders» en unos segundos.": "Wait a moment: the engine is still getting ready. Tap «Preload shaders» again in a few seconds.",
    "Precargar shaders funciona otra vez": "Preload shaders works again",
    "Al terminar, el lanzador dice cuántos shaders quedaron listos y el botón pasa a «Shaders precargados ✓». Antes leía otra carpeta y siempre decía que no terminó.": "When it ends, the launcher says how many shaders are ready and the button becomes «Shaders preloaded ✓». It used to read another folder and always said it had not finished.",
    "Niveles de calidad que sí se aplican": "Quality levels that really apply",
    "Cada nivel pone solo la imagen: su escala 3D, el suavizado de bordes, el escalado suave y su nitidez. Tus efectos (sombras incluidas), tu límite de FPS y la resolución dinámica se quedan como los tienes, y el nivel ya no sale como «Custom» por ellos.": "Each level sets only the picture: its 3D scale, edge smoothing, smooth scaling and its sharpness. Your effects (shadows included), your FPS limit and dynamic resolution stay as you have them, and the level no longer shows as «Custom» because of them.",
    "Precargar otra vez y solo lo nuevo": "Preload again, only what is new",
    "Cuando ya están precargados, el botón dice «Precargar otra vez ✓». Si al jugar aparecieron shaders nuevos, dice cuántos faltan («Precargar 12 nuevos») y al tocarlo se generan solo esos; los de antes salen de la caché en segundos.": "Once they are preloaded, the button says «Preload again ✓». If new shaders came up while playing, it says how many are missing («Preload 12 new») and tapping it generates only those; the earlier ones come from the cache in seconds.",
    "El rendimiento de la beta 142, de vuelta": "The performance of beta 142, back again",
    "Un límite de FPS por encima de los Hz de tu pantalla (240 en una de 120 Hz) vuelve a quedarse en los Hz de la pantalla, como en la beta 142. Esos cuadros de más no se veían y calentaban el teléfono hasta bajarle el reloj a sus núcleos rápidos. «Sin límite» sigue igual.": "An FPS limit above your screen's Hz (240 on a 120 Hz screen) stays at the screen's Hz again, as in beta 142. Those extra frames were never seen and heated the phone until it lowered the clock of its fast cores. «No limit» stays the same.",
    "Mando directo": "Direct controller",
    "Cada pulsación del mando va al juego al instante, por su propio camino: ya no espera la vuelta de la pantalla. Antes podía esperar hasta 16 ms, casi un cuadro de retraso.": "Each controller press goes to the game at once, by its own way: it no longer waits for the screen's turn. Before, it could wait up to 16 ms, almost a frame of lag.",
    "FPS estables en todos los teléfonos": "Steady FPS on every phone",
    "Ningún nivel de calidad pone ya «Sin límite». Si lo tenías porque la app lo puso sola al instalar (de la 0.0.1 a la 0.0.3), pasa a 60 FPS una sola vez; puedes volver a elegir el límite que quieras.": "No quality level sets «No limit» any more. If you had it because the app set it by itself at install (0.0.1 to 0.0.3), it goes to 60 FPS once; you can choose any limit again.",
    "Micro y chat donde quieras": "Mic and chat wherever you want",
    "En una sala, mantén el dedo sobre el aviso del micro o sobre el botón de chat y arrástralo: se queda donde lo dejes. Un toque sigue silenciando el micro o abriendo el chat.": "In a room, hold your finger on the mic notice or on the chat button and drag it: it stays where you leave it. A tap still mutes the mic or opens the chat.",
    // (0.0.5) the news
    "Pad direccional": "D-pad",
    "Corrección menor.": "Minor fix.",
    "Más fluida en todos los teléfonos": "Smoother on every phone",
    "La app ya no va marcada como «depurable». Android dejaba de optimizarla y revisaba cada paso entre la app y el motor, varias veces en cada cuadro; ahora corre como una app normal.": "The app is no longer marked «debuggable». Android stopped optimising it and checked every step between the app and the engine, several times a frame; now it runs as a normal app.",
    "Vida «Estilo Rise», nueva": "«Rise style» health, new",
    "Cada barra mide tu máximo real y crece al comer. Las dos con el mismo grosor y marco negro fino; empiezan en «>» junto al reloj; lo que falta se ve oscuro con un filo claro. Al final, el corte, dos rayas y el triángulo, amarillos con la barra llena.": "Each bar is as long as your real maximum and grows when you eat. Both equally thick with a thin black frame; they start in a «>» by the clock; what is missing is dark with a light rim. At the end, the cut, two strokes and the triangle, yellow with the bar full.",
    "Mando: arco y ballestas": "Controller: bow and bowguns",
    "Con el arco o una ballesta fuera, la palanca derecha gira al cazador y la cámara con él, así el disparo va a donde miras. En la mira, la palanca arriba apunta arriba.": "With the bow or a bowgun out, the right stick turns the hunter and the camera with him, so the shot goes where you look. In the sight, the stick up aims up.",
    "Mandos que no se reconocían": "Controllers that were not recognised",
    "Un mando que Android no conocía ya no se queda sin botones: la app le da un reparto y lo abre como los demás. Si un botón queda en otro sitio, se cambia en «Estilo y botones».": "A controller Android did not know no longer stays without buttons: the app gives it a layout and opens it like the others. If a button lands elsewhere, change it in «Style and buttons».",
    "Menú radial primero en Rápidos": "Radial menu first in Quick",
    "En Rápidos, el menú radial va el primero. Si ya tenías tus ajustes fijados, sube al inicio una sola vez; si lo habías quitado, sigue fuera.": "In Quick, the radial menu comes first. If you already had pinned settings, it moves to the top once; if you had removed it, it stays out.",
    "Menos espacio ocupado": "Less space used",
    "La app borra sola lo que dejaba atrás: los archivos temporales de la recompilación, su trabajo tras dos días sin usarlo o al cancelarla, la copia de una actualización ya instalada y la caché de shaders si pasa de 600 MB. «Copiar registro» dice cuánto ocupa cada carpeta.": "The app clears by itself what it left behind: the recompilation's temporary files, its work after two days unused or when cancelled, the copy of an update already installed and the shader cache past 600 MB. «Copy log» says how much each folder takes.",
    "Tus ajustes sin errores viejos": "Your settings without old errors",
    "Al abrir una versión nueva, la app corrige en tus ajustes lo que una versión anterior dejó mal, una sola vez. También con los ajustes que vuelven del respaldo.": "When a new version opens, the app corrects in your settings what an earlier version left wrong, once. Also with the settings that come back from the backup.",
    "Todo conectado": "Everything connected",
    "Cada versión comprueba antes de salir que cada ajuste del menú, cada acción del mando y cada función llegan al motor: si algo queda suelto, no se publica.": "Before it ships, each version checks that every menu setting, every controller action and every function reaches the engine: if anything is left loose, it is not published.",
    "Actualizar sin cortes en Xiaomi": "Updating without cuts on Xiaomi",
    "En Xiaomi, Redmi y POCO la actualización va directo a la pantalla de instalación de Android. Si falta el permiso de instalar apps, se abre su ajuste y, al volver con él activado, la instalación sigue sola.": "On Xiaomi, Redmi and POCO the update goes straight to Android's install screen. If the permission to install apps is missing, its setting opens and, coming back with it on, the install carries on by itself.",
    "El rendimiento de la última beta": "The performance of the last beta",
    "El motor es el de la última beta (172), con el mismo dibujado, el mismo reparto de hilos y el mismo ritmo, y el límite de FPS que elijas se cumple como en ella.": "The engine is the last beta's (172), with the same drawing, the same threads and the same pace, and the FPS limit you choose is kept as in it.",
    "En Límite de FPS hay un interruptor nuevo, «Liberar FPS». Encendido (de fábrica, como en la última beta) el juego hace todos los cuadros del límite; apagado, el límite no pasa de los Hz de la pantalla, con menos calor y batería.": "In FPS limit there is a new switch, «Free FPS». On (the default, as in the last beta) the game makes every frame of the limit; off, the limit does not go past the screen's Hz, with less heat and battery.",
    "Actualizar también en Xiaomi": "Updating on Xiaomi too",
    "En teléfonos que cortaban la instalación sin preguntar (Xiaomi y otros), la app abre la pantalla de instalación de Android con la versión ya bajada y comprobada. Si falta el permiso de instalar apps, abre su ajuste y luego basta volver a tocar Actualizar.": "On phones that ended the install without asking (Xiaomi and others), the app opens Android's install screen with the version already downloaded and checked. If the permission to install apps is missing, it opens its setting, and then you just tap Update again.",
    "Liberar FPS": "Free FPS",
    "En Límite de FPS hay un interruptor nuevo, «Liberar FPS». Apagado (de fábrica) el límite no pasa de los Hz de la pantalla, como en la beta 142; activado, el juego hace todos los cuadros del límite, aunque la pantalla no los muestre.": "In FPS limit there is a new switch, «Free FPS». Off (the default) the limit does not go past the screen's Hz, as in beta 142; on, the game makes every frame of the limit, even if the screen does not show them.",
    "Beber en marcha: caminar y correr otra vez": "Drink on the move: walking and running again",
    "El port reconoce si vas corriendo por la velocidad real del cazador, así que al beber camina o corre como tú lo mueves. La bebida dura lo mismo que en el juego.": "The port tells a run by the hunter's real speed, so while drinking it walks or runs as you move it. The drink lasts as long as in the game.",
    "Camina o corre al beber desde el primer trago, también en una instalación nueva: antes esperaba a verte caminar en esa sesión y solo se veía la acción de consumir. Reconoce la carrera por la velocidad real del cazador. La bebida dura lo mismo que en el juego.": "Walk or run while drinking from the first sip, on a new install too: before, it waited to see you walk in that session and only the drinking showed. It tells a run by the hunter's real speed. The drink lasts as long as in the game.",
    "Menú radial: solo lo que asignas": "Radial menu: only what you assign",
    "La rueda ya no se llena sola con los primeros objetos de la bolsa: muestra solo los objetos que tú le pones. Vacía, no enseña nada.": "The wheel no longer fills itself with the first items of the pouch: it shows only the items you put on it. Empty, it shows nothing.",
    "Espada y escudo: botones de combate": "Sword and shield: combat buttons",
    "Sin la opción de beber: Corte vertical, Corte ascendente, Corte lateral y Guardia. Tras un corte se encienden Tajo giratorio y Golpe de escudo; manteniendo el lateral, Tajo cargado con su carga. En guardia, Envainar queda apagado.": "No drink option: Vertical slash, Rising slash, Side slash and Guard. After a slash, Round slash and Shield bash light up; holding the side key, Charged slash with its charge. While guarding, Sheathe stays off.",
    "Colocar los menús, en su sitio": "Place the menus, in its place",
    "«Colocar los menús del juego» está en HUD › Distribución, junto a «Editar elementos del juego» y «Mostrar pantalla inferior». Antes caía en Sistema › Otros.": "«Place the game's menus» is in HUD › Layout, next to «Edit the game's elements» and «Show the lower screen». Before, it fell into System › Others.",
    "Colocar los menús del juego, de vuelta": "Place the game's menus, back again",
    "En HUD vuelve «Colocar los menús del juego»: con un menú del juego abierto, mueve, agranda, achica u oculta cada bloque que dibuja, también lo que traía la pantalla inferior. Se aplica al momento y se guarda.": "«Place the game's menus» is back in HUD: with a game menu open, move, enlarge, shrink or hide each block it draws, also what the lower screen had. It applies at once and is saved.",
    "Al terminar, el lanzador dice cuántos shaders quedaron listos y el botón pasa a «Precargar otra vez ✓». Antes leía otra carpeta y siempre decía que no terminó.": "When it ends, the launcher says how many shaders are ready and the button becomes «Preload again ✓». It used to read another folder and always said it had not finished.",
    "Si al jugar aparecieron shaders nuevos, el botón dice cuántos faltan («Precargar 12 nuevos») y al tocarlo se generan solo esos; los de antes salen de la caché en segundos.": "If new shaders came up while playing, the button says how many are missing («Preload 12 new») and tapping it generates only those; the earlier ones come from the cache in seconds.",
    'App al día ✓': 'App up to date ✓',
    "App al día": "App up to date",
    "Al abrir el lanzador, si no hay versión nueva, la pastilla bajo «Novedades» dice «App al día ✓»; y la primera vez tras instalar una versión, la línea de abajo dice cuál quedó instalada.": "When the launcher opens with no new version, the pill under «What's new» says «App up to date ✓»; and the first time after installing a version, the line below says which one is installed.",
    'Precargar otra vez ✓': 'Preload again ✓',
    "Árbol de armas: cruceta, Confirmar y Volver": "Weapon tree: pad, Confirm and Back",
    "Los niveles no tocan tus FPS": "Levels leave your FPS alone",
    "Cada nivel de calidad pone su resolución, bordes, nitidez y sombras, y deja tu límite de FPS como está.": "Each quality level sets its resolution, edges, sharpness and shadows, and leaves your FPS limit as it is.",
    "Tus ajustes gráficos se quedan": "Your graphics settings stay",
    "El límite de FPS, la calidad y la resolución que eliges a mano ya no vuelven solos a «Sin límite» ni a otro nivel: al cambiarlos tú, «Automático» se apaga y todo queda como lo pusiste.": "The FPS limit, quality and resolution you pick by hand no longer go back to «No limit» or to another level on their own: when you change them, «Automatic» turns off and everything stays as you set it.",
    "Barra de vida de los monstruos: se apaga": "Monster health bar: it turns off",
    "El interruptor de la barra de vida de los monstruos en Añadidos › Barras de caza vuelve a funcionar: apagada, la barra desaparece.": "The monster health bar switch in Add-ons › Hunt bars works again: turned off, the bar goes away.",
    "Resolución interna: toda la escala": "Internal resolution: the whole scale",
    "«Resolución interna» ofrece la escala completa en todos los teléfonos, desde ×0.5. En los teléfonos con un fallo de su controlador gráfico, ahí mismo se explica qué puede pasar por debajo de ×3.": "«Internal resolution» offers the full scale on every phone, from ×0.5. On phones with a fault in their graphics driver, the same page explains what can happen below ×3.",
    "Contador de FPS": "FPS counter",
    "Sin marco: el número y una gráfica de rejilla fina con los bordes degradados. Un toque lo deja en solo el número; otro toque y vuelve todo. Jugando no se mueve: su sitio se cambia en HUD › «Editar elementos del juego».": "No frame: the number and a fine grid graph with faded edges. A tap leaves just the number; another tap and it all comes back. It does not move while playing: its place is changed in HUD › «Edit game elements».",
    "Límite de FPS por encima de la pantalla": "FPS limit above the screen's rate",
    "Un límite por encima de los Hz de la pantalla (240 en una de 120 Hz) se cumple: el juego hace todos esos cuadros y el contador los cuenta. Con «Ritmo de FPS» activado, el tope es el de la pantalla.": "A limit above the screen's Hz (240 on a 120 Hz one) is met: the game makes all those frames and the counter counts them. With «FPS pace» on, the cap is the screen's.",
    "Tus botones se guardan": "Your buttons are kept",
    "La colocación de todos los botones se guarda al salir, también los que añades y los de un tipo de control propio.": "The placing of every button is saved when you leave, the ones you add and those of a control type of your own too.",
    "HUD: apartado para ajustar los botones": "HUD: a section to adjust the buttons",
    "En HUD, el apartado «Botones» tiene «Ajustar los botones»: abre el mismo editor de Controles › Botones, que sigue en su sitio.": "In HUD, the «Buttons» section has «Adjust the buttons»: it opens the same editor as Controls › Buttons, which stays where it is.",
    "Clásico 3DS": "Classic 3DS",
    "Un tipo de control con la palanca siempre a la vista y su seguro de carrera: tócalo y corres solo. Los botones que creas con un tipo de control salen solo con ese tipo.": "A control type with the stick always in sight and its run lock: tap it and you run by yourself. The buttons you make with a control type show only with that type.",
    "Conversaciones": "Conversations",
    "El botón de diálogo rápido sale siempre al hablar. Cuando una conversación te hace una pregunta (como un «Sí / No»), salen las flechas de izquierda y derecha para elegir; en las demás conversaciones no sale la cruceta. En plena misión, el botón de la mano pasa a ser la nube de diálogo mientras alguien te habla.": "The quick dialogue button always shows when talking. When a conversation asks you a question (like a «Yes / No»), the left and right arrows come out to choose; in every other conversation the d-pad does not show. In the middle of a quest, the hand button becomes the dialogue cloud while someone talks to you.",
    "Inicio y Crear personaje al tacto": "Start and Create character by touch",
    "En el título, las partidas y Crear personaje no sale la cruceta: sus menús responden al dedo, también los cuadros de Sí / No del título y la L y la R del letrero «Categoría».": "On the title, the saves and Create character the d-pad does not show: their menus answer to the finger, the title's Yes / No boxes and the L and R of the «Category» sign too.",
    "Vídeos de la historia": "Story videos",
    "En las cinemáticas y en los vídeos se quitan todos los botones: solo quedan «Saltar» y el engranaje.": "In the cutscenes and the videos every button goes away: only «Skip» and the gear stay.",
    "El engranaje siempre a mano": "The gear always at hand",
    "Aunque apagues «Visibilidad de controles» o estés escribiendo un nombre, el engranaje se queda en pantalla para volver al menú.": "Even if you turn «Controls visibility» off or are typing a name, the gear stays on the screen to go back to the menu.",
    "Fijar objetivo": "Lock on target",
    "En Añadidos › Fijar objetivo eliges cómo se comporta el botón redondo: «Del port» (la cámara sigue al monstruo) o «Clásico» (como en la consola). Con «Del port» los disparos no se giran solos, y un golpe solo se gira cuando atacas de cerca: va a la parte fijada (cabeza, cola, pata), no al centro.": "In Add-ons › Lock on target you choose how the round button behaves: «The port's» (the camera follows the monster) or «Classic» (as on the console). With «The port's» the shots do not turn by themselves, and a blow only turns when you attack from close: it goes to the locked part (head, tail, leg), not to the centre.",
    "Arco y ballestas: arma y cámara juntas": "Bow and bowguns: weapon and camera together",
    "Con «Apuntado libre», al arrastrar el botón de disparo gira el cazador entero y la cámara gira con él: la vista apunta siempre donde apunta el arma. Arriba y abajo también: la vista va hacia donde va el dedo, fuera y dentro de la mira.": "With «Free aim», dragging the shot button turns the whole hunter and the camera turns with it: the view always points where the weapon points. Up and down too: the view goes where the finger goes, out of the sight and in it.",
    "Barras de caza": "Hunt bars",
    "En Añadidos › Barras de caza están la vida, el filo y las canciones, y la barra de vida de los monstruos con su propio interruptor. Su lugar y su tamaño se cambian en HUD › «Editar elementos del juego».": "In Add-ons › Hunt bars are the health, the sharpness and the songs, and the monsters' health bar with its own switch. Their place and size are changed in HUD › «Edit game elements».",
    "Barra Estilo Wilds": "Wilds style bar",
    "La vida y la estamina miden lo que tienes: crecen al comer y la línea gris marca el tope. La vida es un trenzado que se abre con el daño; en vida crítica se aprieta y parpadea en rojo.": "Health and stamina measure what you have: they grow when you eat and the grey line marks the top. Health is a braid that opens with the damage; at critical health it tightens and blinks red.",
    "Filo del arma": "Weapon sharpness",
    "«Filo del arma» es un solo interruptor: Filo Rise o el medidor del juego.": "«Weapon sharpness» is a single switch: Rise sharpness or the game's own gauge.",
    "Beber en marcha, con su interruptor": "Drink on the move, with its switch",
    "En Añadidos › Beber en marcha eliges si el cazador puede caminar o correr mientras bebe, o si se queda quieto como en el juego.": "In Add-ons › Drink on the move you choose whether the hunter can walk or run while drinking, or stays still as in the game.",
    "Menú radial: color, tamaño y baúl": "Radial menu: colour, size and box",
    "En Añadidos › Menú radial eliges su color, el color de su rayo y su tamaño. Con «Usar objetos del baúl» encendido, un objeto de la rueda que no llevas sale de tu baúl al elegirlo, uno cada vez.": "In Add-ons › Radial menu you choose its colour, its ray's colour and its size. With «Use items from the item box» on, a wheel item you don't carry comes out of your box when you pick it, one at a time.",
    "Menú radial: solo lo que tienes, y con mando": "Radial menu: only what you have, and with a controller",
    "La rueda muestra solo los objetos que tienes: una casilla cuyo objeto no llevas queda vacía y vuelve a llenarse cuando lo consigues. Con mando, mantén L1 / LB para abrirla, gira la palanca derecha hasta el objeto y suelta para usarlo; ese botón sigue haciendo lo suyo (cámara y objetos).": "The wheel shows only the items you have: a slot whose item you don't carry stays empty and fills again when you get it. With a controller, hold L1 / LB to open it, turn the right stick to the item and release to use it; that button keeps doing its own (camera and items).",
    "En línea: servidores": "Online: servers",
    "En línea › Servidores muestra las salas de Monster Hunter y, en su propio grupo «Otras salas de 3DS», las salas públicas de otros juegos. Los servidores del port no se pueden quitar por error, y una lista que no responde lo dice, con «Reintentar».": "Online › Servers shows the Monster Hunter rooms and, in their own group «Other 3DS rooms», the public rooms of other games. The port's servers cannot be removed by mistake, and a list that does not answer says so, with «Retry».",
    "Chat de la sala al centro": "The room's chat at the centre",
    "Al tocar el icono de chat, los mensajes salen en el centro sobre un degradado suave, con el teclado del port listo para escribir. Tocar un lugar vacío o el icono vuelve a la partida.": "When you tap the chat icon, the messages show at the centre over a soft gradient, with the port's keyboard ready to type. Tapping an empty place or the icon goes back to the game.",
    "El juego baja de volumen cuando alguien habla": "The game gets quieter when someone speaks",
    "Con el chat de voz, el sonido del juego baja mientras alguien habla y vuelve solo al callar. Se ajusta en Chat de voz › «Volumen del juego mientras alguien habla»; 100 lo deja como está.": "With the voice chat, the game's sound goes down while someone speaks and comes back by itself when they stop. It is set in Voice chat › «Game volume while someone speaks»; 100 leaves it as it is.",
    'Rechazado: prepáralo o consigue una copia de Project Zax.': 'Rejected: prepare it or get a copy of Project Zax.',
  };
  // what archivo.js writes with a name or a number after it
  const PREFIX = [[/^Añadido: /, 'Added: '], [/^Identificador de las herramientas de MH4UltimateDC: /, "MH4UltimateDC's tools' identifier: "],
                  [/^Carpeta añadida a Ubicaciones: /, 'Folder added to Locations: '],
                  [/^Copiando archivos · /, 'Copying files · '], [/^Extrayendo el mod · /, 'Extracting the mod · '],
                  [/^Leyendo /, 'Reading '], [/^No se pudo copiar el registro: /, 'The log could not be copied: '],
                  [/^Huellas \(SHA-256\):/, 'Fingerprints (SHA-256):'],
                  [/^MH4U-Project Zax (\S+) · actualización (\d+) · /, 'MH4U-Project Zax $1 · update $2 · '],  // (older sheets)
                  // (0.2.0-beta 138, Zax: «en inglés y español, no te olvides de nada»)
                  [/^Novedades de la ([\d.]+[a-z]?)$/, 'News in $1'],
                  // (0.2.0-beta 171) the update's line under the brand
                  [/^Versión instalada: /, 'Installed version: '],
                  [/^Actualizar a la versión nueva$/, 'Update to the new version'], [/^Actualizar a /, 'Update to '],
                  [/^Descargando… /, 'Downloading… '],
                  [/^Está al día\. Versión instalada: /, 'Up to date. Installed version: '], [/^Está al día\.$/, 'Up to date.'],
                  [/^Hay una versión nueva disponible\./, 'A new version is available.'],
                  [/^La recompilación se detuvo en «([^»]*)»\. Lo que ya hizo se guarda\.$/, 'The recompilation stopped at «$1». What it already did is kept.'],
                  [/^Biblioteca y \.id guardados en «([^»]*)»\.( Los anteriores quedaron en «anteriores»\.)?$/, (m, c, a) => 'Library and .id saved in «' + c + '».' + (a ? ' The previous ones are in «anteriores».' : '')],
                  // (0.0.1 · 225) the two files «Recompilar» makes, in the list of the game's files: their note had no English
                  [/ \(lo genera «Recompilar»\)$/, ' (made by «Recompile»)'],
                  [/^Precargar (\d+) nuevos?$/, (m, n) => 'Preload ' + n + ' new'],
                  [/^Actualizada a la (.+)\.$/, 'Updated to $1.'], [/^Actualizada\.$/, 'Updated.']];
  const ATTRS = ['aria-label', 'placeholder', 'title'];
  const KEY = 'zax-idioma';
  let lang = 'es';
  try {
    // (0.4.65) a page opened in the launcher's frame (creditos.html?lang=en) takes the launcher's language
    const asked = new URLSearchParams(location.search).get('lang');
    const saved = asked === 'en' || asked === 'es' ? asked : localStorage.getItem(KEY);
    lang = saved === 'en' || saved === 'es' ? saved : String(navigator.language || 'es').toLowerCase().startsWith('es') ? 'es' : 'en';
  } catch {}
  const spanish = new WeakMap();   // a text node: its Spanish; an element: {attribute: its Spanish}

  function english(text) {
    const t = text.trim();
    if (!t) return null;
    if (Object.prototype.hasOwnProperty.call(EN, t)) return text.replace(t, EN[t]);
    for (const [re, to] of PREFIX) if (re.test(t)) return text.replace(t, t.replace(re, to));
    return null;
  }
  function textNode(node) {
    const en = english(node.nodeValue);
    if (en !== null && en !== node.nodeValue) { spanish.set(node, node.nodeValue); node.nodeValue = en; }
  }
  function attributes(el) {
    for (const a of ATTRS) {
      const v = el.getAttribute(a);
      if (!v) continue;
      const en = english(v);
      if (en !== null && en !== v) { const kept = spanish.get(el) || {}; kept[a] = v; spanish.set(el, kept); el.setAttribute(a, en); }
    }
  }
  function walk(root, visit) {
    if (root.nodeType === 3) { visit(root); return; }
    if (root.nodeType !== 1) return;
    if (root.closest?.('script,style')) return;
    visit(root);
    const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
    for (let n = w.nextNode(); n; n = w.nextNode()) {
      if (n.nodeType === 1 && (n.tagName === 'SCRIPT' || n.tagName === 'STYLE')) continue;
      visit(n);
    }
  }
  const toEnglish = n => (n.nodeType === 3 ? textNode(n) : attributes(n));
  const toSpanish = n => {
    const kept = spanish.get(n);
    if (kept === undefined) return;
    if (n.nodeType === 3) n.nodeValue = kept;
    else for (const a of Object.keys(kept)) n.setAttribute(a, kept[a]);
    spanish.delete(n);
  };
  let title = document.title;
  function apply() {
    document.documentElement.lang = lang;
    if (lang === 'en') { walk(document.body, toEnglish); title = document.title; const t = english(title); if (t) document.title = t; }
    else { walk(document.body, toSpanish); const back = Object.keys(EN).find(k => EN[k] === document.title); if (back) document.title = back; }
    for (const b of document.querySelectorAll('.langs button')) b.setAttribute('aria-pressed', b.dataset.lang === lang);
    try { window.Estuche?.idiomaDelJuego?.(lang); } catch {}
  }
  new MutationObserver(list => {
    if (lang !== 'en') return;
    for (const m of list) {
      if (m.type === 'characterData') textNode(m.target);
      else if (m.type === 'attributes') attributes(m.target);
      else for (const n of m.addedNodes) walk(n, toEnglish);
    }
  }).observe(document.documentElement, { subtree: true, childList: true, characterData: true, attributes: true, attributeFilter: ATTRS });

  // the pair, beside the theme's; (0.2.0-beta 141, Zax: «no vi ningún botón para inglés en el launcher»: the theme's row
  // left the page, and the pair went with it; now it sits in the header, at its right, before «Créditos»)
  const themes = document.querySelector('.themes') || document.querySelector('header h1');
  if (themes) {
    const pair = document.createElement('div');
    pair.className = 'langs';
    pair.setAttribute('role', 'group');
    pair.setAttribute('aria-label', 'Idioma');
    for (const code of ['es', 'en']) {
      const b = document.createElement('button');
      b.type = 'button';
      b.dataset.lang = code;
      b.lang = code;
      b.textContent = code.toUpperCase();
      b.onclick = () => { if (lang === code) return; lang = code; try { localStorage.setItem(KEY, lang); } catch {} apply(); };
      pair.append(b);
    }
    themes.after(pair);
  }
  // (171) set: the choice of the two-option screen shown the first time (entrada.js)
  window.ZaxIdioma = { get lang() { return lang; }, english,
    set(code) { if (code !== 'es' && code !== 'en') return; lang = code; try { localStorage.setItem(KEY, lang); } catch {} apply(); } };
  apply();
})();

// (0.4.65) «Créditos» opens creditos.html over the page, in a frame (the launcher's WebView lets only that page into a
// frame); its own «Volver» says so with a message, and so does Close. Zax, 0.4.65: «mejor deja en blanco todo, aún no
// créditos»: the button stays hidden in a private test build (the app's PRUEBA_PRIVADA, Estuche.pruebaPrivada) and
// outside the app; a build given to anyone else shows it.
(() => {
  const open = document.getElementById('credits');
  if (!open) return;
  let privada = true;
  try { privada = window.Estuche?.pruebaPrivada?.() ?? true; } catch {}
  open.hidden = privada !== false;
  if (open.hidden) return;
  let layer = null;
  const close = () => { if (layer) layer.hidden = true; open.focus(); };
  open.addEventListener('click', () => {
    if (!layer) {
      layer = document.createElement('div');
      layer.className = 'credits-layer';
      layer.setAttribute('role', 'dialog');
      layer.setAttribute('aria-label', 'Créditos y licencias');
      const panel = document.createElement('div');
      panel.className = 'credits-panel';
      const head = document.createElement('div');
      head.className = 'credits-head';
      const title = document.createElement('b');
      title.textContent = 'Créditos y licencias';
      const shut = document.createElement('button');
      shut.type = 'button';
      shut.textContent = 'Cerrar';
      shut.onclick = close;
      head.append(title, shut);
      const frame = document.createElement('iframe');
      frame.src = 'creditos.html?lang=' + ((window.ZaxIdioma && window.ZaxIdioma.lang) || 'es');
      frame.title = 'Créditos y licencias';
      panel.append(head, frame);
      layer.append(panel);
      layer.addEventListener('click', e => { if (e.target === layer) close(); });
      document.body.append(layer);
    }
    layer.hidden = false;
  });
  window.addEventListener('message', e => { if (e.data && e.data.tipo === 'cerrarCreditos') close(); });
  document.addEventListener('keydown', e => { if (e.key === 'Escape' && layer && !layer.hidden) close(); });
})();
