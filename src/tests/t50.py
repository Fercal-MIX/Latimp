import asyncio,json,datetime
from playwright.async_api import async_playwright
from web import *
# 1.34: aplicația Android desenează sub barele sistemului; pagina primește marginile din pluginul LtNative
U="http://localhost:8799/"
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
items=[{"id":"s%d"%i,"g":"sub","t":"sub","n":"Abonament %d"%i,"p":10+i,"c":"m","d":d(3+i)} for i in range(8)]
ST={"onb":True,"ckv":1,"items":items,"theme":"light","nt":{"d":7,"h":"09:00","ask":"x"}}
def cap(old):
    lt="{addListener:(e,f)=>{(window.__lt=window.__lt||{})[e]=f;return Promise.resolve({remove(){}})},takeShare:async()=>({text:''}),setWidget:async(o)=>{(window.__wg=window.__wg||[]).push(JSON.parse(o.data))},"+\
       ("getInsets:async()=>{throw new Error('not implemented')},setBars:async()=>{throw new Error('not implemented')}}" if old else
        "getInsets:async()=>({top:32,bottom:24,left:0,right:0}),setBars:async(o)=>{(window.__bars=window.__bars||[]).push(o.light)}}")
    return "window.Capacitor={isNativePlatform:()=>true,getPlatform:()=>'android',isPluginAvailable:n=>n=='LtNative',Plugins:{LtNative:"+lt+",App:{addListener:()=>{},getInfo:async()=>({version:'1.34.0'})}}};"
async def page(b,old):
    c=await b.new_context(viewport={"width":390,"height":800});await fake_route(c,fonts=True,nav=True)
    await c.add_init_script(cap(old))
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',%s)}"%json.dumps(json.dumps(ST)))
    p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(U);await p.wait_for_timeout(4500)
    return c,p,errs
async def main():
    srv=serve(8799)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        c,p,errs=await page(b,False)
        v=await p.evaluate("getComputedStyle(document.documentElement).getPropertyValue('--sat').trim()+'|'+getComputedStyle(document.documentElement).getPropertyValue('--sab').trim()")
        chk("insets from the app become --sat / --sab",v=="32px|24px",v)
        g=await p.evaluate("""(()=>{const w=document.querySelector('body>.w'),s=getComputedStyle(document.body,'::before'),n=document.querySelector('.pn');
          return {top:w.getBoundingClientRect().top,strip:parseFloat(s.height),bg:s.backgroundColor==getComputedStyle(document.body).backgroundColor,navGap:innerHeight-n.getBoundingClientRect().bottom}})()""")
        chk("page starts below the status bar",g["top"]>=32,g)
        chk("a strip in the page colour covers what scrolls under the status bar",g["strip"]==32 and g["bg"],g)
        chk("bottom bar sits above the navigation bar",g["navGap"]>=24,g)
        await p.evaluate("tab('agenda');scrollTo(0,99999)");await p.wait_for_timeout(800);await p.evaluate("scrollTo(0,0)");await p.wait_for_timeout(1300)
        chk("hidden island stays above the status bar too",await p.evaluate("(()=>{const e=document.querySelector('.isl');return !e||(getComputedStyle(e).visibility=='hidden'&&e.getBoundingClientRect().bottom<=0)})()"))
        chk("light theme: dark icons in the system bars",await p.evaluate("(window.__bars||[]).slice(-1)[0]===true"),await p.evaluate("window.__bars"))
        await p.evaluate("themeSw(true)");await p.wait_for_timeout(2000)
        chk("dark theme: light icons in the system bars",await p.evaluate("(window.__bars||[]).slice(-1)[0]===false"),await p.evaluate("window.__bars"))
        await p.evaluate("__lt.insets({top:40,bottom:16,left:0,right:0})");await p.wait_for_timeout(200)
        chk("rotating or changing bars updates the margins",await p.evaluate("getComputedStyle(document.documentElement).getPropertyValue('--sat').trim()=='40px'"))
        # 1.41: cu PIN pornit, widgetul primește doar date, fără titluri
        w0=await p.evaluate("(window.__wg||[]).slice(-1)[0]")
        chk("widget gets the titles without PIN",bool(w0) and w0["items"][0]["t"].startswith("Abonament"),w0)
        await p.evaluate("lockPut({s:'0'.repeat(32),h:'a'.repeat(64),b:false,t:0})");await p.wait_for_timeout(700)
        w1=await p.evaluate("(window.__wg||[]).slice(-1)[0]")
        chk("PIN on: widget shows only dates",w1 and all(x["t"]=="Termen" for x in w1["items"]) and w1["items"][0]["l"]==w0["items"][0]["l"],w1)
        await p.evaluate("lockPut(null)");await p.wait_for_timeout(700)
        chk("PIN off: titles come back",(await p.evaluate("(window.__wg||[]).slice(-1)[0]"))["items"][0]["t"].startswith("Abonament"))
        chk("no page errors (new app)",not errs,errs);await c.close()
        # APK-uri mai vechi (fără getInsets): pagina rămâne ca înainte, fără erori
        c,p,errs=await page(b,True)
        g=await p.evaluate("(()=>({sat:getComputedStyle(document.documentElement).getPropertyValue('--sat').trim(),top:document.querySelector('body>.w').getBoundingClientRect().top}))()")
        chk("older app: no status-bar margin, only the 46 px kept for the island (1.39)",g["sat"]=="" and 44<=g["top"]<=48,g)
        chk("no page errors (older app)",not errs,errs);await c.close();await b.close()
    finally: srv.terminate()
    done()
asyncio.run(main())
