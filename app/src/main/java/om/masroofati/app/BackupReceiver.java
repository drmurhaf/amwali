package om.masroofati.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Writes the daily local backup at 02:00 phone time into the folder the user picked. */
public class BackupReceiver extends BroadcastReceiver {
    static final String PREFS = "auto-backup";
    static final String KEY_ON = "on";
    static final String KEY_FOLDER = "folder";
    static final String KEY_FOLDER_NAME = "folderName";
    static final String DATA_FILE = "backup-data.json";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            schedule(context);
            return;
        }
        // folder writes are provider (often network) IO: doing them on
        // the receiver's main thread risks the system killing the process
        // mid-write at 02:00, silently losing that night's backup.
        final PendingResult pending = goAsync();
        final Context app = context.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    writeBackup(app);
                    schedule(app);
                } finally {
                    pending.finish();
                }
            }
        }).start();
    }

    static boolean enabled(Context context) {
        return prefs(context).getBoolean(KEY_ON, false);
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static PendingIntent pending(Context context) {
        Intent i = new Intent(context, BackupReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(context, 21, i, flags);
    }

    static void schedule(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return;
        if (!enabled(context)) {
            alarm.cancel(pending(context));
            return;
        }
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, 2);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) {
            next.add(Calendar.DAY_OF_YEAR, 1);
        }
        long at = next.getTimeInMillis();
        if (Build.VERSION.SDK_INT >= 31 && alarm.canScheduleExactAlarms()) {
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context));
        } else if (Build.VERSION.SDK_INT >= 23) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context));
        } else {
            alarm.set(AlarmManager.RTC_WAKEUP, at, pending(context));
        }
    }

    /** The full backup text: the same wrapped format the manual backup saves,
     *  so a daily file can be restored through the normal restore path. */
    static byte[] backupBytes(Context context) throws Exception {
        File data = new File(context.getFilesDir(), DATA_FILE);
        if (!data.exists()) return null;
        byte[] raw = new byte[(int) data.length()];
        try (FileInputStream in = new FileInputStream(data)) {
            int read = 0;
            while (read < raw.length) {
                int n = in.read(raw, read, raw.length - read);
                if (n < 0) break;
                read += n;
            }
        }
        String head = "{\"app\":\"amwali\",\"v\":1,\"date\":\""
                + new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(new Date())
                + "\",\"data\":";
        byte[] h = head.getBytes("UTF-8");
        byte[] out = new byte[h.length + raw.length + 1];
        System.arraycopy(h, 0, out, 0, h.length);
        System.arraycopy(raw, 0, out, h.length, raw.length);
        out[out.length - 1] = '}';
        return out;
    }

    static void writeBackup(Context context) {
        byte[] bytes;
        try {
            if (!enabled(context)) return;
            bytes = backupBytes(context);
            if (bytes == null) return;
        } catch (Exception e) {
            return;
        }
        try {
            writeFolder(context, bytes);
        } catch (Exception ignored) {
        }
    }

    private static void writeFolder(Context context, byte[] bytes) throws Exception {
            String folder = prefs(context).getString(KEY_FOLDER, "");
            if (folder == null || folder.isEmpty()) return;
            String name = "amwali-backup-"
                    + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".json";
            Uri tree = Uri.parse(folder);
            String treeId = DocumentsContract.getTreeDocumentId(tree);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId);
            // replace a same-day backup instead of creating "name (1).json"
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId);
            try (Cursor c = context.getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null)) {
                if (c != null) {
                    while (c.moveToNext()) {
                        if (name.equals(c.getString(1))) {
                            Uri old = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
                            DocumentsContract.deleteDocument(context.getContentResolver(), old);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            Uri doc = DocumentsContract.createDocument(
                    context.getContentResolver(), parent, "application/json", name);
            if (doc == null) return;
            try (OutputStream out = context.getContentResolver().openOutputStream(doc)) {
                if (out != null) out.write(bytes);
            }
    }
}
