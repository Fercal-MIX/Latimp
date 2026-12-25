# Capturile de referință pentru 3c (PIN uitat, ștergerea datelor, amprenta sau fața): site-ul real, 390x844. PIN-ul probei e 1234.
# Rulare: ca ref3c_pin.py (PYTHONPATH=<src/tests> python3 ref3c_reset.py <dosar-cu-web-și-fake_sb.js>).
import asyncio,json,os,sys,datetime,hashlib
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
PORT=8797;OUT=os.path.dirname(os.path.abspath(__file__))
SALT="0123456789abcdef0123456789abcdef"
LOCK={"s":SALT,"h":hashlib.pbkdf2_hmac("sha256",b"1234",SALT.encode(),150000).hex(),"b":False,"t":0}
D=(datetime.date.today()+datetime.timedelta(days=1)).isoformat()
ACCT={"p":"email","e":"ana.pop@exemplu.ro","n":"","at":1,"v":True}
async def forgot(p): await p.click(".lkf")
async def sure(p): await forgot(p);await p.click("#lkw")
async def code(p): await forgot(p);await p.click("#lk_s");await p.wait_for_selector("#lk_c")
async def bad(p): await code(p);await p.fill("#lk_c","999999");await p.click("#lk_v")
async def cool(p): await code(p);await p.click("#lkr .btn.alt")
# senzorul nu există în browserul probei: doar butonul și rândul lui
async def key(p): await p.evaluate("BIOAV=false;(()=>{const o=lockGet();o.b=true;lockPut(o)})();lockDraw()")
async def refused(p): await key(p);await p.evaluate("lockDraw('Nu am putut verifica. Scrie PIN-ul.')")
async def row(p):
    for k in "1234": await p.keyboard.press(k)
    await p.wait_for_timeout(700)
    await p.evaluate("BIOAV=true;(()=>{const o=lockGet();o.b=true;lockPut(o)})();TAB='more';mgGo('set')");await p.wait_for_timeout(700)
    await p.evaluate("(()=>{const e=[...document.querySelectorAll('.gt')].find(x=>x.textContent.trim()=='Securitate');scrollTo(0,e.getBoundingClientRect().top+scrollY-70)})()")
SHOTS=[("130-forgot-account",forgot,{"acct":1}),("131-code",code,{"acct":1}),("132-code-bad",bad,{"acct":1}),("133-cooldown",cool,{"acct":1}),
 ("134-forgot-no-account",forgot,{}),("135-wipe-sure",sure,{}),("136-pad-with-sensor",key,{}),("137-sensor-refused",refused,{}),("138-sensor-row-on",row,{}),
 ("139-code-night",code,{"acct":1,"theme":"dark"}),("140-wipe-night",sure,{"theme":"dark"}),("141-forgot-en",forgot,{"acct":1,"lang":"en"})]
async def main():
    srv=serve(PORT)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for name,f,kw in SHOTS:
            theme=kw.get("theme","light")
            c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2,color_scheme=theme);await fake_route(c,fonts=True,nav=True)
            ls={"fake.cfg":json.dumps({"mon":{"free":True}}),"latimp.lock":json.dumps(LOCK),"buzunar.v2":json.dumps({"onb":True,"ckv":1,"acct":ACCT if kw.get("acct") else None,"items":[{"id":"p11","g":"per","t":"prog","n":"Dentist","d":D}],"theme":theme,"at":5,"lang":kw.get("lang","ro"),"nt":{"d":7,"h":"09:00","ask":"x"}})}
            await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');Object.entries(%s).forEach(([k,v])=>localStorage.setItem(k,v))}"%json.dumps(ls))
            p=await c.new_page();await p.goto(f"http://localhost:{PORT}/");await p.evaluate("pushBanner=()=>{}");await p.wait_for_timeout(3000)
            try: await f(p);await p.wait_for_timeout(700);await p.screenshot(path=f"{OUT}/{name}.png")
            except Exception as e: print(name,e)
            await c.close()
    finally: srv.kill()
asyncio.run(main())
