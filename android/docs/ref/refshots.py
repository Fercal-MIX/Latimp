import asyncio,json,datetime,sys
from playwright.async_api import async_playwright
from web import *
U="http://localhost:8797/"
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
items=[{"id":"a1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":d(5)},
 {"id":"a2","g":"sub","t":"sub","n":"Spotify","p":26,"c":"m","d":d(7)},
 {"id":"a3","g":"auto","t":"itp","n":"Dacia","d":d(29),"rep":24},
 {"id":"a4","g":"per","t":"zi","n":"Ana","d":d(11),"rep":12,"auto":True},
 {"id":"a5","g":"sub","t":"sub","n":"iCloud","p":120,"c":"y","d":d(-2)},
 {"id":"a6","g":"per","t":"prog","n":"Dentist","d":d(1)},
 {"id":"a7","g":"auto","t":"rca","n":"Dacia","d":d(60),"rep":12}]
async def shot(b,theme,out,w=390):
    ST={"onb":True,"ckv":1,"items":items,"theme":theme,"nt":{"d":7,"h":"09:00","ask":"x"}}
    c=await b.new_context(viewport={"width":w,"height":1800},device_scale_factor=2);await fake_route(c,fonts=True,nav=True)
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',%s)}"%json.dumps(json.dumps(ST)))
    p=await c.new_page();await p.goto(U);await p.wait_for_timeout(4500)
    await p.screenshot(path=out,full_page=True);await c.close()
async def main():
    srv=serve(8797)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        await shot(b,"light","ref-agenda-zi.png");await shot(b,"dark","ref-agenda-noapte.png")
    finally: srv.kill()
asyncio.run(main())
