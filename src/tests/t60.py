# 1.42: agenda goală și primul termen, pas cu pas; exemplele vechi dispar, termenele adevărate rămân
import asyncio,sys,json
sys.path.insert(0,"/tmp/claude-0/-home-claude/47db69b0-b487-5d18-a3d6-1f2f98c3be6e/scratchpad")
from playwright.async_api import async_playwright
from web import *
CFG=json.dumps(json.dumps({"mon":{"free":True}}))
RPC="window.__rpc={get_my_access:async()=>({pro:true,source:'free',free_mode:true}),am_i_admin:async()=>false,set_reminders:async(a)=>a.p.length};"
async def page(b,w=390,st=None,scheme="light"):
    c=await b.new_context(viewport={"width":w,"height":800},color_scheme=scheme,reduced_motion="reduce")
    await fake_route(c,nav=True)
    await c.add_init_script("if(!sessionStorage.i){sessionStorage.i=1;localStorage.setItem('fake.cfg',%s);%s}%s"%(CFG,"localStorage.setItem('buzunar.v2',%s)"%json.dumps(json.dumps(st)) if st else "",RPC))
    p=await c.new_page();p.errs=[];p.on("pageerror",lambda e:p.errs.append(str(e)))
    await p.goto("http://localhost:8860/");await p.wait_for_timeout(2500)
    if not st:
        await p.click("#sheet button:text-is('Sări peste')");await p.wait_for_timeout(1200);await p.evaluate("closeSheet()");await p.wait_for_timeout(300)
    return p
nxt="#sheet .btn:not(.alt)"
async def go(p):await p.click(nxt);await p.wait_for_timeout(120)
async def main():
    srv=serve(8860)
    try:
        async with async_playwright() as pw:
            b=await pw.chromium.launch()
            # ecranul gol
            p=await page(b)
            chk("fără exemple la prima pornire",await p.evaluate("S.items.length==0"))
            t=await p.inner_text("#main")
            chk("un singur lucru de făcut","Adaugă primul tău termen" in t and "Primii pași" not in t and "Exemplele" not in t and "Netflix" not in t)
            chk("șase începuturi",await p.locator(".t0g button").count()==6)
            # RCA, cu greșeli pe drum
            await p.click(".t0g button:has-text('RCA')");await p.wait_for_timeout(150);await go(p)
            chk("numele e cerut",await p.inner_text("#tutm")!="" and await p.evaluate("document.activeElement.id=='f_n'"))
            await p.fill("#f_n","Logan");await go(p);await go(p)
            chk("data e cerută",await p.inner_text("#tutm")=="Alege o dată.")
            await p.fill("#f_d",await p.evaluate("fmt(new Date(+td()+24*DAY+36e5*2))"))
            await p.click("#sheet .btn.alt");await p.wait_for_timeout(100)
            chk("Înapoi păstrează numele",await p.input_value("#f_n")=="Logan")
            await go(p)
            chk("Înapoi păstrează data",await p.input_value("#f_d")!="")
            await go(p);t=await p.inner_text("#sheet")
            chk("previzualizarea spune zilele","Mai ai 24 de zile" in t and "RCA · Logan" in t,t[:300])
            chk("și mementoul care mai poate veni","cu 7 zile înainte" in t)
            chk("nimic salvat până la capăt",await p.evaluate("S.items.length==0&&S.cars.length==0"))
            await go(p);await p.wait_for_timeout(900)
            chk("RCA salvat ca din formular",await p.evaluate("S.items.length==1&&S.items[0].t=='rca'&&S.items[0].rep==12&&S.cars[0].n=='Logan'"))
            chk("întrebarea despre memento spune la fel","cu 7 zile înainte" in await p.inner_text("#sheet"),await p.inner_text("#sheet"))
            await p.evaluate("closeSheet()");await p.wait_for_timeout(200)
            chk("Primii pași apare după primul termen","Primii pași" in await p.inner_text("#main"))
            # Abonamente, fără niciun abonament
            await p.evaluate("FIL='sub';render()");await p.wait_for_timeout(150);t=await p.inner_text("#main")
            chk("Abonamente: sugestia, nu exemple","Adaugă primul tău abonament" in t and "Nimic aici încă" not in t and "Spotify" not in t)
            await p.click(".t0 .btn");await p.wait_for_timeout(150);await p.fill("#f_n","Sala");await go(p)
            chk("prețul e cerut",await p.inner_text("#tutm")!="" and await p.input_value("#f_n")=="Sala")
            await p.fill("#f_p","150");await go(p);chk("data abonamentului pornește goală",await p.input_value("#f_d")=="")
            await p.fill("#f_d",await p.evaluate("plus(10)"));await go(p);await go(p);await p.wait_for_timeout(500)
            chk("abonament salvat",await p.evaluate("(x=>x&&x.p===150&&x.c=='m'&&x.n=='Sala')(S.items.find(x=>x.g=='sub'))"))
            chk("fără erori",not p.errs,str(p.errs))
            # celelalte începuturi, în engleză
            p=await page(b,320,scheme="dark");await p.evaluate("S.lang='en';LT_EN(()=>{langApply();render()})");await p.wait_for_timeout(500)
            for k,g,ty in (("itp","auto","itp"),("fac","fac",None),("ci","doc","ci"),("zi","per","zi")):
                await p.evaluate(f"S.items=[];render();tutStart('{k}')");await p.wait_for_timeout(200)
                for i in (1,2,3):
                    if i==1 and k!="fac":await p.fill("#f_n","Ana")
                    if i==2:await p.fill("#f_d","1990-05-17" if k=="zi" else await p.evaluate("plus(40)"))
                    if i<3:await go(p);await p.wait_for_timeout(150)
                x=await p.inner_text("#sheet");chk(f"{k}: engleză",not any(ch in x.replace("Ana","") for ch in "ășțĂȘȚ"),x)
                chk(f"{k}: încape la 320",await p.evaluate("$('sheet').scrollWidth<=$('sheet').clientWidth+1"))
                if k=="zi":chk("ziua: aniversarea care vine","days left" in x,x)
                await go(p);await p.wait_for_timeout(700);await p.evaluate("closeSheet()")
                chk(f"{k}: salvat",await p.evaluate(f"S.items.length==1&&S.items[0].g=='{g}'"+(f"&&S.items[0].t=='{ty}'" if ty else "")))
            for w in (320,360,560):
                await p.set_viewport_size({"width":w,"height":800});await p.evaluate("S.items=[];FIL='all';render()");await p.wait_for_timeout(300)
                chk(f"ecranul gol încape la {w}",await p.evaluate("document.documentElement.scrollWidth<=innerWidth"))
            await p.evaluate("S.items=[{id:'z',g:'per',t:'zi',n:'Ana',d:plus(20),rep:12,auto:true}]");await p.set_viewport_size({"width":360,"height":800})
            for f in ("all","sub","fac","doc"):
                await p.evaluate(f"FIL='{f}';render()");await p.wait_for_timeout(150)
                chk(f"butonul de filtre încape la 360 ({f})",await p.evaluate("document.querySelector('.fbtn').getBoundingClientRect().right<=innerWidth-12"),await p.evaluate("document.querySelector('.fbtn').getBoundingClientRect().right"))
            await p.evaluate("S.items=[];FIL='all';render()");await p.wait_for_timeout(200)
            x=await p.inner_text(".t0");chk("ecranul gol în engleză",not any(ch in x for ch in "ășțĂȘȚ"),x)
            chk("fără erori (2)",not p.errs,str(p.errs))
            # cine are deja aplicația: exemplele pleacă, ale lui rămân
            st={"v":2,"onb":"2026-01-01","items":[{"id":"e1","g":"sub","t":"sub","n":"Netflix","e":"N","p":60,"c":"m","d":"2027-05-01","ex":1},{"id":"m1","g":"doc","t":"ci","n":"Ion","d":"2028-05-01","rep":0}]}
            p=await page(b,390,st)
            chk("exemplele vechi dispar, termenul lui rămâne",await p.evaluate("S.items.map(x=>x.id).join()")=="m1")
            await b.close()
    finally: srv.terminate()
    done()
asyncio.run(main())
