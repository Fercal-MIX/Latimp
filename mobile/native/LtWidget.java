package ro.latimp.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import java.util.Calendar;
import org.json.JSONArray;
import org.json.JSONObject;

/* Widgetul LaTimp: următorul termen (cu zilele rămase) și încă trei, din datele salvate de aplicație.
   Zilele se recalculează aici, la fiecare actualizare, deci rămân corecte și fără să deschizi aplicația. */
public class LtWidget extends AppWidgetProvider {
    static final String PREFS = "latimp_widget";
    private static final int[] ROW_T = {R.id.lt_r1t, R.id.lt_r2t, R.id.lt_r3t};
    private static final int[] ROW_W = {R.id.lt_r1w, R.id.lt_r2w, R.id.lt_r3w};

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) m.updateAppWidget(id, views(c));
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, LtWidget.class));
        for (int id : ids) m.updateAppWidget(id, views(c));
    }

    private static long today() {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    private static String when(boolean en, long n) {
        if (n == 0) return en ? "today" : "azi";
        if (n == 1) return en ? "tomorrow" : "mâine";
        return en ? "in " + n + " days" : "în " + n + " zile";
    }

    static RemoteViews views(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.lt_widget);
        boolean en = false;
        int shown = 0;
        try {
            JSONObject o = new JSONObject(c.getSharedPreferences(PREFS, 0).getString("data", "{}"));
            en = "en".equals(o.optString("lang"));
            JSONArray a = o.optJSONArray("items");
            long t0 = today();
            for (int i = 0; a != null && i < a.length() && shown < 4; i++) {
                JSONObject x = a.getJSONObject(i);
                long n = Math.round((x.getLong("d") - t0) / 86400000.0);
                if (n < 0) continue;
                String t = x.optString("t", "");
                if (shown == 0) {
                    v.setTextViewText(R.id.lt_n, String.valueOf(n));
                    v.setTextViewText(R.id.lt_u, n == 1 ? (en ? "day" : "zi") : (en ? "days" : "zile"));
                    v.setTextViewText(R.id.lt_t, t);
                    v.setTextViewText(R.id.lt_d, x.optString("l", ""));
                } else {
                    v.setTextViewText(ROW_T[shown - 1], t);
                    v.setTextViewText(ROW_W[shown - 1], when(en, n));
                }
                shown++;
            }
        } catch (Exception e) {
            shown = 0;
        }
        if (shown == 0) {
            v.setTextViewText(R.id.lt_n, "–");
            v.setTextViewText(R.id.lt_u, "");
            v.setTextViewText(R.id.lt_t, en ? "Nothing coming up" : "Nimic programat");
            v.setTextViewText(R.id.lt_d, en ? "Open LaTimp to add a date" : "Deschide LaTimp și adaugă un termen");
        }
        for (int i = Math.max(0, shown - 1); i < 3; i++) {
            v.setTextViewText(ROW_T[i], "");
            v.setTextViewText(ROW_W[i], "");
        }
        Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (open != null) {
            PendingIntent p = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            v.setOnClickPendingIntent(R.id.lt_root, p);
        }
        return v;
    }
}
