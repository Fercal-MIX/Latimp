import asyncio,json,re,base64,hashlib
from playwright.async_api import async_playwright
from web import *
# 1.41: biblioteca Supabase găzduită pe site (fără jsDelivr) și verificarea în doi pași pentru administratori
W=SC+"web/"
ix=open(W+"index.html").read();ad=open(W+"admin.html").read();sw=open(W+"sw.js").read()
for n,h in [("index",ix),("admin",ad)]:
    csp=re.search(r'Content-Security-Policy" content="([^"]+)"',h).group(1)
    chk(n+": CSP without jsDelivr","jsdelivr" not in csp and "script-src 'self' 'unsafe-inline';" in csp,csp[:120])
    m=re.search(r'<script src="(vendor/supabase-[\d.]+\.js)" integrity="(sha384-[^"]+)"',h)
    chk(n+": library from the site, with integrity",bool(m))
    if m:
        dg="sha384-"+base64.b64encode(hashlib.sha384(open(W+m.group(1),"rb").read()).digest()).decode()
        chk(n+": integrity matches the file",dg==m.group(2))
chk("no jsDelivr anywhere in the site pages",not any("cdn.jsdelivr" in open(f).read() for f in __import__("glob").glob(W+"*.html")))
LIB=re.search(r"const LIB=/(.+?)/;",sw).group(1)
chk("service worker keeps the library",re.search(LIB.replace("\\/","/"),"https://x/Latimp/vendor/supabase-2.45.4.js") is not None,LIB)
U="http://localhost:8791/admin.html"
MFA="""
window.__lvl='aal1';window.__mfa={
 async getAuthenticatorAssuranceLevel(){return {data:{currentLevel:__lvl,nextLevel:window.__has?'aal2':'aal1'},error:null}},
 async listFactors(){const f=window.__has?[{id:'f1',status:'verified',factor_type:'totp'}]:[];return {data:{totp:f,all:f.concat(window.__pend?[{id:'p1',status:'unverified'}]:[])},error:null}},
 async unenroll(o){(window.__un=window.__un||[]).push(o.factorId);return {error:null}},
 async enroll(o){window.__en=o;return {data:{id:'f9',totp:{qr_code:'data:image/svg+xml;utf-8,<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"/>',secret:'SECRETKEY123'}},error:null}},
 async challengeAndVerify(o){if(o.code!=='654321')return {error:{message:'bad'}};window.__lvl='aal2';window.__has=true;window.__ver=o.factorId;return {data:{},error:null}}};
window.__calls=[];
window.__rpc={am_i_admin:async(a,s)=>!!(s&&s.user&&/admin/.test(s.user.email)),
 admin_call:async(a)=>{__calls.push(a.p_fn);
  if(a.p_fn=='mfa_status')return {required:!!window.__req,aal:__lvl,admins:[{email:'admin@test.ro',me:true,on:!!window.__has},{email:'b@test.ro',me:false,on:true}]};
  if(window.__req&&__lvl!='aal2')return {__err:'mfa_required'};
  if(a.p_fn=='pin_status')return {set:false,locked_until:null};
  if(a.p_fn=='mfa_require'){window.__req=a.p_args[0];return {}}
  if(['users','reports','invites','errors','testers','history','schedule_list','presets_list','export'].includes(a.p_fn))return [];
  return {};}};
"""
async def mk(b,has=False,req=False,pend=False):
    c=await b.new_context(viewport={"width":390,"height":850})
    await fake_route(c);await c.route("**/fonts.googleapis.com/**",lambda r:r.abort())
    await c.add_init_script("if(!sessionStorage.getItem('s1')){sessionStorage.setItem('s1','1');localStorage.setItem('latimp.auth',%s)}"%json.dumps(json.dumps({"user":{"id":"u1","email":"admin@test.ro"},"access_token":"t"})))
    await c.add_init_script(MFA+"window.__has=%s;window.__req=%s;window.__pend=%s;"%(json.dumps(has),json.dumps(req),json.dumps(pend)))
    p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)))
    await p.goto(U);await p.wait_for_timeout(1500)
    return c,p,errs
async def main():
    srv=serve(8791)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        # 1. administrator cu aplicația de autentificare: după codul de pe e-mail se cere codul de 6 cifre
        c,p,e=await mk(b,has=True)
        chk("2-step admin: code step shown",await p.evaluate("$=id=>document.getElementById(id),$('login').classList.contains('on')&&!$('lg_4').hidden"))
        chk("2-step admin: nothing loaded before the code",await p.evaluate("__calls.length")==0)
        await p.fill("#lg_t2","111111");await p.click("#lg_t2ok");await p.wait_for_timeout(300)
        chk("wrong 6-digit code message","nu e bun" in await p.inner_text("#lg_err"))
        await p.fill("#lg_t2","654321");await p.click("#lg_t2ok");await p.wait_for_timeout(1200)
        chk("right code opens the panel",await p.evaluate("!document.getElementById('login').classList.contains('on')&&__lvl=='aal2'&&__ver=='f1'"))
        chk("panel loads after the code",await p.evaluate("__calls.includes('overview')"),await p.evaluate("__calls"))
        chk("no page errors (2-step login)",not e,e);await c.close()
        # 2. administrator fără ea: panoul se deschide; cardul o poate porni
        c,p,e=await mk(b,pend=True)
        chk("no 2-step: panel opens directly",await p.evaluate("!document.getElementById('login').classList.contains('on')"))
        await p.wait_for_timeout(500)
        st=await p.inner_text("#mfa_state");chk("card: off for me","Oprită" in st,st)
        chk("card: lists both admins",await p.evaluate("document.querySelectorAll('#mfa_list .hb').length")==2)
        await p.evaluate("document.getElementById('mfa_start').click()");await p.wait_for_timeout(400)
        chk("start: old unfinished setup removed",await p.evaluate("JSON.stringify(window.__un||[])")=='["p1"]')
        chk("start: QR and key shown",await p.evaluate("!document.getElementById('mfa_new').hidden&&document.getElementById('mfa_sec').textContent=='SECRETKEY123'&&document.getElementById('mfa_qr').src.startsWith('data:image/svg+xml')"))
        await p.evaluate("document.getElementById('mfa_code').value='654321'");await p.evaluate("document.getElementById('mfa_ok').click()");await p.wait_for_timeout(600)
        chk("confirm: verified and card says on",await p.evaluate("__ver=='f9'&&document.getElementById('mfa_new').hidden&&document.getElementById('mfa_sec').textContent==''") and "Pornită" in await p.inner_text("#mfa_state"))
        b1=await p.evaluate("const x=document.getElementById('mfa_req');x.click();x.textContent");await p.wait_for_timeout(200)
        chk("require-all asks for a second tap","Sigur" in b1 and await p.evaluate("window.__req")==False,b1)
        await p.evaluate("document.getElementById('mfa_req').click()");await p.wait_for_timeout(600)
        chk("require-all saved",await p.evaluate("window.__req")==True and "Cerută tuturor" in await p.inner_text("#mfa_reqp"))
        chk("no page errors (card)",not e,e);await c.close()
        # 3. cerută tuturor, administrator fără aplicație: mesaj clar
        c,p,e=await mk(b,req=True);await p.wait_for_timeout(500)
        t=await p.inner_text("body")
        chk("required but not set up: clear message","verificarea în doi pași" in t,t[:300])
        chk("no page errors (required)",not e,e);await c.close()
        await b.close()
    finally: srv.kill()
    done()
if __name__=="__main__": asyncio.run(main())
