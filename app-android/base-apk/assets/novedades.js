'use strict';
// (Zax eligió la opción B: «en el apartado izquierdo donde sale Project Zax quiero información de la update»)
// Las novedades de esta versión: una línea bajo el nombre del proyecto que abre una hoja sobre el panel
// izquierdo. Lo de cada versión se escribe solo aquí (NOVEDADES); el punto naranja se apaga cuando ya se abrió una vez.
// Los iconos son propios, de trazo blanco sobre el negro del tema.
(() => {
  const NOVEDADES = {
    version: '0.0.5a', actualizacion: '0.0.5a', fecha: '7-12-2026',  // (the public version: no beta, no build number)
    // (0.0.5) what it changes since 0.0.4 (that version's sheet is in git history)
    items: [
      ["pantalla", "Pad direccional", "Corrección menor."],
      ["rayo", "Más fluida en todos los teléfonos", "La app ya no va marcada como «depurable». Android dejaba de optimizarla y revisaba cada paso entre la app y el motor, varias veces en cada cuadro; ahora corre como una app normal."],
      ["vida", "Vida «Estilo Rise», nueva", "Cada barra mide tu máximo real y crece al comer. Las dos con el mismo grosor y marco negro fino; empiezan en «>» junto al reloj; lo que falta se ve oscuro con un filo claro. Al final, el corte, dos rayas y el triángulo, amarillos con la barra llena."],
      ["boton", "Mando: arco y ballestas", "Con el arco o una ballesta fuera, la palanca derecha gira al cazador y la cámara con él, así el disparo va a donde miras. En la mira, la palanca arriba apunta arriba."],
      ["boton", "Mandos que no se reconocían", "Un mando que Android no conocía ya no se queda sin botones: la app le da un reparto y lo abre como los demás. Si un botón queda en otro sitio, se cambia en «Estilo y botones»."],
      ["gema", "Menú radial primero en Rápidos", "En Rápidos, el menú radial va el primero. Si ya tenías tus ajustes fijados, sube al inicio una sola vez; si lo habías quitado, sigue fuera."],
      ["disco", "Menos espacio ocupado", "La app borra sola lo que dejaba atrás: los archivos temporales de la recompilación, su trabajo tras dos días sin usarlo o al cancelarla, la copia de una actualización ya instalada y la caché de shaders si pasa de 600 MB. «Copiar registro» dice cuánto ocupa cada carpeta."],
      ["escudo", "Tus ajustes sin errores viejos", "Al abrir una versión nueva, la app corrige en tus ajustes lo que una versión anterior dejó mal, una sola vez. También con los ajustes que vuelven del respaldo."],
      ["ajustes", "Todo conectado", "Cada versión comprueba antes de salir que cada ajuste del menú, cada acción del mando y cada función llegan al motor: si algo queda suelto, no se publica."],
      ["escudo", "Actualizar sin cortes en Xiaomi", "En Xiaomi, Redmi y POCO la actualización va directo a la pantalla de instalación de Android. Si falta el permiso de instalar apps, se abre su ajuste y, al volver con él activado, la instalación sigue sola."],
    ],
  };
  const ICONOS = {
    ajustes: '<path d="M4 7h10M18 7h2M4 17h4M12 17h8"/><circle cx="16" cy="7" r="2.2"/><circle cx="10" cy="17" r="2.2"/>',
    boton: '<rect x="3" y="8" width="18" height="8" rx="4"/><circle cx="16" cy="12" r="2.4"/>',
    pantalla: '<rect x="3" y="5" width="18" height="11" rx="1.5"/><path d="M9 20h6M12 16v4M11 8l-2 4h3l-1 3 3-4h-3l1-3"/>',
    reloj: '<circle cx="12" cy="13" r="7"/><path d="M12 9v4l2.5 2M9.5 3h5"/>',
    gema: '<path d="M7 4h10l4 5-9 11L3 9z"/><path d="M3 9h18M9 4l3 16 3-16"/>',
    escudo: '<path d="M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6z"/><path d="M9 12l2 2 4-4"/>',
    sala: '<rect x="3" y="6" width="18" height="12" rx="2"/><circle cx="9" cy="12" r="2"/><circle cx="15" cy="12" r="2"/>',
    luna: '<path d="M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"/>',
    // (0.0.5) the bar of health, the lightning of a smoother app, a disc of space
    vida: '<path d="M6 9h12l-1.6 3H4.4z"/><path d="M6 14h12l-1.6 3H4.4z"/><path d="M19.5 9l1.5 3-1.5 3"/>',
    rayo: '<path d="M13 3L5 13h6l-1 8 8-10h-6z"/>',
    disco: '<ellipse cx="12" cy="7" rx="7" ry="3"/><path d="M5 7v10c0 1.7 3.1 3 7 3s7-1.3 7-3V7"/><path d="M5 12c0 1.7 3.1 3 7 3s7-1.3 7-3"/>',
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
