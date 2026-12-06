# Pune partea nativă LaTimp în proiectul Android generat de Capacitor:
# pluginul LtNative (partajare + date pentru widget), widgetul și MainActivity care îl înregistrează;
# în AndroidManifest: primirea textului din „Partajează” și receptorul widgetului.
import os, re, shutil, sys
A = sys.argv[1] if len(sys.argv) > 1 else "android"
N = os.path.dirname(os.path.abspath(__file__))
J = os.path.join(A, "app/src/main/java/ro/latimp/app")
R = os.path.join(A, "app/src/main/res")
assert os.path.isdir(J), J
for f in ("LtNative.java", "LtWidget.java", "MainActivity.java"):
    shutil.copy(os.path.join(N, f), os.path.join(J, f))
for d in ("layout", "xml", "drawable"):
    os.makedirs(os.path.join(R, d), exist_ok=True)
    for f in os.listdir(os.path.join(N, "res", d)):
        shutil.copy(os.path.join(N, "res", d, f), os.path.join(R, d, f))
M = os.path.join(A, "app/src/main/AndroidManifest.xml")
s = open(M, encoding="utf-8").read()
if "android.intent.action.SEND" not in s:
    share = ('<intent-filter><action android:name="android.intent.action.SEND" />'
             '<category android:name="android.intent.category.DEFAULT" />'
             '<data android:mimeType="text/plain" /></intent-filter>')
    s, n = re.subn(r'(<activity\b[^>]*\.MainActivity"[^>]*>)', r"\1" + share, s, count=1)
    assert n == 1, "MainActivity not found in AndroidManifest"
if "LtWidget" not in s:
    rec = ('<receiver android:name=".LtWidget" android:exported="false" android:label="LaTimp">'
           '<intent-filter><action android:name="android.appwidget.action.APPWIDGET_UPDATE" /></intent-filter>'
           '<meta-data android:name="android.appwidget.provider" android:resource="@xml/lt_widget_info" /></receiver>')
    s = s.replace("</application>", rec + "</application>", 1)
open(M, "w", encoding="utf-8").write(s)
print("native LaTimp: ok")
