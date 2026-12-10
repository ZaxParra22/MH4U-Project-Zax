'use strict';
// (Zax eligió la opción B: «en el apartado izquierdo donde sale Project Zax quiero información de la update»)
// Las novedades de esta versión: una línea bajo el nombre del proyecto que abre una hoja sobre el panel
// izquierdo. Lo de cada versión se escribe solo aquí (NOVEDADES); el punto naranja se apaga cuando ya se abrió una vez.
// Los iconos son propios, de trazo blanco sobre el negro del tema.
(() => {
  const NOVEDADES = {
    version: '0.0.7', actualizacion: '0.0.7', fecha: '10-12-2026',  // (the public version: no beta, no build number)
    // (0.0.7) what it changes since 0.0.6 (0.0.6's sheet is in git history)
    items: [
      ["pantalla", "Primera persona", "En Añadidos › Primera persona ves la caza desde los ojos del cazador: la vista sigue su cabeza al correr, rodar y golpear, y se ven sus manos, brazos y armadura. Seis ajustes, cada uno con su Restablecer."],
      ["sala", "Cámara libre en el pueblo", "En Añadidos › Pueblo, donde el juego no deja girar la cámara, ahora la giras con el dedo, en tercera o en primera persona."],
      ["boton", "Un toque es un toque", "En los menús del juego cada toque es una pulsación, aunque el dedo se quede: el primero elige y el segundo avanza. Las flechas verdes, también las de la encargada, pasan de página como la cruceta izquierda y derecha."],
      ["escudo", "Arena y Herrería al tacto", "En la Arena eliges el equipo tocando cada botón y cada arma. En la Herrería, sus piezas de la pantalla inferior pasan a la principal, con X e Y junto a los avisos del juego, sin fondo naranja y el arma dentro de su recuadro."],
      ["gema", "Menú radial", "Sin consumibles infinitos. Con «Usar objetos del baúl», en el pueblo, el menú avisa cuando un objeto sale del baúl y cuántos quedan."],
      ["vida", "Beber en marcha", "El cazador avanza mientras bebe solo si empezó a beber corriendo; caminando, bebe en su sitio."],
      ["ajustes", "Salir y Reiniciar", "En el menú, encima de Reporte, «Salir» y «Reiniciar» preguntan antes si guardaste tu partida. Al restaurar una partida o cambiar las texturas, un aviso te ofrece reiniciar para cargarlas."],
      ["pantalla", "Distribución de fábrica nueva", "Los 147 bloques de los menús del juego y el botón de fijar vienen colocados como en la distribución oficial. El chat y el micrófono se mueven en cuanto los arrastras; el chat es más oscuro y su teclado va delante."],
      ["disco", "Apoya el proyecto", "«Donar» en el inicio, sobre «Enviar reporte», y Ko-fi en Extra › Comunidad, para apoyar a ProjectZax."],
      ["escudo", "Más estable", "Fuera los registros de medición de las pruebas: el registro solo guarda avisos, errores y resúmenes."],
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
