package om.masroofati.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.widget.RemoteViews;

public class AddWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_add);
            v.setOnClickPendingIntent(R.id.w_add, Widgets.open(c, true, 32));
            m.updateAppWidget(id, v);
        }
    }
}
