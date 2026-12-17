package om.masroofati.app;

import android.content.Context;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

public class BalancesWidget extends Widgets.Base {
    @Override
    RemoteViews build(Context c, JSONObject d) {
        boolean ar = !"en".equals(d.optString("lang", "ar"));
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_balances);
        v.setTextViewText(R.id.w_title, ar ? "💳 أرصدة الحسابات" : "💳 Account balances");
        StringBuilder sb = new StringBuilder();
        JSONArray acc = d.optJSONArray("acc");
        if (acc != null) {
            for (int i = 0; i < acc.length(); i++) {
                JSONObject a = acc.optJSONObject(i);
                if (a == null) continue;
                if (sb.length() > 0) sb.append("\n");
                sb.append(a.optString("n")).append("   ").append(a.optString("v"));
            }
        }
        if (sb.length() == 0) sb.append(ar ? "افتح أموالي مرة لتظهر الأرصدة" : "Open Amwali once to show balances");
        v.setTextViewText(R.id.w_lines, sb.toString());
        v.setTextViewText(R.id.w_total, d.optBoolean("showTot", false)
                ? (ar ? "الإجمالي " : "Total ") + d.optString("totTxt") + " " + d.optString("base") : "");
        v.setOnClickPendingIntent(R.id.w_root, Widgets.open(c, false, 21));
        v.setOnClickPendingIntent(R.id.w_add, Widgets.open(c, true, 22));
        return v;
    }
}
