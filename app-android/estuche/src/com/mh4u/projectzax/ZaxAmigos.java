// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** (0.2.0-beta 137, Zax's online as approved on 1-12-2026: docs/propuestas/2026-12-01-online-*.png) The friends, their
 *  requests and messages, and the inbox. There is no server of the port's own: a friend is a nickname kept on this phone;
 *  where a friend is comes from the servers' room lists (the nicknames each room gives); a request or a message goes
 *  through the room's chat as a marked line (U+2063 "zx:", zax_sala.h: the chat, its button and the notices hide it),
 *  so it reaches a friend when both are in the same room. Until then it waits in the outbox on this phone. */
final class ZaxAmigos {
    private ZaxAmigos() {}

    static final String MARK = "⁣zx:";
    private static final String PREFS = "zax-amigos";
    private static final int INBOX_MAX = 60, OUTBOX_MAX = 30;

    // ---- the lists, in their own preferences ----------------------------------------------------------------------

    private static SharedPreferences p(Context c) { return c.getSharedPreferences(PREFS, 0); }
    private static JSONArray list(Context c, String key) {
        try { return new JSONArray(p(c).getString(key, "[]")); } catch (JSONException e) { return new JSONArray(); }
    }
    private static void save(Context c, String key, JSONArray a) { p(c).edit().putString(key, a.toString()).apply(); }

    /** The friends' nicknames, in the order they were added. */
    static List<String> friends(Context c) {
        JSONArray a = list(c, "amigos");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        return out;
    }
    static boolean isFriend(Context c, String nick) {
        for (String f : friends(c)) if (f.equalsIgnoreCase(nick)) return true;
        return false;
    }
    static void addFriend(Context c, String nick) {
        if (nick == null || nick.trim().isEmpty() || isFriend(c, nick)) return;
        JSONArray a = list(c, "amigos");
        a.put(nick.trim());
        save(c, "amigos", a);
    }
    static void removeFriend(Context c, String nick) {
        JSONArray a = list(c, "amigos"), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!a.optString(i).equalsIgnoreCase(nick)) out.put(a.optString(i));
        save(c, "amigos", out);
    }

    /** The inbox, newest first: {"k": "sol"|"msg"|"ok"|"sala", "de", "t", "at", "visto"}. */
    static JSONArray inbox(Context c) { return list(c, "bandeja"); }
    static int unread(Context c) {
        JSONArray a = inbox(c);
        int n = 0;
        for (int i = 0; i < a.length(); i++) if (!a.optJSONObject(i).optBoolean("visto")) n++;
        return n;
    }
    static void markRead(Context c) {
        JSONArray a = inbox(c);
        try { for (int i = 0; i < a.length(); i++) a.getJSONObject(i).put("visto", true); } catch (JSONException ignored) {}
        save(c, "bandeja", a);
    }
    static void removeInbox(Context c, int index) {
        JSONArray a = inbox(c), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (i != index) out.put(a.opt(i));
        save(c, "bandeja", out);
    }
    static void notify(Context c, String kind, String from, String text) {
        JSONArray a = inbox(c), out = new JSONArray();
        try {
            // (a room's notice of the same friend replaces the earlier one)
            JSONObject n = new JSONObject().put("k", kind).put("de", from).put("t", text).put("at", System.currentTimeMillis()).put("visto", false);
            out.put(n);
            for (int i = 0; i < a.length() && out.length() < INBOX_MAX; i++) {
                JSONObject o = a.getJSONObject(i);
                if (kind.equals("sala") && o.optString("k").equals("sala") && o.optString("de").equalsIgnoreCase(from)) continue;
                if (kind.equals("sol") && o.optString("k").equals("sol") && o.optString("de").equalsIgnoreCase(from)) continue;
                out.put(o);
            }
        } catch (JSONException ignored) {}
        save(c, "bandeja", out);
    }

    // ---- what goes out through a room ------------------------------------------------------------------------------

    /** A request, an acceptance or a message for `to`: sent when both are in one room (sendWaiting). */
    static void queue(Context c, String kind, String to, String text) {
        JSONArray a = list(c, "salida");
        if (a.length() >= OUTBOX_MAX) return;
        try { a.put(new JSONObject().put("k", kind).put("para", to).put("t", text == null ? "" : text)); } catch (JSONException ignored) {}
        save(c, "salida", a);
    }
    static int waiting(Context c) { return list(c, "salida").length(); }

    /** In a room with `members`: the lines for the ones there go out now (ZaxChatBoton, every turn it is in a room). */
    static void sendWaiting(Context c, JSONArray members) {
        JSONArray a = list(c, "salida");
        if (a.length() == 0 || members == null) return;
        JSONArray left = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String to = o.optString("para");
            boolean there = false;
            for (int m = 0; m < members.length(); m++) if (members.optString(m).equalsIgnoreCase(to)) there = true;
            if (there && ZaxChat.sayMarked(MARK + o.optString("k") + ":" + to + (o.optString("t").isEmpty() ? "" : ":" + o.optString("t")))) continue;
            left.put(o);
        }
        save(c, "salida", left);
    }

    /** A marked line of the room's chat (ZaxChatBoton): for this phone's player when `to` is its nickname. */
    static void received(Context c, String me, String from, String line) {
        if (line == null || !line.startsWith(MARK) || me == null || me.isEmpty()) return;
        String[] f = line.substring(MARK.length()).split(":", 3);
        if (f.length < 2 || !f[1].equalsIgnoreCase(me) || from.equalsIgnoreCase(me)) return;
        switch (f[0]) {
            case "sol":
                if (isFriend(c, from)) queue(c, "ok", from, "");
                else notify(c, "sol", from, from + " quiere ser tu amigo");
                break;
            case "ok":
                addFriend(c, from);
                notify(c, "ok", from, from + " aceptó tu solicitud");
                break;
            case "msg":
                if (f.length > 2) notify(c, "msg", from, f[2]);
                break;
            case "inv": {  // (137) a friend's room: "name|address"
                if (f.length < 3) break;
                int bar = f[2].lastIndexOf('|');
                if (bar <= 0) break;
                notify(c, "inv", from, from + " te invita a «" + f[2].substring(0, bar) + "»");
                JSONArray a = inbox(c);
                try { if (a.length() > 0) a.getJSONObject(0).put("addr", f[2].substring(bar + 1)); } catch (JSONException ignored) {}
                save(c, "bandeja", a);
                break;
            }
            default:
                break;
        }
    }

    // ---- where friends are -----------------------------------------------------------------------------------------

    /** A friend's place from the network's state (ZaxNetworkPanel's snapshot): "" when not seen, else the room's name. */
    static String where(JSONObject d, String friend) {
        if (d == null) return "";
        JSONArray members = d.optJSONArray("members");
        for (int i = 0; members != null && i < members.length(); i++)
            if (members.optString(i).equalsIgnoreCase(friend)) return d.optString("room", "tu sala");
        JSONArray servers = d.optJSONArray("servers");
        for (int s = 0; servers != null && s < servers.length(); s++) {
            JSONArray rooms = servers.optJSONObject(s).optJSONArray("rooms");
            for (int r = 0; rooms != null && r < rooms.length(); r++) {
                JSONObject room = rooms.optJSONObject(r);
                JSONArray players = room.optJSONArray("players");
                for (int k = 0; players != null && k < players.length(); k++)
                    if (players.optString(k).equalsIgnoreCase(friend)) return room.optString("name");
            }
        }
        return "";
    }
    /** The address of the room a friend is in ("" when not in a listed room). */
    static String roomOf(JSONObject d, String friend) {
        JSONArray servers = d == null ? null : d.optJSONArray("servers");
        for (int s = 0; servers != null && s < servers.length(); s++) {
            JSONArray rooms = servers.optJSONObject(s).optJSONArray("rooms");
            for (int r = 0; rooms != null && r < rooms.length(); r++) {
                JSONObject room = rooms.optJSONObject(r);
                JSONArray players = room.optJSONArray("players");
                for (int k = 0; players != null && k < players.length(); k++)
                    if (players.optString(k).equalsIgnoreCase(friend)) return room.optString("addr");
            }
        }
        return "";
    }
    /** A notice in the inbox the first time a friend is seen in a room (and again in another). */
    static void watch(Context c, JSONObject d) {
        SharedPreferences sp = p(c);
        SharedPreferences.Editor e = sp.edit();
        boolean changed = false;
        for (String f : friends(c)) {
            String place = where(d, f), key = "visto_" + f.toLowerCase(Locale.ROOT);
            if (!place.isEmpty() && !place.equals(sp.getString(key, ""))) {
                notify(c, "sala", f, f + " está en «" + place + "»");
                e.putString(key, place);
                changed = true;
            } else if (place.isEmpty() && sp.contains(key)) {
                e.remove(key);
                changed = true;
            }
        }
        if (changed) e.apply();
    }
}
