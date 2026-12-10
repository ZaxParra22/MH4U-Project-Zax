// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.wifi.WifiManager;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** (135) Red, as approved on 1-12-2026 (docs/propuestas/2026-12-01-red-panel.jpg): the network's switch, «Jugar en
 *  línea» (the room with the most hunters of this game and the least ping, by itself), the servers with their people and
 *  ping (public room lists, the port's hub servers, the Wi-Fi), each one's rooms a tap away, and adding a server. The
 *  advanced part keeps hosting by port, the invitation and the clock's sync. The engine does it all (zax_red.cpp,
 *  zax_sala.cpp); this page asks and shows. */
final class ZaxNetworkPanel {
    private static final int INK = 0xffffffff, SECONDARY = 0xffbdbdbd, FAINT = 0xff8a8a8a, LINE = 0xff333333,
            CARD = 0xff0b0b0b, GREEN = ZaxRedIconos.VERDE;
    private static native void observe(boolean open);
    private static native byte[] snapshot();
    private static native boolean submit(int op, int slots, byte[] addr, byte[] nick, byte[] pass, byte[] port);
    private static WifiManager.MulticastLock multicast;

    static synchronized void lanLock(Context c, boolean on) {
        if (c == null) return;
        WifiManager wifi = (WifiManager)c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifi == null) return;
        if (on && multicast == null) {
            multicast = wifi.createMulticastLock("ProjectZax:salas");
            multicast.setReferenceCounted(false);
        }
        if (multicast != null && on != multicast.isHeld()) {
            if (on) multicast.acquire(); else multicast.release();
        }
    }

    /** (137) The network's state as the panel reads it, for Amigos outside the panel (null before the engine). */
    static JSONObject state() {
        try {
            byte[] b = snapshot();
            return b == null ? null : new JSONObject(new String(b, StandardCharsets.UTF_8));
        } catch (UnsatisfiedLinkError | JSONException e) { return null; }
    }

    static volatile boolean showing;  // (137: the friends' look while playing leaves the lists on while it is open)
    /** (137) The servers' lists read again now (the worker fetches them while observed): for Amigos while playing. */
    static void lookFor(boolean on) {
        if (showing) return;
        try { observe(on); } catch (UnsatisfiedLinkError engineNotLoaded) {}
    }

    static void show(ZaxJuego activity) {
        if (!activity.isFinishing() && !activity.isDestroyed()) new ZaxNetworkPanel(activity).open();
    }

    private final ZaxJuego activity;
    private final Dialog dialog;
    private final LinearLayout body, content, servers;
    private final TextView status, autoText, offNote, privacy;
    private TextView turnOn;  // (171: «Encender la red», in plain sight while the network is off)
    private final Switch online;
    private final LinearLayout onlineOnly, playButton;
    private final EditText nick;
    private final Switch autoStay, chatButton, sync;
    private final TextView leave;
    private LinearLayout advanced;
    private EditText hostPort, hostSlots, hostPass;
    private TextView invitation;
    private boolean initialized, updating, waiting;
    private String listKey = "", inviteAddress = "";
    private final Set<String> open = new HashSet<>();  // (the servers whose rooms show)
    // (137, the online as approved: docs/propuestas/2026-12-01-online-*.png) four sections on the left, their list in the
    // middle and, for Salas and Amigos, a column at the right
    // (0.0.2, Zax: «muy complejo y amontonado… lo quiero dinámico y separado en grupos»; docs/propuestas/
    // 171-en-linea-simple-propuesta.png and 171-invitacion-propuesta.png) the groups across the top, «Pegar invitación»
    // first: Salas (the port's first, with their orange border), Crear sala, Unirse (a code or an address), Amigos,
    // Bandeja, and the servers and the technical part last
    private static final String[] SECTIONS = {"Salas", "Crear sala", "Unirse", "Amigos", "Bandeja", "Servidores"};
    private static final String[] SECTION_ICONS = {"sala", "mas", "rayo", "personas", "campana", "hub"};
    private static final int SALAS = 0, CREAR = 1, UNIRSE = 2, AMIGOS = 3, BANDEJA = 4, SERVIDORES = 5;
    // (0.0.5c, Zax: «no anaranjado, no se ve chido»: Ceniza blanca, docs/propuestas/red-propuesta-C-ceniza-blanca.png)
    // the port's rooms and the invitation in white with a violet touch
    static final int ORANGE = ZaxCeniza.VIOLET;
    private final TextView[] navItems = new TextView[6];
    private final LinearLayout[] sections = new LinearLayout[6];
    private LinearLayout clipBanner;            // (0.0.2) an invitation on the clipboard, at the top
    private ZaxInvitacion.Datos clipInvite;
    private ZaxInvitacion.Datos pendingInvite;  // (0.0.2) a pasted invitation waiting for the lists to have its room
    private long pendingUntil;
    private int roomsFilter;                    // (0.0.2) Salas: 0 all, 1 the port's, 2 public, 3 other 3DS, 4 friends, 5 local
    private EditText joinField, joinPass;
    private LinearLayout side;
    private View sideScroll;
    private int section;
    private int roomsTab;           // Salas: 0 active, 1 friends', 2 mine
    private String chosenRoom = ""; // Salas: the room shown at the right (its address)
    private JSONObject last;        // the last state read
    private String roomsKey = "", friendsKey = "", inboxKey = "", createKey = "";
    private ZaxCeniza ash;          // (0.0.5c) the search's and the connection's drawing
    private boolean searchSeen;     // (0.0.5c) «Cancelar» on the search: the panel until the next search

    private ZaxNetworkPanel(ZaxJuego a) {
        activity = a;
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(10), dp(14), dp(8));
        body.setFocusableInTouchMode(true);
        // (137, Zax: «que no tengan todo lleno de negro»: no page of black; each row its own band, the texts with a shadow)
        body.setBackground(new ZaxPageFade());  // (138: painted whole, as before, see-through, soft at top and bottom)

        final LinearLayout head = row(body);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("// En línea", 19, INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        online = new Switch(a);
        online.setOnCheckedChangeListener((v, on) -> { if (!updating) send(6, on ? 1 : 0, ""); });
        head.addView(online);

        status = text("", 13, SECONDARY);
        status.setPadding(0, dp(2), 0, dp(4));
        body.addView(status);
        offNote = text("La red está apagada: no te conectas a ningún servidor. Enciéndela para ver los servidores y jugar en línea.", 13, SECONDARY);
        body.addView(offNote);
        // (171, Zax, 6-12-2026: «servidores está vacío»; seen on his phone: the network was off and its switch, small, at
        // the top) a button of its own right under the note, so the empty page says what to do
        turnOn = whiteButton("Encender la red");
        turnOn.setOnClickListener(v -> online.setChecked(true));
        turnOn.setVisibility(View.GONE);
        body.addView(turnOn, margins(-2, -2, 0, dp(6), 0, dp(6)));

        // (0.0.2) an invitation already copied: its room and «Entrar», above everything
        clipBanner = new LinearLayout(a);
        clipBanner.setOrientation(LinearLayout.HORIZONTAL);
        clipBanner.setGravity(Gravity.CENTER_VERTICAL);
        clipBanner.setVisibility(View.GONE);
        body.addView(clipBanner, margins(-1, -2, 0, dp(2), 0, dp(4)));
        // (0.0.2) the groups across the top, «Pegar invitación» first; the list and the detail under them
        android.widget.HorizontalScrollView navScroll = new android.widget.HorizontalScrollView(a);
        navScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout nav = new LinearLayout(a);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(0, dp(2), 0, dp(6));
        navScroll.addView(nav);
        body.addView(navScroll, new LinearLayout.LayoutParams(-1, -2));
        TextView paste = whiteButton("Pegar invitación");
        paste.setCompoundDrawablesRelativeWithIntrinsicBounds(ZaxRedIconos.icono("sala", 0xff000000, dp(18), false), null, null, null);
        paste.setCompoundDrawablePadding(dp(6));
        paste.setOnClickListener(v -> pasteInvitation());
        nav.addView(paste, margins(-2, -2, 0, 0, dp(8), 0));
        LinearLayout columns = new LinearLayout(a);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(columns, new LinearLayout.LayoutParams(-1, 0, 1));
        ScrollView scroll = new ScrollView(a);
        columns.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        ScrollView sideView = new ScrollView(a);
        side = new LinearLayout(a);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable sideBox = new GradientDrawable();  // (0.0.5c: a dark box, not see-through)
        sideBox.setColor(0xe0000000);
        sideBox.setCornerRadius(0);
        side.setBackground(sideBox);
        sideView.addView(side);
        sideScroll = sideView;
        columns.addView(sideView, new LinearLayout.LayoutParams(dp(250), -1));
        onlineOnly = new LinearLayout(a);
        onlineOnly.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 6; i++) {
            sections[i] = i == SERVIDORES ? onlineOnly : new LinearLayout(a);
            sections[i].setOrientation(LinearLayout.VERTICAL);
            sections[i].setVisibility(View.GONE);
            content.addView(sections[i]);
        }
        for (int i = 0; i < 6; i++) {
            final int index = i;
            TextView item = text(SECTIONS[i], 14, SECONDARY);
            item.setPadding(dp(12), dp(8), dp(12), dp(8));
            item.setCompoundDrawablePadding(dp(6));
            item.setOnClickListener(v -> choose(index));
            nav.addView(item, margins(-2, -2, 0, 0, dp(6), 0));
            navItems[i] = item;
        }

        // «Jugar en línea»
        playButton = new LinearLayout(a);
        playButton.setOrientation(LinearLayout.HORIZONTAL);
        playButton.setGravity(Gravity.CENTER_VERTICAL);
        playButton.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable white = new GradientDrawable();
        white.setColor(INK);
        white.setCornerRadius(0);
        playButton.setBackground(white);
        playButton.addView(icon("rayo", 0xff000000, 22, false));
        LinearLayout playText = new LinearLayout(a);
        playText.setOrientation(LinearLayout.VERTICAL);
        playText.setPadding(dp(10), 0, 0, 0);
        TextView playTitle = text("Jugar en línea", 16, 0xff000000);
        playTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        playText.addView(playTitle);
        playText.addView(text("Entra en la sala con más cazadores de tu juego y menos ping", 12, 0xff333333));
        playButton.addView(playText, new LinearLayout.LayoutParams(0, -2, 1));
        playButton.setOnClickListener(v -> {
            SharedPreferences p = activity.getSharedPreferences("zax-red", 0);
            p.edit().putBoolean("privacy_seen", true).apply();
            send(7, 0, "");
        });
        onlineOnly.addView(playButton, margins(-1, -2, 0, dp(4), 0, dp(4)));
        autoText = text("", 13, GREEN);
        onlineOnly.addView(autoText);
        privacy = text("Al jugar en línea, el servidor ve tu dirección IP, como cualquier servidor de internet.", 12, FAINT);
        onlineOnly.addView(privacy);
        leave = text("Salir de la sala", 13, INK);
        leave.setPadding(0, dp(6), 0, dp(6));
        leave.setOnClickListener(v -> send(4, 0, ""));
        onlineOnly.addView(leave);

        // the player's name and the switches
        // (0.0.2) the nickname at the top, beside the network's switch: every group needs it
        LinearLayout nameRow = new LinearLayout(a);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(nameRow, head.getChildCount() - 1, margins(dp(260), -2, 0, 0, dp(10), 0));
        nameRow.addView(text("Apodo", 13, SECONDARY));
        nick = new EditText(a);
        nick.setSingleLine();
        nick.setTextSize(14);
        nick.setTextColor(INK);
        nick.setHintTextColor(FAINT);
        nick.setHint("4 a 20 letras o números");
        nick.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
        nameRow.addView(nick, margins(0, -2, dp(10), 0, 0, 0, 1));
        autoStay = toggle(onlineOnly, "Entrar solo al jugar", "Al llegar al pueblo, entra por su cuenta en la mejor sala, y vuelve a entrar si se pierde la conexión.");
        autoStay.setOnCheckedChangeListener((v, on) -> { if (!updating) send(8, on ? 1 : 0, ""); });
        chatButton = toggle(onlineOnly, "Botón de chat en la partida", "Un botón pequeño arriba, solo cuando juegas en una sala con más gente. Los mensajes nuevos se ven un momento junto a él.");
        chatButton.setOnCheckedChangeListener((v, on) -> { if (!updating) send(15, on ? 1 : 0, ""); });

        // the servers
        LinearLayout listHead = row(onlineOnly);
        listHead.setGravity(Gravity.CENTER_VERTICAL);
        listHead.setPadding(0, dp(12), 0, dp(4));
        TextView serversTitle = text("Servidores", 15, INK);
        serversTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        listHead.addView(serversTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView again = text("Actualizar", 13, INK);
        again.setCompoundDrawablesRelativeWithIntrinsicBounds(ZaxRedIconos.icono("refrescar", INK, dp(16), false), null, null, null);
        again.setCompoundDrawablePadding(dp(4));
        again.setOnClickListener(v -> send(11, 0, ""));
        listHead.addView(again);
        servers = new LinearLayout(a);
        servers.setOrientation(LinearLayout.VERTICAL);
        onlineOnly.addView(servers);

        // advanced: hosting by port, the invitation, the clock's sync
        TextView more = text("Opciones avanzadas", 13, SECONDARY);
        more.setPadding(0, dp(12), 0, dp(6));
        onlineOnly.addView(more);
        advanced = new LinearLayout(a);
        advanced.setOrientation(LinearLayout.VERTICAL);
        advanced.setVisibility(View.GONE);
        onlineOnly.addView(advanced);
        more.setOnClickListener(v -> advanced.setVisibility(advanced.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        advanced.addView(text("Abrir una sala propia: los demás entran con tu dirección. Por internet, tu router debe dejar pasar el puerto.", 12, FAINT));
        hostPort = field(advanced, "Puerto (24872 de normal)", InputType.TYPE_CLASS_NUMBER, 5);
        hostSlots = field(advanced, "Plazas, de 2 a 16", InputType.TYPE_CLASS_NUMBER, 2);
        hostPass = field(advanced, "Contraseña (opcional)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 128);
        TextView create = button(advanced, "Abrir mi sala");
        create.setOnClickListener(v -> host());
        invitation = text("", 13, INK);
        invitation.setTextIsSelectable(true);
        advanced.addView(invitation);
        invitation.setOnClickListener(v -> {
            ClipboardManager manager = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (manager != null && !inviteAddress.isEmpty()) {
                manager.setPrimaryClip(ClipData.newPlainText("Sala de MH4U", inviteAddress));
                status.setText("Dirección copiada. Compártela con quien vaya a entrar.");
            }
        });
        sync = toggle(advanced, "Sincronizar con la sala", "Mantiene el reloj del juego a la par con los cazadores de la sala que también lo usan.");
        sync.setOnCheckedChangeListener((v, on) -> { if (!updating) send(5, on ? 1 : 0, ""); });

        TextView back = button(body, "Volver");
        back.setOnClickListener(v -> dialog.dismiss());
        // (0.0.5c) the search and the connection drawn over the panel while they last (ZaxCeniza)
        android.widget.FrameLayout root = new android.widget.FrameLayout(a);
        root.addView(body, new android.widget.FrameLayout.LayoutParams(-1, -1));
        ash = new ZaxCeniza(a);
        ash.setVisibility(View.GONE);
        root.addView(ash, new android.widget.FrameLayout.LayoutParams(-1, -1));
        dialog.setContentView(root);
    }

    private void open() {
        Window win = dialog.getWindow();
        if (win == null) return;
        win.setBackgroundDrawableResource(android.R.color.transparent);
        win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        SharedPreferences pref = activity.getSharedPreferences("radial", 0);
        int edge = ZaxWheelBounds.restoredEdge(pref.getInt("dockSchema", 0), pref.getInt("edge", ZaxWheelBounds.LEFT));
        int anchor = edge == ZaxWheelBounds.LEFT ? Gravity.LEFT | Gravity.TOP :
            edge == ZaxWheelBounds.RIGHT ? Gravity.RIGHT | Gravity.CENTER_VERTICAL :
            (edge == 0 ? Gravity.BOTTOM : Gravity.TOP) | Gravity.CENTER_HORIZONTAL;
        win.setGravity(anchor);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        win.getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility());
        dialog.setOnDismissListener(v -> { body.removeCallbacks(poll); observe(false); showing = false; });
        showing = true;
        dialog.show();
        View screen = activity.getWindow().getDecorView();
        win.setLayout(Math.min(screen.getWidth(), Math.max(dp(560), Math.round(screen.getWidth() * .94f))), screen.getHeight() - dp(12));  // (137: three columns)
        choose(activity.getSharedPreferences("zax-red", 0).getInt("grupo", SALAS));
        body.postDelayed(this::readClipboard, 300);  // (0.0.2: once the window has the focus, which the clipboard asks)
        body.requestFocus();
        observe(true);
        body.post(poll);
    }

    private final Runnable poll = new Runnable() {
        public void run() {
            if (!dialog.isShowing()) return;
            byte[] bytes = snapshot();
            if (bytes != null) {
                try { render(new JSONObject(new String(bytes, StandardCharsets.UTF_8))); }
                catch (JSONException e) { status.setText("No se pudo leer el estado de la red."); }
            }
            body.postDelayed(this, 400);
        }
    };

    private static String errorLabel(int error) {
        switch (error) {
            case 0: return "";
            case 1: return "Se perdió la conexión con la sala.";
            case 2: return "El anfitrión te sacó de la sala.";
            case 4: return "Ese nombre ya está en la sala o tiene caracteres no admitidos.";
            case 5: case 6: return "Ya hay alguien con tu identidad en esa sala.";
            case 7: return "La sala usa otra versión de red.";
            case 8: return "Contraseña incorrecta.";
            case 9: return "La sala no respondió.";
            case 10: return "La sala está llena.";
            case 11: return "La sala no te deja entrar.";
            case 12: return "La sala no lo permite.";
            default: return "";
        }
    }

    private void render(JSONObject d) throws JSONException {
        waiting = false;
        int state = d.getInt("state");
        boolean on = d.optBoolean("online", true), hosting = d.getBoolean("hosting"), joined = state == 2 || state == 3;
        updating = true;
        online.setChecked(on);
        autoStay.setChecked(d.optBoolean("autostay"));
        chatButton.setChecked(d.optBoolean("chatbtn", true));
        sync.setChecked(d.getBoolean("sync"));
        updating = false;
        if (!initialized) {
            nick.setText(d.getString("nick"));
            hostPort.setText(d.getString("port"));
            hostSlots.setText(String.valueOf(d.getInt("slots")));
            initialized = true;
        }
        onlineOnly.setVisibility(on && section == SERVIDORES ? View.VISIBLE : View.GONE);
        offNote.setVisibility(on ? View.GONE : View.VISIBLE);
        if (turnOn != null) turnOn.setVisibility(on ? View.GONE : View.VISIBLE);
        // where the phone is
        String line;
        if (!on) line = "Red apagada";
        else if (state == 1) line = d.optBoolean("waiting") ? "Esperando al juego para entrar…" : "Conectando…";
        else if (joined) {
            JSONArray members = d.getJSONArray("members");
            int slots = d.optInt("roomslots");
            int ping = d.optInt("roomping", -1);
            line = "En sala · " + d.getString("room") + " · " + members.length() + (slots > 0 ? "/" + slots : "") + (ping >= 0 ? " · " + ping + " ms" : "");
            if (members.length() > 0) {
                java.util.ArrayList<String> names = new java.util.ArrayList<>();
                for (int i = 0; i < members.length(); i++) names.add(members.getString(i));
                line += "\n" + TextUtils.join(" · ", names);
            }
        } else if (hosting) line = "Tu sala está abierta · " + d.getString("room");
        else line = "En línea · fuera de sala";
        String message = engineText(d.getString("message"));
        if (message.isEmpty() && state == 0) message = errorLabel(d.getInt("error"));
        status.setText(message.isEmpty() ? line : line + "\n" + message);
        status.setTextColor(joined ? GREEN : SECONDARY);
        leave.setVisibility(joined || hosting || state == 1 ? View.VISIBLE : View.GONE);
        String auto = engineText(d.optString("autotext"));  // (140: the engine writes it in Spanish)
        autoText.setText(auto);
        autoText.setVisibility(auto.isEmpty() ? View.GONE : View.VISIBLE);
        playButton.setAlpha(d.optBoolean("searching") ? .55f : 1f);
        playButton.setEnabled(!d.optBoolean("searching"));
        privacy.setVisibility(activity.getSharedPreferences("zax-red", 0).getBoolean("privacy_seen", false) ? View.GONE : View.VISIBLE);
        inviteAddress = d.getString("invite");
        invitation.setText(inviteAddress.isEmpty() ? "" : "Tu dirección para invitar: " + inviteAddress + "  (toca para copiar)");
        invitation.setVisibility(inviteAddress.isEmpty() ? View.GONE : View.VISIBLE);
        // the servers, rebuilt only when they change
        JSONArray lobbyServers = d.optJSONArray("servers"), hubServers = d.optJSONArray("hubservers"), lan = d.getJSONArray("rooms");
        String key = String.valueOf(lobbyServers) + hubServers + lan + d.getString("lan") + open + d.optBoolean("fresh") + d.optJSONArray("lobbies");
        if (!key.equals(listKey)) {
            listKey = key;
            servers.removeAllViews();
            if (!d.optBoolean("fresh")) servers.addView(text("Buscando servidores…", 13, SECONDARY));
            if (hubServers != null)
                for (int i = 0; i < hubServers.length(); i++) hubServer(hubServers.getJSONObject(i));
            if (lobbyServers != null) {
                // (171, Zax, 6-12-2026: «mete más servidores de 3ds, no solo mh4u o mh») the list's servers of other
                // 3DS games come after Monster Hunter's, in a group of their own that opens with a tap: not piled up
                int others = 0, othersPeople = 0;
                for (int i = 0; i < lobbyServers.length(); i++) {
                    JSONObject s = lobbyServers.getJSONObject(i);
                    if (s.optBoolean("mh", true)) lobbyServer(s);
                    else { others++; othersPeople += s.optInt("people"); }
                }
                if (others > 0) {
                    boolean shown = open.contains(OTHERS);
                    card("sala", "Otras salas de 3DS", others + (others == 1 ? " servidor de otros juegos" : " servidores de otros juegos") + " · lista pública",
                        othersPeople, Integer.MIN_VALUE, shown ? "Ocultar" : "Ver", () -> toggleOpen(OTHERS));
                    for (int i = 0; shown && i < lobbyServers.length(); i++) {
                        JSONObject s = lobbyServers.getJSONObject(i);
                        if (!s.optBoolean("mh", true)) lobbyServer(s);
                    }
                }
            }
            // (171, Zax, 6-12-2026: «servidores está vacío») a public list that does not answer says so, with «Reintentar»
            JSONArray lists = d.optJSONArray("lobbies");
            for (int i = 0; d.optBoolean("fresh") && lists != null && i < lists.length(); i++) {
                JSONObject l = lists.getJSONObject(i);
                if (!l.optBoolean("up"))
                    card("sala", "Lista pública de salas", (ZaxLang.english() ? "Not answering now · check your connection · " : "No responde ahora · revisa tu conexión · ") + l.optString("id"), -1, Integer.MIN_VALUE,
                         "Reintentar", () -> send(11, 0, ""));
            }
            lanServer(lan, d.getString("lan"));
            addServer();
        }
        showAsh(d, on, state);
        // (137) the other sections and the left column's count
        last = d;
        ZaxAmigos.watch(activity, d);
        retryInvitation();
        if (clipInvite != null) showClipBanner();
        renderSection(false);
        paintNav();
    }

    /** (0.0.5c, Zax: «ceniza blanca en el caso de buscar servidores… al conectarte igual») the search while the lists are
     *  read for the first time, the best room's search, and the connection to a room: drawn over the panel, with the
     *  servers found so far; nothing over the panel otherwise («en el panel que no haya eso de la partícula»). */
    private void showAsh(JSONObject d, boolean on, int state) throws JSONException {
        boolean en = ZaxLang.english();
        boolean fresh = d.optBoolean("fresh"), searching = d.optBoolean("searching"), connecting = state == 1;
        if (fresh && !searching) searchSeen = false;
        boolean show = on && (connecting || ((!fresh || searching) && !searchSeen));
        // (0.0.5c, seen on Zax's phone: the panel behind the search made it busy) while it shows, only the game behind it
        if (!show) { ash.setVisibility(View.GONE); body.setVisibility(View.VISIBLE); return; }
        body.setVisibility(View.INVISIBLE);
        java.util.List<ZaxCeniza.Server> found = new java.util.ArrayList<>();
        int total = 0, rooms = 0;
        JSONArray hub = d.optJSONArray("hubservers"), lobby = d.optJSONArray("servers"), lan = d.optJSONArray("rooms");
        for (int i = 0; hub != null && i < hub.length(); i++) {
            JSONObject h = hub.getJSONObject(i);
            total++;
            if (h.optBoolean("up")) { found.add(new ZaxCeniza.Server(h.optString("name"), h.optInt("ping", -1))); rooms += h.getJSONArray("hubs").length(); }
        }
        JSONArray lists = d.optJSONArray("lobbies");
        total += lists == null ? 0 : lists.length();
        for (int i = 0; lobby != null && i < lobby.length(); i++) {
            JSONObject l = lobby.getJSONObject(i);
            if (!l.optBoolean("mh", true)) continue;
            if (found.size() < 6) found.add(new ZaxCeniza.Server(l.optString("name").isEmpty() ? (en ? "Public list" : "Lista pública") : l.optString("name"), l.optInt("ping", -1)));
            rooms += l.getJSONArray("rooms").length();
        }
        if (lan != null && lan.length() > 0) { found.add(new ZaxCeniza.Server("Local (Wi-Fi)", -1)); rooms += lan.length(); }
        while (found.size() > 6) found.remove(found.size() - 1);
        String heading, sub;
        float progress;
        Runnable cancel;
        if (connecting) {
            heading = d.optBoolean("waiting") ? "Esperando al juego para entrar…" : "Conectando…";
            String room = d.optString("room");
            sub = room.isEmpty() ? "" : (en ? "Room · " : "Sala · ") + room;
            progress = -1;
            cancel = () -> send(4, 0, "");
        } else {
            heading = searching ? "Buscando la mejor sala…" : "Buscando servidores…";
            int n = found.size();
            sub = en ? n + " found · " + rooms + (rooms == 1 ? " room" : " rooms") : n + (n == 1 ? " encontrado · " : " encontrados · ") + rooms + (rooms == 1 ? " sala" : " salas");
            progress = Math.min(1f, (float) n / Math.max(1, Math.max(total, n + (fresh ? 0 : 1))));
            cancel = () -> { searchSeen = true; ash.setVisibility(View.GONE); body.setVisibility(View.VISIBLE); };
        }
        ash.set(heading, sub, found, progress, cancel);
        if (ash.getVisibility() != View.VISIBLE) { ash.setVisibility(View.VISIBLE); ash.invalidate(); }
    }

    // ---- a server's row and its rooms -------------------------------------------------------------------------------

    private LinearLayout card(String kind, String name, String sub, int people, int ping, String action, Runnable onAction) {
        LinearLayout c = new LinearLayout(activity);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(ZaxVeil.card(activity, true));  // (138: an even box; no fade. 0.0.5c, Zax: «oscurécelos»)
        c.setPadding(dp(10), dp(7), dp(10), dp(7));
        LinearLayout r = row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(icon(kind, INK, 20, false));
        LinearLayout names = new LinearLayout(activity);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(8), 0, dp(6), 0);
        TextView n = text(name, 14, INK);
        n.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        n.setSingleLine();
        n.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(n);
        if (!sub.isEmpty()) {
            TextView s = text(sub, 11, FAINT);
            s.setSingleLine();
            s.setEllipsize(TextUtils.TruncateAt.END);
            names.addView(s);
        }
        r.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        if (people >= 0) {
            TextView p = text(String.valueOf(people), 13, INK);
            p.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            p.setCompoundDrawablesRelativeWithIntrinsicBounds(ZaxRedIconos.icono("personas", INK, dp(16), false), null, null, null);
            p.setCompoundDrawablePadding(dp(3));
            r.addView(p, margins(-2, -2, 0, 0, dp(8), 0));
        }
        if (ping != Integer.MIN_VALUE) {
            TextView ms = text(ping >= 0 ? ping + " ms" : "—", 12, SECONDARY);
            ms.setCompoundDrawablesRelativeWithIntrinsicBounds(ZaxRedIconos.barras(ping, dp(14)), null, null, null);
            ms.setTextColor(pingColour(ping));  // (137, Zax: «con color en la señal y el ping»)
            ms.setCompoundDrawablePadding(dp(4));
            ms.setMinWidth(dp(68));
            r.addView(ms, margins(-2, -2, 0, 0, dp(6), 0));
        }
        if (action != null) {
            TextView b = pill(action);
            b.setOnClickListener(v -> onAction.run());
            r.addView(b);
        }
        servers.addView(c, margins(-1, -2, 0, dp(3), 0, dp(3)));
        return c;
    }

    private void roomRow(LinearLayout parent, String name, String detail, boolean canJoin, String why, Runnable join) {
        LinearLayout r = row(parent);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(28), dp(5), 0, dp(5));
        LinearLayout t = new LinearLayout(activity);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView n = text(name, 13, canJoin ? INK : SECONDARY);
        n.setSingleLine();
        n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n);
        t.addView(text(detail, 11, FAINT));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (canJoin) {
            TextView b = pill("Unirse");
            b.setOnClickListener(v -> join.run());
            r.addView(b);
        } else {
            r.addView(text(why, 11, FAINT));
        }
    }

    private static final String OTHERS = "otras-3ds";  // (171: the group of the other 3DS games' servers, open or not)

    private void toggleOpen(String id) {
        if (!open.remove(id)) open.add(id);
        listKey = "";
    }

    private void lobbyServer(JSONObject s) throws JSONException {
        final String id = s.getString("id");
        int ours = s.getInt("ours");
        JSONArray rooms = s.getJSONArray("rooms");
        String name = s.getString("name");
        final boolean mh = s.optBoolean("mh", true);  // (171: false, a server of another 3DS game's rooms)
        String kind = mh ? "Salas de Monster Hunter" : "Salas de 3DS";
        if (s.optBoolean("generic")) name = name.isEmpty() ? kind : name + " · " + kind;
        String sub = rooms.length() + (rooms.length() == 1 ? " sala" : " salas") + (ours > 0 ? " · " + ours + " con tu juego" : "")
            + (mh ? "" : " · otro juego") + " · lista pública";
        boolean shown = open.contains(id);
        LinearLayout c = card("sala", name, sub, s.getInt("people"), s.getInt("ping"), shown ? "Ocultar" : "Ver salas", () -> toggleOpen(id));
        final String lobby = s.optString("lobby");
        c.setOnLongClickListener(v -> { forget(lobby, "la lista " + lobby); return true; });
        if (!shown) return;
        for (int i = 0; i < rooms.length(); i++) {
            JSONObject r = rooms.getJSONObject(i);
            int people = r.getInt("people"), slots = r.getInt("slots"), withGame = r.getInt("ours");
            boolean lock = r.getBoolean("lock"), ok = r.getBoolean("ok"), full = slots > 0 && people >= slots;
            // (171) a room of another game can be entered too (a room is a network, whatever game it is set up for): its
            // line says whose it is, and there only those who also play this game are met
            String game = r.optString("game");
            String detail = people + (slots > 0 ? "/" + slots : "") + " cazadores" + (withGame > 0 ? " · " + withGame + " con tu juego" : "") + (lock ? " · con contraseña" : "")
                + (ok ? "" : " · otro juego" + (game.isEmpty() ? "" : ": " + game));
            final String addr = r.getString("addr");
            roomRow(c, r.getString("name"), detail, !full, "Llena",
                () -> { if (lock) askPassword(addr); else send(9, 0, addr); });
        }
    }

    private void hubServer(JSONObject s) throws JSONException {
        final String id = s.getString("id");
        JSONArray hubs = s.getJSONArray("hubs");
        boolean up = s.getBoolean("up"), shown = open.contains(id);
        String sub = !up ? "No responde ahora" : (hubs.length() == 0 ? "Sin salas abiertas ahora" : hubs.length() + (hubs.length() == 1 ? " sala" : " salas"))
            + " · jugadores del port, sin abrir puertos";
        final String label = s.getString("name");
        LinearLayout c = card("hub", label, sub, up ? s.getInt("people") : -1, up ? s.getInt("ping") : -1,
            up && hubs.length() > 0 ? (shown ? "Ocultar" : "Ver salas") : null, () -> toggleOpen(id));
        c.setOnLongClickListener(v -> { forget(id, label); return true; });
        if (!shown) return;
        for (int i = 0; i < hubs.length(); i++) {
            JSONObject h = hubs.getJSONObject(i);
            int people = h.getInt("people"), slots = h.getInt("slots");
            boolean lock = h.getBoolean("lock"), full = people >= slots;
            final int index = i;
            roomRow(c, h.getString("name"), people + "/" + slots + " cazadores · anfitrión " + h.getString("host") + (lock ? " · con contraseña" : ""),
                !lock && !full, full ? "Llena" : "Con contraseña", () -> send(10, index, id));
        }
    }

    private void lanServer(JSONArray rooms, String scan) throws JSONException {
        String sub = scan.equals("busy") ? "Buscando en tu red…" : scan.equals("offline") ? "Conéctate a una red Wi-Fi"
            : scan.equals("done") && rooms.length() == 0 ? "Ninguna sala en tu red" : "Salas en la misma red";
        int people = 0;
        for (int i = 0; i < rooms.length(); i++) people += rooms.getJSONObject(i).getInt("count");
        LinearLayout c = card("casa", "En tu Wi-Fi", sub, rooms.length() > 0 ? people : -1, Integer.MIN_VALUE,
            scan.equals("busy") ? null : "Buscar", () -> send(3, 0, ""));
        for (int i = 0; i < rooms.length(); i++) {
            JSONObject r = rooms.getJSONObject(i);
            final String addr = r.getString("addr");
            final boolean lock = r.getBoolean("lock");
            int count = r.getInt("count"), slots = r.getInt("slots");
            roomRow(c, r.getString("name"), count + "/" + slots + " cazadores" + (lock ? " · con contraseña" : ""), count < slots, "Llena",
                () -> { if (lock) askPassword(addr); else join(addr, ""); });
        }
    }

    private void addServer() {
        LinearLayout c = card("mas", "Añadir servidor", "Una lista de salas o un servidor de salas del port (nombre o IP)", -1, Integer.MIN_VALUE, null, null);
        c.setOnClickListener(v -> {
            EditText addr = new EditText(activity);
            addr.setSingleLine();
            addr.setHint("ejemplo.org:5000");
            addr.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            new AlertDialog.Builder(activity)
                .setTitle("Añadir servidor")
                .setMessage("Escribe su dirección. Elige si es una lista pública de salas o un servidor de salas del port.")
                .setView(addr)
                .setPositiveButton("Lista de salas", (dd, w) -> send(12, 0, addr.getText().toString().trim()))
                .setNeutralButton("Salas del port", (dd, w) -> send(13, 0, addr.getText().toString().trim()))
                .setNegativeButton("Cancelar", null)
                .show();
        });
    }

    private void forget(String server, String label) {
        if (server.isEmpty()) return;
        new AlertDialog.Builder(activity)
            .setMessage("¿Quitar " + label + " de tus servidores?")
            .setPositiveButton("Quitar", (dd, w) -> send(14, 0, server))
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void askPassword(String addr) {
        EditText pass = new EditText(activity);
        pass.setSingleLine();
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(activity)
            .setTitle("Contraseña de la sala")
            .setView(pass)
            .setPositiveButton("Unirse", (dd, w) -> join(addr, pass.getText().toString()))
            .setNegativeButton("Cancelar", null)
            .show();
    }


    // ---- (137) the sections --------------------------------------------------------------------------------------------

    private void choose(int index) {
        section = Math.max(0, Math.min(5, index));
        activity.getSharedPreferences("zax-red", 0).edit().putInt("grupo", section).apply();
        for (int i = 0; i < 6; i++) sections[i].setVisibility(i == section ? View.VISIBLE : View.GONE);
        if (section == SERVIDORES && !online.isChecked()) onlineOnly.setVisibility(View.GONE);
        if (section == BANDEJA) ZaxAmigos.markRead(activity);
        sideScroll.setVisibility(section == SALAS || section == AMIGOS ? View.VISIBLE : View.GONE);
        renderSection(true);
        paintNav();
    }

    private void paintNav() {
        int unread = ZaxAmigos.unread(activity);
        for (int i = 0; i < 6; i++) {
            boolean on = i == section;
            TextView t = navItems[i];
            t.setText(i == BANDEJA && unread > 0 ? ZaxLang.t(SECTIONS[i]) + "   " + unread : ZaxLang.t(SECTIONS[i]));
            t.setTextColor(on ? 0xff000000 : SECONDARY);
            t.setTypeface(Typeface.DEFAULT, on ? Typeface.BOLD : Typeface.NORMAL);
            t.setCompoundDrawablesRelativeWithIntrinsicBounds(ZaxRedIconos.icono(SECTION_ICONS[i], on ? 0xff000000 : SECONDARY, dp(18), false), null, null, null);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(0);
            g.setColor(on ? INK : 0xd0000000);  // (0.0.5c: the others on a dark box, not see-through)
            t.setBackground(g);
        }
    }

    private static int pingColour(int ms) {
        return ms < 0 ? FAINT : ms <= 120 ? ZaxRedIconos.VERDE : ms <= 250 ? ZaxRedIconos.AMARILLO : ZaxRedIconos.ROJO;
    }

    private void renderSection(boolean force) {
        if (last == null) return;
        try {
            if (section == SALAS) {
                String key = String.valueOf(last.optJSONArray("servers")) + last.optJSONArray("hubservers") + last.optJSONArray("rooms")
                    + roomsFilter + chosenRoom + last.optBoolean("hosting") + last.optString("room") + last.optJSONArray("members")
                    + last.optInt("state") + ZaxAmigos.friends(activity);
                if (force || !key.equals(roomsKey)) { roomsKey = key; renderRooms(); }
            } else if (section == CREAR) {
                String key = "c" + last.optBoolean("hosting") + last.optString("room") + last.optJSONArray("members") + last.optInt("state")
                    + last.optInt("roomslots") + last.optJSONArray("hubservers") + last.optString("invite");
                if (force || !key.equals(createKey)) { createKey = key; renderCreate(); }
            } else if (section == UNIRSE) {
                if (force) renderJoin();
            } else if (section == AMIGOS) {
                String key = String.valueOf(last.optJSONArray("servers")) + last.optJSONArray("members") + ZaxAmigos.friends(activity)
                    + ZaxAmigos.inbox(activity) + nick.getText();
                if (force || !key.equals(friendsKey)) { friendsKey = key; renderFriends(); }
            } else if (section == BANDEJA) {
                String key = String.valueOf(ZaxAmigos.inbox(activity));
                if (force || !key.equals(inboxKey)) { inboxKey = key; renderInbox(sections[BANDEJA], 60); }
            }
        } catch (JSONException e) {
            status.setText("No se pudo leer el estado de la red.");
        }
    }

    private LinearLayout box(LinearLayout parent, boolean chosen) {
        LinearLayout c = new LinearLayout(activity);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        if (chosen) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xf0000000, 0xe0000000});  // (0.0.5c, Zax: «cuadros transparentes oscurécelos»)
            g.setCornerRadius(0);
            g.setStroke(dp(2), INK);
            c.setBackground(g);
        } else {
            c.setBackground(ZaxVeil.card(activity, true));  // (138; 0.0.5c: darker)
        }
        c.setPadding(dp(10), dp(8), dp(10), dp(8));
        parent.addView(c, margins(-1, -2, 0, dp(3), 0, dp(3)));
        return c;
    }
    private LinearLayout names(LinearLayout parent, String title, String sub) {
        LinearLayout t = new LinearLayout(activity);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(8), 0, dp(6), 0);
        TextView n = text(title, 15, INK);
        n.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        n.setSingleLine();
        n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n);
        if (!sub.isEmpty()) {
            TextView d = text(sub, 12, FAINT);
            d.setMaxLines(2);
            d.setEllipsize(TextUtils.TruncateAt.END);
            t.addView(d);
        }
        parent.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }
    private TextView pingText(int ms) {
        TextView v = text(ms >= 0 ? ms + " ms" : "—", 12, pingColour(ms));
        v.setCompoundDrawablesRelativeWithIntrinsicBounds(ZaxRedIconos.barras(ms, dp(14)), null, null, null);
        v.setCompoundDrawablePadding(dp(4));
        return v;
    }
    private TextView whiteButton(String label) {
        TextView b = text(label, 14, 0xff000000);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(INK);
        g.setCornerRadius(0);
        b.setBackground(g);
        return b;
    }
    private void heading(LinearLayout parent, String title, String sub) {
        TextView t = text(title, 19, INK);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        parent.addView(t);
        if (!sub.isEmpty()) parent.addView(text(sub, 12, FAINT));
    }

    // ---- (0.0.2) Salas: every room in one list, the port's first with their orange border ----------------------------

    /** One room of any list, ready to show and to join. */
    private static final class Room {
        String name = "", host = "", game = "", addr = "", server = "";
        int people, slots, ping = -1, hubIndex = -1, friends;
        boolean port, local, publicMh, lock, ok = true;
        JSONArray players;
    }

    private java.util.List<Room> allRooms() throws JSONException {
        java.util.List<Room> list = new java.util.ArrayList<>();
        java.util.List<String> friends = ZaxAmigos.friends(activity);
        JSONArray hubServers = last.optJSONArray("hubservers");
        for (int s = 0; hubServers != null && s < hubServers.length(); s++) {
            JSONObject server = hubServers.getJSONObject(s);
            if (!server.optBoolean("up")) continue;
            JSONArray hubs = server.getJSONArray("hubs");
            for (int k = 0; k < hubs.length(); k++) {
                JSONObject h = hubs.getJSONObject(k);
                Room r = new Room();
                r.port = true; r.name = h.optString("name"); r.host = h.optString("host");
                r.people = h.optInt("people"); r.slots = h.optInt("slots"); r.lock = h.optBoolean("lock");
                r.ping = server.optInt("ping", -1); r.server = server.getString("id"); r.hubIndex = k;
                for (String f : friends) if (f.equalsIgnoreCase(r.host)) r.friends++;
                list.add(r);
            }
        }
        JSONArray lan = last.optJSONArray("rooms");
        for (int i = 0; lan != null && i < lan.length(); i++) {
            JSONObject h = lan.getJSONObject(i);
            Room r = new Room();
            r.port = true; r.local = true; r.name = h.optString("name"); r.addr = h.optString("addr");
            r.people = h.optInt("count"); r.slots = h.optInt("slots"); r.lock = h.optBoolean("lock");
            list.add(r);
        }
        JSONArray servers = last.optJSONArray("servers");
        for (int s = 0; servers != null && s < servers.length(); s++) {
            JSONObject server = servers.getJSONObject(s);
            JSONArray rooms = server.getJSONArray("rooms");
            boolean mh = server.optBoolean("mh", true);
            for (int k = 0; k < rooms.length(); k++) {
                JSONObject room = rooms.getJSONObject(k);
                Room r = new Room();
                r.publicMh = mh; r.name = room.optString("name"); r.addr = room.optString("addr");
                r.people = room.optInt("people"); r.slots = room.optInt("slots"); r.lock = room.optBoolean("lock");
                r.ok = room.optBoolean("ok", true); r.game = room.optString("game"); r.ping = server.optInt("ping", -1);
                r.players = room.optJSONArray("players");
                for (int p = 0; r.players != null && p < r.players.length(); p++)
                    for (String f : friends) if (f.equalsIgnoreCase(r.players.optString(p))) r.friends++;
                list.add(r);
            }
        }
        return list;
    }

    private boolean passes(Room r, int filter) {
        switch (filter) {
            case 1: return r.port;
            case 2: return !r.port && r.publicMh && (r.people > 0 || r.friends > 0);
            case 3: return !r.port && !r.publicMh && r.people > 0;
            case 4: return r.friends > 0;
            case 5: return r.local;
            default: return r.port || ((r.people > 0 || r.friends > 0) && r.publicMh);
        }
    }

    private void renderRooms() throws JSONException {
        LinearLayout l = sections[SALAS];
        l.removeAllViews();
        currentRoomCard(l);
        java.util.List<Room> rooms = allRooms();
        String[] names = {"Todas", "Del port", "Públicas", "Otras de 3DS", "Amigos", "Local"};
        String[] namesEn = {"All", "Port", "Public", "Other 3DS", "Friends", "Local"};
        android.widget.HorizontalScrollView chipScroll = new android.widget.HorizontalScrollView(activity);
        chipScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(activity);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.setPadding(0, dp(4), 0, dp(6));
        chipScroll.addView(chips);
        l.addView(chipScroll);
        for (int i = 0; i < names.length; i++) {
            int count = 0;
            for (Room r : rooms) if (passes(r, i)) count++;
            final int index = i;
            String label = (ZaxLang.english() ? namesEn[i] : names[i]) + " · " + count;
            TextView c = i == roomsFilter ? whiteButton(label) : pill(label);
            c.setOnClickListener(v -> { roomsFilter = index; roomsKey = ""; renderSection(true); });
            chips.addView(c, margins(-2, -2, 0, 0, dp(6), 0));
        }
        TextView again = pill("Actualizar");
        again.setOnClickListener(v -> { send(11, 0, ""); send(3, 0, ""); });
        chips.addView(again, margins(-2, -2, dp(6), 0, 0, 0));
        // the port's first (then by ping), then the public lists' rooms with people
        java.util.List<Room> shown = new java.util.ArrayList<>();
        for (Room r : rooms) if (passes(r, roomsFilter)) shown.add(r);
        // (0.0.5c, Zax: «mejor ping primero») the ones that can be entered first, by ping; then friends, the port's
        java.util.Collections.sort(shown, (x, y) -> canEnter(x) != canEnter(y) ? (canEnter(x) ? -1 : 1)
            : msOf(x) != msOf(y) ? msOf(x) - msOf(y)
            : x.friends != y.friends ? y.friends - x.friends
            : x.port != y.port ? (x.port ? -1 : 1) : 0);
        best = null;
        for (Room r : shown) if (canEnter(r) && r.ping >= 0) { best = r; break; }
        Room chosen = null;
        for (Room r : shown) {
            String id = r.port ? "hub:" + r.server + "#" + r.host + "#" + r.addr : r.addr;
            if (id.equals(chosenRoom)) chosen = r;
            roomCard(l, r, id.equals(chosenRoom), () -> { chosenRoom = id; roomsKey = ""; renderSection(true); });
        }
        if (shown.isEmpty()) {
            l.addView(text(!online.isChecked() ? "La red está apagada: enciéndela arriba para ver las salas."
                : !last.optBoolean("fresh") ? "Buscando salas…"
                : roomsFilter == 1 ? "Ningún jugador del port tiene una sala abierta ahora. Crea la tuya en «Crear sala»."
                : roomsFilter == 4 ? "Ninguno de tus amigos está en una sala de las listas ahora."
                : roomsFilter == 5 ? "Ninguna sala en tu Wi-Fi. Toca «Actualizar» para buscar otra vez."
                : "No hay salas con gente ahora. Puedes crear la tuya en «Crear sala».", 13, SECONDARY));
        }
        // the right column: who is in the chosen room
        side.removeAllViews();
        if (chosen == null) { side.addView(text("Toca una sala para ver quién está.", 13, FAINT)); return; }
        heading(side, chosen.name, chosen.people + (chosen.slots > 0 ? (ZaxLang.english() ? " of " : " de ") + chosen.slots : "") + (ZaxLang.english() ? " hunters" : " cazadores"));
        if (chosen.port && !chosen.host.isEmpty()) side.addView(text((ZaxLang.english() ? "Host: " : "Anfitrión: ") + chosen.host, 13, INK));
        for (int k = 0; chosen.players != null && k < chosen.players.length(); k++) {
            final String who = chosen.players.getString(k);
            LinearLayout r = row(side);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(6), 0, dp(6));
            boolean friend = ZaxAmigos.isFriend(activity, who);
            r.addView(text(who + (friend ? "  · amigo" : ""), 14, friend ? ZaxRedIconos.VERDE : INK), new LinearLayout.LayoutParams(0, -2, 1));
            if (!friend && !who.equalsIgnoreCase(nick.getText().toString().trim())) {
                TextView add = pill("Añadir");
                add.setOnClickListener(v -> requestFriend(who));
                r.addView(add);
            }
        }
        if (!chosen.ok) {
            String game = chosen.game;
            side.addView(text("Sala de otro juego" + (game.isEmpty() ? "" : ": " + game) + ". Ahí solo te encuentras con quien también juegue el tuyo.", 12, FAINT));
        }
    }

    /** A room's card: the port's with an orange border and its label, the public ones with theirs. */
    private void roomCard(LinearLayout parent, Room r, boolean chosen, Runnable choose) {
        LinearLayout c = new LinearLayout(activity);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xf0000000, 0xe0000000});  // (0.0.5c, Zax: «cuadros transparentes oscurécelos»)
        g.setCornerRadius(0);
        g.setStroke(dp(chosen ? 3 : 2), r.port ? ORANGE : chosen ? INK : 0xff555555);
        c.setBackground(g);
        c.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout t = new LinearLayout(activity);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView tag = text(r.port ? (r.local ? "SALA DE UN USUARIO DEL PORT · TU WI-FI" : "SALA DE UN USUARIO DEL PORT")
            : r.publicMh ? "SALA PÚBLICA" : "SALA PÚBLICA · OTRO JUEGO", 10, r.port ? 0xff000000 : INK);
        tag.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tag.setShadowLayer(0, 0, 0, 0);
        tag.setPadding(dp(6), dp(1), dp(6), dp(1));
        GradientDrawable tg = new GradientDrawable();
        tg.setCornerRadius(0);
        tg.setColor(r.port ? ORANGE : 0xff666666);
        tag.setBackground(tg);
        LinearLayout tagRow = row(t);
        tagRow.addView(tag);
        if (r == best) {  // (0.0.5c, Zax: «mejor ping primero… marcada con chispa»)
            TextView spark = text(ZaxLang.english() ? "✦ Best ping" : "✦ Mejor ping", 10, 0xff000000);
            spark.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            spark.setShadowLayer(0, 0, 0, 0);
            spark.setPadding(dp(6), dp(1), dp(6), dp(1));
            GradientDrawable sg = new GradientDrawable();
            sg.setCornerRadius(0);
            sg.setColor(INK);
            spark.setBackground(sg);
            tagRow.addView(spark, margins(-2, -2, dp(6), 0, 0, 0));
        }
        TextView n = text(r.name.isEmpty() ? "Sala" : r.name, 15, INK);
        n.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        n.setSingleLine();
        n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n);
        String sub = (r.port && !r.host.isEmpty() ? (ZaxLang.english() ? "Host " : "Anfitrión ") + r.host + " · " : "")
            + r.people + (r.slots > 0 ? "/" + r.slots : "") + (ZaxLang.english() ? " hunters" : " cazadores")
            + (r.friends > 0 ? " · " + r.friends + (ZaxLang.english() ? (r.friends == 1 ? " friend" : " friends") : (r.friends == 1 ? " amigo" : " amigos")) : "")
            + (r.lock ? (ZaxLang.english() ? " · password" : " · con contraseña") : "")
            + (r.ping >= 0 ? " · " + r.ping + " ms" : "")
            + (!r.ok && !r.game.isEmpty() ? " · " + r.game : "");
        TextView sd = text(sub, 12, FAINT);
        sd.setSingleLine();
        sd.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(sd);
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        boolean full = r.slots > 0 && r.people >= r.slots;
        boolean blocked = r.port && !r.local && r.lock;   // (the port's servers take no password from here yet)
        TextView action;
        if (full || blocked) {
            action = pill(full ? "Llena" : "Con contraseña");
            action.setTextColor(FAINT);
        } else {
            action = r.port ? orangeButton("Entrar") : whiteButton("Entrar");
            action.setOnClickListener(v -> enter(r));
        }
        c.addView(action, margins(dp(96), -2, dp(8), 0, 0, 0));
        c.setOnClickListener(v -> choose.run());
        parent.addView(c, margins(-1, -2, 0, dp(4), 0, dp(4)));
    }

    private Room best;  // (0.0.5c) the room with the best ping that can be entered, marked «✦ Mejor ping»
    private static boolean canEnter(Room r) { return !(r.slots > 0 && r.people >= r.slots) && !(r.port && !r.local && r.lock); }
    private static int msOf(Room r) { return r.ping < 0 ? 99999 : r.ping; }

    private void enter(Room r) {
        if (r.port && !r.local) send(10, r.hubIndex, r.server);
        else if (r.local) { if (r.lock) askPassword(r.addr); else join(r.addr, ""); }
        else if (r.lock) askPassword(r.addr);
        else send(9, 0, r.addr);
    }

    // ---- (0.0.2) the room you are in, or your open room: its invitation ------------------------------------------------

    private boolean inRoom() { int st = last == null ? 0 : last.optInt("state"); return st == 2 || st == 3; }

    /** The invitation to the room this phone is in or has open, or null. */
    private ZaxInvitacion.Datos myInvitation() throws JSONException {
        if (last == null || (!inRoom() && !last.optBoolean("hosting"))) return null;
        ZaxInvitacion.Datos d = new ZaxInvitacion.Datos();
        d.sala = last.optString("room");
        String me = nick.getText().toString().trim();
        boolean hosting = last.optBoolean("hosting");
        JSONArray hubServers = last.optJSONArray("hubservers");
        for (int s = 0; hubServers != null && s < hubServers.length() && d.servidor.isEmpty(); s++) {
            JSONObject server = hubServers.getJSONObject(s);
            JSONArray hubs = server.getJSONArray("hubs");
            for (int k = 0; k < hubs.length(); k++) {
                JSONObject h = hubs.getJSONObject(k);
                boolean mine = hosting ? h.optString("host").equalsIgnoreCase(me) : h.optString("name").equals(d.sala);
                if (mine) { d.servidor = server.getString("id"); d.anfitrion = h.optString("host"); break; }
            }
        }
        if (d.servidor.isEmpty() && !hosting) {
            JSONArray servers = last.optJSONArray("servers");
            for (int s = 0; servers != null && s < servers.length() && d.publica.isEmpty(); s++) {
                JSONArray rooms = servers.getJSONObject(s).getJSONArray("rooms");
                for (int k = 0; k < rooms.length(); k++)
                    if (rooms.getJSONObject(k).optString("name").equals(d.sala)) { d.publica = rooms.getJSONObject(k).optString("addr"); break; }
            }
        }
        if (d.servidor.isEmpty() && d.publica.isEmpty()) d.directa = last.optString("invite");
        return d.vacia() ? null : d;
    }

    private int vacancies() {
        if (last == null) return -1;
        JSONArray members = last.optJSONArray("members");
        int inside = members == null ? 1 : Math.max(1, members.length());
        int slots = last.optBoolean("hosting") ? last.optInt("slots") : last.optInt("roomslots");
        return slots > 0 ? Math.max(0, slots - inside) : -1;
    }

    private void currentRoomCard(LinearLayout parent) throws JSONException {
        boolean hosting = last != null && last.optBoolean("hosting");
        if (!hosting && !inRoom()) return;
        LinearLayout c = new LinearLayout(activity);
        c.setOrientation(LinearLayout.VERTICAL);
        int free = vacancies();
        boolean canInvite = free != 0;
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xeb000000);  // (0.0.5c: darker)
        g.setCornerRadius(0);
        g.setStroke(dp(2), canInvite ? ORANGE : 0xff666666);
        c.setBackground(g);
        c.setPadding(dp(12), dp(10), dp(12), dp(10));
        TextView tag = text(hosting ? "TU SALA ESTÁ ABIERTA" : "ESTÁS EN ESTA SALA", 10, canInvite ? 0xff000000 : INK);
        tag.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tag.setShadowLayer(0, 0, 0, 0);
        tag.setPadding(dp(6), dp(1), dp(6), dp(1));
        GradientDrawable tg = new GradientDrawable();
        tg.setCornerRadius(0);
        tg.setColor(canInvite ? ORANGE : 0xff666666);
        tag.setBackground(tg);
        row(c).addView(tag);
        TextView n = text(last.optString("room"), 17, INK);
        n.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        c.addView(n);
        JSONArray members = last.optJSONArray("members");
        int slots = hosting ? last.optInt("slots") : last.optInt("roomslots");
        c.addView(text((members == null ? 1 : Math.max(1, members.length())) + (slots > 0 ? "/" + slots : "") + (ZaxLang.english() ? " hunters" : " cazadores"), 12, FAINT));
        TextView left = text(free < 0 ? "" : free == 0 ? (ZaxLang.english() ? "No places left" : "Sin vacantes")
            : ZaxLang.english() ? (free == 1 ? "1 place left" : free + " places left") : (free == 1 ? "Queda 1 vacante" : "Quedan " + free + " vacantes"), 14, INK);
        left.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        c.addView(left, margins(-2, -2, 0, dp(4), 0, dp(6)));
        final ZaxInvitacion.Datos invite = myInvitation();
        if (canInvite && invite != null) {
            TextView code = text(ZaxInvitacion.codigo(invite), 15, INK);
            code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            code.setTextIsSelectable(true);
            c.addView(code, margins(-2, -2, 0, 0, 0, dp(6)));
            TextView copy = orangeButton("Copiar invitación");
            copy.setGravity(Gravity.CENTER);
            copy.setOnClickListener(v -> copyInvitation(invite));
            c.addView(copy, margins(-1, -2, 0, 0, 0, dp(6)));
            LinearLayout two = row(c);
            TextView share = pill("Compartir…");
            share.setOnClickListener(v -> shareInvitation(invite));
            two.addView(share, margins(0, -2, 0, 0, dp(6), 0, 1));
            TextView friend = pill("Invitar a un amigo");
            friend.setOnClickListener(v -> choose(AMIGOS));
            two.addView(friend, margins(0, -2, dp(6), 0, 0, 0, 1));
        } else if (!canInvite) {
            c.addView(text("Sala llena: no se puede invitar", 13, FAINT));
        } else {
            c.addView(text("La invitación sale en cuanto la sala aparece en los servidores.", 12, FAINT));
        }
        TextView close = pill(hosting ? "Cerrar la sala" : "Salir de la sala");
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> send(4, 0, ""));
        c.addView(close, margins(-1, -2, 0, dp(8), 0, 0));
        parent.addView(c, margins(-1, -2, 0, dp(2), 0, dp(8)));
    }

    private void copyInvitation(ZaxInvitacion.Datos d) {
        ClipboardManager manager = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager == null) return;
        manager.setPrimaryClip(ClipData.newPlainText("MH4U-Project Zax", ZaxInvitacion.mensaje(d, vacancies())));
        status.setText(ZaxLang.t("Invitación copiada: pégala en WhatsApp, Discord o donde quieras."));
    }

    private void shareInvitation(ZaxInvitacion.Datos d) {
        android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(android.content.Intent.EXTRA_TEXT, ZaxInvitacion.mensaje(d, vacancies()));
        try { activity.startActivity(android.content.Intent.createChooser(send, ZaxLang.t("Compartir invitación"))); }
        catch (RuntimeException e) { copyInvitation(d); }
    }

    // ---- (0.0.2) Crear sala: one step, no ports ------------------------------------------------------------------------

    private int createSlots = 4;
    private void renderCreate() throws JSONException {
        LinearLayout l = sections[CREAR];
        l.removeAllViews();
        if ((last != null && last.optBoolean("hosting")) || inRoom()) { currentRoomCard(l); return; }
        heading(l, "Crear sala", "Se abre en este teléfono y sale en «Salas › Del port» para todos los jugadores del port.");
        l.addView(text("Plazas", 13, SECONDARY), margins(-2, -2, 0, dp(10), 0, dp(4)));
        LinearLayout slots = row(l);
        for (int n = 2; n <= 4; n++) {
            final int value = n;
            TextView b = n == createSlots ? whiteButton(String.valueOf(n)) : pill(String.valueOf(n));
            b.setMinWidth(dp(56));
            b.setGravity(Gravity.CENTER);
            b.setOnClickListener(v -> { createSlots = value; renderCreate0(); });
            slots.addView(b, margins(-2, -2, 0, 0, dp(8), 0));
        }
        EditText pass = field(l, "Contraseña (opcional)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 128);
        pass.setText(hostPass.getText());
        TextView create = orangeButton("Crear sala");
        create.setGravity(Gravity.CENTER);
        create.setOnClickListener(v -> {
            hostSlots.setText(String.valueOf(createSlots));
            hostPass.setText(pass.getText());
            host();
        });
        l.addView(create, margins(-1, -2, 0, dp(12), 0, dp(6)));
        l.addView(text("Con tu sala abierta salen aquí su código para invitar, «Copiar invitación» y «Compartir…». Quien la vea en «Salas» entra con un toque.", 12, FAINT));
        l.addView(text("El puerto y la sala por tu dirección siguen en «Servidores › Opciones avanzadas».", 12, FAINT));
    }
    private void renderCreate0() { try { renderCreate(); } catch (JSONException ignored) {} }

    // ---- (0.0.2) Unirse: a code or an address in one field --------------------------------------------------------------

    private void renderJoin() {
        LinearLayout l = sections[UNIRSE];
        String kept = joinField == null ? "" : joinField.getText().toString();
        l.removeAllViews();
        heading(l, "Unirse", "Escribe o pega el código de invitación de un amigo, o la dirección de una sala.");
        joinField = field(l, "Código de invitación o dirección (ZAX-… · 190.12.34.56)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 600);
        joinField.setText(kept);
        joinPass = field(l, "Contraseña (solo si la sala la tiene)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 128);
        LinearLayout two = row(l);
        two.setPadding(0, dp(8), 0, 0);
        TextView paste = pill("Pegar");
        paste.setGravity(Gravity.CENTER);
        paste.setOnClickListener(v -> { String c = clipboardText(); if (c != null) joinField.setText(c.trim()); });
        two.addView(paste, margins(0, -2, 0, 0, dp(8), 0, 1));
        TextView enter = orangeButton("Entrar");
        enter.setGravity(Gravity.CENTER);
        enter.setOnClickListener(v -> joinTyped());
        two.addView(enter, margins(0, -2, 0, 0, 0, 0, 1));
        l.addView(text("El mismo campo acepta el mensaje entero que te mandaron: la app saca el código sola.", 12, FAINT));
    }

    private void joinTyped() {
        String typed = joinField == null ? "" : joinField.getText().toString();
        ZaxInvitacion.Datos d = ZaxInvitacion.leer(typed);
        if (d != null) { followInvitation(d); return; }
        String addr = ZaxInvitacion.direccion(typed);
        if (addr.isEmpty()) { joinField.setError(ZaxLang.t("No es un código de invitación ni una dirección.")); return; }
        join(addr, joinPass == null ? "" : joinPass.getText().toString());
    }

    // ---- (0.0.2) «Pegar invitación» and the clipboard ------------------------------------------------------------------

    private String clipboardText() {
        try {
            ClipboardManager manager = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (manager == null || !manager.hasPrimaryClip() || manager.getPrimaryClip() == null || manager.getPrimaryClip().getItemCount() == 0) return null;
            CharSequence t = manager.getPrimaryClip().getItemAt(0).coerceToText(activity);
            return t == null ? null : t.toString();
        } catch (RuntimeException e) { return null; }
    }

    private void readClipboard() {
        if (!dialog.isShowing()) return;
        clipInvite = ZaxInvitacion.leer(clipboardText());
        showClipBanner();
    }

    private void showClipBanner() {
        clipBanner.removeAllViews();
        if (clipInvite == null) { clipBanner.setVisibility(View.GONE); return; }
        clipBanner.setVisibility(View.VISIBLE);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xeb000000);  // (0.0.5c: darker)
        g.setCornerRadius(0);
        g.setStroke(dp(2), ORANGE);
        clipBanner.setBackground(g);
        clipBanner.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout t = new LinearLayout(activity);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView tag = text("INVITACIÓN EN EL PORTAPAPELES", 10, 0xff000000);
        tag.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tag.setShadowLayer(0, 0, 0, 0);
        tag.setPadding(dp(6), dp(1), dp(6), dp(1));
        GradientDrawable tg = new GradientDrawable();
        tg.setCornerRadius(0);
        tg.setColor(ORANGE);
        tag.setBackground(tg);
        row(t).addView(tag);
        Room r = findInvited(clipInvite);
        String who = clipInvite.anfitrion.isEmpty() ? "" : (ZaxLang.english() ? " by " : " de ") + clipInvite.anfitrion;
        TextView n = text((ZaxLang.english() ? "Room «" : "Sala «") + (clipInvite.sala.isEmpty() ? "MH4U" : clipInvite.sala) + "»" + who
            + (r != null ? " · " + r.people + (r.slots > 0 ? "/" + r.slots : "") + (ZaxLang.english() ? " hunters" : " cazadores") : ""), 14, INK);
        n.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        n.setSingleLine();
        n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n);
        clipBanner.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView enter = orangeButton("Entrar");
        enter.setOnClickListener(v -> followInvitation(clipInvite));
        clipBanner.addView(enter);
        TextView no = pill("✕");
        no.setOnClickListener(v -> { clipInvite = null; showClipBanner(); });
        clipBanner.addView(no, margins(-2, -2, dp(8), 0, 0, 0));
    }

    private void pasteInvitation() {
        String text = clipboardText();
        ZaxInvitacion.Datos d = ZaxInvitacion.leer(text);
        if (d != null) { clipInvite = d; showClipBanner(); followInvitation(d); return; }
        choose(UNIRSE);
        if (joinField != null && text != null && !ZaxInvitacion.direccion(text).isEmpty()) joinField.setText(text.trim());
        else status.setText(ZaxLang.t("No hay una invitación copiada. Copia el mensaje que te mandaron y vuelve a tocar «Pegar invitación»."));
    }

    /** The room an invitation points to, in the lists read now, or null (not listed yet, or gone). */
    private Room findInvited(ZaxInvitacion.Datos d) {
        if (last == null) return null;
        try {
            for (Room r : allRooms()) {
                if (!d.servidor.isEmpty() && r.port && !r.local && r.server.equals(d.servidor) && r.host.equalsIgnoreCase(d.anfitrion)) return r;
                if (!d.publica.isEmpty() && !r.port && r.addr.equals(d.publica)) return r;
            }
        } catch (JSONException ignored) {}
        return null;
    }

    private void followInvitation(ZaxInvitacion.Datos d) {
        if (!online.isChecked()) { online.setChecked(true); }
        if (!d.servidor.isEmpty() || !d.publica.isEmpty()) {
            Room r = findInvited(d);
            if (r == null) {
                if (!d.directa.isEmpty()) { join(d.directa, ""); return; }
                pendingInvite = d;
                pendingUntil = android.os.SystemClock.uptimeMillis() + 20000;
                status.setText(ZaxLang.t("Buscando la sala de la invitación…"));
                send(11, 0, "");
                return;
            }
            if (r.slots > 0 && r.people >= r.slots) { status.setText(ZaxLang.t("La sala de la invitación está llena.")); return; }
            if (r.port && r.lock) { status.setText(ZaxLang.t("La sala de la invitación tiene contraseña: pídesela a quien te invitó y entra desde «Unirse».")); return; }
            enter(r);
            return;
        }
        join(d.directa, "");
    }

    private void retryInvitation() {
        if (pendingInvite == null) return;
        if (android.os.SystemClock.uptimeMillis() > pendingUntil) {
            pendingInvite = null;
            status.setText(ZaxLang.t("No se encontró la sala de la invitación: puede que se haya cerrado."));
            return;
        }
        if (findInvited(pendingInvite) != null) { ZaxInvitacion.Datos d = pendingInvite; pendingInvite = null; followInvitation(d); }
    }

    private TextView orangeButton(String label) {
        TextView b = text(label, 14, 0xff000000);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setShadowLayer(0, 0, 0, 0);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(ORANGE);
        g.setCornerRadius(0);
        b.setBackground(g);
        return b;
    }

    // Amigos: the friends, where each one is, their requests; the inbox's last notices at the right
    private void renderFriends() throws JSONException {
        LinearLayout l = sections[AMIGOS];
        l.removeAllViews();
        String me = nick.getText().toString().trim();
        heading(l, "Amigos", "Tu apodo: " + (me.isEmpty() ? "sin escribir (arriba)" : me) + ". Tus amigos te encuentran por él.");
        LinearLayout bar = row(l);
        bar.setPadding(0, dp(8), 0, dp(6));
        TextView add = whiteButton("+ Añadir por apodo");
        add.setOnClickListener(v -> addFriendDialog());
        bar.addView(add);
        int waiting = ZaxAmigos.waiting(activity);
        if (waiting > 0) bar.addView(text("   " + waiting + (waiting == 1 ? " envío espera" : " envíos esperan") + " a coincidir en una sala", 12, FAINT));
        java.util.List<String> friends = ZaxAmigos.friends(activity);
        if (friends.isEmpty())
            l.addView(text("Aún no tienes amigos. Añádelos por su apodo o desde una sala (Salas › toca la sala › Añadir).", 13, SECONDARY));
        for (final String f : friends) {
            String place = ZaxAmigos.where(last, f);
            final String addr = ZaxAmigos.roomOf(last, f);
            LinearLayout c = box(l, false);
            ImageView dot = new ImageView(activity);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(place.isEmpty() ? 0x00000000 : ZaxRedIconos.VERDE);
            g.setStroke(dp(2), place.isEmpty() ? FAINT : ZaxRedIconos.VERDE);
            dot.setImageDrawable(g);
            c.addView(dot, new LinearLayout.LayoutParams(dp(12), dp(12)));
            names(c, f, place.isEmpty() ? "No está en ninguna sala de las listas" : "En la sala «" + place + "»");
            TextView msg = pill("Mensaje");
            msg.setOnClickListener(v -> messageDialog(f));
            c.addView(msg, margins(-2, -2, 0, 0, dp(6), 0));
            // (137) «Invitar a mi sala»: my room, for a friend's inbox with its «Entrar»
            final String myRoom = last.optString("room"), myAddr = last.optString("invite");
            boolean inside = last.optInt("state") == 2 || last.optInt("state") == 3 || last.optBoolean("hosting");
            if (inside && !myAddr.isEmpty() && addr.isEmpty()) {
                TextView invite = pill("Invitar");
                invite.setOnClickListener(v -> {
                    ZaxAmigos.queue(activity, "inv", f, myRoom.replace('|', ' ') + "|" + myAddr);
                    status.setText(ZaxLang.t("Invitación guardada: le llega en cuanto coincidáis en una sala."));
                    friendsKey = ""; renderSection(true);
                });
                c.addView(invite, margins(-2, -2, 0, 0, dp(6), 0));
            }
            if (!addr.isEmpty()) {
                TextView join = pill("Unirme");
                join.setOnClickListener(v -> send(9, 0, addr));
                c.addView(join);
            }
            c.setOnLongClickListener(v -> {
                new AlertDialog.Builder(activity).setMessage("¿Quitar a " + f + " de tus amigos?")
                    .setPositiveButton("Quitar", (dd, w) -> { ZaxAmigos.removeFriend(activity, f); friendsKey = ""; renderSection(true); })
                    .setNegativeButton("Cancelar", null).show();
                return true;
            });
        }
        side.removeAllViews();
        heading(side, "Bandeja", ZaxAmigos.unread(activity) > 0 ? ZaxAmigos.unread(activity) + " nuevas" : "");
        renderInbox(side, 5);
    }

    // Bandeja: requests (accept or not), messages (answer), a friend's room (enter)
    private void renderInbox(LinearLayout l, int most) {
        if (l == sections[BANDEJA]) {
            l.removeAllViews();
            heading(l, "Bandeja", "Solicitudes, mensajes y dónde están tus amigos.");
        }
        JSONArray a = ZaxAmigos.inbox(activity);
        if (a.length() == 0) l.addView(text("Nada por ahora.", 13, SECONDARY));
        for (int i = 0; i < a.length() && i < most; i++) {
            JSONObject n = a.optJSONObject(i);
            if (n == null) continue;
            final int index = i;
            final String kind = n.optString("k"), from = n.optString("de");
            LinearLayout c = box(l, false);
            c.addView(icon(kind.equals("msg") ? "chat" : kind.equals("sala") || kind.equals("inv") ? "sala" : "amigo_mas", n.optBoolean("visto") ? SECONDARY : INK, 20, false));
            long ago = Math.max(0, (System.currentTimeMillis() - n.optLong("at")) / 60000);
            String when = ZaxLang.english() ? (ago < 1 ? "now" : ago < 60 ? ago + " min ago" : ago / 60 + " h ago")
                : (ago < 1 ? "ahora" : ago < 60 ? "hace " + ago + " min" : "hace " + ago / 60 + " h");
            names(c, kind.equals("msg") ? from + ": " + n.optString("t") : n.optString("t"), when);
            if (kind.equals("sol")) {
                TextView yes = pill("Aceptar");
                yes.setOnClickListener(v -> {
                    ZaxAmigos.addFriend(activity, from);
                    ZaxAmigos.queue(activity, "ok", from, "");
                    ZaxAmigos.removeInbox(activity, index);
                    inboxKey = friendsKey = ""; renderSection(true);
                });
                c.addView(yes);
                TextView no = pill("✕");
                no.setOnClickListener(v -> { ZaxAmigos.removeInbox(activity, index); inboxKey = friendsKey = ""; renderSection(true); });
                c.addView(no, margins(-2, -2, dp(6), 0, 0, 0));
            } else if (kind.equals("msg")) {
                TextView answer = pill("Responder");
                answer.setOnClickListener(v -> messageDialog(from));
                c.addView(answer);
            } else if (kind.equals("inv")) {
                final String addr = n.optString("addr");
                if (!addr.isEmpty()) {
                    TextView enter = pill("Entrar");
                    enter.setOnClickListener(v -> send(9, 0, addr));
                    c.addView(enter);
                }
            } else if (kind.equals("sala")) {
                final String addr = ZaxAmigos.roomOf(last, from);
                if (!addr.isEmpty()) {
                    TextView enter = pill("Entrar");
                    enter.setOnClickListener(v -> send(9, 0, addr));
                    c.addView(enter);
                }
            }
        }
    }

    private void requestFriend(String who) {
        ZaxAmigos.queue(activity, "sol", who, "");
        status.setText("Solicitud para " + who + ": le llega en cuanto estéis en la misma sala.");
    }
    private void addFriendDialog() {
        EditText who = new EditText(activity);
        who.setSingleLine();
        who.setHint("Su apodo, tal cual");
        new AlertDialog.Builder(activity)
            .setTitle("Añadir amigo")
            .setMessage("Se guarda en tu lista y le llega tu solicitud la próxima vez que coincidáis en una sala.")
            .setView(who)
            .setPositiveButton("Añadir", (dd, w) -> {
                String n = who.getText().toString().trim();
                if (n.isEmpty()) return;
                ZaxAmigos.addFriend(activity, n);
                requestFriend(n);
                friendsKey = ""; renderSection(true);
            })
            .setNegativeButton("Cancelar", null).show();
    }
    private void messageDialog(String to) {
        EditText text = new EditText(activity);
        text.setHint("Tu mensaje");
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
        new AlertDialog.Builder(activity)
            .setTitle("Mensaje para " + to)
            .setMessage("Le llega cuando estéis en la misma sala; hasta entonces espera en tu teléfono.")
            .setView(text)
            .setPositiveButton("Enviar", (dd, w) -> {
                String t = text.getText().toString().trim().replace('\n', ' ');
                if (t.isEmpty()) return;
                ZaxAmigos.queue(activity, "msg", to, t);
                friendsKey = ""; renderSection(true);
            })
            .setNegativeButton("Cancelar", null).show();
    }
    private void createRoom() {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(6), dp(16), 0);
        EditText slots = new EditText(activity);
        slots.setInputType(InputType.TYPE_CLASS_NUMBER);
        slots.setHint("Plazas, de 2 a 16");
        slots.setText(hostSlots.getText());
        EditText pass = new EditText(activity);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setHint("Contraseña (opcional)");
        form.addView(slots);
        form.addView(pass);
        new AlertDialog.Builder(activity)
            .setTitle("Crear sala")
            .setMessage("Se abre en este teléfono. Los jugadores del port la ven en sus servidores y entran.")
            .setView(form)
            .setPositiveButton("Crear", (dd, w) -> {
                hostSlots.setText(slots.getText());
                hostPass.setText(pass.getText());
                host();
            })
            .setNegativeButton("Cancelar", null).show();
    }

    // ---- requests ---------------------------------------------------------------------------------------------------

    private String name() {
        String n = nick.getText().toString().trim();
        if (!n.isEmpty() && !n.matches("[a-zA-Z0-9 ._-]{4,20}")) {
            nick.setError("De 4 a 20 letras sin tilde, números, espacios, punto o guion.");
            return null;
        }
        return n;
    }
    private void join(String addr, String password) {
        String n = name();
        if (n == null) return;
        if (n.isEmpty()) { nick.setError("Escribe tu nombre para la sala."); nick.requestFocus(); return; }
        submitNow(2, 0, addr, n, password, "");
    }
    private void host() {
        String n = name();
        if (n == null) return;
        if (n.isEmpty()) { nick.setError("Escribe tu nombre para la sala."); nick.requestFocus(); return; }
        int slots, port;
        try { slots = Integer.parseInt(hostSlots.getText().toString()); } catch (NumberFormatException e) { slots = 0; }
        if (slots < 2 || slots > 16) { hostSlots.setError("De 2 a 16."); return; }
        try { port = Integer.parseInt(hostPort.getText().toString()); } catch (NumberFormatException e) { port = 0; }
        if (port < 1 || port > 65535) { hostPort.setError("Entre 1 y 65535."); return; }
        submitNow(1, slots, "", n, hostPass.getText().toString(), String.valueOf(port));
    }
    private void send(int op, int number, String text) {
        String n = name();
        submitNow(op, number, text, n == null ? "" : n, "", "");
    }
    private void submitNow(int op, int number, String addr, String n, String password, String port) {
        if (waiting) return;
        if (submit(op, number, bytes(addr), bytes(n), bytes(password), bytes(port))) waiting = true;
    }
    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }

    // ---- small views --------------------------------------------------------------------------------------------------

    private int dp(int v) { return Math.round(activity.getResources().getDisplayMetrics().density * v); }
    private TextView text(String s, int size, int color) {
        TextView view = new TextView(activity);
        view.setShadowLayer(dp(2), 0, dp(1), 0xcc000000);  // (137: read over the game)
        view.setText(ZaxLang.t(s));  // (137: in English too)
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }
    private ImageView icon(String kind, int color, int size, boolean struck) {
        ImageView v = new ImageView(activity);
        Drawable d = ZaxRedIconos.icono(kind, color, dp(size), struck);
        v.setImageDrawable(d);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return v;
    }
    private TextView pill(String label) {
        TextView b = text(label, 12, INK);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xd9000000);  // (0.0.5c, Zax: «cuadros transparentes oscurécelos»)
        g.setStroke(dp(1), INK);
        g.setCornerRadius(0);
        b.setBackground(g);
        return b;
    }
    private TextView button(LinearLayout parent, String label) {
        TextView b = pill(label);
        b.setTextSize(13);
        parent.addView(b, margins(-1, -2, 0, dp(6), 0, dp(2)));
        return b;
    }
    private Switch toggle(LinearLayout parent, String label, String help) {
        Switch s = new Switch(activity);
        s.setText(label);
        s.setTextColor(INK);
        s.setTextSize(14);
        parent.addView(s, margins(-1, -2, 0, dp(6), 0, 0));
        parent.addView(text(help, 12, FAINT));
        return s;
    }
    private EditText field(LinearLayout parent, String hint, int type, int limit) {
        EditText e = new EditText(activity);
        e.setSingleLine();
        e.setInputType(type);
        e.setHint(ZaxLang.t(hint));
        e.setTextSize(14);
        e.setTextColor(INK);
        e.setHintTextColor(FAINT);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        parent.addView(e);
        return e;
    }
    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(activity);
        r.setOrientation(LinearLayout.HORIZONTAL);
        parent.addView(r);
        return r;
    }
    private static LinearLayout.LayoutParams margins(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }
    private static LinearLayout.LayoutParams margins(int w, int h, int l, int t, int r, int b, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(l, t, r, b);
        return p;
    }

    /** (0.2.0-beta 140, Zax: «en inglés y español, no te olvides de nada») The engine's room texts come in Spanish, with a
     *  room's or a server's name inside: in English they are turned here, so the engine does not need compiling again. */
    static String engineText(String s) {
        if (s == null || s.isEmpty() || !ZaxLang.english()) return s == null ? "" : s;
        if (s.startsWith("Entrando en ") && s.endsWith("…")) return "Joining " + s.substring(12, s.length() - 1) + "…";
        if (s.startsWith("Abriendo tu sala en ") && s.endsWith("…")) return "Opening your room on " + s.substring(20, s.length() - 1) + "…";
        if (s.startsWith("Tu sala está abierta en ") && s.endsWith(". Los jugadores del port la ven y entran."))
            return "Your room is open on " + s.substring(24, s.length() - 41) + ". The port's players see it and join.";
        if (s.startsWith("En ")) return "In " + s.substring(3);
        return ZaxLang.t(s);
    }
}
