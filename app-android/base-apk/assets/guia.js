'use strict';
// (0.0.5c, Zax: «indicaciones notables como efectos con partícula donde se debe presionar o lo que debe ir a continuación…
// que indique cómo jugar sin recompilar como también recompilando, primero un aviso sin que estorbe… sin recompilar se
// aplican los 4: juego, update y los archivos .so .id… cuando todo esté instalado, mientras no haya updates, aparezca
// nuestro logo y el botón de jugar así directamente; en una esquina derecha inferior copiar registro, enviar reporte»;
// he chose B, in Spanish and English) The launcher's guide. archivo.js calls zaxGuia.pintar(ctx) at the end of each
// render(): this file draws the play mode, the steps, the light with sparks on the next tap and the start screen.
// The words are Spanish; idioma.js turns them into English like the rest of the page.
(() => {
  const $ = id => document.getElementById(id);
  const kit = window.Estuche;
  const get = k => { try { return localStorage.getItem(k) || ''; } catch { return ''; } };
  const set = (k, v) => { try { localStorage.setItem(k, v); } catch {} };
  const sget = k => { try { return sessionStorage.getItem(k) || ''; } catch { return ''; } };
  const sset = (k, v) => { try { sessionStorage.setItem(k, v); } catch {} };
  const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };

  // ── the play mode: 'preparado' (sin recompilar: juego, update, .so e .id) or 'recompilar' (juego y update) ──
  let alCambiar = () => {};
  const modo = () => get('zax-modo');
  function elegir(m) { set('zax-modo', m); sset('zax-modo-luego', ''); alCambiar(); }

  // the row under the files: the mode switch and the steps; the line that says what to do
  const fila = el('div', 'zg-row'); fila.hidden = true;
  const seg = el('div', 'zg-seg'), modoBox = el('div', 'zg-mode'); modoBox.append(seg);
  const sin = el('button', '', 'Sin recompilar'), con = el('button', '', 'Recompilando');
  sin.type = con.type = 'button'; sin.onclick = () => elegir('preparado'); con.onclick = () => elegir('recompilar');
  seg.append(sin, con);
  const pasos = el('ol', 'zg-steps');
  fila.append(modoBox, pasos);
  const pista = el('p', 'zg-hint'); pista.hidden = true; pista.setAttribute('role', 'status');

  // the first time: how to play, in the files' space (never over anything: the page stays usable)
  function tarjeta() {
    const c = el('div', 'zg-card');
    const luego = el('button', 'zg-later', 'Ahora no'); luego.type = 'button';
    luego.onclick = () => { sset('zax-modo-luego', '1'); alCambiar(); };
    const opts = el('div', 'zg-opts');
    const a = el('button'), b = el('button'); a.type = b.type = 'button';
    a.append(el('b', '', 'Sin recompilar'), el('span', '', 'Archivos ya preparados: .so + .id'));
    b.append(el('b', '', 'Recompilando'), el('span', '', 'Con tu juego .cci y el update .cia'));
    a.onclick = () => elegir('preparado'); b.onclick = () => elegir('recompilar');
    opts.append(a, b);
    c.append(luego, el('h3', '', '¿Cómo quieres jugar?'), el('p', '', 'Elige una vez y te guío paso a paso. Puedes cambiarlo después, junto a los pasos.'), opts);
    return c;
  }

  // ── the light and the sparks on one element ──
  const chispas = el('div', 'zg-chispas'); chispas.hidden = true; chispas.setAttribute('aria-hidden', 'true');
  for (let i = 0; i < 46; i++) {
    const s = el('i'), z = 2 + Math.random() * 3;
    s.style.width = s.style.height = z + 'px'; s.dataset.f = String(Math.random());  // (its phase in the rise)
    s.dataset.e = String(i % 4); s.dataset.t = String(Math.random()); s.dataset.o = String(Math.random() * 8);
    chispas.append(s);
  }
  let marcado = null, sigue = 0;
  function marcar(e) {
    if (marcado === e) return;
    if (marcado) { marcado.classList.remove('zg-next'); marcado.style.removeProperty('--zg-latido'); }
    marcado = e && e.isConnected && !e.hidden ? e : null;
    if (marcado) { marcado.classList.add('zg-next'); if (!sigue) sigue = requestAnimationFrame(seguir); }
    else chispas.hidden = true;
  }
  // (the target can scroll or the page reflow: the sparks follow it while it is lit)
  function seguir() {
    sigue = 0;
    if (!marcado || !marcado.isConnected || document.hidden) { chispas.hidden = true; return; }
    const r = marcado.getBoundingClientRect();
    if (r.width <= 0 || r.height <= 0) chispas.hidden = true;
    else {
      chispas.hidden = false;
      const w = r.width + 28, h = r.height + 28;
      chispas.style.left = (r.left - 14) + 'px'; chispas.style.top = (r.top - 14) + 'px';
      chispas.style.width = w + 'px'; chispas.style.height = h + 'px';
      // (0.0.5c, Zax: «las partículas no se mueven») each spark rises and fades by the clock, here, frame by frame: no CSS
      // animation, which a phone with its animations reduced (battery saver) holds still
      const ahora = performance.now() / 1600;
      for (const s of chispas.children) {
        const e = +s.dataset.e, t = +s.dataset.t, o = +s.dataset.o, f = (ahora + +s.dataset.f) % 1;
        s.style.left = (e < 2 ? t * w : e === 2 ? o : w - 8 + o) + 'px';
        s.style.top = (e >= 2 ? t * h : e === 0 ? o : h - 8 + o) + 'px';
        s.style.transform = 'translateY(' + (-22 * f).toFixed(1) + 'px)';
        s.style.opacity = (1 - f).toFixed(2);
      }
    }
    // the light's beat, by the clock as well
    const latido = (Math.sin(performance.now() / 1400 * 2 * Math.PI) + 1) / 2;
    marcado.style.setProperty('--zg-latido', latido.toFixed(3));
    sigue = requestAnimationFrame(seguir);
  }

  // ── the start screen: everything installed, no new version waiting ──
  const inicio = el('div', 'zg-inicio'); inicio.hidden = true;
  const logo = el('img', 'zg-logo'); logo.src = 'zax-marca.png'; logo.alt = '';
  const nombre = el('strong', 'zg-nombre', 'MH4U-Project Zax');
  const jugar = el('button', 'zg-jugar', 'Jugar'); jugar.type = 'button';
  const archivos = el('button', 'zg-archivos', 'Archivos del juego'); archivos.type = 'button';
  const estado = el('div', 'zg-estado'); estado.setAttribute('role', 'status');
  inicio.append(logo, nombre, jugar, archivos, estado);
  const pieIzq = el('div', 'zg-pie izq'), pieDer = el('div', 'zg-pie der');
  pieIzq.hidden = pieDer.hidden = true;
  const registro = el('button', '', ''), reporte = el('button', '', 'Enviar reporte');
  registro.type = reporte.type = 'button';
  const ico = el('img'); ico.src = 'menu-iconos/copy_log.png'; ico.alt = '';
  registro.append(ico, document.createTextNode('Copiar registro'));
  pieDer.append(registro, reporte);
  // (0.0.7 prueba 424, Zax: «un botón Donar encima de Enviar reporte») ProjectZax's Ko-fi page
  const pieDonar = el('div', 'zg-pie der donar'); pieDonar.hidden = true;
  const donar = el('button', '', ''); donar.type = 'button';
  const icoDonar = el('img'); icoDonar.src = 'menu-iconos/comunidad_kofi.png'; icoDonar.alt = '';
  donar.append(icoDonar, document.createTextNode('Donar'));
  donar.onclick = () => kit?.donar?.();
  pieDonar.append(donar);
  // (0.0.7 prueba 425, Zax: «partículas breves, sutiles») a few sparks rise from the button now and then
  function chispasDonar() {
    if (pieDonar.hidden || document.hidden || matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    for (let i = 0; i < 6; i++) {
      const c = el('i', 'zg-donar-chispa');
      c.style.left = (12 + Math.random() * 76) + '%';
      c.style.setProperty('--dx', ((Math.random() - .5) * 18).toFixed(1) + 'px');
      c.style.animationDelay = (i * 90 + Math.random() * 120 | 0) + 'ms';
      c.addEventListener('animationend', () => c.remove(), { once: true });
      donar.append(c);
    }
  }
  setTimeout(chispasDonar, 1200);
  setInterval(chispasDonar, 7000);
  // «Novedades» and «Buscar actualización» are the page's own buttons: moved to the corner and back, so they keep
  // working as they are (their sheet, the download, the install)
  let prestados = [];
  function prestar(si) {
    if (si && !prestados.length) {
      const brand = document.querySelector('.brand');
      for (const b of brand ? brand.querySelectorAll(':scope > .nov, :scope > .act-nota') : []) {
        prestados.push({ b, padre: b.parentNode, antes: b.nextSibling });
        pieIzq.append(b);
      }
    } else if (!si && prestados.length) {
      for (const p of prestados.reverse()) p.padre.insertBefore(p.b, p.antes && p.antes.parentNode === p.padre ? p.antes : null);
      prestados = [];
    }
  }

  let puesto = false;
  function poner() {
    if (puesto) return; puesto = true;
    document.body.append(chispas, inicio, pieIzq, pieDer, pieDonar);
  }

  /**
   * ctx: { busy, carpeta (a folder is open), tiene(k), fila(k) (the row of the listing for that kind, or null),
   *        elegido(k) (the file chosen, not added yet, is that kind), sinRecompilador, instalada, verArchivos,
   *        mensaje (what the page says now), abrirArchivos(), pintar() }
   */
  function pintar(ctx) {
    poner();
    alCambiar = ctx.pintar;
    const ops = document.querySelector('.operations');
    if (ops && fila.parentNode !== ops) { ops.prepend(fila); fila.after(pista); }
    let m = modo();
    if (ctx.sinRecompilador) m = 'preparado';  // (no recompiler in this APK: only the prepared game)
    modoBox.hidden = ctx.sinRecompilador;
    sin.setAttribute('aria-pressed', String(m === 'preparado'));
    con.setAttribute('aria-pressed', String(m === 'recompilar'));

    // the start screen (B)
    const hayVersion = window.zaxHayActualizacion === true;
    const enInicio = ctx.instalada && !ctx.busy && !ctx.verArchivos && !hayVersion;
    inicio.hidden = pieIzq.hidden = pieDer.hidden = pieDonar.hidden = !enInicio;
    document.body.classList.toggle('zg-en-inicio', enInicio);
    prestar(enInicio);
    estado.textContent = enInicio ? (ctx.mensaje || '') : '';
    jugar.onclick = ctx.jugar;
    archivos.onclick = ctx.abrirArchivos;
    registro.onclick = () => { estado.textContent = 'Copiando el registro…'; kit?.copiarRegistro?.(); };
    reporte.onclick = () => kit?.enviarReporte?.();
    if (enInicio) { marcar(jugar); fila.hidden = pista.hidden = true; return; }

    // the card, the first time
    const files = $('files'), hay = files && files.querySelector('.zg-card');
    const conTarjeta = !m && !ctx.sinRecompilador && !sget('zax-modo-luego') && !ctx.busy;
    if (conTarjeta && !hay && files) files.prepend(tarjeta());
    if (!conTarjeta && hay) hay.remove();

    // a new version waiting, with the game installed: its button is the next tap
    if (hayVersion && ctx.instalada && !ctx.busy) {
      fila.hidden = false; pasos.replaceChildren(); pista.hidden = false;
      pista.textContent = 'Hay una versión nueva: actualiza la app antes de jugar.';
      marcar(document.querySelector('.brand .act')); return;
    }

    fila.hidden = false;
    if (!m) { pasos.replaceChildren(); pista.hidden = true; marcar(conTarjeta && files ? files.querySelector('.zg-opts') : null); return; }

    const lista = m === 'preparado'
      ? [['Carpeta', 'carpeta'], ['Juego', 'base'], ['Update', 'update'], ['.so', 'library'], ['.id', 'identity'], ['Jugar', 'jugar']]
      : [['Carpeta', 'carpeta'], ['Juego', 'base'], ['Update', 'update'], ['Recompilar', 'recompilar'], ['Jugar', 'jugar']];
    // (the formats are in «Selección» and in the line below: the steps stay short in both languages)
    // (0.0.5c, seen on Zax's phone: the game installed, «Archivos» opened from the start screen began again at «1 · Carpeta»)
    // everything installed: every step done but «Jugar»
    const hecho = k => ctx.instalada && k !== 'jugar' ? true : k === 'carpeta' ? (ctx.carpeta || ['base', 'update', 'library', 'identity'].some(ctx.tiene))
      : k === 'recompilar' ? ctx.instalada : k === 'jugar' ? false : ctx.tiene(k);
    let ahora = lista.findIndex(([, k]) => !hecho(k));
    if (ahora < 0) ahora = lista.length - 1;
    pasos.replaceChildren(...lista.map(([t], i) => {
      // (the number and the name apart: idioma.js turns the name into English)
      const li = el('li', i < ahora ? 'hecho' : i === ahora ? 'ahora' : '');
      li.append(el('span', '', i < ahora ? '✓ ' : (i + 1) + ' · '), el('span', '', t));
      if (i === ahora) li.setAttribute('aria-current', 'step');
      return li;
    }));

    const k = lista[ahora][1];
    let blanco = null, texto = '';
    const QUE = { base: 'tu juego (.cci)', update: 'el update (.cia)', library: 'la biblioteca (.so)', identity: 'su identidad (.id)' };
    if (ctx.busy) texto = '';
    else if (k === 'carpeta') { blanco = $('folder'); texto = 'Toca «Ubicaciones» y abre la carpeta donde está tu copia (también en la tarjeta SD).'; }
    else if (QUE[k]) {
      if (ctx.elegido(k)) { blanco = $('use'); texto = 'Toca «Añadir archivo».'; }
      else if ((blanco = ctx.fila(k))) texto = { base: 'Toca tu juego (.cci).', update: 'Toca el update (.cia).', library: 'Toca la biblioteca (.so).', identity: 'Toca su identidad (.id).' }[k];
      else texto = { base: 'Busca tu juego (.cci): ábrelo desde «Ubicaciones», también en la tarjeta SD.', update: 'Busca el update (.cia) en tus carpetas.',
        library: 'Busca la biblioteca (.so) preparada en tus carpetas.', identity: 'Busca su identidad (.id), junto a la biblioteca.' }[k];
    } else if (k === 'recompilar') { blanco = $('build'); texto = 'Toca «Recompilar». La primera vez descarga unos 101 MB y tarda unos minutos.'; }
    else if (k === 'jugar') {
      const prep = $('prepare'), play = $('play');
      if (prep && !prep.hidden) { blanco = prep; texto = 'Toca «Usar juego preparado» para instalarlo.'; }
      else if (play && !play.hidden) { blanco = play; texto = 'Todo listo: toca «Jugar».'; }
      else texto = m === 'preparado' ? 'Juego y update deben ser de la misma región, con su .so y su .id.' : 'Juego y update deben ser de la misma región.';
    }
    if (blanco && blanco.hidden) blanco = null;
    pista.hidden = !texto; pista.textContent = texto;
    marcar(blanco);
  }

  window.zaxGuia = { pintar, modo: () => (modo()), inicioVisible: () => !inicio.hidden };
})();
