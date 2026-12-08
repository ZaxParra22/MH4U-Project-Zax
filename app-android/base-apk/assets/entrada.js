'use strict';
// (171, Zax, 6-12-2026: «antes de abrir la app salga 2 opciones, Español o Inglés»; «alista un aviso al entrar a la
// aplicación que solo se descargue en la página oficial de GitHub», serio y formal, con MediaFire y acortadores; «al
// launcher añádele una función de actualización») Al abrir el lanzador: 1 el idioma, la primera vez; 2 el mensaje de
// Zax, una sola vez (0.0.1); 3 el aviso de distribución oficial, una vez por versión, en ese idioma; 4 la
// actualización, bajo «Novedades». La comprobación la hace la app (Estuche.buscarActualizacion, ZaxOficial.java): esta
// página no sale a internet.
// (0.0.1, Zax: «adaptar la app al github, su actualizador a las futuras apk… y que se actualice solo o dé notificación
// que salió actualización») Cuando hay versión nueva sale un cuadro, una vez por versión, con «Actualizar ahora»: la app
// la baja del repositorio oficial y se la da al instalador de Android (Estuche.actualizar). Con la app cerrada lo dice
// una notificación (ZaxAvisoActualizacion.java); Android pregunta una vez si las permite (Estuche.pedirAvisos).
(() => {
  const kit = window.Estuche || {};
  const brand = document.querySelector('.brand');
  if (!brand) return;
  const get = k => { try { return localStorage.getItem(k); } catch { return null; } };
  const set = (k, v) => { try { localStorage.setItem(k, v); } catch {} };
  let codigo = 0, version = '';
  try { codigo = Number(kit.codigoVersion?.() || 0); version = String(kit.nombreVersion?.() || ''); } catch {}
  const el = (tag, clase, texto) => { const e = document.createElement(tag); if (clase) e.className = clase; if (texto) e.textContent = texto; return e; };
  const boton = (texto, lleno) => { const b = el('button', lleno ? 'lleno' : '', texto); b.type = 'button'; return b; };
  function capa(clase, nombre) {
    const c = el('div', 'entrada ' + clase);
    c.setAttribute('role', 'dialog'); c.setAttribute('aria-modal', 'true'); c.setAttribute('aria-label', nombre);
    const caja = el('div', 'caja');
    c.append(caja); document.body.append(c);
    return [c, caja];
  }

  // 1. el idioma: dos opciones, solo si no se eligió nunca (después, el par ES · EN de arriba)
  function idioma(luego) {
    if (get('zax-idioma') || !window.ZaxIdioma?.set) { luego(); return; }
    const [c, caja] = capa('idioma', 'Idioma · Language');
    const fila = el('div', 'fila');
    for (const [code, nombre] of [['es', 'Español'], ['en', 'English']]) {
      const b = boton(nombre, code === 'es'); b.lang = code;
      b.onclick = () => { window.ZaxIdioma.set(code); c.remove(); luego(); };
      fila.append(b);
    }
    caja.append(el('strong', '', 'MH4U-Project Zax'), el('div', 'pide', 'Elige tu idioma  ·  Choose your language'), fila,
                el('small', '', 'Se puede cambiar después, arriba a la derecha  ·  You can change it later, at the top right'));
  }

  // 2. (0.0.1, Zax, 6-12-2026: «antes del aviso que se muestre una sola vez unas disculpas por la espera y
  // agradecimientos por el apoyo a la comunidad de zax y a otros que recién se unen a la familia») el mensaje de Zax:
  // una sola vez, en el idioma elegido; al cerrarlo viene el aviso
  function saludo(luego) {
    if (get('zax-saludo') === '1') { luego(); return; }
    const [c, caja] = capa('saludo', 'Mensaje de Zax');
    const texto = el('div', 'texto');
    texto.append(el('p', 'fuerte', 'Disculpas por la espera, y gracias.'),
      el('p', '', 'Gracias a toda la comunidad de Zax por su apoyo y su paciencia.'),
      el('p', '', 'Y a quienes recién se unen: bienvenidos a la familia.'),
      el('p', 'firma', '— Zax'));
    const fila = el('div', 'fila');
    const ok = boton('Continuar', true);
    ok.onclick = () => { set('zax-saludo', '1'); c.remove(); luego(); };
    fila.append(ok);
    caja.append(el('div', 'sobre', 'MH4U-PROJECT ZAX'), el('h2', '', 'Un mensaje de Zax'), texto,
                el('small', '', 'Este mensaje se muestra una sola vez.'), fila);
    ok.focus();
  }

  // 3. el aviso de distribución oficial: una vez por versión
  function aviso() {
    if (codigo && get('zax-aviso-oficial') === String(codigo)) return false;
    const [c, caja] = capa('aviso', 'Aviso de distribución oficial');
    const texto = el('div', 'texto');
    texto.append(el('p', 'fuerte', 'MH4U-Project Zax solo se distribuye por GitHub.'),
      el('p', '', 'Su único canal de distribución es el repositorio oficial del proyecto en GitHub. El proyecto no reconoce ni respalda las copias obtenidas por cualquier otro medio.'),
      el('p', '', 'Si usted descargó esta copia desde enlaces de MediaFire, acortadores de enlaces u otros sitios similares, no es posible garantizar su integridad ni su seguridad: se recomienda eliminarla y utilizar una copia segura del repositorio oficial.'),
      el('p', '', 'Si además realizó un pago por ella, solicite la devolución de su dinero a quien se la proporcionó.'));
    const fila = el('div', 'fila');
    const ir = boton('Ir al repositorio oficial', true), ok = boton('Aceptar', false);
    ir.onclick = () => { try { kit.abrirOficial?.(); } catch {} };
    ok.onclick = () => { set('zax-aviso-oficial', String(codigo)); c.remove(); avisos(); ofrecer(); };
    fila.append(ir, ok);
    caja.append(el('div', 'sobre', 'MH4U-PROJECT ZAX'), el('h2', '', 'Aviso de distribución oficial'), texto,
                el('small', '', 'Este aviso se muestra una vez por versión.'), fila);
    ok.focus();
    return true;
  }
  // (0.0.1) las notificaciones de versión nueva: Android lo pregunta una sola vez, pasado el aviso
  function avisos() {
    if (get('zax-avisos') === '1' || !kit.pedirAvisos) return;
    set('zax-avisos', '1');
    try { kit.pedirAvisos(); } catch {}
  }

  // (171, Zax, 6-12-2026: «que la sombra acompañe al icono, que no esté en el vacío») la sombra de alas va con el
  // emblema: las dos en una misma caja, así la sombra tiene siempre el tamaño y el sitio del emblema
  const logo = brand.querySelector('.logo'), sombra = brand.querySelector('.watermark');
  if (logo && sombra) {
    const emblema = el('div', 'emblema');
    logo.before(emblema);
    emblema.append(sombra, logo);
  }

  // 4. la actualización: una pastilla bajo «Novedades» y una línea que dice cómo está
  const act = el('button', 'nov act'); act.type = 'button';
  const punto = el('span', 'punto'); punto.hidden = true; punto.setAttribute('aria-hidden', 'true');
  const rotulo = el('span', '', 'Buscar actualización');
  act.append(punto, rotulo);
  act.insertAdjacentHTML('beforeend', '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 4v11M7 11l5 5 5-5M5 20h14"/></svg>');
  const nota = el('div', 'act-nota', '');  // (empty until there is something to say: the column is short)
  nota.setAttribute('role', 'status');
  brand.append(act, nota);
  let estado = 'quieto', sola = true, nueva = null;  // nueva: la versión que salió, como la dio la app
  const puede = () => !!(nueva && nueva.apk && kit.actualizar);  // la app la baja e instala ella misma
  function buscar(porSiSola) {
    if (estado !== 'quieto' || !kit.buscarActualizacion) return;
    sola = porSiSola; estado = 'buscando'; punto.hidden = true;
    rotulo.textContent = 'Buscando actualización…';
    try { kit.buscarActualizacion(); } catch { estado = 'quieto'; rotulo.textContent = 'Buscar actualización'; }
  }
  // la pastilla mientras hay una versión nueva esperando
  function espera() {
    estado = 'nueva'; punto.hidden = false;
    // (0.0.4) the same name as the one installed (a test copy): its code tells them apart
    const nombre = (nueva.nombre || 'la versión nueva') + (version && nueva.nombre === version && nueva.nueva ? ' (' + nueva.nueva + ')' : '');
    rotulo.textContent = puede() ? 'Actualizar a ' + nombre : 'Descargar en GitHub';
  }
  function fallo() {
    nueva.apk = false; espera();
    nota.textContent = 'No se pudo actualizar desde la app. Descárgala en GitHub.';
  }
  function actualizar() {
    if (!nueva || estado === 'bajando' || estado === 'instalando') return;
    if (!puede()) { try { kit.abrirDescarga?.(); } catch {} return; }
    estado = 'bajando'; punto.hidden = true;
    rotulo.textContent = 'Descargando… 0 %';
    nota.textContent = 'Se descarga desde el repositorio oficial de GitHub.';
    try { kit.actualizar(); } catch { fallo(); }
  }
  // el cuadro de versión nueva: una vez por versión, y nunca encima de otro cuadro (el aviso lo llama al cerrarse)
  function ofrecer() {
    if (!nueva || estado !== 'nueva' || get('zax-actualizacion-vista') === String(nueva.nueva) || document.querySelector('.entrada')) return;
    const [c, caja] = capa('saludo', 'Nueva versión disponible');
    const texto = el('div', 'texto');
    texto.append(el('p', 'fuerte', 'MH4U-Project Zax ' + (nueva.nombre || '')));
    if (nueva.notas) texto.append(el('p', '', nueva.notas));
    const fila = el('div', 'fila');
    const si = boton(puede() ? 'Actualizar ahora' : 'Descargar en GitHub', true), no = boton('Más tarde', false);
    const cerrar = () => { set('zax-actualizacion-vista', String(nueva.nueva)); c.remove(); };
    si.onclick = () => { cerrar(); actualizar(); };
    no.onclick = cerrar;
    fila.append(si, no);
    caja.append(el('div', 'sobre', 'MH4U-PROJECT ZAX'), el('h2', '', 'Nueva versión disponible'), texto,
                el('small', '', 'Solo desde el repositorio oficial de GitHub.'), fila);
    si.focus();
  }
  act.onclick = () => {
    if (estado === 'nueva') actualizar();
    else if (estado === 'quieto') buscar(false);
  };
  const antes = window.estucheEvento;
  // (0.0.5c, Zax: «mientras no haya updates aparezca nuestro logo y el botón de jugar») the launcher's start screen waits
  // while a new version is waiting or coming in: guia.js reads this
  const avisarVersion = () => {
    const ahora = ['nueva', 'bajando', 'instalando'].includes(estado);
    if (window.zaxHayActualizacion !== ahora) { window.zaxHayActualizacion = ahora; window.dispatchEvent(new Event('zax-actualizacion')); }
  };
  window.estucheEvento = e => {
    if (!e || e.tipo !== 'actualizacion') { if (antes) antes(e); return; }
    try { evento(e); } finally { avisarVersion(); }
  };
  const evento = e => {
    if (e.estado === 'nueva') {
      nueva = e; espera();
      nota.textContent = 'Hay una versión nueva disponible.' + (e.notas ? ' ' + e.notas : '');
      ofrecer();
    } else if (e.estado === 'bajando') {
      estado = 'bajando';
      rotulo.textContent = 'Descargando… ' + (Number(e.pct) | 0) + ' %';
    } else if (e.estado === 'instalando') {
      estado = 'instalando';
      rotulo.textContent = 'Instalando…';
      nota.textContent = 'Confirma la instalación cuando Android la pida.';
    } else if (e.estado === 'permiso') {
      // (0.0.4) Android needs «install unknown apps» for this app: its setting is open; back here, a tap installs
      if (nueva) { espera(); nota.textContent = 'Activa «Permitir de esta fuente» para MH4U-Project Zax y vuelve: la instalación sigue sola.'; }
    } else if (e.estado === 'pantalla') {
      estado = 'instalando';
      rotulo.textContent = 'Instalando…';
      nota.textContent = 'Toca «Instalar» en la pantalla de Android.';
    } else if (e.estado === 'cancelada') {
      if (nueva) { espera(); nota.textContent = 'Instalación cancelada.'; }
    } else if (e.estado === 'fallo') {
      if (nueva) fallo();
    } else if (e.estado === 'al-dia') {
      // (0.0.2 · 229, Zax: «cuando la app se instale aparezca app al día») la pastilla lo dice siempre, también la
      // comprobación que hace sola al abrir; la primera vez tras instalar una versión, la línea dice cuál quedó
      estado = 'quieto'; punto.hidden = true;
      rotulo.textContent = 'App al día ✓';
      const instalada = String(e.instalada || ''), antes = get('zax-version-vista');
      if (instalada) set('zax-version-vista', instalada);
      nota.textContent = antes && instalada && antes !== instalada ? 'Actualizada' + (version ? ' a la ' + version : '') + '.'
        : sola ? '' : 'Está al día.' + (version ? ' Versión instalada: ' + version : '');
    } else {
      estado = 'quieto'; punto.hidden = true;
      rotulo.textContent = 'Buscar actualización';
      // (la comprobación que hace sola al abrir no molesta si no hay conexión; la pedida a mano lo dice)
      nota.textContent = sola ? '' : 'No se pudo comprobar. Revise su conexión e inténtelo de nuevo.';
    }
  };

  idioma(() => saludo(() => { if (!aviso()) avisos(); buscar(true); }));
})();
