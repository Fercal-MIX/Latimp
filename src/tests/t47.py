import asyncio,json
from playwright.async_api import async_playwright
from web import *
# actualizările din aplicație (pluginul simulat) și fereastra „Versiune nouă” pe web
U="http://localhost:8794/"
CAP="""window.__up={dl:0,set:0,next:0,ready:0};window.__j=null;
window.Capacitor={isNativePlatform:()=>true,getPlatform:()=>'android',Plugins:{
 App:{addListener:(e,f)=>{(window.__ap=window.__ap||{})[e]=f},getInfo:async()=>({version:window.__ver||'1.31.0-test'})},
 CapacitorHttp:{get:async(o)=>({status:200,data:await window.__sign(window.__j)})},
 CapacitorUpdater:{notifyAppReady:async()=>{__up.ready++},addListener:async(e,f)=>{setTimeout(()=>f({percent:60}),5);return{remove(){}}},
  download:async(o)=>{__up.dl++;__up.url=o.url;__up.ck=o.checksum;return{id:'b1',version:o.version}},set:async(o)=>{__up.set++},next:async(o)=>{__up.next++}}}};
window.LT_BUILD='1.28.110';window.LT_NATIVE='aaa';
/* 1.35: manifestul trebuie semnat; testul își face o cheie și o pune în locul celei reale (ca workflow-ul + ota-sign) */
window.__kp=crypto.subtle.generateKey({name:'ECDSA',namedCurve:'P-256'},true,['sign','verify']).then(async k=>{window.__pub=btoa(String.fromCharCode(...new Uint8Array(await crypto.subtle.exportKey('spki',k.publicKey))));return k});
window.__sign=async j=>{if(!j||window.__nosign)return j;const k=await __kp;try{OTAK=[__pub]}catch(e){}j=JSON.parse(JSON.stringify(j));const apk=j.apk&&j.apk.url||'';
 const m=JSON.stringify(['latimp-ota-v1',String(j.build),String(j.native||''),j.web.url,j.web.sha256,apk,j.notes||[]]);
 j.sig=btoa(String.fromCharCode(...new Uint8Array(await crypto.subtle.sign({name:'ECDSA',hash:'SHA-256'},k.privateKey,new TextEncoder().encode(m)))));return j};"""
async def ctx(b,j):
    c=await b.new_context(viewport={"width":390,"height":800});await fake_route(c,fonts=True)
    await c.add_init_script(CAP+"window.__j="+json.dumps(j)+";")
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2','{\"onb\":true,\"ckv\":1,\"items\":[],\"nt\":{\"d\":7,\"h\":\"09:00\",\"ask\":\"x\"}}')}")
    p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(U);return c,p,errs
async def main():
    srv=serve(8794)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        J={"build":"1.28.115","native":"aaa","notes":["Ceva nou"],"web":{"url":"https://raw.githubusercontent.com/Fercal-MIX/Latimp/abc/latimp-web.zip","sha256":"abababababababababababababababababababababababababababababababab"},"apk":{"url":"https://github.com/Fercal-MIX/Latimp/releases/download/ota-latest/latimp.apk","code":215}}
        c,p,errs=await ctx(b,J);await p.wait_for_timeout(5500)
        chk("app tells the updater it started fine",await p.evaluate("__up.ready")>=1)
        chk("newer web version: downloaded in the background, with its SHA-256",await p.evaluate("__up.dl==1&&__up.url=='https://raw.githubusercontent.com/Fercal-MIX/Latimp/abc/latimp-web.zip'&&__up.ck=='abababababababababababababababababababababababababababababababab'"))
        t=await p.inner_text("#sb")
        chk("then a pop-up: update ready, with version and notes",await p.evaluate("$('ov').classList.contains('on')") and "Actualizarea e gata" in t and "1.28.115" in t and "Ceva nou" in t,t[:200])
        await p.click("text=Repornește acum");await p.wait_for_timeout(300)
        chk("Restart now installs it",await p.evaluate("__up.set==1"))
        await p.evaluate("closeSheet();upCheck(false)");await p.wait_for_timeout(600);await p.click("text=La următoarea pornire");await p.wait_for_timeout(300)
        chk("Later: it installs itself on the next start",await p.evaluate("__up.next==1&&!$('ov').classList.contains('on')"))
        await p.evaluate("tab('more')");await p.wait_for_timeout(600)
        chk("More shows the version and a check button",await p.evaluate("/Versiunea 1.28.110/.test($('main').textContent)&&!!document.querySelector('button[onclick=\"upCheck(true)\"]')"))
        chk("no page errors",not errs,errs);await c.close()
        # aceeași versiune: nimic, iar „Caută” spune că e ultima
        c,p,errs=await ctx(b,dict(J,build="1.28.110"));await p.wait_for_timeout(5000)
        chk("same version: no download, no pop-up",await p.evaluate("__up.dl==0&&!$('ov').classList.contains('on')"))
        await p.evaluate("upCheck(true)");await p.wait_for_timeout(500)
        chk("manual check: says it's the latest",await p.evaluate("/ultima versiune/.test($('toast').textContent)"))
        await c.close()
        # 1.35: un manifest nesemnat (sau modificat după semnare) e refuzat: nimic descărcat, nimic propus
        c,p,errs=await ctx(b,J);await p.evaluate("window.__nosign=true");await p.wait_for_timeout(5500)
        chk("unsigned manifest: nothing downloaded, no pop-up",await p.evaluate("__up.dl==0&&!$('ov').classList.contains('on')&&localStorage.getItem('latimp.upe')=='manifest nesemnat sau modificat'"))
        await p.evaluate("upCheck(true)");await p.wait_for_timeout(600)
        chk("unsigned manifest: manual check explains it failed the security check",await p.evaluate("/verificarea de siguranță/.test($('toast').textContent)&&__up.dl==0"))
        await p.evaluate("window.__nosign=false;window.__sign0=window.__sign;window.__sign=async j=>{const s=await __sign0(j);s.web.sha256='cd'.repeat(32);return s};upCheck(true)");await p.wait_for_timeout(800)
        chk("manifest changed after signing (other package hash): refused",await p.evaluate("__up.dl==0"))
        await c.close()
        # partea nativă s-a schimbat: cere APK-ul, nu descarcă pachetul web
        c,p,errs=await ctx(b,dict(J,native="bbb"));await p.wait_for_timeout(5500)
        t=await p.inner_text("#sb")
        chk("native change: asks to install the new APK",await p.evaluate("__up.dl==0") and "Descarcă și instalează" in t,t[:160])
        chk("no page errors (native change)",not errs,errs);await c.close()
        # 1.33: aplicația din Google Play nu cere niciodată un APK din afară (regula magazinului); trimite la Google Play
        c=await b.new_context(viewport={"width":390,"height":800});await fake_route(c,fonts=True)
        await c.add_init_script("window.__ver='1.33.0';window.__open=[];window.open=u=>{__open.push(u)};"+CAP+"window.__j="+json.dumps(dict(J,native="bbb"))+";")
        await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('buzunar.v2','{\"onb\":true,\"ckv\":1,\"items\":[],\"nt\":{\"d\":7,\"h\":\"09:00\",\"ask\":\"x\"}}')}")
        p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(U);await p.wait_for_timeout(5500)
        t=await p.inner_text("#sb")
        chk("Play build: native change sends to Google Play, never an APK",await p.evaluate("__up.dl==0") and "Deschide Google Play" in t and "Descarcă și instalează" not in t,t[:160])
        await p.click("text=Deschide Google Play");await p.wait_for_timeout(300)
        chk("Play build: the button opens the LaTimp page in Google Play",await p.evaluate("__open.some(u=>u.includes('play.google.com/store/apps/details?id=ro.latimp.app'))"))
        await p.evaluate("upApk()");await p.wait_for_timeout(200)
        chk("Play build: even the APK call goes to Google Play",await p.evaluate("!__open.some(u=>/\\.apk/.test(u))"))
        await p.evaluate("closeSheet();sessionStorage.removeItem('latimp.apkask');__j.native='aaa';upCheck(true)");await p.wait_for_timeout(800)
        chk("Play build: web updates still install from inside the app",await p.evaluate("__up.dl==1"))
        # panoul de administrare nu e în aplicația Android: legătura deschide panoul web în browser
        await p.evaluate("closeSheet();ISADM=true;tab('more')");await p.wait_for_timeout(600)
        chk("in the app, the admin link opens the web panel in the browser",await p.locator("a[href='https://fercal-mix.github.io/Latimp/admin.html'][target='_blank']").count()==1 and await p.locator("a[href='admin.html']").count()==0)
        await p.evaluate("ISADM=false")
        chk("no page errors (Play build)",not errs,errs);await c.close()
        # APK-ul de test instalat până la 1.32 (fără „-test” în versiune) cere mai departe APK-ul nou
        c=await b.new_context(viewport={"width":390,"height":800});await fake_route(c,fonts=True)
        await c.add_init_script("window.__ver='1.32.0';"+CAP+"window.__j="+json.dumps(dict(J,native="bbb"))+";")
        await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('buzunar.v2','{\"onb\":true,\"ckv\":1,\"items\":[],\"nt\":{\"d\":7,\"h\":\"09:00\",\"ask\":\"x\"}}')}")
        p=await c.new_page();await p.goto(U);await p.wait_for_timeout(5500)
        chk("old test APK (1.32, no suffix) still gets the APK offer","Descarcă și instalează" in await p.inner_text("#sb"))
        await c.close()
        # web: noul service worker a preluat pagina
        c=await b.new_context(viewport={"width":390,"height":800});await fake_route(c,fonts=True)
        await c.add_init_script("Object.defineProperty(navigator,'serviceWorker',{value:Object.assign(new EventTarget(),{controller:{},register:async()=>({}),getRegistration:async()=>null})});if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('buzunar.v2','{\"onb\":true,\"ckv\":1,\"items\":[],\"nt\":{\"d\":7,\"h\":\"09:00\",\"ask\":\"x\"}}')}")
        p=await c.new_page();await p.goto(U);await p.wait_for_timeout(3000)
        await p.evaluate("navigator.serviceWorker.dispatchEvent(new Event('controllerchange'))");await p.wait_for_timeout(500)
        chk("web: new version pop-up with Reload",await p.evaluate("$('ov').classList.contains('on')&&/Reîncarcă acum/.test($('sb').textContent)"))
        await c.close();await b.close()
    finally:
        srv.terminate()
    done()
asyncio.run(main())
