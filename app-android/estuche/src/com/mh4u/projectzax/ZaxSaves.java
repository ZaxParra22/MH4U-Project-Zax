// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.DocumentsContract;
import org.json.JSONObject;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.io.RandomAccessFile;

/**
 * Partidas (0.4.35): the game's save and its copies, for the menu's Partidas › Datos de guardado › Gestionar partidas.
 *
 * The save in use is the engine's own (Store.active: user/sdmc/…, the system file, the hunters' user1..user3 and the
 * extra data). Its copies are SaveFolder's save_backups/<date>-<what>/<title>/{data, 00000001.metadata, extdata}, the
 * same folders the base app's import keeps; each may carry zax-partida.json (its name, description and kind) and
 * icono.png. The save in use keeps its own in partidas/actual.json and partidas/actual.png; partidas/escena.png is the
 * scene taken as the panel opens (the icon of the save in use until the player picks one).
 *
 * The game holds its save while it runs and writes it again when it saves, so nothing replaces the save in use while it
 * runs: Restaurar and the deletion of the save in use are written to partidas/pendiente.json and done by applyPending
 * before the game starts again (ValHabarRuntime.prepare), the save in use copied first ("Antes de restaurar", "Antes de
 * borrar"). What happened is left in partidas/aviso.txt for the panel to say.
 */
final class ZaxSaves {
    /**
     * Where the engine keeps the save, and how a save moves between folders. The places are the console's own (Azahar's
     * sdmc/ inside the user folder: each title's save in title/00040000/<title>/data/00000001, its format record beside
     * it, its extra data in extdata/00000000/<extdata id>). The moving is ours: a whole save is copied beside the target
     * first, each file written in full and synced under a passing name, then every part of every title is put in place
     * with one rename, the old part kept aside until all are in; a failure puts back what was there.
     */
    static final class Store {
        /** USA and Europe: the title (the program id's low half) and the folder of its extra data. */
        private static final String[][] GAMES = {{"00126300", "00001263"}, {"00126100", "00001261"}};
        static final String[] TITLES = {GAMES[0][0], GAMES[1][0]};
        static final String[] FILES = {"system", "user1", "user2", "user3"};  // (the system file, then the hunters)
        static final String ZEROS = String.format(Locale.ROOT, "%032d", 0);
        private static final String STAGED = ".mh4u-incoming", ASIDE = ".mh4u-old", PASSING = ".mh4u-copy";
        private Store() {}

        static File active(Context c) { return new File(ZaxCarpetas.motor(c), "user"); }
        static File backups(Context c) { return new File(ZaxCarpetas.motor(c), "save_backups"); }
        private static File under(File base, String... names) {
            for (String n : names) base = new File(base, n);
            return base;
        }
        static File sdmc(File root) { return under(root, "sdmc", "Nintendo 3DS", ZEROS, ZEROS); }
        private static File titleData(File root, String t) { return under(sdmc(root), "title", "00040000", t, "data"); }
        static File dataDir(File root, String t) { return new File(titleData(root, t), "00000001"); }
        static File metaFile(File root, String t) { return new File(titleData(root, t), "00000001.metadata"); }
        static File extDir(File root, String t) {
            String folder = GAMES[0][1];
            for (String[] g : GAMES) if (g[0].equals(t)) folder = g[1];
            return under(sdmc(root), "extdata", "00000000", folder);
        }

        /** The game the engine runs (USA 00126300, Europe 00126100): its exheader's program id, else the title with a save. */
        static String gameTitle(Context c) {
            String game = "";
            for (String line : ZaxCarpetas.leer(new File(ZaxCarpetas.motor(c), "launch.txt")).split("\n")) if (line.startsWith("game=")) game = line.substring(5).trim();
            for (File exheader : new File[] {new File(game, "exheader.bin"), new File(c.getFilesDir(), "game/exheader.bin")}) {
                String title = titleIn(exheader);
                if (title != null) return title;
            }
            for (String t : TITLES) if (new File(dataDir(active(c), t), FILES[0]).isFile()) return t;
            return TITLES[0];
        }

        /** The known title an exheader is for (the program id at 0x200 is 0004000x:<title>); null otherwise. */
        static String titleIn(File exheader) {
            byte[] head = new byte[0x208];
            try (DataInputStream in = new DataInputStream(new FileInputStream(exheader))) {
                in.readFully(head);
            } catch (IOException shortOrAbsent) {
                return null;
            }
            long program = ByteBuffer.wrap(head, 0x200, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
            String title = String.format(Locale.ROOT, "%08x", (int) program);
            boolean game = ((int) (program >>> 32) | 0xE) == 0x0004000E;  // (0x00040000 the game, 0x0004000E its update)
            return game && Arrays.asList(TITLES).contains(title) ? title : null;
        }

        static final class Info { boolean valid; long time; int hunters; }

        /** A title's save folder: how many hunters it holds and the newest time among the system file and theirs. */
        static final class Hunters {
            final int count;
            final long newest;
            private Hunters(int count, long newest) { this.count = count; this.newest = newest; }
            static Hunters in(File data) {
                int count = 0;
                long newest = new File(data, FILES[0]).lastModified();
                for (int i = 1; i < FILES.length; i++) {
                    File hunter = new File(data, FILES[i]);
                    if (hunter.length() <= 0) continue;
                    count++;
                    newest = Math.max(newest, hunter.lastModified());
                }
                return new Hunters(count, newest);
            }
        }

        static Info describe(File root) {
            Info info = new Info();
            for (String t : TITLES) {
                File data = dataDir(root, t);
                if (new File(data, FILES[0]).length() != SYSTEM_SIZE) continue;
                Hunters h = Hunters.in(data);
                info.valid = true;
                info.hunters += h.count;
                info.time = Math.max(info.time, h.newest);
            }
            return info;
        }

        /** The three parts of a title's save: where each lives, and its name staged (copySave) and kept (backup). */
        private enum Part {
            DATA("data", "data"), META("meta", "00000001.metadata"), EXTRA("extdata", "extdata");
            final String staged, kept;
            Part(String staged, String kept) { this.staged = staged; this.kept = kept; }
            File in(File root, String t) { return this == DATA ? dataDir(root, t) : this == META ? metaFile(root, t) : extDir(root, t); }
            boolean there(File f) { return this == META ? f.isFile() : f.isDirectory(); }
        }

        /** The save of one root into another, staged in <to>/.mh4u-incoming and renamed in: never a mix of two saves. */
        static void copySave(File from, File to) throws IOException {
            File staged = new File(to, STAGED), aside = new File(to, ASIDE);
            deleteTree(staged);
            deleteTree(aside);
            List<String> moving = new ArrayList<>();
            for (String t : TITLES) if (new File(dataDir(from, t), FILES[0]).isFile()) moving.add(t);
            for (String t : moving)
                for (Part part : Part.values())
                    if (part.there(part.in(from, t))) copyTree(part.in(from, t), under(staged, t, part.staged));
            for (String t : moving)
                for (Part part : Part.values()) {
                    File ready = under(staged, t, part.staged);
                    if (ready.exists()) putInPlace(ready, part.in(to, t), under(aside, t, part.staged));
                }
            deleteTree(staged);
            deleteTree(aside);
        }

        /** `ready` where `place` is; what was there goes aside first, and comes back if the rename fails. */
        private static void putInPlace(File ready, File place, File aside) throws IOException {
            makeFolder(place.getParentFile());
            boolean setAside = false;
            if (place.exists()) {
                makeFolder(aside.getParentFile());
                try { Files.move(place.toPath(), aside.toPath()); }
                catch (IOException e) { throw new IOException("no se pudo apartar " + place, e); }
                setAside = true;
            }
            try {
                Files.move(ready.toPath(), place.toPath());
            } catch (IOException e) {
                if (setAside) Files.move(aside.toPath(), place.toPath());
                throw new IOException("no se pudo colocar " + place, e);
            }
        }

        private static void makeFolder(File dir) throws IOException {
            if (dir == null || dir.isDirectory()) return;
            try { Files.createDirectories(dir.toPath()); }
            catch (IOException e) { throw new IOException("no se pudo crear " + dir, e); }
        }

        /** A file, or a folder with all it holds, copied with copyChecked. */
        static void copyTree(File from, File to) throws IOException {
            if (!from.isDirectory()) {
                copyChecked(from, to);
                return;
            }
            final Path source = from.toPath(), target = to.toPath();
            Files.walkFileTree(source, new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                    makeFolder(target.resolve(source.relativize(dir).toString()).toFile());
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    copyChecked(file.toFile(), target.resolve(source.relativize(file).toString()).toFile());
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path file, IOException e) throws IOException {
                    throw new IOException("no se pudo leer " + file, e);
                }
            });
        }

        /** One file: written whole under a passing name and synced, renamed over `dst`, then given the source's time. */
        static void copyChecked(File src, File dst) throws IOException {
            makeFolder(dst.getParentFile());
            Path passing = dst.toPath().resolveSibling(dst.getName() + PASSING);
            try {
                long size;
                try (FileChannel in = FileChannel.open(src.toPath(), StandardOpenOption.READ);
                     FileChannel out = FileChannel.open(passing, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                                                        StandardOpenOption.TRUNCATE_EXISTING)) {
                    size = in.size();
                    for (long done = 0; done < size; ) done += in.transferTo(done, size - done, out);
                    out.force(true);
                }
                if (Files.size(passing) != size) throw new IOException("copia incompleta");
                Files.move(passing, dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                Files.deleteIfExists(passing);
                throw new IOException("no se pudo reemplazar " + dst, e);
            }
            dst.setLastModified(src.lastModified());
        }

        /** Gone, with all it holds, as far as it can be; links are removed, never followed. */
        static void deleteTree(File f) {
            try {
                Files.walkFileTree(f.toPath(), new SimpleFileVisitor<Path>() {
                    @Override public FileVisitResult visitFile(Path p, BasicFileAttributes attrs) { quietly(p); return FileVisitResult.CONTINUE; }
                    @Override public FileVisitResult visitFileFailed(Path p, IOException e) { quietly(p); return FileVisitResult.CONTINUE; }
                    @Override public FileVisitResult postVisitDirectory(Path d, IOException e) { quietly(d); return FileVisitResult.CONTINUE; }
                });
            } catch (IOException ignored) {  // (what could not go stays; the next copy starts by trying again)
            }
        }
        private static void quietly(Path p) {
            try { Files.deleteIfExists(p); } catch (IOException ignored) { }
        }

        /** A copy of the save of root in save_backups/<date>-<what>/<title>/{data, 00000001.metadata, extdata}. */
        static File backup(Context c, File root, String what) throws IOException {
            File keep = newCopyFolder(c, what);
            for (String t : TITLES) {
                if (!dataDir(root, t).isDirectory()) continue;
                for (Part part : Part.values())
                    if (part.there(part.in(root, t))) copyTree(part.in(root, t), under(keep, t, part.kept));
            }
            if (!keep.isDirectory()) throw new IOException("No hay partida que copiar.");
            return keep;
        }
    }

    static final String ACTIVE = "actual";
    static final int SYSTEM_SIZE = 512, USER_SIZE = 81408, USER_MAX = 512 * 1024;
    // the save archive's format record (as the base app's SaveActivity writes it for MH4U)
    private static final byte[] METADATA = {0, 0, 4, 0, 0, 0, 0, 0, 4, 0, 0, 0, 1, 0, 0, 0};

    /** One save: the one in use (id "actual") or a copy (id: its folder's name in save_backups). */
    static final class Entry {
        String id = "", name = "", description = "", kind = "";
        long time, bytes;
        int hunters;
        boolean active, valid;
        File folder, icon;
    }

    private ZaxSaves() {}

    static File root(Context c) { return new File(ZaxCarpetas.motor(c), "partidas"); }
    static File scene(Context c) { return new File(root(c), "escena.png"); }
    private static File pendingFile(Context c) { return new File(root(c), "pendiente.json"); }
    static File noticeFile(Context c) { return new File(root(c), "aviso.txt"); }

    // ---- reading
    static List<Entry> list(Context c) throws IOException {
        List<Entry> out = new ArrayList<>();
        out.add(describeActive(c));
        File[] copies = Store.backups(c).listFiles(File::isDirectory);
        if (copies != null) {
            Arrays.sort(copies, (a, b) -> b.getName().compareTo(a.getName()));
            for (File copy : copies) {
                Entry e = describeCopy(copy);
                if (e.valid) out.add(e);
            }
        }
        return out;
    }

    static Entry describeActive(Context c) {
        Entry e = new Entry();
        e.id = ACTIVE;
        e.active = true;
        e.folder = Store.active(c);
        Store.Info info = Store.describe(e.folder);
        e.valid = info.valid;
        e.hunters = info.hunters;
        e.time = info.time;
        for (String t : Store.TITLES) {
            e.bytes += size(Store.dataDir(e.folder, t)) + size(Store.extDir(e.folder, t)) + size(Store.metaFile(e.folder, t));
        }
        JSONObject meta = readJson(new File(root(c), "actual.json"));
        e.name = meta.optString("nombre", "Partida principal");
        e.description = meta.optString("descripcion", "");
        e.kind = "EN USO";
        File chosen = new File(root(c), "actual.png");
        e.icon = chosen.isFile() ? chosen : scene(c).isFile() ? scene(c) : null;
        return e;
    }

    static Entry describeCopy(File copy) {
        Entry e = new Entry();
        e.id = copy.getName();
        e.folder = copy;
        for (String t : Store.TITLES) {
            File data = new File(copy, t + "/data");
            if (!data.isDirectory()) continue;
            Store.Hunters h = Store.Hunters.in(data);
            if (!new File(data, Store.FILES[0]).isFile() && h.count == 0) continue;
            e.valid = true;
            e.hunters += h.count;
            e.time = Math.max(e.time, h.newest);
        }
        e.bytes = size(copy);
        JSONObject meta = readJson(new File(copy, "zax-partida.json"));
        String what = copy.getName().replaceFirst("^\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}-?", "").replaceFirst("-\\d+$", "");
        e.kind = meta.optString("tipo", kindOf(what));
        e.name = meta.optString("nombre", defaultName(what));
        e.description = meta.optString("descripcion", "");
        long made = meta.optLong("hecha", 0);
        if (e.time == 0) e.time = made != 0 ? made : copy.lastModified();
        File icon = new File(copy, "icono.png");
        e.icon = icon.isFile() ? icon : null;
        return e;
    }

    /** The label of a copy made by the base app or by an older version (its folder's "what"). */
    static String kindOf(String what) {
        switch (what) {
            case "copia": return "COPIA";
            case "importada": return "IMPORTADA";
            case "import": case "dlc": case "antes-de-restaurar": case "antes-de-borrar": return "COPIA AUTOMÁTICA";
            default: return "COPIA";
        }
    }
    static String defaultName(String what) {
        switch (what) {
            case "import": return "Antes de importar";
            case "dlc": return "Antes del contenido extra";
            case "antes-de-restaurar": return "Antes de restaurar";
            case "antes-de-borrar": return "Antes de borrar";
            case "importada": return "Partida importada";
            default: return "Copia";
        }
    }

    static long size(File f) {
        if (f.isFile()) return f.length();
        long total = 0;
        File[] list = f.listFiles();
        if (list != null) for (File k : list) total += size(k);
        return total;
    }

    static JSONObject readJson(File f) {
        try { return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); }
        catch (Exception absent) { return new JSONObject(); }
    }

    /** The copy `id` (a folder of save_backups, nothing outside it). */
    static File copyFolder(Context c, String id) throws IOException {
        if (id == null || !id.matches("[0-9A-Za-z_.-]{1,96}") || id.startsWith(".")) throw new IOException("Copia no válida.");
        File dir = new File(Store.backups(c), id);
        if (!dir.getCanonicalFile().getParentFile().equals(Store.backups(c).getCanonicalFile()) || !dir.isDirectory())
            throw new IOException("La copia ya no existe.");
        return dir;
    }

    // ---- name, description, icon
    static void describe(Context c, String id, String name, String description) throws Exception {
        name = name.trim();
        if (name.isEmpty() || name.length() > 60) throw new IOException("El nombre debe tener entre 1 y 60 caracteres.");
        if (description.length() > 400) throw new IOException("La descripción admite hasta 400 caracteres.");
        File file = ACTIVE.equals(id) ? new File(root(c), "actual.json") : new File(copyFolder(c, id), "zax-partida.json");
        JSONObject meta = readJson(file);
        meta.put("nombre", name).put("descripcion", description);
        if (!ACTIVE.equals(id) && !meta.has("tipo")) meta.put("tipo", describeCopy(copyFolder(c, id)).kind);
        ZaxPackFiles.writeAtomic(file, meta.toString());
    }

    /** `picture` (a capture, the scene) becomes the icon of `id`; null takes the chosen one away. */
    static void setIcon(Context c, String id, File picture) throws IOException {
        File target = ACTIVE.equals(id) ? new File(root(c), "actual.png") : new File(copyFolder(c, id), "icono.png");
        if (picture == null) { Files.deleteIfExists(target.toPath()); return; }
        ZaxPackFiles.mkdir(target.getParentFile());
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        ZaxCarpetas.copiar(picture, tmp);
        if (!tmp.renameTo(target) && !(target.delete() && tmp.renameTo(target))) {
            tmp.delete();
            throw new IOException("No se pudo guardar el icono.");
        }
    }

    // ---- copies
    private static String stamp() { return new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date()); }

    static File newCopyFolder(Context c, String what) {
        File keep = new File(Store.backups(c), stamp() + "-" + what);
        for (int n = 2; keep.exists(); n++) keep = new File(Store.backups(c), stamp() + "-" + what + "-" + n);
        return keep;
    }

    private static void writeMeta(File copy, String name, String description, String kind) throws Exception {
        ZaxPackFiles.writeAtomic(new File(copy, "zax-partida.json"), new JSONObject().put("nombre", name)
            .put("descripcion", description).put("tipo", kind).put("hecha", System.currentTimeMillis()).toString());
    }

    /** A copy of the save in use as the game last wrote it, with the scene as its icon. */
    static Entry copyNow(Context c) throws Exception {
        Entry active = describeActive(c);
        if (!active.valid) throw new IOException("Todavía no hay partida guardada.");
        File keep = Store.backup(c, active.folder, "copia");
        writeMeta(keep, active.name, active.description, "COPIA");
        if (active.icon != null) setIcon(c, keep.getName(), active.icon);
        return describeCopy(keep);
    }

    static Entry duplicate(Context c, String id) throws Exception {
        File from = copyFolder(c, id);
        Entry source = describeCopy(from);
        File keep = newCopyFolder(c, "copia");
        Store.copyTree(from, keep);
        writeMeta(keep, source.name + " (copia)", source.description, "COPIA");
        return describeCopy(keep);
    }

    static void deleteCopy(Context c, String id) throws IOException {
        File dir = copyFolder(c, id);
        Store.deleteTree(dir);
        if (dir.exists()) throw new IOException("No se pudo borrar la copia.");
    }

    // ---- what waits for the next start
    /** {accion: restaurar|nueva, desde: the copy's id}, or null. */
    static JSONObject pending(Context c) {
        JSONObject p = readJson(pendingFile(c));
        return p.has("accion") ? p : null;
    }
    static void setPending(Context c, String action, String from) throws Exception {
        if (action == null) { Files.deleteIfExists(pendingFile(c).toPath()); return; }
        if ("restaurar".equals(action)) copyFolder(c, from);
        ZaxPackFiles.writeAtomic(pendingFile(c), new JSONObject().put("accion", action).put("desde", from == null ? "" : from).toString());
    }

    /**
     * Before the game starts (the launcher's process: the game isn't running): the pending change, if any. The save in
     * use is copied first; then a copy's save takes its place whole (Store.copySave: staged, then renamed in), or the
     * save is taken away for the game to start a new one. A failure leaves the save as it was. The result, for the panel,
     * goes to aviso.txt; null when nothing was pending.
     */
    static synchronized String applyPending(Context c) {
        String extra = applyExtra(c);  // (148: the event quests and DLC waiting)
        JSONObject p = pending(c);
        if (p == null) return extra;
        String action = p.optString("accion"), message;
        File active = Store.active(c), staged = new File(root(c), ".entrante");
        try {
            Entry before = describeActive(c);
            File kept = null;
            if (before.valid) {
                kept = Store.backup(c, active, "restaurar".equals(action) ? "antes-de-restaurar" : "antes-de-borrar");
                writeMeta(kept, "restaurar".equals(action) ? "Antes de restaurar" : "Antes de borrar", before.description,
                          "COPIA AUTOMÁTICA");
                if (before.icon != null) ZaxCarpetas.copiar(before.icon, new File(kept, "icono.png"));
            }
            if ("restaurar".equals(action)) {
                File from = copyFolder(c, p.optString("desde"));
                Entry source = describeCopy(from);
                Store.deleteTree(staged);
                int titles = 0;
                for (String t : Store.TITLES) {
                    File data = new File(from, t + "/data");
                    if (!data.isDirectory()) continue;
                    titles++;
                    Store.copyTree(data, Store.dataDir(staged, t));
                    File system = new File(Store.dataDir(staged, t), "system");
                    if (!system.isFile()) {  // (hunters brought without their system file take the current one's, as the base's import)
                        File mine = new File(Store.dataDir(active, t), "system");
                        if (!mine.isFile()) throw new IOException("a la copia le falta su archivo system");
                        Store.copyChecked(mine, system);
                    }
                    File meta = new File(from, t + "/00000001.metadata");
                    if (meta.isFile()) Store.copyChecked(meta, Store.metaFile(staged, t));
                    else if (Store.metaFile(active, t).isFile()) Store.copyChecked(Store.metaFile(active, t), Store.metaFile(staged, t));
                    else writeBytes(Store.metaFile(staged, t), METADATA);
                    if (new File(from, t + "/extdata").isDirectory()) Store.copyTree(new File(from, t + "/extdata"), Store.extDir(staged, t));
                }
                if (titles == 0) throw new IOException("la copia no tiene partida");
                Store.copySave(staged, active);
                ZaxPackFiles.writeAtomic(new File(root(c), "actual.json"), new JSONObject().put("nombre", source.name)
                    .put("descripcion", source.description).toString());
                if (source.icon != null) setIcon(c, ACTIVE, source.icon); else setIcon(c, ACTIVE, null);
                message = "Se restauró «" + source.name + "»." + (kept != null ? " La partida anterior quedó como copia «Antes de restaurar»." : "");
            } else if ("nueva".equals(action)) {
                for (String t : Store.TITLES) {
                    Store.deleteTree(Store.dataDir(active, t));
                    Store.deleteTree(Store.extDir(active, t));
                    Store.metaFile(active, t).delete();
                }
                Files.deleteIfExists(new File(root(c), "actual.json").toPath());
                Files.deleteIfExists(new File(root(c), "actual.png").toPath());
                message = "La partida en uso se quitó: el juego empieza una nueva." + (kept != null ? " La anterior quedó como copia «Antes de borrar»." : "");
            } else {
                message = null;
            }
        } catch (Exception e) {
            message = "No se aplicó el cambio de partida; la partida quedó como estaba: " + e.getMessage();
        } finally {
            Store.deleteTree(staged);
            try { Files.deleteIfExists(pendingFile(c).toPath()); } catch (IOException ignored) {}
        }
        if (extra != null && !extra.isEmpty()) message = message == null ? extra : extra + " " + message;
        if (message != null) ZaxCarpetas.escribirTexto(noticeFile(c), message);
        android.util.Log.i("MH4U", "partidas: " + message);
        return message;
    }

    private static void writeBytes(File f, byte[] bytes) throws IOException {
        ZaxPackFiles.mkdir(f.getParentFile());
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(bytes); }
    }

    // ---- import
    /** A save found in a folder: its hunters' folder, the title it says (or ""), the extra data's folder (or null). */
    static final class Found {
        File data, extdata;
        String title = "";
    }

    /** The save in `dir` (an emulator's user or sdmc folder, Checkpoint's or JKSM's backup, an export, loose files). */
    static Found find(File dir, String game) throws IOException {
        ArrayDeque<File> queue = new ArrayDeque<>();
        queue.add(dir);
        Found best = null;
        int seen = 0;
        while (!queue.isEmpty() && seen++ < 20000) {
            File d = queue.removeFirst();
            File[] kids = d.listFiles();
            if (kids == null) continue;
            if (holdsSave(d)) {
                Found f = new Found();
                f.data = d;
                f.title = titleIn(d.getPath());
                f.extdata = extdataFor(dir, d, f.title.isEmpty() ? game : f.title);
                if (best == null || newer(f.data, best.data)) best = f;
                continue;
            }
            Arrays.sort(kids);
            for (File k : kids) if (k.isDirectory() && !k.getName().startsWith(".") && !k.getName().equals("__MACOSX")) queue.addLast(k);
        }
        if (best == null) throw new IOException("No se encontró una partida de MH4U (system, user1, user2 o user3).");
        return best;
    }

    private static boolean newer(File a, File b) { return lastSaved(a) > lastSaved(b); }
    private static long lastSaved(File data) {
        long t = 0;
        for (String n : Store.FILES) t = Math.max(t, fileNamed(data, n) == null ? 0 : fileNamed(data, n).lastModified());
        return t;
    }

    /** The save's file `name` in dir, in any letter case. */
    static File fileNamed(File dir, String name) {
        File[] kids = dir.listFiles();
        if (kids != null) for (File k : kids) if (k.isFile() && k.getName().equalsIgnoreCase(name)) return k;
        return null;
    }

    static boolean holdsSave(File d) {
        File system = fileNamed(d, "system");
        boolean hunters = false;
        for (int u = 1; u <= 3; u++) {
            File f = fileNamed(d, "user" + u);
            hunters |= f != null && f.length() >= USER_SIZE && f.length() <= USER_MAX;
        }
        return hunters || (system != null && system.length() == SYSTEM_SIZE);
    }

    /** The title a path names (USA 00126300, Europe 00126100), or "". */
    static String titleIn(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        for (String t : Store.TITLES) if (p.contains(t) || p.contains(t.substring(4))) return t;
        if (p.contains("0011d700") || p.contains("000011d7")) return "0011d700";
        return "";
    }

    private static File extdataFor(File top, File data, String title) {
        String want = title.equals("00126100") ? "00001261" : "00001263";
        for (File d = data; d != null; d = d.getParentFile()) {
            File ext = new File(d, "extdata/00000000/" + want);
            if (ext.isDirectory()) return ext;
            File beside = new File(d, "extdata");
            if (beside.isDirectory() && !beside.equals(data) && new File(beside, "user").isDirectory()) return beside;
            if (d.equals(top)) break;
        }
        return null;
    }

    /**
     * The folder or ZIP the player chose with the browser becomes a copy ("IMPORTADA"): copied first into a private
     * folder (ZaxPackFiles.copy: local or granted folders, ZIPs), its save found and checked (a save works only in a
     * copy of the game of the same region), then laid out as a copy.
     */
    static Entry importChoice(Context c, Intent choice) throws Exception {
        File temp = new File(root(c), ".importando");
        Store.deleteTree(temp);
        ZaxPackFiles.mkdir(temp);
        File keep = null;
        try {
            String local = choice.getStringExtra("localPath");
            File source;
            if (choice.getBooleanExtra("directory", false) && local != null && !local.isEmpty()) {
                source = new File(local);  // (a folder of the device's storage: searched where it is, only the save copied)
            } else {
                ZaxPackFiles.copy(c, choice, temp);  // (a ZIP, or a folder granted through Android's documents)
                source = temp;
            }
            String game = Store.gameTitle(c);
            Found f = find(source, game);
            if (!f.title.isEmpty() && !f.title.equals(game))
                throw new IOException("Esta partida es de " + region(f.title) + " y tu juego es de " + region(game) + ": no se puede usar.");
            File system = fileNamed(f.data, "system");
            if (system != null && system.length() != SYSTEM_SIZE) throw new IOException("Su archivo system no es de MH4U.");
            for (int u = 1; u <= 3; u++) {
                File user = fileNamed(f.data, "user" + u);
                if (user != null && user.length() > 0 && (user.length() < USER_SIZE || user.length() > USER_MAX))
                    throw new IOException("El archivo user" + u + " está incompleto o no es de MH4U.");
            }
            keep = newCopyFolder(c, "importada");
            File data = new File(keep, game + "/data");
            for (String n : Store.FILES) {
                File src = fileNamed(f.data, n);
                if (src != null && src.length() > 0) Store.copyChecked(src, new File(data, n));
            }
            File meta = new File(f.data.getParentFile(), f.data.getName() + ".metadata");
            if (meta.isFile()) Store.copyChecked(meta, new File(keep, game + "/00000001.metadata"));
            if (f.extdata != null) Store.copyTree(f.extdata, new File(keep, game + "/extdata"));
            String name = choice.getStringExtra("name");
            writeMeta(keep, name == null || name.isEmpty() ? "Partida importada" : name.replaceFirst("(?i)\\.zip$", ""), "", "IMPORTADA");
            Entry e = describeCopy(keep);
            if (!e.valid) throw new IOException("La partida está vacía.");
            return e;
        } catch (Exception e) {
            if (keep != null) Store.deleteTree(keep);
            throw e;
        } finally {
            Store.deleteTree(temp);
        }
    }

    // ---- DLC and event quests (0.2.0-beta 148, Zax: «integra DLC y eventos de región USA y EUR al port»)
    /*
     * The player's own: the app brings none and downloads none. The event quests the game downloaded are files of its
     * extra data, quest1 to quest5 (extdata/00000000/00001263/user for the USA game, 00001261 Europe's); the DLC packs of
     * its shop are an add-on title of their own (0004008C00126300 USA, 0004008C00126100 Europe), read by the engine from
     * the save's sdmc in Azahar's layout (title/0004008c/<low>/content: its .tmd and its .app), decrypted, as the engine
     * reads nothing encrypted (mh4n fs/dlc_titles.h). Each goes where its region's game finds it, so whichever game the
     * player has (USA or Europe) has its own; the other region's stays beside it, unused (each game reads only its own).
     * They are found in a folder (an emulator's user folder or its sdmc, a console's copy of the extra data from
     * Checkpoint or JKSM, any folder with quest1… files or a title folder), a ZIP or a .cia of the DLC (decrypted), and
     * are put in place before the game starts again (applyExtra), the save in use copied first ("Antes del contenido
     * extra"). The engine's dlc_flags (on) has every save use the DLC installed.
     */
    static final String[] DLC_LOW = {"00126300", "00126100"};
    static final String[] EXT_ID = {"00001263", "00001261"};
    private static final long QUEST_MAX = 4L << 20, CIA_MAX = 2L << 30;
    static File extraStaging(Context c) { return new File(root(c), "contenido-pendiente"); }

    /** "usa", "eur" or "" from a path's names. */
    static String regionOfPath(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        if (p.contains("00001261") || p.contains("00126100")) return "eur";
        if (p.contains("00001263") || p.contains("00126300")) return "usa";
        return "";
    }
    private static int regionIndex(String r) { return "eur".equals(r) ? 1 : 0; }
    static String regionName(String r) { return "eur".equals(r) ? "Europa" : "EE. UU."; }

    /** What an import found and staged, for the panel. */
    static final class Extra {
        final int[] quests = new int[2], dlc = new int[2];
        final List<String> problems = new ArrayList<>();
        boolean any() { return quests[0] + quests[1] + dlc[0] + dlc[1] > 0; }
        String text() {
            StringBuilder b = new StringBuilder();
            for (int r = 0; r < 2; r++) {
                if (quests[r] + dlc[r] == 0) continue;
                if (b.length() > 0) b.append(' ');
                b.append(regionName(r == 0 ? "usa" : "eur")).append(": ");
                if (quests[r] > 0) b.append(quests[r]).append(quests[r] == 1 ? " archivo de misiones de evento" : " archivos de misiones de evento");
                if (quests[r] > 0 && dlc[r] > 0) b.append(" y ");
                if (dlc[r] > 0) b.append(dlc[r]).append(dlc[r] == 1 ? " contenido de DLC" : " contenidos de DLC");
                b.append('.');
            }
            return b.toString();
        }
    }

    /**
     * The chosen folder, ZIP or .cia: its event quests and DLC found and staged in contenido-pendiente/ (the save's
     * layout), for applyExtra to put in place before the game starts again.
     */
    static Extra importExtra(Context c, Intent choice) throws Exception {
        File temp = new File(root(c), ".contenido-entrante");
        File staging = extraStaging(c), next = new File(root(c), ".contenido-nuevo");
        Store.deleteTree(temp);
        Store.deleteTree(next);
        ZaxPackFiles.mkdir(temp);
        String game = Store.gameTitle(c);
        Extra out = new Extra();
        try {
            if (staging.isDirectory()) Store.copyTree(staging, next);  // (an import not yet applied stays, the new one over it)
            String local = choice.getStringExtra("localPath"), name = choice.getStringExtra("name");
            String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
            if (!choice.getBooleanExtra("directory", false) && lower.endsWith(".cia")) {
                File cia = new File(temp, "dlc.cia");
                Uri uri = Uri.parse(choice.getStringExtra("uri"));
                try (InputStream in = local != null && !local.isEmpty() ? new FileInputStream(local) : c.getContentResolver().openInputStream(uri);
                     OutputStream o = new BufferedOutputStream(new FileOutputStream(cia))) {
                    if (in == null) throw new IOException("No se pudo abrir el archivo.");
                    byte[] buf = new byte[1 << 16]; long total = 0;
                    for (int n; (n = in.read(buf)) != -1;) { total += n; if (total > CIA_MAX) throw new IOException("El .cia es demasiado grande."); o.write(buf, 0, n); }
                }
                stageCia(cia, next, out, name);
            } else {
                File source;
                if (choice.getBooleanExtra("directory", false) && local != null && !local.isEmpty()) source = new File(local);
                else { ZaxPackFiles.copy(c, choice, temp); source = temp; }
                scanExtra(source, next, out, regionOfPath(local != null ? local : "") , game);
            }
            if (!out.any()) {
                Store.deleteTree(next);
                throw new IOException(out.problems.isEmpty()
                    ? "No se encontraron misiones de evento (quest1 a quest5) ni DLC (una carpeta title/0004008c/00126300 o 00126100, o su .cia)."
                    : out.problems.get(0));
            }
            Store.deleteTree(staging);
            if (!next.renameTo(staging)) throw new IOException("No se pudo dejar el contenido listo.");
            return out;
        } finally {
            Store.deleteTree(temp);
            Store.deleteTree(next);
        }
    }

    /** The event quests and DLC title folders under `dir` into `stage`; `region`: the chosen folder's, if its name says. */
    private static void scanExtra(File dir, File stage, Extra out, String region, String game) throws IOException {
        ArrayDeque<File> queue = new ArrayDeque<>();
        ArrayDeque<Integer> depth = new ArrayDeque<>();
        queue.add(dir); depth.add(0);
        String gameRegion = "00126100".equals(game) ? "eur" : "usa";
        int seen = 0;
        while (!queue.isEmpty()) {
            File d = queue.removeFirst(); int level = depth.removeFirst();
            File[] kids = d.listFiles();
            if (kids == null) continue;
            Arrays.sort(kids);
            String where = region.isEmpty() ? regionOfPath(d.getPath()) : region;
            // a DLC title: .../title/0004008c/<low>/ with content/*.tmd
            if (d.getName().matches("(?i)00126100|00126300") && d.getParentFile() != null
                    && d.getParentFile().getName().equalsIgnoreCase("0004008c") && new File(d, "content").isDirectory()) {
                String low = d.getName().toLowerCase(Locale.ROOT);
                int r = low.equals("00126100") ? 1 : 0;
                File[] tmds = new File(d, "content").listFiles((x, n) -> n.toLowerCase(Locale.ROOT).endsWith(".tmd"));
                if (tmds == null || tmds.length == 0) { out.problems.add("La carpeta de DLC " + low + " no trae su .tmd."); continue; }
                File target = new File(Store.sdmc(stage), "title/0004008c/" + low);
                Store.deleteTree(target);
                Store.copyTree(d, target);
                File[] apps = new File(d, "content").listFiles();
                int count = 0;
                if (apps != null) for (File a : apps) count += a.isDirectory() ? countApps(a) : a.getName().toLowerCase(Locale.ROOT).endsWith(".app") ? 1 : 0;
                out.dlc[r] += Math.max(1, count);
                continue;
            }
            for (File k : kids) {
                if (++seen > 200000) throw new IOException("La carpeta tiene demasiados archivos.");
                String n = k.getName();
                if (k.isDirectory()) {
                    if (n.startsWith(".") || n.equals("__MACOSX") || level >= 14) continue;
                    queue.addLast(k); depth.addLast(level + 1);
                    continue;
                }
                String lower = n.toLowerCase(Locale.ROOT);
                if (lower.matches("quest[1-5]")) {
                    if (k.length() <= 0 || k.length() > QUEST_MAX) { out.problems.add("«" + n + "» no parece un archivo de misiones."); continue; }
                    String r = where.isEmpty() ? gameRegion : where;
                    File target = new File(Store.sdmc(stage), "extdata/00000000/" + EXT_ID[regionIndex(r)] + "/user/" + lower);
                    Store.copyChecked(k, target);
                    out.quests[regionIndex(r)]++;
                } else if (lower.endsWith(".cia")) {
                    stageCia(k, stage, out, n);
                }
            }
        }
    }
    private static int countApps(File dir) {
        File[] f = dir.listFiles(); int n = 0;
        if (f != null) for (File a : f) if (a.getName().toLowerCase(Locale.ROOT).endsWith(".app")) n++;
        return n;
    }

    private static long align64(long v) { return (v + 63) & ~63L; }
    private static long be(byte[] b, int at, int bytes) { long v = 0; for (int i = 0; i < bytes; i++) v = v << 8 | (b[at + i] & 0xff); return v; }
    private static long le(byte[] b, int at, int bytes) { long v = 0; for (int i = bytes - 1; i >= 0; i--) v = v << 8 | (b[at + i] & 0xff); return v; }

    /** A .cia of the DLC (decrypted): its title metadata and contents laid out as Azahar installs them. */
    static void stageCia(File cia, File stage, Extra out, String name) throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(cia, "r")) {
            byte[] h = new byte[0x2020];
            if (f.length() < h.length) { out.problems.add("«" + name + "» no es un .cia."); return; }
            f.readFully(h);
            long headerSize = le(h, 0, 4), certSize = le(h, 8, 4), ticketSize = le(h, 0xC, 4), tmdSize = le(h, 0x10, 4);
            if (headerSize != 0x2020 || tmdSize < 0xB04 || tmdSize > (1 << 20)) { out.problems.add("«" + name + "» no es un .cia."); return; }
            long certAt = align64(headerSize), ticketAt = align64(certAt + certSize), tmdAt = align64(ticketAt + ticketSize);
            long contentAt = align64(tmdAt + tmdSize);
            byte[] tmd = new byte[(int) tmdSize];
            f.seek(tmdAt); f.readFully(tmd);
            long sig = be(tmd, 0, 4);
            int sigSize = sig == 0x10000 || sig == 0x10003 ? 0x200 : sig == 0x10001 || sig == 0x10004 ? 0x100 : sig == 0x10002 || sig == 0x10005 ? 0x3C : -1;
            if (sigSize < 0) { out.problems.add("«" + name + "»: su firma no se reconoce."); return; }
            int head = (int) align64(4 + sigSize);
            long title = be(tmd, head + 0x4C, 8);
            int count = (int) be(tmd, head + 0x9E, 2);
            String low = String.format(Locale.ROOT, "%08x", title & 0xffffffffL);
            if ((title >>> 32) != 0x0004008CL || !(low.equals(DLC_LOW[0]) || low.equals(DLC_LOW[1]))) {
                out.problems.add("«" + name + "» no es el DLC de MH4U (EE. UU. o Europa): es " + String.format(Locale.ROOT, "%016X", title) + ".");
                return;
            }
            int r = low.equals(DLC_LOW[1]) ? 1 : 0;
            File content = new File(Store.sdmc(stage), "title/0004008c/" + low + "/content");
            Store.deleteTree(content.getParentFile());
            ZaxPackFiles.mkdir(content);
            try (OutputStream o = new FileOutputStream(new File(content, "00000000.tmd"))) { o.write(tmd); }
            long at = contentAt;
            int written = 0, encrypted = 0;
            byte[] buf = new byte[1 << 16];
            for (int i = 0; i < count; i++) {
                int rec = head + 0x9C4 + i * 0x30;
                if (rec + 0x30 > tmd.length) break;
                long id = be(tmd, rec, 4); int index = (int) be(tmd, rec + 4, 2), type = (int) be(tmd, rec + 6, 2);
                long size = be(tmd, rec + 8, 8);
                boolean present = (h[0x20 + index / 8] & (0x80 >> (index % 8))) != 0;
                if (!present) continue;
                if (at + size > f.length()) { out.problems.add("«" + name + "» está cortado."); break; }
                if ((type & 1) != 0) { encrypted++; at = align64(at + size); continue; }
                File app = new File(content, String.format(Locale.ROOT, "%08x.app", id));
                f.seek(at);
                try (OutputStream o = new BufferedOutputStream(new FileOutputStream(app))) {
                    for (long left = size; left > 0;) {
                        int n = f.read(buf, 0, (int) Math.min(buf.length, left));
                        if (n < 0) throw new IOException("«" + name + "» está cortado.");
                        o.write(buf, 0, n); left -= n;
                    }
                }
                written++;
                at = align64(at + size);
            }
            if (encrypted > 0) out.problems.add("«" + name + "»: " + encrypted + " de sus contenidos están cifrados y no se pueden usar (el port no descifra nada).");
            if (written == 0) { Store.deleteTree(content.getParentFile()); return; }
            out.dlc[r] += written;
        }
    }

    /** Whether an import waits for the next start, and what it brings. */
    static String extraPending(Context c) {
        File s = extraStaging(c);
        if (s.isDirectory()) return "Contenido listo: se pone en tu partida al volver a abrir el juego.";
        int n = 0;
        for (String id : EXT_ID) { String[] q = new File(extraLibrary(c), id).list(); n += q == null ? 0 : q.length; }
        return n == 0 ? null : n + (n == 1 ? " archivo de misiones de evento guardado" : " archivos de misiones de evento guardados") + ": cada partida los recibe sola, también una nueva.";
    }

    /**
     * (0.2.0-beta 150, Zax: «que en una partida en blanco consiga la experiencia completa») The event quests imported
     * are kept in the app's own folder (contenido-extra/<extdata id>/questN), the player's library, and every save gets
     * them: at each start, a save of that region whose quest files are missing or differ from the library's has them
     * put in (the save copied first, "Antes del contenido extra"). A new save gets them at the first start after the
     * game made its extra data (its first save). The DLC stays in the sdmc's title folder, outside the saves, and the
     * engine's dlc_flags has every save use it. Nothing of it is in the APK.
     */
    static File extraLibrary(Context c) { return new File(ZaxCarpetas.motor(c), "contenido-extra"); }

    private static long crc(File f) throws IOException {
        java.util.zip.CRC32 sum = new java.util.zip.CRC32();
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0;) sum.update(b, 0, n);
        }
        return sum.getValue();
    }

    /** Before the game starts (with applyPending): what was imported into the library, and the library into the save. */
    static synchronized String applyExtra(Context c) {
        String message = applyExtraIn(extraStaging(c), extraLibrary(c), Store.active(c), () -> {
            Entry before = describeActive(c);
            if (before.valid) {
                File copy = Store.backup(c, Store.active(c), "dlc");
                writeMeta(copy, "Antes del contenido extra", before.description, "COPIA AUTOMÁTICA");
            }
        });
        if (message == null) return null;
        ZaxCarpetas.escribirTexto(noticeFile(c), message);
        android.util.Log.i("MH4U", "contenido: " + message);
        return message;
    }
    interface Backup { void now() throws Exception; }
    /** applyExtra over plain folders (tests/contenido): what it says, or null. */
    static String applyExtraIn(File staging, File library, File active, Backup backup) {
        List<String> said = new ArrayList<>();
        try {
            int imported = 0, dlc = 0;
            if (staging.isDirectory()) {
                for (int r = 0; r < 2; r++) {
                    File[] files = new File(Store.sdmc(staging), "extdata/00000000/" + EXT_ID[r] + "/user").listFiles();
                    if (files == null) continue;
                    for (File q : files) { Store.copyChecked(q, new File(library, EXT_ID[r] + "/" + q.getName())); imported++; }
                }
                for (String low : DLC_LOW) {
                    File from = new File(Store.sdmc(staging), "title/0004008c/" + low);
                    if (!from.isDirectory()) continue;
                    File to = new File(Store.sdmc(active), "title/0004008c/" + low);
                    Store.deleteTree(to);
                    Store.copyTree(from, to);
                    dlc++;
                }
                Store.deleteTree(staging);
                if (dlc > 0) said.add(dlc == 1 ? "El DLC quedó instalado para todas tus partidas." : "El DLC de las dos regiones quedó instalado para todas tus partidas.");
            }
            // the library into the save in use: each region's quest files, where the save has that region's extra data
            int put = 0; boolean kept = false, waiting = false;
            for (int r = 0; r < 2; r++) {
                File[] files = new File(library, EXT_ID[r]).listFiles();
                if (files == null || files.length == 0) continue;
                File ext = new File(Store.sdmc(active), "extdata/00000000/" + EXT_ID[r]);
                if (!ext.isDirectory()) { waiting |= imported > 0; continue; }
                Arrays.sort(files);
                for (File q : files) {
                    File there = new File(ext, "user/" + q.getName());
                    if (there.isFile() && there.length() == q.length() && crc(there) == crc(q)) continue;
                    if (!kept) { kept = true; backup.now(); }
                    Store.copyChecked(q, there);
                    put++;
                }
            }
            if (put > 0) said.add(0, put + (put == 1 ? " archivo de misiones de evento" : " archivos de misiones de evento") + " ya están en tu partida.");
            if (waiting) said.add("Las misiones de evento se pondrán solas en cuanto tu partida tenga sus datos extra: guarda una vez en el juego y vuelve a abrirlo.");
        } catch (Exception e) {
            said.add("No se pudo poner el contenido extra: " + e.getMessage());
        }
        String message = String.join(" ", said).trim();
        return message.isEmpty() ? null : message;
    }

    static String region(String title) {
        return "00126100".equals(title) ? "Europa" : "00126300".equals(title) ? "América" : "0011d700".equals(title) ? "Japón" : title;
    }

    // ---- export
    /** Where an export goes: a folder on the device's storage or one the player granted (Android's documents). */
    interface Sink {
        Sink folder(String name) throws IOException;
        OutputStream file(String name) throws IOException;
    }

    static final class LocalSink implements Sink {
        final File dir;
        LocalSink(File dir) { this.dir = dir; }
        public Sink folder(String name) throws IOException {
            File d = new File(dir, ZaxPackFiles.name(name));
            ZaxPackFiles.mkdir(d);
            return new LocalSink(d);
        }
        public OutputStream file(String name) throws IOException {
            return new BufferedOutputStream(new FileOutputStream(new File(dir, ZaxPackFiles.name(name))));
        }
    }

    static final class DocumentSink implements Sink {
        final ContentResolver resolver;
        final Uri dir;
        DocumentSink(ContentResolver resolver, Uri dir) { this.resolver = resolver; this.dir = dir; }
        public Sink folder(String name) throws IOException {
            Uri made = DocumentsContract.createDocument(resolver, dir, DocumentsContract.Document.MIME_TYPE_DIR, ZaxPackFiles.name(name));
            if (made == null) throw new IOException("No se pudo crear la carpeta " + name + ".");
            return new DocumentSink(resolver, made);
        }
        public OutputStream file(String name) throws IOException {
            Uri made = DocumentsContract.createDocument(resolver, dir, "application/octet-stream", ZaxPackFiles.name(name));
            OutputStream out = made == null ? null : resolver.openOutputStream(made);
            if (out == null) throw new IOException("No se pudo crear " + name + ".");
            return new BufferedOutputStream(out);
        }
    }

    /** The folder the browser chose, as a sink. */
    static Sink sinkFor(Context c, Intent choice) throws IOException {
        String local = choice.getStringExtra("localPath");
        if (local != null && !local.isEmpty()) {
            File dir = new File(local);
            if (!dir.isDirectory()) throw new IOException("Elige una carpeta.");
            return new LocalSink(dir);
        }
        Uri uri = Uri.parse(choice.getStringExtra("uri"));
        if (!"content".equals(uri.getScheme())) throw new IOException("Carpeta sin acceso.");
        return new DocumentSink(c.getContentResolver(), uri);
    }

    /** The files of `e` in Azahar's layout (sdmc/Nintendo 3DS/…), relative path -> file. */
    static LinkedHashMap<String, File> layout(Entry e) {
        LinkedHashMap<String, File> out = new LinkedHashMap<>();
        String base = "sdmc/Nintendo 3DS/" + Store.ZEROS + "/" + Store.ZEROS + "/";
        for (String t : Store.TITLES) {
            File data = e.active ? Store.dataDir(e.folder, t) : new File(e.folder, t + "/data");
            File meta = e.active ? Store.metaFile(e.folder, t) : new File(e.folder, t + "/00000001.metadata");
            File ext = e.active ? Store.extDir(e.folder, t) : new File(e.folder, t + "/extdata");
            if (!data.isDirectory()) continue;
            add(out, data, base + "title/00040000/" + t + "/data/00000001");
            if (meta.isFile()) out.put(base + "title/00040000/" + t + "/data/00000001.metadata", meta);
            if (ext.isDirectory()) add(out, ext, base + "extdata/00000000/" + (t.equals("00126100") ? "00001261" : "00001263"));
        }
        return out;
    }
    private static void add(Map<String, File> out, File f, String path) {
        if (f.isFile()) { out.put(path, f); return; }
        File[] kids = f.listFiles();
        if (kids == null) return;
        Arrays.sort(kids);
        for (File k : kids) add(out, k, path + "/" + k.getName());
    }

    /** The export's name: "MH4U partida <its name> <date>" (characters a folder can't have taken out). */
    static String exportName(Entry e) {
        String name = e.name.replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|]", " ").replaceAll("\\s+", " ").trim();
        return ("MH4U partida " + name + " " + new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.ROOT).format(new Date())).trim();
    }

    /** `e` into the chosen folder: as a folder (for an emulator, another device, a 3DS) and/or as a ZIP. */
    static String export(Context c, Entry e, Intent choice, boolean folder, boolean zip) throws Exception {
        if (!e.valid) throw new IOException("Esta partida no tiene datos.");
        Sink sink = sinkFor(c, choice);
        LinkedHashMap<String, File> files = layout(e);
        String name = exportName(e);
        if (folder) {
            Sink top = sink.folder(name);
            Map<String, Sink> made = new HashMap<>();
            for (Map.Entry<String, File> f : files.entrySet()) {
                String[] parts = f.getKey().split("/");
                Sink at = top;
                StringBuilder key = new StringBuilder();
                for (int i = 0; i < parts.length - 1; i++) {
                    key.append('/').append(parts[i]);
                    Sink next = made.get(key.toString());
                    if (next == null) { next = at.folder(parts[i]); made.put(key.toString(), next); }
                    at = next;
                }
                try (InputStream in = new FileInputStream(f.getValue()); OutputStream out = at.file(parts[parts.length - 1])) {
                    copy(in, out);
                }
            }
            writeInfo(top, e);
        }
        if (zip) {
            try (ZipOutputStream out = new ZipOutputStream(sink.file(name + ".zip"))) {
                for (Map.Entry<String, File> f : files.entrySet()) {
                    out.putNextEntry(new ZipEntry(f.getKey()));
                    try (InputStream in = new FileInputStream(f.getValue())) { copy(in, out); }
                    out.closeEntry();
                }
                out.putNextEntry(new ZipEntry("LEEME.txt"));
                out.write(info(e).getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return name;
    }
    private static void writeInfo(Sink top, Entry e) throws IOException {
        try (OutputStream out = top.file("LEEME.txt")) { out.write(info(e).getBytes(StandardCharsets.UTF_8)); }
    }
    static String info(Entry e) {
        return e.name + "\n" + (e.description.isEmpty() ? "" : e.description + "\n") + "\nPartida de Monster Hunter 4 Ultimate exportada por MH4U-Project Zax el "
            + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date()) + ".\n"
            + "La carpeta sdmc/ tiene la distribución de Azahar y Citra: cópiala sobre la carpeta de usuario del emulador, o impórtala\n"
            + "con Partidas › Importar en el port. Solo sirve para un juego de la misma región.\n";
    }
    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) != -1;) out.write(buffer, 0, n);
    }

    static String when(long time) {
        if (time <= 0) return "—";
        Calendar now = Calendar.getInstance(), then = Calendar.getInstance();
        then.setTimeInMillis(time);
        String hour = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(time));
        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) return "hoy " + hour;
        return new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(new Date(time)) + " " + hour;
    }
    static String size(long bytes) {
        return bytes < 1024 * 1024 ? String.format(Locale.ROOT, "%d KB", Math.max(1, bytes / 1024))
                                   : String.format(new Locale("es"), "%.1f MB", bytes / 1048576d);
    }
}
