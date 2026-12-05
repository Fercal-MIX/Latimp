import asyncio,json,datetime
from playwright.async_api import async_playwright
from web import *
# 1.31 securitate: textul venit din afară (copie încărcată, familie, voturi fără cont, sondaj) nu rulează niciodată ca cod
U="http://localhost:8798/"
def d(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
P=['<img src=x onerror=__x++>','"><img src=x onerror=__x++>',"'-(__x++)-'","</script><svg onload=__x++>","javascript:__x++","${__x++}","<a href=javascript:__x++>a</a>"]
def p(i): return P[i%len(P)]+" N"+str(i)
items=[]
for i,(g,t) in enumerate([("sub","sub"),("auto","rca"),("auto","itp"),("per","bday"),("per","doc"),("sub","sub"),("per","cur")]):
    items.append({"id":"x%d"%i,"g":g,"t":t,"n":p(i),"p":12+i,"c":"m","d":d(3+i*5),"rep":1 if g!="sub" else 0,"note":p(i+1),"who":p(i+2),"car":"c1" if g=="auto" else None,"sh":True,"cat":p(i+3),"sp":True})
ST={"onb":True,"ckv":1,"items":items,"cars":[{"id":"c1","n":p(9),"pl":p(10)}],
    "saved":[{"t":p(11),"d":p(12),"q":[p(13)]}],"nt":{"d":7,"h":"09:00","ask":"x"},
    "poll":{"c":"ABCDEFGH","o":[p(14),p(15)],"t":[p(16)],"at":1},"fam":{"code":"ABCDEFGHJK","who":p(17)}}
async def main():
    srv=serve(8798)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        c=await b.new_context(viewport={"width":390,"height":844});await fake_route(c,fonts=True,nav=True)
        await c.add_init_script("window.__x=0;window.alert=()=>{window.__x++};if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',%s)}"%json.dumps(json.dumps(ST)))
        pg=await c.new_page();errs=[];pg.on("pageerror",lambda e:errs.append(str(e)));await pg.goto(U);await pg.wait_for_timeout(3500)
        # ce vine de la alții: membrii familiei și voturile fără cont
        await pg.evaluate("""(P)=>{FAMV=[{u:'z',w:P[0],it:[{n:P[1],d:'2030-01-01',t:'rca',g:'auto',rep:0,a:0},{n:P[2],d:'2030-02-01',t:'bday',g:'per',rep:12,a:1}],gc:[{n:P[3],d:P[4]}]}];
          POLLV=[{o:0,t:0,n:P[0]},{o:1,t:null,n:P[1]},{o:0,t:0,n:P[2]}];render()}""",P)
        steps=["TAB='agenda';render()","CALV='month';render()","CALV='list';render()","FIL='auto';render()","FIL='all';render()",
               "tab('free')","FSEG='saved';render()","FSEG='gifts';render()","FSEG='ideas';render()","tab('more')",
               "mgGo('cont')","mgGo('afis')","mgGo('inv')","mgGo('sec')","mgGo('help')","notifGo()","VIEW='main';render()","abGo()","tab('agenda')"]
        for s in steps:
            try: await pg.evaluate(s)
            except Exception as e: errs.append(s+": "+str(e)[:80])
            await pg.wait_for_timeout(350)
        for it in items:
            await pg.evaluate("i=>{try{editItem(i)}catch(e){}}",it["id"]);await pg.wait_for_timeout(300)
            await pg.evaluate("()=>{try{closeSheet()}catch(e){}}");await pg.wait_for_timeout(150)
        for s in ["typeof famOpen=='function'&&famOpen()","typeof pollOpen=='function'&&pollOpen()","typeof carOpen=='function'&&carOpen('c1')","typeof nxGo=='function'&&nxGo()"]:
            try: await pg.evaluate(s)
            except Exception: pass
            await pg.wait_for_timeout(400);await pg.evaluate("()=>{try{closeSheet()}catch(e){}}")
        # încărcarea unei copii (fișier primit de la altcineva) trece prin același filtru
        bk={"app":"LaTimp","kind":"backup","v":1,"at":"2026-12-01","data":{"items":items+[{"id":"a');__x++;//","g":"sub","t":"sub","n":"x","d":d(2)}],"cars":ST["cars"],"saved":ST["saved"],"theme":"auto"}}
        await pg.evaluate("async(t)=>{await bkLoad(new File([t],'c.json'));bkApply()}",json.dumps(bk));await pg.wait_for_timeout(800)
        chk("a backup with a hostile id is filtered out",await pg.evaluate("!S.items.some(x=>/'/.test(x.id))"))
        for s in ["tab('agenda')","tab('free')","FSEG='saved';render()","tab('more')"]:
            await pg.evaluate(s);await pg.wait_for_timeout(300)
        # cauta in pagina orice nod <img>/<svg> injectat din text
        inj=await pg.evaluate("[...document.querySelectorAll('img[onerror],svg[onload],a[href^=\"javascript\"]')].length")
        x=await pg.evaluate("window.__x")
        chk("no text from outside runs as code (family, guest votes, poll, backup, every screen and sheet)",x==0 and inj==0,{"ran":x,"nodes":inj})
        await pg.evaluate("tab('agenda')");await pg.wait_for_timeout(400)
        chk("the hostile names are shown as plain text",await pg.evaluate("document.body.innerText.includes('<img src=x onerror=__x++>')"))
        # proba testului: același text pus direct în pagină chiar rulează (deci testul l-ar prinde)
        await pg.evaluate("(P)=>document.body.insertAdjacentHTML('beforeend','<div id=ctl>'+P[0]+'</div>')",P);await pg.wait_for_timeout(300)
        chk("control: the same payload injected raw is detected",await pg.evaluate("window.__x")>=1)
        chk("no page errors",not errs,errs[:5])
        # PIN: încercările greșite nu se mai șterg la repornire, iar pauza crește
        await pg.evaluate("async()=>{const s='0123456789abcdef0123456789abcdef';lockPut({s,h:await pinHash('2468',s),b:false,t:0});localStorage.removeItem('latimp.lkf');LKF={n:0,t:0,k:0};lockShow('lock')}");await pg.wait_for_timeout(300)
        for i in range(5):
            for dg in "1111": await pg.keyboard.press(dg)
            await pg.wait_for_timeout(700)
        w1=await pg.evaluate("LKF.t-Date.now()")
        await pg.reload();await pg.wait_for_timeout(3000)
        chk("PIN: after 5 wrong tries the wait survives a restart",await pg.evaluate("!!$('lk')&&LKF.t>Date.now()") and w1>20000,w1)
        await pg.evaluate("LKF.t=Date.now()-1;LKF.n=0;lkfSave()")
        for i in range(5):
            for dg in "1111": await pg.keyboard.press(dg)
            await pg.wait_for_timeout(700)
        w2=await pg.evaluate("LKF.t-Date.now()")
        chk("PIN: the second wait is longer (doubles)",w2>50000 and w2>w1+20000,[w1,w2])
        await pg.evaluate("LKF.t=Date.now()-1;LKF.n=0;lkfSave()")
        for dg in "2468": await pg.keyboard.press(dg)
        await pg.wait_for_timeout(1000)
        chk("PIN: the right PIN unlocks and clears the counter",await pg.evaluate("!$('lk')&&LKF.k==0&&JSON.parse(localStorage.getItem('latimp.lkf')).k==0"))
        await pg.evaluate("lockPut(null)")
        await b.close()
      # pagina și panoul: biblioteca Supabase doar cu amprenta ei; panoul are reguli CSP
      ih=open(SC+"web/index.html").read();ah=open(SC+"web/admin.html").read();sw=open(SC+"web/sw.js").read()
      sri='integrity="sha384-0w2KAL2YHP6wKOkUDzkCDGgVvfmHnj02DHeQ6XcHOgTfFsGyonKOpShMH1x6nk9o" crossorigin="anonymous"'
      chk("supabase-js is loaded with its integrity hash (app and admin)",ih.count(sri)==1 and ah.count(sri)==1)
      chk("admin page has a Content-Security-Policy",'http-equiv="Content-Security-Policy"' in ah and "object-src 'none'" in ah and "base-uri 'none'" in ah)
      chk("service worker never keeps an opaque copy of the library",'res.type!="opaque"' in sw and "latimp-lib" in sw)
    finally: srv.terminate()
    done()
asyncio.run(main())
