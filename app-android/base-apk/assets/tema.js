(() => {
  // (0.2.0-beta 135, Zax: «solo el tema oscuro se queda para todo, dentro o fuera»)
  function apply(){document.documentElement.dataset.theme='dark';}
  apply();
  window.addEventListener('message',e=>{if(e.source===parent && e.data?.tipo==='temaZax')apply();});
  if (parent !== window) parent.postMessage({tipo:'panelMostrado',nombre:location.pathname.split('/').pop()},'*');
})();