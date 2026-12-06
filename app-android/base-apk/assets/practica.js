'use strict';
const $ = id => document.getElementById(id);
const field = $('field'), stick = $('stick'), attack = $('attack'), itemButton = $('items'), wheel = $('wheel');
const defaults = {left:{x:.19,y:.68,r:.16},right:{x:.82,y:.64,r:.13}};
const clamp = (n,lo,hi) => Math.min(hi,Math.max(lo,n));
const valid = p => p && [p.x,p.y,p.r].every(Number.isFinite) && p.x>=0 && p.x<=1 && p.y>=0 && p.y<=1 && p.r>0;
let profile=defaults, uiScale=1, feedback=true;
try {
    const p=JSON.parse(localStorage.getItem('zax-practica-thumb-v1'));
    if(p && valid(p.left) && valid(p.right)) profile=p;
} catch {}
const inventory=[['Poción',5],['Ración',3],['Piedra',8],['Baya',4]];
const slots=inventory.map(([name],i)=>{
    const node=document.createElement('span');
    const angle=i*Math.PI/2;
    node.style.left=(50+31*Math.sin(angle))+'%';
    node.style.top=(50-31*Math.cos(angle))+'%';
    wheel.append(node);return node;
});
let joystick=null, held=null, radial=null, raf=0, cal=null, units={}, energy=0;
const status = text => { $('status').textContent=text; };
function point(e) {
    const box=field.getBoundingClientRect();
    return {x:e.clientX-box.left,y:e.clientY-box.top};
}
function place(node,x,y,diameter) {
    node.style.left=x+'px';node.style.top=y+'px';
    node.style.width=diameter+'px';node.style.height=diameter+'px';
}
function layout() {
    const w=field.clientWidth,h=field.clientHeight;
    const reference=Math.min(w,h);
    const l=clamp(reference*profile.left.r*uiScale,24,Math.min(w*.16,h*.27));
    const r=clamp(reference*profile.right.r*uiScale,22,Math.min(w*.12,h*.20));
    const x=clamp(w*profile.right.x,Math.max(w*.52,2*r),w-r-10);
    const y=clamp(h*profile.right.y,2.25*r+7,h-1.9*r-19);
    units={w,h,l,r,x,y,restX:clamp(w*profile.left.x,l,w*.5),restY:clamp(h*profile.left.y,l,h-l)};
    if(!joystick) place(stick,units.restX,units.restY,l*2);
    place(attack,x,y,r*2);
    place($('evade'),x-r*1.55,y+r*1.20,r*1.20);
    place(itemButton,x,y-r*1.75,r*1.15);
}
function capture(node,e) { node.setPointerCapture(e.pointerId); }
function resetStick(){
    joystick=null;stick.firstElementChild.style.transform='translate(-50%,-50%)';layout();
}
$('left').onpointerdown=e=>{
    if(joystick||cal||e.button!==0)return;
    const p=point(e);joystick={id:e.pointerId,...p};capture(e.currentTarget,e);
    place(stick,p.x,p.y,units.l*2);
};
$('left').onpointermove=e=>{
    if(joystick?.id!==e.pointerId)return;
    const p=point(e),dx=p.x-joystick.x,dy=p.y-joystick.y,d=Math.hypot(dx,dy),k=Math.min(1,units.l/Math.max(1,d));
    stick.firstElementChild.style.transform='translate(calc(-50% + '+dx*k+'px),calc(-50% + '+dy*k+'px))';
    if(!held&&!radial)status(d>units.l*.94?'Carrera de práctica':d>units.l*.12?'En movimiento':'En reposo');
};
for(const evt of ['pointerup','pointercancel','lostpointercapture'])
    $('left').addEventListener(evt,e=>{if(e.pointerId===joystick?.id)resetStick();});
function tick(now) {
    if(!held)return;
    energy=clamp((now-held.start)/1200,0,1);
    attack.style.setProperty('--arc',energy*360+'deg');
    if(energy<1)raf=requestAnimationFrame(tick);
    else status('Carga completa · suelta para atacar');
}
function stopAttack(commit){
    if(!held)return;
    const elapsed=performance.now()-held.start;
    held=null;cancelAnimationFrame(raf);attack.classList.remove('active');
    status(!commit?'Carga cancelada':elapsed<240?'Ataque básico':elapsed>=1200?'Ataque con carga completa':'Ataque con carga parcial');
}
attack.onpointerdown=e=>{
    if(held||cal||e.button!==0)return;
    held={id:e.pointerId,start:performance.now()};capture(attack,e);
    attack.classList.add('active');status('Cargando');tick(performance.now());
};
attack.onpointerup=e=>{if(held?.id===e.pointerId)stopAttack(true);};
attack.onlostpointercapture=attack.onpointercancel=e=>{if(held?.id===e.pointerId)stopAttack(false);};
$('evade').onclick=()=>{if(!cal)status('Evasión de práctica');};
function choose(e){
    const p=point(e),dx=p.x-radial.x,dy=p.y-radial.y,d=Math.hypot(dx,dy);
    radial.slot=(d<radial.r*.28||d>radial.r*1.6)?-1:(4+Math.round(Math.atan2(dx,-dy)/(Math.PI/2)))%4;
    slots.forEach((s,i)=>s.classList.toggle('sel',radial.slot===i));
}
function closeWheel(commit){
    if(!radial)return;
    const i=radial.slot;radial=null;wheel.hidden=true;
    if(!commit||i<0){status('Selección cancelada');return;}
    if(!inventory[i][1]){status(inventory[i][0]+' · agotado en esta práctica');return;}
    inventory[i][1]--;status(inventory[i][0]+' · quedan '+inventory[i][1]+' en esta práctica');
}
itemButton.onpointerdown=e=>{
    if(radial||cal||e.button!==0)return;
    const p=point(e),r=Math.min(96,units.w*.16,units.h*.26);
    // Keep the neutral point under the finger. Shrink at the edges instead of offsetting it.
    const radius=Math.max(25,Math.min(r,p.x,units.w-p.x,p.y,units.h-p.y));
    radial={id:e.pointerId,x:p.x,y:p.y,r:radius,slot:-1};capture(itemButton,e);
    slots.forEach((s,i)=>{s.textContent=inventory[i][0]+' ×'+inventory[i][1];s.classList.remove('sel');});
    place(wheel,p.x,p.y,radius*2);wheel.hidden=false;status('Desliza hacia un objeto y suelta. En el centro se cancela.');
};
itemButton.onpointermove=e=>{if(radial?.id===e.pointerId)choose(e);};
itemButton.onpointerup=e=>{if(radial?.id===e.pointerId){choose(e);closeWheel(true);}};
itemButton.onpointercancel=itemButton.onlostpointercapture=e=>{if(radial?.id===e.pointerId)closeWheel(false);};
function resetGestures(){resetStick();stopAttack(false);closeWheel(false);}
function endCal(){cal=null;$('cal').hidden=true;$('calibrate').textContent='Calibrar pulgares';}
function promptCal(){
    $('halo').hidden=true;
    $('prompt').textContent='Pulgar '+(cal.side==='left'?'izquierdo':'derecho')+': apóyalo en su mitad, desliza hasta tu alcance cómodo y suelta.';
}
$('calibrate').onclick=()=>{
    if(cal){endCal();status('Calibración cancelada');return;}
    resetGestures();cal={side:'left',draft:{},touch:null};$('cal').hidden=false;
    $('calibrate').textContent='Cancelar calibración';promptCal();
};
$('cal').onpointerdown=e=>{
    if(!cal||cal.touch||e.button!==0)return;
    const p=point(e);
    if((cal.side==='left')!==(p.x<units.w/2))return;
    cal.touch={id:e.pointerId,...p,max:0};capture($('cal'),e);
    $('halo').hidden=false;place($('halo'),p.x,p.y,10);
};
function measure(e){
    const t=cal.touch,p=point(e);t.max=Math.max(t.max,Math.hypot(p.x-t.x,p.y-t.y));
    place($('halo'),t.x,t.y,2*t.max);
}
$('cal').onpointermove=e=>{if(cal?.touch?.id===e.pointerId)measure(e);};
$('cal').onpointerup=e=>{
    if(cal?.touch?.id!==e.pointerId)return;
    measure(e);const t=cal.touch;cal.touch=null;
    if(t.max<12){promptCal();return;}
    cal.draft[cal.side]={x:t.x/units.w,y:t.y/units.h,r:clamp(t.max/Math.min(units.w,units.h),.07,.28)};
    if(cal.side==='left'){cal.side='right';promptCal();return;}
    profile=cal.draft;endCal();layout();
    try{localStorage.setItem('zax-practica-thumb-v1',JSON.stringify(profile));status('Calibración guardada');}
    catch{status('Calibración aplicada a esta sesión');}
};
$('cal').onpointercancel=$('cal').onlostpointercapture=e=>{
    if(cal?.touch?.id===e.pointerId){cal.touch=null;promptCal();}
};
function leave(){resetGestures();endCal();if(parent!==window)parent.postMessage({tipo:'cerrarPractica'},'*');else location.href='index.html';}
$('exit').onclick=leave;
document.addEventListener('keydown',e=>{if(e.key==='Escape'){if(cal){endCal();return;}leave();}});
window.addEventListener('message',e=>{
    if(e.source!==parent||e.data?.tipo!=='ajustesPractica')return;
    if(Number.isFinite(e.data.escala))uiScale=clamp(e.data.escala,.7,1.4);
    feedback=e.data.efectos!==false;document.body.classList.toggle('quiet',!feedback);layout();
});
document.addEventListener('visibilitychange',()=>{if(document.hidden){resetGestures();endCal();}});
window.addEventListener('blur',()=>{resetGestures();endCal();});
window.addEventListener('resize',()=>{resetGestures();endCal();});
layout();
