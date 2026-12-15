package ro.latimp.app;

import android.os.Bundle;
import android.webkit.CookieManager;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(LtNative.class);
        super.onCreate(savedInstanceState);
        // fără margini pe toate versiunile Android, la fel ca Android 15+ (cerut de Google Play pentru SDK 35+).
        // 1.40: după super.onCreate, când tema finală (fără bară de titlu) e pusă; apelat înainte, fereastra se crea
        // cu tema ecranului de pornire, care pe Android 12+ are bară de titlu („LaTimp” + imaginea de pornire turtită)
        EdgeToEdge.enable(this);
        // 1.36: CAPTCHA (Cloudflare Turnstile) rulează într-un iframe și are nevoie de cookie-urile lui
        try { CookieManager.getInstance().setAcceptThirdPartyCookies(getBridge().getWebView(), true); } catch (Exception e) { /* fără CAPTCHA, restul merge */ }
    }
}
