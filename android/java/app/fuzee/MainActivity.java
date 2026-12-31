package app.fuzee;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

import org.json.JSONException;

import java.io.IOException;

/** Muestra la pantalla y la conecta con el generador, que está en Rust. */
public class MainActivity extends Activity {
    static {
        System.loadLibrary("fuzee");
    }

    private static final long CHECK_EVERY_MS = 12 * 60 * 60 * 1000;

    static native String generate(String word, int len, boolean symbols);

    static native boolean isNewer(String candidate, String installed);

    private WebView web;
    private boolean pageReady;
    private long lastCheck;
    private volatile Updater.Release update;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            getWindow().setNavigationBarColor(getColor(R.color.ground));
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            // Que la contraseña no quede a la vista en la lista de apps recientes.
            setRecentsScreenshotEnabled(false);
        }

        web = new WebView(this) {
            @Override
            public InputConnection onCreateInputConnection(EditorInfo info) {
                InputConnection connection = super.onCreateInputConnection(info);
                // Que el teclado no aprenda la palabra base.
                info.imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
                return connection;
            }
        };
        web.setBackgroundColor(getColor(R.color.ground));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setBlockNetworkLoads(true);
        // Con letra más grande, las 10 columnas de la contraseña se encimarían.
        settings.setTextZoom(Math.min(settings.getTextZoom(), 130));
        web.addJavascriptInterface(new Bridge(), "Fuzee");
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
        Updater.onFailure = () -> showUpdate("failed");
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Para cuando la app queda abierta varios días.
        if (pageReady && SystemClock.elapsedRealtime() - lastCheck > CHECK_EVERY_MS) {
            checkForUpdate();
        }
    }

    @Override
    protected void onDestroy() {
        Updater.onFailure = null;
        web.destroy();
        super.onDestroy();
    }

    private void checkForUpdate() {
        lastCheck = SystemClock.elapsedRealtime();
        new Thread(() -> {
            try {
                update = Updater.check(this);
                if (update != null) {
                    showUpdate("available");
                }
            } catch (IOException | JSONException e) {
                // Sin conexión no hay nada que avisar: se vuelve a intentar al abrir la app.
                Log.i("Fuzee", "No se pudo buscar actualizaciones", e);
            }
        }).start();
    }

    private void showUpdate(String state) {
        Updater.Release release = update;
        runOnUiThread(() -> {
            if (release != null && !isDestroyed()) {
                // `isNewer` ya comprobó que la versión son solo números y puntos.
                web.evaluateJavascript("showUpdate('" + state + "', '" + release.version + "')", null);
            }
        });
    }

    private final class Bridge {
        @JavascriptInterface
        public String generate(String word, int len, boolean symbols) {
            return MainActivity.generate(word, len, symbols);
        }

        /** La pantalla ya puede mostrar avisos. */
        @JavascriptInterface
        public void ready() {
            runOnUiThread(() -> {
                pageReady = true;
                checkForUpdate();
            });
        }

        @JavascriptInterface
        public void installUpdate() {
            new Thread(() -> {
                try {
                    Updater.install(MainActivity.this, update);
                } catch (IOException | RuntimeException e) {
                    Log.w("Fuzee", "No se pudo actualizar", e);
                    showUpdate("failed");
                }
            }).start();
        }

        @JavascriptInterface
        public void copy(String password) {
            runOnUiThread(() -> {
                ClipData clip = ClipData.newPlainText("Contraseña", password);
                // Marca el contenido como sensible: Android 13+ no lo muestra al copiar.
                PersistableBundle extras = new PersistableBundle();
                extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
                clip.getDescription().setExtras(extras);
                getSystemService(ClipboardManager.class).setPrimaryClip(clip);
            });
        }
    }
}
