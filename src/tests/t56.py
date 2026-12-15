import asyncio,json
from playwright.async_api import async_playwright
from web import *
# 1.38: când serverul refuză salvarea agendei („prea multe cereri”), agenda rămâne pe telefon, aplicația reîncearcă singură
# cu pauze tot mai mari (1, 2, 4, cel mult 5 minute) și arată un mesaj scurt, cel mult o dată pe minut.
U="http://localhost:8787/"
UID="u-ana@test.ro"
ST={"onb":True,"at":1000,"items":[{"id":"a1","g":"per","t":"zi","n":"Ana","d":"2030-01-10"}],"cars":[],"saved":[],"credits":0,"used":0,"photos":0,"theme":"auto","acct":{"p":"email","e":"ana@test.ro","n":"","at":1,"v":True}}
SRV="JSON.parse(localStorage.getItem('fake.db'))['%s']"%UID
async def mk(b):
    c=await b.new_context(viewport={"width":390,"height":800},service_workers="block");await fake_route(c,fonts=True)
    init="if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('buzunar.v2',%s);localStorage.setItem('fake.cfg',%s);localStorage.setItem('latimp.auth',JSON.stringify({user:{id:'%s',email:'ana@test.ro'},access_token:'t'}));localStorage.setItem('fake.db',JSON.stringify({'%s':{state:%s,rev:5}}));localStorage.setItem('latimp.sbase:%s',JSON.stringify({rev:5,s:%s}))}"%(json.dumps(json.dumps(ST)),json.dumps(json.dumps({"mon":{"free":True}})),UID,UID,json.dumps(ST),UID,json.dumps(ST))
    # pauzele lungi (de la un minut în sus) se notează, ca testul să nu aștepte minute întregi
    init+=";window.__d=[];const _st=window.setTimeout;window.setTimeout=function(f,ms,...a){if(ms>=6e4)window.__d.push(ms);return _st(f,ms,...a)};"
    await c.add_init_script(init)
    p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)))
    await p.goto(U);await p.wait_for_timeout(2500)
    return c,p,errs
async def main():
    srv=serve(8787)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        c,p,e=await mk(b)
        await p.evaluate("window.__d=[];window.__busy=3;S.items.push({id:'x1',g:'per',t:'zi',n:'Xenia',d:'2030-02-01'});save()")
        await p.wait_for_timeout(2000)
        chk("server busy: the save is refused",await p.evaluate("window.__busyHits")==1)
        t=await p.inner_text("#toast")
        chk("friendly message shown","Sunt multe cereri acum. Salvăm automat peste un minut." in t,t)
        chk("the agenda stays on the phone",await p.evaluate("S.items.some(x=>x.n=='Xenia')") and await p.evaluate("JSON.parse(localStorage.getItem('buzunar.v2')).items.some(x=>x.n=='Xenia')"))
        chk("not on the server yet",not any(x["n"]=="Xenia" for x in (await p.evaluate(SRV))["state"]["items"]))
        chk("retry planned in 1 minute",await p.evaluate("window.__d")==[60000],await p.evaluate("window.__d"))
        # reîncercările (aici pornite direct, fără să așteptăm minutele)
        await p.evaluate("document.getElementById('toast').textContent='';sbPush()");await p.wait_for_timeout(2000)
        await p.evaluate("sbPush()");await p.wait_for_timeout(2000)
        chk("longer pauses after each refusal: 1, 2, 4 minutes",await p.evaluate("window.__d")==[60000,120000,240000],await p.evaluate("window.__d"))
        chk("message not repeated within the minute","Sunt multe cereri" not in await p.inner_text("#toast"))
        await p.evaluate("sbPush()");await p.wait_for_timeout(2000)
        chk("when the server accepts again, the agenda is saved",any(x["n"]=="Xenia" for x in (await p.evaluate(SRV))["state"]["items"]))
        chk("sync marked OK and the pauses reset",await p.evaluate("SY.ok===true&&sbPush.n===0"))
        await p.evaluate("sbPush.n=7;window.__busy=1;window.__d=[];S.at=Date.now();save()");await p.wait_for_timeout(2000)
        chk("after many refusals the pause stays at 5 minutes",await p.evaluate("window.__d")==[300000],await p.evaluate("window.__d"))
        await p.evaluate("S.lang='en';save();langApply()");await p.wait_for_timeout(1500)
        chk("English text exists",await p.evaluate("I18N.d['Sunt multe cereri acum. Salvăm automat peste un minut.']")=="Lots of requests right now. We'll save automatically in a minute.")
        chk("no page errors",not e,e)
        await c.close();await b.close()
    finally: srv.terminate()
    done()
asyncio.run(main())
