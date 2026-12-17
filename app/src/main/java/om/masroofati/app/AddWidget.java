package om.masroofati.app;

import android.content.Context;
import android.widget.RemoteViews;

import org.json.JSONObject;

public class AddWidget extends Widgets.Base {
    @Override
    RemoteViews build(Context c, JSONObject d) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_add);
        v.setOnClickPendingIntent(R.id.w_add, Widgets.open(c, true, 32));
        return v;
    }
}
