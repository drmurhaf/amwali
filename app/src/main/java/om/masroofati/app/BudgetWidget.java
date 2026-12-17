package om.masroofati.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.json.JSONObject;

public class BudgetWidget extends Widgets.Base {
    int layout() { return R.layout.widget_bitmap; }
    int codeOpen() { return 11; }
    String page() { return "bud"; }
    int codeAdd() { return 12; }

    Bitmap draw(Context c, JSONObject d, int w, int h) {
        boolean ar = !"en".equals(d.optString("lang", "ar"));
        Bitmap[] out = new Bitmap[1];
        Canvas cv = Widgets.canvas(c, w, h, out);
        Widgets.card(cv, w, h, 0xFF3FBFA3, 0xFF12836B);
        Widgets.logo(c, cv, w - 50, 14, 36);
        Widgets.textR(cv, ar ? "المتبقي من الميزانية" : "Budget left", w - 58, 38, 0xFFDFF5EE, 15, true);
        if (Widgets.stale(d)) {
            Widgets.textR(cv, ar ? "انتهت الفترة" : "Period ended", w - 16, 86, 0xFFFFFFFF, 30, true);
            Widgets.textR(cv, ar ? "افتح أموالي للتحديث" : "Open Amwali to refresh",
                    w - 16, 118, 0xFFEAF7F2, 16, false);
            return out[0];
        }
        boolean noPlan = d.optBoolean("noPlan", true) || d.optDouble("bud", 0) <= 0;
        int pct = d.optInt("pct", 0);
        boolean over = d.optBoolean("over", false);
        Widgets.textR(cv, noPlan ? (ar ? "بدون خطة" : "No plan")
                : d.optString("leftTxt") + " " + d.optString("cur"), w - 16, 82, 0xFFFFFFFF, 36, true);
        Widgets.bar(cv, 16, 94, w - 32, 10, noPlan ? 0 : pct, over ? 0xFFFF7A59 : 0xFFE0A526, 0x66FFFFFF);
        if (!noPlan)
            Widgets.textR(cv, over ? (ar ? "تجاوزت الميزانية" : "Over budget")
                    : pct + "% " + (ar ? "استُهلك" : "used") + " · " + d.optString("spTxt")
                            + " " + (ar ? "من" : "of") + " " + d.optString("budTxt"),
                    w - 16, 124, 0xFFEAF7F2, 14, false);
        float col = w / 3f;
        String[][] cells = {
                {ar ? "الدخل" : "Income", d.optString("incTxt")},
                {ar ? "المصروف" : "Spent", d.optString("spTxt")},
                {ar ? "مدخرات الشهر" : "Saved", d.optString("savedTxt")}};
        for (int i = 0; i < 3; i++) {
            float cx = w - col * (i + 0.5f);
            Widgets.textC(cv, cells[i][0], cx, h - 34, 0xFFDFF5EE, 14, false);
            Widgets.textC(cv, cells[i][1], cx, h - 12, i == 2 ? 0xFFB9F2C8 : 0xFFFFFFFF, 16, true);
        }
        return out[0];
    }
}
