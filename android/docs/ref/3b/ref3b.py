# Capturile de referință pentru 3b (Notificări, întrebarea după primul termen, bannerul, linia „Memento” din formular): site-ul real, 390x844, ca aplicația din magazin.
# Aplicația publicată e aceeași pagină cu partea nativă (q9n), pornită aici de un `window.Capacitor` simulat; `perm` = răspunsul Android la cererea de permisiune.
# Rulare: PYTHONPATH=<src/tests> python3 ref3b.py <dosar-cu-web-și-fake_sb.js> (web/ vine din `src/build_web.sh`; fake_sb.js din src/tests).
import asyncio,json,os,sys,datetime
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
sub=lambda i,n,p,k:{"id":i,"g":"sub","t":"sub","n":n,"p":p,"c":"m","d":d(k)}
ITEMS=[sub("a11","Netflix",40,5),sub("a12","Spotify",26,7),{"id":"p11","g":"per","t":"prog","n":"Dentist","d":d(1)},{"id":"r11","g":"auto","t":"rca","n":"Dacia","d":d(40),"rep":12}]
U="http://localhost:8799/";OUT=os.path.dirname(os.path.abspath(__file__))
NOW=int(datetime.datetime.now().timestamp()*1000)
CAP="""window.Capacitor={isNativePlatform:()=>true,getPlatform:()=>"android",Plugins:{LocalNotifications:{getPending:async()=>({notifications:[]}),cancel:async()=>{},schedule:async()=>{},requestPermissions:async()=>({display:"%s"}),addListener:()=>{}},App:{addListener:()=>{},exitApp:()=>{}}}};"""
async def ctx(b,nt=None,more=None,ln=True,perm="granted",items=ITEMS,theme="light",mail=False):
    ST={"onb":True,"ckv":1,"items":items,"theme":theme,"at":5,"nl":NOW,"nt":{"d":7,"h":"09:00","ask":"x","push":ln,**(nt or {})},**(more or {})}
    c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2,color_scheme=theme);await fake_route(c,fonts=True,nav=True)
    await c.add_init_script(CAP%perm)
    ls={"fake.cfg":json.dumps({"mon":{"free":True},**({"mail_rem":{"on":True}} if mail else {})}),"buzunar.v2":json.dumps(ST)}
    if ln: ls["latimp.ln"]="1"
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');Object.entries(%s).forEach(([k,v])=>localStorage.setItem(k,v))}"%json.dumps(ls))
    p=await c.new_page();await p.goto(U);await p.wait_for_timeout(3500);return c,p
async def notif(p): await p.evaluate("notifGo()");await p.wait_for_timeout(700)
async def at(p,t): await p.evaluate("t=>{const e=[...document.querySelectorAll('.gt')].find(x=>x.textContent.trim()==t);scrollTo(0,e.getBoundingClientRect().top+scrollY-70)}",t);await p.wait_for_timeout(400)
def sec(t):
    async def f(p): await notif(p);await at(p,t)
    return f
async def more(p): await p.evaluate("TAB='more';VIEW='main';render()")
async def denied(p): await notif(p);await p.evaluate("pushOn()");await p.wait_for_timeout(600);await at(p,"Unde le primești")
async def prime(p): await p.evaluate("document.querySelectorAll('.lti').forEach(e=>e.remove());primeOpen()")
async def edit(p): await p.evaluate("editItem('r11')");await p.wait_for_timeout(600);await p.evaluate("document.querySelector('.chn').scrollIntoView({block:'center'})")
async def banner(p): await p.evaluate("pushBanner('Dentist','Termenul e mâine, pe '+nice(S.items[2].d).replace(/\\.$/,'')+'.')")
async def week(p): await notif(p);await p.evaluate("wkShow()")
REP={"rep":True,"n":4,"i":2,"day":True};HIST={"nh":[{"t":"Dentist","b":"Termenul e mâine, pe 24 dec.","ts":NOW-3*60000},{"t":"RCA · Dacia","b":"Termenul e în 7 zile, pe 30 dec. Și încă un termen.","ts":NOW-5*3600000}]}
SHOTS=[("80-more",more,{}),("81-top",notif,{}),("82-repeat",sec("Repetare"),{"nt":REP}),("83-look",sec("Acte importante"),{"nt":REP}),("84-other",sec("Alte mesaje, nu memento-uri"),{"nt":{"wk":True}}),("85-pause",sec("Pauză"),{}),
 ("86-paused-history",sec("Pauză"),{"more":{"np":d(7),**HIST}}),("87-off",sec("Unde le primești"),{"ln":False}),("88-denied",denied,{"ln":False,"perm":"denied"}),("89-mail",sec("Unde le primești"),{"mail":True}),
 ("90-prime",prime,{"ln":False,"nt":{"ask":""},"items":[ITEMS[3]]}),("91-form-on",edit,{}),("92-form-off",edit,{"ln":False}),("93-banner",banner,{}),("94-week",week,{"nt":{"wk":True}}),
 ("95-top-night",notif,{"theme":"dark"}),("96-look-night",sec("Unde le primești"),{"theme":"dark","more":HIST})]
async def main():
    srv=serve(8799)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for name,f,kw in SHOTS:
            c,p=await ctx(b,**kw)
            try: await f(p);await p.wait_for_timeout(900);await p.screenshot(path=f"{OUT}/{name}.png")
            except Exception as e: print(name,e)
            await c.close()
    finally: srv.kill()
asyncio.run(main())
