import asyncio,json,subprocess
from playwright.async_api import async_playwright
from web import *
# 1.35: aplicația acceptă doar manifestul de actualizare semnat (ca în workflow) și doar adrese din depozitul aplicației
U="http://localhost:8797/"
GEN=r"""
const c=require('crypto');const {privateKey,publicKey}=c.generateKeyPairSync('ec',{namedCurve:'P-256'});
const R='https://github.com/Fercal-MIX/Latimp/releases/download/ota-latest',W='https://raw.githubusercontent.com/Fercal-MIX/Latimp/abc123/latimp-web.zip',SHA='a'.repeat(64),B='1.35.150',NK='n1';
const notes=['Prima notă','A doua'];const apk=R+'/latimp.apk';
const payload=JSON.stringify(['latimp-ota-v1',B,NK,W,SHA,apk,notes]);
const sig=c.sign('sha256',Buffer.from(payload),{key:privateKey,dsaEncoding:'ieee-p1363'}).toString('base64');
console.log(JSON.stringify({pub:publicKey.export({type:'spki',format:'der'}).toString('base64'),m:{build:B,native:NK,notes,web:{url:W,url2:R+'/latimp-web.zip',sha256:SHA},apk:{url:apk,code:250},at:'x',sig,kid:'k1'}}))
"""
async def main():
    g=json.loads(subprocess.run(["node","-e",GEN],capture_output=True,text=True).stdout)
    srv=serve(8797)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch();c=await b.new_context();await fake_route(c,fonts=True)
        p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)));await p.goto(U);await p.wait_for_timeout(2000)
        V=lambda m: p.evaluate("async([k,m])=>{OTAK=[k];return await upVerify(m)}",[g["pub"],m])
        m=g["m"]
        chk("signed manifest accepted",await V(m)==True)
        chk("real app key is not the test key (test key rejected by the shipped key)",await p.evaluate("async m=>{OTAK=[%s];return await upVerify(m)}"%json.dumps("MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEEZ0b+uSiVmcRLRo2Lkox36PkjHhhJtXNGSpmNRXx4wq5IdVZ2rgza3Dg6NJNBsEjXR5HLXoiWvyyJqyaiuTL3A=="),m)==False)
        def mod(f):
            x=json.loads(json.dumps(m));f(x);return x
        chk("missing signature rejected",await V(mod(lambda x:x.pop("sig")))==False)
        chk("changed package hash rejected",await V(mod(lambda x:x["web"].__setitem__("sha256","b"*64)))==False)
        chk("changed download address rejected",await V(mod(lambda x:x["web"].__setitem__("url","https://raw.githubusercontent.com/Fercal-MIX/Latimp/evil/latimp-web.zip")))==False)
        chk("address outside the app's repo rejected (even before checking the signature)",await V(mod(lambda x:x["web"].__setitem__("url","https://evil.example/latimp-web.zip")))==False)
        chk("APK address outside the repo rejected",await V(mod(lambda x:x["apk"].__setitem__("url","https://evil.example/a.apk")))==False)
        chk("changed release notes rejected",await V(mod(lambda x:x["notes"].append("Descarcă de aici")))==False)
        chk("changed build number rejected",await V(mod(lambda x:x.__setitem__("build","1.35.999")))==False)
        chk("garbage signature doesn't throw",await V(mod(lambda x:x.__setitem__("sig","@@@")))==False)
        chk("no page errors",not errs,errs);await b.close()
    finally: srv.kill()
    done()
asyncio.run(main())
