package ro.latimp.app;

import android.content.Intent;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/* LaTimp: textul trimis din alte aplicații (Partajează → LaTimp), datele pentru widget
   și marginile ecranului (bara de stare, bara de navigare, decupajul camerei), în px CSS. */
@CapacitorPlugin(name = "LtNative")
public class LtNative extends Plugin {
    private static String pending = null;

    private final JSObject insets = new JSObject();

    @Override
    public void load() {
        handle(getActivity().getIntent());
        // aplicația desenează sub barele sistemului (edge-to-edge): pagina primește marginile și se așază singură
        android.view.View wv = getBridge().getWebView();
        float d = getContext().getResources().getDisplayMetrics().density;
        ViewCompat.setOnApplyWindowInsetsListener(wv, (v, w) -> {
            Insets b = w.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            insets.put("top", Math.round(b.top / d));
            insets.put("bottom", Math.round(b.bottom / d));
            insets.put("left", Math.round(b.left / d));
            insets.put("right", Math.round(b.right / d));
            notifyListeners("insets", insets, true);
            return w;
        });
        ViewCompat.requestApplyInsets(wv);
    }

    @PluginMethod
    public void getInsets(PluginCall call) {
        call.resolve(insets);
    }

    /* pictogramele din barele sistemului: închise pe fundal deschis, deschise pe fundal închis (după tema din aplicație) */
    @PluginMethod
    public void setBars(PluginCall call) {
        boolean light = Boolean.TRUE.equals(call.getBoolean("light", true));
        getActivity().runOnUiThread(() -> {
            android.view.Window w = getActivity().getWindow();
            androidx.core.view.WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
            c.setAppearanceLightStatusBars(light);
            c.setAppearanceLightNavigationBars(light);
            call.resolve();
        });
    }

    @Override
    protected void handleOnNewIntent(Intent intent) {
        super.handleOnNewIntent(intent);
        handle(intent);
    }

    private void handle(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        String type = i.getType();
        if (type == null || !type.startsWith("text/")) return;
        String s = i.getStringExtra(Intent.EXTRA_SUBJECT), t = i.getStringExtra(Intent.EXTRA_TEXT);
        String all = ((s != null ? s + "\n" : "") + (t != null ? t : "")).trim();
        if (all.length() > 4000) all = all.substring(0, 4000);
        i.setAction(Intent.ACTION_MAIN);
        if (all.isEmpty()) return;
        pending = all;
        JSObject o = new JSObject();
        o.put("text", all);
        notifyListeners("share", o, true);
    }

    @PluginMethod
    public void takeShare(PluginCall call) {
        JSObject o = new JSObject();
        o.put("text", pending == null ? "" : pending);
        pending = null;
        call.resolve(o);
    }

    @PluginMethod
    public void setWidget(PluginCall call) {
        String d = call.getString("data", "{}");
        if (d.length() > 20000) d = d.substring(0, 20000);
        getContext().getSharedPreferences(LtWidget.PREFS, 0).edit().putString("data", d).apply();
        LtWidget.updateAll(getContext());
        call.resolve();
    }
}
