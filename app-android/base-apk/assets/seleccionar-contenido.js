'use strict';
(() => {
 const ref = id => document.getElementById(id);
 let folder = '', parent = '', selected = '';
 const open = id => { ref('permiso').hidden = true; Estuche.abrirDirectorio(id); };
 window.estucheEvento = data => {
   if (data.tipo === 'acceso-requerido') {ref('permiso').hidden=false;ref('estado').textContent='Autoriza el almacenamiento o abre una ubicación disponible.';return;}
   if (data.tipo === 'error') {ref('estado').textContent=data.mensaje;return;}
   if (data.tipo !== 'lista') return;
   folder=data.directorio; parent=data.padre; selected='';
   ref('ruta').textContent=data.ruta;ref('subir').disabled=!parent;
   ref('usar').textContent='Usar esta carpeta';ref('usar').disabled=folder==='@ubicaciones';
   ref('estado').textContent='';ref('archivos').replaceChildren();
   for (const entry of data.entradas) {
     if (!entry.carpeta && !/\.(zip|png)$/i.test(entry.nombre)) continue;
     const b=document.createElement('button');b.textContent=entry.nombre+(entry.carpeta?'  ›':'');
     b.onclick=()=>{if(entry.carpeta){open(entry.id);return;}selected=entry.id;
       const previous=ref('archivos').querySelector('.activo');if(previous)previous.classList.remove('activo');
       b.classList.add('activo');ref('usar').disabled=false;ref('usar').textContent='Usar archivo';};
     ref('archivos').append(b);
   }
 };
 window.estucheAtras=()=>{if(!parent)return false;open(parent);return true;};
 ref('subir').onclick=()=>open(parent);ref('cancelar').onclick=()=>Estuche.cancelarContenido();
 ref('permiso').onclick=()=>Estuche.accesoAlmacenamiento();ref('usar').onclick=()=>Estuche.elegirContenido(selected||folder);
 ref('titulo').textContent=Estuche.modoContenido()==='texturas'?'Elegir paquete de texturas':'Elegir mod';
 Estuche.carpeta();
})();
