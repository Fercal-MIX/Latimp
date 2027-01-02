import android.app.UiAutomation;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Ce spune TalkBack în plus față de `uiautomator dump`, care nu scrie starea unui nod („2 din 6”): câte un rând „stare|text” pentru fiecare nod cu stare din fereastra activă.
 * Compilat și rulat de .github/android-free.sh, cu app_process, ca uiautomator.
 */
public class Nodes {
    static void walk(AccessibilityNodeInfo n) {
        if (n == null) return;
        CharSequence state = n.getStateDescription(), text = n.getText() != null ? n.getText() : n.getContentDescription();
        if (state != null && n.isVisibleToUser()) System.out.println(state + "|" + String.valueOf(text).replace('\n', '/'));
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i));
    }

    public static void main(String[] a) throws Exception {
        HandlerThread thread = new HandlerThread("nodes"); thread.start();
        Object link = Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor().newInstance();
        UiAutomation ui = UiAutomation.class.getDeclaredConstructor(Looper.class, Class.forName("android.app.IUiAutomationConnection")).newInstance(thread.getLooper(), link);
        UiAutomation.class.getMethod("connect").invoke(ui);
        AccessibilityNodeInfo root = null;
        for (int i = 0; i < 20 && root == null; i++) { Thread.sleep(500); root = ui.getRootInActiveWindow(); }
        if (root == null) { System.err.println("nicio fereastră activă"); System.exit(1); }
        walk(root);
        System.out.flush();
        System.exit(0);
    }
}
