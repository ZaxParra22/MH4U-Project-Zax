// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.HashMap;
import java.util.Map;

/** (0.4.65d) Which picture each row of the menu shows. Zax asked for icons that say what each setting is for, by its
 *  name and its function, with no theme («sin temática de nada, que sea según lo que se señale»): one picture per row,
 *  in assets/menu-iconos/&lt;name&gt;.png. Rows are found by their place in the menu (category / group / setting), since
 *  their keys repeat across groups. The hunt's own buttons (gathering, kick, item wheel, horn songs) keep their
 *  drawings, as Zax said: «menos de combate o recolección». */
final class ZaxMenuArtNames {
    private ZaxMenuArtNames() {}

    private static final Map<String, String> BY_PLACE = new HashMap<>();

    private static void put(String place, String art) { BY_PLACE.put(place, art); }

    private static void group(String category, String group, String groupArt, String... items) {
        put(category + "/" + group, groupArt);
        for (int i = 0; i + 1 < items.length; i += 2) put(category + "/" + group + "/" + items[i], items[i + 1]);
    }

    static {
        // (0.2.0-beta 135, Zax: «solo la reorganización») the six sections; every row keeps the picture it had
        // (135) Red, at the head of every setting: the network's page, its indicator, the connection, the chats
        String c = "Red"; put(c, "network");
        group(c, "Red y servidores", "net_room", "Red y servidores", "net_room", "Indicador de red", "network",
            "Estado de conexión", "network_status");
        group(c, "Chat", "room_chat", "Chat de la sala", "room_chat", "Chat de voz", "voice_chat", "Esperar al jugador que se traba", "network_status");
        c = "Gráficos y rendimiento"; put(c, "graphics");  // (135: with Rendimiento and Pantalla y HUD)
        group(c, "Calidad", "quality", "Calidad gráfica", "quality_profile", "Resolución interna", "render_scale",
            "Resolución dinámica", "dynamic_scale", "Escalado suave", "smooth_scale", "Nitidez del escalado", "sharpness",
            "Suavizado de bordes", "antialiasing", "Pulido de bordes", "edge_smooth", "Reconstrucción de bordes", "edge_rebuild", "Trama de color", "dither",
            "Relieve 3D", "stereo", "Acabado low poly", "facet_style");
        group(c, "Iluminación", "lighting", "Resplandor", "bloom", "Distorsión por calor", "haze");
        group(c, "Sombras", "shadow_group", "Intensidad", "shadows", "Resolución", "shadow_scale", "Bordes", "shadow_edges");
        group(c, "Enfoque y movimiento", "motion", "Desenfoque de movimiento", "motion_blur",
            "Profundidad de campo", "depth_of_field", "Desenfoque radial", "radial_blur");
        group(c, "Color", "colour", "Brillo", "brightness", "Calibrar imagen", "calibration", "Contraste", "contrast",
            "Saturación", "saturation");
        group(c, "Presentación", "frame_pacing", "Sincronización vertical", "vsync", "Límite de FPS", "fps_limit",
            "Contador de FPS", "fps_counter");
        group(c, "Pantalla", "screen_group", "Pantalla encendida", "keep_awake", "Frecuencia de pantalla", "display_rate",
            "Mostrar pantalla inferior", "original_panel", "Orientación", "orientation");
        c = "Controles"; put(c, "controls");
        group(c, "Movimiento", "movement", "Modo de palanca", "stick_mode", "Zona muerta", "dead_zone",
            "Carrera", "carreraModo", "Enganchar carrera", "carreraEnganche", "Inicio de carrera", "carreraUmbral",
            "Umbral de enganche", "engancheUmbral");
        group(c, "Botones", "buttons", "Ajustar botones", "edit_hud", "Visibilidad de controles", "clean_view",
            "Tamaño de botones", "button_scale", "Opacidad de botones", "button_opacity");
        group(c, "Teclado", "keyboard", "Entrada de nombre", "name_entry");
        group(c, "Cámara", "camera_drag", "Campo de visión", "fov", "Giro horizontal", "camaraX", "Giro vertical", "camaraY",
            "Umbral del arrastre", "camaraZona");
        c = "Gráficos y rendimiento";
        group(c, "Indicadores", "indicators", "Anclar a los bordes", "hud_edges", "Batería", "battery",
            "Temperatura de batería", "temperature", "Hora", "clock", "Posición del bloque", "hud_edges");
        group(c, "Distribución", "layout", "Editar elementos del juego", "hud_layout",
            "Colocar los menús del juego", "menu_places", "Ajustar los botones", "edit_hud");
        c = "Juego"; put(c, "functions");
        group(c, "En la caza", "fn_hunt", "Barra de vida de los monstruos", "monster_bars", "Barra de vida", "vitals_bars", "Barra de objetos", "xx_items", "Filo del arma", "weapon_sharpness",
            "Cámara suave", "smooth_camera");
        group(c, "En el pueblo", "fn_town", "Armadura superpuesta", "layered_gear",
            "Materiales raros", "rare_exchange");
        group(c, "Diálogos y escenas", "fn_talk", "Diálogo rápido", "talk_fast", "Saltar la presentación", "skip_intro");
        group(c, "Mods", "mods_group", "Gestionar mods", "manage_mods");
        group(c, "Texturas", "packs", "Paquetes de texturas", "texture_packs");
        group(c, "Partidas", "saves", "Gestionar partidas", "manage_saves");
        c = "Sistema"; put(c, "more");
        group(c, "Sonido", "mix", "Volumen del juego", "volume", "Reverberación", "reverb");
        group(c, "Capturas", "captures", "Captura de pantalla", "capture_scene", "Incluir controles", "capture_controls");
        group(c, "Apariencia y respuesta", "appearance", "Mostrar Rápidos", "quick", "Posición del menú", "menu_edge",
            "Animaciones reducidas", "reduce_fx", "Vibración de navegación", "menu_haptics");
        group(c, "Escritura", "writing", "Probar teclado", "keyboard_test");
        group(c, "Registro", "log", "Registro detallado", "log", "Copiar registro", "copy_log");
        group(c, "Acerca de", "info", "Créditos y licencias", "credits");
    }

    /** The picture of the row at this place, or null to keep its drawing. */
    static String at(String category, String group, String setting) {
        String place = category;
        if (group != null) place += "/" + group;
        if (setting != null) place += "/" + setting;
        return BY_PLACE.get(place);
    }

    /** Names every row of the tree once it is built. */
    static void name(ZaxMenuTree.Entry root) {
        for (ZaxMenuTree.Entry category : root.children) {
            category.art = at(category.name, null, null);
            for (ZaxMenuTree.Entry group : category.children) {
                group.art = at(category.name, group.name, null);
                for (ZaxMenuTree.Entry setting : group.children) setting.art = at(category.name, group.name, setting.name);
            }
        }
    }

    /** The column headers and the bar's two buttons. */
    static boolean own(String key) {
        return "category".equals(key) || "subgroup".equals(key) || "setting".equals(key) || "undo".equals(key) || "close".equals(key);
    }
}
