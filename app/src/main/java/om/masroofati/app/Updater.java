package om.masroofati.app;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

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
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Updates the app from the releases of its private GitHub repository, using a read-only
 * token that the user enters. Android asks the user before installing, and refuses an
 * APK that is not signed with the same key. Also receives the installer's result.
 */
public class Updater extends BroadcastReceiver {
    private static final String API = "https://api.github.com/repos/drmurhaf/masroofati/";
    private static final AtomicBoolean BUSY = new AtomicBoolean();

    /** Where progress goes; set while the app's screen exists. */
    interface Listener {
        void onUpdate(String json);
    }

    static volatile Listener listener;

    private static void report(String state, String key, Object value) {
        Listener l = listener;
        if (l == null) return;
        try {
            JSONObject o = new JSONObject().put("s", state);
            if (key != null) o.put(key, value);
            l.onUpdate(o.toString());
        } catch (JSONException ignored) {
            // only strings and numbers are put in
        }
    }

    // kept outside Android's cloud backup, and never handed back to the page
    private static File tokenFile(Context c) {
        return new File(c.getNoBackupFilesDir(), "update-token");
    }

    static boolean hasToken(Context c) {
        return tokenFile(c).length() > 0;
    }

    static boolean setToken(Context c, String token) {
        String t = token == null ? "" : token.trim();
        if (t.isEmpty()) {
            tokenFile(c).delete();
            return true;
        }
        if (!t.matches("[A-Za-z0-9_]{20,255}")) return false;
        try (OutputStream out = new FileOutputStream(tokenFile(c))) {
            out.write(t.getBytes("US-ASCII"));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String token(Context c) throws IOException {
        try (InputStream in = new FileInputStream(tokenFile(c))) {
            return new String(readAll(in), "US-ASCII");
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    private static class HttpError extends IOException {
        final int code;

        HttpError(int code) {
            this.code = code;
        }
    }

    private static HttpURLConnection open(String url, String token, String accept) throws IOException {
        for (int hop = 0; hop < 5; hop++) {
            URL u = new URL(url);
            if (!"https".equals(u.getProtocol())) throw new IOException("not https");
            HttpURLConnection h = (HttpURLConnection) u.openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(20000);
            h.setReadTimeout(30000);
            h.setRequestProperty("User-Agent", "masroofati");
            h.setRequestProperty("Accept", accept);
            // the token goes to GitHub's API only, not to the storage host it redirects to
            if ("api.github.com".equals(u.getHost())) h.setRequestProperty("Authorization", "Bearer " + token);
            int code = h.getResponseCode();
            if (code == 200) return h;
            String next = h.getHeaderField("Location");
            h.disconnect();
            if (code < 300 || code >= 400 || next == null) throw new HttpError(code);
            url = new URL(u, next).toString();
        }
        throw new IOException("too many redirects");
    }

    private static class Release {
        int build;
        String url;
        long size;
    }

    private static Release latest(String token) throws IOException, JSONException {
        HttpURLConnection h = open(API + "releases/latest", token, "application/vnd.github+json");
        try (InputStream in = h.getInputStream()) {
            JSONObject o = new JSONObject(new String(readAll(in), "UTF-8"));
            Release r = new Release();
            r.build = Integer.parseInt(o.getString("tag_name").replaceFirst("^v", ""));
            JSONArray assets = o.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if ("masroofati.apk".equals(a.getString("name"))) {
                    r.url = a.getString("url");
                    r.size = a.getLong("size");
                }
            }
            if (r.url == null || !r.url.startsWith(API)) throw new JSONException("no apk");
            return r;
        }
    }

    @SuppressWarnings("deprecation")
    static int installedBuild(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    /** Checks for a newer release and, when {@code install} is true, downloads and installs it. */
    static void run(Context context, final boolean install) {
        final Context c = context.getApplicationContext();
        if (c.getPackageName().endsWith(".test")) {
            report("err", "code", "test");
            return;
        }
        if (!BUSY.compareAndSet(false, true)) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    report("checking", null, null);
                    String token = token(c);
                    Release r = latest(token);
                    if (r.build <= installedBuild(c)) report("none", null, null);
                    else if (!install) report("new", "v", "1." + r.build);
                    else download(c, token, r);
                } catch (HttpError e) {
                    report("err", "code", String.valueOf(e.code));
                } catch (IOException e) {
                    report("err", "code", "net");
                } catch (JSONException | RuntimeException e) {
                    report("err", "code", "bad");
                } finally {
                    BUSY.set(false);
                }
            }
        }).start();
    }

    private static void download(Context c, String token, Release r) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        int id = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            HttpURLConnection h = open(r.url, token, "application/octet-stream");
            long total = 0;
            try (InputStream in = h.getInputStream();
                 OutputStream out = session.openWrite("app.apk", 0, r.size)) {
                byte[] buffer = new byte[65536];
                int shown = -1;
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                    total += n;
                    int percent = (int) (total * 100 / Math.max(1, r.size));
                    if (percent / 5 != shown) {
                        shown = percent / 5;
                        report("down", "pct", Math.min(100, percent));
                    }
                }
                session.fsync(out);
            }
            if (total != r.size) throw new IOException("incomplete");
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= 0x02000000; // FLAG_MUTABLE: the installer adds the result
            PendingIntent result = PendingIntent.getBroadcast(c, id, new Intent(c, Updater.class), flags);
            session.commit(result.getIntentSender());
            committed = true;
            report("install", null, null);
        } finally {
            if (!committed) {
                try {
                    installer.abandonSession(id);
                } catch (RuntimeException ignored) {
                    // already gone
                }
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            report("err", "code", "install");
        }
    }
}
