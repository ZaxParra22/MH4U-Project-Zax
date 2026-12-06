'use strict';
const $=id=>document.getElementById(id);
const scene=$('lienzo');
const layers={btn:[
 ['stick','Movimiento',.18,.68,.22,1,'joystick_base'],
 ['ataque','Ataque',.78,.65,.17,1,'ataque_basico'],
 ['impulso','Impulso',.78,.37,.095,1,'impulso'],
 ['superior','Tajo horizontal',.7575,.693,.10,1,'evasion_superior'],
 ['inferior','Guardia',.7575,.877,.10,1,'evasion_inferior'],
 ['envainar','Envainar',.90,.51,.095,1,'envainar'],
 ['rodar','Rodar',.90,.77,.095,1,'rodar']
],hud:[
 ['vida','Vida',.22,.11,.31,.13],
 ['resistencia','Resistencia',.22,.20,.31,.13],
 ['mapa','Mapa',.87,.19,.14,1],
 ['bolsa','Objetos',.48,.88,.19,.31],
 ['fps','FPS',.54,.09,.09,.35]
]};
const defs=Object.values(layers).flat();
const defaults=Object.fromEntries(defs.map(([id,,x,y])=>[id,{x,y,s:100,o:100}]));
const limit=(v,a,b)=>Math.max(a,Math.min(b,v));
const fresh=()=>JSON.parse(JSON.stringify(defaults));
let state=fresh(),layer='btn',active='ataque',drag=null;
try{
 const saved=JSON.parse(localStorage.getItem('val-habar:controles:1'));
 for(const [id,val] of Object.entries(saved||{}))if(defaults[id] && val && [val.x,val.y,val.s,val.o].every(Number.isFinite)){
   state[id]={x:limit(val.x,0,1),y:limit(val.y,0,1),s:limit(val.s,60,150),o:limit(val.o,25,100)};
 }
}catch{}
try{
 const b=window.Estuche;
 if(b && typeof b.leerPerfilControles==='function'){
   const r=JSON.parse(b.leerPerfilControles());
   if(r?.ok)for(const [id] of layers.btn){
     const p=r.perfil?.[id];
     if(p&&[p.x,p.y,p.s,p.o].every(Number.isFinite))state[id]={x:limit(p.x,0,1),y:limit(p.y,0,1),s:limit(p.s,60,150),o:limit(p.o,25,100)};
   }
 }
}catch(_){}
const nodes={};
const images=new Set(['joystick_base','ataque_basico','evasion_superior']);

function build(){
 for(const [id,name,,,base,aspect,art] of defs){
   const b=document.createElement('button');b.className='obj';b.dataset.id=id;b.setAttribute('aria-label',name);
   let face;
   if(art){
     face=document.createElement('img');face.src=(images.has(art)?'../practica/':'materiales/')+art+'.png';face.alt='';
     if(id==='stick'){const cur=document.createElement('img');cur.className='stickcursor';cur.src='../practica/joystick_cursor.png';cur.alt='';b.append(cur);}

   }else{
     face=document.createElement('div');face.className=id==='vida'||id==='resistencia'?'barra '+id:id;
     if(face.classList.contains('barra'))face.append(document.createElement('i'));
     else face.textContent={mapa:'N ↑',bolsa:'◀  Poción  ▶',fps:'30 FPS'}[id];
   }
   b.prepend(face);const label=document.createElement('span');label.className='label';label.textContent=name;b.append(label);
   b.onpointerdown=e=>{
     if(e.button!==0||drag||!layers[layer].some(d=>d[0]===id))return;
     select(id);const p=state[id];
     drag={id,pt:e.pointerId,sx:e.clientX,sy:e.clientY,x:p.x,y:p.y};
     b.setPointerCapture(e.pointerId);
   };
   b.onpointermove=e=>{
     if(!drag||drag.pt!==e.pointerId||drag.id!==id)return;
     const bounds=scene.getBoundingClientRect();
     state[id].x=limit(drag.x+(e.clientX-drag.sx)/bounds.width,0,1);
     state[id].y=limit(drag.y+(e.clientY-drag.sy)/bounds.height,0,1);
     draw();$('estado').textContent='Cambios disponibles para guardar.';
   };
   b.onpointerup=e=>{if(drag?.pt===e.pointerId && drag.id===id){drag=null;}};
   b.onpointercancel=b.onlostpointercapture=e=>{if(drag?.pt===e.pointerId && drag.id===id){state[id].x=drag.x;state[id].y=drag.y;drag=null;draw();}};
   b.onclick=()=>select(id);
   nodes[id]=b;scene.append(b);
 }
}
function draw(){
 const w=scene.clientWidth,h=scene.clientHeight;
 for(const [id,name,,,base,aspect] of defs){
   const el=nodes[id],p=state[id],edit=layers[layer].some(d=>d[0]===id);
   const width=Math.min(h*(id==='vida'||id==='resistencia'||id==='bolsa'?1.65:1)*base*p.s/100,w*.60);
   const height=width*aspect;
   const x=limit(p.x*w,width/2+4,w-width/2-4),y=limit(p.y*h,height/2+4,h-height/2-21);
   Object.assign(el.style,{left:x+'px',top:y+'px',width:width+'px',height:height+'px',opacity:p.o/100*(edit?1:.27),zIndex:edit?(active===id?3:2):1});
   el.classList.toggle('selected',active===id);el.classList.toggle('ghost',!edit);el.disabled=!edit;
 }
}
function select(id){
 active=id;$('lista').value=id;$('nombre').textContent=defs.find(d=>d[0]===id)[1];
 for(const [key,slider,output] of [['s','tam','snum'],['o','opa','onum']]){
   $(slider).value=state[id][key];$(output).value=state[id][key]+' %';
 }
 draw();
}
function openLayer(key){
 layer=key;drag=null;
 for(const k of Object.keys(layers))$(k).setAttribute('aria-pressed',String(k===layer));
 $('lista').replaceChildren(...layers[key].map(([id,name])=>new Option(name,id)));
 select(key==='btn'?'ataque':'mapa');
}
$('btn').onclick=()=>openLayer('btn');$('hud').onclick=()=>openLayer('hud');$('lista').onchange=e=>select(e.target.value);
for(const [key,slider] of [['s','tam'],['o','opa']])$(slider).oninput=e=>{state[active][key]=Number(e.target.value);select(active);$('estado').textContent='Cambios disponibles para guardar.';};
$('reset').onclick=()=>{for(const [id] of layers[layer])state[id]={...defaults[id]};select(active);$('estado').textContent='Capa restablecida. Guarda para conservarla.';};
$('save').onclick=()=>{
 const b=window.Estuche;let nativo=false;
 if(b&&typeof b.guardarPerfilControles==='function'){
   try{
     const r=JSON.parse(b.guardarPerfilControles(JSON.stringify(state)));
     if(!r.ok){$('estado').textContent=r.mensaje||'Error al guardar los botones.';return;}
     nativo=true;
   }catch(_){$('estado').textContent='El motor no confirmó el guardado.';return;}
 }
 let local=true;
 try{localStorage.setItem('val-habar:controles:1',JSON.stringify(state));}catch(_){local=false;}
 parent.postMessage({tipo:'guardarPerfilControles',perfil:state},'*');
 $('estado').textContent=nativo?'Botones guardados para la cacería. ':'Motor sin conexión. ';
 $('estado').textContent+=local?'HUD guardado solo como vista previa.':'Vista previa disponible solo en esta sesión.';
};
document.addEventListener('keydown',e=>{if(e.key==='Escape')parent.postMessage({tipo:'cerrarAjustes'},'*');});
build();openLayer('btn');new ResizeObserver(draw).observe(scene);

