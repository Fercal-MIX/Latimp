import asyncio,json,datetime
from playwright.async_api import async_playwright
from web import *
# 1.40: o redesenare în timpul animației de intrare nu mai stinge pagina (pornirea „sacadată”);
# cursul valutar actualizează prețurile fără animație.
U="http://localhost:8790/"
d=lambda n:(datetime.date.today()+datetime.timedelta(days=n)).isoformat()
ST={"onb":True,"at":5,"items":[
 {"id":"a","g":"sub","t":"sub","n":"Spotify","p":30,"c":"m","d":d(8),"cu":"EUR","pa":6},
 {"id":"b","g":"sub","t":"sub","n":"Claude","p":100,"c":"m","d":d(10)}],"cars":[],"saved":[],"theme":"dark"}
async def main():
    srv=serve(8790)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        c=await b.new_context(viewport={"width":390,"height":844},service_workers="block");await fake_route(c,fonts=True,nav=True)
        await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg',%s);localStorage.setItem('buzunar.v2',%s)}"%(json.dumps(json.dumps({"mon":{"free":True}})),json.dumps(json.dumps(ST))))
        p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)))
        await p.goto(U);await p.wait_for_timeout(4000)
        r=await p.evaluate('''()=>new Promise(res=>{const m=$("main"),o=()=>+getComputedStyle(m.children[1]).opacity;enter(0);const v=[];let t0=performance.now();
          (function f(){v.push([performance.now()-t0,o()]);if(performance.now()-t0<1300)requestAnimationFrame(f);else res(v)})();
          setTimeout(()=>render(),400);setTimeout(()=>render(),650)})''')
        after=[o for t,o in r if t>420]
        drop=max((a-b2) for (ta,a),(tb,b2) in zip(r,r[1:]) if ta>380)
        chk("re-render during the entrance keeps going (no fade back to transparent)",drop<0.05,"biggest drop %.2f"%drop)
        chk("content ends fully visible",r[-1][1]>0.99,r[-1])
        chk("still animates on a normal entrance",any(o<0.5 for t,o in r if t<150))
        # cursul valutar: prețul se schimbă, fără clasa .pop pe carduri
        await p.evaluate("FX={EUR:5.2,at:'2026-12-15'};fxApply()");await p.wait_for_timeout(50)
        chk("fx update changes the price",await p.evaluate("S.items.find(x=>x.id=='a').p")==31.2)
        chk("fx update doesn't animate the page",await p.evaluate("document.querySelectorAll('#main .pop').length")==0)
        chk("no page errors",not errs,errs)
        await b.close()
    finally: srv.kill()
    done()
asyncio.run(main())
