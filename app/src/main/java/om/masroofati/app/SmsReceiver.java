package om.masroofati.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.UUID;
import java.util.regex.Pattern;

/** Queues incoming bank messages until the app reads them. Other messages are not stored. */
public class SmsReceiver extends BroadcastReceiver {
    static final String PREFS = "sms";
    private static final String KEY = "queue";
    private static final int LIMIT = 500;
    // message formats the user added in the app's bank message settings (kept apart from the queue's file)
    private static final String FMT_PREFS = "smsfmt";
    private static final String FMT_KEY = "rules";
    private static final int FMT_LIMIT = 30;
    private static final String CHANNEL = "bank_sms";
    private static final int NOTE = 2; // 1 is the update notification
    // true while the app's screen is open, so that no notification is shown over it
    static volatile boolean appOpen;

    // same message shapes as parseSms in index.html
    private static final Pattern BANK = Pattern.compile(
            "card\\s+of\\s+a/c\\s+\\S+\\s+used\\s+for"
                    + "|salary\\s+[A-Z]{3}\\s*[\\d,.]+\\s+credited\\s+to\\s+your\\s+account"
                    + "|is\\s+(debited\\s+from|credited\\s+to)\\s+your\\s+a/c"
                    + "|has\\s+transferred\\s+[A-Z]{3}\\s*[\\d,.]+\\s+to\\s+your"
                    + "|you\\s+have\\s+sent\\s+[A-Z]{3}\\s*[\\d,.]+\\s+to\\s[\\s\\S]+?\\sfrom\\s+your\\s+a/c"
                    + "|withdrawn\\s+from\\s+your\\s+a/c"
                    + "|تم\\s+[إا]يداع[\\s\\S]+?حسابك"
                    + "|قمت\\s+بإرسال\\s+[A-Z]{3}\\s*[\\d,.]+\\s+إلى[\\s\\S]+?من\\s+حسابك\\s+\\S+\\s+باستخدام"
                    + "|your\\s+mudaraba\\s+account\\s+\\S+\\s+has\\s+been\\s+credited\\s+by\\s+profit\\s+[A-Z]{3}\\s*[\\d,.]+\\s+on\\s+"
                    + "|you\\s+have\\s+received\\s+[A-Z]{3}\\s*[\\d,.]+\\s+from\\s[\\s\\S]+?\\sin\\s+your\\s+a/c"
                    // Saudi bank messages (Arabic)
                    + "|شراء\\s+عبر\\s+نقاط\\s+البيع\\s+بطاقة\\s*:[\\s\\S]+?لدى\\s*:[\\s\\S]+?مبلغ\\s*:"
                    + "|شراء\\s+[إا]نترنت\\s+ب\\u0640?\\s*[A-Z]{2,3}\\s*[\\d,.]+\\s+عبر"
                    + "|استرداد\\s+مبلغ\\s+بطاقة\\s*:[\\s\\S]+?مبلغ\\s*:[\\s\\S]+?التاجر\\s*:"
                    + "|حوالة\\s+داخلية\\s+صادرة\\s+ب\\u0640?\\s*[A-Z]{2,3}\\s*[\\d,.]+\\s+من"
                    + "|عملية\\s+[إا]نترنت\\s+ب\\s*:\\s*[\\d,.]+\\s+(?:[A-Z]{2,3}\\s+)?من\\s*:[\\s\\S]+?بطاقة\\s*:"
                    + "|مدفوعات\\s+[إا]نترنت\\s+[A-Z]{2,3}\\s*[\\d,.]+"
                    + "|شراء\\s+(?:عبر\\s+(?:ال)?)?[إا]نترنت\\s+بطاقة\\s*:[\\s\\S]+?لدى\\s*:"
                    + "|شراء\\s+عبر\\s+(?:ال)?[إا]نترنت\\s+من\\s*:[\\s\\S]+?بطاقة\\s*:[\\s\\S]+?مبلغ\\s*:"
                    + "|سحب\\s*:\\s*صراف\\s+آلي"
                    + "|شراء\\s+نقاط\\s+بيع\\s"
                    + "|شراء\\s+PoS\\s+عبر\\s*:[\\s\\S]+?ب\\u0640?\\s*[A-Z]{2,3}\\s*[\\d,.]+\\s+ل\\u0640?"
                    + "|حوالة\\s+(محلية|داخلية)\\s+واردة"
                    + "|notification\\s*:[\\s\\S]+?transaction\\s*:[\\s\\S]+?card\\s*:[\\s\\S]+?amount\\s*:"
                    + "|عملية\\s+حوالة\\s+مالية\\s+واردة"
                    + "|عملية\\s+عكسية\\s+بطاقة\\s*:"
                    + "|an\\s+amount\\s+of\\s+[A-Z]{3}\\s*[\\d,.]+\\s+has\\s+been\\s+(debited\\s+from|credited\\s+to)\\s+your\\s+account"
                    + "|purchase\\s+of\\s+[A-Z]{3}\\s*[\\d,.]+-?\\s+debited\\s+from\\s+your\\s+account"
                    + "|[A-Z]{3}\\s*[\\d,.]+-?\\s+was\\s+withdrawn\\s+from\\s+your\\s+account"
                    + "|has\\s+been\\s+debited\\s+from\\s+your\\s+account\\s+\\S+\\s+using\\s+our\\s+mobile\\s+payment\\s+service"
                    + "|شراء\\s+PoS\\s+من\\s*[0-9*#Xx]+\\s*;[\\s\\S]+?ب\\u0640?\\s*[\\d,.]+\\s*[A-Z]{2,3}\\s+من"
                    // Abu Dhabi Islamic Bank and Kuveyt Turk (statement, code and installment notices match nothing)
                    + "|transaction\\s+of\\s+[A-Z]{3}\\s*[\\d,.]+\\s+debited\\s+from\\s+your\\s+a/c"
                    + "|[A-Z]{3}\\s*[\\d,.]+\\s+was\\s+(credited\\s+to|debited\\s+from)\\s+your\\s+account"
                    + "|numarali\\s+hesabinizdan\\s+(fast\\s+ile\\s+)?para\\s+gonderildi"
                    + "|numarali\\s+hesabiniza\\s+fast\\s+ile\\s+para\\s+geldi"
                    + "|atm\\s+kanalindan[\\s\\S]+?nakit\\s+para\\s+girisi"
                    + "|numarali\\s+kartiniza\\s+[\\d.,]+\\s+tl\\s+odendi",
            Pattern.CASE_INSENSITIVE);

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (parts == null || parts.length == 0) return;
        StringBuilder body = new StringBuilder();
        for (SmsMessage part : parts) {
            if (part != null && part.getMessageBody() != null) body.append(part.getMessageBody());
        }
        // direction marks inside Arabic messages would break the match
        String text = body.toString().replaceAll("[\\u200e\\u200f\\u061c\\u202a-\\u202e\\u2066-\\u2069]", "");
        if (!BANK.matcher(text).find() && !matchesAdded(context, text)) return;
        add(context, parts[0].getOriginatingAddress(), body.toString());
        notifyUser(context);
    }

    /** True when the message has the shape of a format the user added; the same patterns the page uses. */
    private static boolean matchesAdded(Context context, String text) {
        try {
            JSONArray rules = new JSONArray(context.getSharedPreferences(FMT_PREFS, Context.MODE_PRIVATE)
                    .getString(FMT_KEY, "[]"));
            // the page reads messages with every run of spaces and line breaks made into one space
            String flat = text.replaceAll("[\\s\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]+", " ").trim();
            for (int i = 0; i < rules.length() && i < FMT_LIMIT; i++) {
                try {
                    if (Pattern.compile(rules.getString(i), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                            .matcher(flat).find()) return true;
                } catch (RuntimeException | JSONException ignored) {
                    // one damaged format must not stop the others
                }
            }
        } catch (JSONException | RuntimeException ignored) {
            // no added formats: only the built-in ones apply
        }
        return false;
    }

    /** Keeps the formats the page sends, replacing the earlier list. Invalid ones are dropped. */
    static synchronized void setFormats(Context context, String json) {
        try {
            JSONArray in = new JSONArray(json);
            JSONArray out = new JSONArray();
            for (int i = 0; i < in.length() && out.length() < FMT_LIMIT; i++) {
                String rule = in.getString(i);
                if (rule.length() > 6000) continue;
                try {
                    Pattern.compile(rule, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                    out.put(rule);
                } catch (RuntimeException ignored) {
                    // not a valid pattern
                }
            }
            context.getSharedPreferences(FMT_PREFS, Context.MODE_PRIVATE).edit()
                    .putString(FMT_KEY, out.toString()).commit();
        } catch (JSONException | RuntimeException ignored) {
            // keep the earlier list
        }
    }

    /** Tells the user that a bank message is waiting. The message text is not shown, so it stays private. */
    private static void notifyUser(Context context) {
        if (appOpen) return;
        try {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null || !manager.areNotificationsEnabled()) return;
            Notification.Builder note;
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                        context.getString(R.string.sms_channel), NotificationManager.IMPORTANCE_DEFAULT));
                note = new Notification.Builder(context, CHANNEL);
            } else {
                note = new Notification.Builder(context);
            }
            Intent open = new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            manager.notify(NOTE, note
                    .setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle(context.getString(R.string.sms_title))
                    .setContentText(context.getString(R.string.sms_text))
                    .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
                    .setAutoCancel(true)
                    .build());
        } catch (RuntimeException ignored) {
            // a notification problem must never disturb the phone's message delivery
        }
    }

    /** Removes the notification once the user is in the app. */
    static void clearNotice(Context context) {
        try {
            context.getSystemService(NotificationManager.class).cancel(NOTE);
        } catch (RuntimeException ignored) {
            // nothing to remove
        }
    }

    private static synchronized void add(Context context, String sender, String body) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            JSONArray old = new JSONArray(prefs.getString(KEY, "[]"));
            JSONArray next = new JSONArray();
            for (int i = Math.max(0, old.length() - LIMIT + 1); i < old.length(); i++) next.put(old.get(i));
            next.put(new JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("sender", sender == null ? "" : sender)
                    .put("body", body)
                    .put("ts", System.currentTimeMillis()));
            prefs.edit().putString(KEY, next.toString()).commit();
        } catch (JSONException ignored) {
            // a damaged queue must not crash the phone's message delivery
        }
    }

    static synchronized String list(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]");
    }

    /** Removes only the messages the page has saved. */
    static synchronized void done(Context context, String ids) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            String handled = new JSONArray(ids).toString();
            JSONArray old = new JSONArray(prefs.getString(KEY, "[]"));
            JSONArray next = new JSONArray();
            for (int i = 0; i < old.length(); i++) {
                JSONObject m = old.getJSONObject(i);
                if (!handled.contains("\"" + m.getString("id") + "\"")) next.put(m);
            }
            prefs.edit().putString(KEY, next.toString()).commit();
        } catch (JSONException ignored) {
            // keep the queue; the page skips messages it has already handled
        }
    }
}
