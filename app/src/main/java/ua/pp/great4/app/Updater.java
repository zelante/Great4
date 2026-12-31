package ua.pp.great4.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Шукає нову версію в релізах GitHub, завантажує та передає її на встановлення.
 * Android сам перевіряє підпис: APK з іншим ключем поверх додатка не стане.
 */
final class Updater {
    static final class Update {
        final String version, url;
        final long size;

        Update(String version, String url, long size) {
            this.version = version;
            this.url = url;
            this.size = size;
        }
    }

    /** Усі методи викликаються в головному потоці. */
    interface Listener {
        /** update == null, якщо нової версії немає. */
        void onChecked(Update update);

        void onProgress(String message);

        void onFailed(String message);
    }

    private static final String LATEST =
            "https://api.github.com/repos/zelante/Great4/releases/latest";
    private static final int MAX_APK = 100 << 20;

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean busy, closed;

    Updater(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    String currentVersion() {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "0";
        }
    }

    void close() {
        closed = true;
    }

    void check() {
        run(new Task() {
            @Override
            public void run() throws IOException, JSONException {
                final Update update = find();
                post(new Runnable() {
                    @Override
                    public void run() {
                        listener.onChecked(update);
                    }
                });
            }
        }, "Не вдалося перевірити оновлення");
    }

    void install(final Update update) {
        run(new Task() {
            @Override
            public void run() throws IOException {
                File apk = new File(context.getCacheDir(), "update.apk");
                try {
                    download(update, apk);
                    progress("Встановлюю версію " + update.version + "…");
                    commit(apk);
                } finally {
                    if (!apk.delete()) apk.deleteOnExit();
                }
            }
        }, "Не вдалося оновити");
    }

    private interface Task {
        void run() throws IOException, JSONException;
    }

    private void run(final Task task, final String failure) {
        if (busy) return;
        busy = true;
        new Thread("updater") {
            @Override
            public void run() {
                try {
                    task.run();
                } catch (IOException | JSONException | RuntimeException e) {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            listener.onFailed(failure + ". Перевірте інтернет і спробуйте ще раз");
                        }
                    });
                } finally {
                    busy = false;
                }
            }
        }.start();
    }

    private void post(final Runnable r) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!closed) r.run();
            }
        });
    }

    private void progress(final String text) {
        post(new Runnable() {
            @Override
            public void run() {
                listener.onProgress(text);
            }
        });
    }

    private Update find() throws IOException, JSONException {
        HttpURLConnection c = open(LATEST);
        try {
            if (c.getResponseCode() == HttpURLConnection.HTTP_NOT_FOUND) return null; // релізів ще немає
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                copy(in, out, 2 << 20, null);
            }
            JSONObject release = new JSONObject(out.toString("UTF-8"));
            String version = release.getString("tag_name");
            if (!Versions.newer(version, currentVersion())) return null;
            JSONArray assets = release.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.getString("name").endsWith(".apk")) {
                    return new Update(version.replaceAll("^v", ""),
                            a.getString("browser_download_url"), a.getLong("size"));
                }
            }
            return null;
        } finally {
            c.disconnect();
        }
    }

    private void download(final Update update, File file) throws IOException {
        if (!update.url.startsWith("https://")) throw new IOException("не https");
        HttpURLConnection c = open(update.url);
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(file)) {
            copy(in, out, MAX_APK, update);
        } finally {
            c.disconnect();
        }
        if (file.length() != update.size) throw new IOException("файл завантажився не повністю");
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(20_000);
        c.setRequestProperty("User-Agent", "Great4");
        return c;
    }

    private void copy(InputStream in, OutputStream out, int limit, Update update) throws IOException {
        byte[] buffer = new byte[65536];
        long total = 0;
        int shown = -1;
        for (int n; (n = in.read(buffer)) > 0; ) {
            total += n;
            if (total > limit) throw new IOException("завеликий файл");
            out.write(buffer, 0, n);
            int percent = update == null || update.size <= 0 ? -1 : (int) (total * 100 / update.size);
            if (percent >= shown + 5) {
                shown = percent;
                progress("Завантажую версію " + update.version + ": " + percent + " %");
            }
        }
    }

    private void commit(File apk) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = installer.createSession(params);
        boolean sent = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("app", 0, apk.length())) {
                copy(in, out, MAX_APK, null);
                session.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent result = PendingIntent.getBroadcast(context, id,
                    new Intent(context, InstallReceiver.class), flags);
            session.commit(result.getIntentSender());
            sent = true;
        } finally {
            if (!sent) installer.abandonSession(id);
        }
    }
}
