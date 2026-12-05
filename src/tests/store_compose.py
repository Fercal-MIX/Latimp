import asyncio,os
from playwright.async_api import async_playwright
D=os.path.abspath("store")
SH=[("agenda","Nimic nu-ți mai scapă","Termene, abonamente și facturi într-un singur loc",True),
    ("auto","Mașina, la zi","RCA, ITP și rovinieta, cu memento înainte de termen",False),
    ("notif","Memento-uri la timp","Alegi cu câte zile înainte și la ce oră",False),
    ("ideas","Idei pentru orice seară","Alegi situația și primești idei concrete",False),
    ("gifts","Cadoul potrivit, mai repede","Spui pentru cine și primești idei, cu căutări gata făcute",False)]
CSS="""@font-face{font-family:J;src:url(plus-jakarta-sans.woff) format("woff");font-weight:200 800}
*{margin:0;box-sizing:border-box}body{font-family:J,sans-serif}"""
def shot(n,t,s,badge):
    b='<div class="badge">Gratuit în perioada de lansare</div>' if badge else ''
    return f"""<!doctype html><meta charset=utf-8><style>{CSS}
body{{width:1080px;height:1920px;background:#f4f2ea;overflow:hidden;position:relative}}
.top{{padding:110px 90px 0}}h1{{font-weight:800;font-size:84px;line-height:1.05;color:#11523a;letter-spacing:-1px}}
p{{margin-top:22px;font-size:40px;line-height:1.3;color:#1b1f16;font-weight:500;max-width:880px}}
.badge{{display:inline-block;margin-top:30px;background:#b03d0b;color:#f4f2ea;font-weight:700;font-size:32px;padding:14px 28px;border-radius:40px}}
.ph{{position:absolute;left:100px;right:100px;top:{620 if badge else 560}px;bottom:-60px;border-radius:56px;overflow:hidden;border:10px solid #1b1f16;box-shadow:0 30px 80px rgba(17,82,58,.25);background:#f4f2ea}}
.ph img{{width:100%;display:block}}
.arc{{position:absolute;right:-120px;top:-120px;width:420px;height:420px;border-radius:50%;border:26px solid #1c7752;opacity:.12}}
</style><div class=arc></div><div class=top><h1>{t}</h1><p>{s}</p>{b}</div><div class=ph><img src="raw_{n}.png"></div>"""
FG=f"""<!doctype html><meta charset=utf-8><style>{CSS}
body{{width:1024px;height:500px;background:linear-gradient(135deg,#11523a,#1c7752);overflow:hidden;position:relative;display:flex;flex-direction:column;justify-content:center;padding-left:96px}}
img{{width:520px}}p{{color:#f4f2ea;font-size:40px;font-weight:600;margin-top:26px;opacity:.92}}
.arc{{position:absolute;right:-150px;top:-150px;width:560px;height:560px;border-radius:50%;border:34px solid #f4f2ea;opacity:.08}}
.arc2{{position:absolute;right:-150px;top:-150px;width:560px;height:560px;border-radius:50%;border:34px solid transparent;border-top-color:#f29a6e;transform:rotate(45deg);opacity:.9}}
</style><div class=arc></div><svg style="position:absolute;right:-150px;top:-150px" width="560" height="560" viewBox="0 0 560 560"><path d="M280 543 A263 263 0 0 1 17 280" fill="none" stroke="#f29a6e" stroke-width="34" stroke-linecap="round"/></svg><img src="logo-dark.svg"><p>Ține la zi ce contează</p>"""
async def go():
    async with async_playwright() as p:
        b=await p.chromium.launch()
        pg=await b.new_page(viewport={"width":1080,"height":1920})
        for i,(n,t,s,bd) in enumerate(SH,1):
            open(f"{D}/_s.html","w").write(shot(n,t,s,bd));await pg.goto(f"file://{D}/_s.html");await pg.wait_for_timeout(500)
            await pg.screenshot(path=f"{D}/play-{i}-{n}.png")
        pg2=await b.new_page(viewport={"width":1024,"height":500})
        open(f"{D}/_f.html","w").write(FG);await pg2.goto(f"file://{D}/_f.html");await pg2.wait_for_timeout(500)
        await pg2.screenshot(path=f"{D}/play-feature-1024x500.png")
        await b.close()
asyncio.run(go())
