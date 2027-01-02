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
        if (n.getStateDescription() != null && n.isVisibleToUser()) System.out.println(n.getStateDescription() + "|" + words(n).replace('\n', ' '));
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i));
    }

    /** Textul nodului, cu al celor din el: Compose lasă textele unui nod unit pe copii. */
    static String words(AccessibilityNodeInfo n) {
        if (n == null) return "";
        CharSequence own = n.getText() != null ? n.getText() : n.getContentDescription();
        StringBuilder s = new StringBuilder(own == null ? "" : own);
        for (int i = 0; i < n.getChildCount(); i++) s.append(' ').append(words(n.getChild(i)));
        return s.toString();
    }

    public static void main(String[] a) {
        try { run(); System.out.flush(); System.exit(0); } catch (Throwable e) { e.printStackTrace(System.out); System.out.flush(); System.exit(1); } // neprinsă, eroarea ar ajunge doar în logcat
    }

    static void run() throws Exception {
        HandlerThread thread = new HandlerThread("nodes"); thread.start();
        Object link = Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor().newInstance();
        UiAutomation ui = UiAutomation.class.getDeclaredConstructor(Looper.class, Class.forName("android.app.IUiAutomationConnection")).newInstance(thread.getLooper(), link);
        UiAutomation.class.getMethod("connect").invoke(ui);
        AccessibilityNodeInfo root = null;
        for (int i = 0; i < 20 && root == null; i++) { Thread.sleep(500); root = ui.getRootInActiveWindow(); }
        if (root == null) throw new IllegalStateException("nicio fereastră activă");
        walk(root);
    }
}
