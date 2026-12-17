package om.masroofati.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.json.JSONArray;
import org.json.JSONObject;

public class PlanWidget extends Widgets.Base {
    int layout() { return R.layout.widget_bitmap; }
    int codeOpen() { return 41; }
    String page() { return "bud"; }
    int codeAdd() { return 42; }

    Bitmap draw(Context c, JSONObject d, int w, int h) {
        boolean ar = !"en".equals(d.optString("lang", "ar"));
        Bitmap[] out = new Bitmap[1];
        Canvas cv = Widgets.canvas(c, w, h, out);
        Widgets.card(cv, w, h, 0xFF16281F, 0xFF0E1D16);
        Widgets.logo(c, cv, w - 50, 14, 36);
        String name = d.optString("planName", "");
        Widgets.textR(cv, "🎯 " + (name.isEmpty() ? (ar ? "الخطة الحالية" : "Current plan") : name),
                w - 58, 38, 0xFF3FC4A8, 18, true);
        if (Widgets.stale(d)) {
            Widgets.textR(cv, ar ? "انتهت الفترة" : "Period ended", w - 16, 84, 0xFFF2F7F4, 24, true);
            Widgets.textR(cv, ar ? "افتح أموالي للتحديث" : "Open Amwali to refresh",
                    w - 16, 114, 0xFFC9D8D1, 16, false);
            return out[0];
        }
        JSONArray rows = d.optJSONArray("rows");
        float y = 70;
        if (rows == null || rows.length() == 0) {
            Widgets.textR(cv, ar ? "بدون خطة" : "No plan", w - 16, y, 0xFFF2F7F4, 16, false);
        } else {
            for (int i = 0; i < rows.length() && y < h - 24; i++) {
                JSONObject r = rows.optJSONObject(i);
                if (r == null) continue;
                int pct = r.optInt("pct", 0);
                int col = r.optBoolean("over", false) ? 0xFFFF8A75 : 0xFFF2F7F4;
                Widgets.textR(cv, r.optString("n") + "  " + pct + "%", w - 16, y, col, 16, true);
                Widgets.textL(cv, r.optString("a") + " / " + r.optString("t"), 16, y, 0xFFC9D8D1, 15, false);
                Widgets.bar(cv, 16, y + 7, w - 32, 7, pct,
                        r.optBoolean("over", false) ? 0xFFFF7A59 : 0xFF3FC4A8, 0xFF2A4A40);
                y += 36;
            }
        }
        return out[0];
    }
}
