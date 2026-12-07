'use strict';
// (Zax eligió la opción B: «en el apartado izquierdo donde sale Project Zax quiero información de la update»)
// Las novedades de esta versión: una línea bajo el nombre del proyecto que abre una hoja sobre el panel
// izquierdo. Lo de cada versión se escribe solo aquí (NOVEDADES); el punto naranja se apaga cuando ya se abrió una vez.
// Los iconos son propios, de trazo blanco sobre el negro del tema.
(() => {
  const NOVEDADES = {
    version: '0.0.4', actualizacion: '0.0.4', fecha: '7-12-2026',  // (the public version: no beta, no build number)
    // (0.0.4) what it changes since 0.0.3 (that version's sheet is in git history)
    items: [
      ["ajustes", "El rendimiento de la última beta", "El motor es el de la última beta (172), con el mismo dibujado, el mismo reparto de hilos y el mismo ritmo, y el límite de FPS que elijas se cumple como en ella."],
      ["escudo", "FPS estables en todos los teléfonos", "Ningún nivel de calidad pone ya «Sin límite». Si lo tenías porque la app lo puso sola al instalar (de la 0.0.1 a la 0.0.3), pasa a 60 FPS una sola vez; puedes volver a elegir el límite que quieras."],
      ["ajustes", "Liberar FPS", "En Límite de FPS hay un interruptor nuevo, «Liberar FPS». Encendido (de fábrica, como en la última beta) el juego hace todos los cuadros del límite; apagado, el límite no pasa de los Hz de la pantalla, con menos calor y batería."],
      ["boton", "Mando directo", "Cada pulsación del mando va al juego al instante, por su propio camino: ya no espera la vuelta de la pantalla. Antes podía esperar hasta 16 ms, casi un cuadro de retraso."],
      ["reloj", "Beber en marcha: caminar y correr otra vez", "Camina o corre al beber desde el primer trago, también en una instalación nueva: antes esperaba a verte caminar en esa sesión y solo se veía la acción de consumir. Reconoce la carrera por la velocidad real del cazador. La bebida dura lo mismo que en el juego."],
      ["gema", "Menú radial: solo lo que asignas", "La rueda ya no se llena sola con los primeros objetos de la bolsa: muestra solo los objetos que tú le pones. Vacía, no enseña nada."],
      ["escudo", "Espada y escudo: botones de combate", "Sin la opción de beber: Corte vertical, Corte ascendente, Corte lateral y Guardia. Tras un corte se encienden Tajo giratorio y Golpe de escudo; manteniendo el lateral, Tajo cargado con su carga. En guardia, Envainar queda apagado."],
      ["sala", "Micro y chat donde quieras", "En una sala, mantén el dedo sobre el aviso del micro o sobre el botón de chat y arrástralo: se queda donde lo dejes. Un toque sigue silenciando el micro o abriendo el chat."],
      ["escudo", "Actualizar también en Xiaomi", "En teléfonos que cortaban la instalación sin preguntar (Xiaomi y otros), la app abre la pantalla de instalación de Android con la versión ya bajada y comprobada. Si falta el permiso de instalar apps, abre su ajuste y luego basta volver a tocar Actualizar."],
      ["pantalla", "Colocar los menús, en su sitio", "«Colocar los menús del juego» está en HUD › Distribución, junto a «Editar elementos del juego» y «Mostrar pantalla inferior». Antes caía en Sistema › Otros."],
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
