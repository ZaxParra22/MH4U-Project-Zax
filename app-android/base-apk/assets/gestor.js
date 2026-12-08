'use strict';
(() => {
  const el = id => document.getElementById(id);
  const kit = window.Estuche;
  const labels = {base:'Juego base', update:'Actualización', library:'Biblioteca ARM64', identity:'Identificador'};
  const hasEngine = kit?.motorDisponible?.() === true;
  let importing = false;
  function refreshHome() {
    const installed = hasEngine && kit.instalacionLista?.() === true;
    el('openEngine').hidden = !installed;
    el('new').classList.toggle('primary', !installed);
    el('provision').textContent = installed ? 'Listo para cazar' : 'Preparar el juego';
  }
  refreshHome();
  window.addEventListener('pageshow', refreshHome);
  el('openEngine').onclick = () => {
    if (!hasEngine) return;
    el('engineMessage').hidden = false;
    el('engineMessage').textContent = 'Abriendo el juego…';
    kit.abrirMotor();
  };
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) { el('engineMessage').hidden = true; refreshHome(); }
  });
  const pageSize = 40;
  let prepared = false, listing = [], page = 0, parent = '', origin = '', truncated = false;
  let selected = new Map(), pending = new Map(), inspected = new Map();
  let reading = null, paused = false, done = [], percent = 0, webId = 0;
  let status = '', selectionOrder = 0;
  const keys = () => prepared ? Object.keys(labels) : ['base','update'];

  function setProgress(value) {
    percent = Math.max(0, Math.min(100, value));
    el('pct').textContent = value < 0 ? '…' : Math.floor(percent) + ' %';
    el('rail').classList.toggle('unknown', value < 0);
    if (value < 0) el('rail').removeAttribute('aria-valuenow');
    else el('rail').setAttribute('aria-valuenow', String(Math.floor(percent)));
    el('rope').style.width = el('tip').style.left = percent + '%';
  }
  function sparks(clear = false) {
    const elems = el('rail').querySelectorAll('.spark');
    if (clear) { elems.forEach(s => s.remove()); return; }
    const prefs = document.documentElement.dataset;
    if (prefs.particulas === 'off' || prefs.reducir === 'true' || document.hidden ||
        paused || !percent || elems.length >= (prefs.particulas === 'bajas' ? 2 : 8) ||
        matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const s = document.createElement('i');
    s.className = 'spark';
    s.style.cssText = 'left:' + percent + '%;--x:-14px;--y:-9px';
    s.onanimationend = () => s.remove();
    el('rail').append(s);
  }
  function resetResult() {
    done = [];
    el('digest').textContent = '';
    el('phase').textContent = 'Lectura de archivos';
    setProgress(0);
    sparks(true);
  }
  function note(text) {
    status = text;
    el('notice').textContent = text;
  }
  function conflict() {
    const a = selected.get('base'), b = selected.get('update');
    return a && b && a.region !== b.region;
  }
  function ready() {
    return keys().every(k => selected.has(k)) && !conflict() && pending.size === 0;
  }
  function labelElement(tag, text) {
    const e = document.createElement(tag);
    e.textContent = text;
    return e;
  }
  function btn(text, handler, disabled = false) {
    const b = labelElement('button', text);
    b.type = 'button'; b.className = 'btn'; b.disabled = disabled; b.onclick = handler;
    return b;
  }
  function remove(key) {
    if (reading || importing) return;
    selected.delete(key); status = ''; resetResult(); render();
  }
  function choose(entry) {
    if (reading || importing || pending.has(entry.id)) return;
    if (entry.carpeta) { kit?.abrirDirectorio(entry.id); return; }
    for (const [key, value] of selected) if (value.id === entry.id) { remove(key); return; }
    if (!kit) { note('La identificación por cabecera se realiza en la aplicación Android.'); return; }
    if (pending.size >= 8) { note('Espera a que terminen las identificaciones en curso.'); return; }
    pending.set(entry.id, {entry, order:++selectionOrder});
    resetResult(); status = ''; render();
    kit.identificar(entry.id);
  }
  function accept(result) {
    const request = pending.get(result.id);
    if (!request) return;
    pending.delete(result.id);
    const record = {...request.entry, ...result, order:request.order};
    inspected.set(record.id, record);
    const acceptable = record.estado === 'reconocido' ||
      (record.clase === 'library' && record.estado === 'no_comprobable');
    if (acceptable && keys().includes(record.clase)) {
      const old = selected.get(record.clase);
      if (!old || old.order < record.order) selected.set(record.clase, record);
      status = '';
    } else {
      const previous = selected.get(record.clase);
      if (!acceptable && previous && previous.order < record.order) selected.delete(record.clase);
      status = acceptable ? 'Este archivo corresponde al modo de instalación preparada.' :
        [record.region, record.version, record.mensaje].filter(Boolean).join(' · ');
    }
    render();
  }
  function renderRows() {
    const node = el('files');
    node.replaceChildren();
    if (!listing.length) node.append(labelElement('p', origin ? 'Carpeta vacía.' : 'Elige una carpeta o varios archivos.'));
    const start = page * pageSize;
    for (const entry of listing.slice(start, start + pageSize)) {
      const checked = Array.from(selected.values()).some(r => r.id === entry.id);
      const waiting = pending.has(entry.id);
      const b = btn('', () => choose(entry), !!reading || importing || waiting);
      b.className = 'item'; b.setAttribute('aria-pressed', String(checked));
      b.append(labelElement('span', entry.carpeta ? '›' : waiting ? '…' : checked ? '✓' : '○'),
               labelElement('span', entry.nombre));
      node.append(b);
      const result = inspected.get(entry.id);
      if (result && !checked) node.append(labelElement('small', result.mensaje));
    }
    if (listing.length > pageSize) {
      node.append(btn('Anterior', () => { page--; renderRows(); }, page === 0),
        labelElement('span', (start+1)+'–'+Math.min(start+pageSize,listing.length)+' de '+listing.length),
        btn('Siguiente', () => { page++; renderRows(); }, start+pageSize >= listing.length));
    }
    if (truncated) node.append(labelElement('p','Lista limitada. Abre una subcarpeta o usa Elegir archivos.'));
  }
  function render() {
    renderRows();
    el('path').textContent = origin || 'Almacenamiento local';
    el('title').textContent = prepared ? 'Revisar instalación preparada' : 'Preparar mi copia';
    el('mark').textContent = pending.size ? 'Identificando…' : selected.size+' / '+keys().length;
    const slots = el('slots'); slots.replaceChildren();
    for (const key of keys()) {
      const r = selected.get(key), slot = document.createElement('div');
      slot.className = 'slot';
      slot.append(labelElement('strong', labels[key]), labelElement('em',r ? r.nombre : 'Pendiente'));
      if (r) {
        const details = [r.region, r.version, r.mensaje].filter(Boolean).join(' · ');
        slot.append(labelElement('small',details), btn('Quitar '+labels[key], () => remove(key), !!reading || importing));
      }
      slots.append(slot);
    }
    const chosenBytes = [...selected.values()].reduce((sum, f) => sum + Math.max(0, f.tamano || 0), 0);
    const allSizes = [...selected.values()].every(f => Number.isSafeInteger(f.tamano) && f.tamano > 0);
    const spaceHint = allSizes && chosenBytes ? ' (' + (chosenBytes / 1073741824).toFixed(2).replace('.', ',') + ' GiB)' : '';
    const explanation = prepared
      ? 'Preparar guarda una copia privada en el dispositivo' + spaceHint + '. Los originales se conservan.'
      : 'Juego y actualización reconocidos. Para una instalación ya compilada, añade la biblioteca y su identificador.';
    el('notice').textContent = conflict() ? 'El juego y la actualización son de regiones distintas. Cambia uno de los dos.' :
      status || (ready() ? explanation :
      'Toca un archivo para comprobar su cabecera. El nombre puede ser cualquiera.');
    el('up').hidden = !parent; el('up').disabled = !!reading;
    el('choose').disabled = el('folder').disabled = !!reading;
    el('measure').disabled = !ready() || !!reading || !kit;
    el('measure').hidden = !!reading || importing;
    el('prepareEngine').hidden = !hasEngine || !prepared || !!reading || importing;
    el('prepareEngine').disabled = !ready();
    el('back').disabled = importing;
    if (importing) el('choose').disabled = el('folder').disabled = el('up').disabled = true;
    el('pause').hidden = el('cancel').hidden = !reading;
    el('pause').textContent = paused ? 'Reanudar' : 'Pausar';
    el('rail').classList.toggle('paused', paused);
  }
  function showList(e) {
    listing = e.entradas || []; origin = e.ruta || ''; parent = e.padre || ''; page = 0;
    truncated = !!e.truncado;
    // Keep selections and in-flight file checks across directories.
    const keep = new Set([...selected.values()].map(r => r.id));
    inspected = new Map([...inspected].filter(([id]) => keep.has(id)));
    status = ''; render();
    if (kit && origin === 'Archivos elegidos' && listing.length <= 4) {
      listing.filter(r => !r.carpeta && !keep.has(r.id)).forEach(choose);
    } else if (kit) {
      // Only preselect unambiguous candidates; leave mixed game archives for the player.
      const available = listing.filter(r => !r.carpeta && !keep.has(r.id));
      const formats = [/\.cci$/i, /\.cia$/i];  // (0.0.5c, Zax: «juego solo cci, update cia»)
      // (135, Zax: «que la apk solo acepte el nuevo .so y el .id») only libmh4u_code_projectzax.so and its .id: any other
      // name is refused when chosen («Rechazado: prepáralo o consigue una copia de Project Zax.»)
      if (prepared) formats.push(/^libmh4u_code_projectzax\.so$/i, /^libmh4u_code_projectzax\.id$/i);
      for (const expression of formats) {
        const candidates = available.filter(r => expression.test(r.nombre));
        if (candidates.length === 1) choose(candidates[0]);
      }
    }
  }
  function stop() {
    if (reading) kit?.cancelar();
    reading = null; paused = false; sparks(true);
  }
  function begin(mode) {
    stop(); prepared = mode === 'ready'; selected.clear(); pending.clear(); inspected.clear();
    listing = []; parent = origin = status = ''; page = 0; truncated = false;
    el('home').hidden = true; el('manager').hidden = false;
    resetResult(); render(); kit?.restaurar();
  }
  function leave() {
    stop(); pending.clear();
    el('manager').hidden = true; el('home').hidden = false;
  }
  function back() {
    if (el('manager').hidden) return false;
    if (importing) return true;
    if (parent && !reading) kit?.abrirDirectorio(parent);
    else leave();
    return true;
  }
  function next() {
    if (!reading) return;
    const current = reading.files[reading.index];
    if (!current) {
      reading = null; paused = false; sparks(true); setProgress(100);
      el('phase').textContent = 'Huellas calculadas'; render(); return;
    }
    el('phase').textContent = 'Leyendo '+current.nombre; kit.leer(current.id);
  }
  window.abrirGestorValHabar = begin;

  window.estucheAtras = () => window.cerrarPanelValHabar?.() || back();
  el('new').onclick = () => begin('new');
  el('ready').onclick = () => begin('ready');
  el('back').onclick = leave; el('up').onclick = () => kit?.abrirDirectorio(parent);
  el('choose').onclick = () => kit ? kit.archivos() : el('webFiles').click();
  el('folder').onclick = () => kit ? kit.carpeta() : el('webFolder').click();
  for (const id of ['webFiles','webFolder']) el(id).onchange = e => {
    const list = e.target.files, items = [];
    if (!list.length) return;
    for (let i=0; i<Math.min(1000,list.length); i++) {
      const f=list[i]; items.push({nombre:f.webkitRelativePath||f.name,id:'web'+(++webId),tamano:f.size});
    }
    showList({ruta:'Archivos del navegador', entradas:items,truncado:list.length>items.length});
    e.target.value='';
  };
  el('prepareEngine').onclick = () => {
    if (!hasEngine || !prepared || !ready() || reading || importing) return;
    importing = true;
    resetResult();
    status = 'Preparando la copia privada del juego.';
    el('phase').textContent = 'Preparando archivos';
    setProgress(-1);
    render();
    try {
      kit.prepararMotor(...keys().map(k => selected.get(k).id));
    } catch {
      importing = false;
      status = 'No se pudo iniciar la preparación. Vuelve a elegir los archivos.';
      el('phase').textContent = status;
      render();
    }
  };
  el('measure').onclick = () => {
    if (!ready() || !kit || reading) return;
    const files = keys().map(k => selected.get(k));
    const total = files.every(f => Number.isSafeInteger(f.tamano) && f.tamano>=0) ?
      files.reduce((sum,f)=>sum+f.tamano,0) : 0;
    reading = {files,index:0,bytes:0,total}; paused=false;
    resetResult(); render(); next();
  };
  el('pause').onclick = () => {
    if (!reading) return;
    paused = !paused; kit.pausa(paused);
    el('phase').textContent = paused ? 'Lectura en pausa' : 'Leyendo '+reading.files[reading.index].nombre;
    if(paused) sparks(true); render();
  };
  el('cancel').onclick = () => { stop(); resetResult(); el('phase').textContent = 'Lectura cancelada'; render(); };
  window.estucheEvento = e => {
    if (e.tipo === 'motor-error') {
      el('engineMessage').hidden = false;
      el('engineMessage').textContent = e.mensaje || 'No se pudo abrir el juego. Revisa la instalación preparada.';
      refreshHome(); return;
    }
    if (el('manager').hidden) return;
    if (e.tipo === 'motor-avance' && importing) {
      const progress = Number(e.porcentaje);
      setProgress(Number.isFinite(progress) ? progress : -1);
      sparks(); return;
    }
    if (e.tipo === 'motor-listo' && importing) {
      importing = false; setProgress(100);
      status = 'Archivos preparados para el motor.';
      el('phase').textContent = status; render(); leave(); refreshHome();
      el('engineMessage').hidden = false;
      el('engineMessage').textContent = 'Tu copia está preparada.';
      return;
    }
    if (e.tipo === 'identidad') { accept(e); return; }
    if (e.tipo === 'lista' && !reading) { showList(e); return; }
    if (e.tipo === 'error') {
      importing = false;
      reading = null; paused = false; status = e.mensaje || 'No se pudo leer el documento.';
      sparks(true); el('phase').textContent = status; render(); return;
    }
    if (!reading) return;
    if (e.tipo === 'avance') {
      setProgress(reading.total ? Math.min(99.9,100*(reading.bytes+e.bytes)/reading.total) : -1); sparks();
    } else if (e.tipo === 'fin') {
      done.push(e.nombre+' · '+e.huella);
      el('digest').textContent = done.join('\n'); reading.bytes += e.bytes; reading.index++; next();
    } else if (e.tipo === 'cancelado') {
      reading = null; paused=false; resetResult(); el('phase').textContent = 'Lectura cancelada'; render();
    }
  };
})();
