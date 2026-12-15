import asyncio,json,re
from playwright.async_api import async_playwright
from web import *
# 1.35: ideile generate cu AI sunt marcate (vizibil + data-ai-generated) și au „Raportează”; textele legale noi
U="http://localhost:8798/"
async def main():
    W=SC+"web/"
    pr=open(W+"confidentialitate.html").read();en=open(W+"privacy.html").read();de=open(W+"stergerea-datelor.html").read();dd=open(W+"data-deletion.html").read();te=open(W+"termeni.html").read()
    chk("privacy (ro) names Anthropic, FMix, Google sign-in, other people's data, backups",all(k in pr for k in ["Anthropic Ireland","„FMix”","contul Google","Date despre alte persoane","copie zilnică criptată","nu ajunge niciodată pe server","Firebase Cloud Messaging"]))
    chk("privacy (en) has the same points",all(k in en for k in ["Anthropic Ireland","“FMix”","Google account","Data about other people","daily encrypted copy","never reaches the server","Firebase Cloud Messaging"]))
    chk("privacy no longer claims an unnamed US AI provider or encrypted Android notifications",("furnizor din Statele Unite" not in pr) and ("transmite memento-urile, criptate" not in pr))
    chk("deletion pages name the developer FMix",("„FMix”" in de) and ("“FMix”" in dd))
    chk("terms: AI label and report explained","Generat cu AI" in te and "Raportează" in te)
    chk("legal pages dated 15 December 2026","15 decembrie 2026" in pr and "15 December 2026" in en)
    srv=serve(8798)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch();c=await b.new_context(viewport={"width":390,"height":800});await fake_route(c,fonts=True)
        await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg','{\"mon\":{\"free\":true}}');localStorage.setItem('buzunar.v2',JSON.stringify({onb:1,aiq:Date.now(),age16:Date.now(),items:[]}))}")
        p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(U);await p.wait_for_timeout(2500)
        await p.evaluate("AI=async()=>({text:JSON.stringify([{t:'Plimbare în parc',d:'O oră pe aleea mare',c:'Afară'},{t:'Film acasă',d:'Cu ceai',c:'Acasă'},{t:'Joc de masă',d:'Cu prietenii',c:'Acasă'}])});tab('free')")
        await p.wait_for_timeout(600)
        await p.evaluate("askIdeas()");await p.wait_for_timeout(1500)
        n=await p.evaluate("document.querySelectorAll('#main .card[data-ai-generated=\"true\"]').length")
        chk("AI ideas carry the machine-readable flag",n>=3,n)
        t=await p.inner_text("#main")
        chk("AI ideas show “Generat cu AI” and a Raportează button",t.count("Generat cu AI")>=3 and "Raportează" in t,t[:300])
        await p.click("#main .card[data-ai-generated] button:has-text('Raportează')");await p.wait_for_timeout(500)
        v=await p.evaluate("$('rt')&&$('rt').value")
        chk("Raportează opens the report form prefilled with the idea",bool(v) and "Plimbare în parc" in v and "generată cu AI" in v,v)
        await p.evaluate("closeSheet();saveIdea(0);FSEG='saved';render()");await p.wait_for_timeout(500)
        chk("a saved AI idea keeps its label",await p.evaluate("S.saved[0].ai==1") and "Generat cu AI" in await p.inner_text("#main"))
        # ideile locale (fără AI) nu sunt marcate
        await p.evaluate("AI=null;FSEG='ideas';render()");await p.wait_for_timeout(300);await p.evaluate("askIdeas()");await p.wait_for_timeout(1200)
        chk("local fallback ideas are not labelled as AI",await p.evaluate("SRC=='local'&&!document.querySelector('#main .card[data-ai-generated]')&&!IDEAS.some(x=>x.ai)"))
        await p.evaluate("S.lang='en';uiApply&&uiApply();render()");await p.wait_for_timeout(400)
        chk("no page errors",not errs,errs);await b.close()
    finally: srv.kill()
    done()
asyncio.run(main())
