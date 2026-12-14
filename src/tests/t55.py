import asyncio,json
from playwright.async_api import async_playwright
from web import *
# 1.37: setările, textele și conținutul vin într-o singură cerere; la revenirea în aplicație se reîmprospătează cel mult o dată la 5 minute.
U="http://localhost:8771/"
CFG={"mon":{"free":True},"news":{"on":True,"title":"Noutate 137","body":"Text","audience":"all","at":"2026-12-14T10:00:00Z"}}
CNT={"challenge":{"month":__import__("datetime").date.today().strftime("%Y-%m"),"title":"Provocarea 137","text":"x"}}
TXT={"promo_banner":"Banner 137"}
async def mk(b):
    c=await b.new_context(viewport={"width":390,"height":800},service_workers="block");await fake_route(c,fonts=True)
    st={"onb":True,"at":5,"items":[],"cars":[],"saved":[]}
    init="if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');"+"".join("localStorage.setItem('%s',%s);"%(k,json.dumps(json.dumps(v))) for k,v in (("fake.cfg",CFG),("fake.cnt",CNT),("fake.txt",TXT),("buzunar.v2",st)))
    init+="localStorage.setItem('latimp.auth',JSON.stringify({user:{id:'u1',email:'ana@test.ro'},access_token:'t'}));}"
    init+="window.__acc=0;window.__rpc={get_my_access:async()=>{window.__acc++;return{pro:true,source:'free'}},am_i_admin:async()=>false,set_reminders:async()=>0};"
    await c.add_init_script(init)
    p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)))
    await p.goto(U);await p.wait_for_timeout(2500)
    return c,p,errs
async def vis(p):
    await p.evaluate("Object.defineProperty(document,'visibilityState',{value:'visible',configurable:true});document.dispatchEvent(new Event('visibilitychange'));window.dispatchEvent(new Event('visibilitychange'))")
    await p.wait_for_timeout(600)
async def main():
    srv=serve(8771)
    try:
        async with async_playwright() as pw:
            b=await pw.chromium.launch()
            c,p,e=await mk(b)
            n=await p.evaluate("window.__cfgReads")
            chk("startup: settings, texts and content in one request",n==1,n)
            chk("settings applied",await p.evaluate("CFGW.news&&CFGW.news.title")=="Noutate 137")
            chk("texts applied",await p.evaluate("TXW&&TXW.promo_banner")=="Banner 137")
            chk("content applied and kept for offline",await p.evaluate("CNT&&CNT.challenge.title")=="Provocarea 137" and (await p.evaluate("JSON.parse(localStorage.getItem('latimp.cnt'))"))["challenge"]["title"]=="Provocarea 137")
            a0=await p.evaluate("window.__acc")
            for _ in range(5): await vis(p)
            chk("coming back often within 5 minutes: no new requests",await p.evaluate("window.__cfgReads")==1 and await p.evaluate("window.__acc")==a0,[await p.evaluate("window.__cfgReads"),await p.evaluate("window.__acc"),a0])
            await p.evaluate("accBoot.t=Date.now()-301e3");await vis(p)
            chk("after 5 minutes: settings and account refreshed once",await p.evaluate("window.__cfgReads")==2 and await p.evaluate("window.__acc")==a0+1,[await p.evaluate("window.__cfgReads"),await p.evaluate("window.__acc"),a0])
            await vis(p)
            chk("and not again right after",await p.evaluate("window.__cfgReads")==2)
            await p.evaluate("localStorage.setItem('fake.txt',JSON.stringify({promo_banner:'Banner nou'}));accBoot.t=0");await vis(p)
            chk("a changed text arrives on the next refresh",await p.evaluate("TXW.promo_banner")=="Banner nou")
            chk("no page errors",not e,e)
            await c.close();await b.close()
    finally: srv.terminate()
    done()
asyncio.run(main())
