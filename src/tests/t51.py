import asyncio,json
from playwright.async_api import async_playwright
from web import *
# 1.35: codul de familie (cheia) nu pleacă pe server; „Schimbă codul” face o cheie nouă
U="http://localhost:8796/"
CFG={"mon":{"free":True}}
async def main():
    srv=serve(8796)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        c=await b.new_context(viewport={"width":390,"height":800},service_workers="block");await fake_route(c,fonts=True)
        st={"onb":True,"at":5,"acct":{"id":"u1","email":"ana@test.ro"},"items":[{"id":"a","g":"per","t":"zi","n":"Ziua Anei","d":"2027-02-10","sh":True}]}
        await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg',%s);localStorage.setItem('buzunar.v2',%s);localStorage.setItem('latimp.auth',JSON.stringify({user:{id:'u1',email:'ana@test.ro'},access_token:'t'}))}window.__rpc={get_my_access:async()=>({pro:true,source:'free'}),am_i_admin:async()=>false,set_reminders:async()=>0}"%(json.dumps(json.dumps(CFG)),json.dumps(json.dumps(st))))
        p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(U);await p.wait_for_timeout(2500)
        await p.evaluate("famOpen()");await p.wait_for_timeout(400)
        await p.fill("#fw","Ana");await p.click("#sheet button:has-text('Creează codul de familie')");await p.wait_for_timeout(4500)
        code=await p.evaluate("S.fam&&S.fam.code")
        chk("family created with a 10-character code",bool(code) and len(code)==10,code)
        db=await p.evaluate("JSON.parse(localStorage.getItem('fake.db')||'{}')")
        row=db.get("u1",{}).get("state",{})
        chk("agenda synced to the account",any(x.get("n")=="Ziua Anei" for x in row.get("items",[])),list(row.keys())[:20])
        chk("the family code is NOT in the synced copy",'fam' not in row and code not in json.dumps(db),list(row.keys()))
        chk("the code is still kept on this phone",code in await p.evaluate("localStorage.getItem('buzunar.v2')"))
        sh=await p.inner_text("#sheet")
        chk("sheet explains the code stays on the phone","nu ajunge pe server" in sh and "Schimbă codul" in sh,sh[-400:])
        # o schimbare venită din cont (alt telefon) nu șterge codul local
        await p.evaluate("(()=>{const db=JSON.parse(localStorage.getItem('fake.db'));const r=db.u1;r.state=Object.assign({},r.state,{items:r.state.items.concat([{id:'z',g:'per',t:'zi',n:'Ziua lui Ion',d:'2027-03-01'}])});r.rev=(r.rev||1)+1;localStorage.setItem('fake.db',JSON.stringify(db))})()")
        await p.evaluate("sbPull()");await p.wait_for_timeout(1500)
        chk("pulling from the account keeps the local family code",await p.evaluate("S.fam&&S.fam.code")==code and await p.evaluate("S.items.some(x=>x.id=='z')"))
        fam1=await p.evaluate("JSON.parse(localStorage.getItem('fake.fam')||'[]')")
        h1=fam1[0]["group_hash"] if fam1 else None
        # schimbarea codului
        await p.evaluate("famOpen()");await p.wait_for_timeout(400)
        await p.click("#sheet button:has-text('Schimbă codul')");await p.wait_for_timeout(300)
        chk("changing the code asks for a second tap","ceilalți vor avea nevoie de codul nou" in await p.inner_text("#sheet"))
        await p.click("#sheet button:has-text('Apasă din nou: ceilalți')");await p.wait_for_timeout(4500)
        code2=await p.evaluate("S.fam&&S.fam.code")
        chk("new code generated, name kept",code2 and code2!=code and await p.evaluate("S.fam.who")=="Ana",[code,code2])
        fam2=await p.evaluate("JSON.parse(localStorage.getItem('fake.fam')||'[]')")
        mine=[x for x in fam2 if x["user_id"]=="u1"]
        chk("one package, under the new key (old group can't find it)",len(mine)==1 and h1 and mine[0]["group_hash"]!=h1,[h1,[x.get("group_hash") for x in mine]])
        db=await p.evaluate("JSON.parse(localStorage.getItem('fake.db')||'{}')")
        chk("new code not on the server either",code2 not in json.dumps(db))
        chk("toast confirms","Codul s-a schimbat" in await p.inner_text("#toast"))
        chk("no page errors",not errs,errs)
        await b.close()
    finally: srv.kill()
    done()
asyncio.run(main())
