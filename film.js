// FILMUL (16:9) — LaTimp. Fiecare cadru e o funcție pură de t; textele stau în G.SAFE.
(function () {
  const U = globalThis.U, G = globalThis.G, Ch = globalThis.Ch, UI = globalThis.UI, S = globalThis.SCORE, Studio = globalThis.Studio;
  const { T, BEAT, BAR, ev, clock } = S;
  const { clamp, lerp, ease, pulse } = U;
  const W = G.W, H = G.H, SAFE = G.SAFE;

  // paleta „Pădure și Teracotă”
  const C = { g1: '#11523a', g2: '#1c7752', t1: '#b03d0b', t2: '#f29a6e', bg: '#f4f2ea', ink: '#1b1f16', muted: '#646a58', dark: '#1b1f16' };
  UI.setTheme({ accent: C.g2, accent2: C.t1, ok: C.g2, ink: C.ink, muted: C.muted, app: C.bg, font: 'Jakarta' });
  const PERSON = { hairStyle: 'short', hair: '#2B211E', skin: '#D9A07A', outfit: 'tee', shirt: C.g2, bottoms: 'pants', shorts: '#2B2F45' };
  globalThis.CAST = { person: PERSON };
  const hop = (t, amp) => amp * Math.sin(Math.PI * clock.phase(t));
  const IMG = {};

  // ---------- sigla: cerc, arc teracotă de un sfert de oră, L-ul acelor de ceas, punctul ----------
  // p = {ring, arc, ell, dot} fiecare 0..1 (cât s-a desenat)
  function logoMark(ctx, cx, cy, size, p, light = true) {
    const k = size / 300; // 300 = diametrul cercului
    const ink = light ? C.bg : C.g1;
    ctx.save(); ctx.translate(cx, cy); ctx.scale(k, k); ctx.translate(-256, -256);
    ctx.lineCap = 'round'; ctx.lineJoin = 'round';
    if (p.ring > 0) { ctx.strokeStyle = ink; ctx.lineWidth = 22; ctx.beginPath(); ctx.arc(256, 256, 150, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * ease.outCubic(clamp(p.ring))); ctx.stroke(); }
    if (p.arc > 0) { ctx.strokeStyle = C.t2; ctx.lineWidth = 22; ctx.beginPath(); ctx.arc(256, 256, 150, -Math.PI / 2, -Math.PI / 2 + Math.PI / 2 * ease.outCubic(clamp(p.arc))); ctx.stroke(); }
    if (p.ell > 0) {
      const u = ease.outCubic(clamp(p.ell)), L1 = 152, L2 = 106, d = u * (L1 + L2);
      ctx.strokeStyle = ink; ctx.lineWidth = 40; ctx.beginPath(); ctx.moveTo(203, 180);
      ctx.lineTo(203, 180 + Math.min(d, L1));
      if (d > L1) ctx.lineTo(203 + (d - L1), 332);
      ctx.stroke();
    }
    if (p.dot > 0) { const r = 25 * clamp(p.dot, 0, 1.4); ctx.fillStyle = C.t2; ctx.beginPath(); ctx.arc(203, 332, r, 0, Math.PI * 2); ctx.fill(); }
    ctx.restore();
  }
  const prog = (t, t0, d = 0.28) => clamp((t - t0) / d);

  // ---------- un bilețel lipit ----------
  function sticky(ctx, s, x, y, sc, rot) {
    ctx.save(); ctx.translate(x, y); ctx.rotate(rot); ctx.scale(sc, sc);
    ctx.fillStyle = 'rgba(27,31,22,0.16)'; ctx.beginPath(); ctx.roundRect(-118, -64, 244, 140, 10); ctx.fill();
    G.rrect(ctx, -124, -72, 244, 140, 10, { fill: s.c, lw: 3.5, seed: 80 + s.i });
    ctx.fillStyle = 'rgba(255,255,255,0.55)'; ctx.fillRect(-40, -84, 80, 26); // banda adezivă
    UI.text(ctx, s.text, -2, 4, { size: 40, weight: 800, align: 'center', color: C.ink, maxW: 220 });
    UI.text(ctx, s.sub, -2, 46, { size: 24, weight: 600, align: 'center', color: 'rgba(27,31,22,0.65)' });
    ctx.restore();
  }

  // ---------- 1. HAOS ----------
  function paper(ctx) {
    ctx.fillStyle = C.bg; ctx.fillRect(0, 0, W, H);
    ctx.save(); ctx.strokeStyle = 'rgba(17,82,58,0.06)'; ctx.lineWidth = 2;
    for (let y = 60; y < H; y += 60) { ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(W, y); ctx.stroke(); }
    ctx.restore();
  }
  function shotChaos(ctx, t) {
    paper(ctx);
    const n = S.stickies.filter((s) => t >= s.t).length;
    Ch.person(ctx, { x: W / 2, y: H + 40, s: 1.25, pose: 'stand', style: PERSON, seed: 300, look: Math.sin(t * 5) * 0.6,
      eyes: n > 3 ? 'worried' : 'normal', brows: n > 1 ? 'worried' : 'neutral', mouth: n > 4 ? 'o' : 'flat', handL: n > 5 ? [-120, -560] : undefined, handR: n > 5 ? [120, -560] : undefined });
    for (const s of S.stickies) {
      const p = UI.pop(t, s.t, 0.3, 2.4);
      if (p <= 0) continue;
      sticky(ctx, s, s.x * W, s.y * H + hop(t + s.i * 0.1, 6), p, s.rot + 0.04 * Math.sin(t * 4 + s.i));
    }
    const qp = UI.fadeIn(t, 0.25, 0.35);
    ctx.save(); ctx.globalAlpha = qp;
    UI.card(ctx, W / 2 - 520, H - 196, 1040, 112, 56, { fill: C.ink });
    UI.text(ctx, 'Prea multe de ținut minte?', W / 2, H - 122, { size: 58, weight: 800, align: 'center', color: C.bg });
    ctx.restore();
  }

  // ---------- 2. SIGLA ----------
  function shotLogo(ctx, t) {
    // bilețelele zboară spre centru și dispar în cerc
    const u = clamp((t - ev.swoop) / 0.4);
    if (u < 1) {
      shotChaos(ctx, Math.min(t, ev.swoop - 0.001));
      // fundalul verde crește din centru
      ctx.fillStyle = C.g1; ctx.beginPath(); ctx.arc(W / 2, H / 2, (0.35 + 0.65 * ease.outCubic(u)) * 1200, 0, Math.PI * 2); ctx.fill();
      for (const s of S.stickies) {
        const k = ease.inCubic(clamp(u * 1.15 - s.i * 0.02));
        sticky(ctx, s, lerp(s.x * W, W / 2, k), lerp(s.y * H, H / 2 - 60, k), 1 - k * 0.9, s.rot + k * 3);
      }
      return;
    }
    ctx.fillStyle = C.g1; ctx.fillRect(0, 0, W, H);
    const glow = ctx.createRadialGradient(W / 2, H / 2 - 60, 30, W / 2, H / 2 - 60, 620);
    glow.addColorStop(0, 'rgba(28,119,82,0.9)'); glow.addColorStop(1, 'rgba(17,82,58,0)');
    ctx.fillStyle = glow; ctx.fillRect(0, 0, W, H);
    const dp = UI.pop(t, ev.dot, 0.3, 2.4);
    logoMark(ctx, W / 2, H / 2 - 90, 330, { ring: prog(t, ev.ring), arc: prog(t, ev.arc), ell: prog(t, ev.ell, 0.3), dot: dp });
    const wp = UI.pop(t, ev.word, 0.35, 2);
    if (wp > 0) {
      ctx.save(); ctx.translate(W / 2, H / 2 + 175); ctx.scale(wp, wp);
      UI.text(ctx, 'LaTimp', 0, 0, { size: 112, weight: 800, align: 'center', color: C.bg, spacing: -2 });
      ctx.restore();
      UI.text(ctx, 'ține minte în locul tău', W / 2, H / 2 + 262, { size: 44, weight: 600, align: 'center', color: C.t2, alpha: UI.fadeIn(t, ev.word + 0.15, 0.3) });
    }
  }

  // ---------- 3. FUNCȚIILE ----------
  const PH = { x: 1330, y: 548, h: 930 };
  const screenOf = (f) => UI.imageScreen(IMG[f.key], { scroll: (t) => lerp(f.scroll[0], f.scroll[1], ease.inOutCubic(clamp((t - f.t0) / BAR))), statusBar: true, bg: C.bg });
  function notifBanner(ctx, w, t) {
    const p = UI.pop(t, ev.notif, 0.35, 2);
    if (p <= 0) return;
    const y = lerp(-140, 64, ease.outBack(clamp((t - ev.notif) / 0.35), 1.4));
    ctx.save(); ctx.translate(0, y);
    UI.card(ctx, 12, 0, w - 24, 104, 22, { fill: '#ffffff' });
    ctx.save(); ctx.translate(46, 52); logoMark(ctx, 0, 0, 40, { ring: 1, arc: 1, ell: 1, dot: 1 }, false); ctx.restore();
    UI.text(ctx, 'LaTimp · acum', 80, 38, { size: 15, weight: 600, color: C.muted });
    UI.text(ctx, 'RCA · B 21 LTM', 80, 64, { size: 19, weight: 800, color: C.ink, maxW: w - 120 });
    UI.text(ctx, 'Expiră în 7 zile. Vezi ce îți trebuie.', 80, 88, { size: 15, weight: 500, color: C.muted, maxW: w - 110 });
    ctx.restore();
  }
  function phoneScreen(ctx, w, h, t) {
    const i = clamp(Math.floor((t - T(2)) / BAR), 0, 4);
    const f = S.features[i];
    const u = i > 0 ? clamp((t - f.t0) / 0.26) : 1;
    if (u < 1) { const pf = S.features[i - 1]; ctx.save(); ctx.translate(-u * 120, 0); screenOf(pf)(ctx, w, h, t); ctx.fillStyle = `rgba(0,0,0,${0.25 * u})`; ctx.fillRect(0, 0, w, h); ctx.restore(); }
    ctx.save(); ctx.translate((1 - ease.outCubic(u)) * w, 0);
    screenOf(f)(ctx, w, h, t);
    if (f.key === 'notif') notifBanner(ctx, w, t);
    ctx.restore();
  }
  function featureText(ctx, t, f) {
    const a = UI.fadeIn(t, f.t0, 0.25) * (f.i < 4 ? 1 - clamp((t - (f.t0 + BAR - 0.18)) / 0.18) : 1);
    if (a <= 0) return;
    const dy = (1 - ease.outCubic(UI.fadeIn(t, f.t0, 0.35))) * 36, x0 = SAFE.x + 110;
    ctx.save(); ctx.globalAlpha = a; ctx.translate(0, dy);
    ctx.fillStyle = C.t1; ctx.beginPath(); ctx.arc(x0 + 42, 330, 42, 0, Math.PI * 2); ctx.fill();
    UI.text(ctx, f.n, x0 + 42, 347, { size: 46, weight: 800, color: '#ffffff', align: 'center' });
    UI.text(ctx, f.title, x0, 470, { size: 76, weight: 800, color: C.ink, maxW: 820 });
    UI.text(ctx, f.title2, x0, 562, { size: 76, weight: 800, color: C.g2, maxW: 820 });
    ctx.restore();
    // eticheta ștampilată pe bătaia 3
    const sp = UI.pop(t, f.stamp, 0.3, 2.6);
    if (sp > 0 && a > 0) {
      ctx.save(); ctx.globalAlpha = a; ctx.translate(x0, 660); ctx.rotate(-0.04); ctx.scale(sp, sp);
      const pw = UI.measure(ctx, f.chip, 34, 800) + 64;
      UI.pill(ctx, 0, -34, f.chip, { bg: C.t2, fg: C.ink, size: 34, h: 68, weight: 800 });
      ctx.restore();
    }
  }
  function progressDots(ctx, t) {
    const i = clamp(Math.floor((t - T(2)) / BAR), 0, 4), x0 = SAFE.x + 110;
    for (let k = 0; k < 5; k++) {
      const on = k === i, wdt = on ? 64 : 18;
      const x = x0 + (k < i ? k * 30 : k === i ? i * 30 : i * 30 + 76 + (k - i - 1) * 30);
      ctx.fillStyle = on ? C.g2 : k < i ? 'rgba(28,119,82,0.45)' : 'rgba(27,31,22,0.15)';
      ctx.beginPath(); ctx.roundRect(x, 810, wdt, 18, 9); ctx.fill();
    }
  }
  function shotFeatures(ctx, t) {
    paper(ctx);
    // un disc moale în spatele telefonului, pulsează pe bătăi
    const bp = pulse(t, T(2) + Math.floor((t - T(2)) / BEAT) * BEAT, 7);
    ctx.fillStyle = 'rgba(28,119,82,0.10)'; ctx.beginPath(); ctx.arc(PH.x, PH.y, 470 + 10 * bp, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = 'rgba(242,154,110,0.22)'; ctx.beginPath(); ctx.arc(PH.x + 260, PH.y + 300, 170, 0, Math.PI * 2); ctx.fill();
    const rise = ease.outCubic(clamp((t - ev.phoneIn) / 0.4));
    UI.phone(ctx, PH.x, lerp(H + 700, PH.y, rise), PH.h, phoneScreen, t, { rot: lerp(0.1, 0.02, rise) });
    for (const f of S.features) if (t >= f.t0 - 0.05 && t < f.t0 + BAR + 0.1) featureText(ctx, t, f);
    progressDots(ctx, t);
  }

  // ---------- 4. CONSTRUCȚIA: evantaiul de ecrane ----------
  function shotBuild(ctx, t) {
    paper(ctx);
    S.fan.forEach((fn) => {
      const p = UI.pop(t, fn.t, 0.32, 2.2);
      if (p <= 0) return;
      const k = fn.i - 2, f = S.features[fn.i];
      UI.phone(ctx, W / 2 + k * 300, 600 + Math.abs(k) * 40 + (1 - p) * 300, 660 * Math.min(1, p), (c, w, h) => UI.imageScreen(IMG[f.key], { statusBar: true, bg: C.bg })(c, w, h, t), t, { rot: k * 0.09 });
    });
    const cp = UI.fadeIn(t, T(7, 0.25), 0.3);
    UI.text(ctx, 'Totul într-o singură aplicație', W / 2, 150, { size: 64, weight: 800, align: 'center', color: C.ink, alpha: cp });
  }

  // ---------- 5. ADEVĂRURILE (după respirație) ----------
  function shotTruths(ctx, t) {
    ctx.fillStyle = C.g1; ctx.fillRect(0, 0, W, H);
    ctx.save(); ctx.translate(W / 2, H / 2); ctx.rotate((t - ev.drop) * 0.18);
    ctx.globalAlpha = 0.5 + 0.2 * pulse(t, ev.drop + Math.floor((t - ev.drop) / BEAT) * BEAT, 8);
    for (let i = 0; i < 24; i++) {
      ctx.fillStyle = i % 2 ? '#17664a' : '#11523a';
      const a0 = (i / 24) * Math.PI * 2, a1 = ((i + 1) / 24) * Math.PI * 2;
      ctx.beginPath(); ctx.moveTo(0, 0); ctx.lineTo(Math.cos(a0) * 2400, Math.sin(a0) * 2400); ctx.lineTo(Math.cos(a1) * 2400, Math.sin(a1) * 2400); ctx.fill();
    }
    ctx.restore();
    for (const c of S.confetti) {
      const a = t - ev.drop - c.d;
      if (a < 0 || a > 3) continue;
      const x = c.x * W + Math.sin(a * 2 + c.seed) * 40, y = -30 + a * 420;
      ctx.save(); ctx.translate(x, y); ctx.rotate(a * c.spin); ctx.scale(c.s, c.s * Math.abs(Math.cos(a * 3 + c.seed)));
      ctx.fillStyle = c.c; ctx.fillRect(-12, -7, 24, 14); ctx.restore();
    }
    S.truths.forEach((s, i) => {
      const p = UI.pop(t, s.t, 0.32, 2.4);
      if (p <= 0) return;
      const cx = W / 2 + (i - 1) * 590, cy = H / 2 + 10;
      ctx.save(); ctx.translate(cx, cy); ctx.rotate((i - 1) * 0.035); ctx.scale(p, p);
      UI.card(ctx, -265, -170, 530, 340, 40, { fill: C.bg });
      UI.text(ctx, s.big, 0, -10, { size: 70, weight: 800, align: 'center', color: i === 1 ? C.t1 : C.g1, maxW: 470 });
      UI.text(ctx, s.small, 0, 70, { size: 30, weight: 600, align: 'center', color: C.muted, maxW: 460 });
      ctx.restore();
    });
    const fl = 0.7 * Math.exp(-(t - ev.drop) * 10);
    if (fl > 0.01) { ctx.fillStyle = `rgba(255,252,240,${fl})`; ctx.fillRect(0, 0, W, H); }
  }

  // ---------- 6. FINAL ----------
  function shotEnd(ctx, t) {
    paper(ctx);
    const g = ctx.createRadialGradient(W / 2, 430, 40, W / 2, 430, 700);
    g.addColorStop(0, 'rgba(242,154,110,0.28)'); g.addColorStop(1, 'rgba(242,154,110,0)');
    ctx.fillStyle = g; ctx.fillRect(0, 0, W, H);
    const lp = UI.pop(t, ev.logo, 0.45, 1.8);
    if (lp > 0) {
      ctx.save(); ctx.translate(W / 2, 360); ctx.scale(lp, lp);
      ctx.fillStyle = C.g1; ctx.beginPath(); ctx.roundRect(-150, -150, 300, 300, 72); ctx.fill();
      logoMark(ctx, 0, 0, 190, { ring: 1, arc: 1, ell: 1, dot: 1 });
      ctx.restore();
    }
    const wp = UI.fadeIn(t, ev.logo + 0.15, 0.3);
    UI.text(ctx, 'LaTimp', W / 2, 640 + (1 - wp) * 20, { size: 120, weight: 800, align: 'center', alpha: wp, spacing: -2, color: C.ink });
    const words = S.tagline, size = 54, gap = UI.measure(ctx, ' ', size, 600);
    const total = words.reduce((a, w2) => a + UI.measure(ctx, w2.w, size, 600), 0) + gap * (words.length - 1);
    let x = W / 2 - total / 2;
    for (const w2 of words) {
      const a = UI.fadeIn(t, w2.t, 0.25);
      UI.text(ctx, w2.w, x, 730 + (1 - a) * 14, { size, weight: 600, color: C.g2, alpha: a });
      x += UI.measure(ctx, w2.w, size, 600) + gap;
    }
    const cp = UI.pop(t, S.cta, 0.35, 2);
    if (cp > 0) {
      ctx.save(); ctx.translate(W / 2, 860); ctx.scale(cp, cp);
      const label = 'Disponibilă pe Google Play', pw = UI.measure(ctx, label, 36, 800) + 72;
      UI.pill(ctx, -pw / 2, -37, label, { bg: C.t1, fg: '#ffffff', size: 36, h: 74, weight: 800 });
      ctx.restore();
    }
  }

  Studio.film({
    async init() {
      await Studio.loadFont('Jakarta', 'assets/plus-jakarta-sans.woff', '200 800');
      for (const f of S.features) IMG[f.key] = await Studio.loadImage(f.img);
    },
    draw(ctx, t) {
      if (t < ev.swoop) shotChaos(ctx, t);
      else if (t < ev.phoneIn) shotLogo(ctx, t);
      else if (t < T(7)) shotFeatures(ctx, t);
      else if (t < ev.breath[0]) shotBuild(ctx, t);
      else if (t < ev.drop) { shotBuild(ctx, ev.breath[0] - 0.001); ctx.fillStyle = 'rgba(17,82,58,0.4)'; ctx.fillRect(0, 0, W, H); }
      else if (t < ev.logo) shotTruths(ctx, t);
      else shotEnd(ctx, t);
      if (t >= ev.logo) { const fl = 0.8 * Math.exp(-(t - ev.logo) * 9); if (fl > 0.01) { ctx.fillStyle = `rgba(17,82,58,${fl})`; ctx.fillRect(0, 0, W, H); } }
      // intrarea telefonului: o perdea verde → hârtie, pe timpul tare
      if (t >= ev.phoneIn && t < ev.phoneIn + 0.3) { ctx.fillStyle = `rgba(17,82,58,${0.55 * (1 - (t - ev.phoneIn) / 0.3)})`; ctx.fillRect(0, 0, W, H); }
    },
    post: { paper: 0.18, vignette: 0.12, grain: 0.02 },
    fadeOut: 1.2,
  });
})();
