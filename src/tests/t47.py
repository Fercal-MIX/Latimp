import asyncio,json
from playwright.async_api import async_playwright
from web import *
# actualizările din aplicație (pluginul simulat) și fereastra „Versiune nouă” pe web
U="http://localhost:8794/"
CAP="""window.__up={dl:0,set:0,next:0,ready:0};window.__j=null;
window.Capacitor={isNativePlatform:()=>true,getPlatform:()=>'android',Plugins:{
 App:{addListener:(e,f)=>{(window.__ap=window.__ap||{})[e]=f}},
 CapacitorHttp:{get:async(o)=>({status:200,data:window.__j})},
 CapacitorUpdater:{notifyAppReady:async()=>{__up.ready++},addListener:async(e,f)=>{setTimeout(()=>f({percent:60}),5);return{remove(){}}},
  download:async(o)=>{__up.dl++;__up.url=o.url;__up.ck=o.checksum;return{id:'b1',version:o.version}},set:async(o)=>{__up.set++},next:async(o)=>{__up.next++}}}};
window.LT_BUILD='1.28.110';window.LT_NATIVE='aaa';"""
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
        J={"build":"1.28.115","native":"aaa","notes":["Ceva nou"],"web":{"url":"https://x/latimp-web.zip","sha256":"ab12"},"apk":{"url":"https://x/latimp.apk","code":215}}
        c,p,errs=await ctx(b,J);await p.wait_for_timeout(5500)
        chk("app tells the updater it started fine",await p.evaluate("__up.ready")>=1)
        chk("newer web version: downloaded in the background, with its SHA-256",await p.evaluate("__up.dl==1&&__up.url=='https://x/latimp-web.zip'&&__up.ck=='ab12'"))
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
        # partea nativă s-a schimbat: cere APK-ul, nu descarcă pachetul web
        c,p,errs=await ctx(b,dict(J,native="bbb"));await p.wait_for_timeout(5500)
        t=await p.inner_text("#sb")
        chk("native change: asks to install the new APK",await p.evaluate("__up.dl==0") and "Descarcă și instalează" in t,t[:160])
        chk("no page errors (native change)",not errs,errs);await c.close()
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
