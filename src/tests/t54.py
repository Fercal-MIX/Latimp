import asyncio,json,os,mimetypes,re
from playwright.async_api import async_playwright
from web import *
# 1.36: CAPTCHA (Cloudflare Turnstile) la cererea codului pe e-mail. Aplicația e servită de la adresa reală a site-ului
# (rutată spre build-ul local), captcha.html e cea reală, doar scriptul Turnstile e simulat.
BASE="https://fercal-mix.github.io/Latimp/"
W=SC+"web/"
TS="""window.turnstile={render:function(el,o){window.__tsOpts=o;var m=(location.search.match(/[?&]k=([^&]+)/)||[])[1]||'';
 setTimeout(function(){if(m.indexOf('FAIL')>=0||m.indexOf('RETRY')>=0)o['error-callback']('600010');else o.callback('tok_'+m+'_ok_1234567890')},150);
 if(m.indexOf('FAIL')>=0)setTimeout(function(){o['error-callback']('600010')},400);  // Turnstile reîncearcă singur și pică din nou
 if(m.indexOf('RETRY')>=0)setTimeout(function(){o.callback('tok_'+m+'_ok_1234567890')},400);return 'w1'}};
setTimeout(function(){window.ltReady&&window.ltReady()},20);"""
async def site(r):
    u=r.request.url.split("?")[0]; f=W+(u[len(BASE):] or "index.html")
    if "/vendor/supabase-" in u: return await r.fallback()  # 1.41: biblioteca de pe site rămâne cea simulată (fake_route)
    if not os.path.isfile(f): return await r.fulfill(status=404,body="nu")
    body=open(f,"rb").read()
    if f.endswith(".html"): body=re.sub(rb'\s(integrity|crossorigin)="[^"]*"',b"",body)  # ca strip_sri: biblioteca simulată nu are amprenta reală
    await r.fulfill(status=200,content_type=mimetypes.guess_type(f)[0] or "text/html",body=body)
async def ctx(b,cfg,st=None):
    c=await b.new_context(viewport={"width":390,"height":800},service_workers="block");await fake_route(c,fonts=True)
    await c.route(BASE+"**",site)
    await c.route("https://challenges.cloudflare.com/**",lambda r:r.fulfill(status=200,content_type="application/javascript",body=TS))
    st=st or {"onb":True,"at":5,"items":[],"cars":[],"saved":[]}
    await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg',%s);localStorage.setItem('buzunar.v2',%s)}"%(json.dumps(json.dumps(cfg)),json.dumps(json.dumps(st))))
    p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(BASE+"index.html");await p.wait_for_timeout(2200)
    return c,p,errs
async def send(p,email):
    await p.evaluate("acctOpen()");await p.wait_for_timeout(500)
    await p.fill("#ac_e",email)
    if await p.query_selector("#ac_age"): await p.check("#ac_age")
    await p.click("#ac_go")
async def main():
    async with async_playwright() as pw:
        b=await pw.chromium.launch()
        # A. fără cheie în panou: nicio verificare, totul ca înainte
        c,p,e=await ctx(b,{"mon":{"free":True}})
        await send(p,"ana@test.ro");await p.wait_for_timeout(900)
        chk("no site key: code sent without CAPTCHA (as before)",await p.evaluate("__sb.sent.includes('ana@test.ro')&&!__sb.cap&&!document.getElementById('capbox')"))
        chk("no page errors (A)",not e,e);await c.close()
        # B. cu cheie: verificare invizibilă, apoi codul pleacă împreună cu dovada
        c,p,e=await ctx(b,{"mon":{"free":True},"captcha":{"site":"0x4AAAATESTKEY"}})
        await p.evaluate("window.__tsSeen=null;setInterval(()=>{try{const o=document.querySelector('#capbox iframe').contentWindow.__tsOpts;if(o)__tsSeen={a:o.appearance,l:o.language}}catch(e){}},10)")
        await send(p,"ana@test.ro");await p.wait_for_timeout(120)
        chk("with key: the anti-robot check appears while it works",await p.evaluate("!!document.querySelector('#capbox iframe')"))
        src=await p.evaluate("document.querySelector('#capbox iframe').src")
        chk("it loads the page from the site, with the key and the app's own address",src.startswith(BASE+"captcha.html?k=0x4AAAATESTKEY&o=https%3A%2F%2Ffercal-mix.github.io"),src)
        await p.wait_for_timeout(1500)
        chk("the code is sent together with the CAPTCHA token",await p.evaluate("__sb.sent.includes('ana@test.ro')&&__sb.cap==='tok_0x4AAAATESTKEY_ok_1234567890'"),await p.evaluate("__sb.cap"))
        chk("Turnstile asks for a click only if needed (interaction-only), in the app's language",await p.evaluate("JSON.stringify(__tsSeen)")=='{"a":"interaction-only","l":"ro"}')
        chk("the check disappears afterwards and the code screen opens",await p.evaluate("!document.getElementById('capbox')&&!!document.getElementById('ac_c')"))
        chk("no page errors (B)",not e,e);await c.close()
        # C. verificarea eșuează în aplicație: codul se cere totuși, fără dovadă (serverul decide)
        c,p,e=await ctx(b,{"mon":{"free":True},"captcha":{"site":"0x4AAAAFAILKEY"}})
        await send(p,"ana@test.ro");await p.wait_for_timeout(1500)
        t=await p.inner_text("#sheet")
        chk("CAPTCHA failed in the app: code still requested, without a token",await p.evaluate("__sb.sent.includes('ana@test.ro')&&!__sb.cap&&!document.getElementById('capbox')"),t[-200:])
        chk("the code screen opens",await p.evaluate("!!document.getElementById('ac_c')"))
        chk("the Cloudflare error code reaches the Errors tab",await p.evaluate("(JSON.parse(localStorage.getItem('fake.err')||'[]')).some(r=>r.message=='captcha 600010'&&/Mozilla/.test(r.stack))"),await p.evaluate("localStorage.getItem('fake.err')"))
        await c.close()
        # C2. prima încercare pică, reîncercarea lui Cloudflare reușește: dovada se trimite
        c,p,e=await ctx(b,{"mon":{"free":True},"captcha":{"site":"0x4AAAARETRYKEY"}})
        await send(p,"ana@test.ro");await p.wait_for_timeout(1500)
        chk("one Cloudflare error, then a successful retry: the token is used",await p.evaluate("__sb.sent.includes('ana@test.ro')&&__sb.cap=='tok_0x4AAAARETRYKEY_ok_1234567890'"),await p.evaluate("[__sb.sent,__sb.cap]"))
        chk("no page errors (C2)",not e,e);await c.close()
        # D. serverul refuză dovada (captcha_failed): același mesaj clar
        c,p,e=await ctx(b,{"mon":{"free":True},"captcha":{"site":"0x4AAAATESTKEY"}})
        await send(p,"captcha@test.ro");await p.wait_for_timeout(1500)
        t=await p.inner_text("#sheet")
        chk("server rejects the token: clear message",("Verificarea anti-robot n-a mers" in t),t[-200:])
        await c.close()
        # E. resetarea PIN-ului (cod pe e-mail) trece și ea prin verificare
        c,p,e=await ctx(b,{"mon":{"free":True},"captcha":{"site":"0x4AAAATESTKEY"}},{"onb":True,"at":5,"items":[],"cars":[],"saved":[],"acct":{"p":"email","e":"ana@test.ro","n":"","at":1,"v":True}})
        await p.evaluate("lockSend()");await p.wait_for_timeout(1500)
        chk("PIN reset code also carries the CAPTCHA token",await p.evaluate("__sb.cap==='tok_0x4AAAATESTKEY_ok_1234567890'"),await p.evaluate("__sb.cap"))
        chk("no page errors (E)",not e,e);await c.close()
        # F. captcha.html trimite rezultatul doar către aplicație, nu către alte site-uri
        c=await b.new_context();await c.route(BASE+"**",site)
        await c.route("https://challenges.cloudflare.com/**",lambda r:r.fulfill(status=200,content_type="application/javascript",body=TS))
        await c.route("https://evil.example/**",lambda r:r.fulfill(status=200,content_type="text/html",body="<html><body><script>window.got=[];addEventListener('message',e=>got.push(e.data))</script></body></html>"))
        p=await c.new_page();await p.goto("https://evil.example/x")
        await p.evaluate("""()=>{for(const o of ['https://evil.example','https://fercal-mix.github.io']){const f=document.createElement('iframe');f.src='%scaptcha.html?k=0x4AAAATESTKEY&o='+encodeURIComponent(o);document.body.appendChild(f)}}"""%BASE)
        await p.wait_for_timeout(1500)
        chk("captcha.html never sends the token to a foreign site",await p.evaluate("got.length")==0,await p.evaluate("got"))
        p2=await c.new_page();await p2.goto(BASE+"captcha.html?k=bad!&o=https%3A%2F%2Ffercal-mix.github.io");await p2.wait_for_timeout(300)
        csp=await p2.evaluate("document.querySelector('meta[http-equiv]').content")
        chk("captcha.html has its own strict policy (only Cloudflare)","script-src 'unsafe-inline' https://challenges.cloudflare.com" in csp and "default-src 'none'" in csp)
        await c.close()
        ix=open(W+"index.html").read()
        chk("app policy allows frames only from the site","frame-src 'self' https://fercal-mix.github.io" in ix)
        await b.close()
    done()
if __name__=="__main__": asyncio.run(main())
