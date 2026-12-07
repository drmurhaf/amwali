package om.masroofati.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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

    // same message shapes as parseSms in index.html
    private static final Pattern BANK = Pattern.compile(
            "card\\s+of\\s+a/c\\s+\\S+\\s+used\\s+for"
                    + "|salary\\s+[A-Z]{3}\\s*[\\d,.]+\\s+credited\\s+to\\s+your\\s+account"
                    + "|is\\s+(debited\\s+from|credited\\s+to)\\s+your\\s+a/c"
                    + "|has\\s+transferred\\s+[A-Z]{3}\\s*[\\d,.]+\\s+to\\s+your"
                    + "|you\\s+have\\s+sent\\s+[A-Z]{3}\\s*[\\d,.]+\\s+to\\s[\\s\\S]+?\\sfrom\\s+your\\s+a/c"
                    + "|withdrawn\\s+from\\s+your\\s+a/c"
                    + "|تم\\s+[إا]يداع[\\s\\S]+?حسابك"
                    + "|you\\s+have\\s+received\\s+[A-Z]{3}\\s*[\\d,.]+\\s+from\\s[\\s\\S]+?\\sin\\s+your\\s+a/c",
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
        if (!BANK.matcher(body.toString().replaceAll("[\\u200e\\u200f\\u061c\\u202a-\\u202e\\u2066-\\u2069]", "")).find()) return;
        add(context, parts[0].getOriginatingAddress(), body.toString());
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
