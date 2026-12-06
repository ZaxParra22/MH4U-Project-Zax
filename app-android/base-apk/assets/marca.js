const nombreDelProyecto = "MH4U-Project Zax";
document.addEventListener('DOMContentLoaded', () => {
    for (const label of document.querySelectorAll('[data-nombre-proyecto]')) {
        label.textContent = nombreDelProyecto;
    }
    const section = document.title;
    document.title = section ? nombreDelProyecto + ' · ' + section : nombreDelProyecto;
});
