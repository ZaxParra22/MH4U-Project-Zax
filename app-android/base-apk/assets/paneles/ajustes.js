'use strict';
const q=s=>document.querySelector(s);
const escalas={Ahorro:50,Equilibrado:75,Calidad:100};
const niveles={Apagados:'off',Discretos:'bajas',Completos:'altas'};
const radios=[...document.querySelectorAll('[name=perfil]')];
let escala=75, conectado=false;
function puente(cmd,...args){
 try{const b=window.Estuche;if(!b||typeof b[cmd]!=='function')return null;return JSON.parse(b[cmd](...args));}
 catch(_){return {ok:false,mensaje:'El motor no devolvió una respuesta válida.'};}
}
function muestra(){
 q('#escala').textContent=String(escala);
 q('#descrip').textContent=escala===0?'Resolución original de 3DS.':'Resolución interna solicitada en relación con la pantalla. El motor la ajusta a una escala compatible.';
 q('#traza').setAttribute('d','M0 31H'+(escala*2.99)+'V19');
}
function cargar(){
 const r=puente('leerAjustesMotor');
 conectado=!!(r&&r.ok);
 if(conectado){
   escala=r.valores.escala;
   q('#autom').textContent=r.automatico?'El primer arranque puede aplicar el perfil automático del dispositivo.':'Ajustes leídos de la configuración del motor.';
 }else{q('#autom').textContent=r?.mensaje||'Vista previa sin conexión al motor.';}
 for(const op of radios)op.checked=escalas[op.value]===escala;
 let fx={};try{fx=JSON.parse(localStorage.getItem('zax-efectos-v1'))||{};}catch(_){}
 q('#mov').checked=typeof fx.reducir==='boolean'?fx.reducir:matchMedia('(prefers-reduced-motion: reduce)').matches;
 q('#efectos').value=Object.keys(niveles).find(k=>niveles[k]===fx.particulas)||'Discretos';
 q('#estado').textContent=conectado?'Se aplican al próximo inicio del juego':'Solo vista previa';
 muestra();
}
for(const radio of radios)radio.addEventListener('change',()=>{escala=escalas[radio.value];muestra();});
q('main').addEventListener('change',()=>q('#estado').textContent='Cambios por aplicar');
q('#aplicar').addEventListener('click',()=>{
 if(conectado){
   const r=puente('guardarAjustesMotor',escala,true);
   if(!r?.ok){q('#estado').textContent=r?.mensaje||'No se pudieron guardar los ajustes del motor.';return;}
 }
 const fx={particulas:niveles[q('#efectos').value],reducir:q('#mov').checked};
 let local=true;try{localStorage.setItem('zax-efectos-v1',JSON.stringify(fx));}catch(_){local=false;}
 parent.postMessage({tipo:'efectos',...fx},'*');
 q('#estado').textContent=conectado?'Configuración guardada para el próximo inicio.':'Preferencias de menú aplicadas. Motor sin conexión.';
 if(!local)q('#estado').textContent+=' Efectos solo durante esta sesión.';
 q('#autom').textContent=conectado?'Resolución y FPS guardados en el motor.':'Vista previa sin conexión al motor.';
});
document.addEventListener('keydown',e=>{if(e.key==='Escape')parent.postMessage({tipo:'cerrarAjustes'},'*');});
cargar();

const modBox = document.getElementById('mods');
const modToggle = document.getElementById('modAlternar');
let modEnabled = false;
function presentarMod(info) {
 if (!info) return;
 modBox.hidden = false;
 modEnabled = info.enabled === true;
 modToggle.hidden = info.available !== true;
 modToggle.textContent = modEnabled ? 'Desactivar' : 'Activar';
 document.getElementById('modNombre').textContent = info.name || '';
 let mensaje = info.message || '';
 if (info.available) mensaje += (mensaje ? ' ' : '') + info.files + ' archivos. Los cambios se aplican al próximo inicio del juego.';
 document.getElementById('modEstado').textContent = mensaje;
}
presentarMod(puente('estadoMod'));
modToggle.addEventListener('click', () => presentarMod(puente('activarMod', !modEnabled)));
// (133, Zax: «no mantengas ningún crédito por el momento») «Créditos» only in a shared build, as the launcher's own
// button (idioma.js): a private test build (Estuche.pruebaPrivada) keeps it hidden, and so does a page without the app
try { const b = window.Estuche; if (b && typeof b.pruebaPrivada === 'function' && b.pruebaPrivada() === false) document.getElementById('creditos').hidden = false; } catch {}
