# Capturile de referință pentru 5a (Timp liber: Idei, Salvate, listele, weekendul, provocarea; cele cu dată depind de ziua rulării): site-ul real, 390x844 și 320x640, ca în panoul de azi (gratuit, fără Cadouri, inteligența artificială oprită), cu cardul vremii ascuns.
# Rulare: PYTHONPATH=<src/tests> python3 ref5a.py <dosar-cu-web-și-fake_sb.js> [captură…] (web/ vine din `src/build_web.sh`; fake_sb.js din src/tests). `SC` din tests/web.py (în copie) trebuie să arate spre același dosar.
import asyncio,json,os,sys
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
PORT=int(os.environ.get("PORT","8851"));OUT=os.path.dirname(os.path.abspath(__file__))
def js(*code):
    async def f(p):
        for c in code: await p.evaluate(c);await p.wait_for_timeout(700)
    return f
TOP="tab('free')";ASK="askIdeas()";SEE="scrollTo(0,document.querySelector('.icar').getBoundingClientRect().top+scrollY-130)"
OPEN="ADJ=true;FLT.time='O seară';FLT.who='În doi';render()"
# Salvate, liste, weekend, provocare și zile libere, cu agenda din jurul zilei de 2 ianuarie 2027
SV="FSEG='saved';render()"
CNT={"try_lists":[{"name":"Filme bune","items":["Dune","Arrival","Blade Runner 2049"]}],"challenge":{"month":"2027-01","title":"Patinoar","text":"Mergi o dată la patinoar luna asta.","steps":["Alege un patinoar","Ia mănuși"]}}
PAN="CNT=%s;render()"%json.dumps(CNT)
FULL={"saved":[{"t":"Puzzle sau joc de societate","d":"Alegeți unul pentru 60 de minute, fără telefon.","c":"gratis","m":"","ts":2},{"t":"Drumeție de o zi","d":"Un traseu marcat, ușor, la cel mult două ore de casă.","c":"~60 lei","m":"traseu marcat","ts":1}],
 "tl":[{"id":"a1","k":"film","n":"Dune","dn":False},{"id":"a2","k":"film","n":"Interstellar","dn":True},{"id":"a3","k":"rest","n":"Trattoria de la colț","dn":False}],"cars":[{"id":"c1","n":"B 12 ABC"}],
 "items":[{"id":"i1","g":"fac","t":"cur","n":"Enel","d":"2027-01-06","p":120},{"id":"i2","g":"auto","t":"rca","n":"B 12 ABC","d":"2027-01-02","car":"c1"}],"ch":{"on":True,"m":{"2026-12":{"t":"Atelier de ceramică","d":"2026-12-10"}}},"bud":{"inc":0,"fun":300}}
def at(sel,up): return "scrollTo(0,document.querySelector('%s').getBoundingClientRect().top+scrollY-%d)"%(sel,up)
N={"theme":"dark"};E={"lang":"en"};S3={"w":320,"h":640}
SHOTS=[("220-ideas",js(TOP),{}),("221-ideas-adjust",js(TOP,OPEN,"scrollTo(0,420)"),{}),("222-ideas-results",js(TOP,ASK,SEE),{}),("223-ideas-events",js(TOP,"setCat('out')",ASK,"scrollTo(0,99999)"),{}),
 ("224-ideas-say",js(TOP,"setCat('say')",ASK,"scrollTo(0,520)"),{}),("225-ideas-menu",js(TOP,"navMenuShow('free')"),{}),("226-ideas-form",js(TOP,ASK,"toAgenda(0)"),{}),
 ("227-ideas-night",js(TOP),N),("228-ideas-results-night",js(TOP,ASK,SEE),N),("229-ideas-320",js(TOP),S3),("230-ideas-results-320",js(TOP,ASK,SEE),S3),("231-ideas-en",js(TOP),E),("232-ideas-results-en",js(TOP,ASK,SEE),E),
 ("240-saved-empty",js(TOP,SV),{}),("241-saved",js(PAN,TOP,SV),FULL),("242-lists",js(PAN,TOP,SV,at(".qa",210)),FULL),("243-saved-night",js(PAN,TOP,SV),{**FULL,**N}),("244-lists-night",js(PAN,TOP,SV,at(".qa",210)),{**FULL,**N}),("245-lists-en",js(PAN,TOP,SV,at(".qa",210)),{**FULL,**E}),
 ("250-weekend",js(TOP,PAN,at(".fy",90)),FULL),("251-weekend-night",js(TOP,PAN,at(".fy",90)),{**FULL,**N}),("252-weekend-en",js(TOP,PAN,at(".fy",90)),{**FULL,**E}),("253-challenge-off",js(TOP,at(".fy",90)),{}),("254-challenge-sheet",js(TOP,"chDone()"),FULL),("255-holidays",js(TOP,"holShow()"),FULL),("256-break-agenda",js("scrollTo(0,0)"),{**FULL,"items":FULL["items"][:1],"nt":{"d":1,"h":"09:00","ask":"x"}})]
async def main():
    only=sys.argv[2:];srv=serve(PORT)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for name,f,kw in [x for x in SHOTS if not only or x[0] in only]:
            kw=dict(kw);w=kw.pop("w",390);h=kw.pop("h",844);theme=kw.get("theme","light")
            c=await b.new_context(viewport={"width":w,"height":h},device_scale_factor=2,color_scheme=theme,reduced_motion="reduce",service_workers="block")
            await c.route(lambda u:not u.startswith("http://localhost"),lambda r:r.abort());await fake_route(c,fonts=True,nav=True)
            st={"onb":True,"ckv":1,"items":[],"theme":theme,"at":5,"lang":"ro","nt":{"d":7,"h":"09:00","ask":"x"}};st.update(kw)
            ls={"fake.cfg":json.dumps({"mon":{"free":True},"flags":{"fcm":True,"gifts":False}}),"buzunar.v2":json.dumps(st),"latimp.wx":json.dumps({"no":1})}
            await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');Object.entries(%s).forEach(([k,v])=>localStorage.setItem(k,v))}"%json.dumps(ls))
            p=await c.new_page();await p.goto(f"http://localhost:{PORT}/");await p.evaluate("pushBanner=()=>{}");await p.wait_for_timeout(2500)
            try: await f(p);await p.wait_for_timeout(700);await p.evaluate("document.activeElement.blur()");await p.screenshot(path=f"{OUT}/{name}.png")
            except Exception as e: print(name,e)
            await c.close()
    finally: srv.kill()
asyncio.run(main())
