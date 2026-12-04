import asyncio,json,re
from playwright.async_api import async_playwright
from web import *
# 1.26: conformitate — texte legale noi, anunțul despre stocare, vârsta de 16 ani, acordul AI trimis la server, dezabonarea
U="http://localhost:8787/"
def txt(f): return re.sub(r"\s+"," ",re.sub(r"<[^>]+>"," ",open(SC+"web/"+f,encoding="utf-8").read()))
r,re_,c,ce,d,de,pr=txt("rambursare.html"),txt("refunds.html"),txt("cookie.html"),txt("cookies.html"),txt("stergerea-datelor.html"),txt("data-deletion.html"),txt("prezentare.html")
chk("refund RO: 14 days, sparks, stores, no fee","retragere" in r and "14 zile" in r and "Scânteile" in r and "App Store" in r and "fără nicio taxă" in r)
chk("refund EN mirrors RO","14 days" in re_ and "Sparks" in re_ and "App Store" in re_)
chk("cookie RO: no cookies, storage list, optional statistics","nu folosește cookie-uri" in c and "Sesiunea de conectare" in c and "Statisticile de utilizare" in c)
chk("cookie EN mirrors RO","uses no cookies" in ce and "Usage statistics" in ce)
chk("data deletion RO: in app and by email, 30 days","Șterge contul" in d and "30 de zile" in d and "Dezabonează-te" in d)
chk("data deletion EN","Delete account" in de and "30 days" in de)
for f in ("rambursare.html","cookie.html","stergerea-datelor.html","termeni.html"):
    t=txt(f);chk(f+": operator and contact in the footer","Fercal Marius" in t and "@" in t and "{op}" not in t and "{id}" not in t)
chk("legal pages link to each other",'href="rambursare.html"' in open(SC+"web/termeni.html").read() and 'href="cookie.html"' in open(SC+"web/confidentialitate.html").read())
pv,tm=txt("confidentialitate.html"),txt("termeni.html")
chk("privacy: emails section, unsubscribe link, retention 90 days","Dezabonează-te" in pv and "90 de zile" in pv and "Decizii automate" in pv)
chk("privacy: children 16+ with confirmation","confirmi că ai cel puțin 16 ani" in pv)
chk("terms: minimum age, final price, licences","Vârsta minimă" in tm and "prețul final" in tm and "SIL Open Font License" in tm and "imagini de stoc" in tm)
chk("landing: no false 'no ads' claim","Fără reclame" not in pr and "sponsorizate" in pr)
chk("landing: no 'any phone' claim","orice telefon" not in pr and "Fără să ratezi" not in pr)
chk("landing: business details and all legal links","Fercal Marius" in pr and "{{" not in pr and all(x in open(SC+"web/prezentare.html").read() for x in ('rambursare.html','cookie.html','stergerea-datelor.html')))
chk("landing: both logos have alt text",'alt=""' not in open(SC+"web/prezentare.html").read())
u=open(SC+"web/dezabonare.html").read()
chk("unsubscribe page: POST on button only, no change on open","addEventListener(\"click\"" in u and "functions/v1/unsubscribe" in u and 'name="robots" content="noindex"' in u)
ST={"onb":True,"at":5,"items":[],"cars":[],"saved":[],"credits":0,"used":0,"photos":0,"theme":"auto","stats":False,"nt":{"d":7,"h":"09:00","mail":True,"push":False}}
async def mk(b,st,lang="ro",auth=False,extra=""):
    c=await b.new_context(viewport={"width":390,"height":844},service_workers="block");await fake_route(c,fonts=True,ck=True)
    s=dict(st);s["lang"]=lang
    init="if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg',%s);localStorage.setItem('buzunar.v2',%s);"%(json.dumps(json.dumps({"mon":{"free":True}})),json.dumps(json.dumps(s)))
    if auth: init+="localStorage.setItem('latimp.auth',JSON.stringify({user:{id:'u-1',email:'ana@test.ro'},access_token:'t'}));"
    init+=extra+"}"
    await c.add_init_script(init)
    p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)))
    await p.goto(U);await p.wait_for_timeout(2200)
    return c,p,errs
async def main():
    srv=serve(8787)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        # anunțul pentru cei care au pornit aplicația înainte de 1.26
        c,p,e=await mk(b,ST)
        bn=await p.query_selector("#ckb")
        chk("storage notice shown once to existing users",bn is not None)
        btn=await p.evaluate("[...document.querySelectorAll('#ckb button.btn')].map(b=>[b.innerText,b.className])")
        chk("both choices equal weight (same style)",len(btn)==2 and btn[0][1]==btn[1][1],btn)
        chk("notice does not cover the bottom navigation",await p.evaluate("(()=>{const a=document.getElementById('ckb').getBoundingClientRect(),n=document.querySelector('.nav button').getBoundingClientRect();return a.bottom<=n.top})()"))
        await p.click("#ckb button:text-is('Detalii')");await p.wait_for_timeout(400)
        chk("details open the cookie policy","nu folosește cookie-uri" in await p.inner_text("#sheet") and not await p.query_selector("#ckb"))
        await p.evaluate("closeSheet()");await p.wait_for_timeout(300)
        chk("notice comes back after closing the details",await p.query_selector("#ckb") is not None)
        await p.click("#ckb button:text-is('Doar necesare')");await p.wait_for_timeout(300)
        chk("'necessary only': choice saved, statistics off, notice gone",await p.evaluate("!!S.ckv&&!S.stats") and not await p.query_selector("#ckb"))
        await p.reload();await p.wait_for_timeout(1500)
        chk("notice not shown again",not await p.query_selector("#ckb"))
        # Mai mult: legăturile noi
        await p.evaluate("tab('more')");await p.wait_for_timeout(300)
        m=await p.inner_text("#main")
        chk("More lists refund, cookie and data deletion pages","Politica de rambursare" in m and "Politica privind cookie-urile" in m and "Ștergerea datelor" in m)
        await p.evaluate("legal('refund')");await p.wait_for_timeout(300)
        chk("refund policy opens in the app","Politica de rambursare" in await p.inner_text("#sheet"))
        await p.evaluate("closeSheet()")
        # textul corectat despre sincronizare
        chk("sync note no longer claims 'last change wins'","rămâne ultima modificare" not in await p.evaluate("document.documentElement.innerHTML"))
        chk("no page errors (notice)",not e,e)
        await c.close()
        # utilizator nou: alegerea din primii pași ține loc de anunț
        c,p,e=await mk(b,{"onb":False,"items":[],"cars":[],"saved":[]})
        await p.evaluate("onboard()");await p.wait_for_timeout(400)
        await p.evaluate("obSkip()");await p.wait_for_timeout(500)
        chk("new user: onboarding choice counts, no second notice",await p.evaluate("!!S.ckv") and not await p.query_selector("#ckb"))
        await c.close()
        # contul cere confirmarea vârstei
        c,p,e=await mk(b,dict(ST,ckv=1),extra="localStorage.setItem('fake.cfg',JSON.stringify({mon:{free:false,control:true},prices:{currency:'RON',month:'9,99',year:'79,99'}}));")
        # prețuri: final, reînnoire automată
        await p.evaluate("PLAN='y';openPlan('agenda')");await p.wait_for_timeout(300)
        t=await p.inner_text("#sheet")
        chk("Control: final price and automatic renewal stated","prețul final" in t and "se reînnoiește automat" in t,t[-500:])
        chk("Control: yearly price uses the same number format",not re.search(r"\d\.\d\d lei",t),t[:900])
        await p.evaluate("closeSheet()")
        await p.evaluate("acctOpen()");await p.wait_for_timeout(400)
        await p.fill("#ac_e","ana@test.ro");await p.click("#ac_go");await p.wait_for_timeout(500)
        t=await p.inner_text("#sheet")
        chk("account: without the 16+ box, no email is sent","cel puțin 16 ani" in t and await p.evaluate("__sb.sent.length")==0,t[:400])
        await p.check("#ac_age");await p.click("#ac_go");await p.wait_for_timeout(600)
        chk("account: with the box, email sent and confirmation date kept",await p.evaluate("__sb.sent.length")==1 and await p.evaluate("S.age16>0"))
        chk("no page errors (age)",not e,e)
        await c.close()
        # English
        c,p,e=await mk(b,ST,lang="en")
        t=await p.inner_text("#ckb")
        chk("English notice","uses no cookies" in t and "Necessary only" in t and "Allow statistics" in t,t)
        await p.click("#ckb button:text-is('Allow statistics')");await p.wait_for_timeout(300)
        chk("'allow': statistics on",await p.evaluate("S.stats===true&&!!S.ckv"))
        await p.evaluate("acctOpen()");await p.wait_for_timeout(400)
        chk("English age box","I am at least 16" in await p.inner_text("#sheet"))
        sw=await p.evaluate("document.documentElement.scrollWidth")
        chk("no horizontal overflow",sw<=390,sw)
        await c.close()
        # dezabonat din e-mail: aplicația oprește comutatorul; pornit din nou, nota de pe server dispare
        c,p,e=await mk(b,dict(ST,ckv=1,acct={"p":"email","e":"ana@test.ro","n":"","at":1,"v":True}),auth=True,extra="localStorage.setItem('fake.mo',JSON.stringify([{at:'2026-12-01'}]));")
        await p.evaluate("mailOptChk()");await p.wait_for_timeout(500)
        chk("unsubscribed by email: switch turned off in the app",await p.evaluate("S.nt.mail===false"))
        await p.evaluate("mailTog()");await p.wait_for_timeout(500)
        chk("turned back on: server note removed",await p.evaluate("S.nt.mail===true&&__sb.moDel>=1"))
        # acordul AI pleacă la server
        await p.evaluate("window.__fn={ai:async(b)=>{window.__aib=b;return {text:'[]'}}};S.aiq=12345;aiWeb('idei').catch(()=>{})");await p.wait_for_timeout(500)
        chk("AI request carries the consent date",await p.evaluate("window.__aib&&window.__aib.ca")==12345)
        chk("no page errors (mail, AI)",not e,e)
        await c.close()
        await b.close()
    finally:
        srv.terminate()
    done()
asyncio.run(main())
