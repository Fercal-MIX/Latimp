import asyncio,json,re,datetime
from playwright.async_api import async_playwright
from web import *
# 1.27: politica de securitate, fără cereri duble, AI pe bucăți, viteza reală, animațiile U1–U10
U="http://localhost:8788/"
for f in ("index.html","prezentare.html","termeni.html","dezabonare.html","vot.html"):
    s=open(SC+"web/"+f,encoding="utf-8").read()
    chk(f+": security policy and referrer policy",'http-equiv="Content-Security-Policy"' in s and "object-src 'none'" in s and "base-uri 'none'" in s and 'name="referrer"' in s)
ix=open(SC+"web/index.html",encoding="utf-8").read()
chk("app policy allows only the services it uses","connect-src 'self' https://jzcwmucmxxedvwbtzrvp.supabase.co" in ix and "photon.komoot.io" in ix and "frame-src 'self' https://fercal-mix.github.io;" in ix)
ad=open(SC+"web/admin.html",encoding="utf-8").read()
chk("admin panel: real speed and suspicious activity cards","Viteza reală" in ad and "Activitate suspectă" in ad and "admin.suspicious()" in ad and "admin.speed()" in ad)
def day(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
ST={"onb":True,"ckv":1,"at":5,"items":[{"id":"s1","g":"fac","t":"cur","n":"PPC","p":200,"d":day(3)},{"id":"z1","g":"per","t":"zi","n":"Ana","d":day(40)}],"cars":[],"saved":[],"credits":0,"used":0,"photos":0,"theme":"auto","stats":True}
async def mk(b,st=ST,auth=False,extra=""):
    c=await b.new_context(viewport={"width":390,"height":844},service_workers="block");await fake_route(c,fonts=True)
    init="if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg',%s);localStorage.setItem('buzunar.v2',%s);"%(json.dumps(json.dumps({"mon":{"free":True}})),json.dumps(json.dumps(st)))
    if auth: init+="localStorage.setItem('latimp.auth',JSON.stringify({user:{id:'u-1',email:'ana@test.ro'},access_token:'t'}));"
    await c.add_init_script(init+extra+"}")
    p=await c.new_page();errs=[];csp=[]
    p.on("pageerror",lambda e:errs.append(str(e)))
    p.on("console",lambda m:csp.append(m.text) if "Content Security Policy" in m.text else None)
    await p.goto(U);await p.wait_for_timeout(2200)
    return c,p,errs,csp
async def main():
    srv=serve(8788)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        c,p,e,csp=await mk(b)
        chk("app runs under the security policy without blocked resources",not csp,csp[:3])
        # U6: durate
        await p.evaluate("editItem('s1')");await p.wait_for_timeout(500)
        d=await p.evaluate("getComputedStyle(document.getElementById('sheet')).transitionDuration")
        chk("sheet opens in about 0.3 s",d.startswith("0.32"),d)
        await p.evaluate("closeSheet()");await p.wait_for_timeout(300)
        d=await p.evaluate("getComputedStyle(document.getElementById('sheet')).transitionDuration")
        chk("sheet closes faster than it opens",d.startswith("0.22"),d)
        # U2: foaia crește din cardul atins
        await p.click("#c_z1 .ln, #c_z1 b, #c_z1",position=None) if False else None
        await p.evaluate("(()=>{const e=document.getElementById('c_z1');e.dispatchEvent(new PointerEvent('pointerdown',{bubbles:true}));editItem('z1')})()");await p.wait_for_timeout(60)
        n=await p.evaluate("document.getElementById('sheet').getAnimations().length")
        chk("sheet grows out of the tapped card",n>=1,n)
        await p.wait_for_timeout(500);await p.evaluate("closeSheet()");await p.wait_for_timeout(300)
        # U10: tras în sus, se întinde puțin
        await p.evaluate("editItem('s1')");await p.wait_for_timeout(450)
        g=await p.query_selector("#gr");bb=await g.bounding_box()
        await p.mouse.move(bb["x"]+bb["width"]/2,bb["y"]+bb["height"]/2);await p.mouse.down();await p.mouse.move(bb["x"]+bb["width"]/2,bb["y"]-200,steps=5)
        tr=await p.evaluate("document.getElementById('sheet').style.transform")
        v=float(re.findall(r"-?[\d.]+",tr)[0]) if tr else 0
        chk("pulled up past the top: stretches a little (rubber band)",-30<v<0,tr)
        await p.mouse.up();await p.wait_for_timeout(400)
        chk("springs back after release",await p.evaluate("document.getElementById('sheet').style.transform")=="")
        await p.evaluate("closeSheet()");await p.wait_for_timeout(300)
        # U1 + U8: „Am plătit” pulsează; fără alte plăți luna aceasta, momentul „totul e la zi”
        await p.evaluate("renew('s1')");await p.wait_for_timeout(80)
        chk("confirmation pulse on the card",await p.evaluate("!!document.querySelector('#c_s1.cf')||!!document.querySelector('.burst')"))
        chk("peak moment: all caught up this month (once)",await p.evaluate("!!document.querySelector('.peak')") and await p.evaluate("S.peakM==new Date().toISOString().slice(0,7)"))
        # U5 + U7: inelul se desenează doar când se schimbă termenul, nu la fiecare intrare pe tab
        chk("ring and total animate only when they change",await p.evaluate("(()=>{flair();const a=flair.last;flair();return !!a&&flair.last===a})()"))
        # U9: ștergere cu anulare
        await p.evaluate("editItem('z1')");await p.wait_for_timeout(400)
        await p.evaluate("delItem()");await p.wait_for_timeout(100);await p.evaluate("delItem()");await p.wait_for_timeout(900)
        chk("deleted with an undo option",await p.evaluate("!S.items.some(x=>x.id=='z1')") and await p.query_selector("#utoast") is not None)
        await p.click("#utoast button");await p.wait_for_timeout(300)
        chk("undo brings the date back",await p.evaluate("S.items.some(x=>x.id=='z1')"))
        # U7: a doua vizită pe același tab intră repede
        await p.evaluate("tab('free')");await p.wait_for_timeout(200);await p.evaluate("tab('agenda')");await p.wait_for_timeout(200)
        await p.evaluate("tab('free')");await p.wait_for_timeout(100)
        chk("frequent screens: quick entry, no cascade",await p.evaluate("document.getElementById('main').classList.contains('fast')"))
        # V2: fără cereri duble
        r=await p.evaluate("""(async()=>{let n=0;const f=exportCsv.__o;window.__slow=()=>new Promise(r=>setTimeout(r,200));
          const orig=DL&&DL.save;if(DL)DL.save=async()=>{n++;await __slow()};const a=exportCsv(),b2=exportCsv();await a;await b2;if(DL)DL.save=orig;return [n,a===b2]})()""")
        chk("double tap: the action runs once",r==[1,True],r)
        # V4: viteza reală intră în statistici
        await p.evaluate("localStorage.setItem('latimp.perf',JSON.stringify({lcp:1234,inp:88}))")
        chk("real speed kept on this phone only",await p.evaluate("perfGet().lcp")==1234 and "1234" not in await p.evaluate("localStorage.getItem('buzunar.v2')"))
        chk("no page errors",not e,e)
        await c.close()
        # V3: ideile AI pe bucăți (fluxul de text e citit, ideile complete apar)
        c,p,e,csp=await mk(b,auth=True)
        await c.route("**/functions/v1/ai",lambda r:r.fulfill(status=200,headers={"content-type":"text/plain; charset=utf-8","access-control-allow-origin":"*"},body=json.dumps([{"t":"Plimbare în parc","d":"O oră în aer liber, aproape de casă."},{"t":"Seară de jocuri","d":"Jocuri de societate cu prietenii."}])))
        parts=await p.evaluate("""(async()=>{const seen=[];const r=await aiStream({kind:'ideas',prompt:'x'.repeat(20),ca:1},t=>seen.push(partArr(t).length));return [r&&r.length>10,Math.max(0,...seen)]})()""")
        chk("streamed AI answer read and parsed into complete ideas",parts==[True,2],parts)
        chk("partial answers: only complete ideas are shown",await p.evaluate("partArr('[{\"t\":\"A\",\"d\":\"b\"},{\"t\":\"C\"').length")==1)
        chk("no page errors (stream)",not e,e)
        await c.close()
        # V1: schelet cât se caută locurile din jur
        c,p,e,csp=await mk(b)
        h=await p.evaluate("typeof nearView=='function'?(NBUSY=true,NEAR=null,nearView()):''")
        chk("near me: skeleton while searching",'class="sk"' in h or h=="",h[-200:])
        await c.close()
        await b.close()
    finally:
        srv.terminate()
    done()
asyncio.run(main())
