# Capturile de referință pentru 4a (Familia: foaia, cardul, căsuța din formular, eticheta): site-ul real, 390x844. Contul e cel din src/tests/fake_sb.js, codul bun 123456.
# Rulare: PYTHONPATH=<src/tests> python3 ref4a.py <dosar-cu-web-și-fake_sb.js> [captură…] (web/ vine din `src/build_web.sh`; fake_sb.js din src/tests).
import asyncio,json,os,sys,datetime
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
PORT=8796;OUT=os.path.dirname(os.path.abspath(__file__));E="ana@test.ro";CODE="ABCDE23456"
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
ITEMS=[{"id":"p11","g":"per","t":"prog","n":"Dentist","d":d(1),"sh":True},{"id":"p12","g":"per","t":"prog","n":"Vaccin","d":d(3)},{"id":"a11","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":d(5)}]
THEIRS=[("Mama",[("Medic de familie",2),("Impozit local",20),("ITP Dacia",33),("Ziua lui Andrei",48)]),("Tata",[("Factura la gaz",6),("RCA",15),("Vizită la bunici",70)])]
async def signin(p):
    await p.evaluate("acctOpen()");await p.wait_for_timeout(500)
    await p.fill("#ac_e",E);await p.check("#ac_age");await p.click("#ac_go");await p.wait_for_timeout(700);await p.fill("#ac_c","123456");await p.click("#ac_go");await p.wait_for_timeout(1500)
async def family(p,members=True):
    await signin(p)
    await p.evaluate("""async([code,m])=>{const k=await derive(code),l=[];for(const [w,it] of m)l.push({user_id:w,group_hash:k.h,blob:await encr(k.key,{w,it:it.map(([n,d])=>({n,d,t:"prog",g:"per",rep:0,a:0})),gc:[]})});
      localStorage.setItem("fake.fam",JSON.stringify(l));S.fam={code,who:"Ana"};save();await famSetup();render()}""",[CODE,[(w,[(n,d(k)) for n,k in it]) for w,it in THEIRS] if members else []]);await p.wait_for_timeout(4500)
async def empty(p): await signin(p);await p.wait_for_timeout(4500);await p.evaluate("famOpen()")
async def bad(p): await empty(p);await p.fill("#fw","Ana");await p.fill("#fc","abcd-23");await p.evaluate("famJoin()")
async def noacct(p): await p.evaluate("famOpen()")
def sheet(act="",members=True):
    async def f(p): await family(p,members);await p.evaluate("famOpen();"+act)
    return f
# pe site cardul stă jos în Agendă, iar în Mai mult e doar pătratul „Familie” (rândul din „Instrumente”, q5h, e scos de q9v:39); în aplicația Kotlin, cardul și rândul stau în Mai mult
def card(members):
    async def f(p): await family(p,members);await p.evaluate("(()=>{const e=[...document.querySelectorAll('.card')].find(x=>/^Familie/.test(x.textContent.trim())||/^Family/.test(x.textContent.trim()));scrollTo(0,e.getBoundingClientRect().top+scrollY-120)})()")
    return f
async def more(p): await p.evaluate("TAB='more';render()")
async def more_in(p): await family(p);await more(p)
async def check(p): await family(p);await p.evaluate("editItem('p11')");await p.wait_for_timeout(600);await p.evaluate("$('f_sh').scrollIntoView({block:'center'})")
async def tag(p): await family(p);await p.evaluate("(()=>{const e=$('c_p11');scrollTo(0,e.getBoundingClientRect().top+scrollY-300)})()")
N={"theme":"dark"}
SHOTS=[("150-no-account",noacct,{}),("151-empty",empty,{}),("152-code-bad",bad,{}),("153-family",sheet(),{}),("154-alone",sheet("",False),{}),("155-rotate-again",sheet("famRotate()"),{}),("156-leave-again",sheet("famLeave()"),{}),
 ("157-card-empty",card(False),{}),("158-card-rows",card(True),{}),("159-more-no-family",more,{}),("160-more",more_in,{}),("161-check",check,{}),("162-tag",tag,{}),
 ("163-family-night",sheet(),N),("164-card-night",card(True),N),("165-empty-night",empty,N),("166-family-en",sheet(),{"lang":"en"}),("167-empty-en",bad,{"lang":"en"}),("168-card-en",card(True),{"lang":"en"})]
async def main():
    only=sys.argv[2:];srv=serve(PORT)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for name,f,kw in [x for x in SHOTS if not only or x[0] in only]:
            theme=kw.get("theme","light")
            c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2,color_scheme=theme);await fake_route(c,fonts=True,nav=True)
            ls={"fake.cfg":json.dumps({"mon":{"free":True}}),"buzunar.v2":json.dumps({"onb":True,"ckv":1,"items":ITEMS,"theme":theme,"at":5,"lang":kw.get("lang","ro"),"nt":{"d":7,"h":"09:00","ask":"x"}})}
            await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');Object.entries(%s).forEach(([k,v])=>localStorage.setItem(k,v))}"%json.dumps(ls))
            p=await c.new_page();await p.goto(f"http://localhost:{PORT}/");await p.evaluate("pushBanner=()=>{}");await p.wait_for_timeout(3000)
            try: await f(p);await p.wait_for_timeout(1100);await p.evaluate("document.activeElement.blur()");await p.screenshot(path=f"{OUT}/{name}.png")
            except Exception as e: print(name,e)
            await c.close()
    finally: srv.kill()
asyncio.run(main())
