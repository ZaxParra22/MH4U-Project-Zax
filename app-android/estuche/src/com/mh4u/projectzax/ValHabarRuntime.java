package com.mh4u.projectzax;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;

/** Builds a fresh launch descriptor from the input folder and the application's own state only. */
public final class ValHabarRuntime {
    /** (0.2.0-beta) The engine's own traces, asked for from the PC through the phone bridge: the words of sonda.txt in the
     *  engine's folder that are a trace's name and its value (MH4U_TRACE_WEAPON=1), for a look at what the game keeps
     *  in its memory. No file, no trace; nothing else of the file is passed on. */
    static String sonda(Context c) {
        try {
            File f = new File(ZaxCarpetas.motor(c), "sonda.txt");
            if (!f.isFile()) return "";
            StringBuilder out = new StringBuilder();
            for (String palabra : ZaxCarpetas.leer(f).split("\\s+"))
                if (palabra.matches("MH4U_TRACE_[A-Z_]{1,24}=[A-Za-z0-9,]{1,24}")) out.append(' ').append(palabra);
            return out.toString();
        } catch (RuntimeException e) { return ""; }
    }
    /** (0.2.0-beta 134, Zax: «que salga con ese nombre») The game's code library and its .id are libmh4u_code_projectzax.so
     *  and .id. An installation made before, with the names they had then (libmh4u_code_native), takes the new ones here,
     *  renamed in place in the app's own folder: no copy, the game's files untouched, and its stamp (sizes and dates) the
     *  same, so it is still the installation that was ready. */
    static final String SO = "libmh4u_code_projectzax.so", ID = "libmh4u_code_projectzax.id";
    static final String[] ANTES = {"libmh4u_code_native.so", "libmh4u_code_native.id"};
    /** (0.2.0-beta 135, Zax: «que la apk solo acepte el nuevo .so y el .id, los otros simplemente no… rechazado: prepara o
     *  si no consigue una copia del Project Zax, eso nomás») Only this pair, by these names: any other is refused with
     *  this alone. Nothing is renamed any more (134 took the old names and renamed them). */
    static final String RECHAZADO = "Rechazado: prepáralo o consigue una copia de Project Zax.";
    /** An installation whose pair has another name (the old one) is refused, said with RECHAZADO. */
    static void soloLaNuestra(File folder) throws IOException {
        if (folder == null || !folder.isDirectory()) return;
        if (new File(folder, SO).isFile() && new File(folder, ID).isFile()) return;
        for (String antes : ANTES) if (new File(folder, antes).exists()) throw new IOException(RECHAZADO);
    }
    public static void prepare(Context c, File folder, File derived) throws Exception {
        ZaxCarpetas.preparar(c);
        soloLaNuestra(folder);
        File library = new File(folder,SO);
        File idFile = new File(folder,ID);
        if (!library.isFile() || !idFile.isFile() || idFile.length()>128)
            throw new IOException("Falta la biblioteca ARM64 o su identificador.");
        String expected = expectedId(c);
        String beside = new String(Files.readAllBytes(idFile.toPath()), StandardCharsets.US_ASCII).trim();
        if (expected.startsWith("mh4dc-")) {
            // (beta 0.1.0, Motor Zax 0.2.0) A library of MH4UltimateDC's own tools (prepared on the PC): its .id names the
            // tools' commit and how it was compiled. The library itself says nothing more: the engine checks its build
            // mode and that it is the code of this game when it loads it, and says why when it isn't.
            if (!expected.equals(beside))
                throw new IOException("Esta biblioteca no es de las herramientas de esta versión (" + beside + "): prepárala de nuevo "
                        + "con el recompilador del port de PC.");
        } else {
        String inside;  // (the id the library carries in itself: ZaxElfId)
        try { inside = ZaxElfId.text(library, "rc_library_id"); }
        catch (IOException unreadable) { android.util.Log.w("MH4U", "code library id: " + unreadable); inside = ""; }
        if (!expected.matches("[a-f0-9]{16}") || !expected.equals(beside) || !expected.equals(inside))
            throw new IOException("La biblioteca, su .id y el motor deben corresponder a la misma compilación.");
        }
        if (!derived.isDirectory() && !derived.mkdirs()) throw new IOException("No se pudo preparar el espacio privado.");
        ZaxCartucho.preparar(new File(folder,"base.cci"),new File(folder,"actualizacion.cia"),derived);
        File user = new File(ZaxCarpetas.motor(c),"user");
        if (!user.isDirectory() && !user.mkdirs()) throw new IOException("No se pudo preparar la partida privada.");
        // (0.4.35) What the menu's Partidas left for this start: a copy restored, or the save in use taken away. Here,
        // before the game runs, as the game holds its save while it does (ZaxSaves.applyPending).
        ZaxSaves.applyPending(c);
        File nativeLib=library;
        if (!library.getCanonicalPath().startsWith(c.getFilesDir().getCanonicalPath()+File.separator)) {
            nativeLib = new File(derived,SO);
            File tmp = new File(derived,"libmh4u_code_projectzax.part");
            Files.copy(library.toPath(),tmp.toPath(),StandardCopyOption.REPLACE_EXISTING);
            Files.move(tmp.toPath(),nativeLib.toPath(),StandardCopyOption.REPLACE_EXISTING);
            // (134) the private copy an earlier version made here with the name it had then: the space it took, freed
            new File(derived,ANTES[0]).delete();
            new File(derived,"libmh4u_code_native.part").delete();
        }
        if (!nativeLib.setReadOnly()) throw new IOException("No se pudo proteger la biblioteca nativa.");
        // (134) the copy the engine kept in the app's own folder (zax_main.cpp: its internal folder, this files folder)
        // with the name the library had then: its space, freed; the engine keeps libmh4u_code_projectzax.so there now
        for (String antes : ANTES) {
            File vieja = new File(c.getFilesDir(), antes);
            if (vieja.isFile() && !vieja.getCanonicalPath().equals(nativeLib.getCanonicalPath()) && !vieja.delete())
                android.util.Log.w("MH4U", "code library: the old copy " + vieja + " stays");
        }
        // The code mod that came with this installation (0.4.30): its folder beside the library that was made with it.
        // The engine reads it in place of the user folder's mods; the library and the mod only run together.
        File mods = codeMods(folder);
        String env = "ZAX_MOD_PACKAGE=base";
        if (mods != null) {
            String path = mods.getCanonicalPath();
            if (path.matches(".*\\s.*")) throw new IOException("La carpeta privada del mod tiene espacios en su ruta.");
            env += " ZAX_MOD_FOLDER=" + path;
        }
        // The switch of the game's menu (Gráficos › Presentación › Núcleos rápidos), kept in a file because the game
        // runs in a process of its own: the engine's own placing of its threads, read once at its start.
        if (fastCores(c)) env += " MH4N_PERF_NICE=1 MH4N_PERF_AFFINITY=1";
        env += sonda(c);
        ZaxCarpetas.escribir(new File(ZaxCarpetas.motor(c),"launch.txt"),"game="+derived.getCanonicalPath()+"\ncode="+nativeLib.getCanonicalPath()+"\nuser="+user.getCanonicalPath()+"\nenv="+env+ZaxPackStore.launch(c)+"\n");
    }
    /** (0.4.75) The game a code library was made from, as it says in itself (rc_game_version, game_version.c: usa_v130,
     *  eur_v110, usa_v010 under a code mod): its region, "USA" or "EUR"; "" when it doesn't say (an older library). */
    /** The .id this app's engine takes (assets/code_library_id.txt): «mh4dc-…» in the beta, 16 hex digits in 0.4.x. */
    static String expectedId(Context c) throws IOException {
        try (InputStream in = c.getAssets().open("code_library_id.txt")) {
            byte[] raw = new byte[128];
            int count = in.read(raw);
            if(count<1) throw new IOException("El motor carece de identificador.");
            return new String(raw, 0, count, StandardCharsets.US_ASCII).trim();
        }
    }

    /** (beta 0.1.0) Why a .id the page recognised doesn't go with this app, or null when it does: said when the file is
     *  chosen, not only after the copy (an old 0.4.x .id in the beta was taken, and failed later). */
    static String idMismatch(Context c, String id) {
        String expected;
        try { expected = expectedId(c); } catch (IOException none) { return null; }
        if (id == null || id.equals(expected)) return null;
        if (expected.startsWith("mh4dc-"))
            return id.startsWith("mh4dc-")
                ? "Este .id es de otra versión de las herramientas: prepara la biblioteca de nuevo con el recompilador del port de PC."
                : "Este .id es de una biblioteca de la 0.4.x. En esta versión, prepara la biblioteca en la PC con el recompilador del port de PC y "
                  + "pon su .so y su .id junto al juego.";
        return id.startsWith("mh4dc-")
            ? "Este .id es de las herramientas de PC (MH4UltimateDC): en esta versión la biblioteca se hace con «Recompilar»."
            : "La biblioteca, su .id y el motor deben corresponder a la misma compilación.";
    }

    static String libraryRegion(File library) {
        String key;
        try { key = ZaxElfId.text(library, "rc_game_version"); }
        catch (IOException unreadable) { return ""; }
        return key.startsWith("usa_") ? "USA" : key.startsWith("eur_") ? "EUR" : "";
    }

    /** (0.4.75, Zax: «no se permite jugar con los archivos preparados, aparece falla de motor») A library made from the
     *  other region's game can't run this one: the engine stopped at its start (the runtime's «does not match») and the
     *  page only said «El motor terminó con un error». Now it's said before the engine opens, with what to do. */
    static void checkLibraryRegion(File library, String gameRegion) throws IOException {
        String made = libraryRegion(library);
        if (made.isEmpty() || gameRegion == null || gameRegion.isEmpty() || made.equals(gameRegion)) return;
        throw new IOException(libraryRegionMessage(made, gameRegion));
    }

    static String libraryRegionMessage(String made, String game) {
        return "Esta biblioteca se hizo con el juego " + made + " y tu juego es " + game + ": no pueden ir juntos. "
                + "Usa el juego y la actualización " + made + " con los que se hizo, o crea la biblioteca de tu juego "
                + game + " con «Recompilar».";
    }

    /** Where the switch of the fast cores is kept, for both processes. */
    static File fastCoresFile(Context c) { return new File(ZaxCarpetas.motor(c),"nucleos-rapidos.txt"); }
    static boolean fastCores(Context c) {
        try { return "1".equals(new String(Files.readAllBytes(fastCoresFile(c).toPath()), StandardCharsets.US_ASCII).trim()); }
        catch (IOException absent) { return false; }
    }
    /** A code mod's own files, as the emulators lay them out (and the engine reads them: mods/mod_list.h). */
    private static boolean hasCode(File mod) {
        for (String name : new String[]{"exefs/code.bin","exefs/code.ips","exefs/code.bps","code.bin","code.ips","code.bps"})
            if (new File(mod, name).isFile()) return true;
        return false;
    }
    /** The installation's folder of mods when one of them changes the game's code, else null. */
    public static File codeMods(File folder) {
        File dir = new File(folder, "mods");
        File[] list = dir.listFiles();
        if (list != null) for (File mod : list) if (mod.isDirectory() && hasCode(mod)) return dir;
        return null;
    }
    /** That mod's name, for the launcher's texts; empty without one. */
    public static String codeModName(File folder) {
        File dir = new File(folder, "mods");
        File[] list = dir.listFiles();
        if (list != null) for (File mod : list) if (mod.isDirectory() && hasCode(mod)) return mod.getName();
        return "";
    }
}
