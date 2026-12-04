import asyncio,json,datetime
from playwright.async_api import async_playwright
from web import *
# Aplicația nativă (Capacitor), cu pluginurile simulate: notificări locale, vibrații, butonul Înapoi
U="http://localhost:8792/"
def day(n): return (datetime.date.today()+datetime.timedelta(days=n)).isoformat()
ST={"onb":True,"ckv":1,"items":[{"id":"fc1","g":"fac","t":"cur","n":"PPC","p":200,"d":day(5)},{"id":"fc2","g":"fac","t":"gaz","n":"Engie","p":90,"d":day(12)}],"cars":[],"saved":[],"nt":{"d":3,"h":"09:00","push":False}}
CAP="""window.__ln={sched:[],cancel:0,perm:'granted'};window.__hp=0;window.__ap={};
window.Capacitor={isNativePlatform:()=>true,Plugins:{
 LocalNotifications:{requestPermissions:async()=>({display:__ln.perm}),schedule:async(o)=>{__ln.sched=__ln.sched.concat(o.notifications);return{}},
  getPending:async()=>({notifications:__ln.sched.map(n=>({id:n.id}))}),cancel:async(o)=>{__ln.cancel+=o.notifications.length;const s=new Set(o.notifications.map(n=>n.id));__ln.sched=__ln.sched.filter(n=>!s.has(n.id))},
  addListener:(e,f)=>{__ln[e]=f}},
 Haptics:{impact:async()=>{__hp++}},
 App:{addListener:(e,f)=>{__ap[e]=f},exitApp:()=>{__ap.exited=1}}}};"""
async def main():
    srv=serve(8792)
    try:
      async with async_playwright() as pw:
        b=await pw.chromium.launch()
        c=await b.new_context(viewport={"width":390,"height":844});await fake_route(c,fonts=True)
        await c.add_init_script(CAP)
        await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg',%s);localStorage.setItem('buzunar.v2',%s)}"%(json.dumps(json.dumps({"mon":{"free":True}})),json.dumps(json.dumps(ST))))
        p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)))
        await p.goto(U);await p.wait_for_timeout(3000)
        chk("native mode detected",await p.evaluate("NAT===true&&document.documentElement.dataset.native=='1'"))
        chk("no service worker in the app",await p.evaluate("navigator.serviceWorker.getRegistrations().then(r=>r.length)")==0)
        chk("notifications off: nothing scheduled",await p.evaluate("__ln.sched.length")==0)
        # pornire fără cont: notificările locale nu au nevoie de server
        await p.evaluate("pushOn()");await p.wait_for_timeout(600)
        n=await p.evaluate("__ln.sched.length");plan=await p.evaluate("remPlan().length")
        chk("turned on without an account: reminders scheduled on the phone",n>0 and n==plan,(n,plan))
        chk("state shows on",await p.evaluate("pushState()")=="on")
        s=await p.evaluate("__ln.sched[0]")
        chk("each reminder has a title, text, time and the date it opens",s["title"] and s["body"] and s["schedule"]["at"] and s["extra"]["it"] in ("fc1","fc2"),s)
        # schimbare în agendă: programul se reface
        await p.evaluate("S.items.push({id:'fc3',g:'fac',t:'apa',n:'Apa Nova',p:40,d:'%s'});save()"%day(20));await p.wait_for_timeout(2200)
        chk("agenda change: schedule rebuilt with the new date",await p.evaluate("__ln.sched.some(x=>x.extra.it=='fc3')") and await p.evaluate("__ln.cancel")>0)
        # atingerea notificării deschide termenul
        await p.evaluate("__ln.localNotificationActionPerformed({notification:{extra:{it:'fc2'}}})");await p.wait_for_timeout(700)
        chk("tapping a notification opens that date",await p.evaluate("$('ov').classList.contains('on')&&cur&&cur.id=='fc2'"))
        # butonul Înapoi: închide foaia, apoi revine la Agendă, apoi iese
        await p.evaluate("__ap.backButton()");await p.wait_for_timeout(300)
        chk("back: closes the sheet first",await p.evaluate("!$('ov').classList.contains('on')"))
        await p.evaluate("tab('free')");await p.wait_for_timeout(400);await p.evaluate("__ap.backButton()");await p.wait_for_timeout(400)
        chk("back: returns to Agenda",await p.evaluate("TAB")=="agenda")
        await p.evaluate("__ap.backButton()")
        chk("back on Agenda: leaves the app",await p.evaluate("__ap.exited")==1)
        # vibrație la confirmare
        h0=await p.evaluate("__hp");await p.evaluate("renew('fc1')");await p.wait_for_timeout(200)
        chk("short vibration on confirm",await p.evaluate("__hp")>h0)
        # oprire
        await p.evaluate("pushOff()");await p.wait_for_timeout(500)
        chk("turned off: all scheduled reminders removed",await p.evaluate("__ln.sched.length")==0 and await p.evaluate("pushState()")=="off")
        # refuz
        await p.evaluate("__ln.perm='denied'");await p.evaluate("pushOn()");await p.wait_for_timeout(400)
        chk("permission denied: clear message, nothing scheduled",await p.evaluate("pushState()")=="denied" and await p.evaluate("__ln.sched.length")==0 and "blocate" in await p.inner_text("#toast"))
        chk("no page errors",not errs,errs)
        await c.close()
        # cu cont și Firebase pornit din panou: memento-urile vin de la server (FCM), nu se programează și pe telefon
        c=await b.new_context(viewport={"width":390,"height":844});await fake_route(c,fonts=True)
        await c.add_init_script(CAP+"""window.Capacitor.getPlatform=()=>'android';window.__pn={reg:0,unreg:0};window.Capacitor.Plugins.PushNotifications={requestPermissions:async()=>({receive:'granted'}),
          register:async()=>{__pn.reg++;setTimeout(()=>__pn.registration&&__pn.registration({value:'tok-'+'x'.repeat(30)}),50)},unregister:async()=>{__pn.unreg++},addListener:(e,f)=>{__pn[e]=f}};
          window.__rpc=Object.assign(window.__rpc||{},{register_fcm:async(a)=>{window.__fcm=a;return true}});""")
        st=dict(ST);st["acct"]={"p":"email","e":"ana@test.ro","n":"","at":1,"v":True}
        await c.add_init_script("if(!sessionStorage.getItem('i')){sessionStorage.setItem('i','1');localStorage.setItem('fake.cfg',%s);localStorage.setItem('buzunar.v2',%s);localStorage.setItem('latimp.auth',JSON.stringify({user:{id:'u-1',email:'ana@test.ro'},access_token:'t'}))}"%(json.dumps(json.dumps({"mon":{"free":True},"flags":{"fcm":True}})),json.dumps(json.dumps(st))))
        p=await c.new_page();errs=[];p.on("pageerror",lambda e:errs.append(str(e)))
        await p.goto(U);await p.wait_for_timeout(2500)
        await p.evaluate("pushOn()");await p.wait_for_timeout(1200)
        f=await p.evaluate("window.__fcm||null")
        chk("signed in + Firebase on: phone registered on the server",f is not None and f["p_platform"]=="android" and f["p_token"].startswith("tok-"),f)
        chk("server sends the reminders: nothing scheduled locally (no duplicates)",await p.evaluate("fcmOn()") and await p.evaluate("__ln.sched.length")==0)
        await p.evaluate("tab('more');VIEW='notif';render()");await p.wait_for_timeout(400)
        chk("Notifications says the reminders come from the server",'de la server pe acest telefon' in await p.inner_text('#main'))
        await p.evaluate("__pn.pushNotificationActionPerformed({notification:{data:{it:'fc2'}}})");await p.wait_for_timeout(600)
        chk("tapping a server notification opens the date",await p.evaluate("$('ov').classList.contains('on')&&cur&&cur.id=='fc2'"))
        await p.evaluate("closeSheet()");await p.evaluate("pushOff()");await p.wait_for_timeout(500)
        chk("turned off: token removed and unregistered",await p.evaluate("!localStorage.getItem('latimp.fcm')&&__pn.unreg==1"))
        # pornit pe telefon, dar fără token (configurarea a venit târziu): la sosirea ei se înregistrează singur
        await p.evaluate("localStorage.setItem('latimp.ln','1');S.nt.push=true;window.__fcm=null;CFG.flags.fcm=false")
        await p.evaluate("CFG.flags.fcm=true;cfgApply()");await p.wait_for_timeout(600)
        chk("late config: phone registers when it arrives",await p.evaluate("!!window.__fcm&&!!localStorage.getItem('latimp.fcm')"))
        await p.evaluate("localStorage.removeItem('latimp.fcm');window.__fcm=null;__ap.resume()");await p.wait_for_timeout(600)
        chk("back in the app: registers again if the token is missing",await p.evaluate("!!window.__fcm"))
        # Firebase refuză: motivul se vede în Notificări, cu „Încearcă din nou”
        await p.evaluate("localStorage.removeItem('latimp.fcm');Capacitor.Plugins.PushNotifications.register=async()=>{setTimeout(()=>__pn.registrationError({error:'SERVICE_NOT_AVAILABLE'}),50)}");
        await p.evaluate("localStorage.setItem('latimp.ln','1');S.nt.push=true;fcmRetry()");await p.wait_for_timeout(800)
        await p.evaluate("tab('more');VIEW='notif';render()");await p.wait_for_timeout(400);t=await p.inner_text('#main')
        chk("Firebase error: reason shown with a retry button","nu s-a făcut încă" in t and "SERVICE_NOT_AVAILABLE" in t and "Încearcă din nou" in t)
        chk("no page errors (FCM)",not errs,errs)
        await c.close()
        # pe web, stratul nativ nu face nimic
        c=await b.new_context(viewport={"width":390,"height":844});await fake_route(c,fonts=True)
        p=await c.new_page();await p.goto(U);await p.wait_for_timeout(1500)
        chk("on the web: native layer off",await p.evaluate("NAT===false&&!document.documentElement.dataset.native"))
        await c.close()
        await b.close()
    finally:
        srv.terminate()
    done()
asyncio.run(main())
