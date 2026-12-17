package om.masroofati.app;

import android.content.Context;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

public class PlanWidget extends Widgets.Base {
    @Override
    RemoteViews build(Context c, JSONObject d) {
        boolean ar = !"en".equals(d.optString("lang", "ar"));
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_plan);
        String name = d.optString("planName", "");
        v.setTextViewText(R.id.w_title, "🎯 " + (name.isEmpty() ? (ar ? "الخطة الحالية" : "Current plan") : name));
        v.removeAllViews(R.id.w_rows);
        JSONArray rows = d.optJSONArray("rows");
        if (rows == null || rows.length() == 0) {
            RemoteViews t = new RemoteViews(c.getPackageName(), R.layout.widget_plan_row);
            t.setTextViewText(R.id.w_row, ar ? "بدون خطة" : "No plan");
            t.setProgressBar(R.id.w_rowbar, 100, 0, false);
            v.addView(R.id.w_rows, t);
        } else {
            for (int i = 0; i < rows.length(); i++) {
                JSONObject r = rows.optJSONObject(i);
                if (r == null) continue;
                RemoteViews t = new RemoteViews(c.getPackageName(), R.layout.widget_plan_row);
                int pct = r.optInt("pct", 0);
                t.setTextViewText(R.id.w_row, r.optString("n") + "  " + pct + "%   "
                        + r.optString("a") + " / " + r.optString("t"));
                t.setProgressBar(R.id.w_rowbar, 100, Math.min(pct, 100), false);
                if (r.optBoolean("over", false)) t.setTextColor(R.id.w_row, 0xFFFF8A75);
                v.addView(R.id.w_rows, t);
            }
        }
        v.setOnClickPendingIntent(R.id.w_root, Widgets.open(c, false, 41));
        v.setOnClickPendingIntent(R.id.w_add, Widgets.open(c, true, 42));
        return v;
    }
}
