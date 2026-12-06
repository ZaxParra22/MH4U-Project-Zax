'use strict';
(() => {
  const panel = document.getElementById('panelJuego');
  const principal = 'ajustes.html';
  const pantallas = new Set([principal,'controles.html','efectos.html','practica.html','creditos.html']);
  let actual = principal;

  function mostrarAjustes() {
    actual = principal;
    panel.src = 'paneles/' + principal;
  }
  window.volverEnJuego = () => {
    if (actual === principal) window.Estuche?.volverAlJuego();
    else mostrarAjustes();
  };
  window.addEventListener('message',e => {
    if (e.source !== panel.contentWindow || !e.data) return;
    if (e.data.tipo === 'panelMostrado' && pantallas.has(e.data.nombre)) {
      actual = e.data.nombre;
      if (actual === 'practica.html') {
        let reducir = matchMedia('(prefers-reduced-motion: reduce)').matches;
        try { reducir = JSON.parse(localStorage.getItem('zax-efectos-v1'))?.reducir ?? reducir; } catch {}
        panel.contentWindow.postMessage({tipo:'ajustesPractica',efectos:!reducir},'*');
      }
    } else if (['cerrarAjustes','cerrarCreditos','cerrarEfectos','cerrarPractica'].includes(e.data.tipo)) {
      window.volverEnJuego();
    }
  });
  mostrarAjustes();
})();
