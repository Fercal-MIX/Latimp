# Capturile de referință pentru 5b, vremea (q8f): site-ul real, 390x844, gratuit, cu locația și serverul simulate; zilele prognozei sunt cele ale rulării.
# Rulare: PYTHONPATH=<src/tests> python3 ref5b.py <dosar-cu-web-și-fake_sb.js> [captură…], ca ../5a/ref5a.py.
import asyncio,json,os,sys
import web
from playwright.async_api import async_playwright
web.SC=os.path.abspath(sys.argv[1]).rstrip("/")+"/"; web.FAKE=open(web.SC+"fake_sb.js").read()
from web import serve,fake_route
PORT=int(os.environ.get("PORT","8861"));OUT=os.path.dirname(os.path.abspath(__file__))
RPC="""window.__how=%s;window.__rpc=(()=>{const f=n=>{const d=new Date();d.setDate(d.getDate()+n);return d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0')};
const ok=()=>({status:'ok',data:{now:{tp:3,sy:'rain'},days:[0,1,2,3].map(n=>({d:f(n),mn:1,mx:9,pr:4.2,wet:6,sy:'rain'}))}});
return{get_my_access:async()=>({pro:true,source:'free',free_mode:true}),am_i_admin:async()=>false,wx_start:async()=>({status:__how=='ok'?'ok':__how,...(__how=='ok'?ok():{})}),wx_poll:async()=>({status:__how})}})();"""
GO="document.querySelector('.wxc').parentNode.querySelector('.acts button').click()"
N={"theme":"dark"};E={"lang":"en"}
# nume, ce răspunde serverul, ce se apasă, starea
SHOTS=[("260-weather-offer","ok",[],{}),("261-weather-loading","wait",[GO],{}),("262-weather","ok",[GO],{}),("263-weather-error","fail",[GO],{}),("264-weather-own-choice","ok",[GO,"tg('wx','Senin')"],{}),
 ("265-weather-later","ok",["wxLater()"],{}),("266-weather-offer-night","ok",[],N),("267-weather-night","ok",[GO],N),("268-weather-offer-en","ok",[],E),("269-weather-en","ok",[GO],E)]
async def main():
    only=sys.argv[2:];srv=serve(PORT)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        for name,how,clicks,kw in [x for x in SHOTS if not only or x[0] in only]:
            theme=kw.get("theme","light")
            c=await b.new_context(viewport={"width":390,"height":844},device_scale_factor=2,color_scheme=theme,reduced_motion="reduce",service_workers="block",permissions=["geolocation"],geolocation={"latitude":44.4268,"longitude":26.1025})
            await c.route(lambda u:not u.startswith("http://localhost"),lambda r:r.abort());await fake_route(c,fonts=True,nav=True)
            st={"onb":True,"ckv":1,"items":[],"theme":theme,"at":5,"lang":"ro","nt":{"d":7,"h":"09:00","ask":"x"}};st.update(kw)
            ls={"fake.cfg":json.dumps({"mon":{"free":True},"flags":{"fcm":True,"gifts":False}}),"buzunar.v2":json.dumps(st)}
            await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');Object.entries(%s).forEach(([k,v])=>localStorage.setItem(k,v))}"%json.dumps(ls))
            await c.add_init_script(RPC%json.dumps(how))
            p=await c.new_page();await p.goto(f"http://localhost:{PORT}/");await p.evaluate("pushBanner=()=>{}");await p.wait_for_timeout(2500)
            await p.evaluate("tab('free')");await p.wait_for_timeout(700)
            for k in clicks: await p.evaluate(k);await p.wait_for_timeout(1200)
            await p.evaluate("document.activeElement.blur()");await p.screenshot(path=f"{OUT}/{name}.png");await c.close()
    finally: srv.kill()
asyncio.run(main())
