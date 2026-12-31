package app.fuzee;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Busca la última release en GitHub y la instala cuando se le pide.
 *
 * Android rechaza cualquier APK que no esté firmado con la misma clave que la app
 * instalada, así que una descarga alterada no llega a instalarse.
 */
final class Updater {
    private static final String LATEST =
            "https://api.github.com/repos/AndresArreguy/fuzee-password/releases/latest";
    private static final String DOWNLOADS =
            "https://github.com/AndresArreguy/fuzee-password/releases/download/";
    private static final String APK = "fuzee.apk";
    private static final int MAX_JSON = 1 << 20;
    private static final int MAX_APK = 50 << 20;

    static final class Release {
        final String version;
        final String url;

        Release(String version, String url) {
            this.version = version;
            this.url = url;
        }
    }

    /** Se llama si la instalación falla o se cancela. Si sale bien, Android cierra la app. */
    static volatile Runnable onFailure;

    private Updater() {}

    /** La release más nueva que la instalada, o null si no hay. No llamar desde el hilo principal. */
    static Release check(Context context) throws IOException, JSONException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        HttpURLConnection connection = open(LATEST);
        try {
            if (connection.getResponseCode() == HttpURLConnection.HTTP_NOT_FOUND) {
                return null; // Todavía no hay releases.
            }
            copy(connection, body, MAX_JSON);
        } finally {
            connection.disconnect();
        }

        JSONObject release = new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
        String version = release.getString("tag_name").replaceFirst("^v", "");
        if (!MainActivity.isNewer(version, installedVersion(context))) {
            return null;
        }
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String url = asset.getString("browser_download_url");
            if (APK.equals(asset.getString("name")) && url.startsWith(DOWNLOADS)) {
                return new Release(version, url);
            }
        }
        return null;
    }

    /** Descarga la release y se la pasa al instalador de Android. No llamar desde el hilo principal. */
    static void install(Context context, Release release) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) {
            // Tras la primera actualización, Android ya no necesita pedir confirmación.
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            HttpURLConnection connection = open(release.url);
            try (OutputStream out = session.openWrite(APK, 0, -1)) {
                copy(connection, out, MAX_APK);
                session.fsync(out);
            } finally {
                connection.disconnect();
            }
            // El sistema completa el intent con el resultado: por eso debe ser mutable.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            Intent result = new Intent(context, Result.class);
            session.commit(PendingIntent.getBroadcast(context, id, result, flags).getIntentSender());
        } catch (IOException | RuntimeException e) {
            try {
                installer.abandonSession(id);
            } catch (RuntimeException alreadyClosed) {
                // La sesión ya no existe: no queda nada por limpiar.
            }
            throw e;
        }
    }

    /** Recibe el avance de la instalación. No está exportado: solo le escribe el sistema. */
    public static final class Result extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            int status = intent.getIntExtra(
                    PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            Runnable listener = onFailure;
            if (status != PackageInstaller.STATUS_SUCCESS && listener != null) {
                listener.run();
            }
        }
    }

    private static String installedVersion(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setRequestProperty("User-Agent", "Fuzee");
        return connection;
    }

    private static void copy(HttpURLConnection connection, OutputStream out, int limit) throws IOException {
        if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
            throw new IOException("HTTP " + connection.getResponseCode());
        }
        try (InputStream in = connection.getInputStream()) {
            byte[] buffer = new byte[16 * 1024];
            int total = 0;
            for (int n; (n = in.read(buffer)) != -1; ) {
                total += n;
                if (total > limit) {
                    throw new IOException("Respuesta demasiado grande");
                }
                out.write(buffer, 0, n);
            }
        }
    }
}
