/* Touch feedback shared by the port's HTML panels. It observes contacts only. */
(() => {
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)');
  function pulse(button, x, y) {
    if (reduced.matches || document.documentElement.dataset.reducir === 'true') return;
    const rect = button.getBoundingClientRect();
    const radius = Math.min(30, Math.min(rect.width, rect.height) / 2);
    if (radius < 1) return;
    const diameter = Math.ceil(radius * 4);
    const scale = Math.min(window.devicePixelRatio || 1, 2);
    const layer = document.createElement('canvas');
    layer.setAttribute('aria-hidden', 'true');
    layer.className = 'zax-pulso';
    layer.width = layer.height = Math.ceil(diameter * scale);
    Object.assign(layer.style, {position:'fixed', pointerEvents:'none', zIndex:'2147483646',
      width:diameter+'px', height:diameter+'px', left:(x-diameter/2)+'px', top:(y-diameter/2)+'px'});
    const ctx = layer.getContext('2d');
    if (!ctx) return;
    document.body.append(layer);
    ctx.translate(layer.width/2,layer.height/2);
    ctx.scale(scale,scale);
    const start = performance.now();
    const phase = start % 311 / 311 * Math.PI * 2;
    function draw(now) {
      const u = Math.max(0,(now-start)/390);
      if (u >= 1 || reduced.matches) { layer.remove(); return; }
      const progress = 1 - (1-u)**2;
      ctx.clearRect(-diameter/2,-diameter/2,diameter,diameter);
      ctx.globalAlpha = .8*(1-u)**2;
      ctx.strokeStyle = '#ffe2a0';
      ctx.lineWidth = Math.max(1,radius*.046);
      ctx.beginPath();ctx.arc(0,0,radius*(.83+.55*progress),0,Math.PI*2);ctx.stroke();
      for(let i=0;i<9;i++) {
        const a=phase+i*2*Math.PI/9+.11*Math.sin(i*4.1);
        const r=radius*(.81+progress*(.58+.26*Math.cos(i*2.3)));
        const tail=radius*(.09+.13*(1-u));
        ctx.globalAlpha=(1-u)**.8;
        ctx.strokeStyle=i%3?'#f3c262':'#fff2be';
        ctx.lineWidth=Math.max(1.25,radius*(i%3?.061:.085)*(1-.45*u));
        ctx.lineCap='round';
        ctx.beginPath();ctx.moveTo(Math.cos(a)*(r-tail),Math.sin(a)*(r-tail));
        ctx.lineTo(Math.cos(a)*r,Math.sin(a)*r);ctx.stroke();
      }
      requestAnimationFrame(draw);
    }
    requestAnimationFrame(draw);
  }
  document.addEventListener('pointerdown',event=>{
    if(event.button!==0 || !(event.target instanceof Element)) return;
    const button=event.target.closest('button,[role="button"],a[href]');
    if(button && !button.matches(':disabled,[aria-disabled="true"]')) pulse(button,event.clientX,event.clientY);
  },{passive:true,capture:true});
})();
