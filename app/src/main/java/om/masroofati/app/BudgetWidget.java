package om.masroofati.app;

import android.content.Context;
import android.widget.RemoteViews;

import org.json.JSONObject;

public class BudgetWidget extends Widgets.Base {
    @Override
    RemoteViews build(Context c, JSONObject d) {
        boolean ar = !"en".equals(d.optString("lang", "ar"));
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_budget);
        v.setTextViewText(R.id.w_title, ar ? "المتبقي من الميزانية" : "Budget left");
        if (d.optBoolean("noPlan", true) || d.optDouble("bud", 0) <= 0) {
            v.setTextViewText(R.id.w_left, ar ? "بدون خطة" : "No plan");
            v.setTextViewText(R.id.w_text, "");
            v.setProgressBar(R.id.w_bar, 100, 0, false);
        } else {
            int pct = d.optInt("pct", 0);
            boolean over = d.optBoolean("over", false);
            v.setTextViewText(R.id.w_left, d.optString("leftTxt") + " " + d.optString("cur"));
            v.setTextViewText(R.id.w_text, over
                    ? (ar ? "تجاوزت الميزانية" : "Over budget")
                    : pct + "% " + (ar ? "استُهلك" : "used") + " · " + d.optString("spTxt")
                            + " " + (ar ? "من" : "of") + " " + d.optString("budTxt"));
            v.setProgressBar(R.id.w_bar, 100, Math.min(pct, 100), false);
            if (over && android.os.Build.VERSION.SDK_INT >= 31)
                v.setColorStateList(R.id.w_bar, "setProgressTintList",
                        android.content.res.ColorStateList.valueOf(0xFFFF7A59));
        }
        v.setTextViewText(R.id.w_inc, (ar ? "الدخل\n" : "Income\n") + d.optString("incTxt"));
        v.setTextViewText(R.id.w_sp, (ar ? "المصروف\n" : "Spent\n") + d.optString("spTxt"));
        v.setTextViewText(R.id.w_sv, (ar ? "مدخرات الشهر\n" : "Saved\n") + d.optString("savedTxt"));
        v.setOnClickPendingIntent(R.id.w_root, Widgets.open(c, false, 11));
        v.setOnClickPendingIntent(R.id.w_add, Widgets.open(c, true, 12));
        return v;
    }
}
