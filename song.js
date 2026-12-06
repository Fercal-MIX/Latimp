// MUZICA — fiecare sunet vine dintr-un eveniment din score.js.   node song.js   (STEMS=1 scrie pistele)
const path = require('path');
const { SR, Bus, reverb, pingpong } = require('./engine/audio/dsp');
const I = require('./engine/audio/instruments');
const MIX = require('./engine/audio/mix');
const { mtof } = require('./engine/music');
const sc = require('./score');
const { T, BEAT, DURATION, m, ev, clock } = sc;

const N = Math.ceil(DURATION * SR);
const bus = () => new Bus(N);
const drums = bus(), bass = bus(), pad = bus(), keys = bus(), lead = bus(), brass = bus(), fx = bus();
const verb = bus(), dly = bus();
const pan = (x) => Math.max(-1, Math.min(1, x));
const inBreath = (t) => t >= ev.breath[0] && t < ev.breath[1];

// ---------- tobe: shaker în haos, groove ușor în funcții, plin după respirație ----------
const K = I.kick({ tail: 0.24 }), CL = I.clap(), SN = I.snare(), HC = [I.hat(false, 11), I.hat(false, 12)], HO = I.hat(true, 14), CR = I.crash(18);
const SH = [I.shaker(1, 15), I.shaker(0.6, 16)];
const kicks = [];
clock.eachStep(0, 10, 16, (t, b, s) => {
  if (inBreath(t)) return;
  const full = b >= 8 && b < 10, groove = b >= 2 && b < 8;
  if (b < 2) { if (s % 2 === 0) drums.addMono(SH[s % 4 === 0 ? 1 : 0], t, b === 0 ? 0.1 : 0.14, 0.3); return; }
  if (full ? s % 4 === 0 : (s === 0 || s === 6 || s === 8)) { drums.addMono(K, t, full ? 0.9 : 0.62); kicks.push(t); }
  if (s % 8 === 4) { drums.addMono(CL, t, full ? 0.55 : 0.36); verb.addMono(CL, t, 0.2); if (full) drums.addMono(SN, t, 0.2); }
  if (full) { drums.addMono(HC[s % 2], t, s % 2 ? 0.2 : 0.11, -0.3); if (s % 4 === 2) drums.addMono(HO, t, 0.1, 0.3); }
  else if (groove && s % 2 === 0) drums.addMono(SH[s % 4 === 0 ? 1 : 0], t, 0.13, 0.35);
});
// rulou în măsura 7 care se oprește cu o bătaie înainte de respirație (nu estompează lovitura)
for (let i = 0; i < 8; i++) drums.addMono(SN, T(7, 1.5) + i * BEAT / 4, 0.1 + i * 0.03, 0.05);
drums.addMono(CR, ev.drop, 0.45, -0.2);
drums.addMono(CR, ev.logo, 0.3, 0.2);

// ---------- bas ----------
clock.eachStep(2, 10, 8, (t, b, s) => {
  if (inBreath(t)) return;
  const c = sc.chordAt(t);
  if (!c) return;
  const R = c.bass + 12;
  if (b >= 8) bass.addMono(I.bass(s % 2 ? R + 12 : R, BEAT / 2 * 0.8, { sub: 0.8 }), t, 0.55);
  else if (s === 0 || s === 3 || s === 4 || s === 6) bass.addMono(I.bass(s === 4 ? R + 7 : R, BEAT / 2 * (s === 0 ? 1.5 : 0.8)), t, 0.48);
});
bass.addMono(I.bass(m('D2'), 2.2, { bright: 0.3, sub: 1 }), T(10), 0.5);

// ---------- pad ----------
for (const c of sc.chords) {
  const t1 = c.t0 < ev.breath[0] && c.t1 > ev.breath[0] ? ev.breath[0] : c.t1;
  const opts = c.t0 >= ev.drop && c.t0 < T(10) ? { cutoff: 2400, attack: 0.05 } : { cutoff: 1100, attack: 0.35, release: 1.4 };
  for (const n of c.notes) { const { L, R } = I.padNote(n, t1 - c.t0 + (c.t0 >= T(10) ? 1.6 : 0), opts); pad.addStereo(L, R, c.t0, c.t0 < T(1) ? 0.05 : 0.08); }
}

// ---------- HAOS: fiecare bilețel = o notă de marimba care urcă + un foșnet de hârtie ----------
for (const s of sc.stickies) {
  const mr = I.marimba(s.midi, { decay: 0.5 });
  keys.addMono(mr, s.t, 0.34, pan(s.x * 2 - 1)); verb.addMono(mr, s.t, 0.1);
  fx.addMono(I.paperFwip(0.9 + s.i * 0.05, 3 + s.i), s.t - 0.02, 0.12, pan(s.x * 2 - 1));
}

// ---------- SIGLA: bilețelele zboară (whoosh), cercul, arcul, L-ul, punctul: câte un clopoțel ----------
fx.addMono(I.noiseSweep(0.4, 4500, 600, { q: 0.9, pink: true }), ev.swoop - 0.05, 0.3);
fx.addMono(I.thud(90, 0.08), ev.swoop, 0.45);
for (const [i, tt] of [ev.ring, ev.arc, ev.ell, ev.dot].entries()) {
  const b = I.bell(mtof(m(['A5', 'D6', 'F#6', 'A6'][i])), 0.9, 1.3, 3.5);
  keys.addMono(b, tt, 0.07, pan(-0.3 + i * 0.2)); verb.addMono(b, tt, 0.08);
}
fx.addMono(I.pop(1400, 33), ev.dot, 0.22);
for (const n of sc.musicbox) { const mb = I.musicBox(n.midi); keys.addMono(mb, n.t, 0.12, 0.15); verb.addMono(mb, n.t, 0.12); dly.addMono(mb, n.t, 0.05); }

// ---------- FUNCȚIILE: ecranul intră cu o notă de chitară, eticheta se ștampilează cu un pop ----------
for (const f of sc.features) {
  fx.addMono(I.noiseSweep(0.22, 900, 3800, { q: 0.8, pink: true }), f.t0 - 0.12, 0.13, 0.3);
  const g = I.guitar(f.midi, 0.7, { bright: 0.6, seed: 10 + f.i });
  lead.addMono(g, f.t0, 0.5, pan(0.25)); verb.addMono(g, f.t0, 0.12); dly.addMono(g, f.t0, 0.05);
  fx.addMono(I.pop(1700 + f.i * 200, 40 + f.i), f.stamp, 0.2, 0.25);
  const e = I.epiano(f.midi - 12, 0.4); keys.addMono(e, f.stamp, 0.14, 0.25);
}
// notificarea: clopoțel dublu, ca pe telefon
for (const [i, f] of ['A6', 'D7'].entries()) { const b = I.bell(mtof(m(f)), 0.7, 1.4, 4); keys.addMono(b, ev.notif + i * 0.09, 0.12, 0.35); verb.addMono(b, ev.notif, 0.06); }

// ---------- CONSTRUCȚIA: ecranele în evantai, o notă pe optime, riser până la respirație ----------
for (const f of sc.fan) { const mr = I.marimba(f.midi, { decay: 0.45 }); keys.addMono(mr, f.t, 0.3, pan(-0.4 + f.i * 0.2)); verb.addMono(mr, f.t, 0.1); }
fx.addMono(I.noiseSweep(ev.breath[0] - T(7, 0.5), 300, 7000, { q: 0.9, shape: (x) => x * x, pink: true }), T(7, 0.5), 0.32);

// ---------- LOVITURA: trei adevăruri, câte un acord de alamă pe bătaie; cârligul pe chitară + alamă ----------
fx.addMono(I.subBoom(1.8), ev.drop, 0.6);
fx.addMono(I.thud(85, 0.09), ev.drop, 0.55);
for (const n of sc.dropHook) {
  const g = I.guitar(n.midi, n.dur, { bright: 0.7, seed: 40 });
  lead.addMono(g, n.t, 0.36, 0.15);
  const a = I.brassNote(n.midi, n.dur * 0.9);
  brass.addStereo(a.L, a.R, n.t, 0.16); verb.addStereo(a.L, a.R, n.t, 0.06); dly.addStereo(a.L, a.R, n.t, 0.03);
}
for (const s of sc.truths) { const st = I.brassNote(s.midi - 12, 0.3, { stab: true }); brass.addStereo(st.L, st.R, s.t, 0.38); fx.addMono(I.pop(900, 80 + s.t), s.t, 0.2); }

// ---------- FINAL: clopoței pentru siglă, sloganul pe cutia muzicală, acordul final ----------
for (const [i, f] of ['D6', 'F#6', 'A6', 'D7'].entries()) keys.addMono(I.bell(mtof(m(f)), 1.4, 1.6, 3.5), ev.logo + i * 0.06, 0.07, pan(-0.3 + i * 0.2));
for (const f of ['D3', 'F#3', 'A3', 'D4']) { const a = I.brassNote(m(f), BEAT * 1.5); brass.addStereo(a.L, a.R, ev.logo, 0.12); }
for (const [i, w] of sc.tagline.entries()) { const mb = I.musicBox(m(['A5', 'B5', 'D6'][i])); keys.addMono(mb, w.t, 0.15); verb.addMono(mb, w.t, 0.12); }
fx.addMono(I.pop(1500, 90), sc.cta, 0.22);
{ const mb = I.musicBox(m('D6'), { decay: 2.2 }); keys.addMono(mb, T(10), 0.16); verb.addMono(mb, T(10), 0.2); }

// ---------- mixaj ----------
MIX.sidechain([pad, bass], kicks.filter((t) => t >= ev.drop && t < T(10)));
const stems = {
  drums, bass, pad, keys, lead, brass, fx,
  verb: reverb(verb, { room: 0.82, damp: 0.35 }),
  dly: pingpong(dly, BEAT * 0.75, 0.35, 3500),
};
const GAIN = { drums: 0.42, bass: 0.7, pad: 2.3, keys: 1.0, lead: 3.2, brass: 1.7, fx: 0.8, verb: 1, dly: 1 };
const out = path.join(__dirname, 'out');
const mix = MIX.mixdown(stems, GAIN, { stemDir: process.env.STEMS ? out : null });
MIX.highpass(mix, 22);
MIX.gate(mix, ev.breath[0], ev.breath[1]);
MIX.fadeOut(mix, DURATION - 1.4, DURATION);
const M = MIX.master(mix, parseFloat(process.env.DRIVE || '0.8'), undefined, { lufs: process.env.LUFS ? parseFloat(process.env.LUFS) : null });
MIX.writeWav(path.join(out, 'music.wav'), mix);
console.log(`wrote out/music.wav (${DURATION.toFixed(2)}s${M.lufs !== undefined ? `, ${M.lufs.toFixed(1)} LUFS at drive ${M.drive.toFixed(2)}` : ''})`);
