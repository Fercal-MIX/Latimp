package ro.latimp.app;

import android.content.Intent;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/* LaTimp: textul trimis din alte aplicații (Partajează → LaTimp) și datele pentru widget. */
@CapacitorPlugin(name = "LtNative")
public class LtNative extends Plugin {
    private static String pending = null;

    @Override
    public void load() {
        handle(getActivity().getIntent());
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
