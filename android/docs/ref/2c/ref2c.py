# Capturile de referință pentru 2c (filtre, căutare, lună, insulă, meniu cu fundal estompat): site-ul real, utilizator gratuit, 390x844.
# Rulare: PYTHONPATH=<src/tests> python3 ref2c.py (serverul local vine din web.py și servește <scratchpad>/web, adică `src/build_web.sh`).
import asyncio,json,os,re
from playwright.async_api import async_playwright
from web import *
# `refshots.py` rulează capturi la import; de acolo luăm doar lista `items` (aceleași date ca la 2b/2b2), executând bucata cu ea.
import datetime
_src=open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"..","refshots.py"),encoding="utf-8").read()
exec("def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()\n"+_src[_src.index("items=["):_src.index("async def shot")],globals())
U="http://localhost:8799/";OUT=os.path.dirname(os.path.abspath(__file__))
async def ctx(b,more=0,nav=True):
    its=items+[{"id":"z%d"%i,"g":"per","t":"prog","n":"Programare %d"%i,"d":d(70+i*9)} for i in range(more)]
    ST={"onb":True,"ckv":1,"items":its,"theme":"light","nt":{"d":7,"h":"09:00","ask":"x"}}
    c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2);await fake_route(c,fonts=True,nav=nav)
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',%s)}"%json.dumps(json.dumps(ST)))
    p=await c.new_page();await p.goto(U);await p.wait_for_timeout(3500)
    await p.evaluate("document.querySelectorAll('#pb').forEach(e=>e.remove())");return c,p
async def snap(p,n): await p.wait_for_timeout(900);await p.screenshot(path=f"{OUT}/{n}.png")
async def step(b,name,js,after=None,more=0,nav=True):
    c,p=await ctx(b,more,nav)
    try:
        if js: await p.evaluate(js)
        if after: await after(p)
        await snap(p,name)
    except Exception as e: print(name,e)
    await c.close()
async def island(p):
    # inelul iese din ecran: derulăm până pornește insula (ISL.on)
    for y in (500,900,1400,2000):
        await p.evaluate(f"scrollTo(0,{y})");await p.wait_for_timeout(500)
        if await p.evaluate("ISL.on"): return
    print("insula nu a apărut")
async def island_open(p): await island(p);await p.click(".isl .ip");await p.wait_for_timeout(700)
async def live_open(p):
    await p.evaluate("scrollTo(0,1500)");await p.wait_for_timeout(500);await p.click("#lti");await p.wait_for_timeout(900)
async def search(p):
    await p.fill("#sr_q","dac");await p.wait_for_timeout(400)
async def main():
    srv=serve(8799)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        await step(b,"50-filter-sub","FIL='sub';swap()")
        await step(b,"51-filter-auto","FIL='auto';swap()")
        await step(b,"52-search","srOpen()",search)
        await step(b,"53-month","CALV='month';CDAY='';swap()")
        await step(b,"54-month-day","CALV='month';CDAY=items0();swap()".replace("items0()","S.items[0].d"))
        # 55-56: insula cu următorul termen la derulare (q8k) trăiește doar în modul vechi (__ltNav0); în modul curent o înlocuiește insula vie (58-59, q9i)
        await step(b,"55-island",None,island,10,False)
        await step(b,"56-island-open",None,island_open,10,False)
        await step(b,"58-live-island",None,lambda p:p.evaluate("scrollTo(0,1500)"),10)
        await step(b,"59-live-island-open",None,live_open,10)
        await step(b,"57-menu-blur",None,lambda p:p.click("#afab"))
    finally: srv.kill()
asyncio.run(main())
