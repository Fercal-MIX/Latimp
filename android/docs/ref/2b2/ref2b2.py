import asyncio,json,os
from playwright.async_api import async_playwright
from web import *
from refshots import items
U="http://localhost:8799/";OUT="ref2b2";os.makedirs(OUT,exist_ok=True)
async def ctx(b):
    ST={"onb":True,"ckv":1,"items":items,"theme":"light","nt":{"d":7,"h":"09:00","ask":"x"}}
    c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2);await fake_route(c,fonts=True,nav=True)
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',%s)}"%json.dumps(json.dumps(ST)))
    p=await c.new_page();await p.goto(U);await p.wait_for_timeout(3500);return c,p
async def snap(p,n): await p.wait_for_timeout(900);await p.screenshot(path=f"{OUT}/{n}.png")
async def step(b,name,js):
    c,p=await ctx(b)
    try:
        await p.evaluate(js);await snap(p,name)
    except Exception as e: print(name,e)
    await c.close()
async def main():
    srv=serve(8799)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        await step(b,"40-solve-dentist","solve('a6')")
        await step(b,"41-snooze-netflix","snooze('a1')")
        await step(b,"42-details-netflix","openItem('a1')")
        await step(b,"43-renew-netflix","renew('a1')")
        await step(b,"44-renew-itp","renew('a3')")
        await step(b,"45-currency","editItem('a1');setTimeout(()=>{const s=document.getElementById('f_cu');if(s){s.value='EUR';s.dispatchEvent(new Event('change'))}},300)")
        await step(b,"46-trial","editItem('a1');setTimeout(()=>{const s=document.getElementById('f_trk');if(s){s.click()}},300)")
        await step(b,"47-auto-itp","editItem('a3')")
    finally: srv.kill()
asyncio.run(main())
