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
# 1.41: fără copie Google și fără transfer pe alt telefon (agenda și sesiunea stau necriptate în WebView); agenda revine din cont
if "lt_data_rules" not in s:
    s = re.sub(r'\s(android:allowBackup|android:fullBackupContent|android:dataExtractionRules)="[^"]*"', "", s)
    s, n = re.subn(r"<application\b", '<application android:allowBackup="false" android:fullBackupContent="false" android:dataExtractionRules="@xml/lt_data_rules"', s, count=1)
    assert n == 1, "<application> not found in AndroidManifest"
open(M, "w", encoding="utf-8").write(s)
# 1.40: tema ecranului de pornire (Theme.SplashScreen are bară de titlu pe Android 12+) fără bară de titlu
S = os.path.join(R, "values/styles.xml")
t = open(S, encoding="utf-8").read()
if "latimp-notitle" not in t:
    t, n = re.subn(r'(<style name="AppTheme\.NoActionBarLaunch"[^>]*>)',
                   r'\1<!-- latimp-notitle --><item name="android:windowActionBar">false</item><item name="android:windowNoTitle">true</item>', t, count=1)
    assert n == 1, "AppTheme.NoActionBarLaunch not found in styles.xml"
    open(S, "w", encoding="utf-8").write(t)
# pachetul pentru Google Play e micșorat și obscurizat cu R8 (Play cere peste 25 %); clasele folosite prin reflexie rămân întregi
G = os.path.join(A, "app/build.gradle")
g = open(G, encoding="utf-8").read()
if "shrinkResources true" not in g:
    g, n = re.subn(r"(release\s*\{[^}]*?)minifyEnabled false", r"\1minifyEnabled true\n            shrinkResources true", g, count=1)
    assert n == 1, "release { minifyEnabled false } not found in app/build.gradle"
    open(G, "w", encoding="utf-8").write(g)
P = os.path.join(A, "app/proguard-rules.pro")
rules = open(os.path.join(N, "proguard-latimp.pro"), encoding="utf-8").read()
p = open(P, encoding="utf-8").read() if os.path.exists(P) else ""
if "latimp-keep" not in p:
    open(P, "a", encoding="utf-8").write("\n" + rules)
print("native LaTimp: ok")
