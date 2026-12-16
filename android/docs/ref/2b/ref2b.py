import asyncio,json
from playwright.async_api import async_playwright
from web import *

from refshots import items
U="http://localhost:8798/"
OUT="ref2b"
import os; os.makedirs(OUT,exist_ok=True)
async def ctx(b):
    ST={"onb":True,"ckv":1,"items":items,"theme":"light","nt":{"d":7,"h":"09:00","ask":"x"}}
    c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2);await fake_route(c,fonts=True,nav=True)
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',%s)}"%json.dumps(json.dumps(ST)))
    p=await c.new_page();await p.goto(U);await p.wait_for_timeout(3500);return c,p
async def snap(p,n): await p.wait_for_timeout(900);await p.screenshot(path=f"{OUT}/{n}.png")
async def main():
    srv=serve(8798)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for k in ["sub","fac","auto","zi","alt"]:
            c,p=await ctx(b)
            await p.click("#afab");await snap(p,"00-plus-menu") if k=="sub" else None
            await p.click(f'#amenu button[data-k="{k}"]');await snap(p,f"10-add-{k}")
            await p.evaluate("document.querySelector('.sheet, .sh, [role=dialog]')?.scrollTo(0,9999)");await snap(p,f"11-add-{k}-bottom")
            await c.close()
        c,p=await ctx(b)
        # existing item: open via card tap on Netflix
        await p.get_by_text("Netflix").last.click();await snap(p,"20-edit-netflix")
        await p.keyboard.press("Escape");await p.wait_for_timeout(500)
        more=p.locator("[aria-label*='Mai multe'], .cmore, button:has-text('⋯')").first
        if await more.count(): await more.click();await snap(p,"30-card-more")
        await c.close()
        b2=b
    finally: srv.kill()
asyncio.run(main())
