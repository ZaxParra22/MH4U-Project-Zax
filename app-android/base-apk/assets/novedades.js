'use strict';
// (Zax eligió la opción B: «en el apartado izquierdo donde sale Project Zax quiero información de la update»)
// Las novedades de esta versión: una línea bajo el nombre del proyecto que abre una hoja sobre el panel
// izquierdo. Lo de cada versión se escribe solo aquí (NOVEDADES); el punto naranja se apaga cuando ya se abrió una vez.
// Los iconos son propios, de trazo blanco sobre el negro del tema.
(() => {
  const NOVEDADES = {
    version: '0.0.1', actualizacion: '0.0.1', fecha: '6-12-2026',  // (the public version: no beta, no build number)
    // (0.0.1) lo que trae la primera versión pública, no los cambios entre entregas internas
    items: [
      ["escudo", "Primera versión pública", "MH4U-Project Zax 0.0.1 reúne todo el trabajo hecho hasta hoy. Desde aquí, cada versión nueva cuenta sus cambios en esta hoja."],
      ["escudo", "Idioma, aviso oficial y actualización", "La primera vez eliges Español o English y lees un mensaje de Zax, que sale una sola vez. Después viene el aviso de distribución oficial (solo por GitHub), una vez por versión. Cuando sale una versión nueva, la app lo dice al abrirla y con una notificación, y con «Actualizar ahora» la baja del repositorio oficial y la instala."],
      ["escudo", "Créditos y licencias, a la vista", "El botón «Créditos» del inicio y «Acerca de» en el menú del port abren la página de créditos y licencias."],
      ["gema", "Base de fábrica de Zax", "Una instalación nueva arranca con la distribución de Zax: botones y perfiles, HUD, los menús del juego ya colocados con su zona táctil, menú radial y sus funciones. Si ya tienes tus ajustes, no se toca nada."],
      ["ajustes", "Arranque limpio: efectos, red y voz apagados", "En una instalación nueva los gráficos arrancan en el nivel que le toca a tu teléfono, con todos los efectos y estilos visuales apagados. La red, «Entrar solo al jugar» y el chat de voz también vienen apagados, para que los enciendas tú."],
      ["ajustes", "Calidad gráfica por niveles", "Cada nivel pone su resolución, bordes, nitidez y sombras, y no toca los efectos ni tu límite de FPS. Si cambias algo a mano, el nivel pasa a «Custom»."],
      ["ajustes", "Resolución interna: toda la escala", "«Resolución interna» ofrece la escala completa en todos los teléfonos, desde ×0.5. En los teléfonos con un fallo de su controlador gráfico, ahí mismo se explica qué puede pasar por debajo de ×3."],
      ["ajustes", "Tus ajustes gráficos se quedan", "El límite de FPS, la calidad y la resolución que eliges a mano ya no vuelven solos a «Sin límite» ni a otro nivel: al cambiarlos tú, «Automático» se apaga y todo queda como lo pusiste."],
      ["gema", "Barra de vida de los monstruos: se apaga", "El interruptor de la barra de vida de los monstruos en Añadidos › Barras de caza vuelve a funcionar: apagada, la barra desaparece."],
      ["ajustes", "Contador de FPS", "Sin marco: el número y una gráfica de rejilla fina con los bordes degradados. Un toque lo deja en solo el número; otro toque y vuelve todo. Jugando no se mueve: su sitio se cambia en HUD › «Editar elementos del juego»."],
      ["ajustes", "Límite de FPS por encima de la pantalla", "Un límite por encima de los Hz de la pantalla (240 en una de 120 Hz) se cumple: el juego hace todos esos cuadros y el contador los cuenta. Con «Ritmo de FPS» activado, el tope es el de la pantalla."],
      ["boton", "Tus botones se guardan", "La colocación de todos los botones se guarda al salir, también los que añades y los de un tipo de control propio."],
      ["boton", "HUD: apartado para ajustar los botones", "En HUD, el apartado «Botones» tiene «Ajustar los botones»: abre el mismo editor de Controles › Botones, que sigue en su sitio."],
      ["boton", "Clásico 3DS", "Un tipo de control con la palanca siempre a la vista y su seguro de carrera: tócalo y corres solo. Los botones que creas con un tipo de control salen solo con ese tipo."],
      ["boton", "Conversaciones", "El botón de diálogo rápido sale siempre al hablar. Cuando una conversación te hace una pregunta (como un «Sí / No»), salen las flechas de izquierda y derecha para elegir; en las demás conversaciones no sale la cruceta. En plena misión, el botón de la mano pasa a ser la nube de diálogo mientras alguien te habla."],
      ["pantalla", "Inicio y Crear personaje al tacto", "En el título, las partidas y Crear personaje no sale la cruceta: sus menús responden al dedo, también los cuadros de Sí / No del título y la L y la R del letrero «Categoría»."],
      ["pantalla", "Vídeos de la historia", "En las cinemáticas y en los vídeos se quitan todos los botones: solo quedan «Saltar» y el engranaje."],
      ["ajustes", "El engranaje siempre a mano", "Aunque apagues «Visibilidad de controles» o estés escribiendo un nombre, el engranaje se queda en pantalla para volver al menú."],
      ["boton", "Fijar objetivo", "En Añadidos › Fijar objetivo eliges cómo se comporta el botón redondo: «Del port» (la cámara sigue al monstruo) o «Clásico» (como en la consola). Con «Del port» los disparos no se giran solos, y un golpe solo se gira cuando atacas de cerca: va a la parte fijada (cabeza, cola, pata), no al centro."],
      ["boton", "Arco y ballestas: arma y cámara juntas", "Con «Apuntado libre», al arrastrar el botón de disparo gira el cazador entero y la cámara gira con él: la vista apunta siempre donde apunta el arma. Arriba y abajo también: la vista va hacia donde va el dedo, fuera y dentro de la mira."],
      ["gema", "Barras de caza", "En Añadidos › Barras de caza están la vida, el filo y las canciones, y la barra de vida de los monstruos con su propio interruptor. Su lugar y su tamaño se cambian en HUD › «Editar elementos del juego»."],
      ["gema", "Barra Estilo Wilds", "La vida y la estamina miden lo que tienes: crecen al comer y la línea gris marca el tope. La vida es un trenzado que se abre con el daño; en vida crítica se aprieta y parpadea en rojo."],
      ["ajustes", "Filo del arma", "«Filo del arma» es un solo interruptor: Filo Rise o el medidor del juego."],
      ["boton", "Beber en marcha, con su interruptor", "En Añadidos › Beber en marcha eliges si el cazador puede caminar o correr mientras bebe, o si se queda quieto como en el juego."],
      ["ajustes", "Menú radial: color, tamaño y baúl", "En Añadidos › Menú radial eliges su color, el color de su rayo y su tamaño. Con «Usar objetos del baúl» encendido, un objeto de la rueda que no llevas sale de tu baúl al elegirlo, uno cada vez."],
      ["boton", "Menú radial: solo lo que tienes, y con mando", "La rueda muestra solo los objetos que tienes: una casilla cuyo objeto no llevas queda vacía y vuelve a llenarse cuando lo consigues. Con mando, mantén L1 / LB para abrirla, gira la palanca derecha hasta el objeto y suelta para usarlo; ese botón sigue haciendo lo suyo (cámara y objetos)."],
      ["ajustes", "En línea: servidores", "En línea › Servidores muestra las salas de Monster Hunter y, en su propio grupo «Otras salas de 3DS», las salas públicas de otros juegos. Los servidores del port no se pueden quitar por error, y una lista que no responde lo dice, con «Reintentar»."],
      ["ajustes", "Chat de la sala al centro", "Al tocar el icono de chat, los mensajes salen en el centro sobre un degradado suave, con el teclado del port listo para escribir. Tocar un lugar vacío o el icono vuelve a la partida."],
      ["ajustes", "El juego baja de volumen cuando alguien habla", "Con el chat de voz, el sonido del juego baja mientras alguien habla y vuelve solo al callar. Se ajusta en Chat de voz › «Volumen del juego mientras alguien habla»; 100 lo deja como está."],
    ],
  };
  const ICONOS = {
    ajustes: '<path d="M4 7h10M18 7h2M4 17h4M12 17h8"/><circle cx="16" cy="7" r="2.2"/><circle cx="10" cy="17" r="2.2"/>',
    boton: '<rect x="3" y="8" width="18" height="8" rx="4"/><circle cx="16" cy="12" r="2.4"/>',
    pantalla: '<rect x="3" y="5" width="18" height="11" rx="1.5"/><path d="M9 20h6M12 16v4M11 8l-2 4h3l-1 3 3-4h-3l1-3"/>',
    reloj: '<circle cx="12" cy="13" r="7"/><path d="M12 9v4l2.5 2M9.5 3h5"/>',
    gema: '<path d="M7 4h10l4 5-9 11L3 9z"/><path d="M3 9h18M9 4l3 16 3-16"/>',
    escudo: '<path d="M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6z"/><path d="M9 12l2 2 4-4"/>',
    luna: '<path d="M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"/>',
  };
  const svg = cuerpo => '<svg viewBox="0 0 24 24" aria-hidden="true">' + cuerpo + '</svg>';
  const CLAVE = 'zax-novedades-vistas';
  const brand = document.querySelector('.brand');
  if (!brand) return;
  const boton = document.createElement('button');
  boton.type = 'button'; boton.className = 'nov'; boton.setAttribute('aria-haspopup', 'dialog');
  const punto = document.createElement('span'); punto.className = 'punto'; punto.setAttribute('aria-hidden', 'true');
  const titulo = document.createElement('span'); titulo.textContent = 'Novedades de la ' + NOVEDADES.actualizacion;
  boton.append(punto, titulo); boton.insertAdjacentHTML('beforeend', svg('<path d="M9 6l6 6-6 6"/>'));
  const hoja = document.createElement('section');
  hoja.className = 'hoja'; hoja.hidden = true; hoja.setAttribute('role', 'dialog'); hoja.setAttribute('aria-label', 'Novedades');
  const cab = document.createElement('h2'); cab.textContent = 'Novedades';
  const cerrar = document.createElement('button'); cerrar.type = 'button'; cerrar.className = 'cerrar'; cerrar.textContent = 'Cerrar';
  cab.append(cerrar);
  const sub = document.createElement('div'); sub.className = 'sub';
  sub.textContent = 'MH4U-Project Zax ' + NOVEDADES.version + ' · ' + NOVEDADES.fecha;
  const lista = document.createElement('ul');
  for (const [icono, t, d] of NOVEDADES.items) {
    const li = document.createElement('li');
    li.insertAdjacentHTML('beforeend', svg(ICONOS[icono] || ''));
    const texto = document.createElement('div'), b = document.createElement('b'), s = document.createElement('span');
    b.textContent = t; s.textContent = d; texto.append(b, s); li.append(texto); lista.append(li);
  }
  hoja.append(cab, sub, lista);
  brand.append(boton, hoja);
  let vistas = '';
  try { vistas = localStorage.getItem(CLAVE) || ''; } catch {}
  punto.hidden = vistas === String(NOVEDADES.actualizacion);
  boton.onclick = () => {
    hoja.hidden = false; punto.hidden = true; cerrar.focus();
    try { localStorage.setItem(CLAVE, String(NOVEDADES.actualizacion)); } catch {}
  };
  cerrar.onclick = () => { hoja.hidden = true; boton.focus(); };
  // (the phone's back key: the sheet closes first, then what archivo.js does with it)
  const antes = window.estucheAtras;
  window.estucheAtras = () => { if (!hoja.hidden) { cerrar.onclick(); return true; } return antes ? antes() : false; };
})();
