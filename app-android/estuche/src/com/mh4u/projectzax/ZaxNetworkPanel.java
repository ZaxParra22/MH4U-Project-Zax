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
    private static final String[] SECTIONS = {"Servidores", "Salas", "Amigos", "Bandeja"};
    private static final String[] SECTION_ICONS = {"hub", "sala", "personas", "campana"};
    private final TextView[] navItems = new TextView[4];
    private final LinearLayout[] sections = new LinearLayout[4];
    private LinearLayout side;
    private View sideScroll;
    private int section;
    private int roomsTab;           // Salas: 0 active, 1 friends', 2 mine
    private String chosenRoom = ""; // Salas: the room shown at the right (its address)
    private JSONObject last;        // the last state read
    private String roomsKey = "", friendsKey = "", inboxKey = "";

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

        LinearLayout head = row(body);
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

        // (137) the columns: the sections, the list, the detail
        LinearLayout columns = new LinearLayout(a);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(columns, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout nav = new LinearLayout(a);
        nav.setOrientation(LinearLayout.VERTICAL);
        nav.setPadding(0, dp(4), dp(8), 0);
        columns.addView(nav, new LinearLayout.LayoutParams(dp(150), -1));
        ScrollView scroll = new ScrollView(a);
        columns.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        ScrollView sideView = new ScrollView(a);
        side = new LinearLayout(a);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(dp(10), dp(4), 0, 0);
        sideView.addView(side);
        sideScroll = sideView;
        columns.addView(sideView, new LinearLayout.LayoutParams(dp(250), -1));
        onlineOnly = new LinearLayout(a);
        onlineOnly.setOrientation(LinearLayout.VERTICAL);
        content.addView(onlineOnly);
        sections[0] = onlineOnly;
        for (int i = 1; i < 4; i++) {
            sections[i] = new LinearLayout(a);
            sections[i].setOrientation(LinearLayout.VERTICAL);
            sections[i].setVisibility(View.GONE);
            content.addView(sections[i]);
        }
        for (int i = 0; i < 4; i++) {
            final int index = i;
            TextView item = text(SECTIONS[i], 15, SECONDARY);
            item.setPadding(dp(10), dp(9), dp(10), dp(9));
            item.setCompoundDrawablePadding(dp(8));
            item.setOnClickListener(v -> choose(index));
            nav.addView(item, margins(-1, -2, 0, 0, 0, dp(4)));
            navItems[i] = item;
        }

        // «Jugar en línea»
        playButton = new LinearLayout(a);
        playButton.setOrientation(LinearLayout.HORIZONTAL);
        playButton.setGravity(Gravity.CENTER_VERTICAL);
        playButton.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable white = new GradientDrawable();
        white.setColor(INK);
        white.setCornerRadius(dp(12));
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
        LinearLayout nameRow = row(onlineOnly);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        nameRow.addView(text("Tu nombre", 13, SECONDARY));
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
        dialog.setContentView(body);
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
        choose(activity.getSharedPreferences("zax-red", 0).getInt("section", 0));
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
        onlineOnly.setVisibility(on ? View.VISIBLE : View.GONE);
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
                    card("sala", "Lista pública de salas", "No responde ahora · revisa tu conexión · " + l.optString("id"), -1, Integer.MIN_VALUE,
                         "Reintentar", () -> send(11, 0, ""));
            }
            lanServer(lan, d.getString("lan"));
            addServer();
        }
        // (137) the other sections and the left column's count
        last = d;
        ZaxAmigos.watch(activity, d);
        renderSection(false);
        paintNav();
    }

    // ---- a server's row and its rooms -------------------------------------------------------------------------------

    private LinearLayout card(String kind, String name, String sub, int people, int ping, String action, Runnable onAction) {
        LinearLayout c = new LinearLayout(activity);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(ZaxVeil.card(activity, false));  // (138: an even box; no fade)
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
        section = Math.max(0, Math.min(3, index));
        activity.getSharedPreferences("zax-red", 0).edit().putInt("section", section).apply();
        for (int i = 0; i < 4; i++) sections[i].setVisibility(i == section ? View.VISIBLE : View.GONE);
        if (section == 3) ZaxAmigos.markRead(activity);
        sideScroll.setVisibility(section == 1 || section == 2 ? View.VISIBLE : View.GONE);
        renderSection(true);
        paintNav();
    }

    private void paintNav() {
        int unread = ZaxAmigos.unread(activity);
        for (int i = 0; i < 4; i++) {
            boolean on = i == section;
            TextView t = navItems[i];
            t.setText(i == 3 && unread > 0 ? ZaxLang.t(SECTIONS[i]) + "   " + unread : ZaxLang.t(SECTIONS[i]));
            t.setTextColor(on ? 0xff000000 : SECONDARY);
            t.setTypeface(Typeface.DEFAULT, on ? Typeface.BOLD : Typeface.NORMAL);
            t.setCompoundDrawablesRelativeWithIntrinsicBounds(ZaxRedIconos.icono(SECTION_ICONS[i], on ? 0xff000000 : SECONDARY, dp(18), false), null, null, null);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(10));
            g.setColor(on ? INK : 0x00000000);
            t.setBackground(g);
        }
    }

    private static int pingColour(int ms) {
        return ms < 0 ? FAINT : ms <= 120 ? ZaxRedIconos.VERDE : ms <= 250 ? ZaxRedIconos.AMARILLO : ZaxRedIconos.ROJO;
    }

    private void renderSection(boolean force) {
        if (last == null) return;
        try {
            if (section == 1) {
                String key = String.valueOf(last.optJSONArray("servers")) + last.optJSONArray("hubservers") + roomsTab + chosenRoom
                    + last.optBoolean("hosting") + last.optString("room") + ZaxAmigos.friends(activity);
                if (force || !key.equals(roomsKey)) { roomsKey = key; renderRooms(); }
            } else if (section == 2) {
                String key = String.valueOf(last.optJSONArray("servers")) + last.optJSONArray("members") + ZaxAmigos.friends(activity)
                    + ZaxAmigos.inbox(activity) + nick.getText();
                if (force || !key.equals(friendsKey)) { friendsKey = key; renderFriends(); }
            } else if (section == 3) {
                String key = String.valueOf(ZaxAmigos.inbox(activity));
                if (force || !key.equals(inboxKey)) { inboxKey = key; renderInbox(sections[3], 60); }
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
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xd9000000, 0x99000000});
            g.setCornerRadius(dp(10));
            g.setStroke(dp(2), INK);
            c.setBackground(g);
        } else {
            c.setBackground(ZaxVeil.card(activity, false));  // (138)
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
        g.setCornerRadius(dp(10));
        b.setBackground(g);
        return b;
    }
    private void heading(LinearLayout parent, String title, String sub) {
        TextView t = text(title, 19, INK);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        parent.addView(t);
        if (!sub.isEmpty()) parent.addView(text(sub, 12, FAINT));
    }

    // Salas: every listed room in one list (active, with friends, mine), the chosen one's people at the right
    private void renderRooms() throws JSONException {
        LinearLayout l = sections[1];
        l.removeAllViews();
        heading(l, "Salas", "Las salas de todos los servidores, con su gente y su ping.");
        LinearLayout bar = row(l);
        bar.setPadding(0, dp(8), 0, dp(6));
        TextView create = whiteButton("+ Crear sala");
        create.setOnClickListener(v -> createRoom());
        bar.addView(create);
        String[] tabs = {"Activas", "De amigos", "Mis salas"};
        for (int i = 0; i < 3; i++) {
            final int index = i;
            TextView t = i == roomsTab ? whiteButton(tabs[i]) : pill(tabs[i]);
            t.setOnClickListener(v -> { roomsTab = index; roomsKey = ""; renderSection(true); });
            bar.addView(t, margins(-2, -2, dp(8), 0, 0, 0));
        }
        java.util.List<String> friends = ZaxAmigos.friends(activity);
        JSONObject chosen = null;
        int shown = 0;
        if (roomsTab == 2) {
            if (last.optBoolean("hosting")) {
                LinearLayout c = box(l, true);
                c.addView(icon("sala", INK, 26, false));
                JSONArray inside = last.optJSONArray("members");
                names(c, last.optString("room"), "Tu sala está abierta · " + (inside == null ? 0 : inside.length()) + " dentro");
                shown++;
            }
            if (shown == 0) l.addView(text("No tienes una sala abierta. «Crear sala» abre una en este teléfono.", 13, SECONDARY));
        } else {
            JSONArray servers = last.optJSONArray("servers");
            for (int s = 0; servers != null && s < servers.length(); s++) {
                JSONObject server = servers.getJSONObject(s);
                JSONArray rooms = server.getJSONArray("rooms");
                int ping = server.optInt("ping", -1);
                for (int r = 0; r < rooms.length(); r++) {
                    final JSONObject room = rooms.getJSONObject(r);
                    JSONArray players = room.optJSONArray("players");
                    int withFriends = 0;
                    for (int k = 0; players != null && k < players.length(); k++)
                        for (String f : friends) if (f.equalsIgnoreCase(players.optString(k))) withFriends++;
                    if (roomsTab == 1 && withFriends == 0) continue;
                    if (roomsTab == 0 && room.optInt("people") == 0 && withFriends == 0) continue;
                    final String addr = room.getString("addr");
                    boolean isChosen = addr.equals(chosenRoom);
                    if (isChosen) chosen = room;
                    LinearLayout c = box(l, isChosen);
                    c.addView(icon(room.optBoolean("lock") ? "candado" : "sala", INK, 24, false));
                    int people = room.optInt("people"), slots = room.optInt("slots");
                    String sub = people + (slots > 0 ? "/" + slots : "") + " cazadores" + (withFriends > 0 ? " · " + withFriends + (withFriends == 1 ? " amigo" : " amigos") + " dentro" : "")
                        + (room.optInt("ours") > 0 ? " · " + room.optInt("ours") + " con tu juego" : "");
                    names(c, room.getString("name"), sub);
                    c.addView(pingText(ping), margins(-2, -2, 0, 0, dp(8), 0));
                    boolean full = slots > 0 && people >= slots;
                    TextView state = text(full ? "Llena" : !room.optBoolean("ok") ? "Otro juego" : withFriends > 0 ? "Amigos" : "Abierta", 12,
                        full || !room.optBoolean("ok") ? ZaxRedIconos.ROJO : ZaxRedIconos.VERDE);
                    c.addView(state);
                    c.setOnClickListener(v -> { chosenRoom = addr; roomsKey = ""; renderSection(true); });
                    shown++;
                }
            }
            if (shown == 0)
                l.addView(text(roomsTab == 1 ? "Ninguno de tus amigos está en una sala de las listas ahora." : "No hay salas con gente ahora. Puedes crear la tuya.", 13, SECONDARY));
        }
        // the right column
        side.removeAllViews();
        if (chosen == null) {
            side.addView(text("Toca una sala para ver quién está y entrar.", 13, FAINT));
            return;
        }
        final JSONObject room = chosen;
        heading(side, room.getString("name"), room.optInt("people") + (room.optInt("slots") > 0 ? " de " + room.optInt("slots") : "") + " cazadores");
        JSONArray players = room.optJSONArray("players");
        for (int k = 0; players != null && k < players.length(); k++) {
            final String who = players.getString(k);
            LinearLayout r = row(side);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(6), 0, dp(6));
            boolean friend = ZaxAmigos.isFriend(activity, who);
            TextView n = text(who + (friend ? "  · amigo" : ""), 14, friend ? ZaxRedIconos.VERDE : INK);
            r.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
            if (!friend && !who.equalsIgnoreCase(nick.getText().toString().trim())) {
                TextView add = pill("Añadir");
                add.setOnClickListener(v -> requestFriend(who));
                r.addView(add);
            }
        }
        boolean full = room.optInt("slots") > 0 && room.optInt("people") >= room.optInt("slots");
        if (!room.optBoolean("ok")) {  // (171) it can be entered; this says what to expect there
            String game = room.optString("game");
            side.addView(text("Sala de otro juego" + (game.isEmpty() ? "" : ": " + game) + ". Ahí solo te encuentras con quien también juegue el tuyo.", 12, FAINT));
        }
        if (!full) {
            TextView enter = whiteButton("Entrar");
            final String addr = room.getString("addr");
            enter.setOnClickListener(v -> { if (room.optBoolean("lock")) askPassword(addr); else send(9, 0, addr); });
            side.addView(enter, margins(-2, -2, 0, dp(10), 0, 0));
        }
    }

    // Amigos: the friends, where each one is, their requests; the inbox's last notices at the right
    private void renderFriends() throws JSONException {
        LinearLayout l = sections[2];
        l.removeAllViews();
        String me = nick.getText().toString().trim();
        heading(l, "Amigos", "Tu apodo: " + (me.isEmpty() ? "sin escribir (en Servidores)" : me) + ". Tus amigos te encuentran por él.");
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
        if (l == sections[3]) {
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
        g.setStroke(dp(1), INK);
        g.setCornerRadius(dp(14));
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
        e.setHint(hint);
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
