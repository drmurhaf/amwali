package om.masroofati.app;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.KeyguardManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Shows the existing Amwali page and gives it file open / save and bank messages. */
public class MainActivity extends Activity {
    // fixed origin: the page's saved data belongs to it, so never change it
    private static final String HOST = "appassets.androidplatform.net";
    private static final String HOME = "https://" + HOST + "/index.html";
    private static final int PICK = 1;
    private static final int SAVE = 2;
    private static final int SMS = 3;
    private static final int NOTIFY = 4;
    private static final int FOLDER = 5;
    private static final int ATTACH = 6;
    private static final int CAMERA = 7;
    private static final int DRIVE_NEW = 8;
    private static final int DRIVE_OLD = 9;
    private Uri cameraUri;
    // updates are taken only from this public repository's releases
    private static final String UPDATE_FROM = "https://github.com/drmurhaf/amwali/releases/download/";
    // the repository's name before it was renamed; kept so the move to the new name never blocks an update
    private static final String UPDATE_FROM_OLD = "https://github.com/drmurhaf/masroofati/releases/download/";
    private static final String UPDATE_DONE = "om.masroofati.app.UPDATE_DONE";

    private WebView web;
    private boolean pendingAdd;
    private String pendingOpen;
    private ValueCallback<Uri[]> picker;
    private volatile boolean updating;

    // answer from the system installer for the update session
    private final BroadcastReceiver updateDone = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm == null) {
                    updateState("e", "inst");
                    return;
                }
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(confirm);
                } catch (ActivityNotFoundException e) {
                    updateState("e", "inst");
                }
            } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                updateState("e", "abort");
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                updateState("e", "inst");
            }
        }
    };

    // held in a field: Android keeps preference listeners only weakly
    private final SharedPreferences.OnSharedPreferenceChangeListener newSms =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences p, String key) {
                    tellPage();
                }
            };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                if ("/index.html".equals(u.getPath())) {
                    try {
                        return new WebResourceResponse("text/html", "utf-8", getAssets().open("index.html"));
                    } catch (IOException ignored) {
                        // falls through to the empty response
                    }
                }
                return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !HOST.equals(r.getUrl().getHost()); // never leave the app's page
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (pendingAdd) {
                    pendingAdd = false;
                    v.evaluateJavascript("window.openAdd&&window.openAdd()", null);
                } else if (pendingOpen != null) {
                    String pg = pendingOpen;
                    pendingOpen = null;
                    v.evaluateJavascript("window.openPage&&window.openPage('" + pg + "')", null);
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> callback, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = callback;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(i, PICK);
                } catch (ActivityNotFoundException e) {
                    picker = null;
                    return false;
                }
                return true;
            }
        });

        pendingAdd = getIntent() != null && getIntent().getBooleanExtra("add", false);
        pendingOpen = getIntent() != null ? getIntent().getStringExtra("open") : null;
        web.addJavascriptInterface(new Bridge(), "AndroidApp");
        setContentView(web);
        web.loadUrl(HOME);
        getSharedPreferences(SmsReceiver.PREFS, Context.MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(newSms);
        IntentFilter done = new IntentFilter(UPDATE_DONE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(updateDone, done, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(updateDone, done);
        UpdateJob.schedule(this);
        BackupReceiver.schedule(this);
        askNotifications();
    }

    // Android 13 and later need permission for the new version notification; asked once
    private void askNotifications() {
        if (Build.VERSION.SDK_INT < 33 || UpdateJob.version(this) == 0
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences prefs = getSharedPreferences(UpdateJob.PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean("asked", false)) return;
        prefs.edit().putBoolean("asked", true).apply();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(updateDone);
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (web == null) return;
        if (i != null && i.getBooleanExtra("add", false))
            web.evaluateJavascript("window.openAdd&&window.openAdd()", null);
        else if (i != null && i.getStringExtra("open") != null)
            web.evaluateJavascript("window.openPage&&window.openPage('" + i.getStringExtra("open") + "')", null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SmsReceiver.appOpen = true;
        SmsReceiver.clearNotice(this);
        tellPage();
    }

    @Override
    protected void onPause() {
        SmsReceiver.appOpen = false;
        super.onPause();
    }

    private void tellPage() {
        web.post(new Runnable() {
            @Override
            public void run() {
                web.evaluateJavascript("window.onBankSms&&window.onBankSms()", null);
                web.evaluateJavascript("window.onAppResume&&window.onAppResume()", null);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request != SMS) return;
        if (results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED) toast(R.string.sms_denied);
        // closes the settings window so that it shows the new state when reopened
        web.evaluateJavascript("(function(){var b=document.querySelector('[data-a=\"sclose\"]');if(b)b.click()})()", null);
    }

    private void updateState(final String state, final String value) {
        web.post(new Runnable() {
            @Override
            public void run() {
                web.evaluateJavascript("window.onUpdate&&window.onUpdate('" + state + "','" + value + "')", null);
            }
        });
    }

    /** Streams the new APK into an install session, then hands it to the system installer. */
    private void downloadAndInstall(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        PackageInstaller.Session session = null;
        boolean committed = false;
        try {
            if (c.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + c.getResponseCode());
            long total = c.getContentLengthLong();
            PackageInstaller installer = getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(getPackageName());
            session = installer.openSession(installer.createSession(params));
            try (InputStream in = c.getInputStream();
                 OutputStream out = session.openWrite("amwali.apk", 0, total > 0 ? total : -1)) {
                byte[] buffer = new byte[65536];
                long done = 0;
                int shown = -1;
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                    done += n;
                    int percent = total > 0 ? (int) (done * 100 / total) : 0;
                    if (percent != shown) {
                        shown = percent;
                        updateState("p", String.valueOf(percent));
                    }
                }
                session.fsync(out);
            }
            Intent answer = new Intent(UPDATE_DONE).setPackage(getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0); // the installer adds its result
            session.commit(PendingIntent.getBroadcast(this, 0, answer, flags).getIntentSender());
            committed = true;
            updateState("i", "");
        } finally {
            if (session != null) {
                if (!committed) session.abandon();
                session.close();
            }
            c.disconnect();
        }
    }

    private File pending() {
        return new File(getCacheDir(), "pending-export");
    }

    private class Bridge {
        @JavascriptInterface
        public void setWidgetData(final String json) {
            getSharedPreferences(Widgets.PREFS, Context.MODE_PRIVATE)
                    .edit().putString(Widgets.KEY, json).apply();
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Widgets.refreshAll(MainActivity.this);
                }
            });
        }

        @JavascriptInterface
        public void notify(final String title, final String text) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    NotificationManager manager = getSystemService(NotificationManager.class);
                    if (manager == null || !manager.areNotificationsEnabled()) return;
                    Notification.Builder note;
                    if (Build.VERSION.SDK_INT >= 26) {
                        manager.createNotificationChannel(new NotificationChannel("budget",
                                "تنبيهات الميزانية", NotificationManager.IMPORTANCE_DEFAULT));
                        note = new Notification.Builder(MainActivity.this, "budget");
                    } else {
                        note = new Notification.Builder(MainActivity.this);
                    }
                    Intent open = new Intent(MainActivity.this, MainActivity.class);
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
                    note.setSmallIcon(R.drawable.ic_launcher)
                            .setContentTitle(title)
                            .setContentText(text)
                            .setStyle(new Notification.BigTextStyle().bigText(text))
                            .setContentIntent(PendingIntent.getActivity(MainActivity.this, 7, open, flags))
                            .setAutoCancel(true);
                    manager.notify(7001, note.build());
                }
            });
        }

        @JavascriptInterface
        public boolean bioAvailable() {
            if (Build.VERSION.SDK_INT >= 30) {
                BiometricManager bm = getSystemService(BiometricManager.class);
                return bm != null && bm.canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                                | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                        == BiometricManager.BIOMETRIC_SUCCESS;
            }
            if (Build.VERSION.SDK_INT >= 28) {
                KeyguardManager km = getSystemService(KeyguardManager.class);
                return km != null && km.isDeviceSecure();
            }
            return false;
        }

        @JavascriptInterface
        public void bioAuth(final String title, final String subtitle) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (Build.VERSION.SDK_INT < 28) { bioResult(false); return; }
                    BiometricPrompt.Builder b = new BiometricPrompt.Builder(MainActivity.this)
                            .setTitle(title).setSubtitle(subtitle);
                    if (Build.VERSION.SDK_INT >= 30) {
                        b.setAllowedAuthenticators(
                                BiometricManager.Authenticators.BIOMETRIC_WEAK
                                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                    } else {
                        b.setNegativeButton("Cancel", getMainExecutor(),
                                (dialog, which) -> bioResult(false));
                    }
                    b.build().authenticate(new CancellationSignal(), getMainExecutor(),
                            new BiometricPrompt.AuthenticationCallback() {
                                @Override
                                public void onAuthenticationSucceeded(
                                        BiometricPrompt.AuthenticationResult result) {
                                    bioResult(true);
                                }
                                @Override
                                public void onAuthenticationError(int code, CharSequence msg) {
                                    bioResult(false);
                                }
                            });
                }
            });
        }

        private void bioResult(final boolean ok) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (web != null) web.evaluateJavascript(
                            "window.__bioResult&&__bioResult(" + ok + ")", null);
                }
            });
        }

        @JavascriptInterface
        public boolean smsAllowed() {
            return checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void askSms() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS}, SMS);
                }
            });
        }

        @JavascriptInterface
        public String smsList() {
            return SmsReceiver.list(MainActivity.this);
        }

        @JavascriptInterface
        public void smsDone(String ids) {
            SmsReceiver.done(MainActivity.this, ids);
        }

        /** The bank message formats the user added in the app; the message filter must know them too. */
        @JavascriptInterface
        public void setSmsFormats(String json) {
            SmsReceiver.setFormats(MainActivity.this, json);
        }

        /** 0 for the test build, which must not replace itself with the real app. */
        @JavascriptInterface
        public int appVersion() {
            if (getPackageName().endsWith(".test")) return 0;
            try {
                PackageInfo i = getPackageManager().getPackageInfo(getPackageName(), 0);
                return Build.VERSION.SDK_INT >= 28 ? (int) i.getLongVersionCode() : i.versionCode;
            } catch (PackageManager.NameNotFoundException e) {
                return 0;
            }
        }

        @JavascriptInterface
        public String appVersionName() {
            try {
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (PackageManager.NameNotFoundException e) {
                return "";
            }
        }

        @JavascriptInterface
        public void updInstall(final String url) {
            if (url == null || !(url.startsWith(UPDATE_FROM) || url.startsWith(UPDATE_FROM_OLD)) || appVersion() == 0 || updating) return;
            if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (ActivityNotFoundException ignored) {
                            // the message on the page still explains what to allow
                        }
                    }
                });
                updateState("e", "perm");
                return;
            }
            updating = true;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        downloadAndInstall(url);
                    } catch (IOException | RuntimeException e) {
                        updateState("e", "net");
                    } finally {
                        updating = false;
                    }
                }
            }).start();
        }

        /** Opens the phone's share list with the download link. */
        @JavascriptInterface
        public void shareApp(final String text) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_TEXT, text);
                    try {
                        startActivity(Intent.createChooser(send, null));
                    } catch (ActivityNotFoundException ignored) {
                        // the link is also shown on the page
                    }
                }
            });
        }

        @JavascriptInterface
        public void setBackupData(String json) {
            try (OutputStream out = new FileOutputStream(
                    new File(getFilesDir(), BackupReceiver.DATA_FILE))) {
                out.write(json.getBytes("UTF-8"));
            } catch (IOException ignored) {
            }
        }

        @JavascriptInterface
        public boolean autoBackupOn() {
            return BackupReceiver.enabled(MainActivity.this);
        }

        @JavascriptInterface
        public String backupFolderName() {
            return BackupReceiver.prefs(MainActivity.this)
                    .getString(BackupReceiver.KEY_FOLDER_NAME, "");
        }

        @JavascriptInterface
        public void setAutoBackup(boolean on) {
            BackupReceiver.prefs(MainActivity.this).edit()
                    .putBoolean(BackupReceiver.KEY_ON, on).apply();
            BackupReceiver.schedule(MainActivity.this);
        }

        @JavascriptInterface
        public void pickBackupFolder() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    try {
                        startActivityForResult(i, FOLDER);
                    } catch (ActivityNotFoundException e) {
                        toast(R.string.save_failed);
                    }
                }
            });
        }


        @JavascriptInterface
        public String driveFileName() {
            return BackupReceiver.prefs(MainActivity.this)
                    .getString(BackupReceiver.KEY_DRIVE_NAME, "");
        }

        @JavascriptInterface
        public long driveLast() {
            return BackupReceiver.prefs(MainActivity.this)
                    .getLong(BackupReceiver.KEY_DRIVE_LAST, 0);
        }

        /** Create a new single backup file on Drive (or anywhere) via the system picker. */
        @JavascriptInterface
        public void pickDriveNew() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/json");
                    i.putExtra(Intent.EXTRA_TITLE, "amwali-backup.json");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    try {
                        startActivityForResult(i, DRIVE_NEW);
                    } catch (ActivityNotFoundException e) {
                        driveResult(false);
                    }
                }
            });
        }

        /** Link an existing backup file (e.g. on a new phone, before restoring). */
        @JavascriptInterface
        public void pickDriveOld() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    try {
                        startActivityForResult(i, DRIVE_OLD);
                    } catch (ActivityNotFoundException e) {
                        driveResult(false);
                    }
                }
            });
        }

        /** Write the current full backup over the linked Drive file now. */
        @JavascriptInterface
        public void writeDriveNow(final String json) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    boolean ok = false;
                    try {
                        ok = BackupReceiver.writeDrive(MainActivity.this,
                                json.getBytes("UTF-8"));
                    } catch (Exception ignored) {
                    }
                    driveResult(ok);
                }
            }).start();
        }

        /** Read the linked Drive file and hand it to the page's normal restore. */
        @JavascriptInterface
        public void readDriveBackup() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String text = "";
                    try {
                        String drive = BackupReceiver.prefs(MainActivity.this)
                                .getString(BackupReceiver.KEY_DRIVE, "");
                        if (drive != null && !drive.isEmpty()) {
                            try (InputStream in = getContentResolver()
                                    .openInputStream(Uri.parse(drive));
                                 ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
                                byte[] b = new byte[16384];
                                for (int n; in != null && (n = in.read(b)) > 0; ) {
                                    buf.write(b, 0, n);
                                }
                                text = buf.toString("UTF-8");
                            }
                        }
                    } catch (Exception ignored) {
                        text = "";
                    }
                    final String js = "window.__driveRestore&&window.__driveRestore("
                            + org.json.JSONObject.quote(text) + ")";
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            web.evaluateJavascript(js, null);
                        }
                    });
                }
            }).start();
        }

        @JavascriptInterface
        public void unlinkDrive() {
            try {
                String drive = BackupReceiver.prefs(MainActivity.this)
                        .getString(BackupReceiver.KEY_DRIVE, "");
                if (drive != null && !drive.isEmpty()) {
                    getContentResolver().releasePersistableUriPermission(Uri.parse(drive),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                }
            } catch (Exception ignored) {
            }
            BackupReceiver.prefs(MainActivity.this).edit()
                    .remove(BackupReceiver.KEY_DRIVE)
                    .remove(BackupReceiver.KEY_DRIVE_NAME)
                    .remove(BackupReceiver.KEY_DRIVE_LAST)
                    .remove(BackupReceiver.KEY_DRIVE_HOLD).apply();
        }

        /** After a successful restore from the linked Drive file: the cloud
         *  copy has done its job, so daily backup may overwrite it from now
         *  on — and must be on, since a fresh install has it off and the
         *  linked file would otherwise silently stop updating. */
        @JavascriptInterface
        public void driveRestored() {
            String drive = BackupReceiver.prefs(MainActivity.this)
                    .getString(BackupReceiver.KEY_DRIVE, "");
            if (drive == null || drive.isEmpty()) return;
            BackupReceiver.prefs(MainActivity.this).edit()
                    .remove(BackupReceiver.KEY_DRIVE_HOLD)
                    .putBoolean(BackupReceiver.KEY_ON, true).apply();
            BackupReceiver.schedule(MainActivity.this);
        }

        /** Erasing all data must not let the next 02:00 job resurrect the old
         *  data into the folder, nor overwrite the Drive copy with the
         *  erased phone's state: drop the cached backup payload, turn the
         *  daily job off, and hold the Drive file until the user explicitly
         *  writes to it again. The cloud copy itself is left untouched. */
        @JavascriptInterface
        public void eraseBackupState() {
            try {
                new File(getFilesDir(), BackupReceiver.DATA_FILE).delete();
            } catch (Exception ignored) {
            }
            BackupReceiver.prefs(MainActivity.this).edit()
                    .putBoolean(BackupReceiver.KEY_ON, false)
                    .putBoolean(BackupReceiver.KEY_DRIVE_HOLD, true).apply();
            BackupReceiver.schedule(MainActivity.this);
        }

        /** Pick an image/file and copy it into amwali-attachments inside the backup folder. */
        @JavascriptInterface
        public void pickAttach() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    try {
                        startActivityForResult(i, ATTACH);
                    } catch (ActivityNotFoundException e) {
                        attachResult("");
                    }
                }
            });
        }

        /** Take a photo with the phone camera; it is copied into the attachments folder. */
        @JavascriptInterface
        public void pickAttachCamera() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    cameraUri = null;
                    if (Build.VERSION.SDK_INT >= 29) {
                        try {
                            ContentValues v = new ContentValues();
                            v.put(MediaStore.Images.Media.DISPLAY_NAME,
                                    "amwali-" + System.currentTimeMillis() + ".jpg");
                            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                            v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Amwali");
                            cameraUri = getContentResolver().insert(
                                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                        } catch (Exception ignored) {
                            cameraUri = null;
                        }
                    }
                    if (cameraUri != null) {
                        i.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
                        i.setClipData(ClipData.newUri(getContentResolver(), "photo", cameraUri));
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                        BackupReceiver.prefs(MainActivity.this).edit()
                                .putString("camera-uri", cameraUri.toString()).apply();
                    }
                    try {
                        startActivityForResult(i, CAMERA);
                    } catch (ActivityNotFoundException e) {
                        attachResult("");
                    }
                }
            });
        }

        /** Open a previously attached file from the attachments folder. */
        @JavascriptInterface
        public void openAttach(final String name) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Uri doc = findAttach(name);
                        if (doc == null) return;
                        String type = getContentResolver().getType(doc);
                        final Intent i = new Intent(Intent.ACTION_VIEW);
                        i.setDataAndType(doc, type == null ? "*/*" : type);
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_ACTIVITY_NEW_TASK);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    startActivity(i);
                                } catch (ActivityNotFoundException ignored) {
                                }
                            }
                        });
                    } catch (Exception ignored) {
                    }
                }
            }).start();
        }

        @JavascriptInterface
        public void saveFile(final String name, final String type, String text) {
            try (OutputStream out = new FileOutputStream(pending())) {
                out.write(text.getBytes("UTF-8"));
            } catch (IOException e) {
                toast(R.string.save_failed);
                return;
            }
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType(type);
                    i.putExtra(Intent.EXTRA_TITLE, name);
                    try {
                        startActivityForResult(i, SAVE);
                    } catch (ActivityNotFoundException e) {
                        toast(R.string.save_failed);
                    }
                }
            });
        }
    }

    private void toast(final int message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }


    private void driveResult(boolean ok) {
        final String js = "window.__driveResult&&window.__driveResult(" + ok + ")";
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                web.evaluateJavascript(js, null);
            }
        });
    }

    private String displayName(Uri uri) {
        String name = null;
        try (android.database.Cursor c = getContentResolver().query(uri,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Exception ignored) {
        }
        return name == null || name.isEmpty() ? "amwali-backup.json" : name;
    }

    private void linkDrive(Uri uri, boolean createdNew) {
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException e) {
            // some providers grant one side only; keep whichever persists
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
        }
        BackupReceiver.prefs(this).edit()
                .putString(BackupReceiver.KEY_DRIVE, uri.toString())
                .putString(BackupReceiver.KEY_DRIVE_NAME, displayName(uri))
                .putBoolean(BackupReceiver.KEY_DRIVE_HOLD, !createdNew)
                .apply();
        if (createdNew) {
            // a brand-new empty file: enable the daily backup and fill it now.
            // An existing file is never overwritten on linking, so it can be
            // restored first on a new phone.
            BackupReceiver.prefs(this).edit()
                    .putBoolean(BackupReceiver.KEY_ON, true).apply();
            BackupReceiver.schedule(this);
            new Thread(new Runnable() {
                @Override
                public void run() {
                    boolean ok = false;
                    try {
                        ok = BackupReceiver.writeDrive(MainActivity.this,
                                BackupReceiver.backupBytes(MainActivity.this));
                    } catch (Exception ignored) {
                    }
                    driveResult(ok);
                }
            }).start();
        } else {
            web.evaluateJavascript("render()", null);
        }
    }

    private void attachResult(String name) {
        final String js = "window.__attachResult&&window.__attachResult('"
                + name.replace("\\", "\\\\").replace("'", "\\'") + "')";
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                web.evaluateJavascript(js, null);
            }
        });
    }

    /** The amwali-attachments folder inside the chosen backup folder (created if needed). */
    private Uri attachFolder(boolean create) throws Exception {
        String folder = BackupReceiver.prefs(this)
                .getString(BackupReceiver.KEY_FOLDER, "");
        if (folder == null || folder.isEmpty()) return null;
        Uri tree = Uri.parse(folder);
        String treeId = DocumentsContract.getTreeDocumentId(tree);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId);
        try (android.database.Cursor c = getContentResolver().query(children,
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    if ("amwali-attachments".equals(c.getString(1))) {
                        return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
                    }
                }
            }
        }
        if (!create) return null;
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId);
        return DocumentsContract.createDocument(getContentResolver(), parent,
                DocumentsContract.Document.MIME_TYPE_DIR, "amwali-attachments");
    }

    private Uri findAttach(String name) throws Exception {
        Uri dir = attachFolder(false);
        if (dir == null) return null;
        String folder = BackupReceiver.prefs(this)
                .getString(BackupReceiver.KEY_FOLDER, "");
        Uri tree = Uri.parse(folder);
        String dirId = DocumentsContract.getDocumentId(dir);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId);
        try (android.database.Cursor c = getContentResolver().query(children,
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    if (name.equals(c.getString(1))) {
                        return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
                    }
                }
            }
        }
        return null;
    }

    private void copyAttach(final Uri src, final boolean deleteSrc) {
        copyAttach(src, deleteSrc, false);
    }

    private void copyAttach(final Uri src, final boolean deleteSrc, final boolean rawOnly) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String name = "attachment";
                    try (android.database.Cursor c = getContentResolver().query(src,
                            new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                            null, null, null)) {
                        if (c != null && c.moveToFirst() && c.getString(0) != null) {
                            name = c.getString(0);
                        }
                    } catch (Exception ignored) {
                    }
                    String safe = name.replaceAll("[^A-Za-z0-9._\\-]", "_");
                    String pickedType = getContentResolver().getType(src);
                    if (!rawOnly && pickedType != null && pickedType.startsWith("image/")) {
                        String base = safe.replaceFirst("\\.[^.]*$", "");
                        saveAttachPhoto(src, deleteSrc, base.isEmpty() ? "photo" : base);
                        return;
                    }
                    String outName = System.currentTimeMillis() + "-" + safe;
                    Uri dir = attachFolder(true);
                    if (dir == null) {
                        attachResult("");
                        return;
                    }
                    String type = getContentResolver().getType(src);
                    Uri doc = DocumentsContract.createDocument(getContentResolver(), dir,
                            type == null ? "application/octet-stream" : type, outName);
                    if (doc == null) {
                        attachResult("");
                        return;
                    }
                    try (InputStream in = getContentResolver().openInputStream(src);
                         OutputStream out = getContentResolver().openOutputStream(doc)) {
                        byte[] buffer = new byte[8192];
                        for (int n; in != null && (n = in.read(buffer)) > 0; ) {
                            out.write(buffer, 0, n);
                        }
                    }
                    if (deleteSrc) {
                        try {
                            getContentResolver().delete(src, null, null);
                        } catch (Exception ignored) {
                        }
                    }
                    attachResult(outName);
                } catch (Exception e) {
                    attachResult("");
                }
            }
        }).start();
    }

    /**
     * Compress a photo to at most about 100 KB. The pixel dimensions are kept
     * and only the JPEG quality is lowered; the dimensions are reduced only
     * as a last resort if even the lowest quality is still too large.
     */
    private byte[] compressPhoto(Bitmap bmp) {
        final int target = 100 * 1024;
        byte[] best = null;
        int lo = 5, hi = 88;
        for (int i = 0; i < 8 && lo <= hi; i++) {
            int q = (lo + hi) / 2;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, q, out);
            byte[] bytes = out.toByteArray();
            if (bytes.length <= target) {
                best = bytes;
                lo = q + 1;
            } else {
                hi = q - 1;
            }
        }
        if (best != null) return best;
        Bitmap cur = bmp;
        for (int i = 0; i < 8; i++) {
            int w = Math.max(1, (int) (cur.getWidth() * 0.85f));
            int h = Math.max(1, (int) (cur.getHeight() * 0.85f));
            cur = Bitmap.createScaledBitmap(cur, w, h, true);
            for (int q : new int[]{45, 32, 22}) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                cur.compress(Bitmap.CompressFormat.JPEG, q, out);
                byte[] bytes = out.toByteArray();
                if (bytes.length <= target) return bytes;
                best = bytes;
            }
        }
        return best;
    }

    /** Compress the camera photo to about 100 KB and save it in the attachments folder. */
    private void saveAttachPhoto(final Uri src, final boolean deleteSrc, final String baseName) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Bitmap bmp;
                    try (InputStream in = getContentResolver().openInputStream(src)) {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inPreferredConfig = Bitmap.Config.RGB_565;
                        bmp = BitmapFactory.decodeStream(in, null, opts);
                    }
                    if (bmp == null) {
                        copyAttach(src, deleteSrc, true);
                        return;
                    }
                    // keep the photo upright: apply the camera EXIF rotation
                    try (InputStream in = getContentResolver().openInputStream(src)) {
                        int orientation = new ExifInterface(in).getAttributeInt(
                                ExifInterface.TAG_ORIENTATION,
                                ExifInterface.ORIENTATION_NORMAL);
                        int degrees = orientation == ExifInterface.ORIENTATION_ROTATE_90 ? 90
                                : orientation == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                                : orientation == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
                        if (degrees != 0) {
                            Matrix m = new Matrix();
                            m.postRotate(degrees);
                            bmp = Bitmap.createBitmap(bmp, 0, 0,
                                    bmp.getWidth(), bmp.getHeight(), m, true);
                        }
                    } catch (Exception ignored) {
                    }
                    byte[] bytes = compressPhoto(bmp);
                    String outName = System.currentTimeMillis() + "-" + baseName + ".jpg";
                    Uri dir = attachFolder(true);
                    if (dir == null || bytes == null) {
                        attachResult("");
                        return;
                    }
                    Uri doc = DocumentsContract.createDocument(getContentResolver(), dir,
                            "image/jpeg", outName);
                    if (doc == null) {
                        attachResult("");
                        return;
                    }
                    try (OutputStream out = getContentResolver().openOutputStream(doc)) {
                        out.write(bytes);
                    }
                    if (deleteSrc) {
                        try {
                            getContentResolver().delete(src, null, null);
                        } catch (Exception ignored) {
                        }
                    }
                    attachResult(outName);
                } catch (Exception e) {
                    attachResult("");
                }
            }
        }).start();
    }

    /** Save a camera thumbnail (older Android) into the attachments folder. */
    private void saveAttachBitmap(final Bitmap bmp) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String outName = System.currentTimeMillis() + "-photo.jpg";
                    Uri dir = attachFolder(true);
                    if (dir == null) {
                        attachResult("");
                        return;
                    }
                    Uri doc = DocumentsContract.createDocument(getContentResolver(), dir,
                            "image/jpeg", outName);
                    if (doc == null) {
                        attachResult("");
                        return;
                    }
                    try (OutputStream out = getContentResolver().openOutputStream(doc)) {
                        out.write(compressPhoto(bmp));
                    }
                    attachResult(outName);
                } catch (Exception e) {
                    attachResult("");
                }
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (request == PICK && picker != null) {
            picker.onReceiveValue(uri == null ? null : new Uri[]{uri});
            picker = null;
        } else if (request == FOLDER && uri != null) {
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
            String name = uri.getLastPathSegment();
            try {
                String docId = DocumentsContract.getTreeDocumentId(uri);
                Uri doc = DocumentsContract.buildDocumentUriUsingTree(uri, docId);
                android.database.Cursor c = getContentResolver().query(doc,
                        new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                        null, null, null);
                if (c != null) {
                    if (c.moveToFirst()) name = c.getString(0);
                    c.close();
                }
            } catch (Exception ignored) {
            }
            BackupReceiver.prefs(this).edit()
                    .putString(BackupReceiver.KEY_FOLDER, uri.toString())
                    .putString(BackupReceiver.KEY_FOLDER_NAME, name == null ? "" : name)
                    .apply();
            BackupReceiver.schedule(this);
            web.evaluateJavascript("render()", null);
        } else if (request == DRIVE_NEW && uri != null) {
            linkDrive(uri, true);
        } else if (request == DRIVE_OLD && uri != null) {
            linkDrive(uri, false);
        } else if (request == ATTACH) {
            if (uri != null) copyAttach(uri, false);
            else attachResult("__cancel__");
        } else if (request == CAMERA) {
            Uri shot = cameraUri;
            if (shot == null) {
                String saved = BackupReceiver.prefs(this).getString("camera-uri", "");
                if (saved != null && !saved.isEmpty()) shot = Uri.parse(saved);
            }
            cameraUri = null;
            BackupReceiver.prefs(this).edit().remove("camera-uri").apply();
            if (result == RESULT_OK && shot != null) {
                saveAttachPhoto(shot, true, "photo");
            } else if (result == RESULT_OK && data != null
                    && data.getExtras() != null
                    && data.getExtras().get("data") instanceof Bitmap) {
                saveAttachBitmap((Bitmap) data.getExtras().get("data"));
            } else {
                if (shot != null) {
                    try {
                        getContentResolver().delete(shot, null, null);
                    } catch (Exception ignored) {
                    }
                }
                attachResult("__cancel__");
            }
        } else if (request == SAVE && uri != null) {
            try (InputStream in = new FileInputStream(pending());
                 OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                toast(R.string.saved);
            } catch (IOException | RuntimeException e) {
                toast(R.string.save_failed);
            }
            pending().delete();
        }
    }

    // back button closes the open window first, then leaves the app
    @Override
    public void onBackPressed() {
        web.evaluateJavascript(
                "(function(){var so=document.getElementById('selov');if(so){so.remove();return true}var b=document.querySelector('.md:not(.wide) [data-a=\"x\"]')"
                        + "||document.querySelector('[data-a=\"sclose\"]');if(b){b.click();return true}return false})()",
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String closed) {
                        if (!"true".equals(closed)) finish();
                    }
                });
    }
}
