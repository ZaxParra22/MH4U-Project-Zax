// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Illustration keys for the reference inventory; these mappings do not enable settings. */
final class ZaxInventoryIcons {
    private static final Map<String, String> BY_LABEL = new HashMap<>();
    private static final Map<String, String> BY_GROUP = new HashMap<>();

    static {
        put(BY_LABEL, "folder", "Carpeta del juego", "Carpeta de partidas", "Carpeta de capturas");
        put(BY_LABEL, "confirm", "Verificar archivos", "Confirmar y volver");
        put(BY_LABEL, "setting", "Recompilar", "Modificaciones", "Controlador gráfico", "Prioridad al sistema");
        put(BY_LABEL, "info", "Identificador", "Registros");
        put(BY_LABEL, "down", "Importar partida");
        put(BY_LABEL, "up", "Exportar partida");
        put(BY_LABEL, "inventory", "Respaldo al terminar misión", "Disposiciones guardadas", "Enviar al baúl", "Cinturón", "Objetos a mano", "Recoger todo", "Recolectar manteniendo A");
        put(BY_LABEL, "more", "Misiones de evento", "Códigos");
        put(BY_LABEL, "image", "Resolución de escena", "Perfil de calidad");
        put(BY_LABEL, "hud_edges", "Suavizado de bordes", "Márgenes", "Margen de seguridad", "Guías de alineación", "Anclar a los bordes");
        put(BY_LABEL, "encuadre", "Proporción", "Zona de cámara frontal");
        put(BY_LABEL, "button_scale", "Escena ampliada", "Tamaño de interfaz", "Escalado de salida", "Tamaño", "Área de toque ampliada", "Escala por elemento", "Tamaño del texto");
        put(BY_LABEL, "textures", "Paquete de texturas", "Texturas en bloque");
        put(BY_LABEL, "textures_hd", "Detalle del paquete");
        put(BY_LABEL, "graphics", "Compatibilidad Adreno", "Vaciar caché gráfica");
        put(BY_LABEL, "keyboard", "Idioma", "Teclas por acción", "Rótulos", "Teclado del port", "Nombre del cazador");
        put(BY_LABEL, "contrast", "Tema", "Contraste", "Contraste alto");
        put(BY_LABEL, "motion", "Animaciones reducidas", "Carrera sostenida", "Velocidad");
        put(BY_LABEL, "connectivity", "Buscar actualizaciones", "Transferir ajustes", "Unirse por dirección", "Buscar en red local", "Estado de conexión");
        put(BY_LABEL, "undo", "Restablecer");
        put(BY_LABEL, "credits", "Versión y créditos");
        put(BY_LABEL, "gyro", "Orientación", "Apuntar inclinando", "Cámara inclinando", "Sensibilidad del sensor", "Sensor de movimiento");
        put(BY_LABEL, "bars", "Barras del sistema", "Estilo de barras");
        put(BY_LABEL, "screen", "Pantalla encendida", "Vista unificada");
        put(BY_LABEL, "frame_pacing", "Frecuencia de pantalla", "Rendimiento al cargar", "Cuadros por segundo", "Límite de cuadros", "Cuadros intermedios", "Sincronía vertical", "Entrega de imagen", "Tiempos de cuadro", "Reducir cuadros en ajustes", "Cuadros en pueblo", "Cuadros en misión");
        put(BY_LABEL, "battery", "Ahorro de energía", "Reserva de batería", "Batería");
        put(BY_LABEL, "temperature", "Régimen térmico", "Límite de temperatura", "Aviso de temperatura", "Temperatura");
        put(BY_LABEL, "subgroup", "Reparto de núcleos");
        put(BY_LABEL, "volume", "Volumen", "Silencio en segundo plano");
        put(BY_LABEL, "pause", "Pausa con auriculares", "Pausar al salir", "Pausar al abrir ajustes");
        put(BY_LABEL, "vibration", "Vibración al tocar", "Vibración de carrera", "Vibración al golpear");
        put(BY_LABEL, "buttons", "Botones del mando", "Clic izquierdo y derecho", "Reasignar botones", "Incluir controles", "Cruceta", "Botones L y R", "Botones de pueblo", "Arrastre entre botones", "Acciones dobles", "Cruceta en misión", "SELECT en misión", "Entradas activas");
        put(BY_LABEL, "stick_mode", "Palanca derecha", "Tipo de palanca", "Recorrido de palanca");
        put(BY_LABEL, "dead_zone", "Zona muerta del mando", "Zona muerta");
        put(BY_LABEL, "controls", "Táctiles con mando", "Ratón", "Mano dominante", "Toque directo", "Respuesta del toque");
        put(BY_LABEL, "clock", "Hora", "Omitir espera", "Cerrar espera", "Cerrar espera en grupo");
        put(BY_LABEL, "edit_hud", "Posición del bloque", "Editor de botones", "Ajustar botones", "Ajustar los botones", "Disposición de menú");
        put(BY_LABEL, "colour", "Trama de color original", "Tono", "Temperatura de color", "Matiz", "Corrección de color");
        put(BY_LABEL, "brightness", "Brillo", "Gamma");
        put(BY_LABEL, "saturation", "Saturación");
        put(BY_LABEL, "ambient_light", "Luz nocturna");
        put(BY_LABEL, "hud", "Zona de aparición", "Composición", "Elementos del HUD");
        put(BY_LABEL, "button_opacity", "Opacidad", "Atenuar en reposo", "Opacidad general");
        put(BY_LABEL, "clean_view", "Ocultar con pulsación larga");
        put(BY_LABEL, "reverb", "Reverberación");
        put(BY_LABEL, "sound", "Sonido de interfaz");
        put(BY_LABEL, "camera", "Captura de pantalla", "Control de cámara");
        put(BY_LABEL, "original_panel", "Panel flotante", "Apertura automática");
        put(BY_LABEL, "chat", "Botones de diálogo", "Miembros", "Avisos de sala", "Chat en pantalla", "Tamaño del chat");
        put(BY_LABEL, "movement", "Caminar", "Inicio de carrera", "Patada");
        put(BY_LABEL, "lighting", "Efectos en pueblo", "Efectos en misión");
        put(BY_LABEL, "network", "Crear sala", "Punto de encuentro", "Sala en segundo plano");
        put(BY_LABEL, "weapon", "Movimiento y ataque", "Arma guardada", "Arma en mano", "Disposiciones por arma", "Ataque y carga", "Manejo del arco", "Interrumpir afilado con B", "Daño por golpe");
        put(BY_LABEL, "motion_blur", "Suavizado", "Desenfoque de movimiento");
        put(BY_LABEL, "hud_map_x", "Invertir horizontal");
        put(BY_LABEL, "hud_map_y", "Invertir vertical");
        put(BY_LABEL, "target", "Seguir al monstruo", "Indicador de seguimiento", "Cambiar objetivo", "Objetivo flotante");
        put(BY_LABEL, "fov", "Campo de visión");
        put(BY_LABEL, "map", "Mapa flotante");
        put(BY_LABEL, "indicators", "Vida del monstruo", "Indicador de omisión");
        put(BY_LABEL, "monsters_on_map", "Monstruos en mapa");
        put(BY_LABEL, "shadows", "Sombras");
        put(BY_LABEL, "bloom", "Resplandor");
        put(BY_LABEL, "haze", "Calima de calor");
        put(BY_LABEL, "depth_of_field", "Profundidad de campo", "Desenfoque de fondo");
        put(BY_LABEL, "radial_blur", "Desenfoque de impacto", "Desenfoque compuesto");

        put(BY_GROUP, "folder", "Gestor", "Juego preparado");
        put(BY_GROUP, "screen", "Dispositivo", "Pantalla");
        put(BY_GROUP, "hud", "En todo el juego", "HUD");
        put(BY_GROUP, "category", "Portada y menús", "Navegación");
        put(BY_GROUP, "chat", "Pueblo");
        put(BY_GROUP, "weapon", "Misión", "Armas");
        put(BY_GROUP, "network", "En línea", "Sala y compañía", "Durante la partida");
        put(BY_GROUP, "preview", "Banco de pruebas", "Diagnóstico");
        put(BY_GROUP, "inventory", "Partidas", "Gestión", "Objetos y recolección");
        put(BY_GROUP, "textures", "Contenido");
        put(BY_GROUP, "graphics", "Motor", "Efectos de escena");
        put(BY_GROUP, "setting", "Aplicación");
        put(BY_GROUP, "battery", "Energía");
        put(BY_GROUP, "temperature", "Temperatura");
        put(BY_GROUP, "frame_pacing", "Procesador", "Rendimiento");
        put(BY_GROUP, "vibration", "Audio y vibración");
        put(BY_GROUP, "controls", "Periféricos", "Controles");
        put(BY_GROUP, "indicators", "Indicadores");
        put(BY_GROUP, "image", "Imagen");
        put(BY_GROUP, "motion", "Fluidez");
        put(BY_GROUP, "stick_mode", "Palanca");
        put(BY_GROUP, "buttons", "Botones");
        put(BY_GROUP, "sound", "Sonido");
        put(BY_GROUP, "pause", "Pausa y captura");
        put(BY_GROUP, "original_panel", "Panel del juego");
        put(BY_GROUP, "keyboard", "Escritura");
        put(BY_GROUP, "movement", "Movimiento");
        put(BY_GROUP, "camera", "Cámara");
        put(BY_GROUP, "monsters_on_map", "Información de caza");
        put(BY_GROUP, "clock", "Fin de misión");
    }

    private ZaxInventoryIcons() {}

    private static String normalized(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static void put(Map<String, String> map, String icon, String... labels) {
        for (String label : labels) map.put(normalized(label), icon);
    }

    static String resolve(String group, String label) {
        String icon = BY_LABEL.get(normalized(label));
        if (icon == null) icon = BY_GROUP.get(normalized(label));
        if (icon == null) icon = BY_GROUP.get(normalized(group));
        return icon != null ? icon : "inventory";
    }
}