# Capturile de referință pentru 3c (foaia „Trimite către LaTimp”): site-ul real, 390x844.
# Rulare: PYTHONPATH=<src/tests> python3 ref3c.py <dosar-cu-web-și-fake_sb.js> (web/ vine din `src/build_web.sh`; fake_sb.js din src/tests).
import asyncio,json,os,sys,datetime
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
ITEMS=[{"id":"a11","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":d(5)},{"id":"p11","g":"per","t":"prog","n":"Dentist","d":d(1)},{"id":"r11","g":"auto","t":"rca","n":"Dacia","d":d(40),"rep":12}]
PORT=8798;OUT=os.path.dirname(os.path.abspath(__file__))
BILL="Factura Enel, total de plată 214,37 lei, scadentă "+(datetime.date.today()+datetime.timedelta(days=20)).strftime("%d.%m.%Y")
NODATE="Programare la dentist, cabinetul din centru"
def sheet(t):
    async def f(p): await p.evaluate("t=>inboxOpen(t)",t)
    return f
async def menu(p): await p.evaluate("document.querySelector('.afab').click()")
async def edit(p): await sheet(BILL)(p);await p.wait_for_timeout(500);await p.evaluate("inboxEdit()")
async def saved(p): await sheet(BILL)(p);await p.wait_for_timeout(500);await p.evaluate("inboxSave()")
SHOTS=[("100-menu",menu,{}),("101-empty",sheet(""),{}),("102-bill",sheet(BILL),{}),("103-no-date",sheet(NODATE),{}),("104-bill-night",sheet(BILL),{"theme":"dark"}),
 ("105-edit",edit,{}),("106-saved",saved,{}),("107-bill-en",sheet(BILL),{"lang":"en"})]
async def main():
    srv=serve(PORT)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for name,f,kw in SHOTS:
            theme=kw.get("theme","light")
            c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2,color_scheme=theme);await fake_route(c,fonts=True,nav=True)
            ls={"fake.cfg":json.dumps({"mon":{"free":True}}),"buzunar.v2":json.dumps({"onb":True,"ckv":1,"items":ITEMS,"theme":theme,"at":5,"lang":kw.get("lang","ro"),"nt":{"d":7,"h":"09:00","ask":"x"}})}
            await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');Object.entries(%s).forEach(([k,v])=>localStorage.setItem(k,v))}"%json.dumps(ls))
            p=await c.new_page();await p.goto(f"http://localhost:{PORT}/");await p.evaluate("pushBanner=()=>{}");await p.wait_for_timeout(3500)
            try: await f(p);await p.wait_for_timeout(1100);await p.evaluate("document.activeElement.blur()");await p.screenshot(path=f"{OUT}/{name}.png")
            except Exception as e: print(name,e)
            await c.close()
    finally: srv.kill()
asyncio.run(main())
