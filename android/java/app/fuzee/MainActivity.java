package app.fuzee;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

/** Muestra la pantalla y la conecta con el generador, que está en Rust. */
public class MainActivity extends Activity {
    static {
        System.loadLibrary("fuzee");
    }

    static native String generate(String word, int len, boolean symbols);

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

        WebView web = new WebView(this) {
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
    }

    private final class Bridge {
        @JavascriptInterface
        public String generate(String word, int len, boolean symbols) {
            return MainActivity.generate(word, len, symbols);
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
