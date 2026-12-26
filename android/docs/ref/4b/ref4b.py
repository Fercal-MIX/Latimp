# Capturile de referință pentru 4b (ecranul gol, tutorialul, profilul, „Eveniment de viață”, pașii și istoricul, „Săptămâna ta”, „Anul tău”): site-ul real, 390x844, fără cont.
# Ecranul gol și tutorialul sunt doar pe ramura primul-termen: dosarul se face dintr-o copie a ei (git archive), nu din src/parts de aici.
# Rulare: PYTHONPATH=<src/tests> python3 ref4b.py <dosar-cu-web-și-fake_sb.js> [captură…] (web/ vine din `src/build_web.sh`; fake_sb.js din src/tests). `SC` din tests/web.py (în copie) trebuie să arate spre același dosar.
import asyncio,json,os,sys,datetime
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
PORT=int(os.environ.get("PORT","8847"));OUT=os.path.dirname(os.path.abspath(__file__))
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
ONE=[{"id":"p11","g":"per","t":"prog","n":"Dentist","d":d(12)}]
CAR=ONE+[{"id":"r1","g":"auto","t":"rca","n":"Logan","car":"k1","d":d(40),"rep":12},{"id":"v1","g":"auto","t":"rov","n":"Logan","car":"k1","d":d(80),"rep":12}]
SEL={"prof":{"sel":["car","pet"],"skip":[],"hide":False}}
def js(code):
    async def f(p): await p.evaluate(code)
    return f
def tut(k,name=None,date=None,steps=0,more=""):
    async def f(p):
        await p.evaluate(f"tutStart('{k}')");await p.wait_for_timeout(300)
        if name: await p.fill("#f_n",name)
        if more: await p.evaluate(more)
        for i in range(steps):
            if i==1 and date: await p.fill("#f_d",date)
            await p.click("#sheet .btn:not(.alt)");await p.wait_for_timeout(200)
    return f
N={"theme":"dark"};E={"lang":"en"}
def at(code,sel):
    async def f(p):
        await p.evaluate(code);await p.wait_for_timeout(600)
        await p.evaluate("s=>{const e=[...document.querySelectorAll(s)];(e.find(x=>/Pași|Istoric|Steps|Rezumat s|Weekly|Anul t/.test(x.textContent))||e[0]).scrollIntoView({block:'start'})}",sel)
    return f
Y=str(datetime.date.today().year)
WK={"nt":{"d":7,"h":"09:00","ask":"x","wk":True},"cars":[{"id":"k1","n":"Logan"}],"prof":{"hide":True},"items":[{"id":"z1","g":"per","t":"zi","n":"Ana","d":d(2),"rep":12,"auto":True},{"id":"i1","g":"auto","t":"itp","n":"Logan","car":"k1","d":d(2),"rep":24,
 "ss":[{"t":"Programare la stație","dn":True},{"t":"Talonul și cartea mașinii","dn":True},{"t":"Plata","dn":False}],"hist":[{"d":d(-900),"p":150},{"d":d(-300),"p":180,"km":84200},{"d":d(-200)}]},
 {"id":"f1","g":"fac","t":"cur","n":"Enel","d":d(4),"p":120,"rep":1},{"id":"s1","g":"sub","t":"sub","n":"Netflix","p":50,"c":"m","d":d(1),"k":True},{"id":"m1","g":"san","t":"med","n":"","d":d(5),"rep":12},{"id":"b1","g":"doc","t":"cb","n":"Card BT","d":d(6),"rep":0}]}
YR={"ch":{"m":{Y+"-02":{"t":"Olărit"},Y+"-05":{"t":"Drumeție"}}},"tl":[{"id":"t1","k":"loc","n":"Bran","dn":True}],"saved":[{"id":"q1","t":"Picnic","ts":int(datetime.datetime.now().timestamp()*1000)}],"ppl":{"ana":{"given":[{"y":int(Y),"t":"Carte"}]}}}
SHOTS=[("170-empty",js("0"),{}),("171-empty-sub",js("FIL='sub';render()"),{"items":ONE}),("172-tut-name",tut("rca"),{}),("173-tut-name-missing",tut("rca",steps=1),{}),("174-tut-date",tut("rca","Logan",steps=1),{}),
 ("175-tut-preview",tut("rca","Logan",d(24),2),{}),("176-tut-sub",tut("sub"),{}),("177-tut-bill",tut("fac"),{}),("178-tut-birthday-preview",tut("zi","Ana","1990-05-17",2),{}),
 ("179-prof-ask",js("0"),{"items":ONE}),("180-prof-sheet",js("PSEL=['car','pet'];profDraw()"),{"items":ONE}),("181-prof-list",js("0"),{"items":ONE,**SEL}),("182-prof-empty",js("0"),SEL),
 ("183-prof-row",js("0"),{"items":CAR,**SEL}),("184-prof-row-sheet",js("profList()"),{"items":CAR,**SEL}),
 ("185-life-car",js("lifeOpen('car')"),{"items":ONE}),("186-life-existing",js("lifeOpen('car')"),{"items":CAR,"cars":[{"id":"k1","n":"Logan"}]}),("187-life-wedding",js("LE.d='';lifeOpen('wed')"),{"items":ONE}),("188-menu",js("$('afab').click()"),{"items":ONE}),
 ("189-empty-night",js("0"),N),("190-tut-preview-night",tut("rca","Logan",d(24),2),N),("191-tut-name-night",tut("rca",steps=1),N),("192-prof-list-night",js("0"),{"items":ONE,**SEL,**N}),("193-life-night",js("lifeOpen('car')"),{"items":CAR,"cars":[{"id":"k1","n":"Logan"}],**N}),
 ("194-empty-en",js("0"),E),("195-tut-preview-en",tut("rca","Logan",d(24),2),E),("196-prof-sheet-en",js("profDraw()"),{"items":ONE,**E}),("197-life-en",js("lifeOpen('baby')"),{"items":ONE,**E}),
 ("198-steps",at("editItem('i1')","#sheet label"),WK),("199-steps-new",at("editItem('b1')","#sheet label"),WK),("200-steps-tag",at("0",".lg"),WK),("201-week",js("0"),WK),("202-week-sheet",js("tab('more');setTimeout(wkShow,500)"),WK),("203-week-none",js("tab('more');setTimeout(wkShow,500)"),{**WK,"items":[]}),
 ("204-week-row",at("notifGo()",".it"),WK),("205-year",js("tab('more');setTimeout(yrShow,500)"),{**WK,**YR}),("206-year-empty",js("tab('more');setTimeout(yrShow,500)"),{}),("207-car-cost",js("FIL='auto';render()"),{**WK,"nt":{"d":7,"h":"09:00","ask":"x"}}),("208-year-row",js("tab('more');[...document.querySelectorAll('.mgr button')][1].click()"),WK),
 ("209-steps-night",at("editItem('i1')","#sheet label"),{**WK,**N}),("210-week-night",js("0"),{**WK,**N}),("211-year-night",js("tab('more');setTimeout(yrShow,500)"),{**WK,**YR,**N}),
 ("212-steps-en",at("editItem('i1')","#sheet label"),{**WK,**E}),("213-steps-new-en",at("editItem('b1')","#sheet label"),{**WK,**E}),("214-week-en",js("tab('more');setTimeout(wkShow,500)"),{**WK,**E}),("215-year-en",js("tab('more');setTimeout(yrShow,500)"),{**WK,**YR,**E}),("216-car-cost-en",js("FIL='auto';render()"),{**WK,**E})]
async def main():
    only=sys.argv[2:];srv=serve(PORT)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for name,f,kw in [x for x in SHOTS if not only or x[0] in only]:
            theme=kw.get("theme","light")
            c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2,color_scheme=theme,reduced_motion="reduce");await fake_route(c,fonts=True,nav=True)
            st={"onb":True,"ckv":1,"items":[],"theme":theme,"at":5,"lang":"ro","nt":{"d":7,"h":"09:00","ask":"x"}};st.update(kw)
            ls={"fake.cfg":json.dumps({"mon":{"free":True}}),"buzunar.v2":json.dumps(st)}
            await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');Object.entries(%s).forEach(([k,v])=>localStorage.setItem(k,v))}"%json.dumps(ls))
            p=await c.new_page();await p.goto(f"http://localhost:{PORT}/");await p.evaluate("pushBanner=()=>{}");await p.wait_for_timeout(3000)
            try: await f(p);await p.wait_for_timeout(900);await p.evaluate("document.activeElement.blur()");await p.screenshot(path=f"{OUT}/{name}.png")
            except Exception as e: print(name,e)
            await c.close()
    finally: srv.kill()
asyncio.run(main())
