import asyncio,json,datetime
from playwright.async_api import async_playwright
from web import *
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
items=[{"id":"a1","g":"auto","t":"rca","n":"B 21 LTM","d":d(4),"rep":12,"note":""},
 {"id":"s1","g":"sub","t":"sub","n":"Abonament filme","p":59,"c":"m","d":d(2),"note":""},
 {"id":"s2","g":"sub","t":"sub","n":"Abonament muzică","p":25,"c":"m","d":d(9),"note":""},
 {"id":"f1","g":"fac","t":"cur","n":"Acasă","p":214,"d":d(6),"rep":1,"note":""},
 {"id":"f2","g":"fac","t":"gaz","n":"Acasă","p":138,"d":d(12),"rep":1,"note":""},
 {"id":"p1","g":"per","t":"zi","n":"Ana","d":d(15),"rep":12,"auto":True,"note":""},
 {"id":"d1","g":"doc","t":"ci","n":"","d":d(900),"note":""},
 {"id":"i1","g":"auto","t":"itp","n":"B 21 LTM","d":d(98),"rep":24,"note":""},
 {"id":"v1","g":"auto","t":"rov","n":"B 21 LTM","d":d(40),"rep":12,"note":""}]
ST={"onb":True,"at":5,"ckv":1,"items":items,"cars":[{"id":"c1","n":"B 21 LTM","eu":"e6"}],"saved":[],"theme":"light","nt":{"d":7,"h":"09:00","ask":"x"},"fs":{"hide":1}}
SCR=[("agenda","FIL='all';CALV='list';tab('agenda')",None,None),("auto","tab('agenda');FIL='auto';render()",None,"AUTO"),("ideas","tab('free');FSEG='ideas';render()",None,"IDEAS"),("gifts","tab('free');FSEG='gifts';render()",None,None),("notif","tab('more');notifGo()",None,None),("solve","tab('agenda');FIL='all';render();solve('a1')",None,None),("week","tab('agenda');wkShow()",None,None),("inbox","tab('agenda');inboxOpen('Abonament sală\\nDe plată 138,40 lei până pe '+nice(plus(12)))",None,None)]
async def go():
    srv=serve(8813)
    async with async_playwright() as p:
        b=await p.chromium.launch()
        c=await b.new_context(viewport={"width":390,"height":740},device_scale_factor=2.4)
        await fake_route(c,fonts=True,nav=True)
        await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('latimp.nmh','1');localStorage.setItem('fake.cfg',%s);localStorage.setItem('buzunar.v2',%s)}"%(json.dumps(json.dumps({"mon":{"free":True}})),json.dumps(json.dumps(ST))))
        pg=await c.new_page();await pg.goto("http://localhost:8813/");await pg.wait_for_timeout(3000)
        await pg.wait_for_timeout(6000)
        for n,js,cl,ex in SCR:
            await pg.evaluate("closeSheet()");await pg.evaluate(js);await pg.wait_for_timeout(900)
            if cl: await pg.click(cl);await pg.wait_for_timeout(900)
            await pg.evaluate("[...document.querySelectorAll('body *')].filter(e=>getComputedStyle(e).position=='fixed'&&/acum/.test(e.textContent||'')&&!e.closest('nav')&&e.textContent.length<200).forEach(e=>e.remove())")
            await pg.evaluate("scrollTo(0,0)");await pg.wait_for_timeout(200)
            if ex=="IDEAS":
                await pg.evaluate("askIdeas()");await pg.wait_for_timeout(2500)
                await pg.evaluate("(()=>{const e=[...document.querySelectorAll('#main .card,#main .it')].find(x=>/Salvează|minute|gratis|lei/.test(x.textContent)&&x.getBoundingClientRect().top>300);if(e)scrollTo(0,scrollY+e.getBoundingClientRect().top-120)})()");await pg.wait_for_timeout(300);await pg.evaluate("scrollBy(0,365)");await pg.wait_for_timeout(500)
            if ex=="AUTO":
                await pg.evaluate("(()=>{const e=[...document.querySelectorAll('#main h2,#main h3,#main .gt,#main .car,#main .li')].find(x=>/ITP|Rovinieta|B 21 LTM/.test(x.textContent)&&!x.closest('.hero')&&x.getBoundingClientRect().top>380);if(e)scrollTo(0,scrollY+e.getBoundingClientRect().top-14)})()");await pg.wait_for_timeout(700);await pg.evaluate("document.querySelectorAll('.isl').forEach(e=>e.style.display='none')")
            await pg.evaluate("[...document.querySelectorAll('body *')].filter(e=>getComputedStyle(e).position=='fixed'&&/acum/.test(e.textContent||'')&&!e.closest('nav')&&e.textContent.length<200).forEach(e=>e.remove())")
            # insula de sus rămâne doar unde nu acoperă conținut derulat sau o foaie deschisă
            await pg.evaluate("h=>{const e=document.getElementById('lti');if(e)e.style.display=h?'none':''}",n in("auto","ideas","solve","week","inbox"))
            await pg.screenshot(path=f"store/raw_{n}.png")
        await b.close()
    srv.terminate()
asyncio.run(go())
