package com.mh4u.projectzax;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * A code mod as the emulators lay it out, inside a ZIP the player chose: a folder with exefs/code.bin (or code.ips,
 * code.bps), usually an exheader.bin and a romfs/. The launcher keeps it with the game's installation, beside the code
 * library that was made with it (ValHabarRuntime.codeMods); the engine reads it from there. Nothing of it is in the app.
 */
final class CodeModZip {
    interface Source { InputStream open() throws IOException; }
    interface Step { void check() throws InterruptedException; }
    interface Progress { void bytes(long written); }
    private static final int MAX_ENTRIES = 20000;
    private static final long MAX_BYTES = 2L << 30;
    private static final String[] CODE = {"exefs/code.bin", "exefs/code.ips", "exefs/code.bps", "code.bin", "code.ips", "code.bps"};

    private CodeModZip() {}

    private static String clean(String entry) {
        String name = entry.replace('\\', '/');
        while (name.startsWith("/")) name = name.substring(1);
        return name;
    }

    /** The folder of the entry `name` when it is a mod's code file ("" for the ZIP's own root), else null. */
    private static String rootOf(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String code : CODE) {
            if (lower.equals(code)) return "";
            if (lower.endsWith("/" + code)) return name.substring(0, name.length() - code.length());
        }
        return null;
    }

    /**
     * The folder inside the ZIP that holds the code mod, with its trailing '/' ("" for the root), or null when the ZIP
     * holds none. With several, the one nearest the root. Only the names are read.
     */
    static String find(Source source) throws IOException {
        String best = null;
        int entries = 0;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(source.open(), 1 << 16))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null;) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Lectura cancelada.");
                if (++entries > MAX_ENTRIES) throw new IOException("El ZIP tiene demasiados archivos.");
                if (e.isDirectory()) continue;
                String root = rootOf(clean(e.getName()));
                if (root != null && (best == null || root.length() < best.length())) best = root;
            }
        }
        return best;
    }

    /** The name the mod's folder takes: the folder's own in the ZIP, else the ZIP's, without what a path must not have. */
    static String folderName(String root, String zipName) {
        String raw = root.isEmpty() ? zipName.replaceFirst("(?i)\\.zip$", "") : root.substring(0, root.length() - 1);
        raw = raw.substring(raw.lastIndexOf('/') + 1);
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < raw.length() && name.length() < 60; i++) {
            char c = raw.charAt(i);
            name.append(Character.isLetterOrDigit(c) || c == ' ' || c == '-' || c == '.' || c == '(' || c == ')' ? c : '_');
        }
        String result = name.toString().trim();
        // (the engine leaves out a folder whose name starts with '.' or '_', and one named as another title's id)
        while (result.startsWith(".") || result.startsWith("_")) result = result.substring(1).trim();
        if (result.isEmpty() || result.matches("[0-9a-fA-F]{16}")) result = "Mod de codigo";
        return result;
    }

    /**
     * Writes the mod's folder under `mods` and returns its name. Entries outside the mod's folder are left out. A path
     * that would leave the folder, or more than the limits, stops it: the caller removes what was written.
     */
    static String extract(Source source, File mods, String zipName, Step step, Progress progress)
            throws IOException, InterruptedException {
        String root = find(source);
        if (root == null) throw new IOException("El ZIP no contiene un mod de código (exefs/code.bin).");
        String name = folderName(root, zipName);
        File folder = new File(mods, name);
        if (!folder.mkdirs() && !folder.isDirectory()) throw new IOException("No se pudo crear la carpeta del mod.");
        String base = folder.getCanonicalPath() + File.separator;
        byte[] block = new byte[256 * 1024];
        long written = 0;
        int entries = 0, files = 0;
        boolean code = false;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(source.open(), 1 << 16))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null;) {
                step.check();
                if (++entries > MAX_ENTRIES) throw new IOException("El ZIP tiene demasiados archivos.");
                String path = clean(e.getName());
                if (e.isDirectory() || !path.startsWith(root) || path.length() == root.length()) continue;
                String relative = path.substring(root.length());
                File target = new File(folder, relative);
                if (!target.getCanonicalPath().startsWith(base))
                    throw new IOException("El ZIP tiene una ruta que sale de su carpeta: " + relative);
                File parent = target.getParentFile();
                if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("No se pudo crear " + parent.getName());
                try (OutputStream out = new FileOutputStream(target)) {
                    for (int n; (n = zip.read(block)) != -1;) {
                        step.check();
                        written += n;
                        if (written > MAX_BYTES) throw new IOException("El mod ocupa más de lo admitido.");
                        out.write(block, 0, n);
                        if (progress != null) progress.bytes(written);
                    }
                }
                files++;
                code |= rootOf(relative) != null;
            }
        }
        if (!code || files == 0) throw new IOException("El ZIP no contiene un mod de código (exefs/code.bin).");
        return name;
    }

    /** Removes a folder this class or the launcher wrote, and everything in it. */
    static void discard(File folder) {
        File[] list = folder.listFiles();
        if (list != null) for (File item : list) {
            if (item.isDirectory()) discard(item); else item.delete();
        }
        folder.delete();
    }
}
