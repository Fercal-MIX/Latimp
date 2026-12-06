// LATIMP — film de prezentare pentru Google Play (16:9, ~25 s).
// Explicativ muzical: problema (prea multe de ținut minte) → sigla → cinci funcții, câte una pe măsură,
// fiecare cu gestul ei sincron → o respirație → trei adevăruri ștampilate pe bătăi → cartonul final.
// Tot ce se aude și tot ce se mișcă vine de aici (sursa unică de adevăr).
(function () {
  const node = typeof require !== 'undefined';
  const U = node ? require('./engine/util') : globalThis.U;
  const MU = node ? require('./engine/music') : globalThis.MUSIC;
  const { m, makeClock, placeBar, makeChords } = MU;

  const FPS = 30;
  const FORMAT = '16:9';
  const [W, H] = U.formatSize(FORMAT);
  const SAFE = U.safeArea(W, H);
  const clock = makeClock({ bpm: 104, offset: 0.4 });
  const { T, BEAT, BAR } = clock;
  const DURATION = T(10) + 2.2; // ≈ 25.7 s

  const S = {
    chaos: [0, T(1)], logo: [T(1), T(2)],
    agenda: [T(2), T(3)], auto: [T(3), T(4)], notif: [T(4), T(5)], ideas: [T(5), T(6)], gifts: [T(6), T(7)],
    build: [T(7), T(8)], truths: [T(8), T(9)], end: [T(9), DURATION],
  };

  // D major, luminos și liniștit: I – vi – IV – V, apoi IV – V – I la final
  const { chords, chordAt } = makeChords(clock, {
    D: { notes: ['F#3', 'A3', 'D4'], bass: 'D2' },
    Bm: { notes: ['F#3', 'B3', 'D4'], bass: 'B1' },
    G: { notes: ['G3', 'B3', 'D4'], bass: 'G1' },
    A: { notes: ['E3', 'A3', 'C#4'], bass: 'A1' },
    Asus: { notes: ['E3', 'A3', 'D4'], bass: 'A1' },
    Dadd9: { notes: ['F#3', 'A3', 'D4', 'E4'], bass: 'D2' },
  }, [
    [0, 0, 4, 'Bm'], [1, 0, 4, 'G'],
    [2, 0, 4, 'D'], [3, 0, 4, 'Bm'], [4, 0, 4, 'G'], [5, 0, 4, 'A'], [6, 0, 4, 'D'],
    [7, 0, 2, 'G'], [7, 2, 2, 'Asus'],
    [8, 0, 4, 'D'], [9, 0, 2, 'G'], [9, 2, 2, 'A'], [10, 0, 4, 'Dadd9'],
  ]);

  // ---------- CHAOS: câte un bilețel pe fiecare optime, notele urcă tot mai sus (tensiune) ----------
  const NOTES = [
    { text: 'ITP', sub: 'mașina', x: 0.20, y: 0.30, rot: -0.12, c: '#f29a6e' },
    { text: 'Netflix', sub: '59 lei', x: 0.76, y: 0.26, rot: 0.10, c: '#ffe08a' },
    { text: 'Ziua Anei', sub: 'cadou?', x: 0.15, y: 0.66, rot: 0.08, c: '#bfe3cf' },
    { text: 'Factura PPC', sub: 'scadentă', x: 0.74, y: 0.68, rot: -0.09, c: '#ffd0b8' },
    { text: 'RCA', sub: 'expiră', x: 0.34, y: 0.17, rot: 0.06, c: '#ffe08a' },
    { text: 'Rovinieta', sub: '?', x: 0.84, y: 0.44, rot: -0.05, c: '#bfe3cf' },
    { text: 'Revizie', sub: 'ulei', x: 0.62, y: 0.15, rot: 0.12, c: '#f29a6e' },
  ];
  const stickies = NOTES.map((n, i) => ({ ...n, i, t: T(0, 0.5 + i * 0.5), midi: m(['D5', 'E5', 'F#5', 'G5', 'A5', 'B5', 'C#6'][i]) }));

  // ---------- LOGO: bilețelele zboară în cerc; sigla se desenează pe bătăi ----------
  const ev = {
    swoop: T(1, 0), // toate bilețelele pleacă spre centru pe timpul tare
    ring: T(1, 0.5), // cercul se închide
    arc: T(1, 1), // arcul teracotă (un sfert de oră)
    ell: T(1, 1.5), // L-ul, ca acele ceasului
    dot: T(1, 2), // punctul: „gata”
    word: T(1, 2.5), // LaTimp
    phoneIn: T(2, 0),
    notif: T(4, 1), // notificarea coboară pe bătaia 2 (clopoțel)
    breath: [T(7, 3.5), T(8)], // o optime de liniște
    drop: T(8),
    logo: T(9),
  };

  // ---------- FUNCȚIILE: câte una pe măsură. Ecranul intră pe timpul tare, eticheta se ștampilează pe bătaia 3 ----------
  const FEATURES = [
    { key: 'agenda', img: 'assets/raw_agenda.png', n: '1', title: 'Toate termenele,', title2: 'într-un singur loc', chip: 'Netflix · în 2 zile', scroll: [0, 0.06] },
    { key: 'auto', img: 'assets/raw_auto.png', n: '2', title: 'Mașina, la zi:', title2: 'ITP, RCA, rovinietă', chip: 'RCA · expiră în 4 zile', scroll: [0, 0.10] },
    { key: 'notif', img: 'assets/raw_notif.png', n: '3', title: 'Te anunță la timp,', title2: 'la ora aleasă de tine', chip: 'cu 7 zile înainte', scroll: [0, 0.04] },
    { key: 'ideas', img: 'assets/raw_ideas.png', n: '4', title: 'Idei pentru', title2: 'timpul care îți rămâne', chip: 'Seară în doi', scroll: [0, 0.08] },
    { key: 'gifts', img: 'assets/raw_gifts.png', n: '5', title: 'Cadoul potrivit,', title2: 'mai repede', chip: 'Pentru Ana', scroll: [0, 0.10] },
  ];
  const features = FEATURES.map((f, i) => ({ ...f, i, t0: T(2 + i), stamp: T(2 + i, 2), midi: m(['A5', 'F#5', 'D6', 'E6', 'A5'][i]) }));

  // BUILD (măsura 7): cele cinci ecrane se așază în evantai, câte unul pe optime, cu un riser dedesubt
  const fan = FEATURES.map((f, i) => ({ i, t: T(7, i * 0.5), midi: m(['D5', 'F#5', 'A5', 'D6', 'F#6'][i]) }));

  // TRUTHS (după respirație): trei adevăruri ștampilate pe bătăile 1, 2, 3
  const truths = [
    { t: T(8, 0), big: 'Nimic uitat', small: 'te anunță la timp, de fiecare dată', midi: m('D5') },
    { t: T(8, 1), big: 'Mai puțin stres', small: 'tu trăiești, LaTimp ține minte', midi: m('F#5') },
    { t: T(8, 2), big: 'Timp liber', small: 'și idei pentru ce faci cu el', midi: m('A5') },
  ];

  // END: sigla, numele, sloganul pe optimi, apoi îndemnul
  const tagline = [{ w: 'Ține', t: T(9, 1) }, { w: 'la zi', t: T(9, 1.5) }, { w: 'ce contează.', t: T(9, 2) }];
  const cta = T(9, 3);

  // cârligul melodic (8 optimi: [notă, început, durată])
  const HK = {
    a: [['F#5', 0, 1], ['A5', 1, 1], ['D6', 2, 2], ['C#6', 4, 1], ['A5', 5, 1], ['B5', 6, 2]],
    b: [['G5', 0, 1], ['B5', 1, 1], ['D6', 2, 2], ['E6', 4, 1], ['D6', 5, 1], ['A5', 6, 2]],
  };
  const musicbox = [...placeBar(clock, HK.b, 1)]; // sub sigla care se desenează
  const dropHook = [...placeBar(clock, HK.a, 8), ...placeBar(clock, HK.b, 9)];

  const confetti = [];
  { const r = U.mulberry32(104); for (let i = 0; i < 60; i++) confetti.push({ x: r(), d: r() * 0.5, s: 0.6 + r() * 0.8, spin: (r() - 0.5) * 8, c: r() < 0.5 ? '#f29a6e' : r() < 0.5 ? '#1c7752' : '#ffe08a', seed: i }); }

  const markers = {
    chaos: T(0),
    swoop: { t: ev.swoop, sync: 'av' },
    dot: ev.dot,
    agenda: { t: T(2), sync: 'av' },
    auto: T(3),
    notif: ev.notif,
    ideas: T(5),
    gifts: T(6),
    build: T(7),
    breath: ev.breath[0],
    drop: { t: ev.drop, sync: 'av' },
    logo: { t: ev.logo, sync: 'av' },
  };

  const SCORE = {
    FPS, FORMAT, W, H, SAFE, DURATION, clock, T, BEAT, BAR, S, m, chords, chordAt, HK, ev, markers,
    stickies, features, fan, truths, tagline, cta, musicbox, dropHook, confetti,
  };
  if (node) module.exports = SCORE; else globalThis.SCORE = SCORE;
})();
