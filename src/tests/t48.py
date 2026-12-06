import asyncio,json,datetime
from playwright.async_api import async_playwright
from web import *
# 1.29: bara de jos cu meniuri care urcă, paginile simplificate, Mai mult pe grupuri, fundal neclar, particulele la ștergere, ecranul de pornire
U="http://localhost:8795/"
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
items=[{"id":"s1","g":"sub","t":"sub","n":"Netflix","p":59,"c":"m","d":d(4)},{"id":"f1","g":"fac","t":"cur","n":"PPC","p":214,"d":d(6),"rep":1},{"id":"a1","g":"auto","t":"rca","n":"B 1 ABC","d":d(30),"rep":12}]
ST={"onb":True,"ckv":1,"items":items,"nt":{"d":7,"h":"09:00","ask":"x"}}
FR="window.__f=[];(function f(t){__f.push(t);if(__f.length<60)requestAnimationFrame(f)})(performance.now())"
async def frames(p):
    fr=await p.evaluate("__f.slice(1).map((t,i)=>t-__f[i])");return sum(1 for x in fr if x>34)
async def main():
    srv=serve(8795)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for W in (320,390):
          c=await b.new_context(viewport={"width":W,"height":800});await fake_route(c,fonts=True,nav=True)
          await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',%s)}"%json.dumps(json.dumps(ST)))
          p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(U);await p.wait_for_timeout(3500)
          ta=await p.inner_text("#main");chk(f"{W}px: Agenda page: no row of category chips; Listă / Calendar and Filtre in its toolbar (1.32 layout)",await p.evaluate("!document.querySelector('#main .chips.f.sc')") and all(k in ta for k in ["Ce urmează","Listă","Calendar","Filtre"]),ta[:200])
          await p.evaluate(FR);await p.click("#t-agenda");await p.wait_for_timeout(700)
          chk(f"{W}px: tapping the active tab opens its menu, at 60 fps",await p.evaluate("!$('nmenu').hidden&&NAVM.open=='agenda'") and await frames(p)==0)
          box=await p.evaluate("(()=>{const r=$('nmenu').getBoundingClientRect();return [r.left,r.right,r.top]})()")
          chk(f"{W}px: menu stays inside the screen",box[0]>=0 and box[1]<=W and box[2]>=0,box)
          chk(f"{W}px: background blurred behind the menu",await p.evaluate("document.querySelector('.ascrim').classList.contains('on')&&getComputedStyle(document.querySelector('.ascrim')).visibility=='visible'&&/blur/.test(getComputedStyle(document.querySelector('body>.w')).filter)&&getComputedStyle(document.querySelector('.nav')).filter=='none'"))
          g=await p.evaluate("(()=>{const a=$('nmenu').getBoundingClientRect(),b=document.querySelector('.pn').getBoundingClientRect(),e=document.elementFromPoint(b.left+b.width/2,b.top+b.height/2);return {dl:Math.abs(a.left-b.left),dw:Math.abs(a.width-b.width),db:Math.abs(a.bottom-b.bottom),bar:!!(e&&e.closest('.pn')),mx:document.querySelector('.nav').classList.contains('mx')}})()")
          chk(f"{W}px: the menu grows out of the bar (same width and bottom, bar still on top inside it)",g["dl"]<1 and g["dw"]<1 and g["db"]<1 and g["bar"] and g["mx"],g)
          if W==320:
            await c.close();continue
          t=await p.inner_text("#nmenu")
          chk("Agenda menu: all filters, list/month, stats and tools",all(k in t for k in ["Toate","Abonamente","Facturi","Auto","Casă","Sănătate","Documente","Taxe","Personal","Listă","Calendar","Statistici pe categorii","Următoarele 12 luni"]),t.replace("\n"," ")[:400])
          await p.click("#nmenu .nc:has-text('Facturi')");await p.wait_for_timeout(800)
          chk("choosing Facturi filters the agenda and closes the menu",await p.evaluate("FIL=='fac'&&$('nmenu').hidden&&!!$('c_f1')&&!$('c_s1')"))
          await p.click("#t-agenda");await p.wait_for_timeout(600);await p.click("#nmenu .nc:has-text('Calendar')");await p.wait_for_timeout(800)
          chk("Calendar switches to the month view",await p.evaluate("CALV=='month'&&!!document.querySelector('#main .cal')"))
          await p.evaluate("CALV='list';FIL='all';render()")
          await p.click("#t-agenda");await p.wait_for_timeout(500);await p.keyboard.press("Escape");await p.wait_for_timeout(400)
          chk("Escape closes the menu",await p.evaluate("$('nmenu').hidden&&!NAVM.open"))
          chk("after closing, the bar gets its own background back",await p.evaluate("!document.querySelector('.nav').classList.contains('mx')"))
          await p.click("#t-agenda");await p.wait_for_timeout(120)
          mid=await p.evaluate("(()=>{const i=document.querySelector('#nmenu .nin');return {f:getComputedStyle(i).filter,c:getComputedStyle(i.parentNode).clipPath}})()")
          chk("opening: the content comes in from blurred and the surface is clipped from the bar's shape",mid["f"].startswith("blur(") and mid["f"]!="blur(0px)" and mid["c"].startswith("inset("),mid)
          await p.wait_for_timeout(600);await p.keyboard.press("Escape");await p.wait_for_timeout(500)
          await p.click("#t-agenda");await p.wait_for_timeout(500);await p.mouse.click(12,300);await p.wait_for_timeout(400)
          chk("tapping the blurred background closes it",await p.evaluate("$('nmenu').hidden"))
          # Timp liber
          await p.click("#t-free");await p.wait_for_timeout(700)
          tf=await p.inner_text("#main");chk("Timp liber page shows Idei, Lângă mine and Salvate (1.32 layout)",all(k in tf for k in ["Idei","Lângă mine","Salvate"]))
          await p.click("#t-free");await p.wait_for_timeout(600);await p.click("#nmenu .nr:has-text('Cadouri')");await p.wait_for_timeout(800)
          chk("Timp liber menu switches to Cadouri",await p.evaluate("FSEG=='gifts'"))
          # Mai mult
          await p.click("#t-more");await p.wait_for_timeout(700)
          tm=await p.inner_text("#main");chk("Mai mult shows the groups instead of the long list (1.32 layout)",all(k in tm for k in ["Banii mei","Familie","Cont și date","Setări","Ajutor"]) and "Blocare cu PIN" not in tm,tm[:200])
          await p.click(".mgr button:has-text('Setări')");await p.wait_for_timeout(700)
          t=await p.inner_text("#main")
          chk("Setări holds theme, language, text size and the PIN lock (1.32 layout)",all(k in t for k in ["Temă","Limba","Mărimea textului","Blocare cu PIN"]),t[:200])
          await p.click("#t-more");await p.wait_for_timeout(600);await p.click("#nmenu .nr:has-text('Ajutor')");await p.wait_for_timeout(700)
          t=await p.inner_text("#main");chk("help group from the bar menu: legal pages and data deletion",all(k in t for k in ["Termeni și condiții","Politica de confidențialitate","Ștergerea datelor"]))
          await p.click(".back");await p.wait_for_timeout(600)
          chk("back returns to the cards",await p.evaluate("VIEW=='main'&&!!document.querySelector('.mgr')"))
          # meniul + cu fundal neclar
          await p.click("#t-agenda");await p.wait_for_timeout(600);await p.click("#afab");await p.wait_for_timeout(500)
          chk("+ menu also blurs the background",await p.evaluate("document.querySelector('.ascrim').classList.contains('on')&&/blur/.test(getComputedStyle(document.querySelector('body>.w')).filter)"))
          await p.mouse.click(12,300);await p.wait_for_timeout(500)
          chk("closing + removes the blur",await p.evaluate("!document.querySelector('.ascrim').classList.contains('on')&&getComputedStyle(document.querySelector('body>.w')).filter=='none'"))
          # particule la ștergere
          await p.evaluate("editItem('s1');cur.del=1");await p.wait_for_timeout(400);await p.evaluate("delItem()");await p.wait_for_timeout(420)
          chk("deleting: the card turns into particles",await p.evaluate("[...document.body.children].some(e=>e.style&&e.style.zIndex=='64'&&e.children.length>=24)"))
          await p.wait_for_timeout(1500)
          chk("then it's gone, with Undo",not await p.evaluate("S.items.some(x=>x.id=='s1')") and await p.evaluate("!!$('utoast')"))
          chk("no page errors",not errs,errs);await c.close()
        # ecranul de pornire: colajul, plecarea spre inel, durata
        c=await b.new_context(viewport={"width":390,"height":844});await fake_route(c,fonts=True,nav=True)
        await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',%s)}"%json.dumps(json.dumps(ST)))
        p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(U,wait_until="commit")
        await p.wait_for_timeout(700)
        st=await p.evaluate("(()=>{const e=document.getElementById('spl');const it=[...e.querySelectorAll('.wni')];return {n:it.length,vis:it.filter(x=>+getComputedStyle(x).opacity>.9).length,anims:it.filter(x=>x.getAnimations().length).length}})()")
        chk("splash: 18 objects, each with its own animation",st["n"]==18 and st["anims"]==18,st)
        chk("splash: the objects are out around the logo",st["vis"]>=14,st)
        await p.wait_for_timeout(1500);chk("first launch: still showing after 2.2 s (longer, as asked)",await p.evaluate("!!document.getElementById('spl')"))
        await p.wait_for_timeout(1300);chk("then it leaves into the app",await p.evaluate("!document.getElementById('spl')&&document.documentElement.dataset.rdy=='1'"))
        chk("no page errors (splash)",not errs,errs)
        await c.close()
        # telefoane cu WebView mai vechi (fără getAnimations): ecranul de pornire pleacă fără erori
        c=await b.new_context(viewport={"width":390,"height":844});await fake_route(c,fonts=True,nav=True)
        await c.add_init_script("delete Element.prototype.getAnimations;delete Document.prototype.getAnimations")
        p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(U);await p.wait_for_timeout(6000)
        chk("old WebView without getAnimations: splash leaves, no errors",await p.evaluate("!document.getElementById('spl')&&typeof Element.prototype.getAnimations=='undefined'") and not errs,errs)
        await c.close();await b.close()
    finally:
        srv.terminate()
    done()
asyncio.run(main())
