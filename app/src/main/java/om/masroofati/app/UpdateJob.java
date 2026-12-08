package om.masroofati.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Looks for a newer release now and then, and shows one notification for each new version. */
public class UpdateJob extends JobService {
    static final String PREFS = "update";
    private static final String NOTIFIED = "notified";
    private static final String CHANNEL = "updates";
    private static final int JOB = 1;
    private static final int NOTE = 1;
    private static final long EVERY = 12L * 60 * 60 * 1000;
    // same repository as UPD_REPO in index.html
    private static final String LATEST = "https://api.github.com/repos/drmurhaf/masroofati/releases/latest";

    static void schedule(Context context) {
        try {
            plan(context);
        } catch (RuntimeException e) {
            // the background check is optional: it must never stop the app from opening
            Log.w("UpdateJob", "could not schedule the update check", e);
        }
    }

    private static void plan(Context context) {
        int current = version(context);
        if (current == 0) return;
        // a notification about the version that is now installed is out of date
        if (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(NOTIFIED, 0) <= current) {
            context.getSystemService(NotificationManager.class).cancel(NOTE);
        }
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        // scheduling again would restart the waiting time on every launch
        for (JobInfo job : jobs.getAllPendingJobs()) {
            if (job.getId() == JOB) return;
        }
        jobs.schedule(new JobInfo.Builder(JOB, new ComponentName(context, UpdateJob.class))
                .setPeriodic(EVERY)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    /** 0 for the test build, which is not updated from the releases. */
    static int version(Context context) {
        if (context.getPackageName().endsWith(".test")) return 0;
        try {
            PackageInfo i = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) i.getLongVersionCode() : i.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    check();
                } catch (IOException | JSONException | RuntimeException ignored) {
                    // no network or an unexpected answer: the next run tries again
                } finally {
                    jobFinished(params, false);
                }
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }

    private void check() throws IOException, JSONException {
        int current = version(this);
        if (current == 0) return;
        JSONObject release = new JSONObject(read(LATEST));
        String digits = release.optString("tag_name").replaceAll("\\D", "");
        if (digits.isEmpty() || !hasApk(release.optJSONArray("assets"))) return;
        int latest = Integer.parseInt(digits);
        SharedPreferences prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (latest <= current || latest <= prefs.getInt(NOTIFIED, 0)) return;
        if (notifyUser(release.optString("name", "1." + latest))) {
            prefs.edit().putInt(NOTIFIED, latest).apply();
        }
    }

    private static boolean hasApk(JSONArray assets) {
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a != null && a.optString("name").endsWith(".apk")) return true;
        }
        return false;
    }

    private static String read(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (c.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                return out.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }

    /** False when notifications are off, so that a later run can try again. */
    private boolean notifyUser(String name) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return false;
        Notification.Builder note;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    getString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT));
            note = new Notification.Builder(this, CHANNEL);
        } else {
            note = new Notification.Builder(this);
        }
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        manager.notify(NOTE, note
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(getString(R.string.update_title))
                .setContentText(getString(R.string.update_text, name))
                .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
        return true;
    }
}
