package om.masroofati.app;

import android.content.Context;
import android.widget.RemoteViews;

import org.json.JSONObject;

public class BudgetWidget extends Widgets.Base {
    @Override
    RemoteViews build(Context c, JSONObject d) {
        boolean ar = !"en".equals(d.optString("lang", "ar"));
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_budget);
        v.setTextViewText(R.id.w_title, ar ? "🎯 الميزانية" : "🎯 Budget");
        if (d.optBoolean("noPlan", true) || d.optDouble("bud", 0) <= 0) {
            v.setTextViewText(R.id.w_text, ar ? "بدون خطة" : "No plan");
            v.setProgressBar(R.id.w_bar, 100, 0, false);
        } else {
            int pct = d.optInt("pct", 0);
            v.setTextViewText(R.id.w_text,
                    (ar ? "الميزانية " : "Budget ") + d.optString("budTxt") + " " + d.optString("base")
                            + " · " + (ar ? "مصروف منها " : "spent ") + d.optString("spTxt")
                            + " (" + pct + "%)");
            v.setProgressBar(R.id.w_bar, 100, Math.min(pct, 100), false);
            if (d.optBoolean("over", false))
                v.setInt(R.id.w_bar, "setProgressTintList",
                        android.content.res.ColorStateList.valueOf(0xFFD9534F));
        }
        v.setOnClickPendingIntent(R.id.w_root, Widgets.open(c, false, 11));
        v.setOnClickPendingIntent(R.id.w_add, Widgets.open(c, true, 12));
        return v;
    }
}
