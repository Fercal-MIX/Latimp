# Capturile de referință pentru 3a (contul din Mai mult: blocul fără și cu cont, foaia cu adresa, foaia cu codul, contul, alegerea agendei): site-ul real, 390x844.
# Serverul e cel simulat din src/tests/fake_sb.js: codul bun e 123456, contul are id-ul „u-<adresa>”.
# Rulare: PYTHONPATH=<src/tests> python3 ref3a.py <dosar-cu-web-și-fake_sb.js> (web/ vine din `src/build_web.sh`; fake_sb.js din src/tests).
import asyncio,json,os,sys,datetime
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
sub=lambda i,n,p,k:{"id":i,"g":"sub","t":"sub","n":n,"p":p,"c":"m","d":d(k)}
items=[sub("a1","Netflix",40,5),sub("a2","Spotify",26,7),{"id":"p1","g":"per","t":"prog","n":"Dentist","d":d(1)}]
E="ana@test.ro";CLOUD={"u-"+E:{"rev":4,"updated_at":"","state":{"items":items+[sub("a9","HBO Max",30,9),sub("a8","Duolingo",24,15)],"cars":[],"at":1}}}
U="http://localhost:8799/";OUT=os.path.dirname(os.path.abspath(__file__))
async def ctx(b,cloud=None):
    ST={"onb":True,"ckv":1,"items":items,"theme":"light","at":5,"nt":{"d":7,"h":"09:00","ask":"x"}}
    c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2);await fake_route(c,fonts=True,nav=True)
    ls={"fake.cfg":'{"mon":{"free":true}}',"buzunar.v2":json.dumps(ST)}
    if cloud: ls["fake.db"]=json.dumps(cloud)
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');Object.entries(%s).forEach(([k,v])=>localStorage.setItem(k,v))}"%json.dumps(ls))
    p=await c.new_page();await p.goto(U);await p.wait_for_timeout(3500)
    await p.evaluate("document.querySelectorAll('#pb').forEach(e=>e.remove());TAB='more';render()");await p.wait_for_timeout(700);return c,p
async def code(p):
    await p.evaluate("acctOpen()");await p.wait_for_timeout(500)
    await p.fill("#ac_e",E);await p.check("#ac_age");await p.click("#ac_go");await p.wait_for_timeout(700)
async def signin(p): await code(p);await p.fill("#ac_c","123456");await p.click("#ac_go");await p.wait_for_timeout(1500)
# grupul „Cont și date” (q9v): pe site blocul e în el, nu direct în Mai mult
async def block(p): await p.evaluate("mgGo('cont')")
async def start(p): await p.evaluate("acctOpen()")
async def block_in(p): await signin(p);await p.wait_for_timeout(5000);await block(p)
async def me(p): await signin(p);await p.wait_for_timeout(5000);await p.evaluate("acctOpen()")
async def main():
    srv=serve(8799)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for name,f,cloud in [("70-block-out",block,None),("71-block-in",block_in,None),("72-start",start,None),("73-code",code,None),("74-me",me,None),("75-choose",signin,CLOUD)]:
            c,p=await ctx(b,cloud)
            try: await f(p);await p.wait_for_timeout(1500);await p.screenshot(path=f"{OUT}/{name}.png")
            except Exception as e: print(name,e)
            await c.close()
    finally: srv.kill()
asyncio.run(main())
