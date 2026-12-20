# Capturile de referință pentru 2d (banii: cardurile de la filtrul Abonamente, „Următoarele 12 luni”, blocul din Mai mult, Banii mei): site-ul real, 390x844, S.pro = true ca să apară cardurile Control.
# Rulare: PYTHONPATH=<src/tests> python3 ref2d.py <dosar-cu-web-și-fake_sb.js> (web/ vine din `src/build_web.sh`; fake_sb.js din src/tests).
import asyncio,json,os,sys,datetime
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
ph=lambda n,p:[{"d":d(n),"p":p}]
items=[{"id":"a1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":d(5),"ph":ph(-100,35)},
 {"id":"a2","g":"sub","t":"sub","n":"HBO Max","p":30,"c":"m","d":d(9)},
 {"id":"a3","g":"sub","t":"sub","n":"Spotify","p":26,"c":"m","d":d(7)},
 {"id":"a4","g":"sub","t":"sub","n":"iCloud","p":120,"c":"y","d":d(40)},
 {"id":"a5","g":"sub","t":"sub","n":"Vodafone","p":50,"c":"m","d":d(12)},
 {"id":"a6","g":"sub","t":"sub","n":"World Class","p":200,"c":"y","d":d(80)},
 {"id":"a7","g":"sub","t":"sub","n":"Duolingo","p":24,"c":"m","d":d(15)},
 {"id":"f1","g":"fac","t":"cur","n":"Enel","p":230,"d":d(3)},
 {"id":"f2","g":"fac","t":"gaz","n":"","p":80,"d":d(20)},
 {"id":"r1","g":"auto","t":"itp","n":"Dacia","p":150,"rep":24,"d":d(29)},
 {"id":"r2","g":"auto","t":"rca","n":"Dacia","p":900,"rep":12,"d":d(60)},
 {"id":"p1","g":"per","t":"prog","n":"Dentist","d":d(1)}]
U="http://localhost:8799/";OUT=os.path.dirname(os.path.abspath(__file__))
async def ctx(b):
    ST={"onb":True,"ckv":1,"items":items,"theme":"light","pro":True,"nt":{"d":7,"h":"09:00","ask":"x"}}
    c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2);await fake_route(c,fonts=True,nav=True)
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',%s)}"%json.dumps(json.dumps(ST)))
    p=await c.new_page();await p.goto(U);await p.wait_for_timeout(3500)
    await p.evaluate("document.querySelectorAll('#pb').forEach(e=>e.remove())");return c,p
async def step(b,name,js,after=None):
    c,p=await ctx(b)
    try:
        await p.evaluate(js);await p.wait_for_timeout(700)
        if after: await after(p)
        await p.wait_for_timeout(1500);await p.screenshot(path=f"{OUT}/{name}.png")
    except Exception as e: print(name,e)
    await c.close()
# cardul „Pe lună, în total” sub lista filtrului, adus în ecran
async def to_card(p): await p.evaluate("[...document.querySelectorAll('strong')].find(e=>e.textContent=='Pe lună, în total').scrollIntoView({block:'start'});scrollBy(0,-90)")
async def main():
    srv=serve(8799)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        await step(b,"60-sub-money","FIL='sub';swap()",to_card)
        await step(b,"61-forecast","FIL='sub';swap();fcOpen()")
        await step(b,"62-more-block","TAB='more';render()")
        await step(b,"63-banii","abGo()")
        await step(b,"64-banii-cat","abGo();abOpen('str')")
    finally: srv.kill()
asyncio.run(main())
