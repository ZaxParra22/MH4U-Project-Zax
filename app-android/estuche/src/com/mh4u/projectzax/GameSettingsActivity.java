package com.mh4u.projectzax;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.List;

/** A non-exported settings window above the running SDL activity. */
public final class GameSettingsActivity extends Activity {
    public static final String EXTRA_PANEL = "panelTactilOriginal";
    public static final String EXTRA_PROFILE = "perfilControles";
    private static final String ASSETS = "file:///android_asset/";
    private static final String PAGE = ASSETS + "ajustes-juego.html";
    private static final List<String> PANELS = Arrays.asList("paneles/ajustes.html", "paneles/controles.html",
            "practica.html", "efectos.html", "creditos.html");
    private WebView web;
    private String perfilGuardado;
    private boolean panelVisible;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ZaxScreen.expand(this);
        panelVisible = getIntent().getBooleanExtra(EXTRA_PANEL, false);
        if (state != null) perfilGuardado = state.getString(EXTRA_PROFILE);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowFileAccessFromFileURLs(false);
        web.getSettings().setAllowUniversalAccessFromFileURLs(false);
        web.getSettings().setBlockNetworkLoads(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (request.isForMainFrame()) return !PAGE.equals(url);
                return !(url.startsWith(ASSETS) && PANELS.contains(url.substring(ASSETS.length())));
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String path = uri.getPath();
                if ("file".equals(uri.getScheme()) && android.text.TextUtils.isEmpty(uri.getAuthority())
                        && path != null && path.startsWith("/android_asset/") && !path.contains("..")
                        && !path.contains("\\")) return null;
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            }
        });
        web.addJavascriptInterface(new Bridge(), "Estuche");
        setContentView(web);
        web.loadUrl(PAGE);
    }

    private final class Bridge {
        @JavascriptInterface public String leerAjustesMotor() { return MotorSettings.read(GameSettingsActivity.this); }
        @JavascriptInterface public String guardarAjustesMotor(int scale, boolean fps) { return MotorSettings.write(GameSettingsActivity.this, scale, fps); }
        @JavascriptInterface public String leerPerfilControles() { return MotorSettings.readControls(GameSettingsActivity.this); }
        @JavascriptInterface public String guardarPerfilControles(String raw) {
            String result = MotorSettings.writeControls(GameSettingsActivity.this, raw);
            try {
                JSONObject saved = new JSONObject(result);
                if (saved.getBoolean("ok")) {
                    String perfil = saved.getJSONObject("perfil").toString();
                    runOnUiThread(() -> perfilGuardado = perfil);
                }
            } catch (org.json.JSONException ignored) { }
            return result;
        }
        // (0.4.30) No mod is chosen here any more: the page's Mods section stays hidden.
        @JavascriptInterface public String estadoMod() { return "null"; }
        @JavascriptInterface public String activarMod(boolean activar) { return estadoMod(); }
        @JavascriptInterface public boolean panelOriginalVisible() { return panelVisible; }
        @JavascriptInterface public void cambiarPanelOriginal(boolean visible) {
            runOnUiThread(() -> { panelVisible = visible; finish(); });
        }
        @JavascriptInterface public void volverAlJuego() { runOnUiThread(GameSettingsActivity.this::finish); }
    }

    @Override public void onBackPressed() {
        web.evaluateJavascript("typeof window.volverEnJuego === 'function' && (volverEnJuego(),true)",
                result -> { if (!"true".equals(result) && !isFinishing()) finish(); });
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(EXTRA_PROFILE, perfilGuardado);
    }
    @Override public void finish() {
        Intent result = new Intent().putExtra(EXTRA_PANEL, panelVisible);
        if (perfilGuardado != null) result.putExtra(EXTRA_PROFILE, perfilGuardado);
        setResult(RESULT_OK, result);
        super.finish();
    }
    @Override protected void onDestroy() {
        web.removeJavascriptInterface("Estuche");
        web.destroy();
        super.onDestroy();
    }
}
