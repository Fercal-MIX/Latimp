import asyncio,json,datetime
from playwright.async_api import async_playwright
from web import *
# 1.39: Agenda mai aerisită: un singur card de alertă, „Adaugă” doar la agenda goală, „+” ascuns la derulare,
# o acțiune pe card + meniul „⋯”, tema cu comutatorul și „Revino la tema telefonului”, „Situația”, pictograma de mesaj.
U="http://localhost:8788/"
d=lambda n:(datetime.date.today()+datetime.timedelta(days=n)).isoformat()
ST={"onb":True,"at":5,"items":[
 {"id":"a","g":"sub","t":"sub","n":"Netflix","p":55,"c":"m","d":d(3)},
 {"id":"b","g":"auto","t":"rca","n":"RCA Dacia","p":1200,"d":d(9)},
 {"id":"c","g":"per","t":"zi","n":"Ziua Mariei","d":d(16)},
 {"id":"e","g":"fac","t":"fact","n":"Factura curent","p":230,"d":d(-2)}],"cars":[],"saved":[],"theme":"auto"}
async def mk(b,st):
    c=await b.new_context(viewport={"width":390,"height":844},service_workers="block");await fake_route(c,fonts=True,nav=True)
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg',%s);localStorage.setItem('buzunar.v2',%s)}"%(json.dumps(json.dumps({"mon":{"free":True}})),json.dumps(json.dumps(st))))
    p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)))
    await p.goto(U);await p.wait_for_timeout(2500);return c,p,errs
async def main():
    srv=serve(8788)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        c,p,e=await mk(b,ST)
        # un singur card de alertă
        chk("no separate green 'expired' card",await p.evaluate("![...document.querySelectorAll('#main .hero')].some(h=>/A expirat ceva/.test(h.textContent))"))
        # insula de sus ține alerta (cardul „Atenție” nu mai e în pagină)
        chk("no alert card in the page",await p.evaluate("!document.querySelector('#main .card.al')"))
        chk("island shows only a red '!' for what expired",await p.evaluate("LTI.mode=='alert'&&document.querySelector('#lti .lbang')&&!document.querySelector('#lti .lbang.y')&&document.getElementById('lin').textContent.trim()=='!'"))
        chk("island reads out what it means",await p.evaluate("$('lti').getAttribute('aria-label')")=="A expirat ceva. Atinge pentru detalii")
        chk("'Ce urmează' still shown",await p.evaluate("!!document.getElementById('nxc')"))
        await p.click("#lti");await p.wait_for_timeout(800)
        big=await p.evaluate("document.getElementById('lin').textContent")
        chk("tapping the island shows the dates and the reminder",("A expirat ceva" in big and "Factura curent" in big and "Netflix" in big and "Memento" in big),big)
        await p.click("#lti");await p.wait_for_timeout(700)
        chk("tapping again folds it",await p.evaluate("LTI.mode")=="alert")
        await p.evaluate("toast('Termen salvat')");await p.wait_for_timeout(600)
        chk("messages go into the island (and stay in #toast for screen readers)",await p.evaluate("LTI.mode=='msg'&&/Termen salvat/.test($('lin').textContent)&&$('toast').textContent=='Termen salvat'&&!!document.querySelector('#lin .lic.ok')"))
        chk("the face is happy for a success",await p.evaluate("document.querySelector('#lti .lface').dataset.m")=="ok")
        await p.evaluate("LTI.Q=[];ltiClose()");await p.wait_for_timeout(500)
        # „Adaugă” lat doar la agenda goală
        chk("no wide 'Adaugă' when the agenda has dates",await p.evaluate("![...document.querySelectorAll('#main .btn')].some(x=>x.textContent.trim()=='Adaugă')"))
        # o acțiune pe card + „⋯”
        vis=await p.evaluate("[...document.querySelectorAll('#c_c .acts > button:not(.mo)')].map(x=>x.textContent.trim())")
        chk("birthday card: one visible action",vis==["Gata"],vis)
        chk("subscription card keeps 'Detalii' visible",await p.evaluate("[...document.querySelectorAll('#c_a .acts > button:not(.mo)')].map(x=>x.textContent.trim())")==["Detalii"])
        await p.evaluate("document.getElementById('c_c').scrollIntoView({block:'center'})");await p.wait_for_timeout(300)
        await p.click("#c_c .mo");await p.wait_for_timeout(600)
        it=await p.evaluate("[...document.querySelectorAll('#cmenu button,#cmenu a')].map(x=>x.textContent.trim())")
        chk("'⋯' opens the other actions",it==["Idei de cadou","Fișa","Editează"],it)
        chk("'⋯' reports it is open",await p.evaluate("document.querySelector('#c_c .mo').getAttribute('aria-expanded')")=="true")
        await p.click("#cmenu button:text-is('Editează')");await p.wait_for_timeout(700)
        chk("a menu action works (edit sheet opens) and the menu closes",await p.evaluate("document.getElementById('cmenu').hidden") and "Ziua Mariei" in await p.evaluate("(document.getElementById('sheet')||{}).innerHTML||''"))
        await p.evaluate("closeSheet()");await p.wait_for_timeout(400)
        await p.click("#c_c .mo");await p.wait_for_timeout(500);await p.keyboard.press("Escape");await p.wait_for_timeout(400)
        chk("Escape closes the '⋯' menu",await p.evaluate("document.getElementById('cmenu').hidden"))
        # „+” la derulare
        await p.evaluate("scrollTo(0,0)");await p.wait_for_timeout(300);await p.mouse.wheel(0,600);await p.wait_for_timeout(600)
        chk("'+' slides away when scrolling down",await p.evaluate("$('afab').classList.contains('hid')"))
        await p.mouse.wheel(0,-200);await p.wait_for_timeout(600)
        chk("'+' comes back when scrolling up",not await p.evaluate("$('afab').classList.contains('hid')"))
        # pictograma „Din mesaj”
        chk("'Din mesaj' has its own icon",await p.evaluate("(()=>{const m=$('amenu'),a=m.querySelector('[data-k=fac] svg'),b=m.querySelector('[data-k=inbox] svg');return !!a&&!!b&&a.innerHTML!=b.innerHTML})()"))
        # tema
        await p.evaluate("tab('more')");await p.wait_for_timeout(600);await p.evaluate("mgGo('set')");await p.wait_for_timeout(800)
        chk("theme: switch kept, 'Follows the phone' line",await p.evaluate("!!document.querySelector('#thx .ltsw')&&$('thd').textContent=='Urmează telefonul'"))
        await p.click("#thx .ltsw");await p.wait_for_timeout(600)
        chk("after the switch: way back to the phone theme",await p.evaluate("S.theme!='auto'&&/Revino la tema telefonului/.test($('thd').textContent)"))
        await p.click("#thd button");await p.wait_for_timeout(400)
        chk("back to auto",await p.evaluate("S.theme=='auto'&&$('thd').textContent=='Urmează telefonul'"))
        # Timp liber: „Situația”
        await p.evaluate("tab('free')");await p.wait_for_timeout(900)
        chk("second chip row has the title 'Situația'",await p.evaluate("[...document.querySelectorAll('#main label')].some(l=>l.textContent.trim()=='Situația')"))
        chk("no horizontal overflow",not await p.evaluate("document.documentElement.scrollWidth>innerWidth"))
        chk("no page errors",not e,e)
        await c.close()
        # agenda goală: „Adaugă” lat apare
        c,p,e=await mk(b,{"onb":True,"at":5,"items":[],"cars":[],"saved":[]})
        chk("empty agenda shows the wide 'Adaugă'",await p.evaluate("[...document.querySelectorAll('#main .btn')].some(x=>x.textContent.trim()=='Adaugă')"))
        chk("no errors (empty)",not e,e)
        await c.close();await b.close()
    finally: srv.terminate()
    done()
asyncio.run(main())
