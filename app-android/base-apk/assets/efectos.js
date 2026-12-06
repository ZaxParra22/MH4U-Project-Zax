'use strict';
const clave = 'zax-efectos-v1';
const niveles = ['off','bajas','altas'];
const leer = () => {
    let previo;
    try { previo = JSON.parse(localStorage.getItem(clave)); } catch (_) {}
    return {
        particulas: previo && niveles.includes(previo.particulas) ? previo.particulas : 'bajas',
        reducir: previo && typeof previo.reducir === 'boolean' ? previo.reducir : matchMedia('(prefers-reduced-motion: reduce)').matches
    };
};
let valores = leer();
const radios = [...document.querySelectorAll('input[name=particulas]')];
const reducir = document.querySelector('#reducir');
const vista = document.querySelector('.cuero');
const chispas = document.querySelector('#chispas');
const estado = document.querySelector('#estado');
const relleno = document.querySelector('#relleno');
let pruebaLlena = false;
function aplicar() {
    for (const radio of radios) radio.checked = radio.value === valores.particulas;
    reducir.checked = valores.reducir;
    vista.classList.toggle('quieto',valores.reducir);
    vista.classList.remove('cargando');
    chispas.replaceChildren();
    const cantidad = {off:0,bajas:4,altas:12}[valores.particulas];
    for(let i=0;i<cantidad;i++){
        const punto = document.createElement('i');
        punto.style.left = (18 + (i*19)%69) + '%';
        punto.style.top = (32 + (i*13)%30) + '%';
        punto.style.setProperty('--retardo',(i%4)*.08+'s');
        chispas.append(punto);
    }
}
function guardar(){
    valores = {particulas: radios.find(r=>r.checked).value,reducir: reducir.checked};
    aplicar();
    let guardado = true;
    try {localStorage.setItem(clave,JSON.stringify(valores));} catch(_){guardado=false;}
    parent.postMessage({tipo:'efectos',...valores},'*');
    estado.textContent=guardado?'Ajustes guardados.':'Ajustes aplicados durante esta sesión.';
}
for(const radio of radios) radio.addEventListener('change',guardar);
reducir.addEventListener('change',guardar);
document.querySelector('#probar').addEventListener('click',()=>{
    pruebaLlena=!pruebaLlena;
    if(valores.reducir){relleno.style.transform=pruebaLlena?'scaleX(.96)':'scaleX(.40)';}
    else{
        vista.classList.remove('cargando');
        void vista.offsetWidth;
        vista.classList.add('cargando');
    }
});
document.querySelector('#cerrar').addEventListener('click',()=>parent.postMessage({tipo:'cerrarEfectos'},'*'));
document.addEventListener('keydown',e=>{if(e.key==='Escape')parent.postMessage({tipo:'cerrarEfectos'},'*');});
aplicar();
