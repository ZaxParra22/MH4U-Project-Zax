// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.io.File;
import java.util.*;

/**
 * Texture packs read where they are (0.4.35): the folders the player marks with the browser, and the parts of each the
 * player keeps marked. Plain Java (tests: app/zax/tests/textures). The engine reads the same selection
 * (mh4n gpu/native/hd_textures.h, ParseTextureSelection): one line per folder in priority order, its parts after tabs:
 * paths under it, "." the files right in it, "<path>/." the files right in <path>. No parts: all of it.
 */
final class ZaxTextureFolders {
    private ZaxTextureFolders() {}
    static final int MAX_UP = 6;

    static boolean png(String name) {
        String l = name.toLowerCase(Locale.ROOT);
        return l.endsWith(".png") && !l.endsWith(".norm.png");
    }

    /** A marked folder as a source: the pack it is in (the nearest folder with a pack.json, itself included, up to
     *  MAX_UP levels and never above `top`) and the part of it the mark is ([0] the pack folder, [1] the part or null). */
    static String[] sourceFor(File marked, File top) {
        File at = marked;
        for (int up = 0; at != null && up <= MAX_UP; up++, at = at.getParentFile()) {
            if (new File(at, "pack.json").isFile()) {
                if (at.equals(marked)) return new String[] {marked.getPath(), null};
                String part = at.toPath().relativize(marked.toPath()).toString().replace(File.separatorChar, '/');
                return new String[] {at.getPath(), part};
            }
            if (top != null && at.equals(top)) break;
        }
        return new String[] {marked.getPath(), null};
    }

    /** Two marks of one folder together (null: all of it). */
    static List<String> union(List<String> a, List<String> b) {
        if (a == null || b == null) return null;
        LinkedHashSet<String> all = new LinkedHashSet<>(a);
        all.addAll(b);
        return new ArrayList<>(all);
    }

    /** The folders of a pack as the panel shows them (two levels): PNG files under each, and right in each. */
    static final class Node {
        final String name, path;  // path: under the pack's folder ("" the pack itself)
        int count, direct;
        final List<Node> children = new ArrayList<>();
        Node(String name, String path) { this.name = name; this.path = path; }
    }

    static Node scan(File folder) {
        Node root = new Node(folder.getName(), "");
        fill(root, folder, 0);
        return root;
    }
    private static void fill(Node node, File dir, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        Arrays.sort(kids, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File k : kids) {
            if (k.isFile() && png(k.getName())) { node.count++; node.direct++; }
            else if (k.isDirectory() && !k.getName().startsWith(".") && !k.getName().equals("__MACOSX")) {
                if (depth < 2) {
                    Node child = new Node(k.getName(), node.path.isEmpty() ? k.getName() : node.path + "/" + k.getName());
                    fill(child, k, depth + 1);
                    if (child.count > 0) node.children.add(child);
                    node.count += child.count;
                } else {
                    node.count += count(k, 0);
                }
            }
        }
    }
    static int count(File dir, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null || depth > 32) return 0;
        int n = 0;
        for (File k : kids) {
            if (k.isFile() && png(k.getName())) n++;
            else if (k.isDirectory()) n += count(k, depth + 1);
        }
        return n;
    }

    /** Whether `path` (a node's) is used with `parts` (null: all of it). */
    static boolean uses(List<String> parts, String path) {
        if (parts == null || path.isEmpty() && parts.isEmpty()) return true;
        for (String p : parts) {
            if (p.equals(path) || path.startsWith(p + "/") || p.equals(".") && path.isEmpty()) return true;
        }
        return false;
    }
    /** Whether all of `path` is used: itself or one of its ancestors marked whole. */
    static boolean whole(List<String> parts, String path) {
        if (parts == null) return true;
        for (String p : parts) if (!p.endsWith(".") && (p.equals(path) || path.startsWith(p + "/"))) return true;
        return false;
    }
    /** Whether some of `path` is used (a part of it marked). */
    static boolean some(List<String> parts, String path) {
        if (whole(parts, path)) return true;
        for (String p : parts) {
            if (path.isEmpty() || p.startsWith(path + "/") || p.equals(path + "/.")) return true;
        }
        return false;
    }

    /** The parts that make the whole of `node` (its folders, and "." for its own files): what unmarking a piece breaks it into. */
    private static List<String> pieces(Node node) {
        List<String> out = new ArrayList<>();
        if (node.direct > 0) out.add(node.path.isEmpty() ? "." : node.path + "/.");
        for (Node c : node.children) out.add(c.path);
        return out;
    }

    /**
     * `parts` with `target` (a node of `root`) marked or unmarked. Null: all of it. Unmarking breaks the folder marked
     * whole that holds it into its pieces; marking joins pieces back when all of a folder's are marked. An empty result
     * (nothing used) is refused: the pack is switched off instead.
     */
    static List<String> toggle(Node root, List<String> parts, Node target, boolean on) {
        List<String> next = parts == null ? null : new ArrayList<>(parts);
        if (on) {
            if (next == null || target.path.isEmpty()) return null;
            next.removeIf(p -> p.equals(target.path) || p.startsWith(target.path + "/"));
            next.add(target.path.isEmpty() ? "." : target.path);
            return join(root, next);
        }
        if (target.path.isEmpty()) throw new IllegalArgumentException("Para no usar nada, apaga el paquete.");
        if (next == null) next = pieces(root);
        // the folder marked whole that holds the target is broken into its pieces, down to the target's level
        List<Node> chain = chain(root, target);
        for (int i = 0; i < chain.size() - 1; i++) {
            Node holder = chain.get(i);
            if (next.contains(holder.path.isEmpty() ? "." : holder.path) && !holder.path.isEmpty()) {
                next.remove(holder.path);
                next.addAll(pieces(holder));
            }
        }
        next.removeIf(p -> p.equals(target.path) || p.startsWith(target.path + "/"));
        next = new ArrayList<>(new LinkedHashSet<>(next));
        if (next.isEmpty()) throw new IllegalArgumentException("Para no usar nada, apaga el paquete.");
        return join(root, next);
    }
    private static List<Node> chain(Node root, Node target) {
        List<Node> out = new ArrayList<>();
        out.add(root);
        for (Node c : root.children) {
            if (c == target || c.path.equals(target.path)) { out.add(c); return out; }
            for (Node g : c.children) if (g == target || g.path.equals(target.path)) { out.add(c); out.add(g); return out; }
        }
        out.add(target);
        return out;
    }
    /** Pieces all marked become their folder; all of the pack: null. */
    private static List<String> join(Node root, List<String> parts) {
        LinkedHashSet<String> set = new LinkedHashSet<>(parts);
        for (Node c : root.children) {
            List<String> p = pieces(c);
            if (!p.isEmpty() && !c.children.isEmpty() && set.containsAll(p)) { set.removeAll(p); set.add(c.path); }
        }
        List<String> top = pieces(root);
        if (!top.isEmpty() && set.containsAll(top)) return null;
        return new ArrayList<>(set);
    }

    /** One line of the engine's selection. */
    static String line(String folder, List<String> parts) {
        if (folder.contains("\n") || folder.contains("\t")) throw new IllegalArgumentException("Ruta no admitida.");
        StringBuilder out = new StringBuilder(folder);
        if (parts != null) for (String p : parts) out.append('\t').append(p);
        return out.toString();
    }
}
