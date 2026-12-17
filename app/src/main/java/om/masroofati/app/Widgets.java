package om.masroofati.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

/** Home-screen widgets fed by a small summary the page saves through the bridge. */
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
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (add) i.putExtra("add", true);
        return PendingIntent.getActivity(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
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
        abstract RemoteViews build(Context c, JSONObject d);

        @Override
        public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
            JSONObject d = data(c);
            for (int id : ids) m.updateAppWidget(id, build(c, d));
        }
    }
}
