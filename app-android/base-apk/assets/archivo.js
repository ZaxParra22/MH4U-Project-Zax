'use strict';
(() => {
  const $ = id => document.getElementById(id);
  const kit = window.Estuche;
  // (beta 0.1.0) an APK without the phone's recompiler (the beta: the game's code is made on the PC) has no «Recompilar»
  const sinRecompilador = kit?.recompiladorDisponible?.() === false;
  const selected = new Map(), checked = new Map(), pending = new Map();
  const kinds = ['base','update','library','identity'];
  // (0.0.5c, Zax: «juego solo cci, update cia») the game only as .cci and the update only as .cia
  const rules = [/\.cci$/i,/\.cia$/i,/\.so$/i,/\.id$/i];
  // (0.4.30) A fifth, optional file: the ZIP of a code mod. Never taken by itself: the player adds it.
  const shown = [...kinds,'mod'];
  let folderMode=false,basketKey='',descending=false,listing=[], chosen=null, parent='', directory='', history=[], goingBack=false;
  let verArchivos=false;  // (0.0.5c: the files asked for from the start screen, or a stop to read)
  let operation='', reading=null, paused=false, recover=false, message='', offset=0, instaladosClave='', instaladosSi=false;
  // (0.4.75, Zax chose 0.4.74's first proposal: a stop said once, with «Guardar registro»; and «texto en txt, no
  // integrado»: what a tool or the engine wrote goes to a .txt in Downloads, never into the page)
  let fallo=null, errorMsg='', ultimaFase='', huellas=[];
  const ETAPAS={copy:'Copia',tools:'Herramientas',extract:'Extracción',recompile:'Traducción',compile:'Compilación',install:'Instalación'};
  // (0.2.0-beta 135, Zax: «solo el tema oscuro se queda para todo, dentro o fuera») one theme, the dark one: no switch
  function theme() {
    document.documentElement.dataset.theme='dark';
    kit?.temaDelJuego?.(true);
    try { localStorage.setItem('zax-tema','dark'); } catch {}
  }
  theme();
  function stage(code) {
    if(code)ultimaFase=code;
    for(const item of $('steps').children) {
      item.removeAttribute('data-fallo'); item.classList.remove('hecho');
      if(item.dataset.step===code)item.setAttribute('aria-current','step');
      else item.removeAttribute('aria-current');
    }
  }
  // the stages of a stop: the ones done, filled; the one it stopped at, in amber
  function marcarFallo(code) {
    const items=[...$('steps').children], at=items.findIndex(li=>li.dataset.step===code);
    items.forEach((li,i)=>{ li.removeAttribute('aria-current'); li.toggleAttribute('data-fallo',i===at); li.classList.toggle('hecho',at>=0&&i<at); });
  }
  function progress(label, fraction) {
    $('progress').hidden=false; $('phase').textContent=label;
    const known=Number.isFinite(fraction) && fraction>=0;
    const pct=Math.min(100,Math.floor(fraction));
    $('pct').textContent=known?pct+' %':'';
    if(known) $('track').setAttribute('aria-valuenow',pct); else $('track').removeAttribute('aria-valuenow');
    $('track').style.setProperty('--advance',(known?pct:0)+'%');
  }
  function resetProgress() { $('progress').hidden=true; fallo=null; }
  function compatible(r) { return r && (r.estado==='reconocido' || (r.clase==='library' && r.estado==='no_comprobable')); }
  function pair() { return selected.has('base') && selected.has('update') && selected.get('base').region===selected.get('update').region; }
  function files() {
    const box=$('files'); const scroll=box.scrollTop; box.replaceChildren();
    const query=$('search').value.trim().toLocaleLowerCase('es');
    const rows=listing.filter(item=>(!folderMode||item.carpeta)&&item.nombre.toLocaleLowerCase('es').includes(query)).sort((a,b)=>
      Number(!!b.carpeta)-Number(!!a.carpeta)||(descending?-1:1)*a.nombre.localeCompare(b.nombre,'es',{numeric:true}));
    if(!rows.length) { const msg=document.createElement('p'); msg.textContent=query?'Sin coincidencias.':directory?'Carpeta vacía.':'Aquí aparecerán tus archivos.'; box.append(msg); }
    function more(text,action) { const b=document.createElement('button'); b.textContent=text; b.onclick=action; b.disabled=!!operation; box.append(b); }
    if(offset) more('Anterior',()=>{offset=Math.max(0,offset-40);files();});
    for(const item of rows.slice(offset,offset+40)) {
      const b=document.createElement('button'); b.className='entry'; b.disabled=!!operation; b.dataset.id=item.id;
      const name=document.createElement('span'),mark=document.createElement('b');
      name.textContent=item.nombre;
      const active=chosen?.id===item.id;
      mark.textContent=item.carpeta?'›':active?'✓':''; b.setAttribute('aria-pressed',active);
      b.append(name,mark); b.onclick=()=>{
        if(item.carpeta) { kit?.abrirDirectorio(item.id); return; }
        chosen=item; message=''; resetProgress(); inspect(item,false); render();
      }; box.append(b);
    }
    if(offset+40<rows.length) more('Siguiente',()=>{offset+=40;files();}); box.scrollTop=scroll;
  }
  function inspect(item,auto) {
    if(checked.has(item.id)) return;
    if(!pending.has(item.id)) { pending.set(item.id,{item,auto}); kit?.identificar(item.id); }
  }
  function render() {
    files(); const busy=!!operation;
    $('home').dataset.operation=operation;
    $('home').classList.toggle('folder-mode',folderMode);
    document.querySelector('h1').textContent=operation==='build'?'Recompilando':operation==='prepare'?'Preparando instalación':folderMode?'Añadir carpeta':'Archivos del juego';
    const box=$('selectedFiles');box.replaceChildren();
    // (beta 0.1.0, Zax: «que haya sombra de esto: juego, update, libmh4u_code_native.so y el .id, cosa que la gente se
    // podrá ubicar») each of the four files has its place from the start, as a shadow that the file fills; in 0.4.x the
    // library and its .id are only for «Usar juego preparado», so they say «opcional»
    const SOMBRA={base:'Juego (.cci)',update:'Update (.cia)',library:'libmh4u_code_projectzax.so',identity:'libmh4u_code_projectzax.id'};
    // (0.0.5c) the play mode: «Recompilando» asks for the game and its update; «Sin recompilar», also the .so and its .id
    const modo=sinRecompilador?'preparado':(window.zaxGuia?.modo?.()||'');
    for(const key of (modo==='recompilar'?['base','update','mod']:shown)){
      const file=selected.get(key);
      if(!file){
        if(!SOMBRA[key])continue;
        const ghost=document.createElement('div');ghost.className='selected-file sombra';
        // (APK 102, Zax: «que se genere los archivos») «Recompilar» leaves them in this folder, beside the game
        ghost.textContent=SOMBRA[key]+(!sinRecompilador&&modo!=='preparado'&&(key==='library'||key==='identity')?' (lo genera «Recompilar»)':'');
        box.append(ghost);continue;
      }
      // (APK 103, Zax: «que sea juego, update, cci y cia, usa ambos tipo fantasma») a filled place keeps its shadow's
      // words over the file's name: what the place is (Juego, Update...) and which file is in it
      const button=document.createElement('button');button.className='selected-file';
      if(SOMBRA[key]){const rol=document.createElement('small');rol.className='rol';rol.textContent=SOMBRA[key];button.append(rol);}
      button.append(document.createTextNode(file.nombre));
      button.title=file.nombre;button.setAttribute('aria-pressed',key===basketKey);button.disabled=busy;
      button.onclick=()=>{basketKey=key;chosen=null;message=file.mensaje||'';render();};
      box.append(button);
    }
    $('folder').disabled=busy; $('up').disabled=busy||!parent; $('back').disabled=busy||!history.length;
    $('pin').textContent=folderMode?'Usar esta carpeta':'＋ Añadir carpeta';
    $('pin').disabled=busy||(folderMode&&(!directory||directory==='@ubicaciones'));
    $('exitFolder').hidden=!folderMode;
    $('search').disabled=$('sort').disabled=$('refresh').disabled=busy;
    const result=checked.get(chosen?.id);
    $('remove').hidden=busy||!selected.has(basketKey);
    const already=result&&selected.get(result.clase)?.id===result.id;
    $('use').textContent=already?'Archivo añadido':result&&selected.has(result.clase)?'Sustituir archivo':'Añadir archivo';
    $('use').disabled=busy||!compatible(result)||!!already;
    const hasPrepared=selected.has('library')||selected.has('identity');
    // (APK 102) the four files of this folder are the ones of the game that is ready
    const clave=kinds.every(k=>selected.has(k))?kinds.map(k=>selected.get(k).id).join('|'):'';
    if(clave!==instaladosClave){instaladosClave=clave;instaladosSi=!!clave&&kit?.instaladosEstos?.(...clave.split('|'))===true;}
    const instalados=instaladosSi;
    const mismatch=selected.has('base')&&selected.has('update')&&!pair();
    const tip=chosen?(result?result.mensaje:'Comprobando cabecera…'):'';
    // (beta 0.1.0) a .id here that isn't for this app (a 0.4.x one in the beta): why, without tapping it
    const idAjeno=!selected.has('identity')&&listing.map(f=>checked.get(f.id)).find(r=>r&&r.clase==='identity'&&r.estado==='incompatible');
    $('notice').textContent=message||(mismatch?'Juego y update son de regiones distintas.':tip||
      (idAjeno?idAjeno.mensaje:
       instalados?'Listo para jugar: el juego, el update, la biblioteca y su .id de esta carpeta son los instalados.':
       hasPrepared && !(selected.has('identity') && selected.has('library'))?'Para usar el juego preparado, añade la biblioteca y su .id.':
       pair()?(selected.has('mod')?(hasPrepared?'Con mod de código: la biblioteca y su .id tienen que ser las hechas con ese mod.':'Con mod de código: la recompilación lo incluye y tarda más.'):
         hasPrepared?'Archivos seleccionados para comprobar el juego preparado.':sinRecompilador?
         'El código del juego (.so y su .id) se prepara en la PC con el recompilador del port de PC, o en el teléfono con «Recompilar» cuando vuelva. Añade aquí su .so y su .id.':
         'La primera recompilación descarga Python y Zig (aprox. 101 MB).'):
       selected.has('mod')?'Mod de código añadido. Añade también el juego y su update.':'Abre una carpeta y elige los archivos de tu copia.'));
    $('build').hidden=busy||!pair()||sinRecompilador||modo==='preparado'; $('prepare').hidden=busy||!pair()||!selected.has('library')||!selected.has('identity')||instalados||modo==='recompilar';
    // (0.0.5c) with a mode chosen, the idle line gives way to the guide's
    $('notice').hidden=!!modo&&$('notice').textContent==='Abre una carpeta y elige los archivos de tu copia.';
    $('hash').hidden=busy||!pair(); $('retry').hidden=busy||!recover||sinRecompilador;
    $('saveLog').hidden=busy;  /* (0.2.0-beta) siempre a la vista */ $('progress').toggleAttribute('data-fallo',!!fallo?.fase);
    $('notice').classList.toggle('fallo',!!fallo||(!!message&&message===errorMsg));
    $('notice').classList.toggle('largo',$('notice').textContent.length>44);
    $('play').hidden=busy||kit?.instalacionLista?.()!==true;
    // (0.4.53) «Precargar shaders»: junto a Jugar; compila la lista de shaders sin iniciar el juego
    $('shaders').hidden=$('play').hidden||typeof kit?.precargarShaders!=='function';
    // (0.0.2 · 229, Zax: «que vuelva a precargar y se genere nuevos los que falta») hecho: «Precargar otra vez ✓»; con
    // shaders que el juego encontró desde la última precarga, cuántos faltan; el botón siempre vuelve a precargar
    if(!$('shaders').hidden){const listos=kit?.shadersListos?.()===true,nuevos=Number(kit?.shadersNuevos?.()||0),hechos=kit?.shadersHechos?.()===true;
      $('shaders').textContent=listos?'Precargar otra vez ✓':hechos&&nuevos>0?'Precargar '+nuevos+(nuevos===1?' nuevo':' nuevos'):'Precargar shaders';}
    $('shadersList').hidden=$('shaders').hidden||typeof kit?.importarListaShaders!=='function';  // (137)
    $('shadersExport').hidden=$('shaders').hidden||typeof kit?.exportarShaders!=='function'||kit?.shadersExportables?.()!==true;  // (148: projectzax-shaders.zip)
    if(!$('shaders').hidden&&kit?.shadersListos?.()!==true)kit?.ofrecerPrecarga?.();  // (137: once, after installing)
    $('pause').hidden=$('cancel').hidden=operation!=='hash'; $('pause').textContent=paused?'Reanudar':'Pausar';
    guia(busy);
  }
  // (0.0.5c) the guide: what the page knows, for guia.js
  function guia(busy){
    if(!window.zaxGuia)return;
    const fila=k=>{
      const i=kinds.indexOf(k);
      const hit=listing.find(f=>!f.carpeta&&selected.get(k)?.id!==f.id&&(checked.has(f.id)?checked.get(f.id).clase===k&&compatible(checked.get(f.id)):i>=0&&rules[i].test(f.nombre)));
      return hit?$('files').querySelector('[data-id="'+CSS.escape(hit.id)+'"]'):null;
    };
    const r=checked.get(chosen?.id);
    window.zaxGuia.pintar({busy,carpeta:!!directory&&directory!=='@ubicaciones',tiene:k=>selected.has(k),fila,
      elegido:k=>!!r&&r.clase===k&&compatible(r)&&selected.get(k)?.id!==r.id,sinRecompilador,
      instalada:kit?.instalacionLista?.()===true,verArchivos,mensaje:message,
      abrirArchivos:()=>{verArchivos=true;render();},jugar,pintar:render});
  }
  window.addEventListener('zax-actualizacion',()=>render());
  $('search').oninput=()=>{offset=0;files();};
  $('sort').onclick=()=>{descending=!descending;$('sort').textContent=descending?'Z–A ↑':'A–Z ↓';offset=0;files();};
  $('refresh').onclick=()=>directory?kit?.abrirDirectorio(directory):kit?.restaurar();
  $('pin').onclick=()=>{
    if(folderMode){kit?.guardarCarpeta(directory);return;}
    folderMode=true;chosen=null;message='';resetProgress();render();
    if(!directory)kit?.carpeta();
  };
  $('exitFolder').onclick=()=>{folderMode=false;message='';render();};
  $('enableAccess').onclick=()=>kit?.accesoAlmacenamiento();
$('grantFolder').onclick=()=>kit?.autorizarCarpeta();
  $('dismissAccess').onclick=()=>{$('accessPrompt').hidden=true;};
  $('folder').onclick=()=>kit?.carpeta(); $('up').onclick=()=>kit?.abrirDirectorio(parent);
  $('back').onclick=()=>{const id=history.pop();if(id){goingBack=true;kit?.abrirDirectorio(id);}};
  $('remove').onclick=()=>{selected.delete(basketKey);basketKey='';chosen=null;message='Archivo retirado de la selección.';resetProgress();render();};
  $('use').onclick=()=>{const r=checked.get(chosen?.id);if(!compatible(r))return;
    selected.set(r.clase,r);basketKey=r.clase;message='Añadido: '+r.nombre;render();};
  function start(kind) {
    if(operation||!pair())return; operation=kind; recover=false; message=''; resetProgress(); stage('copy'); progress('Copiando a la carpeta privada',-1);render();
    const mod=selected.get('mod');
    if(kind==='build') { if(mod) kit.recompilarConMod(selected.get('base').id,selected.get('update').id,mod.id); else kit.recompilar(selected.get('base').id,selected.get('update').id); }
    else if(mod) kit.prepararMotorConMod(...kinds.map(k=>selected.get(k).id),mod.id);
    else kit.prepararMotor(...kinds.map(k=>selected.get(k).id));
  }
  $('build').onclick=()=>start('build'); $('prepare').onclick=()=>start('prepare');
  const jugar=()=>{verArchivos=false;kit?.abrirMotor();};  // (0.0.5c: back from the game, the start screen)
  $('play').onclick=jugar;
  $('shaders').onclick=()=>{message='Abriendo la precarga de shaders…';render();kit?.precargarShaders?.();};  // (0.0.2: the tap is seen at once)
  $('shadersExport').onclick=()=>kit?.exportarShaders?.();  // (148)
  $('shadersList').onclick=()=>kit?.importarListaShaders?.();  // (137: a bigger list, from the player's PC or another phone)
  $('retry').onclick=()=>{operation='build';recover=false;fallo=null;progress('Reanudando recompilación',-1);render();kit?.reintentarCompilacion();};
  // (beta 0.1.0, Zax: «no quiero que nada se genere en txt») the log to the clipboard; the fingerprints, here in the page
  $('saveLog').onclick=()=>{$('saveLog').disabled=true;message='Copiando el registro…';render();kit?.copiarRegistro?.();};
  function nextHash(){
    if(!reading.length){
      operation='';reading=null;progress('Huellas calculadas.',100);
      message=huellas.length?'Huellas (SHA-256):\n'+huellas.join('\n'):'';
      render();return;
    }
    const f=reading[0];progress('Leyendo '+f.nombre,-1);kit.leer(f.id);
  }
  $('hash').onclick=()=>{operation='hash';paused=false;huellas=[];reading=[...selected.values()];resetProgress();render();nextHash();};
  $('pause').onclick=()=>{paused=!paused;kit.pausa(paused);render();};
  $('cancel').onclick=()=>kit.cancelar();
  let lastIdleMessage="", aviso='';  // (aviso: said after the folder is listed again)
  window.estucheEvento=e=>{
    if(e.tipo==='compilacion'){
      if(['idle','cancelled','failed'].includes(e.estado)) {
        if(operation && operation!=='build')return;
        const signature=e.estado+' '+(e.mensaje||'');
        if(recover && !operation && lastIdleMessage===signature)return;
        lastIdleMessage=signature;
        operation='';recover=true;
        if(e.estado==='failed') {  // (where it stopped, in the notice; what to do, under the stages)
          const fase=ETAPAS[e.fase]?e.fase:ETAPAS[ultimaFase]?ultimaFase:'compile';
          progress(e.mensaje||'La recompilación no terminó.',-1); fallo={fase}; marcarFallo(fase);
          message='La recompilación se detuvo en «'+ETAPAS[fase]+'». Lo que ya hizo se guarda.';
        } else { resetProgress(); message=e.mensaje||'Hay una recompilación interrumpida. Puedes reintentarla.'; }
      } else {operation='build';recover=false;message='';stage(e.fase||(e.etapa==='Verificando la instalación'?'install':''));progress(e.etapa,e.total>0?100*e.hechos/e.total:-1);}
    } else if(e.tipo==='acceso-requerido'){ $('accessPrompt').hidden=false;
    } else if(e.tipo==='carpeta-guardada'){ folderMode=false;message='Carpeta añadida a Ubicaciones: '+e.nombre;
    } else if(e.tipo==='lista' && !operation) {
      if(directory && e.directorio!==directory && !goingBack) history.push(directory);
      $('accessPrompt').hidden=true;if(directory!==e.directorio)$('search').value='';goingBack=false;directory=e.directorio||'';parent=e.padre||'';listing=e.entradas||[];offset=0;chosen=null;message=aviso;aviso='';
      $('path').textContent=e.ruta||'Ninguna carpeta seleccionada';
      for(let i=0;i<rules.length;i++){
        const hits=listing.filter(f=>!f.carpeta && rules[i].test(f.nombre));
        if(hits.length===1 && !selected.has(kinds[i])) inspect(hits[0],true);
      }
      // (0.0.5c, Zax: «juego solo cci, update cia») a game in .cia or .3ds is no longer taken: no looking into them
    } else if(e.tipo==='identidad') {
      const q=pending.get(e.id); if(!q)return;pending.delete(e.id);
      const record={...q.item,...e};
      // (0.0.5c) the game only as .cci and the update only as .cia, whatever is inside
      if(record.clase==='base'&&!/\.cci$/i.test(record.nombre||'')){record.estado='incompatible';record.mensaje='Este archivo no sirve como juego: el juego va en .cci (los .3ds y los juegos en .cia no se aceptan).';}
      if(record.clase==='update'&&!/\.cia$/i.test(record.nombre||'')){record.estado='incompatible';record.mensaje='El update va en .cia.';}
      checked.set(e.id,record);
      if(q.auto && listing.some(f=>f.id===e.id) && compatible(record) && !selected.has(record.clase))selected.set(record.clase,record);
    } else if(e.tipo==='motor-etapa') { progress(e.etapa,-1);
    } else if(e.tipo==='motor-avance') {
      progress((e.porcentaje<0?'Extrayendo el mod · ':'Copiando archivos · ')+Math.floor((e.bytes||0)/1048576)+' MiB',e.porcentaje);
    } else if(e.tipo==='motor-listo'){ instaladosClave='';
      operation='';recover=false;message=e.mod?'Instalación verificada, con el mod de código «'+e.mod+'».':'Instalación verificada.';progress(message,100);
    } else if(e.tipo==='biblioteca-guardada'){  // (APK 102) the library and its .id, beside the game: the folder again
      aviso='Biblioteca y .id guardados en «'+e.carpeta+'».'+(e.apartado?' Los anteriores quedaron en «anteriores».':'');
      message=aviso;
      if(directory&&directory!=='@ubicaciones'&&!operation){ for(const k of ['library','identity'])selected.delete(k); kit?.abrirDirectorio(directory); }
    } else if(e.tipo==='shaders'){
      message=e.mensaje||'';  // (0.4.53: cómo terminó «Precargar shaders»)
    } else if(e.tipo==='motor-detenido'){  // (0.4.75: the game screen came back with an error, and why)
      verArchivos=true;operation='';reading=null;message='El motor se detuvo.';progress(e.mensaje||'El motor se detuvo con un error.',-1);fallo={};
    } else if(e.tipo==='error'||e.tipo==='motor-error'){  // (said once: a short line beside the buttons, the why below)
      verArchivos=true;operation='';reading=null;goingBack=false;resetProgress();
      const why=e.mensaje||'No se pudo completar el proceso.';
      if(why.length<=48) message=errorMsg=why;
      else { message=errorMsg=e.tipo==='motor-error'?'No se abrió el juego.':'No se pudo completar.'; progress(why,-1); }
    } else if(e.tipo==='avance' && reading)progress('Leyendo '+reading[0].nombre,e.porcentaje);
    else if(e.tipo==='fin' && reading){huellas.push(e.nombre+' — '+e.huella);reading.shift();nextHash();}
    else if(e.tipo==='registro'){message=e.mensaje||'';$('saveLog').disabled=false;}
    else if(e.tipo==='cancelado' && reading){operation='';reading=null;resetProgress();message='Lectura cancelada.';}
    render();
  };
  window.estucheAtras=()=>{if(!$('accessPrompt').hidden){$('accessPrompt').hidden=true;return true;}if(operation)return true;
    if(parent){kit?.abrirDirectorio(parent);return true;}if(folderMode){folderMode=false;render();return true;}
    // (0.0.5c) back from the files opened on the start screen: the start screen again
    if(verArchivos&&kit?.instalacionLista?.()===true){verArchivos=false;message='';render();return true;}return false;};
  kit?.restaurar();kit?.consultarCompilacion?.();
  if(kit) setInterval(()=>{if(!document.hidden)kit.consultarCompilacion?.();},850);
  window.addEventListener('pageshow',render); render();
})();