# Capturile de referință pentru 3c (blocarea cu PIN): site-ul real, 390x844. PIN-ul probei e 1234.
# Rulare: PYTHONPATH=<src/tests> python3 ref3c_pin.py <dosar-cu-web-și-fake_sb.js> (web/ vine din `src/build_web.sh`; fake_sb.js din src/tests).
import asyncio,json,os,sys,datetime,hashlib
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
PORT=8797;OUT=os.path.dirname(os.path.abspath(__file__))
SALT="0123456789abcdef0123456789abcdef"
LOCK={"s":SALT,"h":hashlib.pbkdf2_hmac("sha256",b"1234",SALT.encode(),150000).hex(),"b":False,"t":0}
D=(datetime.date.today()+datetime.timedelta(days=1)).isoformat()
async def keys(p,s):
    for k in s: await p.keyboard.press(k)
    await p.wait_for_timeout(700)
async def none(p): pass
async def two(p): await keys(p,"12")
async def wrong(p): await keys(p,"9999")
async def wait(p):
    for _ in range(5): await keys(p,"9999")
def setup(s):
    async def f(p): await p.evaluate("lockShow('set1')");await keys(p,s)
    return f
async def off(p): await keys(p,"1234");await p.evaluate("lockShow('off')")
def rows(pin):
    async def f(p):
        if pin: await keys(p,"1234")
        await p.evaluate("TAB='more';mgGo('set')");await p.wait_for_timeout(700)
        await p.evaluate("(()=>{const e=[...document.querySelectorAll('.gt')].find(x=>x.textContent.trim()=='Securitate');scrollTo(0,e.getBoundingClientRect().top+scrollY-70)})()")
    return f
SHOTS=[("110-locked",none,{}),("111-two-digits",two,{}),("112-wrong",wrong,{}),("113-wait",wait,{}),("114-choose",setup(""),{"pin":0}),("115-again",setup("1234"),{"pin":0}),("116-mismatch",setup("12349999"),{"pin":0}),
 ("117-turn-off",off,{}),("118-rows-off",rows(0),{"pin":0}),("119-rows-on",rows(1),{}),("120-locked-night",two,{"theme":"dark"}),("121-rows-night",rows(1),{"theme":"dark"}),("122-wait-en",wait,{"lang":"en"})]
async def main():
    srv=serve(PORT)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for name,f,kw in SHOTS:
            theme=kw.get("theme","light")
            c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2,color_scheme=theme);await fake_route(c,fonts=True,nav=True)
            ls={"fake.cfg":json.dumps({"mon":{"free":True}}),"buzunar.v2":json.dumps({"onb":True,"ckv":1,"items":[{"id":"p11","g":"per","t":"prog","n":"Dentist","d":D}],"theme":theme,"at":5,"lang":kw.get("lang","ro"),"nt":{"d":7,"h":"09:00","ask":"x"}})}
            if kw.get("pin",1): ls["latimp.lock"]=json.dumps(LOCK)
            await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');Object.entries(%s).forEach(([k,v])=>localStorage.setItem(k,v))}"%json.dumps(ls))
            p=await c.new_page();await p.goto(f"http://localhost:{PORT}/");await p.evaluate("pushBanner=()=>{}");await p.wait_for_timeout(3000)
            try: await f(p);await p.wait_for_timeout(700);await p.screenshot(path=f"{OUT}/{name}.png")
            except Exception as e: print(name,e)
            await c.close()
    finally: srv.kill()
asyncio.run(main())
