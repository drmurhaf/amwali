package om.masroofati.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.RemoteViews;


import org.json.JSONObject;

/** Home-screen widgets drawn as bitmaps so the Tajawal font and app colours match exactly. */
public class Widgets {
    static final String PREFS = "widget";
    static final String KEY = "data";

    static JSONObject data(Context c) {
        try {
            return new JSONObject(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static PendingIntent open(Context c, boolean add, int code) {
        return open(c, add, code, null);
    }

    static PendingIntent open(Context c, boolean add, int code, String page) {
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        i.setAction("om.masroofati.app.OPEN." + code);
        if (add) i.putExtra("add", true);
        if (page != null) i.putExtra("open", page);
        return PendingIntent.getActivity(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static boolean stale(JSONObject d) {
        String to = d.optString("perTo", "");
        if (to.isEmpty()) return false;
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(new java.util.Date());
        return today.compareTo(to) > 0;
    }

    static void refreshAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        Class<?>[] kinds = {BudgetWidget.class, BalancesWidget.class, AddWidget.class, PlanWidget.class};
        for (Class<?> k : kinds) {
            int[] ids = m.getAppWidgetIds(new ComponentName(c, k));
            if (ids.length == 0) continue;
            try {
                ((AppWidgetProvider) k.newInstance()).onUpdate(c, m, ids);
            } catch (Exception ignored) {
            }
        }
    }

    static abstract class Base extends AppWidgetProvider {
        abstract Bitmap draw(Context c, JSONObject d, int wDp, int hDp);
        abstract int layout();
        abstract int codeOpen();
        abstract int codeAdd();
        String page() { return null; }

        @Override
        public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
            JSONObject d = data(c);
            for (int id : ids) {
                Bundle o = m.getAppWidgetOptions(id);
                int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320);
                int h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 160);
                RemoteViews v = new RemoteViews(c.getPackageName(), layout());
                v.setImageViewBitmap(R.id.w_img, draw(c, d, Math.max(w, 200), Math.max(h, 90)));
                v.setOnClickPendingIntent(R.id.w_root, Widgets.open(c, false, codeOpen(), page()));
                v.setOnClickPendingIntent(R.id.w_add, Widgets.open(c, true, codeAdd()));
                m.updateAppWidget(id, v);
            }
        }

        @Override
        public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
            onUpdate(c, m, new int[]{id});
        }
    }

    // ---- drawing helpers (units are dp, scaled by S) ----
    static float S;
    static Typeface reg, bold;

    static Canvas canvas(Context c, int wDp, int hDp, Bitmap[] out) {
        S = Math.min(3f, 1000f / Math.max(wDp, 1));
        out[0] = Bitmap.createBitmap(Math.round(wDp * S), Math.round(hDp * S), Bitmap.Config.ARGB_8888);
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                reg = c.getResources().getFont(R.font.tajawal);
                bold = c.getResources().getFont(R.font.tajawal_bold);
            }
        } catch (Exception e) {
            reg = Typeface.DEFAULT;
            bold = Typeface.DEFAULT_BOLD;
        }
        if (reg == null) reg = Typeface.DEFAULT;
        if (bold == null) bold = Typeface.DEFAULT_BOLD;
        return new Canvas(out[0]);
    }

    static Paint paint(int color, float sizeDp, boolean isBold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(sizeDp * S);
        p.setTypeface(isBold ? bold : reg);
        return p;
    }

    static void card(Canvas cv, int wDp, int hDp, int c1, int c2) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, wDp * S, hDp * S, c1, c2, Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(0, 0, wDp * S, hDp * S), 24 * S, 24 * S, p);
    }

    static void logo(Context c, Canvas cv, float xDp, float yDp, float sizeDp) {
        try {
            Bitmap b = BitmapFactory.decodeResource(c.getResources(), R.drawable.ic_launcher);
            if (b == null) return;
            RectF r = new RectF(xDp * S, yDp * S, (xDp + sizeDp) * S, (yDp + sizeDp) * S);
            cv.save();
            android.graphics.Path path = new android.graphics.Path();
            path.addRoundRect(r, 8 * S, 8 * S, android.graphics.Path.Direction.CW);
            cv.clipPath(path);
            cv.drawBitmap(b, null, r, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            cv.restore();
        } catch (Exception ignored) {
        }
    }

    // right-aligned text (Arabic start side), xDp is the right edge
    static void textR(Canvas cv, String t, float xDp, float yDp, int color, float size, boolean isBold) {
        Paint p = paint(color, size, isBold);
        p.setTextAlign(Paint.Align.RIGHT);
        cv.drawText(t, xDp * S, yDp * S, p);
    }

    static void textC(Canvas cv, String t, float xDp, float yDp, int color, float size, boolean isBold) {
        Paint p = paint(color, size, isBold);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText(t, xDp * S, yDp * S, p);
    }

    static void textL(Canvas cv, String t, float xDp, float yDp, int color, float size, boolean isBold) {
        Paint p = paint(color, size, isBold);
        p.setTextAlign(Paint.Align.LEFT);
        cv.drawText(t, xDp * S, yDp * S, p);
    }

    static void bar(Canvas cv, float xDp, float yDp, float wDp, float hDp, int pct, int fill, int track) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(track);
        cv.drawRoundRect(new RectF(xDp * S, yDp * S, (xDp + wDp) * S, (yDp + hDp) * S), hDp * S / 2, hDp * S / 2, p);
        float fw = wDp * Math.min(pct, 100) / 100f;
        if (fw > 0) {
            p.setColor(fill);
            // fill grows from the right in RTL
            cv.drawRoundRect(new RectF((xDp + wDp - fw) * S, yDp * S, (xDp + wDp) * S, (yDp + hDp) * S),
                    hDp * S / 2, hDp * S / 2, p);
        }
    }
}
