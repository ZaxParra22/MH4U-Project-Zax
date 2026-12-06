'use strict';
(() => {
    const capa = document.getElementById('taller');
    const escena = document.getElementById('home');
    const paneles = {ajustes:['paneles/ajustes.html','Ajustes de expedición'],creditos:['creditos.html','Créditos y licencias'],controles:['practica.html','Práctica táctil'], efectos:['efectos.html','Efectos visuales']};
    let marco, origen, panel;
    let opciones = {particulas:'bajas', reducir:matchMedia('(prefers-reduced-motion: reduce)').matches};
    function aplicar(preferencias) {
        if (!preferencias) return;
        if (['altas','bajas','off'].includes(preferencias.particulas)) opciones.particulas = preferencias.particulas;
        if (typeof preferencias.reducir === 'boolean') opciones.reducir = preferencias.reducir;
        document.documentElement.dataset.particulas = opciones.particulas;
        document.documentElement.dataset.reducir = String(opciones.reducir);
    }
    try { aplicar(JSON.parse(localStorage.getItem('zax-efectos-v1'))); } catch {}
    aplicar(opciones);
    document.querySelectorAll('[data-panel]').forEach(boton => boton.addEventListener('click', () => {
        origen = boton;
        panel = boton.dataset.panel;
        const [pagina,titulo] = paneles[panel];
        escena.hidden = true;
        marco = document.createElement('iframe');
        marco.title = titulo;
        marco.addEventListener('load', () => {
            marco?.contentWindow?.postMessage({tipo:'temaZax',tema:document.documentElement.dataset.theme},'*');
            if (panel === 'controles') marco?.contentWindow?.postMessage({tipo:'ajustesPractica',efectos:!opciones.reducir},'*');
        });
        marco.src = pagina;
        capa.replaceChildren(marco);
        capa.hidden = false;
        marco.focus();
    }));
    window.cerrarPanelValHabar = () => {
        if (!marco) return false;
        marco.remove();
        marco = null;
        capa.hidden = true;
        escena.hidden = false;
        origen.focus();
        return true;
    };
    window.addEventListener('message', evento => {
        if (!marco || evento.source !== marco.contentWindow || !evento.data) return;
        const tipo = evento.data.tipo;
        if ((panel === 'ajustes' && tipo === 'cerrarAjustes') || (panel === 'creditos' && tipo === 'cerrarCreditos')) { window.cerrarPanelValHabar(); return; }
        if ((panel === 'efectos' || panel === 'ajustes') && tipo === 'efectos') aplicar(evento.data);
        if ((panel === 'efectos' && tipo === 'cerrarEfectos') || (panel === 'controles' && tipo === 'cerrarPractica')) window.cerrarPanelValHabar();
    });
    document.addEventListener('keydown',evento => { if (evento.key === 'Escape' && marco) window.cerrarPanelValHabar(); });
})();
