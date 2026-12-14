package ro.latimp.app;

import android.os.Bundle;
import android.webkit.CookieManager;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        // fără margini pe toate versiunile Android, la fel ca Android 15+ (cerut de Google Play pentru SDK 35+)
        EdgeToEdge.enable(this);
        registerPlugin(LtNative.class);
        super.onCreate(savedInstanceState);
        // 1.36: CAPTCHA (Cloudflare Turnstile) rulează într-un iframe și are nevoie de cookie-urile lui
        try { CookieManager.getInstance().setAcceptThirdPartyCookies(getBridge().getWebView(), true); } catch (Exception e) { /* fără CAPTCHA, restul merge */ }
    }
}
