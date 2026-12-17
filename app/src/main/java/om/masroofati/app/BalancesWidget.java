package om.masroofati.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.json.JSONArray;
import org.json.JSONObject;

public class BalancesWidget extends Widgets.Base {
    int layout() { return R.layout.widget_bitmap; }
    int codeOpen() { return 21; }
    String page() { return "home"; }
    int codeAdd() { return 22; }

    Bitmap draw(Context c, JSONObject d, int w, int h) {
        boolean ar = !"en".equals(d.optString("lang", "ar"));
        Bitmap[] out = new Bitmap[1];
        Canvas cv = Widgets.canvas(c, w, h, out);
        Widgets.card(cv, w, h, 0xFF16281F, 0xFF0E1D16);
        Widgets.logo(c, cv, w - 50, 14, 36);
        Widgets.textR(cv, ar ? "💳 أرصدة الحسابات" : "💳 Account balances", w - 58, 38, 0xFF3FC4A8, 18, true);
        JSONArray acc = d.optJSONArray("acc");
        float y = 72;
        if (acc == null || acc.length() == 0) {
            Widgets.textR(cv, ar ? "افتح أموالي مرة لتظهر الأرصدة" : "Open Amwali once", w - 16, y, 0xFFF2F7F4, 16, false);
        } else {
            for (int i = 0; i < acc.length() && y < h - 40; i++) {
                JSONObject a = acc.optJSONObject(i);
                if (a == null) continue;
                Widgets.textR(cv, a.optString("n"), w - 16, y, 0xFFF2F7F4, 16, false);
                Widgets.textL(cv, a.optString("v"), 16, y, 0xFFFFFFFF, 16, true);
                y += 26;
            }
        }
        int extra = d.optInt("accN", 0) - (acc == null ? 0 : acc.length());
        if (extra > 0 && y < h - 36)
            Widgets.textR(cv, ar ? "+ " + extra + " حسابات أخرى" : "+ " + extra + " more accounts",
                    w - 16, y, 0xFFC9D8D1, 14, false);
        if (d.optBoolean("showTot", false))
            Widgets.textR(cv, (ar ? "الإجمالي " : "Total ") + d.optString("totTxt") + " " + d.optString("base"),
                    w - 16, h - 14, 0xFF3FC4A8, 16, true);
        return out[0];
    }
}
