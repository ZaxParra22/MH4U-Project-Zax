package com.mh4u.projectzax;

import android.app.Activity;
import com.mh4u.projectzax.ZaxFileLocations.Entry;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The HTML receives opaque handles; only Android resolves a user's document grants. */
public final class MainActivity extends Activity {

    private static final String INDEX = "file:///android_asset/index.html";
    private String contentMode = "";
    private String entryPage = INDEX;
    private final ExecutorService inspector = Executors.newSingleThreadExecutor();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private WebView view;
    private Job active;
    private boolean destroyed, pageReady;
    private volatile boolean temaOscuro;
    private JSONObject pending;



    private final ZaxFileLocations locations = new ZaxFileLocations(this);
    static final class Job {
        final CancellationSignal signal = new CancellationSignal();
        private boolean paused;
        synchronized void pause(boolean state) { paused = state; notifyAll(); }
        synchronized void stop() { signal.cancel(); paused = false; notifyAll(); }
        synchronized void checkpoint() throws InterruptedException {
            while (paused && !signal.isCanceled()) wait();
            if (signal.isCanceled()) throw new InterruptedException();
        }
    }

    @Override public void onCreate(Bundle state) {
        ZaxBuild.leer(this);  // (0.0.6: a test build or a published one)
        // (0.2.0-beta) a fresh install or its data cleared: the settings back from the backup, before anything reads them
        final boolean recuperados = ZaxRespaldoAjustes.recuperarSiHaceFalta(this);
        if (!recuperados) ZaxBaseDeFabrica.ponerSiHaceFalta(this);  // (171) the factory base, only on an app with no settings
        ZaxMigraciones.aplicar(this);  // (0.0.5) what this version corrects in the settings already there, once
        ZaxEspacio.limpiar(this);      // (0.0.5) what the app left behind, in the background
        super.onCreate(state);
        if (recuperados) android.widget.Toast.makeText(this, ZaxLang.t("Tus ajustes se recuperaron del respaldo (Documentos/MH4U-Project Zax/ajustes)."), android.widget.Toast.LENGTH_LONG).show();
        else ZaxRespaldoAjustes.respaldar(this);
        ZaxLang.load(this);  // (0.4.65: the language the page chose last time, for what this side says)
        // (0.0.1) the notification of a new version, with the app closed, and what the installer answers while it is open
        ZaxAvisoActualizacion.programar(this);
        ZaxInstalacion.oyente = data -> runOnUiThread(() -> event(data));
        ZaxScreen.expand(this);
        String pick = getIntent().getStringExtra("zax-content-picker");
        if (getPackageName().equals(getCallingPackage()) && ("mods".equals(pick) || "texturas".equals(pick))) {
            contentMode = pick;
            entryPage = "file:///android_asset/seleccionar-contenido.html";
        }
        view = new WebView(this);
        view.setBackgroundColor(0xff151515);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setDomStorageEnabled(true);
        view.getSettings().setAllowContentAccess(false);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowFileAccessFromFileURLs(false);
        view.getSettings().setAllowUniversalAccessFromFileURLs(false);
        view.getSettings().setBlockNetworkLoads(true);
        view.getSettings().setSupportMultipleWindows(false);
        view.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView web, String url) {
                if (!entryPage.equals(url)) return;
                pageReady = true;
                if (pending != null) {
                    JSONObject saved = pending;
                    pending = null;
                    event(saved);
                }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                String url = request.getUrl().toString();
                // (0.4.65) the page's «Créditos» (only in a shared build: pruebaPrivada) opens creditos.html in a frame
                // over it; nothing else leaves the page
                if (!request.isForMainFrame()) return !(url.equals("file:///android_asset/creditos.html") || url.startsWith("file:///android_asset/creditos.html?lang="));
                return !entryPage.equals(url);
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                Uri u = request.getUrl();
                String path = u.getPath();
                if ("file".equals(u.getScheme()) && android.text.TextUtils.isEmpty(u.getAuthority())
                        && path != null && path.startsWith("/android_asset/")
                        && !path.contains("..") && !path.contains("\\")) return null;
                return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
            }
        });
        view.addJavascriptInterface(new Bridge(), "Estuche");
        setContentView(view);
        view.loadUrl(entryPage);
    }

    final class Bridge {
        @JavascriptInterface public String modoContenido() { return contentMode; }
        @JavascriptInterface public void cancelarContenido() {
            runOnUiThread(()->{ if (!contentMode.isEmpty()) finish(); });
        }
        @JavascriptInterface public void elegirContenido(String token) {
            runOnUiThread(()->{
                Entry entry=entries.get(token);
                if(contentMode.isEmpty() || entry==null || "zax".equals(entry.uri.getScheme()))return;
                Intent selected=new Intent();
                selected.putExtra("uri",entry.uri.toString());
                if("file".equals(entry.uri.getScheme()))try{
                    selected.putExtra("localPath",checkedFile(new java.io.File(entry.uri.getPath())).getAbsolutePath());
                }catch(IOException e){error("La carpeta ya no está disponible.");return;}
                selected.putExtra("tree",entry.tree==null?"":entry.tree.toString());
                selected.putExtra("name",entry.name);
                selected.putExtra("directory",entry.directory);
                setResult(RESULT_OK,selected);
                finish();
            });
        }

        @JavascriptInterface public void temaDelJuego(boolean oscuro) { temaOscuro=true; }  // (135: the dark theme only)
        // (0.4.65, Zax: «cuando esté en inglés todo lo convierte en inglés») the page's ES · EN (idioma.js): kept for the
        // app's own texts here and in the game (its "idioma" extra), and for the engine's
        @JavascriptInterface public void idiomaDelJuego(String lang) { ZaxLang.choose(MainActivity.this, lang); }
        // (171, Zax, 6-12-2026: the official notice's button and the launcher's update; ZaxOficial, entrada.js)
        @JavascriptInterface public int codigoVersion() { return ZaxOficial.codigo(MainActivity.this); }
        @JavascriptInterface public String nombreVersion() { return ZaxOficial.nombre(MainActivity.this); }
        @JavascriptInterface public void abrirOficial() { runOnUiThread(() -> ZaxOficial.abrir(MainActivity.this, false)); }
        @JavascriptInterface public void abrirDescarga() { runOnUiThread(() -> ZaxOficial.abrir(MainActivity.this, true)); }
        @JavascriptInterface public void buscarActualizacion() {
            ZaxOficial.buscar(MainActivity.this, data -> runOnUiThread(() -> event(data)));
        }
        // (0.0.1, Zax: «que se actualice solo o dé notificación que salió actualización») the new copy fetched and handed
        // to Android's installer (ZaxOficial.actualizar, ZaxInstalacion), and Android's question about notifications, once
        @JavascriptInterface public void actualizar() {
            ZaxOficial.actualizar(MainActivity.this, data -> runOnUiThread(() -> event(data)));
        }
        @JavascriptInterface public void pedirAvisos() {
            runOnUiThread(() -> {
                if (destroyed || android.os.Build.VERSION.SDK_INT < 33) return;
                if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 33);
            });
        }
        // (0.4.65, Zax: «mejor deja en blanco todo, aún no créditos») a private test build (ZaxBuild.PRUEBA_PRIVADA, as the
        // menu's «Créditos y licencias» and the engine's card) keeps the page's «Créditos» hidden; a shared build shows it
        @JavascriptInterface public boolean pruebaPrivada() { return ZaxBuild.PRUEBA_PRIVADA; }
        @JavascriptInterface public boolean instalacionLista() {
            java.io.File dir = savedEngineFolder();
            String stamp = fileStamp(dir);
            return !stamp.isEmpty() && stamp.equals(getPreferences(MODE_PRIVATE).getString("engine_stamp",""));
        }
        @JavascriptInterface public boolean motorDisponible() { return true; }
        @JavascriptInterface public boolean recompiladorDisponible() { return ZaxHerramientas.disponible(MainActivity.this); }
        @JavascriptInterface public void abrirMotor() {
            runOnUiThread(() -> {
                if (!destroyed && !importing && !buildBusy()) openEngine(false);
            });
        }
        // (0.4.53, Zax: «un botón precargar shaders y se haga el proceso sin ejecutar el juego») The game screen with no
        // game: the engine only compiles the shaders' list (ZaxJuego's "precargaShaders"); and whether that is done
        // for this version of the app (ZaxShaderMark)
        @JavascriptInterface public void precargarShaders() {
            runOnUiThread(() -> {
                if (destroyed) return;
                // (0.0.2, Zax: «no hace nada al tocar») a tap that cannot start now says why, instead of nothing
                if (importing || buildBusy()) {
                    try { event(message("shaders").put("mensaje", "Espera un momento: el motor todavía se está preparando. Vuelve a tocar «Precargar shaders» en unos segundos.")); }
                    catch (JSONException impossible) { throw new AssertionError(impossible); }
                    return;
                }
                openEngine(true);
            });
        }
        @JavascriptInterface public boolean shadersListos() { return ZaxShaderMark.ready(MainActivity.this); }
        // (0.0.2 · 229, Zax: «que vuelva a precargar y se genere nuevos los que falta») the shaders the game met since the
        // last whole preload: the button offers them, and a run builds them (the ones already built load from the cache)
        @JavascriptInterface public long shadersNuevos() { return ZaxShaderMark.missing(MainActivity.this); }
        @JavascriptInterface public boolean shadersHechos() { return ZaxShaderMark.listSize(MainActivity.this) > 0 && ZaxShaderMark.missing(MainActivity.this) < ZaxShaderMark.listSize(MainActivity.this); }
        // (0.2.0-beta 137, Zax: «la lista grande de shaders») the player's own bigger list (keys.bin with vertex.bin, and
        // spirv.bin if there is one) from another of their devices, into the engine's folder; «Precargar shaders» then
        // compiles all of it
        // (137, «precarga guiada») the first time the game is ready to play and its shaders were never preloaded: the offer,
        // once (Precargar ahora / Más tarde); the button stays on the page either way
        @JavascriptInterface public void ofrecerPrecarga() {
            runOnUiThread(() -> {
                android.content.SharedPreferences p = getSharedPreferences("zax-inicio", 0);
                if (destroyed || importing || buildBusy() || p.getBoolean("precarga_ofrecida", false)) return;
                p.edit().putBoolean("precarga_ofrecida", true).apply();
                new android.app.AlertDialog.Builder(MainActivity.this)
                    .setTitle(ZaxLang.t("Precargar shaders"))
                    .setMessage(ZaxLang.t("Prepara los gráficos del juego antes de jugar, una sola vez. Así no hay tirones la primera vez que aparece cada efecto. Tarda unos minutos."))
                    .setPositiveButton(ZaxLang.t("Precargar ahora"), (d, w) -> { if (!destroyed && !importing && !buildBusy()) openEngine(true); })
                    .setNegativeButton(ZaxLang.t("Más tarde"), null)
                    .show();
            });
        }
        // (0.2.0-beta 148, Zax: «la opción de exportar shaders precargados, que salga projectzax-shaders») the preloaded
        // shaders (the list, its vertex sources, the SPIR-V and the driver's blob) in one projectzax-shaders.zip, where
        // the player chooses; «Importar lista de shaders» takes it back, here or on another phone
        @JavascriptInterface public boolean shadersExportables() { return new java.io.File(shaderDir(), "keys.bin").isFile(); }
        @JavascriptInterface public void exportarShaders() {
            runOnUiThread(() -> {
                if (destroyed || importing || buildBusy()) return;
                if (!new java.io.File(shaderDir(), "keys.bin").isFile()) { aviso("Aún no hay shaders precargados: toca «Precargar shaders» primero."); return; }
                Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                    .putExtra(Intent.EXTRA_TITLE, SHADERS_ZIP);
                try { startActivityForResult(save, 0x5a21); }
                catch (android.content.ActivityNotFoundException none) { aviso("No hay un selector de archivos en este teléfono."); }
            });
        }
        @JavascriptInterface public void importarListaShaders() {
            runOnUiThread(() -> {
                if (destroyed || importing || buildBusy()) return;
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try { startActivityForResult(pick, 0x5a20); }
                catch (android.content.ActivityNotFoundException none) { aviso("No hay un selector de archivos en este teléfono."); }
            });
        }
        @JavascriptInterface public void prepararMotor(String base, String update, String library, String identity) {
            runOnUiThread(() -> prepareEngine(null, base, update, library, identity));
        }
        @JavascriptInterface public void recompilar(String base,String update) {
            runOnUiThread(() -> prepareEngine(null, base, update));
        }
        // (0.4.30) The same two, with the ZIP of a code mod: it is kept with the installation, beside its library.
        @JavascriptInterface public void prepararMotorConMod(String base, String update, String library, String identity, String mod) {
            runOnUiThread(() -> prepareEngine(mod, base, update, library, identity));
        }
        @JavascriptInterface public void recompilarConMod(String base,String update,String mod) {
            runOnUiThread(() -> prepareEngine(mod, base, update));
        }
        @JavascriptInterface public void consultarCompilacion() { runOnUiThread(() -> pollBuild()); }
        @JavascriptInterface public void reintentarCompilacion() {
            runOnUiThread(() -> {
                java.io.File dir=buildFolder();
                if(dir!=null && !importing && !buildBusy()) launchBuild(dir);
            });
        }
        @JavascriptInterface public void carpeta(){runOnUiThread(()->locations());}
        @JavascriptInterface public void restaurar(){runOnUiThread(()->restoreFolder());}
        // (APK 102) the four files of this folder are the ones of the game that is ready (ZaxExportarBiblioteca.coincide)
        @JavascriptInterface public boolean instaladosEstos(String base, String update, String library, String identity) {
            if (!instalacionLista()) return false;
            Entry b = entries.get(base), u = entries.get(update), l = entries.get(library), i = entries.get(identity);
            if (b == null || u == null || l == null || i == null || b.directory || u.directory || l.directory || i.directory) return false;
            String texto;
            try (InputStream in = openEntry(i)) {
                byte[] bytes = new byte[129];
                int n = in == null ? -1 : in.read(bytes);
                if (n <= 0 || n > 128) return false;
                texto = new String(bytes, 0, n, java.nio.charset.StandardCharsets.US_ASCII);
            } catch (IOException ilegible) { return false; }
            return ZaxExportarBiblioteca.coincide(savedEngineFolder(), b.size, u.size, l.size, texto);
        }
        @JavascriptInterface public boolean almacenamientoHabilitado(){return storageEnabled();}
        @JavascriptInterface public void accesoAlmacenamiento(){runOnUiThread(()->permissionScreen());}
        @JavascriptInterface public void autorizarCarpeta(){
            runOnUiThread(()->{
                if(destroyed||importing||buildBusy()||!contentMode.isEmpty())return;
                // (APK 102) and to write: «Recompilar» leaves the library and its .id beside the game (ZaxExportarBiblioteca)
                Intent grant=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try{startActivityForResult(grant,32);}
                catch(android.content.ActivityNotFoundException failure){error("No hay un selector de carpetas instalado.");}
            });
        }
        @JavascriptInterface public void guardarCarpeta(String id){runOnUiThread(()->rememberLocation(id));}
        @JavascriptInterface public void abrirDirectorio(String id) {
            runOnUiThread(()->{
                if(importing||buildBusy())return;
                if(LOCATIONS.equals(id)){locations();return;}
                Entry e=entries.get(id);
                // (0.0.5c) a card / USB memory the files access cannot read: Android's picker, opened on it
                if(e!=null && "zax".equals(e.uri.getScheme()) && "acceso-volumen".equals(e.uri.getHost())){
                    int i;try{i=Integer.parseInt(e.uri.getLastPathSegment());}catch(RuntimeException bad){i=-1;}
                    try{startActivityForResult(locations.accesoVolumen(i),32);}
                    catch(android.content.ActivityNotFoundException failure){error("No hay un selector de carpetas instalado.");}
                }
                else if(e!=null && "zax".equals(e.uri.getScheme()))event(message("acceso-requerido"));
                else if(e!=null && e.directory)list(e); else error("Esta carpeta ya no está disponible.");
            });
        }
        @JavascriptInterface public void identificar(String id) {
            runOnUiThread(() -> {
                if (destroyed) return;
                Entry e = entries.get(id);
                inspector.execute(() -> {
                    CartridgeIdentity c = e == null || e.directory
                            ? CartridgeIdentity.unknown("Elige un archivo accesible.")
                            : CartridgeIdentity.inspect(e.name, () -> openEntry(e));
                    // (beta 0.1.0) a .id of another version is said now, when it is chosen, not after copying the game
                    String otro = "identity".equals(c.kind) && "reconocido".equals(c.status)
                            ? ValHabarRuntime.idMismatch(MainActivity.this, c.version) : null;
                    try {
                        JSONObject result = message("identidad").put("id",id).put("clase",c.kind)
                                .put("estado",otro != null ? "incompatible" : c.status).put("mensaje",otro != null ? otro : c.message)
                                .put("region",c.region).put("version",c.version);
                        runOnUiThread(() -> event(result));
                    } catch (JSONException impossible) { throw new AssertionError(impossible); }
                });
            });
        }
        @JavascriptInterface public void leer(String id) {
            runOnUiThread(() -> {
                Entry e = entries.get(id);
                if (e == null || e.directory) { error("Selecciona un archivo de la lista."); return; }
                hash(e);
            });
        }
        // (beta 0.1.0, Zax: «no quiero que nada se genere en txt») «Copiar registro»: the end of the engine's logs and of
        // the last build's on the clipboard, no file anywhere; the page says what happened. («Calcular huellas» shows its
        // fingerprints in the page itself.)
        // (0.0.5c, Zax: «en una esquina derecha inferior copiar registro, enviar reporte») the game's Reporte, from the launcher
        // (0.0.7 prueba 424, Zax: «un botón Donar en el inicio») ProjectZax's Ko-fi page, in the browser
        @JavascriptInterface public void donar() { runOnUiThread(() -> { if (!destroyed) ZaxDonar.abrir(MainActivity.this); }); }
        @JavascriptInterface public void enviarReporte() { runOnUiThread(() -> { if (!destroyed) ZaxReporte.abrir(MainActivity.this); }); }
        @JavascriptInterface public void copiarRegistro() {
            new Thread(() -> {
                String said;
                try {
                    String text = ZaxLogExport.text(MainActivity.this);
                    if (text.isEmpty()) said = "Aún no hay registro que copiar.";
                    else {
                        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
                        String[] failed = {null};
                        runOnUiThread(() -> {
                            try { ZaxLogExport.clip(MainActivity.this, text); }
                            catch (RuntimeException e) { failed[0] = String.valueOf(e.getMessage()); }
                            done.countDown();
                        });
                        done.await();
                        said = failed[0] == null ? ZaxLogExport.COPIED : "No se pudo copiar el registro: " + failed[0];
                    }
                } catch (Exception e) { said = "No se pudo copiar el registro: " + e.getMessage(); }
                JSONObject reply = message("registro");
                try { reply.put("mensaje", said); } catch (JSONException impossible) { throw new AssertionError(impossible); }
                runOnUiThread(() -> event(reply));
            }, "zax-registro").start();
        }
        @JavascriptInterface public void pausa(boolean value) { runOnUiThread(() -> { if (active != null) active.pause(value); }); }
        @JavascriptInterface public void cancelar() { runOnUiThread(() -> { if (active != null) { invalidate(); event(message("cancelado")); } }); }
    }

    private boolean importing;

    private String fileStamp(java.io.File dir) {
        if(dir==null) return "";
        StringBuilder stamp=new StringBuilder(dir.getAbsolutePath());
        for(String name:new String[]{"base.cci","actualizacion.cia",ValHabarRuntime.SO,ValHabarRuntime.ID}) {
            java.io.File file=new java.io.File(dir,name);
            if(!file.isFile()) return "";
            stamp.append('|').append(file.length()).append(':').append(file.lastModified());
        }
        return stamp.toString();
    }
    private java.io.File savedEngineFolder() {
        String name = getPreferences(MODE_PRIVATE).getString("engine_set","");
        java.io.File external = getExternalFilesDir(null), dir = name.matches("[a-fA-F0-9-]{36}")
                ? new java.io.File(new java.io.File(getFilesDir(),"valhabar-imports"),name)
                : external == null ? null : new java.io.File(external,"ValHabar");
        return dir;
    }
    private void engineError(String why) {
        try {event(message("motor-error").put("mensaje",why));}
        catch(JSONException impossible) {throw new AssertionError(impossible);}
    }
    /** (0.4.75) The game screen came back with an error: why, read from the engine's log (ZaxFalloMotor), said once in
     *  the page with «Copiar registro» beside it (beta 0.1.0: to the clipboard, no file). */
    private void engineStopped() {
        new Thread(() -> {
            String why = ZaxFalloMotor.porQue(this);
            runOnUiThread(() -> {
                try { event(message("motor-detenido").put("mensaje", why)); }
                catch (JSONException impossible) { throw new AssertionError(impossible); }
            });
        }, "zax-fallo").start();
    }
    private void preflight(java.io.File dir, boolean alreadyChecked) throws Exception {
        if(dir==null || !dir.isDirectory()) throw new IOException("Prepara los cuatro archivos de tu biblioteca antes de jugar.");
        ValHabarRuntime.soloLaNuestra(dir);  // (135: the old pair refused, not renamed)
        if(!alreadyChecked) {
            String[] names={"base.cci","actualizacion.cia",ValHabarRuntime.SO,ValHabarRuntime.ID};
            String[] roles={"base","update","library","identity"};
            String region="";
            for(int i=0;i<names.length;i++) {
                java.io.File file=new java.io.File(dir,names[i]);
                CartridgeIdentity c=CartridgeIdentity.inspect(names[i],()->new java.io.FileInputStream(file));
                if(!roles[i].equals(c.kind) || "incompatible".equals(c.status) || (i!=2 && !"reconocido".equals(c.status)))
                    throw new IOException(names[i]+" · "+c.message);
                if(i==0) region=c.region;
                if(i==1 && !region.equals(c.region)) throw new IOException("La actualización no corresponde a la región de la copia.");
                if(i==2) ValHabarRuntime.checkLibraryRegion(file,region);  // (0.4.75: before the engine opens, not after)
            }
        }
        String key = dir.getParentFile().equals(new java.io.File(getFilesDir(),"valhabar-imports")) ? dir.getName() : "preflight-local";
        ValHabarRuntime.prepare(this,dir,new java.io.File(new java.io.File(getFilesDir(),"valhabar-juego"),key));
    }
    private void openEngine(boolean shadersOnly) {
        if(importing) return;
        importing=true;
        worker.execute(()->{
            try {
                java.io.File dir=savedEngineFolder();
                preflight(dir,false);
                getPreferences(MODE_PRIVATE).edit().putString("engine_stamp",fileStamp(dir)).apply();
                runOnUiThread(()->{
                    importing=false;
                    if(destroyed) return;
                    Intent game=new Intent(this,ZaxJuego.class).putExtra("temaOscuro",true)
                            .putExtra("idioma",ZaxLang.english()?"en":"es");
                    if(shadersOnly) {  // (0.4.53) «Precargar shaders»: its own request, its result read when it comes back
                        ZaxShaderMark.begin(this);
                        startActivityForResult(game.putExtra("precargaShaders",true),24);
                    } else startActivityForResult(game,23);
                });
            } catch(Exception e) {
                runOnUiThread(()->{importing=false;engineError(e.getMessage()==null?"No se pudo iniciar el motor local.":e.getMessage());});
            }
        });
    }
    private void prepareEngine(String modHandle, String... handles) {
        if (destroyed || importing || buildBusy()) return;
        if (handles.length == 2 && !ZaxHerramientas.disponible(this)) {  // (beta 0.1.0: before copying the game, not after)
            error("En esta versión el código del juego se prepara en la PC, con el recompilador del port de PC: pon su .so y su .id junto "
                    + "al juego y pulsa «Usar juego preparado».");
            return;
        }
        final Entry modZip = modHandle == null ? null : entries.get(modHandle);
        if (modHandle != null && (modZip == null || modZip.directory)) {
            error("Selecciona el ZIP del mod de código.");
            return;
        }
        Entry[] files = new Entry[handles.length];
        long size = modZip != null && modZip.size > 0 ? modZip.size : 0;
        boolean known = true;
        for (int i = 0; i < handles.length; i++) {
            files[i] = entries.get(handles[i]);
            if (files[i] == null || files[i].directory) {
                error("Selecciona juego, actualización, biblioteca y su identificador.");
                return;
            }
            if (files[i].size < 0) known = false;
            else if(size <= Long.MAX_VALUE-files[i].size) size += files[i].size;
            else { engineError("El proveedor devolvió tamaños inválidos."); return; }
        }
        final long total = known ? size : -1;
        java.io.File root = new java.io.File(getFilesDir(), "valhabar-imports");
        if (total > 0 && total > Math.max(0,getFilesDir().getUsableSpace()-64L*1024*1024)) {
            error("Espacio insuficiente para la copia privada y la preparación del juego.");
            return;
        }
        importing = true;
        Job job = begin();
        worker.execute(() -> {
            java.io.File target = new java.io.File(root, UUID.randomUUID().toString());
            boolean complete = false;
            try {
                if (!target.mkdirs()) throw new IOException("No se pudo crear la biblioteca privada.");
                String[] names = {"base.cci", "actualizacion.cia", ValHabarRuntime.SO, ValHabarRuntime.ID};
                long bytes = 0, last = 0;
                byte[] block = new byte[256 * 1024];
                for (int i = 0; i < files.length; i++) {
                    Entry entry = files[i];
                    send(job,message("motor-etapa").put("etapa","Copiando " + entry.name));

                    java.io.File local = new java.io.File(target, names[i]);
                    try (InputStream in = openEntry(entry);
                         java.io.FileOutputStream out = new java.io.FileOutputStream(local)) {
                        if (in == null) throw new IOException("Sin acceso a uno de los archivos.");
                        int n;
                        while ((n = in.read(block)) != -1) {
                            job.checkpoint();
                            out.write(block,0,n);
                            bytes += n;
                            long now = SystemClock.elapsedRealtime();
                            if (now - last >= 180) {
                                long pc = total > 0 ? Math.min(99,(long)(100.0*bytes/total)) : -1;
                                send(job,message("motor-avance").put("porcentaje",pc).put("bytes",bytes));
                                last = now;
                            }
                        }
                    }
                }
                send(job,message("motor-etapa").put("etapa","Verificando los archivos seleccionados"));
                String[] roles = {"base", "update", "library", "identity"};
                String region = "";
                for (int i=0;i<files.length;i++) {
                    job.checkpoint();
                    java.io.File file = new java.io.File(target,names[i]);
                    CartridgeIdentity info = CartridgeIdentity.inspect(names[i], () -> new java.io.FileInputStream(file));
                    if (!roles[i].equals(info.kind) || ("incompatible".equals(info.status))
                            || (i!=2 && !"reconocido".equals(info.status)))
                        throw new IOException("No se pudo preparar " + files[i].name + ". " + info.message);
                    if (i==0) region=info.region;
                    if (i==1 && !region.equals(info.region)) throw new IOException("Juego y actualización de regiones diferentes.");
                    if (i==2) ValHabarRuntime.checkLibraryRegion(file, region);  // (0.4.75: a library of the other region)
                }
                job.checkpoint();
                String modName = "";
                if (modZip != null) {
                    send(job,message("motor-etapa").put("etapa","Extrayendo el mod de código"));
                    long[] shown = {0};
                    modName = CodeModZip.extract(() -> openEntry(modZip), new java.io.File(target,"mods"), modZip.name,
                        job::checkpoint, done -> {
                            long now = SystemClock.elapsedRealtime();
                            if (now - shown[0] < 180) return;
                            shown[0] = now;
                            try { send(job,message("motor-avance").put("porcentaje",-1).put("bytes",done)); }
                            catch (JSONException impossible) { throw new AssertionError(impossible); }
                        });
                    if (ValHabarRuntime.codeMods(target) == null)
                        throw new IOException("El mod de código no quedó en su carpeta.");
                }
                final String withMod = modName;
                if (files.length == 2) {
                    // (APK 102) where the game was chosen: the library and its .id go there when the build is done
                    String destino = ZaxExportarBiblioteca.destinoDe(files[0], entries.get(files[0].parent));
                    if (!getPreferences(MODE_PRIVATE).edit().putString("build_set",target.getName())
                            .putString("export_destino",destino).commit())
                        throw new IOException("No se pudo guardar la recompilación.");
                    complete = true;
                    runOnUiThread(() -> {
                        importing=false;
                        if (!current(job)) return;
                        active=null;
                        launchBuild(target);
                    });
                    return;
                }
                send(job,message("motor-etapa").put("etapa","Preparando los datos del motor"));
                preflight(target,true);
                if(!getPreferences(MODE_PRIVATE).edit().putString("engine_set",target.getName()).putString("engine_stamp",fileStamp(target)).remove("build_set").commit())
                    throw new IOException("No se pudo guardar la selección privada.");
                complete = true;
                runOnUiThread(() -> {
                    importing = false;
                    if (!current(job)) return;
                    active = null;
                    try { event(message("motor-listo").put("mod",withMod)); }
                    catch (JSONException impossible) { throw new AssertionError(impossible); }
                });
            } catch (Exception failure) {
                runOnUiThread(() -> importing=false);
                fail(job, failure.getMessage()==null ? "No se pudo preparar la biblioteca privada." : failure.getMessage());
            } finally {
                if (!complete) CodeModZip.discard(target);
            }
        });
    }
    private long startedAt;
    private boolean buildBusy() {
        return ZaxBuild.busy() || (startedAt>0 && SystemClock.elapsedRealtime()-startedAt<8000);
    }
    private java.io.File buildFolder() {
        String id=getPreferences(MODE_PRIVATE).getString("build_set","");
        return id.matches("[a-fA-F0-9-]{36}") ? new java.io.File(new java.io.File(getFilesDir(),"valhabar-imports"),id) : null;
    }
    private void launchBuild(java.io.File folder) {
        try {
            ZaxBuild.start(this,folder);
            startedAt=SystemClock.elapsedRealtime();
        } catch(Exception ex) { startedAt=0; error(ex.getMessage()); }
    }
    /** (beta 0.1.0) Without the recompiler in the APK, a «Recompilar» pressed before (it stopped at once) left its build set
     *  behind: the page showed «Hay una recompilación interrumpida» forever, over any other message, and the private
     *  copy of the game and update (gigabytes) stayed. Both go. */
    private boolean dropBuildWithoutRecompiler() {
        if (ZaxHerramientas.disponible(this)) return false;
        java.io.File dir = buildFolder();
        if (dir != null) {
            boolean enUso = dir.getName().equals(getPreferences(MODE_PRIVATE).getString("engine_set",""));
            getPreferences(MODE_PRIVATE).edit().remove("build_set").apply();
            if (!enUso) worker.execute(() -> CodeModZip.discard(dir));
        }
        return true;
    }
    private void pollBuild() {
        if (dropBuildWithoutRecompiler()) return;
        java.io.File dir=buildFolder();
        if (dir==null || importing || destroyed) return;
        try {
            JSONObject state=ZaxBuild.snapshot(this,dir);
            String status=state.getString("estado");
            if (ZaxBuild.busy()) startedAt=0;
            if (buildBusy() && !ZaxBuild.busy()) {
                event(message("compilacion").put("estado","running").put("etapa","Iniciando recompilador"));
                return;
            }
            if (status.equals("done") || (status.equals("idle") && new java.io.File(dir,ValHabarRuntime.ID).isFile())) {
                importing=true;
                event(message("compilacion").put("estado","running").put("etapa","Verificando la instalación"));
                worker.execute(() -> {
                    try {
                        preflight(dir,false);
                        if (!getPreferences(MODE_PRIVATE).edit().putString("engine_set",dir.getName())
                                .putString("engine_stamp",fileStamp(dir)).remove("build_set").commit())
                            throw new IOException("No se pudo guardar la instalación.");
                        runOnUiThread(() -> { importing=false; event(message("motor-listo")); });
                        // (APK 102, Zax: «que se genere los archivos») the library and its .id beside the game
                        String destino = getPreferences(MODE_PRIVATE).getString("export_destino","");
                        getPreferences(MODE_PRIVATE).edit().remove("export_destino").apply();
                        if (!destino.isEmpty()) exportLibrary(dir, destino, true);
                    } catch(Exception ex) {
                        getPreferences(MODE_PRIVATE).edit().remove("build_set").apply();
                        runOnUiThread(() -> { importing=false; error(ex.getMessage()); });
                    }
                });
            } else event(state);
        } catch(JSONException ex) { error("No se pudo leer el estado del recompilador."); }
    }
    private static final String LOCATIONS = "@ubicaciones";
    private boolean storageEnabled(){return locations.storageEnabled();}
    private java.io.File checkedFile(java.io.File path) throws IOException {return locations.checkedFile(path);}
    private InputStream openEntry(Entry e) throws IOException {
        if("file".equals(e.uri.getScheme())) return new java.io.FileInputStream(checkedFile(new java.io.File(e.uri.getPath())));
        return getContentResolver().openInputStream(e.uri);
    }
    private void locations() {
        if (importing || destroyed || buildBusy()) return;
        Job job=begin();
        worker.execute(()->{
            try {
                List<Entry> dirs=locations.roots(job.signal);
                publishList(job,null,dirs);
            } catch(Exception ex){ fail(job,"No se pudieron abrir las ubicaciones."); }
        });
    }
    /** (APK 102, Zax: «por qué no aparecen añadidos al volver a entrar al launcher») The launcher opens again the folder it
     *  showed last (where the player chose the game): the page finds its four files there and adds them by itself.
     *  Ubicaciones when that folder is gone. */
    private void restoreFolder() {
        if (importing || destroyed || buildBusy()) return;
        String saved = getPreferences(MODE_PRIVATE).getString("ultima_carpeta", "");
        if (saved.isEmpty()) { locations(); return; }
        Job job = begin();
        worker.execute(() -> {
            List<Entry> cadena = locations.volverA(saved);
            runOnUiThread(() -> {
                if (!current(job)) return;
                active = null;
                if (cadena == null || cadena.isEmpty()) { locations(); return; }
                for (Entry e : cadena) entries.put(e.token, e);
                list(cadena.get(cadena.size() - 1));
            });
        });
    }
    private volatile boolean exporting;
    /** (APK 102) The installation's library and its .id written beside the game (ZaxExportarBiblioteca), on the worker;
     *  the page says it and lists the folder again. `replace`: after a new build, an older pair there is moved aside. */
    private void exportLibrary(java.io.File install, String destino, boolean replace) {
        if (exporting) return;
        exporting = true;
        worker.execute(() -> {
            try {
                ZaxExportarBiblioteca.Resultado r = ZaxExportarBiblioteca.exportar(this, install, destino, replace);
                if (!r.escrito) return;
                JSONObject said = message("biblioteca-guardada").put("carpeta", r.carpeta).put("apartado", r.apartado);
                runOnUiThread(() -> event(said));
            } catch (Exception e) {
                android.util.Log.w("MH4U", "library beside the game: " + e);
                String why = e.getMessage() == null ? "No se pudo dejar la biblioteca junto al juego." : e.getMessage();
                runOnUiThread(() -> error(why));
            } finally {
                exporting = false;
            }
        });
    }
    /** (APK 102) A folder that holds the ready game (its game and update by size) but not its library and .id: they are
     *  written there (an installation made before APK 102, or a build that finished with the launcher closed). A folder
     *  with a pair of its own keeps it. */
    private void exportIfGameHere(List<Entry> files, Entry folder) {
        if (exporting || !"".equals(getPreferences(MODE_PRIVATE).getString("build_set","")) || ZaxBuild.busy()) return;
        java.io.File install = savedEngineFolder();
        String stamp = fileStamp(install);
        if (stamp.isEmpty() || !stamp.equals(getPreferences(MODE_PRIVATE).getString("engine_stamp",""))) return;
        long base = new java.io.File(install, "base.cci").length(), update = new java.io.File(install, "actualizacion.cia").length();
        boolean hasBase = false, hasUpdate = false, hasSo = false, hasId = false;
        for (Entry e : files) {
            if (e.directory) continue;
            hasBase |= e.size == base;
            hasUpdate |= e.size == update;
            // (135) only the pair of now counts as the folder's own: an old one is not taken
            hasSo |= ZaxExportarBiblioteca.SO.equals(e.name);
            hasId |= ZaxExportarBiblioteca.ID.equals(e.name);
        }
        String destino = ZaxExportarBiblioteca.destinoDeCarpeta(folder);
        if (hasBase && hasUpdate && !hasSo && !hasId && !destino.isEmpty()) exportLibrary(install, destino, false);
    }
    private void rememberLocation(String token) {
        Entry e=entries.get(token);
        if(e==null||!e.directory||importing||buildBusy())return;
        if("file".equals(e.uri.getScheme())){
            java.util.Set<String> saved=new java.util.LinkedHashSet<>(getPreferences(MODE_PRIVATE)
                .getStringSet("zax_folder_bookmarks",java.util.Collections.emptySet()));
            saved.add(e.uri.getPath());
            getPreferences(MODE_PRIVATE).edit().putStringSet("zax_folder_bookmarks",saved).apply();
        } else {
            java.util.Set<String> saved=new java.util.LinkedHashSet<>(getPreferences(MODE_PRIVATE)
                .getStringSet("zax_tree_bookmarks",java.util.Collections.emptySet()));
            saved.add(e.uri.toString());
            getPreferences(MODE_PRIVATE).edit().putStringSet("zax_tree_bookmarks",saved).apply();
        }
        try{event(message("carpeta-guardada").put("nombre",e.name));}catch(JSONException ignored){}
    }
    private void permissionScreen() {
        if(storageEnabled()){locations();return;}
        if(android.os.Build.VERSION.SDK_INT>=30){
            try { startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                     Uri.parse("package:"+getPackageName())),31); }
            catch(android.content.ActivityNotFoundException unavailable){error("El teléfono no ofrece este ajuste.");}
        } else requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE},31);
    }
    @Override public void onRequestPermissionsResult(int request,String[] perms,int[] results){
        super.onRequestPermissionsResult(request,perms,results); if(request==31)locations();
    }
    /** (137) The chosen files of a shader list into files/motor/user/cache/pipelines: keys.bin and vertex.bin (and
     *  spirv.bin) by their names; the ones there before are kept beside them (.antes), and the preload's mark goes, so the
     *  next «Precargar shaders» compiles the new list. */
    static final String SHADERS_ZIP = "projectzax-shaders.zip";
    private java.io.File shaderDir() { return new java.io.File(getFilesDir(), "motor/user/cache/pipelines"); }
    /** (148) A file of the preloaded shaders: the list's three and the driver's blob (driver-<vendor>-<device>-<uuid>.bin). */
    static boolean shaderFile(String name) {
        return name.equals("keys.bin") || name.equals("vertex.bin") || name.equals("spirv.bin") || name.matches("driver-[A-Za-z0-9_.-]{1,120}\\.bin");
    }
    /** (148) projectzax-shaders.zip into the chosen document. */
    private void exportShaders(Intent data) {
        if (data == null || data.getData() == null) return;
        android.net.Uri target = data.getData();
        new Thread(() -> {
            int n = 0; String note;
            java.io.File[] files = shaderDir().listFiles();
            try (java.io.OutputStream raw = getContentResolver().openOutputStream(target, "wt");
                 java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(new java.io.BufferedOutputStream(raw))) {
                if (raw == null) throw new java.io.IOException("no se pudo abrir el destino");
                byte[] b = new byte[1 << 16];
                if (files != null) for (java.io.File f : files) {
                    if (!f.isFile() || !shaderFile(f.getName())) continue;
                    zip.putNextEntry(new java.util.zip.ZipEntry("projectzax-shaders/" + f.getName()));
                    try (java.io.InputStream in = new java.io.FileInputStream(f)) { for (int k; (k = in.read(b)) > 0;) zip.write(b, 0, k); }
                    zip.closeEntry(); n++;
                }
                zip.putNextEntry(new java.util.zip.ZipEntry("projectzax-shaders/LEEME.txt"));
                zip.write(("Shaders precargados de MH4U-Project Zax (" + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(new java.util.Date()) + ").\n"
                    + "Para usarlos en otro teléfono: en el lanzador, «Importar lista de shaders», elige este ZIP y después «Precargar shaders».\n"
                    + "keys.bin, vertex.bin y spirv.bin sirven en cualquier teléfono; driver-….bin solo en uno con la misma GPU y el mismo controlador (en otro se ignora).\n\n"
                    + "Preloaded shaders of MH4U-Project Zax. On another phone: in the launcher, «Import shader list», choose this ZIP, then «Preload shaders».\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
                note = n == 0 ? "No se exportó nada." : "Shaders exportados en " + SHADERS_ZIP + ".";
            } catch (Exception e) {
                note = "No se pudieron exportar los shaders: " + e.getMessage();
            }
            final String say = note;
            runOnUiThread(() -> aviso(say));
        }, "zax-exportar-shaders").start();
    }
    private void aviso(String text) { android.widget.Toast.makeText(this, ZaxLang.t(text), android.widget.Toast.LENGTH_LONG).show(); }
    private void importShaderList(Intent data) {
        if (data == null) return;
        java.util.List<android.net.Uri> uris = new java.util.ArrayList<>();
        if (data.getClipData() != null)
            for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        java.io.File dir = new java.io.File(getFilesDir(), "motor/user/cache/pipelines");
        new Thread(() -> {
            int copied = 0; boolean keys = false, vertex = false; String wrong = "";
            dir.mkdirs();
            for (android.net.Uri u : uris) {
                String name = "";
                try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (c != null && c.moveToFirst()) name = c.getString(0);
                } catch (Exception ignored) {}
                if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {  // (148: projectzax-shaders.zip)
                    try (java.io.InputStream raw = getContentResolver().openInputStream(u);
                         java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new java.io.BufferedInputStream(raw))) {
                        int entries = 0;
                        for (java.util.zip.ZipEntry e; (e = zip.getNextEntry()) != null;) {
                            if (++entries > 64) break;
                            String inner = e.getName().replace('\\', '/');
                            inner = inner.substring(inner.lastIndexOf('/') + 1);
                            if (e.isDirectory() || !shaderFile(inner)) continue;
                            java.io.File target = new java.io.File(dir, inner), temp = new java.io.File(dir, inner + ".nuevo");
                            try (java.io.OutputStream out = new java.io.FileOutputStream(temp)) {
                                byte[] b = new byte[1 << 16]; long total = 0;
                                for (int n; (n = zip.read(b)) > 0;) { total += n; if (total > (512L << 20)) throw new java.io.IOException("demasiado grande"); out.write(b, 0, n); }
                            } catch (java.io.IOException bad) { temp.delete(); continue; }
                            if (target.exists()) { java.io.File old = new java.io.File(dir, inner + ".antes"); old.delete(); target.renameTo(old); }
                            if (temp.renameTo(target)) { copied++; keys |= inner.equals("keys.bin"); vertex |= inner.equals("vertex.bin"); }
                        }
                    } catch (Exception bad) { wrong = name; }
                    continue;
                }
                if (!shaderFile(name)) { wrong = name; continue; }
                java.io.File target = new java.io.File(dir, name), temp = new java.io.File(dir, name + ".nuevo");
                try (java.io.InputStream in = getContentResolver().openInputStream(u); java.io.OutputStream out = new java.io.FileOutputStream(temp)) {
                    if (in == null) continue;
                    byte[] b = new byte[1 << 16]; int n;
                    while ((n = in.read(b)) > 0) out.write(b, 0, n);
                } catch (java.io.IOException e) { temp.delete(); continue; }
                if (target.exists()) { java.io.File old = new java.io.File(dir, name + ".antes"); old.delete(); target.renameTo(old); }
                if (temp.renameTo(target)) { copied++; keys |= name.equals("keys.bin"); vertex |= name.equals("vertex.bin"); }
            }
            if (copied > 0) new java.io.File(dir, "precarga.txt").delete();
            final String note = copied == 0 ? (wrong.isEmpty() ? "No se copió nada." : "«" + wrong + "» no es parte de una lista de shaders (keys.bin, vertex.bin, spirv.bin o projectzax-shaders.zip).")
                : !keys || !vertex ? "Copiados " + copied + ". Falta " + (!keys ? "keys.bin" : "vertex.bin") + ": elige los dos juntos."
                : "Lista de shaders importada. Toca «Precargar shaders» para compilarla.";
            runOnUiThread(() -> aviso(note));
        }, "zax-lista-shaders").start();
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if(code==0x5a20){importShaderList(result==RESULT_OK?data:null);return;}  // (137)
        if(code==0x5a21){exportShaders(result==RESULT_OK?data:null);return;}  // (148)
        if(code==31)locations();
        if(code==32&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            try{
                try {
                    getContentResolver().takePersistableUriPermission(data.getData(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (SecurityException soloLectura) {  // (a provider that grants reading only: as before)
                    getContentResolver().takePersistableUriPermission(data.getData(),Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
                locations();
            }catch(SecurityException expired){error("La carpeta no concedió acceso de lectura.");}
        }
        if(code==23 && result==RESULT_FIRST_USER)engineStopped();
        if(code==23) {  // (0.0.7 prueba 427) the game asked to close the app or to open again
            String way=ZaxPregunta.leerMarca(this);
            if(way.equals("salir")){finishAndRemoveTask();return;}
            if(way.equals("reiniciar"))new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{
                if(!destroyed && !importing && !buildBusy()) openEngine(false);
            },900);
        }
        if(code==24) {  // (0.4.53) «Precargar shaders» is back: how it went, in the page's notice
            try {event(message("shaders").put("mensaje",ZaxShaderMark.outcome(this)));}
            catch(JSONException impossible) {throw new AssertionError(impossible);}
        }
    }

    private void list(Entry directory) {
        Job job = begin();
        worker.execute(() -> {
            try { publishList(job,directory,locations.children(job.signal,directory)); }
            catch (Exception e) { fail(job,"No se pudo leer esta carpeta."); }
        });
    }
    private void publishList(Job job, Entry parent, List<Entry> files) throws JSONException {
        JSONArray array = new JSONArray();
        for (Entry e:files) array.put(e.json());
        JSONObject result = message("lista").put("ruta",parent == null ? "Ubicaciones" : parent.name)
                .put("directorio",parent==null ? LOCATIONS : parent.token).put("padre",parent == null ? "" : parent.parent).put("entradas",array);
        runOnUiThread(() -> {
            if (!current(job)) return;
            if (parent != null) {
                entries.put(parent.token,parent);
                String path=parent.name;
                Entry ancestor=entries.get(parent.parent);
                while (ancestor!=null) { path=ancestor.name+" / "+path; ancestor=entries.get(ancestor.parent); }
                try {result.put("ruta",path).put("directorio",parent.token);} catch(JSONException ex) {throw new AssertionError(ex);}
            }
            for (Entry e:files) entries.put(e.token,e);
            active=null; event(result);
            if (parent != null) {  // (APK 102) the folder to open again next time, and the library beside the ready game
                String here = ZaxExportarBiblioteca.destinoDeCarpeta(parent);
                if (!here.isEmpty()) getPreferences(MODE_PRIVATE).edit().putString("ultima_carpeta", here).apply();
                exportIfGameHere(files, parent);
            }
        });
    }

    private void hash(Entry entry) {
        Job job = begin();
        worker.execute(() -> {
            try (InputStream in = openEntry(entry)) {
                if (in == null) throw new IOException();
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] block = new byte[128 * 1024];
                long total=0, last=0;
                while (true) {
                    job.checkpoint();
                    int n=in.read(block);
                    if (n < 0) break;
                    digest.update(block,0,n); total+=n;
                    long now = SystemClock.elapsedRealtime();
                    if (now-last>=140) {
                        long pc = entry.size > 0 ? Math.min(99,(long)(100.0*total/entry.size)) : -1;
                        send(job,message("avance").put("porcentaje",pc).put("bytes",total)); last=now;
                    }
                }
                StringBuilder sha = new StringBuilder(64);
                for (byte b : digest.digest()) sha.append(Character.forDigit((b >>> 4) & 15,16)).append(Character.forDigit(b & 15,16));
                JSONObject result=message("fin").put("huella",sha.toString()).put("bytes",total).put("nombre",entry.name);
                runOnUiThread(() -> { if(current(job)) { active=null; event(result); } });
            } catch (Exception e) { fail(job,"No se pudo terminar la lectura. Comprueba el acceso al archivo."); }
        });
    }
    private Job begin() { invalidate(); active=new Job(); return active; }
    private void invalidate() { if(active!=null) active.stop(); active=null; }
    private boolean current(Job job) { return !destroyed && active==job && !job.signal.isCanceled(); }
    private void send(Job job, JSONObject data) { runOnUiThread(() -> { if(current(job)) event(data); }); }
    private void fail(Job job, String text) {
        runOnUiThread(() -> { if(current(job)) { active=null; error(text); } });
    }
    private static JSONObject message(String type) {
        JSONObject object=new JSONObject();
        try { object.put("tipo",type); } catch(JSONException impossible) { throw new AssertionError(impossible); }
        return object;
    }
    private void error(String text) {
        try { event(message("error").put("mensaje",text)); } catch(JSONException impossible) { throw new AssertionError(impossible); }
    }
    private void event(JSONObject data) {
        if(destroyed) return;
        // (0.4.65) what this side says (a check's outcome, an error), in the page's language
        if(ZaxLang.english()){
            for(String key:new String[]{"mensaje","texto","detalle","titulo","etapa"}){
                String said=data.optString(key,null);
                if(said!=null && !said.isEmpty())try{data.put(key,ZaxLang.t(said));}catch(JSONException ignored){}
            }
        }
        if (!pageReady) { pending=data; return; }
        String json=data.toString().replace("\u2028","\\u2028").replace("\u2029","\\u2029");
        view.evaluateJavascript("window.estucheEvento && window.estucheEvento("+json+")",null);
    }
    // (0.0.4 · 239) back from «install unknown apps» with it on: the waiting update installs without a second tap
    @Override protected void onResume() {
        super.onResume();
        ZaxInstalacion.reanudar(this);
    }
    @Override public void onBackPressed() {
        if (ZaxReporte.cerrar(this)) return;  // (0.0.5c: a report open over the launcher)
        view.evaluateJavascript("typeof window.estucheAtras === 'function' && window.estucheAtras() === true",
                value -> { if (!"true".equals(value) && !destroyed) finish(); });
    }
    @Override protected void onDestroy() {
        destroyed=true; invalidate(); worker.shutdownNow(); inspector.shutdownNow();
        ZaxInstalacion.oyente=null;
        entries.clear();
        view.removeJavascriptInterface("Estuche"); view.destroy();
        super.onDestroy();
    }
}
