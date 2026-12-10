/* =====================================================================
   Alcove — game frontend UI.
   Simple by design: three layouts (Spotlight, Covers, Library) over one set of pages,
   controls and features. Native side: window.OdinBridge (see OdinBridge.kt).
   ===================================================================== */
(() => {
  'use strict';

  // ------------------------------------------------------------------ basics
  const B = window.OdinBridge || mockBridge();
  const call = (fn, ...a) => { try { return B[fn] ? B[fn](...a) : undefined; } catch (e) { console.error(fn, e); } };
  const parse = (s, d) => { try { return s ? JSON.parse(s) : d; } catch { return d; } };
  const $ = (s, r = document) => r.querySelector(s);
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
  const debounce = (f, ms) => { let t; return (...a) => { clearTimeout(t); t = setTimeout(() => f(...a), ms); }; };
  const rem = () => parseFloat(getComputedStyle(document.documentElement).fontSize);
  function h(tag, attrs, ...kids) {
    const [t, ...cls] = tag.split('.');
    const e = document.createElement(t || 'div');
    if (cls.length) e.className = cls.join(' ');
    if (attrs) for (const k in attrs) {
      const v = attrs[k]; if (v == null || v === false) continue;
      if (k === 'style') for (const sk in v) sk.startsWith('--') ? e.style.setProperty(sk, v[sk]) : (e.style[sk] = v[sk]);
      else if (k === 'class') e.className = (e.className + ' ' + v).trim();
      else if (k === 'text') e.textContent = v;
      else if (k === 'html') e.innerHTML = v;
      else if (k.startsWith('on')) e[k] = v;
      else e.setAttribute(k, v === true ? '' : v);
    }
    for (const c of kids.flat(Infinity)) if (c != null && c !== false) e.append(c instanceof Node ? c : document.createTextNode(c));
    return e;
  }
  const put = (el, ...kids) => { el.replaceChildren(...kids.flat(Infinity).filter(c => c != null && c !== false)); return el; };
  // Line icons (24×24, stroke = currentColor)
  const ICONS = {
    play: '<path d="M8 5.5v13l10.5-6.5z" fill="currentColor" stroke="none"/>',
    star: '<path d="m12 3.5 2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8L3.5 9.7l5.9-.9z"/>',
    starOn: '<path d="m12 3.5 2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8L3.5 9.7l5.9-.9z" fill="currentColor"/>',
    info: '<circle cx="12" cy="12" r="8.5"/><path d="M12 11v5.5M12 7.6v.1"/>',
    pad: '<path d="M7 8h10a4 4 0 0 1 4 4v2.5a2.5 2.5 0 0 1-4.4 1.6L15 14H9l-1.6 2.1A2.5 2.5 0 0 1 3 14.5V12a4 4 0 0 1 4-4z"/><path d="M8 10.5v3M6.5 12h3M15.5 11.5h.1M17.5 13h.1"/>',
    link: '<path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1"/><path d="M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"/>',
    image: '<rect x="3.5" y="4.5" width="17" height="15" rx="2.5"/><circle cx="9" cy="10" r="1.6"/><path d="m20.5 16-5-5-9 8.5"/>',
    pencil: '<path d="M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16z"/><path d="m13.5 6.5 4 4"/>',
    refresh: '<path d="M20 11a8 8 0 0 0-14.6-4.4L4 8M4 4v4h4M4 13a8 8 0 0 0 14.6 4.4L20 16M20 20v-4h-4"/>',
    clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
    eyeOff: '<path d="M3 3l18 18M10.6 6.1A9.7 9.7 0 0 1 12 6c5.5 0 9 6 9 6a15.7 15.7 0 0 1-2.6 3.3M6.6 6.6C4.3 8.1 3 12 3 12s3.5 6 9 6a9 9 0 0 0 4.4-1.1"/><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2"/>',
    appInfo: '<rect x="4" y="4" width="16" height="16" rx="4"/><path d="M12 11v5M12 8v.1"/>',
    store: '<path d="M5 8h14l-1 11H6z"/><path d="M9 8a3 3 0 0 1 6 0"/>',
    folder: '<path d="M3.5 7.5a2 2 0 0 1 2-2h4l2 2.5h7a2 2 0 0 1 2 2v7.5a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z"/>',
    up: '<path d="M12 19V6M6.5 11.5 12 6l5.5 5.5"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    scan: '<circle cx="11" cy="11" r="6.5"/><path d="m20 20-4.2-4.2"/>',
    palette: '<path d="M12 3.5a8.5 8.5 0 1 0 0 17c1.2 0 1.7-.9 1.4-1.8-.4-1.2.3-2.2 1.6-2.2h1.8a3.7 3.7 0 0 0 3.7-3.7C20.5 7.5 16.7 3.5 12 3.5z"/><circle cx="7.8" cy="11" r="1.1"/><circle cx="10.5" cy="7.5" r="1.1"/><circle cx="15" cy="7.8" r="1.1"/>',
    gear: '<circle cx="12" cy="12" r="3"/><path d="M12 2.8v2.4M12 18.8v2.4M2.8 12h2.4M18.8 12h2.4M5.5 5.5l1.7 1.7M16.8 16.8l1.7 1.7M5.5 18.5l1.7-1.7M16.8 7.2l1.7-1.7"/>',
    chev: '<path d="m9.5 6 6 6-6 6"/>',
    chip: '<rect x="6" y="6" width="12" height="12" rx="2"/><path d="M9.5 2.5v3.5M14.5 2.5v3.5M9.5 18v3.5M14.5 18v3.5M2.5 9.5H6M2.5 14.5H6M18 9.5h3.5M18 14.5h3.5"/>',
    disc: '<circle cx="12" cy="12" r="8.5"/><circle cx="12" cy="12" r="2.2"/><path d="M12 3.5a8.5 8.5 0 0 1 8.5 8.5"/>',
    trash: '<path d="M4.5 7h15M9.5 7V5a1.5 1.5 0 0 1 1.5-1.5h2A1.5 1.5 0 0 1 14.5 5v2M6.5 7l.9 11.6A2 2 0 0 0 9.4 20.5h5.2a2 2 0 0 0 2-1.9L17.5 7M10 11v5.5M14 11v5.5"/>',
    close: '<path d="M6.5 6.5l11 11M17.5 6.5l-11 11"/>',
    trophy: '<path d="M8 4h8v5.5a4 4 0 0 1-8 0z"/><path d="M8 6H5.5a2.5 2.5 0 0 0 2.6 3.6M16 6h2.5a2.5 2.5 0 0 1-2.6 3.6M12 13.5V17M8.5 20.5h7l-.7-3.5H9.2z"/>',
    user: '<circle cx="12" cy="8.5" r="3.6"/><path d="M4.8 20a7.2 7.2 0 0 1 14.4 0"/>',
    sort: '<path d="M7 5v14M3.5 15.5 7 19l3.5-3.5M13 7h7.5M13 12h5.5M13 17h3.5"/>',
    dice: '<rect x="4" y="4" width="16" height="16" rx="3.5"/><circle cx="8.6" cy="8.6" r="1.1" fill="currentColor"/><circle cx="15.4" cy="15.4" r="1.1" fill="currentColor"/><circle cx="12" cy="12" r="1.1" fill="currentColor"/><circle cx="15.4" cy="8.6" r="1.1" fill="currentColor"/><circle cx="8.6" cy="15.4" r="1.1" fill="currentColor"/>',
    save: '<path d="M5 4.5h11l3.5 3.5v11.5H5z"/><path d="M8.5 4.5v4.5h6V4.5M8.5 19.5v-5.5h7v5.5"/>',
    grid: '<rect x="4" y="4" width="6.5" height="6.5" rx="1.6"/><rect x="13.5" y="4" width="6.5" height="6.5" rx="1.6"/><rect x="4" y="13.5" width="6.5" height="6.5" rx="1.6"/><rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.6"/>',
  };
  const ic = (name, cls = 'ic') => h('i', { class: cls, html: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">${ICONS[name] || ''}</svg>` });
  // Images at the size they're shown: the app resizes and caches them natively (/_img/<px>/<path>).
  // Remote, data and icon URLs are left alone. Sizes are in device pixels.
  const sized = (u, px) => !u || location.protocol === 'file:' || /^(https?:|data:|blob:|_icon\/|_img\/|\.)/.test(u) ? u : `_img/${px}/${u.split('?')[0]}`;
  /** Touch: hold ~0.5 s to run onHold (with a haptic tap); a normal tap runs onTap. Never both. */
  function holdable(el, onTap, onHold) {
    let t = 0, held = false, sx = 0, sy = 0;
    const cancel = () => { clearTimeout(t); t = 0; };
    el.addEventListener('pointerdown', e => { held = false; sx = e.clientX; sy = e.clientY; cancel(); t = setTimeout(() => { held = true; t = 0; call('haptic', 'heavy'); Touch.swallow(); onHold(); }, 480); });
    el.addEventListener('pointermove', e => { if (t && Math.hypot(e.clientX - sx, e.clientY - sy) > 12) cancel(); });
    el.addEventListener('pointerup', cancel); el.addEventListener('pointercancel', cancel); el.addEventListener('pointerleave', cancel);
    el.addEventListener('contextmenu', e => e.preventDefault());
    el.onclick = e => { if (held) { held = false; e.preventDefault(); return; } onTap(e); };
  }
  const cssUrl = u => `url("${String(u).replace(/"/g, '%22')}")`;
  const dur = s => { const m = Math.round((s || 0) / 60); return m < 60 ? `${m} min` : m < 600 ? `${Math.floor(m / 60)} h ${m % 60 ? (m % 60) + ' min' : ''}`.trim() : `${Math.round(m / 60)} h`; };
  const ago = t => { const d = (Date.now() - t) / 1000; if (d < 3600) return `${Math.max(1, Math.round(d / 60))} min ago`; if (d < 86400) return `${Math.round(d / 3600)} h ago`;
    const n = Math.round(d / 86400); return n === 1 ? 'yesterday' : n < 30 ? `${n} days ago` : new Date(t).toLocaleDateString(); };
  const hue = s => { let x = 0; for (const c of String(s)) x = (x * 31 + c.charCodeAt(0)) % 360; return x; };
  function toast(msg, ms = 2400) { const t = $('#toast'); t.textContent = msg; t.classList.add('on'); clearTimeout(toast.t); toast.t = setTimeout(() => t.classList.remove('on'), ms); }
  const haptic = (kind, rep) => { if (S.settings.haptics) call('haptic', kind || 'tick'); Sound.play(kind || 'tick', rep); };

  /** Real spring curves for CSS: the step response of a damped spring, sampled into linear(). */
  function springCurve(zeta) {
    const w = 6.4 / zeta, wd = w * Math.sqrt(1 - zeta * zeta), pts = [];
    for (let k = 0; k <= 48; k++) { const t = k / 48; pts.push((1 - Math.exp(-zeta * w * t) * (Math.cos(wd * t) + zeta / Math.sqrt(1 - zeta * zeta) * Math.sin(wd * t))).toFixed(4)); }
    pts[48] = '1'; return `linear(${pts.join(', ')})`;
  }
  function installSprings() {
    if (!CSS.supports('transition-timing-function', 'linear(0, 1)')) return;
    const r = document.documentElement.style;
    r.setProperty('--spring', springCurve(.62));        // lively: a touch of overshoot
    r.setProperty('--spring-soft', springCurve(.86));   // calm: settles without bounce
  }

  /** The selected game's dominant color, pulled from its art; tints glows and shadows. */
  /** Skimming: a direction is held and steps are repeating. Anything that repaints a lot per step (the focus sheen, the
   *  colour glow) waits until you stop on a game, so fast scrolling only moves already-drawn layers. */
  // MOTION. Anything that scrolls (rows, grids, lists, the Index drum) moves on a critically damped spring stepped once
  // per frame, not on CSS transitions. A transition restarts its curve on every step, so a held direction moves in
  // surges; the spring keeps its speed when the target moves again, so it glides at an even pace at 60 Hz and 120 Hz
  // alike. One shared requestAnimationFrame loop runs only while something is moving.
  const Springs = (() => {
    const live = new Set(); let raf = 0, last = 0;
    function frame(now) {
      raf = 0; const dt = Math.min(.05, last ? (now - last) / 1000 : 1 / 60); last = now;
      for (const sp of live) if (sp.tick(dt)) live.delete(sp);
      if (live.size) raf = requestAnimationFrame(frame); else last = 0;
    }
    // n numbers moving toward their targets; apply(p) draws them. eps: close enough to stop (in the numbers' units).
    function make(n, apply, eps = .3, w = 20) {
      const p = new Float64Array(n), v = new Float64Array(n), t = new Float64Array(n); let init = false;
      const sp = {
        p, t, get moving() { return live.has(sp); },
        tick(dt) {
          const e = Math.exp(-w * dt); let done = true;
          for (let j = 0; j < n; j++) {
            const x = p[j] - t[j], q = v[j] + w * x;
            p[j] = t[j] + (x + q * dt) * e; v[j] = (v[j] - w * q * dt) * e;
            if (Math.abs(p[j] - t[j]) > eps || Math.abs(v[j]) > eps * 10) done = false;
          }
          if (done) { p.set(t); v.fill(0); }
          apply(p); return done;
        },
        to(vals, snap) {
          for (let j = 0; j < n; j++) t[j] = vals[j];
          if (snap || !init || S.settings.reduceMotion) { init = true; p.set(t); v.fill(0); live.delete(sp); apply(p); return; }
          live.add(sp); if (!raf) { last = 0; raf = requestAnimationFrame(frame); }
        },
      };
      return sp;
    }
    return { make };
  })();
  // slide an element to (x, y) px. The first call places it without moving.
  function glide(el, x, y = 0, snap) {
    if (!el._sp) {
      el.style.transition = 'none';
      el._sp = Springs.make(2, p => { const tf = `translate3d(${p[0].toFixed(1)}px,${p[1].toFixed(1)}px,0)`; if (el._tf !== tf) { el._tf = tf; el.style.transform = tf; } });
    }
    el._sp.to([x, y], snap);
  }

  const Skim = (() => {
    let on = false, t; const after = [];
    return {
      get on() { return on; },
      // rep: a held direction repeating. dir: any direction. A quick let-go-and-push-again (the stick springing back
      // between pushes) still counts as one skim, so the wait is half a second; any other button ends it at once.
      step(rep, dir) {
        clearTimeout(t);
        const end = () => { on = false; document.body.classList.remove('skim'); after.splice(0).forEach(f => f()); };
        if (!dir) { if (on) end(); return; }
        if (rep && !on) { on = true; document.body.classList.add('skim'); }
        if (on) t = setTimeout(end, 500);
      },
      later(f) { if (on) after.push(f); else f(); },
    };
  })();
  const Amb = (() => {
    const cache = new Map(); let want = '', parked = false;
    const vivid = ([r, g, b]) => {
      r /= 255; g /= 255; b /= 255; const mx = Math.max(r, g, b), mn = Math.min(r, g, b); let h = 0, sat = 0; const l = (mx + mn) / 2;
      if (mx !== mn) { const d = mx - mn; sat = l > .5 ? d / (2 - mx - mn) : d / (mx + mn); h = mx === r ? (g - b) / d + (g < b ? 6 : 0) : mx === g ? (b - r) / d + 2 : (r - g) / d + 4; h /= 6; }
      const S2 = Math.max(sat, .5), L2 = clamp(l, .46, .6), q = L2 < .5 ? L2 * (1 + S2) : L2 + S2 - L2 * S2, p2 = 2 * L2 - q;
      const f = t => { t = (t + 1) % 1; return t < 1 / 6 ? p2 + (q - p2) * 6 * t : t < .5 ? q : t < 2 / 3 ? p2 + (q - p2) * (2 / 3 - t) * 6 : p2; };
      return [f(h + 1 / 3), f(h), f(h - 1 / 3)].map(v => Math.round(v * 255));
    };
    const apply = c => document.documentElement.style.setProperty('--amb', c.join(','));
    return {
      set(url) {
        if (!url) return; want = url;
        if (Skim.on) { if (!parked) { parked = true; Skim.later(() => { parked = false; Amb.set(want); }); } return; }
        if (cache.has(url)) { const c = cache.get(url); if (c) apply(c); return; }
        const img = new Image(); if (/^https?:/.test(url) && !url.startsWith(location.origin)) img.crossOrigin = 'anonymous';
        img.onload = () => {
          let col = null;
          try {
            const cv = document.createElement('canvas'); cv.width = cv.height = 16; const g = cv.getContext('2d', { willReadFrequently: true });
            g.drawImage(img, 0, 0, 16, 16); const d = g.getImageData(0, 0, 16, 16).data; let r = 0, gg = 0, b = 0, n = 0;
            for (let i = 0; i < d.length; i += 4) { const mx = Math.max(d[i], d[i + 1], d[i + 2]), mn = Math.min(d[i], d[i + 1], d[i + 2]), w = 1 + (mx - mn) / 24 + (mx > 40 ? 1 : 0); r += d[i] * w; gg += d[i + 1] * w; b += d[i + 2] * w; n += w; }
            col = vivid([r / n, gg / n, b / n]);
          } catch { col = null; }
          cache.set(url, col); if (col && want === url) apply(col);
        };
        img.onerror = () => cache.set(url, null);
        img.src = url;
      },
    };
  })();

  /** Quiet, short UI sounds (synthesized, no files). Off in Settings › Look & feel. */
  /** UI sounds: one designed family (tools/make_sounds.py renders them into sounds/*.wav).
   *  Decoded once, played through a single gain. The audio device is let go 2 s after the last sound. */
  const Sound = (() => {
    const NAMES = ['move', 'select', 'back', 'tab', 'open', 'toggle', 'heavy', 'error', 'launch', 'return'];
    const ALIAS = { tick: 'move', click: 'select' };
    const LEVEL = { move: .55, select: .8, back: .75, tab: .7, open: .7, toggle: .7, heavy: .8, error: .8, launch: 1, return: .9 };
    let ctx, out, loading, idle, lastMove = 0, pack = '';
    let buf = {};
    const style = () => soundStyles().some(x => x[0] === S.settings.soundStyle) ? S.settings.soundStyle : 'soft';
    // a built-in style is a folder of <name>.wav; your own folder can use any audio type and leave sounds out (Tactile fills in)
    function urlFor(n) {
      const files = (customSounds()[pack] || null), dir = `sounds/${encodeURIComponent(pack)}/`;
      if (!files) return `${dir}${n}.wav`;
      const f = files.find(x => x.replace(/\.[^.]+$/, '').toLowerCase() === n);
      return f ? dir + encodeURIComponent(f) : `sounds/soft/${n}.wav`;
    }
    function load() {
      if (loading && pack === style()) return loading;
      pack = style(); buf = {};
      if (!ctx) { ctx = new AudioContext(); out = ctx.createGain(); out.gain.value = .9; out.connect(ctx.destination); }
      const into = buf;
      loading = Promise.all(NAMES.map(n => fetch(urlFor(n)).then(r => r.arrayBuffer()).then(a => ctx.decodeAudioData(a)).then(b => { into[n] = b; }).catch(() => { })));
      return loading.then(rest);
    }
    const rest = () => { clearTimeout(idle); idle = setTimeout(() => { if (ctx && ctx.state === 'running') ctx.suspend(); }, 2000); };
    return {
      preload() { if (S.settings.sounds) load(); },
      /** Just picked a style in Settings: a few steps and a select, so you hear what it's like to use. */
      preview() { load().then(() => [0, 140, 280, 520].forEach((t, k) => setTimeout(() => this.play(k < 3 ? 'move' : 'select'), t))); },
      play(k, rep) {
        k = ALIAS[k] || k;
        if (!S.settings.sounds || !NAMES.includes(k)) return;
        try {
          if (!loading || pack !== style()) { load(); return; }
          const b = buf[k]; if (!b) return;
          const now = performance.now();
          if (k === 'move') { if (now - lastMove < 38) return; lastMove = now; }   // fast scrolling: a steady patter, not a buzz
          if (ctx.state === 'suspended') ctx.resume();
          const src = ctx.createBufferSource(), g = ctx.createGain();
          src.buffer = b;
          if (k === 'move') src.playbackRate.value = .96 + Math.random() * .08;   // no two taps identical
          g.gain.value = LEVEL[k] * (k === 'move' && rep ? .7 : 1);
          src.connect(g).connect(out); src.start();
          rest();
        } catch { }
      },
    };
  })();

  // ------------------------------------------------------------------ settings
  const SOUND_STYLES = [['soft', 'Soft', 'Round little pops, playful and light'], ['tactile', 'Tactile', 'Muted, physical clicks, like a good button'],
    ['retro', 'Retro', 'Warm chip blips with a jingle when a game starts']];
  /** Your own styles: any other folder in Alcove › sounds that has audio in it (read again each time Settings opens). */
  let customCache = null;
  const customSounds = (fresh) => {
    if (!customCache || fresh) {
      const all = parse(call('listSounds'), {}) || {}; customCache = {};
      for (const k in all) if (!SOUND_STYLES.some(x => x[0] === k) && Array.isArray(all[k]) && all[k].length) customCache[k] = all[k];
    }
    return customCache;
  };
  const NAMES_ALL = ['move', 'select', 'back', 'tab', 'open', 'toggle', 'heavy', 'error', 'launch', 'return'];
  const soundStyles = () => [...SOUND_STYLES, ...Object.keys(customSounds()).map(k => {
    const have = NAMES_ALL.filter(n => customSounds()[k].some(f => f.replace(/\.[^.]+$/, '').toLowerCase() === n)).length;
    return [k, k, `Your sounds from Alcove › sounds › ${k}` + (have < NAMES_ALL.length ? ` (${have} of ${NAMES_ALL.length}; the rest are Soft)` : '')];
  })];
  const LAYOUTS = {
    spotlight: { name: 'Spotlight', desc: 'The selected game fills the screen, with a row of games below.' },
    covers: { name: 'Covers', desc: 'One box at a time, big and centered.' },
    library: { name: 'Library', desc: 'A sidebar and a grid. Everything at a glance.' },
    calm: { name: 'Calm', desc: 'A quiet row of boxes on the colours of the game you’re on.' },
    index: { name: 'Index', desc: 'Titles set large, like the index of a book. The box rests beside them.' },
  };
  const DEFAULTS = {
    v: 7, onboarded: false, launchScreen: true, layout: 'covers', uiSize: 1.15, appIconSize: 'm', background: 'art', artBackground: true, haptics: true, sounds: true, soundStyle: 'soft', swapAB: false, reduceMotion: false, lowPower: 'auto',
    romFolders: [], ignoredFolders: [], autoScan: true, autoScrape: true, scrapeKinds: ['boxart', 'logo', 'snap', 'hero', 'grid', 'fanart'],
    hidePortRoms: true, hideDupes: true, sort: 'auto', autoSaveBackup: true, backupStates: false, sessionNote: true, portLinks: {}, platformEmulator: {}, hiddenPlatforms: ['apps'], drivers: [],
  };
  const S = { settings: { ...DEFAULTS }, platforms: [], pmap: {}, items: [], byId: new Map(), emus: {}, info: {}, secrets: {}, status: null, busy: '' };
  function loadSettings() {
    const raw = parse(call('getSettings'), {}) || {};
    const s = { ...DEFAULTS, ...raw };
    s.layout = { shelves: 'calm', list: 'index', wall: 'library', frame: 'spotlight' }[s.layout] || s.layout;   // layouts tried briefly in 2026-12
    if (!LAYOUTS[s.layout]) s.layout = 'spotlight';
    for (const k of ['romFolders', 'ignoredFolders', 'scrapeKinds', 'hiddenPlatforms']) if (!Array.isArray(s[k])) s[k] = [...DEFAULTS[k]];
    for (const k of ['portLinks', 'platformEmulator']) if (!s[k] || typeof s[k] !== 'object' || Array.isArray(s[k])) s[k] = {};
    if (!(raw.v >= 7)) { s.v = 7; s.scrapeKinds = [...new Set([...s.scrapeKinds.filter(k => k !== 'video'), 'fanart'])]; setTimeout(saveSettings, 0); }
    S.settings = s;
  }
  const saveSettings = () => call('saveSettings', JSON.stringify(S.settings));
  function set(k, v) { S.settings[k] = v; saveSettings(); applyLook(); }
  const BACKGROUNDS = [
    ['art', 'Game art', 'The selected game, softly lit behind everything'], ['carbon', 'Carbon fiber', 'Woven carbon with a glossy sheen'],
    ['titanium', 'Brushed titanium', 'Fine machined lines with a metal sheen'], ['aurora', 'Aurora', 'Slow-moving light in the game’s colours'],
    ['grid', 'Dot grid', 'A subtle tech grid'], ['midnight', 'Midnight', 'A deep blue gradient'], ['oled', 'OLED black', 'Pure black, easiest on battery'],
  ];
  const bgName = () => (BACKGROUNDS.find(b => b[0] === S.settings.background) || BACKGROUNDS[0])[0];
  // Apps screen: its own icon size, independent of the interface size (columns per row)
  const APP_SIZES = [['s', 'Small', 10], ['m', 'Medium', 8], ['l', 'Large', 6], ['xl', 'Extra large', 5]];
  // the icon-size setting picks the count for a 16:9 screen; squarer screens get fewer, wider ones more
  const appCols = () => Math.max(4, Math.round((APP_SIZES.find(a => a[0] === S.settings.appIconSize) || APP_SIZES[1])[2] * frameW() * uiScale() / 120));
  const SIZES = [[1, 'Compact'], [1.15, 'Default'], [1.3, 'Large'], [1.45, 'Extra large']];
  const uiScale = () => { const v = +S.settings.uiSize; return v >= .8 && v <= 1.8 ? v : 1.15; };
  // fewer, bigger columns as the interface grows, so names never get cut off
  /** The screen's width in rem: 120 / uiSize on 16:9, less on squarer screens (4:3 ≈ 78 at the default size), more on wider. */
  const frameW = () => innerWidth / (rem() || 16);
  /** Grid columns: `base` is the count on a 16:9 screen at UI size 1; other widths and sizes scale from that. */
  const colsFor = base => Math.max(3, Math.round(base * frameW() / 120));
  function applyLook() {
    // Text and controls are sized by the screen's HEIGHT, so they're the same size on every shape (16:9, 16:10, 3:2,
    // 4:3, 1:1, 20:9) and stay readable on small screens; the layouts then fill whatever width there is.
    // Only on near-square screens does the width cap it, so at least 60rem always fit across.
    document.documentElement.style.fontSize = `min(100vh / 67.5 * ${uiScale()}, 100vw / 60)`;
    try { Nav.remeasure(); } catch { }   // tab widths follow the size setting (Nav may not exist yet at boot)
    document.documentElement.classList.toggle('tall', innerWidth / innerHeight < 1.5);
    const b = document.body.classList;
    for (const l in LAYOUTS) b.toggle('L-' + l, S.settings.layout === l);
    if (S.settings.artBackground === false && !S.settings.background) S.settings.background = 'midnight';   // old on/off setting
    for (const [k] of BACKGROUNDS) b.toggle('bg-' + k, bgName() === k);
    b.toggle('no-art', bgName() !== 'art');
    b.toggle('reduce', !!S.settings.reduceMotion);
    try { Power.apply(); } catch { }   // (Power isn't defined yet at the very first call)
  }

  // ------------------------------------------------------------------ library
  const P = id => S.pmap[id] || { id, name: id, short: id, color: '#888', emulators: [] };
  // ROMs: libretro's exact-edition cover first. Ports: the original console's real box (TheGamesDB) before catalog covers.
  const coverUrl = it => it.media.custom_boxart || (it.kind === 'app' ? it.media.boxart_hq || it.media.boxart : it.media.boxart || it.media.boxart_hq) || it.media.box3d || null;
  const hqCover = it => coverUrl(it);   // your exact edition first; HD scans only as a fallback
  const wideArt = it => it && (it.media.custom_hero || it.media.fanart || it.media.hero || it.media.fanart2 || it.media.snap || it.media.title || it.media.grid || null);
  const cardArt = it => it.media.fanart2 || it.media.fanart || it.media.hero || it.media.grid || it.media.snap || it.media.title || null;
  const logoUrl = it => it.media.custom_logo || it.media.logo || null;
  const byTitle = (a, b) => a.sortKey.localeCompare(b.sortKey, undefined, { numeric: true });

  let libRaw = null;
  /** Reads the library. Returns false when nothing changed since the last read. */
  function loadLibrary() {
    const raw = call('getLibrary') || '';
    if (raw === libRaw && S.items.length) return false;
    libRaw = raw;
    const lib = parse(raw, { platforms: [], items: [] }) || {};
    S.platforms = lib.platforms || [];
    S.pmap = Object.fromEntries(S.platforms.map(p => [p.id, p]));
    S.items = (lib.items || []).map(it => {
      it.stats = it.stats || {}; it.meta = it.meta || {}; it.media = it.media || {}; it.tags = it.tags || [];
      it.isGame = it.kind === 'rom' || it.platform !== 'apps';
      it.sortKey = it.title.toLowerCase().replace(/^(the|a|an) /, '');
      return it;
    });
    linkPorts(); findDiscs(); findDupes();
    S.byId = new Map(S.items.map(i => [i.id, i]));
    if (lib.scanning) S.busy = 'Scanning';
    return true;
  }
  const loadEmus = () => { S.emus = Object.fromEntries((parse(call('getEmulators'), []) || []).map(e => [e.id, e])); };

  // Native ports that read their game data from a disc image you keep: the image is hidden (Settings › Library)
  // and the port borrows the game's art and facts. Options › "Port of…" links one by hand.
  const PORT_GAMES = [
    [/opengoal|jak ?(and|&) ?daxter/i, /^jak\b/i], [/openrac|ratchet/i, /^ratchet/i], [/projectcane|sly ?cooper/i, /^sly cooper/i],
    [/dusklight|twilight ?princess/i, /twilight princess/i], [/harkinian|\bsoh\b|ocarina/i, /ocarina of time/i],
    [/2 ?ship|majora|zelda ?64 ?recomp/i, /majora/i], [/\bsm64|render ?96|super ?mario ?64/i, /super mario 64/i],
    [/starship|sf64|star ?fox ?64/i, /star ?fox 64|lylat wars/i], [/spaghetti ?kart|mario ?kart ?64/i, /mario kart 64/i],
    [/perfect ?dark/i, /perfect dark/i], [/nfsmw|most ?wanted/i, /need for speed.*most wanted/i], [/unleashed ?recomp/i, /sonic unleashed/i],
    [/mareshine/i, /super mario sunshine/i], [/project ?dodo/i, /animal crossing.*new horizons/i],
  ];
  const normT = t => t.toLowerCase().replace(/\(.*?\)|\[.*?\]/g, ' ').replace(/&/g, ' and ').replace(/[^a-z0-9]+/g, ' ').replace(/\b(the|a|an)\b/g, ' ').replace(/\s+/g, ' ').trim();
  function linkPorts() {
    const ports = S.items.filter(i => i.kind === 'app' && ['ports', 'pc', 'android'].includes(i.platform));
    const roms = S.items.filter(i => i.kind === 'rom');
    for (const r of roms) r.normT = normT(r.title);
    const links = S.settings.portLinks || {}, byId = new Map(roms.map(r => [r.id, r]));
    ports.sort((a, b) => (b.id in links) - (a.id in links));
    for (const p of ports) {
      let mine;
      if (p.id in links) mine = links[p.id] && byId.get(links[p.id]) ? [byId.get(links[p.id])] : [];
      else {
        // 1. Recompa's catalog knows exactly which game this port is; 2. known names; 3. the app's own name
        const known = p.port && normT(p.port.game), rule = PORT_GAMES.find(([re]) => re.test(p.title) || re.test(p.id)), own = normT(p.title);
        const same = (a, b) => a === b || a.startsWith(b + ' ') || b.startsWith(a + ' ');
        mine = roms.filter(r => !r.portOf && ((known && same(r.normT, known)) || (rule && rule[1].test(r.title)) || (own.includes(' ') && (r.normT === own || r.normT.startsWith(own + ' ')))));
      }
      if (!mine.length) continue;
      mine.forEach(r => { r.portOf = p.id; });
      const g = mine[0];
      for (const k of ['boxart', 'boxart_hq', 'box3d', 'logo', 'snap', 'title', 'fanart', 'fanart2', 'fanart3', 'hero', 'grid'])
        if (!p.media[k] && g.media[k]) p.media[k] = g.media[k];
      if (g.media.boxart && !p.media.custom_boxart) { p.media.boxart = g.media.boxart; p.media.boxart_hq = g.media.boxart; }   // your copy's exact cover wins
      for (const k of ['synopsis', 'year', 'genre', 'developer', 'publisher', 'players']) if (!p.meta[k] && g.meta[k]) p.meta[k] = g.meta[k];
      p.portGame = g.title;
    }
    // ports show the game they are, not the launcher's name (the app name stays in Apps and in details)
    for (const p of ports) {
      const name = p.portGame || (p.port && p.port.game.replace(/\s*\((19|20)\d\d\)$/, '')) || (KNOWN_PORTS.find(([re]) => re.test(p.title) || re.test(p.id)) || [])[1];
      if (name && name !== p.title) { p.appTitle = p.title; p.title = name; p.sortKey = name.toLowerCase().replace(/^(the|a|an) /, ''); }
    }
  }
  const KNOWN_PORTS = [
    [/opengoal/i, 'Jak and Daxter'], [/openrac/i, 'Ratchet & Clank'], [/projectcane/i, 'Sly Cooper and the Thievius Raccoonus'], [/dusklight/i, 'The Legend of Zelda: Twilight Princess'],
    [/harkinian|\bsoh\b/i, 'The Legend of Zelda: Ocarina of Time'], [/2 ?ship/i, 'The Legend of Zelda: Majora’s Mask'], [/zelda ?64 ?recomp/i, 'The Legend of Zelda: Majora’s Mask'],
    [/\bsm64|render ?96/i, 'Super Mario 64'], [/starship|sf64/i, 'Star Fox 64'], [/spaghetti ?kart/i, 'Mario Kart 64'], [/nfsmw/i, 'Need for Speed: Most Wanted'],
    [/unleashed ?recomp/i, 'Sonic Unleashed'], [/perfect ?dark/i, 'Perfect Dark'], [/mareshine/i, 'Super Mario Sunshine'], [/project ?dodo/i, 'Animal Crossing: New Horizons'],
  ];
  // Games on several discs ("… (Disc 1).chd", "… (Disc 2).chd", no .m3u playlist): one game in the library. It starts
  // the disc you played last (disc 1 at first); Options › Choose disc picks another. Play time and "last played" count
  // all discs together. (Sets with an .m3u are already one game: the scanner hides the discs it lists.)
  const DISC_RE = /[\s_.-]*[([]?\s*\b(?:dis[ck]|cd)\s*[-_]?\s*([0-9]{1,2}|[a-d])\b(?:\s*of\s*[0-9]{1,2})?\s*[)\]]?/i;
  function findDiscs() {
    const groups = new Map();
    for (const r of S.items) {
      if (r.kind !== 'rom') continue;
      r.discOf = null; r.discs = null; r.discNo = 0;
      const file = (r.file || '').replace(/\.[^.]+$/, ''), m = file.match(DISC_RE);
      if (!m) continue;
      r.discNo = /\d/.test(m[1]) ? +m[1] : 'abcd'.indexOf(m[1].toLowerCase()) + 1;
      const dir = (r.path || '').replace(/[^/]*$/, '');
      const k = r.platform + '|' + dir + '|' + file.replace(m[0], ' ').replace(/\[[^\]]*\]/g, ' ').toLowerCase().replace(/\s+/g, ' ').trim();   // serial numbers differ per disc
      (groups.get(k) || groups.set(k, []).get(k)).push(r);
    }
    for (const g of groups.values()) {
      if (g.length < 2 || new Set(g.map(r => r.discNo)).size < 2) continue;
      g.sort((a, b) => a.discNo - b.discNo);
      const main = g[0];
      main.discs = g.map(r => r.id);
      for (const r of g.slice(1)) r.discOf = main.id;
      main.title = main.title.replace(DISC_RE, '').trim() || main.title; main.sortKey = main.title.toLowerCase().replace(/^(the|a|an) /, '');
      main.ownStats = main.stats;
      main.stats = { ...main.stats, last: Math.max(...g.map(r => r.stats.last || 0)), seconds: g.reduce((a, r) => a + (r.stats.seconds || 0), 0), count: g.reduce((a, r) => a + (r.stats.count || 0), 0) };
      for (const r of g.slice(1)) if (!r.meta.title && !coverUrl(r)) { r.media = main.media; r.meta = main.meta; }   // disc 2 looks like the game
    }
  }
  /** The disc to start: the one you played last, else disc 1. */
  const discToPlay = it => { if (!it.discs) return it; const ds = it.discs.map(id => S.items.find(x => x.id === id)).filter(Boolean);
    return ds.reduce((a, b) => (((b.ownStats || b.stats).last || 0) > ((a.ownStats || a.stats).last || 0) ? b : a), ds[0]) || it; };
  // The same game kept more than once on one system (another region, a renamed copy): show it once. Different discs,
  // hacks, betas and prototypes are their own games. The copy you've played wins, then the one with art, then the
  // tidily named one (“Title (Region)”), then the first.
  function findDupes() {
    const groups = new Map();
    for (const r of S.items) {
      if (r.kind !== 'rom') continue;
      r.dupeOf = null;
      const tags = ((r.file || '') + ' ' + r.title).toLowerCase().match(/\b(dis[ck]|cd|side)\s*[a-z0-9]+|\b(hack|beta|proto(type)?|demo|sample)\b/g) || [];
      const k = r.platform + '|' + (r.normT || normT(r.title)) + '|' + tags.map(t => t.replace(/\s+/g, '')).sort().join(',');
      (groups.get(k) || groups.set(k, []).get(k)).push(r);
    }
    const rank = r => [r.stats.last || 0, r.stats.playtime || 0, coverUrl(r) ? 1 : 0, /\(.+\)/.test(r.file || '') ? 1 : 0];
    const better = (a, b) => { const x = rank(a), y = rank(b); for (let i = 0; i < x.length; i++) if (x[i] !== y[i]) return x[i] > y[i]; return false; };
    for (const g of groups.values()) {
      if (g.length < 2) continue;
      const keep = g.reduce((a, b) => (better(b, a) ? b : a));
      for (const r of g) if (r !== keep) r.dupeOf = keep.id;
    }
  }
  const portHidden = it => !!it.discOf || (it.portOf && S.settings.hidePortRoms) || (it.dupeOf && S.settings.hideDupes);
  const visible = (it, pid) => !it.stats.hidden && !portHidden(it) && (pid ? it.platform === pid : it.isGame && !S.settings.hiddenPlatforms.includes(it.platform));

  // Collections: everything a layout can show.
  // Sort order (Settings › Library, or Options › Sort games). Automatic: Home in the order you last played, systems
  // and Favorites A–Z. Continue playing and Recently added always keep their own order.
  const SORTS = [['auto', 'Automatic', 'Home by last played, systems A–Z'], ['az', 'A–Z', 'By title'], ['played', 'Most played', 'Longest play time first'], ['added', 'Newest', 'The games you added most recently first']];
  const sortOf = () => (SORTS.find(x => x[0] === S.settings.sort) || SORTS[0])[0];
  const byLast = (a, b) => (b.stats.last || 0) - (a.stats.last || 0) || byTitle(a, b);
  const byPlayed = (a, b) => (b.stats.seconds || 0) - (a.stats.seconds || 0) || (b.stats.count || 0) - (a.stats.count || 0) || byTitle(a, b);
  const byAdded = (a, b) => (b.added || 0) - (a.added || 0) || byTitle(a, b);
  const sorter = key => ({ az: byTitle, played: byPlayed, added: byAdded }[sortOf()] || (key === 'all' ? byLast : byTitle));
  const NEW_DAYS = 30;
  const COLS = {
    all: { name: 'All games', items: () => S.items.filter(i => visible(i)).sort(sorter('all')) },
    recent: { name: 'Continue playing', items: () => S.items.filter(i => visible(i) && i.stats.last).sort((a, b) => b.stats.last - a.stats.last) },
    favorites: { name: 'Favorites', items: () => S.items.filter(i => visible(i) && i.stats.favorite).sort(sorter('favorites')) },
    // games found in the last month (not the very first scan, which dates everything by its file)
    new: { name: 'Recently added', items: () => { const since = Date.now() - NEW_DAYS * 864e5; return S.items.filter(i => visible(i) && i.kind === 'rom' && i.added > since && !i.stats.last).sort(byAdded); } },
  };
  function collection(key) {
    if (key.startsWith('sys:')) { const pid = key.slice(4); return { key, name: P(pid).name, items: S.items.filter(i => visible(i, pid)).sort(sorter(key)) }; }
    const c = COLS[key] || COLS.all; return { key, name: c.name, items: c.items() };
  }
  // Home filters, in every layout: All · Continue · Favorites · New (New only while there's something new).
  // L2 / R2 switch them on Home (in lists you open, L2 / R2 still jump). The Library layout has its own sidebar.
  const FILTERS = [['all', 'All'], ['recent', 'Continue'], ['favorites', 'Favorites'], ['new', 'New']];
  const HomeFilter = {
    key: (() => { try { const k = localStorage.getItem('ow.filter'); return FILTERS.some(f => f[0] === k) ? k : 'all'; } catch { return 'all'; } })(),
    list() { return FILTERS.filter(([k]) => k !== 'new' || k === HomeFilter.key || COLS.new.items().length); },
    set(k) { HomeFilter.key = k; try { localStorage.setItem('ow.filter', k); } catch { } },
    on() { return Nav.depth === 1 && Nav.kind() === 'collection' && S.settings.layout !== 'library'; },
    bar() {
      const cur = HomeFilter.key, list = HomeFilter.list();
      return h('div.hf', null, h('kbd', { 'data-k': 'l2', text: 'L2' }),
        list.map(([k, l]) => h('span', { class: k === cur ? 'on' : '', text: l, onclick: () => Nav.filter(k) })),
        h('kbd', { 'data-k': 'r2', text: 'R2' }));
    },
  };
  /** Choose the sort order from anywhere (Options on a game, Settings). */
  function chooseSort() {
    Sheet.open({ title: 'Sort games', items: SORTS.map(([k, l, d]) => ({ label: l, desc: d, check: sortOf() === k, run: () => { set('sort', k); Nav.refresh(true); toast(`Sorted: ${l}`); } })) });
  }
  function systems() {
    const n = {};
    for (const i of S.items) if (!i.stats.hidden && !portHidden(i)) n[i.platform] = (n[i.platform] || 0) + 1;
    return S.platforms.filter(p => n[p.id] && p.id !== 'apps').map(p => ({ ...p, count: n[p.id] }))
      .sort((a, b) => (a.id === 'apps') - (b.id === 'apps') || (a.virtual ? 1 : 0) - (b.virtual ? 1 : 0) || b.count - a.count);
  }
  const focusMem = (() => { try { return JSON.parse(localStorage.getItem('ow.focus')) || {}; } catch { return {}; } })();   // collection key → item id, so you never lose your place

  // ------------------------------------------------------------------ emulators & launching
  const refInstalled = ref => { const id = (ref || '').split(':')[0]; return id === 'chooser' || !!(S.emus[id] && S.emus[id].installed); };
  function emuName(ref) {
    if (!ref) return 'No emulator';
    const [id, core] = ref.split(':');
    if (id === 'chooser') return 'Ask every time';
    const n = (S.emus[id] && S.emus[id].name) || id;
    return core ? `${n} (${core.replace(/_/g, ' ')})` : n;
  }
  const refsFor = pid => P(pid).emulators || [];
  /** The emulator a system uses when you haven't chosen: a standalone app you have installed before a RetroArch core
   *  (Alcove can see the app is there, but not whether you've downloaded the core inside RetroArch). Same rule as GameLauncher.resolve. */
  const autoRef = pid => { const ok = refsFor(pid).filter(r => !r.startsWith('chooser') && refInstalled(r)); return ok.find(r => !r.startsWith('retroarch')) || ok[0] || null; };
  function resolveRef(it) {
    if (!it || it.kind !== 'rom') return null;
    if (it.emulator && refInstalled(it.emulator)) return it.emulator;
    const pe = S.settings.platformEmulator[it.platform];
    if (pe && refInstalled(pe)) return pe;
    return autoRef(it.platform);
  }
  function launch(it, ref, instant) {
    if (!it) return;
    if (it.kind === 'rom' && !ref && !resolveRef(it)) return noEmulator(it);
    RA.played = it;
    const disc = it.discs ? discToPlay(it) : it;   // several discs: start the one you were on
    // apps open straight away: no launch screen, no delay
    const start = () => { const err = call('launch', disc.id, ref || ''); if (err) { document.body.classList.remove('launching'); const L2 = $('#launch'); L2.className = ''; put(L2); if (err === 'NO_EMULATOR') noEmulator(it); else { Sound.play('error'); toast(err, 3000); } } };
    // apps, or animation off: straight in
    if (instant || !S.settings.launchScreen || S.settings.reduceMotion || (it.kind === 'app' && it.platform === 'apps')) { haptic('click'); start(); return; }
    // Console-style launch (~1 s): the chosen cover opens out into a full-screen window of the game's art,
    // its logo settles in the middle, then a soft fade to black and the game fades in from black.
    const L = $('#launch'), sel = document.querySelector('#layer .sx-card.won .cv') || document.querySelector('#view .co-cov.f .cv, #view .sp-card.f, #view .li-item.f .cv, #layer .dt .box .cv');
    const r0 = sel ? sel.getBoundingClientRect() : { left: innerWidth * .4, top: innerHeight * .3, width: innerWidth * .2, height: innerHeight * .4 };
    const hd = it.media.custom_hero || it.media.fanart || it.media.hero || it.media.fanart2;
    const artUrl = hd || coverUrl(it) || it.icon, boxUrl = coverUrl(it) || it.icon, logo = logoUrl(it);
    const box = sel ? ghostOf(sel, r0) : h('img.lx-box', { src: boxUrl ? sized(boxUrl, 680) : '', alt: '', style: { left: r0.left + 'px', top: r0.top + 'px', width: r0.width + 'px', height: r0.height + 'px' } });
    const art = h('div.lx-art', { class: hd ? '' : 'soft', style: { backgroundImage: artUrl ? cssUrl(sized(artUrl, hd ? 1280 : 360)) : 'none' } });
    const win = h('div.lx-win', null, art, h('i.lx-shade'), box);
    const mark = h('div.lx-mark', null, logo ? h('img', { src: logo, alt: it.title }) : h('b', { text: it.title }));
    const black = h('i.lx-black');
    put(L, win, mark, black);
    L.className = 'lx on'; document.body.classList.add('launching');
    Sound.play('launch'); call('haptic', 'heavy');
    const W = innerWidth, H = innerHeight, ease = 'cubic-bezier(.22,.8,.18,1)';
    const clip = (x, y, w, hh, rad) => `inset(${y}px ${W - x - w}px ${H - y - hh}px ${x}px round ${rad}px)`;
    win.animate([{ clipPath: clip(r0.left, r0.top, r0.width, r0.height, 14) }, { clipPath: clip(0, 0, W, H, 0) }], { duration: 560, easing: ease, fill: 'both' });
    box.animate([{ opacity: 1 }, { opacity: 1, offset: .25 }, { opacity: 0 }], { duration: 520, easing: 'ease-out', fill: 'both' });
    art.animate([{ transform: 'scale(1.16)', filter: 'brightness(.9)' }, { transform: 'scale(1.03)', filter: 'brightness(.78)' }], { duration: 1100, easing: 'cubic-bezier(.2,.6,.2,1)', fill: 'both' });
    mark.animate([{ opacity: 0, transform: 'translateY(1.4rem) scale(.96)' }, { opacity: 1, transform: 'none' }], { duration: 520, delay: 300, easing: ease, fill: 'both' });
    black.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 300, delay: 820, easing: 'cubic-bezier(.4,0,.2,1)', fill: 'both' });
    clearTimeout(launch.t); launch.t = setTimeout(() => { L.className = ''; document.body.classList.remove('launching'); }, 7000);
    setTimeout(() => { start(); }, 1120);   // once fully black: the game fades in from black
    saveFocus();
  }
  /** A copy of the selected card, pinned where it is on screen. */
  function ghostOf(sel, r) {
    const g = sel.cloneNode(true); g.classList.remove('f', 'launch-lift');
    g.removeAttribute('style'); if (sel.style.getPropertyValue('--c')) g.style.setProperty('--c', sel.style.getPropertyValue('--c'));
    g.classList.add('lx-ghost');
    Object.assign(g.style, { position: 'absolute', left: r.left + 'px', top: r.top + 'px', width: r.width + 'px', height: r.height + 'px', margin: '0', transform: 'none', opacity: '1', filter: 'none' });
    return g;
  }
  const selectedCover = () => document.querySelector('#view .page:not(.out) .co-cov.f .cv, #view .page:not(.out) .sp-card.f, #view .page:not(.out) .li-item.f .cv');

  /** Coming back from a game: no animation, home is simply there. The launch overlay and dimming are
   *  dropped in one frame (transitions suppressed), so nothing fades or settles on the way back. */
  const Return = {
    end: null,
    play() {
      clearTimeout(launch.t);
      const L = $('#launch'), body = document.body.classList;
      L.getAnimations({ subtree: true }).forEach(a => a.cancel());
      body.add('snapback');
      L.className = ''; put(L);
      body.remove('launching');
      document.querySelectorAll('.launch-lift').forEach(e => e.classList.remove('launch-lift'));
      Hints.render();
      requestAnimationFrame(() => requestAnimationFrame(() => body.remove('snapback')));
    },
  };
  // where you were, kept across restarts (Home apps get killed in the background)
  function saveFocus() { try { localStorage.setItem('ow.focus', JSON.stringify(focusMem)); } catch { } }
  function noEmulator(it) {
    const seen = new Set();
    const opts = refsFor(it.platform).filter(r => !r.startsWith('chooser')).map(r => S.emus[r.split(':')[0]]).filter(e => e && !seen.has(e.id) && seen.add(e.id));
    Sheet.open({ title: `No emulator for ${P(it.platform).name}`, desc: 'Install one of these, then press A on the game again.',
      items: opts.map(e => ({ icon: 'store', label: `Get ${e.name}`, desc: 'Free on the Play Store', run: () => call('openStore', e.packages[0]) })) });
  }

  // ------------------------------------------------------------------ covers
  function cover(it, hq) {
    const url = hq ? hqCover(it) : coverUrl(it);
    if (url) {
      const img = h('img', { src: sized(url, hq ? 680 : 360), alt: '', decoding: 'async', draggable: 'false', loading: hq ? null : 'lazy' });
      const c = h('div.cv', null, img, it.stats.favorite ? h('i.fav', { text: '★' }) : null);
      img.onerror = () => c.replaceWith(poster(it));
      return c;
    }
    return poster(it);
  }
  function poster(it) {
    const fav = it.stats.favorite ? h('i.fav', { text: '★' }) : null;
    if (it.kind === 'rom') {
      // No box art: a case of our own. The system's band and logo across the top, the title set large below,
      // on a deep tint of the system's colour, so a shelf of these still reads like real boxes.
      const p = P(it.platform), c = p.color || `hsl(${hue(p.id)} 50% 45%)`, year = it.meta.year ? String(it.meta.year).slice(0, 4) : '';
      const long = it.title.length > 34 ? 'long' : it.title.length > 20 ? 'mid' : '';
      return h('div.cv.poster.case', { style: { '--c': c, '--hue': hue(it.title) } }, h('i.csheen'),
        h('div.cband', null, LOGOS[it.platform] ? h('img', { src: `logos/${it.platform}.webp`, alt: p.name, onerror: e => e.target.replaceWith(h('span', { text: p.short || p.name })) }) : h('span', { text: p.short || p.name })),
        h('div.ctitle', { class: long }, year ? h('small', { text: year }) : null, h('b', { text: it.title })), fav);
    }
    const tag = ['ports', 'pc'].includes(it.platform) ? 'Native port' : it.platform === 'android' ? 'Android' : 'App';
    return h('div.cv.poster', { style: { '--hue': hue(it.title) } }, it.icon ? h('i.blur', { style: { backgroundImage: cssUrl(it.icon) } }) : null, h('i.pshade'),
      h('span.ptag', { text: tag }), it.icon ? h('img.ic', { src: it.icon, alt: '' }) : null, h('b', { text: it.title }), fav);
  }
  const ORIGIN = { xbox360: 'Xbox 360', xbox: 'Xbox', ps3: 'PS3', ps4: 'PS4', pc: 'PC', switch2: 'Switch 2', ios: 'iOS', amiga: 'Amiga', dos: 'DOS' };
  const originName = id => ORIGIN[id] || (S.pmap[id] && S.pmap[id].name) || id;
  const sysName = it => it.kind === 'rom' ? P(it.platform).name + ((it.region || []).includes('Decomp') ? ' · Decomp build' : '')
    : it.appTitle || ['ports', 'pc'].includes(it.platform) ? 'Native port' + (it.port ? ` · ${originName(it.port.platform)}` : '') : P(it.platform).name;
  function metaLine(it, brief) {
    const m = it.meta, parts = [];
    if (m.year) parts.push(h('b', { text: String(m.year).slice(0, 4) }));
    parts.push(sysName(it));
    if (m.genre) parts.push(m.genre.split(/[;,/]/)[0].trim());
    if (it.discs) parts.push(`${it.discs.length} discs`);
    if (it.stats.last && !brief) parts.push(`Played ${ago(it.stats.last)}`);
    if (it.stats.seconds >= 60 && !brief) parts.push(`${dur(it.stats.seconds)} in total`);
    if (!brief) { const p = RA.prog(it), aw = RA.award(it); if (aw) parts.push(h('span.aw', null, ic('trophy'), aw)); else if (p && p.n) parts.push(`${p.n} of ${p.max} achievements`); }
    const out = []; parts.forEach((p, k) => { if (k) out.push(' · '); out.push(p); });
    return h('div.meta', null, out);
  }
  const playLabel = it => it.kind === 'app' && it.platform === 'apps' ? 'Open' : it.kind === 'rom' && it.stats.last ? 'Resume' : 'Play';

  // ------------------------------------------------------------------ background
  const Bg = (() => {
    let a = $('#bgA'), b = $('#bgB'), cur = '', t, shiftTo = 0, shiftPark = false, shiftV = '';
    // blurred backgrounds don't need pixels: they come pre-blurred (no live blur on the GPU), and the lightly softened
    // Covers backdrop is a small image blurred a little (upscaling softens it the rest of the way)
    function file(url, lo) {
      const soft = lo || S.settings.layout === 'library';
      return sized(url, soft ? '160b' : S.settings.layout === 'covers' ? '480b2' : 1280);
    }
    function show(url, lo) {
      if ((url || '') === cur) return; cur = url || '';
      b.style.backgroundImage = url ? cssUrl(file(url, lo)) : 'none';
      b.classList.toggle('lo', !!lo);      // small screenshots / box art: soften instead of showing pixels
      b.classList.toggle('raw', !!url && file(url, lo) === url);   // art that can't be resized here (a web address) keeps the live blur
      b.classList.remove('on'); getComputedStyle(b).opacity; if (url) b.classList.add('on'); a.classList.remove('on');
      [a, b] = [b, a];
    }
    const QUIET = { calm: 1, index: 1 };   // these show the game's colour (.tint), not its art, behind everything
    const pick = it => !it || QUIET[S.settings.layout] ? null : S.settings.layout === 'library' ? (coverUrl(it) || wideArt(it)) : (wideArt(it) || coverUrl(it) || it.icon || null);
    return {
      set(it, now) { clearTimeout(t); const u = pick(it), lo = !!it && !(it.media.custom_hero || it.media.fanart || it.media.hero || it.media.fanart2); if (it) Amb.set(sized(coverUrl(it) || wideArt(it), 64) || it.icon); now ? show(u, lo) : (t = setTimeout(() => show(u, lo), 160)); },
      // the backdrop slides a little with your place in the list. It's in the drifting animation's keyframes, so
      // changing it restarts that full-screen animation: while you hold a direction it waits until you let go.
      shift(frac) { shiftTo = frac; if (shiftPark) return; if (Skim.on) { shiftPark = true; Skim.later(() => { shiftPark = false; Bg.shift(shiftTo); }); return; }
        const v = `${(-clamp(frac, 0, 1) * 2.4).toFixed(2)}%`; if (v !== shiftV) { shiftV = v; $('#bg').style.setProperty('--bgx', v); } },
      reset() { cur = ''; },
    };
  })();

  // ------------------------------------------------------------------ shared view helpers
  // A view returns { el, input(btn) → handled?, item() }.
  function selector(n, start, onMove) {
    let i = clamp(start, 0, Math.max(0, n - 1));
    return { get i() { return i; }, move(d) { const k = clamp(i + d, 0, n - 1); if (k === i) return false; i = k; onMove(i); return true; }, set(k) { i = clamp(k, 0, n - 1); onMove(i, true); } };
  }
  const startIndex = (key, items) => { const j = items.findIndex(x => x.id === focusMem[key]); return j < 0 ? 0 : j; };
  const keyA = () => (S.settings.swapAB ? 'B' : 'A');
  const buttons = it => h('div.btns', null, h('span.btn.primary', { 'data-k': 'a' }, h('kbd', { text: keyA() }), playLabel(it)), h('span.btn', { 'data-k': 'x' }, h('kbd', { text: 'X' }), 'Options'),
    Nav.kind() === 'collection' ? h('span.btn.sur', { 'data-k': 'y' }, h('kbd', { text: 'Y' }), 'Surprise me') : null);
  function infoSwap(el, fill, first) {
    clearTimeout(el._t);
    // holding a direction: the details stay faded out and come back once you stop (rebuilding them and starting
    // their entrance on every step was work for nothing; nobody reads them at speed)
    if (Skim.on && !first) { el._fill = fill; if (!el._parked) { el._parked = true; el.classList.remove('in'); el.classList.add('leave');
      Skim.later(() => { el._parked = false; const f = el._fill; el._fill = null; if (el.isConnected && f) infoSwap(el, f, false); }); } return; }
    // fill() puts in new elements, and a new element starts its animation by itself: no style flush needed to restart it
    const enter = () => { fill(); el.classList.remove('leave'); el.classList.add('in'); };
    if (first || !el.children.length) { enter(); return; }
    el.classList.remove('in'); el.classList.add('leave'); el._t = setTimeout(enter, 80);
  }
  function emptyView(c) {
    const k = c && c.key, fav = k === 'favorites';
    const [t, d] = S.busy ? ['Finding your games…', 'This only takes a moment.']
      : fav ? ['No favorites yet', 'Press X on a game and choose Add to Favorites.']
      : k === 'recent' ? ['Nothing in progress', 'Games you play show up here, the latest first.']
      : k === 'new' ? ['Nothing new', 'Games you add show up here for a month.']
      : ['Nothing here yet', 'Open Settings › Library to look for games.'];
    return h('div.empty', null, h('h2', { text: t }), h('p', { text: d }), k && k !== 'all' && HomeFilter.on && Nav.depth === 1 ? h('p.hint', { text: 'L2 / R2 for other games' }) : null);
  }
  // Fast travel. In A–Z lists L2/R2 jump a letter at a time and a big letter shows where you are,
  // also while you hold a direction; lists in play order just jump a page.
  const letterOf = it => { const c = ((it && it.sortKey) || '').charAt(0); return /[a-z]/.test(c) ? c.toUpperCase() : '#'; };
  const isAZ = key => { const o = sortOf(); return o === 'az' ? /^(all|sys:|favorites$)/.test(key || '') : o === 'auto' && /^(sys:|favorites$)/.test(key || ''); };
  function letterJump(items, i, d) {
    const L = letterOf(items[i]);
    if (d > 0) { for (let k = i + 1; k < items.length; k++) if (letterOf(items[k]) !== L) return k; return items.length - 1; }
    let k = i; while (k > 0 && letterOf(items[k - 1]) === L) k--;   // start of this letter first, then the one before
    if (k < i) return k;
    if (k === 0) return 0;
    const P2 = letterOf(items[k - 1]); k--; while (k > 0 && letterOf(items[k - 1]) === P2) k--; return k;
  }
  const Letter = (() => {
    let el, t;
    return { show(ch) {
      if (!el) { el = h('div'); el.id = 'letter'; document.body.append(el); }
      if (el.textContent !== ch) el.textContent = ch;
      el.classList.add('on'); clearTimeout(t); t = setTimeout(() => el.classList.remove('on'), 650);
    } };
  })();
  const rowInput = (sel, items, key, axis) => (b, rep) => {
    const az = isAZ(key) && items.length > 30, [back, fwd] = axis === 'y' ? ['up', 'down'] : ['left', 'right'];
    if (b === back || b === fwd) { sel.rep = rep; if (sel.move(b === fwd ? 1 : -1) && rep && az) Letter.show(letterOf(items[sel.i])); return true; }
    if (b === 'l2' || b === 'r2') {
      const k = az ? letterJump(items, sel.i, b === 'r2' ? 1 : -1) : sel.i + (b === 'r2' ? 8 : -8);
      sel.set(k); if (az) Letter.show(letterOf(items[sel.i])); haptic(); return true;
    }
    return false;
  };

  // ------------------------------------------------------------------ Layout A · Spotlight
  function Spotlight(c) {
    const items = c.items;
    if (!items.length) return { el: h('div.page', null, emptyView(c)), input: () => false, item: () => null };
    const info = h('div.sp-info.reveal'), track = h('div.sp-track');
    const el = h('div.page', null, info, h('div.sp-label', null, c.name, h('small', { text: items.length })), h('div.sp-row', null, track));
    const W = 24 * rem(), G = 1.4 * rem(), cards = new Map();
    function card(k) {
      if (cards.has(k)) return cards.get(k);
      const it = items[k], art = sized(cardArt(it), 560), box = !art && sized(coverUrl(it), 300), logo = sized(logoUrl(it), 400);   // logos can be huge originals
      const bare = !art && !box && it.kind === 'rom', p = P(it.platform);   // no art at all: the system's colour and logo
      const el = h('div.sp-card', { class: box ? 'boxy' : bare ? 'bare' : '', style: { left: k * (W + G) + 'px', '--c': p.color || `hsl(${hue(p.id)} 50% 45%)` } },
        bare && LOGOS[it.platform] ? h('img.sp-sys', { src: `logos/${it.platform}.webp`, alt: '' }) : null,
        art ? h('img.art', { src: art, alt: '', decoding: 'async' }) : box ? h('img.art', { src: box, alt: '' })
          : it.icon ? h('img.art', { src: it.icon, alt: '', style: { filter: 'blur(1.6rem) brightness(.6)', transform: 'scale(1.4)' } }) : null,
        box ? h('img.box', { src: box, alt: '' }) : null,
        art && logo ? h('div.lg', null, h('img', { src: logo, alt: '' })) : null,
        !art && !box && it.icon ? h('img.poster-ic', { src: it.icon, alt: '' }) : null,
        !(art && logo) && !box ? h('div.tt', { text: it.title }) : null);
      holdable(el, () => (sel.i === k ? launch(it) : sel.set(k)), () => { sel.set(k); options(it); });
      // cards are made a few places off screen; decoding their pictures now, off the main thread, means they are ready
      // when they slide in instead of being decoded in the frame that first shows them
      el.querySelectorAll('img').forEach(im => im.decode && im.decode().catch(() => {}));
      track.append(el); cards.set(k, el); return el;
    }
    function paint(i, first) {
      const lo = Math.max(0, i - 4), hi = Math.min(items.length - 1, i + 7);   // what can be on screen, and a little more
      for (const [k, cd] of cards) if (k < lo || k > hi) { cd.remove(); cards.delete(k); }
      for (let k = lo; k <= hi; k++) { const cd = card(k); cd.classList.toggle('f', k === i); const op = k < i - 1 ? '0' : '1'; if (cd._op !== op) { cd._op = op; cd.style.opacity = op; } }
      glide(track, -Math.max(0, i - 1) * (W + G), 0, first);
      const it = items[i]; focusMem[c.key] = it.id; Bg.set(it, first); Bg.shift(i / Math.max(1, items.length - 1));
      infoSwap(info, () => put(info,
        logoUrl(it) ? h('img.logo', { src: sized(logoUrl(it), 720), alt: it.title, onerror: e => e.target.replaceWith(h('h1', { text: it.title })) }) : h('h1', { text: it.title }),
        metaLine(it), h('p', { text: it.meta.synopsis || (it.portGame ? `Native port of ${it.portGame}.` : '') }), buttons(it)), first);
    }
    const sel = selector(items.length, startIndex(c.key, items), (i, jump) => { paint(i, false); if (!jump) haptic('tick', sel && sel.rep); });
    paint(sel.i, true);
    return { el, item: () => items[sel.i], input: rowInput(sel, items, c.key), step: ax => (ax === 'x' ? W + G : 0) };
  }

  // ------------------------------------------------------------------ Layout B · Covers
  // A shelf in depth: the chosen box stands lit in the middle, its neighbours step back into the dark
  // on a glossy floor. Below: the details and Play.
  function Covers(c) {
    const items = c.items;
    if (!items.length) return { el: h('div.page', null, emptyView(c)), input: () => false, item: () => null };
    const stage = h('div.co-stage'), info = h('div.co-info.reveal'), count = h('span'), fill = h('i');
    const pos = h('div.co-pos', null, h('span', { text: c.name }), h('b', null, fill), count);
    const el = h('div.page', null, stage, info, pos);
    const covs = new Map(); let hhKey = '', hhVal = 0;
    function node(k) {
      if (covs.has(k)) return covs.get(k);
      // the dimming is a black veil faded over the box, not an animated brightness filter: a filter can't animate on the GPU
      // through the reflection, so it repainted every box on the main thread each frame (measured ~9x the main-thread work).
      // black at (1 - b) over the box is exactly brightness(b).
      // the reflection on the floor is a flipped copy of the box's own picture inside the box, so it moves with the box
      // for free (a CSS box-reflect made the browser rework every box's reflection on every step: a dropped frame a step)
      // while you hold a direction (skimming), boxes come in at the small size: decoding a full-size box (and its
      // reflection) for every step was most of the work at speed. They sharpen once you stop.
      const lo = Skim.on, it = items[k], cv = cover(it, !lo), im = cv.querySelector('img');
      if (im) im.removeAttribute('loading');
      const d = h('div.co-cov', null, cv, im ? h('div.co-refl', null, h('img', { src: im.src, alt: '', decoding: 'async', draggable: 'false', onerror: e => e.target.parentNode.remove() })) : null);
      d._veil = h('i.co-veil'); d._lo = lo && !!im && hqCover(it) ? it : null;
      if (d._lo) Skim.later(sharpen);
      holdable(d, () => (sel.i === k ? launch(it) : sel.set(k)), () => { sel.set(k); options(it); }); stage.append(d, d._veil); covs.set(k, d); return d;
    }
    // swap the small boxes for full-size ones, each once its picture is decoded (no blank frame)
    // one at a time, nearest the middle first, so stopping never costs a burst of decoding in one frame
    let sharpening = false;
    function sharpen() {
      if (sharpening || Skim.on) return;
      const next = [...covs].filter(([, d]) => d._lo).sort((a, b) => Math.abs(a[0] - sel.i) - Math.abs(b[0] - sel.i))[0];
      if (!next) return;
      const d = next[1], it = d._lo; d._lo = null; sharpening = true;
      const src = sized(hqCover(it), 680), pre = new Image(); pre.src = src;
      const go = () => { sharpening = false; if (Skim.on) Skim.later(sharpen); else requestAnimationFrame(() => setTimeout(sharpen, 30)); };
      pre.decode().then(() => { if (d.isConnected) d.querySelectorAll('img').forEach(x => { if (!x.classList.contains('ic')) x.src = src; }); go(); }, go);
    }
    // Motion: `rp` is where the row is (a fractional index), `tgt` the game you're on. Each frame a critically damped
    // spring moves rp toward tgt, keeping its speed when tgt moves again, so holding a direction glides at an even pace
    // instead of restarting a slide on every step. Runs only while moving; at rest nothing is scheduled.
    let rp = 0, vel = 0, tgt = 0, raf = 0, last = 0, geo = null;
    const W0 = 20;   // spring stiffness: one step settles in about a quarter of a second
    const sc = ad => ad <= 1 ? 1 - .2 * ad : Math.max(.56, .8 - (ad - 1) * .08);
    function measure() {
      const hk = `${innerWidth}x${innerHeight}|${document.documentElement.style.fontSize}`;
      if (hk !== hhKey || !hhVal) { hhVal = stage.clientHeight; hhKey = hk; geo = null; }
      if (geo) return geo;
      const hh = hhVal || innerHeight * .5, w = hh * .7;
      const xs = [0]; for (let a = 1; a <= 7; a++) xs[a] = a === 1 ? w * (.5 + sc(1) * .5) + w * .07 : xs[a - 1] + w * sc(a) * .56;
      return (geo = { w, xs, ml: `${(-w / 2).toFixed(1)}px` });
    }
    // where box k stands when the row is at p
    function place(p) {
      const { xs, ml } = measure();
      covs.forEach((d, k) => {
        const off = k - p, ad = Math.min(Math.abs(off), 7), sg = Math.sign(off), f = Math.floor(ad), fr = ad - f;
        const x = sg * (xs[f] + (xs[Math.min(f + 1, 7)] - xs[f]) * fr);
        const tf = ad < .0005 ? 'none' : `translateX(${x.toFixed(1)}px) scale(${sc(ad).toFixed(4)})`;
        if (d._tf !== tf) { d._tf = tf; d.style.transform = d._veil.style.transform = tf; }
        if (d._ml !== ml) { d._ml = ml; d.style.marginLeft = d._veil.style.marginLeft = ml; }
        const op = clamp(6 - ad, 0, 1), vo = ad < 1 ? ad * .48 : 1 - Math.max(.22, .52 - (ad - 1) * .1);
        const o1 = op.toFixed(2), o2 = (op * vo).toFixed(2);
        if (d._op !== o1) { d._op = o1; d.style.opacity = o1; }
        if (d._vo !== o2) { d._vo = o2; d._veil.style.opacity = o2; }
      });
    }
    function frame(now) {
      raf = 0;
      const dt = Math.min(.05, last ? (now - last) / 1000 : 1 / 60); last = now;
      const x = rp - tgt, e = Math.exp(-W0 * dt), t = vel + W0 * x;
      rp = tgt + (x + t * dt) * e; vel = (vel - W0 * t * dt) * e;
      if (Math.abs(rp - tgt) < .001 && Math.abs(vel) < .01) { rp = tgt; vel = 0; place(rp); last = 0; return; }
      place(rp); raf = requestAnimationFrame(frame);
    }
    function paint(i, first) {
      tgt = i;
      if (first || S.settings.reduceMotion) { rp = i; vel = 0; }
      const lo = Math.max(0, Math.floor(Math.min(i, rp)) - 6), hi = Math.min(items.length - 1, Math.ceil(Math.max(i, rp)) + 6);   // only what can be on screen
      for (const [k, d] of covs) if (k < lo || k > hi) { d.remove(); d._veil.remove(); covs.delete(k); }
      for (let k = lo; k <= hi; k++) node(k);
      covs.forEach((d, k) => {
        // stacking: each side rises toward the middle. Numbered by position (not distance) so a step only re-stacks the
        // two boxes crossing the middle; re-stacking all of them every step cost a dropped frame per step at 120 Hz.
        const off = k - i, z = off === 0 ? 99999 : off < 0 ? 50000 + k : 50000 - k;
        if (d._z !== z) { d._z = z; d.style.zIndex = d._veil.style.zIndex = z; }
        d.classList.toggle('f', off === 0);
      });
      place(rp);
      if (rp !== tgt && !raf) { last = 0; raf = requestAnimationFrame(frame); }
      const it = items[i]; focusMem[c.key] = it.id; Bg.set(it, first); Bg.shift(i / Math.max(1, items.length - 1));
      count.textContent = `${i + 1} / ${items.length}`;
      fill.style.transform = `scaleX(${((i + 1) / items.length).toFixed(4)})`;
      // the box already says what the game is; below it only what the box can't: year, system, play time, and Play
      infoSwap(info, () => put(info, metaLine(it), buttons(it)), first);
    }
    const sel = selector(items.length, startIndex(c.key, items), (i, jump) => { paint(i, false); if (!jump) haptic('tick', sel && sel.rep); });
    paint(sel.i, true); requestAnimationFrame(() => paint(sel.i, true));
    return { el, item: () => items[sel.i], input: rowInput(sel, items, c.key), step: ax => (ax === 'x' ? (stage.clientHeight || innerHeight * .5) * .7 * .5 : 0) };
  }

  // ------------------------------------------------------------------ Grid (Library + Search)
  /** A grid of covers. Only the rows near the screen exist, so a library of thousands moves as lightly as one of ten. */
  function Grid(items, cols, opts = {}) {
    const rows = Math.ceil(items.length / cols);
    const grid = h('div.li-grid', { style: { gridTemplateColumns: `repeat(${cols}, 1fr)`, alignItems: 'start' } }), clip = h('div.li-clip', null, grid);
    let i = clamp(opts.start || 0, 0, Math.max(0, items.length - 1)), on = opts.active !== false, rowH = 0, gap = 0, prev = -1;
    const built = new Map();
    function cell(k) {
      let c = built.get(k); if (c) return c;
      const it = items[k];
      c = h('div.li-item', { style: { gridRow: Math.floor(k / cols) + 1, gridColumn: (k % cols) + 1 } }, h('div.box', null, cover(it)), h('b', { text: it.title }), h('small', { text: sysName(it) }));
      holdable(c, () => { if (!on && opts.activate) { opts.activate(); if (i === k) return; } i === k && on ? launch(it) : go(k); }, () => { if (!on && opts.activate) opts.activate(); go(k); options(it); });
      grid.append(c); built.set(k, c); return c;
    }
    function measure() {
      const c = built.get(i) || cell(i);
      const g = parseFloat(getComputedStyle(grid).rowGap) || 2 * rem(), hgt = c.offsetHeight;
      if (hgt && (Math.abs(hgt - rowH) > .5 || g !== gap)) { rowH = hgt; gap = g; grid.style.gridTemplateRows = `repeat(${rows}, ${rowH}px)`; }
    }
    function paint() {
      if (!items.length) return;
      const H = clip.clientHeight || innerHeight * .7, r = Math.floor(i / cols);
      if (!rowH) { cell(i); measure(); }
      const step = (rowH || 300) + gap, seen = Math.ceil(H / step) + 1;
      const y = clamp(r * step - (H - step) / 2, 0, Math.max(0, rows * step - gap - H + 4 * rem()));
      const r0 = Math.max(0, Math.floor(y / step) - 2), r1 = Math.min(rows - 1, r0 + seen + 3);
      for (const [k, c] of built) { const kr = Math.floor(k / cols); if (kr < r0 || kr > r1) { c.remove(); built.delete(k); } }
      for (let k = r0 * cols; k < Math.min(items.length, (r1 + 1) * cols); k++) cell(k);
      if (prev >= 0 && built.has(prev)) built.get(prev).classList.remove('f');
      if (on) built.get(i).classList.add('f'); prev = i;
      glide(grid, 0, -y);
      if (on && items[i] && opts.onFocus) opts.onFocus(items[i]);
    }
    const az = isAZ(opts.key) && items.length > 30;
    function go(k, rep) { k = clamp(k, 0, items.length - 1); if (k === i) return false; i = k; paint(); haptic('tick', rep); if (az && rep) Letter.show(letterOf(items[i])); return true; }
    requestAnimationFrame(() => { measure(); paint(); });
    return {
      el: clip, item: () => items[i], step: ax => (ax === 'y' ? (rowH || 300) + gap : 0),
      set active(v) { on = v; if (!v && built.has(i)) built.get(i).classList.remove('f'); paint(); },
      input(b, rep) {
        if (!items.length) return false;
        if (b === 'left') { if (i % cols) { go(i - 1, rep); return true; } return false; }
        if (b === 'right') { if (i % cols < cols - 1 && i < items.length - 1) go(i + 1, rep); return true; }
        if (b === 'up') { if (i >= cols) { go(i - cols, rep); return true; } return false; }
        if (b === 'down') { if (Math.floor(i / cols) < Math.floor((items.length - 1) / cols)) go(Math.min(items.length - 1, i + cols), rep); return true; }
        if (b === 'l2' || b === 'r2') {
          go(az ? letterJump(items, i, b === 'r2' ? 1 : -1) : i + (b === 'r2' ? cols * 3 : -cols * 3));
          if (az) Letter.show(letterOf(items[i])); return true;
        }
        return false;
      },
    };
  }

  // ------------------------------------------------------------------ Layout C · Library
  function Library(c) {
    const entries = [{ key: 'all' }, { key: 'recent' }, { key: 'favorites' }, { key: 'new' }, ...systems().map(p => ({ key: 'sys:' + p.id, sys: p }))]
      .map(e => ({ ...e, col: collection(e.key) })).filter(e => e.key !== 'new' || e.col.items.length || e.key === c.key);
    const firstSys = entries.findIndex(e => e.sys);
    let si = Math.max(0, entries.findIndex(e => e.key === c.key)), side = false, grid;
    const sideEl = h('nav.li-side'), main = h('div.li-main'), el = h('div.page', null, sideEl, main);
    function paintSide() {
      put(sideEl, entries.map((e, k) => [
        k === firstSys ? h('h4', { text: 'Systems' }) : null,
        h('a', { class: [k === si ? 'cur' : '', side && k === si ? 'f' : ''].join(' '), onclick: () => { si = k; side = false; paintMain(); paintSide(); } },
          e.sys ? e.sys.name : e.col.name, h('small', { text: e.col.items.length })),
      ]));
      sideEl.classList.toggle('focus', side);
    }
    function paintMain() {
      const col = entries[si].col;
      grid = Grid(col.items, colsFor(6), { key: col.key, start: startIndex(col.key, col.items), active: !side, activate: () => { side = false; grid.active = true; paintSide(); }, onFocus: it => { focusMem[col.key] = it.id; Bg.set(it); } });
      put(main, h('div.li-head', null, h('h1', { text: col.name }), h('span', { text: col.items.length })), col.items.length ? grid.el : emptyView(col));
      if (!col.items.length) Bg.set(null, true);
    }
    paintSide(); paintMain();
    if (!entries[si].col.items.length) { side = true; grid.active = false; paintSide(); }
    return {
      el, item: () => (side ? null : grid.item()),
      step: ax => (ax !== 'y' ? 0 : side ? (sideEl.querySelector('a') || {}).offsetHeight || 50 : grid.step('y')),
      dragStart(t) { const s2 = sideEl.contains(t); if (s2 !== side && (s2 || grid.item())) { side = s2; grid.active = !side; paintSide(); } },
      input(b, rep) {
        if (side) {
          if (b === 'up' || b === 'down') { const k = clamp(si + (b === 'down' ? 1 : -1), 0, entries.length - 1); if (k !== si) { si = k; paintMain(); grid.active = false; haptic(); } paintSide(); return true; }
          if ((b === 'right' || b === 'a') && grid.item()) { side = false; grid.active = true; paintSide(); return true; }
          return b === 'left' || b === 'right' || b === 'a';
        }
        if (grid.input(b, rep)) return true;
        if (b === 'left') { side = true; grid.active = false; paintSide(); return true; }
        return false;
      },
    };
  }

  // ------------------------------------------------------------------ Calm, Index
  // Two quiet layouts. No blurred art behind them: a soft wash of the chosen game's own colour (.tint, which
  // fades from one game's colour to the next), lots of space, and one thing in focus at a time.
  const tinted = (...kids) => h('div.page.tinted', null, h('i.tint'), ...kids);
  const titleOf = it => h('h1', { text: it.title });

  // ---- Calm: one even row of boxes; the chosen one rises a little, its name and Play centred beneath
  function Calm(c) {
    const items = c.items;
    if (!items.length) return { el: h('div.page', null, emptyView(c)), input: () => false, item: () => null };
    const track = h('div.cm-track'), info = h('div.cm-info.reveal');
    const el = tinted(h('div.cm-row', null, track), info);
    const R = rem(), H = clamp(innerHeight / R * .4, 13, 25) * R, W = H * .7, G = 2.4 * R, cards = new Map();
    el.style.setProperty('--cm-h', H + 'px');
    function card(k) {
      if (cards.has(k)) return cards.get(k);
      const it = items[k], d = h('div.cm-card', { style: { left: k * (W + G) + 'px', width: W + 'px', height: H + 'px' } }, cover(it, true));
      holdable(d, () => (sel.i === k ? launch(it) : sel.set(k)), () => { sel.set(k); options(it); });
      track.append(d); cards.set(k, d); return d;
    }
    function paint(i, first) {
      const n = Math.ceil(innerWidth / (W + G) / 2) + 1, lo = Math.max(0, i - n), hi = Math.min(items.length - 1, i + n);   // only what can be on screen
      for (const [k, d] of cards) if (k < lo || k > hi) { d.remove(); cards.delete(k); }
      for (let k = lo; k <= hi; k++) { const d = card(k), ad = Math.abs(k - i); d.classList.toggle('f', ad === 0); d.style.opacity = ad === 0 ? 1 : ad === 1 ? .62 : .38; }
      glide(track, -i * (W + G) - W / 2, 0, first);
      const it = items[i]; focusMem[c.key] = it.id; Bg.set(it, first);
      infoSwap(info, () => put(info, titleOf(it), metaLine(it), buttons(it)), first);
    }
    const sel = selector(items.length, startIndex(c.key, items), (i, jump) => { paint(i, false); if (!jump) haptic('tick', sel && sel.rep); });
    paint(sel.i, true);
    return { el, item: () => items[sel.i], input: rowInput(sel, items, c.key), step: ax => (ax === 'x' ? W + G : 0) };
  }

  // ---- Index: the titles on a drum, like a picker wheel. The chosen title faces you, large and bold, its system and year
  // beneath; the ones above and below go round the drum: closer together, smaller and fainter towards the edges, and
  // bowing gently back to the right. The letters stay level and crisp. Moving turns the drum.
  function Index(c) {
    const items = c.items;
    if (!items.length) return { el: h('div.page', null, emptyView(c)), input: () => false, item: () => null };
    const track = h('div.ix-track'), clip = h('div.ix-clip', null, track), side = h('div.ix-side.reveal');
    const el = tinted(h('div.ix-head', null, c.name, h('span', { text: items.length })), clip, side);
    const RH = 3.9 * rem(), rows = new Map(); let hKey = '', hVal = 0;
    // Title k sits d = k - i rows from the middle, at an angle round a drum of radius R. The chosen title is set larger
    // (BIG), so the drum leaves it a little extra room.
    const BIG = 1.3, EDGE = 1.45;   // titles are shown up to ~83° round the drum
    // d can be fractional while the drum turns, so everything here is continuous in d: the chosen title's extra size
    // and room blend in over the last row of travel instead of jumping on arrival.
    function place(r, d, R) {
      const ad = Math.abs(d), near = Math.min(1, ad), a = (d + Math.sign(d) * .3 * near) * RH / R;
      const s = 1 - Math.min(.12, Math.max(0, ad - 1) * .03);
      const bow = (R * .45 * (1 - Math.cos(a))).toFixed(1);   // a gentle bow: the rim curves back to the right
      const fs = BIG + ((.55 + .45 * Math.cos(a)) * s - BIG) * near;   // titles further round the drum are smaller…
      const tf = `translate(${bow}px, ${(R * Math.sin(a)).toFixed(1)}px) scale(${fs.toFixed(3)})`;   // …and closer together (sin): level, never bent
      const op = Math.abs(a) > EDGE ? '0' : (1 + (.6 * Math.pow(Math.cos(a), 1.5) - 1) * near).toFixed(2);
      if (r._tf !== tf) { r._tf = tf; r.style.transform = tf; }
      if (r._op !== op) { r._op = op; r.style.opacity = op; }
    }
    function row(k, d, R) {
      let r = rows.get(k); if (r) return r;
      const it = items[k];
      const yr = it.meta.year ? String(it.meta.year).slice(0, 4) : '';
      r = h('div.ix-row', { style: { height: RH + 'px' } }, h('span', { text: it.title }),
        h('small.ix-sub', { text: [sysName(it), yr].filter(Boolean).join('  ·  ') }));   // shown under the chosen title only
      place(r, d, R);   // a title coming into view starts where it belongs on the drum, not from the middle
      holdable(r, () => (sel.i === k ? launch(it) : sel.set(k)), () => { sel.set(k); options(it); });
      track.append(r); rows.set(k, r); return r;
    }
    // the drum turns on a spring: rp is where it is (a fractional row), so a held direction rolls it evenly
    let geo = null;
    const drum = Springs.make(1, p => { if (geo) rows.forEach((r, k) => place(r, k - p[0], geo.R)); }, .001);
    function paint(i, first) {
      const hk = `${innerWidth}x${innerHeight}|${document.documentElement.style.fontSize}`;
      if (hk !== hKey || !hVal) { hVal = clip.clientHeight; hKey = hk; }
      const H = hVal || innerHeight * .7, R = H * .52, n = Math.ceil(EDGE * R / RH) + 1;
      geo = { R };
      const rp = first ? i : drum.p[0], lo = Math.max(0, Math.floor(Math.min(i, rp)) - n), hi = Math.min(items.length - 1, Math.ceil(Math.max(i, rp)) + n);
      track.style.top = (H / 2 - RH / 2).toFixed(1) + 'px';   // the drum's middle: the chosen title always sits here
      for (const [k, r] of rows) if (k < lo || k > hi) { r.remove(); rows.delete(k); }
      for (let k = lo; k <= hi; k++) row(k, k - rp, R).classList.toggle('f', k === i);
      drum.to([i], first);
      const it = items[i]; focusMem[c.key] = it.id; Bg.set(it, first);
      infoSwap(side, () => put(side, h('div.ix-box', null, cover(it, true)), metaLine(it), buttons(it)), first);
    }
    const sel = selector(items.length, startIndex(c.key, items), (i, jump) => { paint(i, false); if (!jump) haptic('tick', sel && sel.rep); });
    paint(sel.i, true); requestAnimationFrame(() => paint(sel.i, true));
    return { el, item: () => items[sel.i], input: rowInput(sel, items, c.key, 'y'), step: ax => (ax === 'y' ? RH : 0) };
  }

  // Bundled console logos (Wikimedia Commons). 'w' = shown in white, 'c' = keeps its colours (badge-style), 'plate' = on a light plate
  const LOGOS = { ps2: 'w', psx: 'w', psp: 'w', psvita: 'w', gc: 'w', n64: 'w', nds: 'w', '3ds': 'w', wii: 'w', wiiu: 'w', gb: 'w', gbc: 'w', snes: 'w', dreamcast: 'w', android: 'w',
    gba: 'c', genesis: 'c', switch: 'c', nes: 'plate', saturn: 'w' };

  // ------------------------------------------------------------------ Systems page
  const sysLead = p => S.items.filter(i => visible(i, p.id)).find(i => wideArt(i)) || S.items.find(i => visible(i, p.id) && coverUrl(i));
  const sysBoxes = p => S.items.filter(i => visible(i, p.id) && (coverUrl(i) || i.icon)).sort((x, y) => !!coverUrl(y) - !!coverUrl(x) || (y.stats.last || 0) - (x.stats.last || 0) || byTitle(x, y)).slice(0, 3);
  const sysBoxSrc = it => sized(coverUrl(it), 260) || it.icon;
  function SystemsPage() {
    // 2 cards across on 16:9, 3 on 20:9 (columns follow the screen's width)
    const list = systems(), cols = clamp(Math.round(frameW() / 44), 2, 4), gridEl = h('div.sy-grid', { style: { gridTemplateColumns: `repeat(${cols}, 1fr)` } }), wrap = h('div.sy-wrap', null, gridEl);
    if (!list.length) return { el: h('div.page', null, emptyView()), input: () => false, item: () => null };
    const el = h('div.page', null, wrap);
    let i = clamp(list.findIndex(p => p.id === focusMem.systems), 0, list.length - 1);
    const open = p => Nav.push({ kind: 'collection', key: 'sys:' + p.id, title: p.name });
    const cards = list.map((p, k) => {
      // a clean card in the console's own colour, its name, and three of your boxes fanned on the right
      const boxes = sysBoxes(p);
      const bios = (() => { const st = Setup.biosState(p.id); return st && !st.ok && st.need ? h('em.warn', { text: 'BIOS missing' }) : null; })();
      const card = h('div.sy-card', { style: { '--c': p.color || `hsl(${hue(p.id)} 50% 45%)` } }, h('i.sy-glow'),
        h('div.sy-fan', { class: `n${boxes.length}` }, boxes.map((it, j) => h('div.sy-box', { class: coverUrl(it) ? '' : 'icon', style: { '--j': j - (boxes.length - 1) / 2 } }, h('img', { src: sysBoxSrc(it), alt: '', decoding: 'async' })))),
        h('div.tx', null, h('span.sy-eye', { text: [p.maker, p.year].filter(Boolean).join(' · ') }),
          LOGOS[p.id] ? h('img.sy-logo', { class: LOGOS[p.id], src: `logos/${p.id}.webp`, alt: p.name, onerror: e => e.target.replaceWith(h('b', { text: p.name })) }) : h('b', { text: p.name }),
          h('small', null, `${p.count} ${p.count === 1 ? 'game' : 'games'}`, bios)));
      card.onclick = () => (k === i ? open(p) : go(k));
      gridEl.append(card); return card;
    });
    function paint() {
      cards.forEach((c, k) => c.classList.toggle('f', k === i));
      focusMem.systems = list[i].id;
      const rowH = (cards[0].offsetHeight || 200) + 1.8 * rem(), H = wrap.clientHeight || innerHeight * .7;
      glide(gridEl, 0, -Math.min(Math.max(0, gridEl.scrollHeight - H), Math.max(0, Math.floor(i / cols) * rowH - (H - rowH) / 2)));
      Bg.set(sysLead(list[i]) || null);
    }
    const go = k => { k = clamp(k, 0, list.length - 1); if (k !== i) { i = k; paint(); haptic(); } };
    requestAnimationFrame(paint);
    return {
      el, item: () => null, opens: true, step: ax => (ax === 'y' ? (cards[0].offsetHeight || 200) + 1.8 * rem() : 0),
      input(b) {
        if (b === 'left') { if (i % cols) go(i - 1); return true; }
        if (b === 'right') { if (i % cols < cols - 1) go(i + 1); return true; }
        if (b === 'up') { if (i >= cols) { go(i - cols); return true; } return false; }
        if (b === 'down') { go(Math.min(list.length - 1, i + cols)); return true; }
        if (b === 'a') { open(list[i]); return true; }
        return false;
      },
    };
  }

  // ------------------------------------------------------------------ Apps page: just the icons
  function AppsPage() {
    const items = S.items.filter(i => i.kind === 'app' && !i.stats.hidden).sort((a, b) => (a.appTitle || a.title).localeCompare(b.appTitle || b.title)), cols = appCols();
    if (!items.length) return { el: h('div.page', null, h('div.empty', null, h('h2', { text: 'No apps yet' }))), input: () => false, item: () => null };
    const gridEl = h('div.ap-grid', { style: { gridTemplateColumns: `repeat(${cols}, 1fr)`, '--cols': cols } }), wrap = h('div.ap-wrap', null, gridEl), el = h('div.page', null, wrap);
    let i = clamp(items.findIndex(x => x.id === focusMem.apps), 0, items.length - 1);
    const cells = items.map((it, k) => {
      const c = h('div.ap-item', null, h('div.ap-ic', null, it.icon ? h('img', { src: it.icon, alt: '', decoding: 'async' }) : null), h('b', { text: it.appTitle || it.title }));
      holdable(c, () => { i = k; paint(); launch(it, '', true); }, () => { i = k; paint(); options(it); }); gridEl.append(c); return c;   // tap opens · hold for options
    });
    function paint() {
      cells.forEach((c, k) => c.classList.toggle('f', k === i));
      focusMem.apps = items[i].id; Bg.set(items[i]);
      const rowH = (cells[0].offsetHeight || 150) + 2.6 * rem(), H = wrap.clientHeight || innerHeight * .7;
      glide(gridEl, 0, -Math.min(Math.max(0, gridEl.scrollHeight - H), Math.max(0, Math.floor(i / cols) * rowH - (H - rowH) / 2)));
    }
    const go = k => { k = clamp(k, 0, items.length - 1); if (k !== i) { i = k; paint(); haptic(); } };
    requestAnimationFrame(paint);
    return {
      el, item: () => items[i], apps: true, step: ax => (ax === 'y' ? (cells[0].offsetHeight || 150) + 2.6 * rem() : 0),
      input(b) {
        if (b === 'a') { launch(items[i], '', true); return true; }
        if (b === 'left') { if (i % cols) go(i - 1); return true; }
        if (b === 'right') { if (i % cols < cols - 1) go(i + 1); return true; }
        if (b === 'up') { if (i >= cols) { go(i - cols); return true; } return false; }
        if (b === 'down') { go(Math.min(items.length - 1, i + cols)); return true; }
        return false;
      },
    };
  }

  // ------------------------------------------------------------------ Backup
  // Favourites, play time, renames and emulator choices live in the app's own database; Alcove keeps a copy in
  // Alcove › data › backup.json (a moment after anything changes) and brings it back by itself after a reinstall.
  const Backup = {
    info() { return parse(call('getBackup'), {}) || {}; },
    row() {
      const b = Backup.info();
      return { icon: 'save', label: 'Backup', go: true, value: b.saved ? ago(b.saved) : '',
        desc: b.saved ? 'Favorites, play time and emulator choices are saved automatically' : 'Saved automatically once you have favorites or play time',
        run: () => Backup.open() };
    },
    open() {
      const b = Backup.info();
      Sheet.open({ title: 'Backup', desc: `Favorites, play time, hidden games, renames and emulator choices are kept in ${b.path || 'Alcove › data › backup.json'}. They come back by themselves if you reinstall Alcove. Copy that file to keep it somewhere safe.`, items: [
        { icon: 'save', label: 'Back up now', desc: b.saved ? `Last saved ${ago(b.saved)}` : 'Nothing saved yet', run: () => { const n = parse(call('backupNow'), {}) || {}; toast(n.saved ? 'Backed up' : 'Nothing to back up yet'); Settings.repaint && Settings.repaint(); } },
        b.saved ? { icon: 'refresh', label: 'Restore from backup', desc: 'Adds back anything missing. Nothing you have now is removed', run: () => {
          const n = +call('restoreBackup') || 0; reload(); Nav.refresh(true);
          toast(n ? `Restored ${n} ${n === 1 ? 'game' : 'games'}` : 'Everything was already here'); } } : null,
      ].filter(Boolean) });
    },
  };

  // ------------------------------------------------------------------ Save backups
  // Your progress in one zip: the save folders of your emulators, the saves kept next to your games, and Alcove's
  // own settings. Alcove › Backups › "Saves <date>.zip", the newest five kept, made every week by itself.
  const fsize = b => b >= 1e9 ? `${(b / 1e9).toFixed(1)} GB` : b >= 1e6 ? `${Math.round(b / 1e6)} MB` : `${Math.max(1, Math.round(b / 1e3))} KB`;
  const dayTime = t => new Date(t).toLocaleString([], { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' });
  const Saves = {
    busy: false,
    row() {
      return { icon: 'disc', label: 'Save backups', go: true, desc: 'Your emulator saves, zipped every week in Alcove › Backups', value: Saves.last ? ago(Saves.last) : '', run: () => Saves.open() };
    },
    info() { const r = parse(call('getSaveBackups', !!S.settings.backupStates), {}) || {}; Saves.last = r.last || 0; return r; },
    open() {
      const r = Saves.info(), src = r.sources || [], list = r.backups || [];
      const own = src.filter(x => x.name !== 'Alcove'), files = own.reduce((a, x) => a + x.files, 0), bytes = src.reduce((a, x) => a + x.bytes, 0);
      Sheet.open({ title: 'Save backups', desc: own.length
          ? `Found ${files} save ${files === 1 ? 'file' : 'files'} from ${own.map(x => x.name).join(', ')}. Saves inside Android › data can’t be reached by any app; back those up from the emulator.`
          : 'No emulator saves found yet. Alcove looks in RetroArch, PPSSPP, DuckStation, Dolphin, DraStic, 3DS, Vita3K and next to your games.',
        items: [
          { icon: 'save', label: Saves.busy ? 'Backing up…' : 'Back up saves now', desc: own.length ? `About ${fsize(bytes)}` : 'Nothing to back up yet', run: () => Saves.backup() },
          { label: 'Back up every week', desc: 'Quietly, a little while after you come back to Alcove', toggle: S.settings.autoSaveBackup !== false, run: () => { set('autoSaveBackup', S.settings.autoSaveBackup === false); Saves.open(); } },
          { label: 'Include save states', desc: 'Quick saves from the emulator menu. They can be large', toggle: !!S.settings.backupStates, run: () => { set('backupStates', !S.settings.backupStates); Saves.open(); } },
          ...list.map(b => ({ icon: 'folder', go: true, label: dayTime(b.date), desc: `${b.files} files · ${fsize(b.bytes)}`, run: () => Saves.backupMenu(b) })),
        ] });
    },
    backupMenu(b) {
      Sheet.open({ title: dayTime(b.date), desc: `${b.name} · ${b.files} files · ${fsize(b.bytes)}. It’s in Internal storage › Alcove › Backups; copy it somewhere safe to keep it.`, items: [
        { icon: 'refresh', label: 'Restore missing saves', desc: 'Puts back saves that are gone. Nothing you have now is changed', run: () => Saves.restore(b, false) },
        { icon: 'refresh', label: 'Restore everything', danger: true, desc: 'Returns every save to how it was then. Your current saves are zipped first', run: () => Sheet.open({ title: 'Restore everything?', desc: 'Saves you’ve made since this backup will be replaced by the older ones. Alcove zips the current saves first, so you can undo this.', items: [
          { label: 'Restore everything', danger: true, run: () => Saves.restore(b, true) }, { label: 'Cancel', run: () => {} }] }) },
        { icon: 'trash', label: 'Delete this backup', danger: true, run: () => { call('deleteSaveBackup', b.name); toast('Backup deleted'); } },
      ] });
    },
    backup() { if (Saves.busy) return toast('Already backing up…'); Saves.busy = true; toast('Backing up your saves…', 60000); call('backupSaves', !!S.settings.backupStates); },
    restore(b, replace) { if (Saves.busy) return; Saves.busy = true; toast('Restoring saves…', 60000); call('restoreSaves', b.name, !!replace); },
  };
  window.odinOnSaveProgress = (d, t) => { if (Saves.busy && t > 40) toast(`Working… ${Math.round(d / t * 100)}%`, 60000); };
  window.odinOnSaveBackup = (json, auto) => {
    const r = parse(json, {}) || {}; Saves.busy = false;
    if (r.ok) { Saves.last = Date.now(); toast(auto ? `Weekly save backup done · ${r.files} files` : `Saves backed up · ${r.files} files · ${fsize(r.bytes || 0)}`, 3600); }
    else if (!auto) toast(r.error || 'Backup failed', 3600);
  };
  window.odinOnSaveRestore = json => {
    const r = parse(json, {}) || {}; Saves.busy = false;
    toast(r.ok ? (r.files ? `Restored ${r.files} ${r.files === 1 ? 'save' : 'saves'}` : 'All your saves were already there') : (r.error || 'Restore failed'), 3600);
  };

  // ------------------------------------------------------------------ Surprise me
  // Can't decide? A reel of your games spins and slows to a stop on one, favouring games you haven't played lately.
  // The reel only moves (one layer, transform only); nothing flashes. A plays it, Y spins again.
  const Surprise = {
    pool() { return S.items.filter(i => visible(i) && i.platform !== 'apps' && (coverUrl(i) || i.icon || i.kind === 'rom')); },
    pick(pool, not) {
      const now = Date.now(), w = pool.map(i => (i === not ? 0 : !i.stats.last ? 3 : now - i.stats.last > 14 * 864e5 ? 2 : .5) * (coverUrl(i) ? 1.5 : 1));
      let r = Math.random() * w.reduce((a, b) => a + b, 0);
      for (let k = 0; k < pool.length; k++) { r -= w[k]; if (r <= 0) return pool[k]; }
      return pool[pool.length - 1];
    },
    open(prev) {
      const pool = Surprise.pool();
      if (!pool.length) { toast('No games to pick from yet'); return; }
      const it = Surprise.pick(pool, prev), R = rem(), H = clamp(innerHeight / R * .42, 13, 26) * R, W = H * .72, G = 1.6 * R;
      const N = Math.min(26, Math.max(9, pool.length * 3)), at = N - 4;
      const reel = []; for (let k = 0; k < N; k++) { let x = pool[Math.floor(Math.random() * pool.length)]; if (pool.length > 2) while (x === reel[k - 1] || x === it) x = pool[Math.floor(Math.random() * pool.length)]; reel.push(x); }
      reel[at] = it;
      const strip = h('div.sx-strip'), cards = reel.map((x, k) => { const cv = cover(x, false); cv.querySelectorAll('img').forEach(im => im.removeAttribute('loading'));
        return h('div.sx-card', { style: { left: k * (W + G) + 'px', width: W + 'px', height: H + 'px' } }, cv); });
      strip.append(...cards);
      const info = h('div.sx-info'), el = h('div.ov.sx', { style: { '--sx-h': H + 'px' } }, h('div.scrim', { onclick: popOverlay }), h('div.sx-head', null, ic('dice'), 'Surprise me'), h('div.sx-win', null, strip), info);
      const x0 = -(W / 2), x1 = -(at * (W + G) + W / 2), dist = x0 - x1, T = S.settings.reduceMotion ? 0 : clamp(1700 + N * 25, 1900, 2500);
      const ease = t => 1 - Math.pow(1 - t, 4);
      let done = false, raf = 0, lastK = 0, t0 = 0;
      const place = x => { strip.style.transform = `translate3d(${x.toFixed(1)}px,0,0)`; };
      const land = () => {
        done = true; place(x1); cards[at].classList.add('won'); el.classList.add('landed');
        put(info, h('h2', { text: it.title }), h('p', { text: [P(it.platform).name, it.meta.year && String(it.meta.year).slice(0, 4), it.stats.last ? `Last played ${ago(it.stats.last)}` : 'Not played yet'].filter(Boolean).join(' · ') }));
        Sound.play('select'); haptic('click'); Bg.set(it);
      };
      const frame = now => {
        if (done) return; if (!t0) t0 = now;
        const t = Math.min(1, (now - t0) / T), x = x0 - dist * ease(t); place(x);
        const k = Math.round((x0 - x) / (W + G)); if (k !== lastK) { lastK = k; if (t < .97) { Sound.play('move'); haptic('tick'); } }
        if (t >= 1) land(); else raf = requestAnimationFrame(frame);
      };
      place(x0);
      const o = { el, hints: [['a', 'Play'], ['y', 'Spin again'], ['b', 'Close']], onClose: () => { done = true; cancelAnimationFrame(raf); },
        input(b) {
          if (!done) { if (b === 'b') popOverlay(); else if (b === 'a') { cancelAnimationFrame(raf); land(); } return; }   // A while it spins: stop now
          if (b === 'a') { launch(it); setTimeout(() => { if (top() === o) popOverlay(true); }, 1300); }
          else if (b === 'y') { popOverlay(true); Surprise.open(it); }
          else if (b === 'x') options(it);
          else if (b === 'b') popOverlay();
        } };
      cards[at].onclick = () => done && o.input('a');
      pushOverlay(o);
      if (!T) { land(); return; }
      // let the first covers decode so the reel starts full, then spin
      Promise.race([Promise.all(cards.slice(0, 4).concat(cards[at]).map(c => { const im = c.querySelector('img'); return im && im.decode ? im.decode().catch(() => {}) : 0; })), new Promise(r => setTimeout(r, 450))])
        .then(() => { if (!done) raf = requestAnimationFrame(frame); });
    },
  };

  // ------------------------------------------------------------------ Search page
  // Search types straight into the bar: A (or a tap) brings up the keyboard and results follow every letter.
  // Enter, A, Down or B on the controller put the keyboard away (A / Down / Enter go on to the results).
  function SearchPage() {
    let q = SearchPage.q || '', grid, onBox = true, onSur = false;
    // nothing typed: a "Surprise me" button sits where the results go
    const sur = h('div.se-sur', { onclick: () => Surprise.open() }, ic('dice'), h('div', null, h('b', { text: 'Surprise me' }), h('small', { text: 'Can’t decide? Let Alcove pick a game' })));
    const surOn = v => { onSur = v; sur.classList.toggle('f', v); box.classList.toggle('f', !v && onBox); };
    const ICON = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><circle cx="11" cy="11" r="7"/><path d="m20 20-4-4"/></svg>';
    const inp = h('input.se-in', { type: 'text', value: q, placeholder: 'Search your games', autocomplete: 'off', autocapitalize: 'off', spellcheck: 'false', enterkeyhint: 'search' });
    const box = h('div.se-box', null, h('span', { html: ICON }), inp), res = h('div.se-res'), el = h('div.page', null, h('div.se-wrap', null, box, res));
    const typing = () => document.activeElement === inp;
    let connecting = 0;   // while the app hands focus to the page, the browser briefly focuses something else: not you leaving
    function results() {
      const t = q.trim().toLowerCase(); if (!t) return [];
      const score = it => { const s = it.title.toLowerCase(); if (s.startsWith(t)) return 3; if (s.split(/[^a-z0-9]+/).some(w => w.startsWith(t))) return 2; return s.includes(t) ? 1 : 0; };
      return S.items.filter(i => !i.stats.hidden && !portHidden(i)).map(i => [score(i), i]).filter(x => x[0]).sort((a, b) => b[0] - a[0] || byTitle(a[1], b[1])).map(x => x[1]);
    }
    function paint() {
      box.classList.toggle('f', onBox);
      const list = results();
      grid = Grid(list, colsFor(7), { active: !onBox, onFocus: it => Bg.set(it), activate: () => { if (typing()) inp.blur(); onBox = false; box.classList.remove('f'); grid.active = true; Hints.render(); } });
      grid.el.style.top = '0';
      if (!q.trim()) { put(res, sur); return; }
      onSur = false; sur.classList.remove('f');
      put(res, q && !list.length ? h('div.empty', { style: { top: '20%' } }, h('h2', { text: 'No matches' }), h('p', { text: `Nothing called “${q}”.` })) : grid.el);
    }
    function startTyping() {
      onBox = true; box.classList.add('f'); if (grid) grid.active = false;
      connecting = Date.now(); inp.focus({ preventScroll: true }); const n = inp.value.length; inp.setSelectionRange(n, n);
      call('keyboard', true); box.classList.add('typing'); Hints.render();
    }
    function stopTyping(toResults) {
      connecting = 0; if (typing()) inp.blur();
      if (toResults && grid && grid.item()) { onBox = false; box.classList.remove('f'); grid.active = true; }
      Hints.render();
    }
    inp.addEventListener('input', () => { q = SearchPage.q = inp.value; paint(); });
    // (a blur that's immediately followed by focus is the app re-connecting the keyboard, not you leaving)
    inp.addEventListener('blur', () => setTimeout(() => { if (document.activeElement === inp) return; if (connecting && Date.now() - connecting < 700) { inp.focus({ preventScroll: true }); return; } { box.classList.remove('typing'); call('keyboard', false); Hints.render(); } }, 0));
    inp.addEventListener('keydown', e => {   // the keyboard's own keys; everything else just types
      e.stopPropagation();
      if (e.key === 'Enter' || e.key === 'ArrowDown') { e.preventDefault(); stopTyping(true); }
      else if (e.key === 'Escape') { e.preventDefault(); stopTyping(false); }
    });
    // a tap on the field itself focuses it before this click arrives, so ask "is the keyboard up?" (typing class), not "is it focused?"
    box.onclick = () => { if (!box.classList.contains('typing')) startTyping(); };
    // a tap anywhere else puts the keyboard away at once (not left to the field's blur, which can need a second tap)
    const away = e => {
      if (!el.isConnected) { removeEventListener('pointerdown', away, true); return; }
      if (!box.classList.contains('typing') || box.contains(e.target)) return;
      connecting = 0; box.classList.remove('typing'); call('keyboard', false); if (typing()) inp.blur(); Hints.render();
    };
    addEventListener('pointerdown', away, true);
    paint();
    return {
      el, item: () => (onBox || onSur ? null : grid.item()), search: true, get hints() { return onSur ? [['a', 'Surprise me']] : null; }, step: ax => (ax === 'y' && grid ? grid.step('y') : 0),
      input(b, rep) {
        if (typing()) {
          if (b === 'a' || b === 'down') stopTyping(true);
          else if (b === 'b') stopTyping(false);
          else if (b === 'l1' || b === 'r1' || b === 'start') { stopTyping(false); return false; }   // tabs / Settings still work
          return true;                                    // while typing, the rest of the pad stays out of the way
        }
        if (onSur) {
          if (b === 'a') { Surprise.open(); return true; }
          if (b === 'up') { onBox = true; surOn(false); return true; }
          return b === 'left' || b === 'right' || b === 'down';
        }
        if (onBox) {
          if (b === 'down' && !q.trim()) { onBox = false; surOn(true); haptic(); return true; }
          if (b === 'a') { startTyping(); return true; }
          if (b === 'down' && grid.item()) { onBox = false; box.classList.remove('f'); grid.active = true; return true; }
          return b === 'left' || b === 'right' || b === 'down';
        }
        if (grid.input(b, rep)) return true;
        if (b === 'up') { onBox = true; box.classList.add('f'); grid.active = false; return true; }
        return false;
      },
      key(e) { // a physical keyboard: just start typing into the bar
        if (e.key.length === 1 && !e.ctrlKey && !e.metaKey) { onBox = true; box.classList.add('f'); grid.active = false; inp.focus({ preventScroll: true }); return false; }
        return false;
      },
    };
  }

  // ------------------------------------------------------------------ navigation (tabs + stack)
  // Achievements gets its own tab once you're signed in to RetroAchievements.
  const tabList = () => [['Home', 'collection'], ['Systems', 'systems'], ...(RA.on ? [['Achievements', 'achievements']] : []), ['Apps', 'apps'], ['Search', 'search']];
  const Nav = (() => {
    let tab = 0, stack = [], view = null;
    function make(p) {
      if (p.kind === 'systems') return SystemsPage();
      if (p.kind === 'search') return SearchPage();
      if (p.kind === 'apps') return AppsPage();
      if (p.kind === 'achievements') return AchHub.page();
      const c = collection(p.key || 'all');
      return ({ covers: Covers, library: Library, calm: Calm, index: Index }[S.settings.layout] || Spotlight)(c);
    }
    function render(quiet) {
      { const a = document.activeElement; if (a && a.tagName === 'INPUT') a.blur(); }   // leaving a page puts its keyboard away
      const p = stack[stack.length - 1];
      document.querySelectorAll('#view .page:not(.out)').forEach(old => { if (quiet) old.remove(); else { old.classList.add('out'); setTimeout(() => old.remove(), 210); } });
      view = make(p);
      if (quiet) view.el.classList.add('quiet');
      if (stack.length === 1 && p.kind === 'collection' && S.settings.layout !== 'library') { view.el.prepend(HomeFilter.bar()); view.el.classList.add('has-hf'); }
      $('#view').append(view.el);
      if (!(view.item && view.item()) && p.kind !== 'systems') Bg.set(null, true);
      renderTop(); Hints.render();
    }
    // The tab bar is built once and kept: switching tabs only moves the highlight. Tab positions are measured
    // once and cached (re-measured when the size setting changes), so a switch never forces the new page's layout.
    let tabsBuilt = false, tabPos = null;
    function renderTop() {
      const p = stack[stack.length - 1], T = $('#tabs');
      if (stack.length > 1) { tabsBuilt = false; put(T, h('span.crumb', { 'data-k': 'b' }, h('kbd', { text: S.settings.swapAB ? 'A' : 'B' }), h('i', { text: tabList()[tab][0] }), p.title)); return; }
      if (!tabsBuilt) { put(T, [h('i.ind'), ...tabList().map(([t], k) => h('span', { text: t, onclick: () => setTab(k) }))]); tabsBuilt = true; tabPos = null; }
      T.querySelectorAll('span').forEach((e, k) => e.classList.toggle('on', k === tab));
      placeInd();
    }
    function placeInd() {
      const ind = $('#tabs .ind'); if (!ind) return;
      if (!tabPos) tabPos = [...$('#tabs').querySelectorAll('span')].map(e => [e.offsetLeft, e.offsetWidth]);
      const [l, w] = tabPos[tab] || [0, 0];
      ind.style.left = l + 'px'; ind.style.width = w + 'px';
    }
    addEventListener('resize', () => { tabPos = null; if (tabsBuilt) placeInd(); });
    if (document.fonts) document.fonts.ready.then(() => { tabPos = null; if (tabsBuilt) placeInd(); });   // widths change once Inter loads
    const root = k => ({ kind: tabList()[k][1], key: tabList()[k][1] === 'collection' && S.settings.layout !== 'library' ? HomeFilter.key : 'all' });
    function setTab(k) { const n = tabList().length; tab = (k + n) % n; stack = [root(tab)]; render(); if (S.settings.haptics) call('haptic', 'tick'); Sound.play('tab'); }
    return {
      get view() { return view; }, get depth() { return stack.length; }, tab: () => tab, setTab,
      push(p) { stack.push(p); render(); haptic('click'); },
      back() { if (stack.length < 2) return false; stack.pop(); render(); Sound.play('back'); return true; },
      home() { tab = 0; stack = [root(0)]; render(); },
      /** Home filter: a key, or +1 / -1 to step (wraps). */
      filter(k) {
        const list = HomeFilter.list().map(f => f[0]);
        if (typeof k === 'number') k = list[(list.indexOf(HomeFilter.key) + k + list.length) % list.length];
        if (!k || k === HomeFilter.key) return;
        HomeFilter.set(k); stack = [root(tab)]; render(); Sound.play('tab'); haptic('tick');
      },
      /** Go to a tab by what it shows ('achievements', 'search'…), closing menus on the way. */
      show(kind) { while (Overlays.length) popOverlay(true); const k = tabList().findIndex(t => t[1] === kind); if (k >= 0) setTab(k); },
      kind: () => (stack[0] || {}).kind,
      /** The tab bar changed (signed in or out): keep you on the same page if it's still there. */
      tabsChanged() { const kind = (stack[0] || {}).kind, k = tabList().findIndex(t => t[1] === kind); tabsBuilt = false; tabPos = null;
        if (k < 0) { tab = 0; stack = [root(0)]; render(true); } else { tab = k; renderTop(); } },
      refresh: render,
      remeasure() { tabPos = null; tabsBuilt = false; },
    };
  })();

  // ------------------------------------------------------------------ overlays
  const Overlays = [];
  function pushOverlay(o) { if (!o.silent) Sound.play('open'); Overlays.push(o); $('#layer').append(o.el); $('#layer').classList.add('open'); Hints.render(); }
  function popOverlay(quiet) {
    const o = Overlays.pop(); if (!o) return; if (quiet !== true) Sound.play('back');
    o.el.classList.add('out'); setTimeout(() => o.el.remove(), 220);
    if (!Overlays.length) $('#layer').classList.remove('open');
    o.onClose && o.onClose(); Hints.render();
  }
  const top = () => Overlays[Overlays.length - 1];
  /** Full-screen panels get a close button; it only shows once you've touched the screen. */
  const closeBtn = () => h('div.ov-close', { 'data-k': 'close' }, ic('close'));
  function scrollTo(ul, scroll, i) {
    const li = ul.children[i]; if (!li) return;
    const cs = getComputedStyle(scroll), pad = parseFloat(cs.paddingTop) + parseFloat(cs.paddingBottom);
    const H = scroll.clientHeight - pad, y = li.offsetTop - ul.offsetTop + li.offsetHeight / 2 - H / 2;   // the box's padding isn't room for rows
    glide(ul, 0, -clamp(y, 0, Math.max(0, ul.offsetHeight - H)));
  }
  function row(x, focused, onclick, onSeg) {
    const right = x.toggle != null ? h('i.sw', { class: x.toggle ? 'on' : '' })
      : x.radio != null ? h('i.radio', { class: x.radio ? 'on' : '' })
      : x.segment ? h('div.seg', null, x.segment.map(([k, l], j) => h('span', { class: k === x.current ? 'on' : '', text: l, onclick: onSeg ? e => { e.stopPropagation(); onSeg(j); } : null })))
      : x.value ? h('span.val', null, x.value, x.go ? ic('chev') : null)
      : x.go ? ic('chev', 'ic chev') : null;
    return h('li', { class: [focused ? 'f' : '', x.danger ? 'danger' : '', x.segment ? 'segrow' : ''].join(' '), onclick },
      x.icon ? ic(x.icon, 'lic') : x.thumb || null,
      h('div.lb', null, h('b', { text: x.label }), x.desc ? h('small', { text: x.desc }) : null), right);
  }

  /** Side sheet with a list: Options, choices and simple menus. */
  const Sheet = {
    open(o) {
      const items = (o.items || []).map(x => (x.check != null ? { ...x, radio: !!x.check, value: x.value || x.sub } : x)); let i = Math.max(0, items.findIndex(x => x.radio));
      const ul = h('ul.list'), scroll = h('div.list-scroll', null, ul);
      const el = h('div.ov', null, h('div.scrim', { onclick: popOverlay }),
        h('div.sheet', null, o.head || null, o.title ? h('h3', { text: o.title }) : null, o.desc ? h('p.desc', { text: o.desc }) : null, scroll));
      if (o.choice) el.classList.add('choice');
      let built = false, was = -1;
      const paint = () => {
        if (!built) { put(ul, items.map((x, k) => row(x, k === i, () => { i = k; act(); }))); built = true; }
        else { if (ul.children[was]) ul.children[was].classList.remove('f'); if (ul.children[i]) ul.children[i].classList.add('f'); }
        was = i; scrollTo(ul, scroll, i);
      };
      let chosen = false;
      function act() { const x = items[i]; if (!x) return; chosen = true; haptic('click'); popOverlay(true); x.run && x.run(); }
      pushOverlay({ el, hints: [['a', 'Select'], ['b', 'Close']], step: ax => (ax === 'y' ? (ul.children[0] || {}).offsetHeight || 60 : 0), onClose: () => { if (!chosen && o.onCancel) o.onCancel(); }, input(b) {
        if (b === 'up' || b === 'down') { i = clamp(i + (b === 'down' ? 1 : -1), 0, items.length - 1); paint(); haptic(); o.preview && o.preview(items[i]); }
        else if (b === 'a') act(); else if (b === 'b' || b === 'x') popOverlay();
      } });
      requestAnimationFrame(paint); paint();
    },
  };

  /** X on a game. */
  function options(it) {
    if (!it) return;
    const isRom = it.kind === 'rom', isPort = it.kind === 'app' && ['ports', 'pc'].includes(it.platform), isUtil = it.kind === 'app' && it.platform === 'apps';
    if (isUtil) return Sheet.open({ head: sheetHead(it), items: [
      { icon: 'play', label: 'Open', run: () => launch(it, '', true) },
      { icon: 'trash', label: 'Uninstall', danger: true, run: () => call('uninstall', it.id) },
      { icon: 'appInfo', label: 'App info', desc: 'Storage, permissions, notifications', run: () => call('openAppInfo', it.id) },
      { icon: 'pad', label: 'This is a game', desc: 'Show it with your games', run: () => { call('setOverride', it.id, 'platform', 'android'); reload(); toast(`${it.title} is now with your games`); } },
      { icon: 'eyeOff', label: 'Hide', danger: true, run: () => { call('setFlag', it.id, 'hidden', true); it.stats.hidden = true; Nav.refresh(); } },
    ] });
    const items = [
      { icon: 'play', label: playLabel(it), run: () => launch(it) },
      { icon: it.stats.favorite ? 'starOn' : 'star', label: it.stats.favorite ? 'Remove from Favorites' : 'Add to Favorites', run: () => { call('setFlag', it.id, 'favorite', !it.stats.favorite); it.stats.favorite = !it.stats.favorite; toast(it.stats.favorite ? 'Added to Favorites' : 'Removed from Favorites'); Nav.refresh(); } },
      { icon: 'info', label: 'Details', run: () => Details.open(it) },
      it.discs ? { icon: 'disc', go: true, label: 'Choose disc', desc: `Disc ${discToPlay(it).discNo} of ${it.discs.length}`, run: () => {
        const cur = discToPlay(it);
        Sheet.open({ title: 'Choose disc', desc: 'Starts this disc. Next time, the game opens on the disc you played last.', items: it.discs.map(id => S.byId.get(id)).filter(Boolean).map(d => ({
          label: `Disc ${d.discNo}`, desc: d.file, check: d === cur, run: () => { const own = d.ownStats || d.stats; own.last = Date.now(); launch(it); } })) });
      } } : null,
      Nav.kind() === 'collection' && Nav.depth >= 1 ? { icon: 'sort', go: true, label: 'Sort games', desc: (SORTS.find(x => x[0] === sortOf()) || SORTS[0])[1], run: chooseSort } : null,
      isRom && resolveRef(it) && !resolveRef(it).startsWith('chooser') ? { icon: 'appInfo', label: `Open ${emuName(resolveRef(it).split(':')[0])}`, desc: 'Settings, controls and drivers, without starting the game', run: () => openEmulator(resolveRef(it)) } : null,
      isRom ? { icon: 'pad', go: true, label: 'Play with…', desc: emuName(resolveRef(it)), run: () => playWith(it) } : null,
      isPort ? { icon: 'link', go: true, label: 'Port of…', desc: it.portGame ? `Uses your ${it.portGame} disc` : 'Link the game it plays', run: () => portOf(it) } : null,
      { icon: 'image', label: 'Change cover', run: () => call('pickImage', it.id, 'boxart') },
      { icon: 'pencil', label: 'Rename', run: () => Text.ask('Rename', it.title, v => { if (v == null || !v.trim()) return; call('setOverride', it.id, 'title', v.trim()); reload(); }) },
      { icon: 'refresh', label: 'Find artwork again', run: () => { call('scrape', JSON.stringify([it.id]), JSON.stringify(S.settings.scrapeKinds), true); toast('Getting artwork…'); } },
      it.isGame ? { icon: 'trophy', label: it.stats.completed ? 'Not completed' : 'Mark as completed', desc: it.stats.completed ? 'Takes it off your completed list' : 'Counts on your profile', run: () => { it.stats.completed = !it.stats.completed; call('setFlag', it.id, 'completed', it.stats.completed); toast(it.stats.completed ? `${it.title} is completed. Nice.` : 'Not completed'); Nav.refresh(true); } } : null,
      it.stats.last ? { icon: 'clock', label: 'Remove from Continue playing', run: () => { call('clearHistory', it.id); it.stats.last = 0; Nav.refresh(); } } : null,
      it.kind === 'app' ? { icon: 'appInfo', label: 'App info', desc: 'Storage, permissions, notifications', run: () => call('openAppInfo', it.id) } : null,
      it.kind === 'app' ? { icon: 'trash', label: 'Uninstall', danger: true, run: () => call('uninstall', it.id) } : null,
      { icon: 'eyeOff', label: 'Hide this game', danger: true, run: () => { call('setFlag', it.id, 'hidden', true); it.stats.hidden = true; toast(`${it.title} is hidden. Settings › Library › Hidden games brings it back.`, 3400); Nav.refresh(); } },
    ].filter(Boolean);
    Sheet.open({ head: sheetHead(it), items });
  }
  const sheetHead = it => h('div.hd', null, it.kind === 'app' && it.platform === 'apps' && it.icon ? h('img.appic', { src: it.icon, alt: '' }) : h('div.mini', null, cover(it)),
    h('div', null, h('b', { text: it.title }), h('small', { text: it.appTitle ? `Native port · ${it.appTitle}` : it.platform === 'apps' ? 'App' : sysName(it) })));
  /** Opens the emulator app on its own (its menus and settings), not the game. */
  function openEmulator(ref) {
    const e = S.emus[(ref || '').split(':')[0]];
    if (!e) return toast('That emulator isn’t installed');
    haptic('click');
    if (!(e.packages || []).some(pk => call('openPackage', pk))) toast(`Couldn’t open ${e.name}`);
  }
  function playWith(it) {
    const cur = it.emulator || '';
    Sheet.open({ choice: true, title: 'Play with…', desc: 'Choose an emulator for this game only. Other games keep the system default.', items: [
      { label: 'System default', desc: emuName(resolveRef({ ...it, emulator: null })), check: !cur, run: () => { call('setOverride', it.id, 'emulator', ''); it.emulator = null; toast('Using the system default'); } },
      ...refsFor(it.platform).filter(r => refInstalled(r)).map(r => ({ label: emuName(r), check: cur === r, run: () => { call('setOverride', it.id, 'emulator', r); it.emulator = r; toast(`${it.title} now opens in ${emuName(r)}`); } })),
      { icon: 'pad', label: `All ${P(it.platform).name} games…`, desc: `Now: ${emuName(resolveRef({ ...it, emulator: null }))}`, go: true, run: () => chooseEmu(P(it.platform)) },
    ] });
  }
  function portOf(app) {
    const links = S.settings.portLinks, cur = app.id in links ? links[app.id] : null;
    const setLink = v => {
      const next = { ...links }; if (v === null) delete next[app.id]; else next[app.id] = v;
      S.settings.portLinks = next; saveSettings(); reload();
      const g = v && S.byId.get(v); toast(g ? `${app.title} now plays ${g.title}` : v === '' ? 'Not linked to a game' : 'Matching automatically');
    };
    Sheet.open({ choice: true, title: `What does ${app.title} play?`, desc: 'Pick the game whose disc image this port uses. It’s hidden from your lists and the port takes its artwork.', items: [
      { label: 'Automatic', desc: 'Match by name', check: cur === null, run: () => setLink(null) },
      { label: 'Not a port', desc: 'Show it as its own game', check: cur === '', run: () => setLink('') },
      ...S.items.filter(i => i.kind === 'rom').sort(byTitle).map(r => ({ label: r.title, desc: P(r.platform).name, check: cur === r.id, run: () => setLink(r.id) })),
    ] });
  }

  /** Details: big art, facts, description. */
  const Details = {
    open(it) {
      const m = it.meta, st = it.stats, facts = [];
      if (m.year) facts.push(['Released', String(m.year).slice(0, 4)]);
      if (m.genre) facts.push(['Genre', m.genre.split(/[;,/]/)[0]]);
      if (m.developer) facts.push(['Studio', m.developer]);
      if (m.players) facts.push(['Players', m.players]);
      facts.push(['Play time', st.seconds ? dur(st.seconds) : 'Not played yet']);
      if (st.last) facts.push(['Last played', ago(st.last)]);
      facts.push(it.kind === 'rom' ? ['Opens in', emuName(resolveRef(it))] : ['Runs as', it.platform === 'android' || it.platform === 'apps' ? 'Android app' : 'Native port']);
      facts.push(['System', P(it.platform).name]);
      const rp = RA.prog(it), aw = RA.award(it) || (st.completed ? 'Completed' : null);
      if (rp) facts.splice(Math.min(4, facts.length), 0, ['Achievements', aw && rp.n === rp.max ? `${aw} · ${rp.max}` : `${rp.n} of ${rp.max}`]);
      else if (aw) facts.splice(Math.min(4, facts.length), 0, ['Status', aw]);
      let b = 0;
      const favTxt = () => (it.stats.favorite ? '★  Favorite' : '☆  Favorite');
      const btns = [h('span.btn.primary', null, playLabel(it)), h('span.btn', null, favTxt()), rp ? h('span.btn', null, ic('trophy'), 'Achievements') : null, h('span.btn', null, 'Options')].filter(Boolean);
      const ACT = ['play', 'fav', ...(rp ? ['ach'] : []), 'opts'];
      const paintB = () => btns.forEach((x, k) => x.classList.toggle('f', k === b));
      const art = wideArt(it);
      const shots = [...new Set([it.media.snap, it.media.title, it.media.fanart2, it.media.fanart3, it.media.fanart].filter(u => u && u !== art))].slice(0, 3);
      const el = h('div.ov', null, closeBtn(), h('div.dt', { class: shots.length ? 'has-shots' : '' }, art ? h('div.art', { style: { backgroundImage: cssUrl(sized(art, 1280)) } }) : null, h('div.sh'),
        h('div.in', null, h('div.box', null, cover(it, true)),
          h('div.tx', null, logoUrl(it) ? h('img.logo', { src: logoUrl(it), alt: it.title }) : h('h1', { text: it.title }), metaLine(it, true),
            h('p', { text: m.synopsis || (it.portGame ? `Native port of ${it.portGame}.` : '') }),
            h('div.btns', null, btns), h('dl', null, facts.slice(0, 8).map(([k, v]) => h('div', null, h('dt', { text: k }), h('dd', { text: v })))),
            shots.length ? h('div.shots', null, shots.map((u, k) => h('div.shot', { style: { '--k': k } }, h('img', { src: sized(u, 520), alt: '', decoding: 'async', onerror: e => e.target.parentNode.remove() })))) : null))));
      paintB();
      const act = () => {
        const w = ACT[b];
        if (w === 'play') { popOverlay(true); launch(it); }
        else if (w === 'fav') { call('setFlag', it.id, 'favorite', !it.stats.favorite); it.stats.favorite = !it.stats.favorite; btns[1].textContent = favTxt(); haptic('click'); }
        else if (w === 'ach') { haptic('click'); Achievements.open(it); }
        else { popOverlay(true); options(it); }
      };
      btns.forEach((x, k) => { x.onclick = () => { b = k; paintB(); act(); }; });
      pushOverlay({ el, hints: [['a', 'Select'], ['b', 'Back']], onClose: () => Nav.refresh(true), input(k) {
        if (k === 'left' || k === 'right') { b = clamp(b + (k === 'right' ? 1 : -1), 0, btns.length - 1); paintB(); haptic(); }
        else if (k === 'a') act(); else if (k === 'b' || k === 'r3') popOverlay(); else if (k === 'x') { popOverlay(); options(it); }
      } });
    },
  };

  // ------------------------------------------------------------------ RetroAchievements
  // Achievements unlock inside the emulator (signed in to the same account). Alcove shows your profile, matches every
  // game to its RetroAchievements set (the official file hash for cartridges, the title for discs), shows progress and
  // badges per game, and a card when you come back from a game having earned some.
  const AWARD = { mastered: 'Mastered', completed: 'Completed', 'beaten-hardcore': 'Beaten', 'beaten-softcore': 'Beaten' };
  const raDate = d => (d ? Date.parse(String(d).replace(' ', 'T') + (/[zZ+]|-\d\d:\d\d$/.test(d) ? '' : 'Z')) : 0);
  const RA = (() => {
    let st = { signedIn: false, matches: {}, sets: {}, progress: {} }, n = 0;
    const reqs = {};
    const R = {
      summary: null, played: null,
      get on() { return !!st.signedIn; }, get user() { return st.user || ''; },
      load(sync, force) {
        const was = !!st.signedIn;
        st = parse(call('getRAState', !!sync, !!force), null) || st;
        if (was !== !!st.signedIn && Nav.depth) Nav.tabsChanged();
        R.summary = R.on ? parse(call('getRetroAchievements', !!force), R.summary) : null;
      },
      gid: it => (R.on && it && it.kind === 'rom' && st.matches[it.id]) || 0,
      /** {n, hc, max, award} for a game in your library with an achievement set, else null. */
      prog(it) {
        const g = R.gid(it); if (!g) return null;
        const p = st.progress[g] || {}, s = st.sets[g] || {};
        return { n: p.n || 0, hc: p.hc || 0, max: p.max || s.max || 0, award: p.award || null, points: s.points || 0 };
      },
      award: it => { const p = R.prog(it); return p && AWARD[p.award] || null; },
      all: () => st.progress,
      earnedTotal: () => Object.values(st.progress).reduce((a, p) => a + (p.n || 0), 0),
      awards: () => Object.values(st.progress).filter(p => AWARD[p.award]),
      game(g, force, cb) { const id = 'a' + (++n); reqs[id] = cb; const c = parse(call('getRAGame', id, g, !!force), null); if (c) cb(c, true); },
      signIn() { SignIn.open(); },
      /** Checks the account → cb({ok, error?, user?, avatar?, points?}). */
      check(u, k, cb) {
        const id = 's' + (++n);
        // the name (not the key) is kept in settings.json too, in the Alcove folder: it survives a reinstall, so signing
        // back in is pre-filled. The key stays in app-private storage only.
        reqs[id] = r => { if (r && r.ok) { S.settings.raUser = r.user; saveSettings(); R.load(true, true); renderStatus(); Settings.repaint(); Profile.repaint(); } cb(r || { ok: false }); };
        call('raSignIn', id, u, k);
      },
      /** The name you last signed in with (kept through a reinstall), when you're signed out now. */
      get lastUser() { return !R.on && S.settings.raUser || ''; },
      signOut() { call('raSignOut'); delete S.settings.raUser; saveSettings(); st = { ...st, signedIn: false, user: null, progress: {} }; R.summary = null; Nav.tabsChanged(); toast('Signed out of RetroAchievements'); renderStatus(); Settings.repaint(); Profile.repaint(); },
      /** Back from a game: fetch that game's unlocks; anything new gets a card. */
      afterPlay() {
        const it = R.played; R.played = null;
        if (!R.on) return;
        call('getRAState', true, true);   // progress everywhere → odinOnRAState
        const g = R.gid(it); if (!g) return;
        const before = (st.progress[g] || {}).n || 0;
        R.game(g, true, gm => {
          const got = gm.achievements.filter(a => a.earned).sort((a, b) => raDate(b.earned) - raDate(a.earned));
          st.progress[g] = { ...(st.progress[g] || {}), n: gm.n, hc: gm.hc, max: gm.max, award: gm.award };
          const fresh = got.slice(0, Math.max(0, got.length - before));
          if (fresh.length) setTimeout(() => Reward.show(it, gm, fresh), document.body.classList.contains('launching') ? 1300 : 300);
        });
      },
    };
    window.odinOnRAState = s => {
      if (!s) return; const was = R.on; st = s; if (was !== R.on) Nav.tabsChanged(); Profile.repaint();
      if (!top() && performance.now() - lastInput > 1200) Nav.refresh(true);
    };
    window.odinOnRAGame = (id, g) => { const cb = reqs[id]; delete reqs[id]; if (cb && g) cb(g, false); };
    window.odinOnRASignIn = (id, r) => { const cb = reqs[id]; delete reqs[id]; cb && cb(r); };
    window.odinOnRA = s => { if (!R.on) return; R.summary = s; renderStatus(); Profile.repaint(); if (Nav.kind() === 'achievements' && !top()) Nav.refresh(true); };
    return R;
  })();

  /** The card that slides in when you come back with new achievements: the newest badge, its name, how many. */
  const Reward = {
    show(it, gm, fresh) {
      const a = fresh[0], pts = fresh.reduce((s, x) => s + (x.points || 0), 0);
      const done = AWARD[gm.award] && fresh.length && gm.n === gm.max;
      const el = h('div.rw', null, h('img.rw-b', { src: a.badge, alt: '' }),
        h('div.rw-t', null, h('small', { text: done ? `${AWARD[gm.award]} · ${gm.title}` : fresh.length > 1 ? `${fresh.length} achievements unlocked` : 'Achievement unlocked' }),
          h('b', { text: a.title }), h('span', { text: `${it.title} · +${pts} points · ${gm.n} of ${gm.max}` })));
      document.body.append(el);
      Sound.play('select');
      requestAnimationFrame(() => el.classList.add('on'));
      el.onclick = () => { el.remove(); Achievements.open(it); };
      setTimeout(() => { el.classList.remove('on'); setTimeout(() => el.remove(), 500); }, 5200);
    },
  };

  /** One game's achievements: progress on the left, every achievement on the right (locked ones dimmed). */
  const Achievements = {
    open(it, gidOverride) {
      const g = gidOverride || RA.gid(it); if (!g) return;
      let i = 0, data = null;
      const ul = h('ul.list.ac-list'), scroll = h('div.list-scroll', null, ul);
      const side = h('aside.ac-side');
      const el = h('div.ov', null, closeBtn(), h('div.ac', null, !it.away && wideArt(it) ? h('div.ac-art', { style: { backgroundImage: cssUrl(sized(wideArt(it), 1280)) } }) : null, h('i.ac-sh'),
        h('div.ac-in', null, side, h('section', null, h('h3', { text: 'Achievements' }), scroll))));
      const pct = (a, b) => (b ? Math.round(a * 100 / b) : 0);
      function paintSide() {
        const p = data || (it.away ? null : RA.prog(it)) || { n: 0, max: 0 };
        const earnedPts = data ? data.achievements.filter(a => a.earned).reduce((s, a) => s + a.points, 0) : 0;
        const allPts = data ? data.achievements.reduce((s, a) => s + a.points, 0) : 0;
        put(side, h('div.ac-box', { class: it.away ? 'icon' : '' }, it.away ? h('img', { src: it.media.boxart, alt: '' }) : cover(it, true)),
          h('b.ac-title', { text: it.title }), h('small', { text: it.away ? `${it.raConsole} · Not on this device` : P(it.platform).name }),
          h('div.ac-num', null, h('b', { text: String(p.n) }), h('span', { text: ` of ${p.max}` })),
          h('i.bar', null, h('i', { style: { width: pct(p.n, p.max) + '%' } })),
          h('p', { text: [allPts ? `${earnedPts} of ${allPts} points` : '', p.hc && p.hc === p.n ? 'Hardcore' : ''].filter(Boolean).join(' · ') }),
          AWARD[p.award] ? h('span.chip.gold', null, ic('trophy'), AWARD[p.award]) : null,
          h('p.ac-note', { text: 'Achievements unlock while you play, in an emulator signed in to RetroAchievements.' }));
      }
      function paint() {
        if (!data) { put(ul, h('li.ac-load', null, h('div.lb', null, h('b', { text: 'Loading achievements…' })))); return; }
        if (!data.achievements.length) { put(ul, h('li.ac-load', null, h('div.lb', null, h('b', { text: 'No achievements for this game yet' })))); return; }
        put(ul, data.achievements.map((a, k) => h('li', { class: [a.earned ? 'got' : 'lock', k === i ? 'f' : ''].join(' '), onclick: () => { i = k; mark(); } },
          h('img.badge', { src: a.earned ? a.badge : a.badge.replace(/\.png$/, '_lock.png'), alt: '', loading: 'lazy' }),
          h('div.lb', null, h('b', { text: a.title }), h('small', { text: a.desc })),
          h('div.ac-pt', null, h('b', { text: `${a.points}` }), h('small', { text: a.earned ? ago(raDate(a.earned)) : a.rarity != null ? `${a.rarity < 1 ? a.rarity.toFixed(1) : Math.round(a.rarity)}% have it` : '' })))));
        scrollTo(ul, scroll, i);
      }
      const mark = () => { [...ul.children].forEach((li, k) => li.classList.toggle('f', k === i)); scrollTo(ul, scroll, i); };
      paintSide(); paint();
      RA.game(g, false, gm => { data = gm; paintSide(); paint(); });
      pushOverlay({ el, hints: [['b', 'Back']], step: ax => (ax === 'y' ? (ul.children[0] || {}).offsetHeight || 60 : 0), input(b) {
        if ((b === 'up' || b === 'down') && data && data.achievements.length) { const k = clamp(i + (b === 'down' ? 1 : -1), 0, data.achievements.length - 1); if (k !== i) { i = k; mark(); haptic(); } }
        else if (b === 'b' || b === 'a') popOverlay();
      } });
    },
  };


  /** Points as people expect to read them: hardcore points, or softcore ones if that's all you have. */
  const raPoints = sm => !sm ? '' : sm.points ? `${sm.points.toLocaleString()} points` : sm.softcore ? `${sm.softcore.toLocaleString()} softcore points` : '0 points';

  /** Achievements tab (shown once you're signed in): who you are on RetroAchievements, every game with a set (the
   *  ones you've started first), and your latest unlocks. X: account options. */
  const AchHub = (() => {
    let fi = 0;   // kept across redraws; -1 = the Options button
    function entries() {
      const lib = S.items.filter(i => RA.gid(i) && !portHidden(i) && !i.stats.hidden);
      const seen = new Set(lib.map(i => RA.gid(i)));
      const prog = RA.all();
      // games you've earned in that aren't on this device
      const away = Object.entries(prog).filter(([g]) => !seen.has(+g)).map(([g, p]) => ({ id: 'ra' + g, raGid: +g, kind: 'rom', platform: '', raConsole: p.console, title: p.title, media: p.icon ? { boxart: p.icon } : {}, meta: {}, stats: {}, away: true }));
      const pr = it => (it.away ? { n: prog[it.raGid].n || 0, max: prog[it.raGid].max || 0, award: prog[it.raGid].award } : RA.prog(it));
      const all = [...lib, ...away].map(it => ({ it, p: pr(it) }));
      const rank = x => [x.p.n > 0 ? 1 : 0, x.it.away ? 0 : 1, x.it.stats.last || 0];
      return all.sort((a, b) => { const A = rank(a), B = rank(b); return B[0] - A[0] || B[1] - A[1] || B[2] - A[2] || a.it.title.localeCompare(b.it.title); });
    }
    function page() {
      const COLS = 2;
      const opts = h('span.btn.ah-opts', { onclick: () => { fi = -1; mark(); Profile.account(); } }, h('kbd', { text: 'X' }), 'Options');
      const grid = h('div.ah-grid'), clip = h('div.ah-clip', null, grid), hd = h('header.ah-hd'), side = h('ul.list.ah-recent');
      const count = h('small.ah-count');
      const el = h('div.page.ah', null, h('i.ah-glow'), hd,
        h('div.ah-body', null, h('section.ah-games', null, h('div.ah-h', null, h('h4', { text: 'Your games' }), count, opts), clip),
          h('aside', null, h('div.ah-h', null, h('h4', { text: 'Recent unlocks' })), side)));
      const sm = RA.summary || {}, list = entries();
      const earned = RA.earnedTotal(), started = list.filter(x => x.p.n > 0).length, done = list.filter(x => AWARD[x.p.award]).length;
      const stat = (v, l) => h('div.ah-st', null, h('b', { text: v }), h('small', { text: l }));
      put(hd, sm.avatar ? h('img.av', { src: sm.avatar, alt: '' }) : h('i.av', null, ic('user')),
        h('div.ah-who', null,
          h('h2', { text: sm.user || RA.user }),
          sm.motto ? h('p.ah-motto', { text: `“${sm.motto}”` }) : null,
          h('p.ah-sub', null, sm.presence ? h('span.ah-live', null, h('i'), sm.presence) : null, sm.since ? `Member since ${new Date(raDate(sm.since)).toLocaleDateString([], { month: 'long', year: 'numeric' })}` : null)),
        h('div.ah-stats', null,
          stat(sm.points ? sm.points.toLocaleString() : (sm.softcore || 0).toLocaleString(), sm.points ? 'Points' : 'Softcore points'),
          stat(earned.toLocaleString(), 'Unlocked'),
          stat(String(started), started === 1 ? 'Game started' : 'Games started'),
          stat(String(done), 'Beaten')));
      count.textContent = list.length ? `${list.length} with achievements` : '';
      put(grid, list.length ? list.map(({ it, p }, k) => {
        const pct = p.max ? Math.floor(p.n * 100 / p.max) : 0, aw = AWARD[p.award];
        return h('div.ah-card', { class: [it.away ? 'away' : '', aw ? 'won' : ''].join(' '), onclick: () => { if (fi === k) openGame(k); else { fi = k; mark(); haptic(); } } },
          h('div.ah-cv', null, it.away ? h('img', { src: it.media.boxart, alt: '' }) : cover(it)),
          h('div.ah-tx', null,
            h('b', { text: it.title }),
            h('small', { text: it.away ? `${it.raConsole} · Not on this device` : P(it.platform).name }),
            h('div.ah-pr', null, h('i.bar', null, h('i', { style: { width: Math.max(p.n ? 2 : 0, pct) + '%' } })),
              h('div.ah-nums', null, h('span', { text: `${p.n} of ${p.max}` }), aw ? h('span.chip.gold', null, ic('trophy'), aw) : h('span.ah-pct', { text: `${pct}%` })))));
      }) : h('p.pf-empty', { text: 'Matching your games… Games with achievements show up here.' }));
      const badges = (sm.badges || []).slice(0, 8);
      put(side, badges.length ? badges.map(b => h('li', null, h('img.badge', { src: b.badge, alt: '' }),
        h('div.lb', null, h('b', { text: b.title }), h('small', { text: `${b.game} · ${ago(raDate(b.date))}` })), h('span.pts', { text: `+${b.points}` })))
        : h('li.ah-none', null, h('div.lb', null, h('b', { text: 'Nothing yet' }), h('small', { text: 'Your next unlock shows up here' }))));
      fi = list.length ? clamp(fi, -1, list.length - 1) : -1;
      function mark() {
        opts.classList.toggle('f', fi === -1);
        [...grid.children].forEach((c, k) => c.classList.toggle('f', k === fi));
        const sel = list[fi]; Bg.set(sel && !sel.it.away ? sel.it : null);   // the highlighted game's art, softly, like Home
        const c = grid.children[Math.max(0, fi)]; if (!c || !c.classList.contains('ah-card')) return;
        const H = clip.clientHeight, y = fi < 0 ? 0 : c.offsetTop, max = Math.max(0, grid.scrollHeight - H);
        glide(grid, 0, -clamp(y - H * .3, 0, max));
      }
      function openGame(k) { const x = list[k]; if (!x) return; haptic('click'); Achievements.open(x.it, x.it.away ? x.it.raGid : 0); }
      requestAnimationFrame(mark);
      return {
        el, item: () => null, hints: [['a', 'Open'], ['x', 'Options']],
        step: ax => (ax === 'y' ? ((grid.children[0] || {}).offsetHeight || 100) : 0),
        input(b) {
          const n = list.length;
          if (b === 'x') { Profile.account(); return true; }
          if (fi === -1) {
            if (b === 'down' && n) { fi = 0; mark(); haptic(); return true; }
            if (b === 'a') { Profile.account(); return true; }
            return b === 'left' || b === 'right' || b === 'up';
          }
          let k = fi;
          if (b === 'up' && fi < COLS) { fi = -1; mark(); haptic(); return true; }
          if (b === 'left') k = fi % COLS ? fi - 1 : fi; else if (b === 'right') k = fi % COLS < COLS - 1 && fi + 1 < n ? fi + 1 : fi;
          else if (b === 'up') k = fi - COLS; else if (b === 'down') k = fi + COLS < n ? fi + COLS : (Math.floor(fi / COLS) < Math.floor((n - 1) / COLS) ? n - 1 : fi);
          else if (b === 'a') { openGame(fi); return true; }
          else return false;
          if (k !== fi) { fi = k; mark(); haptic(); }
          return true;
        },
      };
    }
    return { page };
  })();

  /** Profile (Select, or the picture top right): your play time, what you've finished, and RetroAchievements. */
  const Profile = (() => {
    let cur = null;
    const isDone = it => !!it.stats.completed || !!RA.award(it);
    const games = () => S.items.filter(i => i.isGame && !portHidden(i));
    function avatar(big) {
      const s = RA.summary;
      if (s && s.avatar) return h('img.av', { src: s.avatar, alt: '', onerror: e => e.target.replaceWith(h('i.av', null, ic('user'))) });
      return h('i.av', { class: big ? 'big' : '' }, ic('user'));
    }
    function open() {
      if (cur) return;
      if (RA.on) { call('getRetroAchievements', false); call('getRAState', true, false); }
      const inner = h('div.pf-in'), scroll = h('div.pf-scroll', null, inner);
      const el = h('div.ov', null, h('div.pf', null, scroll), closeBtn());
      let focus = [], fi = 0;
      function build() {
        const all = games(), ps = parse(call('getPlayStats'), null) || { days: [], sessions: 0, longest: 0 };
        const total = all.reduce((a, i) => a + (i.stats.seconds || 0), 0);
        const played = all.filter(i => (i.stats.seconds || 0) >= 60);
        const done = all.filter(isDone).sort((a, b) => (b.stats.last || 0) - (a.stats.last || 0));
        const most = played.slice().sort((a, b) => b.stats.seconds - a.stats.seconds).slice(0, 5);
        const days = ps.days || [], week = days.slice(-7).reduce((a, b) => a + b, 0);
        const s = RA.summary;
        focus = [];
        const F = (node, run, col = 0) => { focus.push({ node, run, col }); return node; };

        const hd = h('header.pf-hd', null, avatar(true),
          h('div', null,
            h('h2', { text: RA.on ? (s && s.user) || RA.user : 'You' }),
            h('p', { text: RA.on ? [raPoints(s) || null, s && s.rank ? `Rank #${s.rank.toLocaleString()}` : null, s && s.since ? `Member since ${s.since.slice(0, 4)}` : null].filter(Boolean).join(' · ') || 'RetroAchievements'
              : 'Sign in to RetroAchievements to see your achievements here' })),
          F(h('span.btn', { class: RA.on ? '' : 'primary' }, ic('trophy'), RA.on ? 'Achievements' : RA.lastUser ? 'Sign back in' : 'Sign in'), () => (RA.on ? Nav.show('achievements') : RA.signIn())));

        const tile = (v, l) => h('div.pf-tile', null, h('b', { text: v }), h('small', { text: l }));
        const tiles = h('div.pf-tiles', null,
          tile(total ? dur(total) : '0 min', 'Play time'),
          tile(String(played.length), played.length === 1 ? 'Game played' : 'Games played'),
          tile(String(done.length), 'Completed'),
          RA.on ? tile(RA.earnedTotal().toLocaleString(), 'Achievements') : tile(ps.longest ? dur(ps.longest) : '—', 'Longest session'));

        // the last 26 weeks, one square a day, brighter the longer you played
        const lv = sec => (sec <= 0 ? 0 : sec < 1800 ? 1 : sec < 3600 ? 2 : sec < 7200 ? 3 : 4);
        const pad = (new Date().getDay() + 6) % 7;   // today's weekday, Monday first: the grid ends on today
        const cells = [];
        const n = days.length;
        const start = ((n - 1 - pad) % 7 + 7) % 7;   // cells before the first Monday column
        for (let k = start; k < n; k++) cells.push(h('i', { class: 'l' + lv(days[k]) }));
        const heat = h('section.pf-act', null,
          h('div.pf-h', null, h('h4', { text: 'Activity' }), h('small', { text: [week ? `${dur(week)} this week` : 'Nothing this week yet', ps.sessions ? `${ps.sessions} ${ps.sessions === 1 ? 'session' : 'sessions'}` : null, ps.longest ? `longest ${dur(ps.longest)}` : null].filter(Boolean).join(' · ') })),
          h('div.pf-heat', null, cells));

        const gameRow = (it, col) => {
          const p = RA.prog(it), aw = RA.award(it) || (it.stats.completed ? 'Completed' : null);
          return F(h('li', null, h('div.mini', null, cover(it)),
            h('div.lb', null, h('b', { text: it.title }), h('small', { text: [dur(it.stats.seconds), P(it.platform).short || P(it.platform).name].filter(Boolean).join(' · ') })),
            aw ? h('span.chip.gold', null, ic('trophy'), aw) : p && p.max ? h('div.pf-p', null, h('small', { text: `${p.n}/${p.max}` }), h('i.bar', null, h('i', { style: { width: Math.round(p.n * 100 / p.max) + '%' } }))) : null),
            () => (RA.gid(it) ? Achievements.open(it) : Details.open(it)), col);
        };
        const left = h('section', null, h('h4', { text: 'Most played' }),
          most.length ? h('ul.list.pf-list', null, most.map(it => gameRow(it, 0))) : h('p.pf-empty', { text: 'Play something and it shows up here.' }),
          done.length ? h('ul.list.pf-list', null, F(h('li', null, ic('trophy', 'lic'), h('div.lb', null, h('b', { text: 'Completed games' }), h('small', { text: `${done.length} finished` })), ic('chev', 'ic chev')), () => completed(done), 0)) : null);

        let right;
        if (RA.on) {
          const badges = ((s && s.badges) || []).slice(0, 6);
          right = h('section', null, h('h4', { text: 'Recent achievements' }),
            badges.length ? h('ul.list.pf-list', null, badges.map(b => {
              const it = S.items.find(i => RA.gid(i) && RA.gid(i) === b.gameId);
              return F(h('li', null, h('img.badge', { src: b.badge, alt: '' }), h('div.lb', null, h('b', { text: b.title }), h('small', { text: `${b.game} · ${ago(raDate(b.date))}` })), h('span.pts', { text: `+${b.points}` })),
                () => (it ? Achievements.open(it) : toast(b.desc || b.title, 3200)), 1);
            })) : h('p.pf-empty', { text: s ? 'Earn an achievement and it shows up here.' : 'Loading…' }));
        } else {
          right = h('section', null, h('h4', { text: 'Achievements' }),
            h('p.pf-empty', { text: 'Sign in with your RetroAchievements account to see progress and badges for each game, and a card when you earn one. Achievements unlock in your emulator, so sign in there too: RetroArch, PPSSPP, DuckStation and others.' }),
            h('ul.list.pf-list', null, F(h('li', null, ic('trophy', 'lic'), h('div.lb', null, h('b', { text: RA.lastUser ? `Sign back in as ${RA.lastUser}` : 'Sign in' }), h('small', { text: RA.lastUser ? 'Your name is filled in already' : 'Username and Web API key' })), ic('chev', 'ic chev')), () => RA.signIn(), 1)));
        }
        // play time per system, longest first
        const bySys = {}; played.forEach(i => { bySys[i.platform] = (bySys[i.platform] || 0) + i.stats.seconds; });
        const sysTop = Object.entries(bySys).sort((x, y) => y[1] - x[1]).slice(0, 4), sysMax = sysTop.length ? sysTop[0][1] : 1;
        const sysEl = h('section.pf-sys', null, h('div.pf-h', null, h('h4', { text: 'By system' })),
          sysTop.length ? sysTop.map(([pid, sec]) => h('div.pf-sr', null, h('span', { text: P(pid).name }), h('small', { text: dur(sec) }),
            h('i.bar', null, h('i', { style: { width: Math.max(3, Math.round(sec * 100 / sysMax)) + '%' } })))) : h('p.pf-empty', { text: 'Nothing played yet.' }));
        put(inner, hd, tiles, h('div.pf-mid', null, heat, sysEl), h('div.pf-cols', null, left, right));
        fi = clamp(fi, 0, focus.length - 1); mark();
      }
      function mark() {
        focus.forEach((f, k) => f.node.classList.toggle('f', k === fi));
        const f = focus[fi]; if (!f) return;
        const H = scroll.clientHeight, y = f.node.getBoundingClientRect().top - inner.getBoundingClientRect().top;
        const max = Math.max(0, inner.offsetHeight - H);
        glide(inner, 0, -clamp(y - H * .45, 0, max));
      }
      function move(d) {
        const f = focus[fi]; if (!f) return;
        let k = -1;
        if (fi === 0) { if (d === 'down') { k = focus.findIndex((x, j) => j > 0 && x.col === 0); if (k < 0) k = 1; } }
        else if (d === 'up' || d === 'down') {
          const step = d === 'down' ? 1 : -1;
          for (let j = fi + step; j > 0 && j < focus.length; j += step) if (focus[j].col === f.col) { k = j; break; }
          if (k < 0 && d === 'up') k = 0;
        } else {
          const col = d === 'right' ? 1 : 0; if (fi === 0 || f.col === col) return;
          const mine = focus.filter(x => x.col === f.col).indexOf(f), others = focus.map((x, j) => [x, j]).filter(([x, j]) => j > 0 && x.col === col);
          if (others.length) k = others[Math.min(mine, others.length - 1)][1];
        }
        if (k >= 0 && k < focus.length && k !== fi) { fi = k; mark(); haptic(); }
      }
      cur = { el, hints: [['a', 'Select'], ['b', 'Close']], repaint: build, step: ax => (ax === 'y' ? 70 : 0),
        onClose: () => { cur = null; }, onResume: () => build(),
        input(b) {
          if (/^(up|down|left|right)$/.test(b)) move(b);
          else if (b === 'a') { const f = focus[fi]; if (f) { haptic('click'); f.run(); } }
          else if (b === 'b' || b === 'select' || b === 'start') popOverlay();
        } };
      // tapping a row: focus it and act
      el.addEventListener('click', e => { const k = focus.findIndex(f => f.node.contains(e.target)); if (k >= 0) { fi = k; mark(); haptic('click'); focus[k].run(); } });
      build(); pushOverlay(cur); requestAnimationFrame(mark);
    }
    function completed(list) {
      Sheet.open({ title: 'Completed', desc: 'Games you’ve beaten or mastered on RetroAchievements, or marked as completed.', items: list.map(it => ({
        thumb: h('div.mini', null, cover(it)), label: it.title, desc: [RA.award(it) || 'Completed', P(it.platform).name].join(' · '), run: () => (RA.gid(it) ? Achievements.open(it) : Details.open(it)) })) });
    }
    function account() {
      Sheet.open({ title: 'RetroAchievements', desc: `Signed in as ${RA.user}.`, items: [
        { icon: 'refresh', label: 'Refresh', desc: 'Points, badges and progress', run: () => { RA.load(true, true); toast('Refreshing…'); } },
        { icon: 'link', label: 'Open my profile', desc: 'retroachievements.org', run: () => call('openUrl', `https://retroachievements.org/user/${encodeURIComponent(RA.user)}`) },
        { icon: 'scan', label: 'Match my games again', desc: 'Looks up every game’s achievement set again', run: () => { call('raRematch'); toast('Matching your games…'); } },
        { icon: 'pad', label: 'How earning works', desc: 'Achievements unlock in your emulator', go: true, run: () => Sheet.open({ title: 'How earning works',
          desc: 'Achievements unlock while you play, inside an emulator that’s signed in to the same RetroAchievements account. Sign in once in each one you use: RetroArch (Settings › Achievements), PPSSPP, DuckStation and others. Alcove then shows your progress here, and a card when you come back from a game with new ones.',
          items: [{ icon: 'link', label: 'Supported emulators', desc: 'retroachievements.org', run: () => call('openUrl', 'https://docs.retroachievements.org/general/emulator-support-and-issues.html') }] }) },
        { icon: 'close', label: 'Sign out', danger: true, run: () => RA.signOut() },
      ] });
    }
    return { open, account, isDone, avatar, repaint() { if (cur) cur.repaint(); } };
  })();


  /** Sign in to RetroAchievements: one calm screen, two real fields (the on-screen keyboard, like Search), and the key
   *  picked up from the clipboard when you come back from the website, so nobody types 32 characters on a handheld. */
  const SignIn = (() => {
    const KEY_URL = 'https://retroachievements.org/settings';
    function open() {
      const known = RA.user || RA.lastUser;   // signing back in: the name is already there, only the key is missing
      let fi = known ? 1 : 0, col = 0, busy = false, typing = null, connecting = 0;
      const field = (label, attrs, extra) => {
        const inp = h('input.si-in', { autocomplete: 'off', autocapitalize: 'off', spellcheck: 'false', ...attrs });
        const box = h('label.si-f', null, h('small', { text: label }), h('div.si-box', null, inp, extra || null));
        return { box, inp };
      };
      const paste = h('span.si-paste', null, ic('up'), 'Paste');
      const user = field('Username', { type: 'text', value: known, enterkeyhint: 'next', placeholder: 'Your RetroAchievements name' });
      const key = field('Web API key', { type: 'password', enterkeyhint: 'go', placeholder: '32 letters and numbers' }, paste);
      const go = h('span.btn.primary', null, h('span.si-spin'), h('b', { text: 'Sign in' }));
      const site = h('span.btn', null, ic('link'), 'Get my key');
      const msg = h('p.si-msg');
      const note = h('p.si-note', { text: 'Open “Get my key”, sign in on the website, copy the Web API key under Keys and come back. Alcove fills it in for you.' });
      const form = h('div.si-form', null, user.box, key.box, h('div.si-btns', null, go, site), msg, note);
      const card = h('div.si-card', null,
        h('div.si-mark', null, ic('trophy')),
        h('h2', { text: 'RetroAchievements' }),
        h('p.si-lead', { text: 'See your progress and badges for every game, and get a card when you earn one.' }),
        form);
      // on the right, a glimpse of what you get: the card that comes up when you earn one, and a game's progress
      const art = h('div.si-art', null,
        h('div.si-dm.rw-like', null, h('i.si-badge', null, ic('trophy')), h('div', null, h('small', { text: 'Achievement unlocked' }), h('b', { text: 'First steps' }), h('span', { text: '+10 points' }))),
        h('div.si-dm.prog', null, h('div', null, h('b', { text: '7' }), h('span', { text: ' of 12' })), h('i.bar', null, h('i', { style: { width: '58%' } })), h('span.chip.gold', null, ic('trophy'), 'Beaten')));
      const el = h('div.ov', null, h('div.si', null, h('i.si-glow'), card, art), closeBtn());
      const rows = () => [[user.box], [key.box, paste], [go, site]];
      function paint() {
        const all = rows();
        all.flat().forEach(x => x.classList.remove('f'));
        const r = all[fi]; (r[Math.min(col, r.length - 1)]).classList.add('f');
        el.classList.toggle('typing', !!typing);
      }
      const say = (t, bad) => { msg.textContent = t || ''; msg.classList.toggle('bad', !!bad); };

      // typing: focus the real field and bring up the keyboard; A / Enter moves on, B puts the keyboard away
      function type(f) {
        typing = f; connecting = Date.now();
        f.inp.focus({ preventScroll: true }); const n = f.inp.value.length; try { f.inp.setSelectionRange(n, n); } catch { }
        f.box.classList.add('typing'); call('keyboard', true); paint(); Hints.render();
      }
      function stop() {
        const f = typing; typing = null; connecting = 0;
        if (f) { f.box.classList.remove('typing'); if (document.activeElement === f.inp) f.inp.blur(); }
        call('keyboard', false); paint(); Hints.render();
      }
      function next() {   // A / Enter while typing
        if (typing === user) { fi = 1; col = 0; type(key); return; }
        stop(); fi = 2; col = 0; paint();
        if (user.inp.value.trim() && key.inp.value.trim()) submit();
      }
      [user, key].forEach(f => {
        f.inp.addEventListener('blur', () => setTimeout(() => {
          if (document.activeElement === f.inp || typing !== f) return;
          if (connecting && Date.now() - connecting < 700) { f.inp.focus({ preventScroll: true }); return; }
          typing = null; f.box.classList.remove('typing'); call('keyboard', false); paint(); Hints.render();
        }, 0));
        f.inp.addEventListener('keydown', e => { e.stopPropagation(); if (e.key === 'Enter') { e.preventDefault(); next(); } else if (e.key === 'Escape') { e.preventDefault(); stop(); } });
        f.inp.addEventListener('input', () => say(''));
        f.box.onclick = e => { e.preventDefault(); if (busy) return; fi = f === user ? 0 : 1; col = 0; if (typing !== f) type(f); };
      });
      function pasteKey(auto) {
        const k = call('clipboardKey') || '';
        if (k) { key.inp.value = k; key.box.classList.add('got'); setTimeout(() => key.box.classList.remove('got'), 900); say(auto ? 'Got your key from the clipboard.' : 'Key pasted.'); haptic('select');
          fi = 2; col = 0; paint(); return true; }
        if (!auto) { say('No key on the clipboard yet. Copy the Web API key on the website first.', true); Sound.play('error'); }
        return false;
      }
      paste.onclick = e => { e.preventDefault(); e.stopPropagation(); pasteKey(false); };
      function submit() {
        if (busy) return;
        const u = user.inp.value.trim(), k = key.inp.value.trim();
        if (!u) { say('Enter your username first.', true); fi = 0; paint(); Sound.play('error'); return; }
        if (!k) { say('Add your Web API key. “Get my key” shows where it is.', true); fi = 1; paint(); Sound.play('error'); return; }
        busy = true; el.classList.add('busy'); say('Checking with RetroAchievements…'); haptic('click');
        RA.check(u, k, r => {
          busy = false; el.classList.remove('busy');
          if (!r.ok) { say(r.error || 'Couldn’t sign in.', true); Sound.play('error'); card.animate([{ transform: 'translateX(0)' }, { transform: 'translateX(-.6rem)' }, { transform: 'translateX(.5rem)' }, { transform: 'translateX(-.3rem)' }, { transform: 'none' }], { duration: 380, easing: 'ease-out' }); return; }
          welcome(r);
        });
      }
      function welcome(r) {
        Sound.play('select'); call('haptic', 'heavy');
        const av = r.avatar ? h('img.av', { src: r.avatar, alt: '' }) : h('i.av', null, ic('user'));
        put(card, h('div.si-hi', null, av,
          h('small', { text: 'Signed in' }), h('h2', { text: `Welcome, ${r.user}` }),
          h('p.si-lead', { text: `${(r.points || 0).toLocaleString()} points. Matching your games now: progress shows up on each game and on your profile.` }),
          h('div.si-btns', null, h('span.btn.primary.f', { onclick: () => done(true) }, 'See my profile'), h('span.btn', { onclick: () => done(false) }, 'Done'))));
        o.done = true; o.hints = [['a', 'Profile'], ['b', 'Done']]; Hints.render();
      }
      function done(profile) { popOverlay(true); if (profile) Profile.open(); }
      const o = { el, hints: [['a', 'Select'], ['b', 'Close']],
        onClose: () => { if (typing) stop(); },
        onResume: () => { if (!o.done && !key.inp.value) pasteKey(true); },   // back from the website with the key copied
        input(b) {
          if (o.done) { if (b === 'a') done(true); else if (b === 'b') done(false); return; }
          if (busy) return;
          if (typing) { if (b === 'a' || b === 'down') next(); else if (b === 'b') stop(); else if (b === 'up' && typing === key) { fi = 0; type(user); } return; }
          const r = rows()[fi];
          if (b === 'up' || b === 'down') { const k = clamp(fi + (b === 'down' ? 1 : -1), 0, 2); if (k !== fi) { fi = k; col = 0; paint(); haptic(); } }
          else if (b === 'left' || b === 'right') { const k = clamp(col + (b === 'right' ? 1 : -1), 0, r.length - 1); if (k !== col) { col = k; paint(); haptic(); } }
          else if (b === 'a') {
            const x = r[Math.min(col, r.length - 1)];
            if (x === user.box) type(user); else if (x === key.box) type(key); else if (x === paste) pasteKey(false);
            else if (x === go) submit(); else if (x === site) { haptic('click'); say('Copy the Web API key, then come back here.'); call('openUrl', KEY_URL); }
          }
          else if (b === 'b') popOverlay();
        } };
      go.onclick = () => { fi = 2; col = 0; paint(); submit(); };
      site.onclick = () => { fi = 2; col = 1; paint(); say('Copy the Web API key, then come back here.'); call('openUrl', KEY_URL); };
      pushOverlay(o); paint();
      if (known) setTimeout(() => pasteKey(true), 300);
    }
    return { open };
  })();


  // ------------------------------------------------------------------ updates (GitHub Releases)
  // Alcove checks your GitHub releases now and then (never more than every few hours, no account), says so once when
  // there's a newer version, and installs it from here: download, check it's genuine, then Android's own confirmation.
  const mdLite = text => {   // release notes: headings, bullets, paragraphs, **bold** and `code`
    const esc = t => t.replace(/&/g, '&amp;').replace(/</g, '&lt;');
    const inl = t => esc(t).replace(/\*\*(.+?)\*\*/g, '<b>$1</b>').replace(/`(.+?)`/g, '<code>$1</code>').replace(/\[(.+?)\]\((.+?)\)/g, '$1');
    let html = '', list = false, para = [];
    const flush = () => { if (para.length) { html += `<p>${inl(para.join(' '))}</p>`; para = []; } if (list) { html += '</ul>'; list = false; } };
    for (const raw of String(text || '').replace(/\r/g, '').split('\n')) {
      const l = raw.trim();
      if (!l) { flush(); continue; }
      if (/^#\s/.test(l)) { flush(); continue; }   // the title: shown above already
      if (/^#{2,}\s/.test(l)) { flush(); html += `<h4>${inl(l.replace(/^#+\s/, ''))}</h4>`; continue; }
      if (/^([-*]|\d+\.)\s/.test(l)) { if (para.length) { html += `<p>${inl(para.join(' '))}</p>`; para = []; } if (!list) { html += '<ul>'; list = true; } html += `<li>${inl(l.replace(/^([-*]|\d+\.)\s/, ''))}</li>`; continue; }
      if (list) { html += '</ul>'; list = false; }
      para.push(l);
    }
    flush(); return html;
  };
  const mb = n => `${(n / 1048576).toFixed(n > 10485760 ? 0 : 1)} MB`;
  const Update = (() => {
    // states: checking · info · downloading · verifying · approve (Android asks once, first time only) · armed (installs
    // during your next game) · permission · cancelled · error
    let info = null, cur = null;
    const armedFor = () => info && info.armed && info.armed === info.latest;
    const U = {
      get info() { return info; },
      check(force) { call('checkUpdate', !!force); },
      /** After an update: the mark comes back out of the dark with the new version, then home (any button skips). */
      welcome(from, to) {
        const el = h('div.ov.uw-ov', null, h('div.uw', null, h('i.ur-glow'), h('div.ur-mark.uw-mark', null, h('i.ur-ring'), h('div', { html: MARK })),
          h('small.up-eye', { text: 'Updated' }), h('h2', { text: `Alcove ${to}` }), h('p.ur-ver', { text: `from ${from}` })));
        let done = false; const end = () => { if (done) return; done = true; if (top() === o) popOverlay(true); };
        const o = { el, silent: true, hints: [], input: end };
        pushOverlay(o); Sound.play('return'); setTimeout(end, 2600);
      },
      row() {
        return { icon: 'up', label: 'Updates', desc: !info ? 'Look for a new version of Alcove' : info.error && !info.latest ? info.error
            : armedFor() ? `Alcove ${info.latest} installs during your next game` : info.newer ? `Alcove ${info.latest} is available` : `You’re up to date · ${info.current}`,
          value: info && info.newer && !armedFor() ? 'Update' : '', go: true, run: () => U.open() };
      },
      open() {
        if (cur) return;
        let state = !info ? 'checking' : armedFor() ? 'armed' : 'info', prog = 0, msg = '';
        const notes = h('div.up-notes'), noteClip = h('div.up-clip', null, notes);
        const head = h('div.up-head'), act = h('div.up-act');
        // the scene once you press Update: the window mark glowing in the dark, one bar, one line of what's happening,
        // ending on "Ready": it installs by itself during your next game
        const runBar = h('i'), runPct = h('b.ur-pct'), runStep = h('small.ur-step'), runVer = h('p.ur-ver'), runTitle = h('h2');
        const runDone = h('span.btn.primary.f.ur-done', { onclick: () => reload() }, 'Done');
        const run = h('div.ur', null, h('i.ur-glow'), h('div.ur-mark', null, h('i.ur-ring'), h('div', { html: MARK })),
          runTitle, runVer, h('div.ur-bar', null, runBar), h('div.ur-row', null, runStep, runPct), runDone, h('i.ur-black'));
        const el = h('div.ov', null, h('div.up', null, h('i.up-glow'), h('div.up-side', null, h('div.up-mark', { html: MARK }), head, act), h('section.up-right', null, h('h4', { text: 'What’s new' }), noteClip)), run, closeBtn());
        let btn = 0, scrollY = 0, pressed = false;   // the scene only plays after you press Update here
        const buttons = () => [...act.querySelectorAll('.btn')];
        const working = () => /downloading|verifying|approve|reloading/.test(state);
        // Done: Alcove installs it now and reopens itself as the new version: the scene settles, then fades to black
        function reload() {
          if (state !== 'armed') return popOverlay();
          state = 'reloading'; haptic('click'); paint(); setTimeout(() => run.classList.add('out'), 350); setTimeout(() => call('installNow'), 900);
          // safety: if Alcove is still here long after the swap should have happened, come back out of the black
          clearTimeout(reload.t); reload.t = setTimeout(() => { if (state === 'reloading' && cur) cur.set({ state: 'error', message: 'The update didn’t install. Press Update to try again.' }); }, 20000);
        }
        function paint() {
          const i = info || {};
          const running = working() || (state === 'armed' && pressed);
          el.classList.toggle('running', running);
          run.classList.toggle('ready', state === 'armed');
          run.classList.toggle('indet', state !== 'downloading');
          if (running) {
            runTitle.textContent = state === 'armed' ? 'Ready' : state === 'reloading' ? 'Reloading' : 'Updating Alcove';
            runVer.textContent = state === 'armed' ? `Alcove ${i.latest}` : `${i.current} → ${i.latest}`;
            runBar.style.width = state === 'downloading' ? Math.max(2, Math.round(prog * 100)) + '%' : '100%';
            runPct.textContent = state === 'downloading' ? `${Math.round(prog * 100)}%` : '';
            runStep.textContent = state === 'downloading' ? `Downloading · ${i.apk ? `${mb(prog * i.apk.size)} of ${mb(i.apk.size)}` : ''}`
              : state === 'verifying' ? 'Checking it’s genuine'
              : state === 'approve' ? 'First time only: Android asks you to let Alcove update itself'
              : state === 'reloading' ? 'Back in a moment'
              : 'Press Done to reload into the new version. Or leave it: it installs by itself during your next game';
          }
          put(head,
            h('small.up-eye', { text: state === 'checking' ? 'Checking for updates' : armedFor() ? 'Ready to install' : i.newer ? 'Update available' : i.latest ? 'Up to date' : 'Updates' }),
            h('h2', { text: i.newer ? `Alcove ${i.latest}` : i.latest ? `Alcove ${i.current}` : 'Alcove' }),
            h('p.up-sub', { text: [i.newer ? `You have ${i.current}` : i.latest ? 'You have the latest version' : '', i.apk && i.newer ? mb(i.apk.size) : '', i.published ? new Date(i.published).toLocaleDateString([], { month: 'long', day: 'numeric', year: 'numeric' }) : ''].filter(Boolean).join(' · ') }));
          const status = state === 'error' ? h('p.up-msg.bad', { text: msg }) : state === 'permission' ? h('p.up-msg', { text: 'Allow Alcove to install updates (the switch on the next screen), then come back. It carries on from here.' })
            : state === 'cancelled' ? h('p.up-msg', { text: 'Not updated. You can try again any time.' }) : state === 'checking' ? h('p.up-msg', { text: 'Looking for a new version…' })
            : armedFor() ? h('p.up-msg.up-quiet', null, ic('clock'), 'Downloaded and checked. Reload now, or it installs by itself during your next game.')
            : i.error && !i.latest ? h('p.up-msg.bad', { text: i.error }) : i.newer ? h('p.up-msg', { text: 'Alcove downloads it now and installs it during your next game, behind the game, so nothing interrupts you.' }) : null;
          put(act, status,
            h('div.up-btns', null, i.newer && i.apk && !armedFor() ? h('span.btn.primary', { onclick: () => go() }, ic('up'), state === 'error' || state === 'cancelled' ? 'Try again' : 'Update') : null,
              armedFor() ? h('span.btn.primary', { onclick: () => { pressed = true; state = 'armed'; paint(); reload(); } }, ic('refresh'), 'Reload now') : null,
              h('span.btn', { class: i.newer ? '' : 'primary', onclick: () => (i.newer ? popOverlay() : (state = 'checking', paint(), U.check(true))) }, i.newer ? 'Later' : 'Check again')),
            i.newer && !i.apk && i.url ? h('p.up-msg', { text: 'This release has no APK attached. Get it from the GitHub page.' }) : null);
          btn = clamp(btn, 0, Math.max(0, buttons().length - 1)); buttons().forEach((b, k) => b.classList.toggle('f', k === btn));
          notes.innerHTML = i.notes ? mdLite(i.notes) : `<p class="up-none">${state === 'checking' ? '' : 'No notes for this release.'}</p>`;
          cur && (cur.hints = state === 'armed' && pressed ? [['a', 'Reload now'], ['b', 'Later']] : working() ? [] : [['a', 'Select'], ['b', 'Close']]); Hints.render();
        }
        function go() { if (!info || !info.newer) return; pressed = true; state = 'downloading'; prog = 0; paint(); haptic('click'); Sound.play('launch'); call('installUpdate'); }
        cur = { el, hints: [['a', 'Select'], ['b', 'Close']], paint,
          onResume: () => { if (state === 'permission') go(); },
          set(o) {
            if (o.state === 'info') { info = o; if (/checking|info|error|cancelled/.test(state) && !pressed) state = armedFor() ? 'armed' : 'info'; }
            else if (o.state === 'downloading') { state = 'downloading'; prog = o.total ? o.done / o.total : 0; }
            else if (o.state === 'armed') { state = 'armed'; if (info) info.armed = o.version || info.latest; Sound.play('select'); call('haptic', 'heavy'); Settings.repaint(); }
            else { state = o.state; msg = o.message || ''; if (state === 'error') { Sound.play('error'); pressed = false; clearTimeout(reload.t); run.classList.remove('out'); } }
            paint();
          },
          onClose: () => { cur = null; },
          input(b) {
            if (working()) return;   // nothing to press while it downloads and checks
            if (state === 'armed' && pressed) { if (b === 'a') reload(); else if (b === 'b') popOverlay(); return; }
            if (b === 'left' || b === 'right') { const k = clamp(btn + (b === 'right' ? 1 : -1), 0, buttons().length - 1); if (k !== btn) { btn = k; paint(); haptic(); } }
            else if (b === 'up' || b === 'down') { const max = Math.max(0, notes.offsetHeight - noteClip.clientHeight); scrollY = clamp(scrollY + (b === 'down' ? 1 : -1) * rem() * 6, 0, max); glide(notes, 0, -scrollY); }
            else if (b === 'a') { const x = buttons()[btn]; if (x) x.click(); }
            else if (b === 'b') popOverlay();
          } };
        pushOverlay(cur); paint();
        U.check(true);   // always ask GitHub fresh here (the background check keeps an answer for a few hours)
      },
    };
    window.odinOnUpdate = o => {
      if (!o) return;
      if (o.state === 'info') {
        info = o; Settings.repaint();
        if (o.newer && S.settings.autoUpdate !== false && o.apk && !armedFor()) call('prepareUpdate');   // download + check ahead, so Update is quick
        let seen = ''; try { seen = localStorage.getItem('ow.upd.seen') || ''; } catch { }   // say it once per version
        if (o.newer && !armedFor() && seen !== o.latest && !cur && !Onboarding.step) { try { localStorage.setItem('ow.upd.seen', o.latest); } catch { } toast(`Alcove ${o.latest} is available · Settings › System › Updates`, 4600); }
      }
      if (cur) cur.set(o);
    };
    return U;
  })();

  /** Native text input (Android keyboard dialog). */
  const Text = {
    n: 0, cb: {},
    ask(title, value, cb, secret) {
      const id = 't' + (++Text.n); Text.cb[id] = cb;
      if (window.OdinBridge) call('promptText', id, title, value || '', !!secret);
      else { const v = window.prompt(title, value || ''); setTimeout(() => Text.done(id, v), 0); }
    },
    done(id, v) { const cb = Text.cb[id]; delete Text.cb[id]; cb && cb(v); },
  };

  // ------------------------------------------------------------------ setup: GPU drivers + BIOS check
  const Setup = (() => {
    const REPO = 'K11MCH1/AdrenoToolsDrivers';
    // Emulators that can load a custom GPU driver, and where the option lives.
    const DRIVER_EMUS = {
      eden: 'Settings › GPU driver manager › Install', citron: 'Settings › GPU driver manager › Install', sudachi: 'Settings › GPU driver manager › Install',
      yuzu: 'Settings › GPU driver manager › Install', dolphin: 'Settings › Graphics › GPU driver › Install', vita3k: 'Settings › GPU › custom driver › Install',
      azahar: 'Settings › Graphics › GPU driver › Install', lime3ds: 'Settings › Graphics › GPU driver › Install', winlator: 'Container settings › Graphics driver',
    };
    // BIOS files per system (checked, never downloaded: they come from your own console).
    const BIOS = {
      psx: { need: true, files: [['psx', ['scph5501.bin', 'scph1001.bin', 'scph7001.bin', 'scph5500.bin', 'scph5502.bin', 'scph101.bin', 'scph7502.bin', 'ps1_rom.bin']]], hint: 'scph5501.bin' },
      ps2: { need: true, files: [['ps2', [], '^(scph|ps2|bios).*\\.bin$', 4000000]], hint: 'a PS2 BIOS such as scph39001.bin' },
      segacd: { need: true, files: [['segacd', ['bios_cd_u.bin', 'bios_cd_e.bin', 'bios_cd_j.bin', 'us_scd1_9210.bin', 'us_scd2_9306.bin']]], hint: 'bios_CD_U.bin' },
      saturn: { need: false, files: [['saturn', ['saturn_bios.bin', 'sega_101.bin', 'mpr-17933.bin']]], hint: 'saturn_bios.bin' },
      dreamcast: { need: false, files: [['dc', ['dc_boot.bin']]], hint: 'dc_boot.bin' },
      nds: { need: false, files: [['nds7', ['bios7.bin']], ['nds9', ['bios9.bin']]], hint: 'bios7.bin and bios9.bin' },
      gba: { need: false, files: [['gba', ['gba_bios.bin']]], hint: 'gba_bios.bin' },
      pcecd: { need: true, files: [['pcecd', ['syscard3.pce']]], hint: 'syscard3.pce' },
      neocd: { need: true, files: [['neocd', ['neocd.bin', 'neocd_f.rom', 'neocd_z.rom', 'front-sp1.bin', 'top-sp1.bin']]], hint: 'neocd.bin' },
      fds: { need: true, files: [['fds', ['disksys.rom']]], hint: 'disksys.rom' },
      lynx: { need: true, files: [['lynx', ['lynxboot.img']]], hint: 'lynxboot.img' },
      '3do': { need: true, files: [['3do', ['panafz10.bin', 'panafz1.bin', 'goldstar.bin']]], hint: 'panafz10.bin' },
      atari5200: { need: true, files: [['5200', ['5200.rom']]], hint: '5200.rom' },
      coleco: { need: true, files: [['coleco', ['colecovision.rom', 'coleco.rom']]], hint: 'colecovision.rom' },
      intv: { need: true, files: [['intv1', ['exec.bin']], ['intv2', ['grom.bin']]], hint: 'exec.bin and grom.bin' },
    };
    let gpu = null, releases = null, loading = false, found = null;
    const cb = {}; let n = 0;
    function gpuName() {
      if (gpu !== null) return gpu;
      try { const gl = document.createElement('canvas').getContext('webgl'); const ext = gl && gl.getExtension('WEBGL_debug_renderer_info');
        gpu = (ext ? gl.getParameter(ext.UNMASKED_RENDERER_WEBGL) : gl && gl.getParameter(gl.RENDERER)) || ''; } catch { gpu = ''; }
      gpu = gpu.replace(/\(TM\)/g, '').replace(/\s+/g, ' ').trim(); const m = /(Adreno|Mali|PowerVR|Xclipse|Immortalis)[^,)]*/i.exec(gpu); if (m) gpu = m[0].trim(); return gpu;
    }
    const series = () => { const m = /adreno\D*(\d)\d\d/i.exec(gpuName()); return m ? +m[1] : 0; };
    const pretty = a => { const t = a.name.replace(/\.zip$/i, '').replace(/_adpkg$/i, '').replace(/_/g, ' '); return t.charAt(0).toUpperCase() + t.slice(1); };
    function recommended(list) {
      const sr = series(); if (!list || !sr) return null;
      const all = list.flatMap(r => r.assets.map(a => ({ ...a, rel: r })));
      if (sr >= 8) return all.find(a => /a8xx/i.test(a.name)) || all.find(a => /qualcomm/i.test(a.name));
      return all.find(a => /^turnip_v[\d.]+_r\d+\.zip$/i.test(a.name)) || all.find(a => /turnip/i.test(a.name) && !/a8xx|gmem|sysmem/i.test(a.name));
    }
    async function load() {
      if (releases || loading) return releases; loading = true;
      try {
        const c = parse(localStorage.getItem('ow.drivers'), null);
        if (c && Date.now() - c.at < 6 * 36e5) releases = c.list;
        else {
          const r = await fetch(`https://api.github.com/repos/${REPO}/releases?per_page=8`); if (!r.ok) throw new Error(r.status);
          releases = (await r.json()).map(x => ({ name: x.name || x.tag_name, date: x.published_at, assets: (x.assets || []).filter(a => /\.zip$/i.test(a.name)).map(a => ({ name: a.name, url: a.browser_download_url, size: a.size })) })).filter(x => x.assets.length);
          try { localStorage.setItem('ow.drivers', JSON.stringify({ at: Date.now(), list: releases })); } catch { }
        }
      } catch { releases = null; }
      loading = false; return releases;
    }
    const day = d => new Date(d).toLocaleDateString([], { month: 'short', day: 'numeric', year: 'numeric' });
    const downloaded = () => S.settings.drivers || [];
    function download(a) {
      const id = 'd' + (++n); toast(`Downloading ${pretty(a)}…`);
      cb[id] = (path, err) => {
        if (!path) { toast(err || 'Download failed', 3200); return; }
        set('drivers', [{ name: pretty(a), file: path.split('/').pop(), path, at: Date.now() }, ...downloaded().filter(d => d.path !== path)].slice(0, 10));
        Settings.repaint(); installGuide(a.name);
      };
      call('download', id, a.url, a.name);
    }
    function installGuide(file) {
      const emus = Object.keys(DRIVER_EMUS).map(id => S.emus[id]).filter(e => e && e.installed);
      Sheet.open({ title: 'Install the driver', desc: `It’s saved in Download › Alcove${file ? ` as ${file}` : ''}. Open the emulator and choose Install in its GPU driver setting, then pick the file.`,
        items: emus.length ? emus.map(e => ({ icon: 'pad', label: `Open ${e.name}`, desc: DRIVER_EMUS[e.id], go: true, run: () => { if (!e.packages.some(pk => call('openPackage', pk))) toast(`Couldn’t open ${e.name}`); } }))
          : [{ icon: 'info', label: 'No compatible emulator installed', desc: 'Eden, Citron, Dolphin, Vita3K, Azahar and Winlator can use custom drivers' }] });
    }
    function allDrivers() {
      if (!releases) { toast('Couldn’t reach the driver list. Check your internet connection.', 3200); return; }
      const rec = recommended(releases);
      Sheet.open({ title: 'GPU drivers', desc: `From ${REPO.split('/')[0]}’s AdrenoToolsDrivers. ${gpuName() ? 'Your GPU: ' + gpuName() + '.' : ''}`,
        items: releases.flatMap(r => r.assets.map(a => ({ icon: rec && a.url === rec.url ? 'starOn' : 'image', label: pretty(a), desc: `${r.name} · ${day(r.date)}${rec && a.url === rec.url ? ' · recommended' : ''}`, run: () => download(a) }))) });
    }
    function checkBios(done) {
      const spec = [];
      for (const pid in BIOS) for (const [key, names, pattern, minSize] of BIOS[pid].files) spec.push({ key, names, pattern: pattern || '', minSize: minSize || 0 });
      const id = 'b' + (++n); cb[id] = res => { found = res || {}; done && done(); };
      if (window.OdinBridge && B.findBios) call('findBios', id, JSON.stringify(spec)); else setTimeout(() => cb[id]({}), 0);
    }
    const biosState = pid => {
      const b = BIOS[pid]; if (!b || !found) return null;
      const paths = b.files.map(([k]) => found[k]).filter(Boolean);
      // Standalone emulators (ARMSX2, DuckStation, Flycast…) keep a private copy we can't see: never alarm for those.
      const g = S.items.find(i => i.kind === 'rom' && i.platform === pid), ref = g && resolveRef(g), own = !!ref && !ref.startsWith('retroarch');
      return { ok: paths.length === b.files.length, paths, need: b.need && !own, own, emu: ref && emuName(ref), hint: b.hint };
    };
    return {
      gpuName, series, load, recommended, allDrivers, installGuide, download, checkBios, biosState, pretty, day, downloaded, BIOS,
      done(id, ...a) { const f = cb[id]; delete cb[id]; f && f(...a); },
      get releases() { return releases; }, get found() { return found; },
    };
  })();

  // ------------------------------------------------------------------ settings
  const cycle = (list, cur, d) => list[(list.indexOf(cur) + d + list.length) % list.length];
  const SECTIONS = [
    { name: 'Look & feel', icon: 'palette', rows: () => [
      { label: 'Layout', desc: LAYOUTS[S.settings.layout].desc, segment: Object.keys(LAYOUTS).map(k => [k, LAYOUTS[k].name]), current: S.settings.layout, cycle: true, run: d => { set('layout', cycle(Object.keys(LAYOUTS), S.settings.layout, d)); Nav.home(); } },
      { label: 'Interface size', desc: 'Makes text, covers and menus bigger or smaller', segment: SIZES.map(([v, l]) => [v, l]), current: SIZES.reduce((a, b) => Math.abs(b[0] - uiScale()) < Math.abs(a[0] - uiScale()) ? b : a)[0], cycle: true,
        run: d => { const i = SIZES.findIndex(([v]) => Math.abs(v - uiScale()) < .01); set('uiSize', SIZES[clamp((i < 0 ? 1 : i) + d, 0, SIZES.length - 1)][0]); } },
      { label: 'App icon size', desc: 'Only the Apps screen. Separate from the interface size', segment: APP_SIZES.map(([k, l]) => [k, l]), current: (APP_SIZES.find(a => a[0] === S.settings.appIconSize) || APP_SIZES[1])[0], cycle: true,
        run: d => { const i = APP_SIZES.findIndex(a => a[0] === S.settings.appIconSize); set('appIconSize', APP_SIZES[clamp((i < 0 ? 1 : i) + d, 0, APP_SIZES.length - 1)][0]); } },
      { label: 'Background', desc: (BACKGROUNDS.find(b => b[0] === bgName()) || [])[2], value: (BACKGROUNDS.find(b => b[0] === bgName()) || [])[1], go: true, run: () => chooseBackground() },
      { label: 'Launch animation', desc: 'A quick console-style fade into the game. Off opens instantly', toggle: S.settings.launchScreen, run: () => set('launchScreen', !S.settings.launchScreen) },
      { label: 'Vibration', desc: 'A light tap as you move', toggle: S.settings.haptics, run: () => set('haptics', !S.settings.haptics) },
      { label: 'Sounds', desc: 'Clicks as you move and select, and a sound when a game starts', toggle: S.settings.sounds, run: () => { set('sounds', !S.settings.sounds); if (S.settings.sounds) Sound.preview(); } },
      S.settings.sounds ? (() => {
        const all = soundStyles(), cur = (all.find(x => x[0] === S.settings.soundStyle) || all[0])[0];
        return { label: 'Sound style', desc: all.find(x => x[0] === cur)[2], segment: all.map(([k, l]) => [k, l]), current: cur, cycle: true,
          run: d => { set('soundStyle', all[clamp(all.findIndex(x => x[0] === cur) + d, 0, all.length - 1)][0]); Sound.preview(); } };
      })() : null,
      { label: 'Reduce motion', desc: 'Fewer animations', toggle: S.settings.reduceMotion, run: () => set('reduceMotion', !S.settings.reduceMotion) },
      (() => {
        const opts = [['auto', 'Auto'], ['on', 'On'], ['off', 'Off']], cur = S.settings.lowPower || 'auto';
        return { label: 'Low power mode', desc: cur === 'auto' ? `Simpler effects and 60 Hz. ${Power.reason()}` : 'Simpler effects and 60 Hz, for weaker devices and longer battery',
          segment: opts, current: cur, cycle: true, run: d => set('lowPower', opts[clamp(opts.findIndex(o => o[0] === cur) + d, 0, 2)][0]) };
      })(),
      { label: 'Swap A and B', toggle: S.settings.swapAB, run: () => set('swapAB', !S.settings.swapAB) },
    ] },
    { name: 'Library', icon: 'folder', rows: () => [
      { label: 'Find games on this device', desc: 'Searches internal storage and SD cards for game folders', value: S.busy || '', go: true, run: () => { call('smartScan'); S.busy = 'Looking for games'; renderStatus(); toast('Looking for games…'); } },
      { label: 'Rescan my folders', desc: `${S.settings.romFolders.length} ${S.settings.romFolders.length === 1 ? 'folder' : 'folders'} · picks up new games`, go: true, run: () => { call('scanLibrary'); S.busy = 'Scanning'; renderStatus(); } },
      { label: 'Add a folder', desc: 'Choose a folder with games in it', go: true, run: () => Folders.open('') },
      ...S.settings.romFolders.map(f => ({ label: f.replace(/^\/storage\/emulated\/0/, 'Internal storage').split('/').pop(), desc: f.replace(/^\/storage\/emulated\/0/, 'Internal storage'), value: 'Remove', run: () => { S.settings.ignoredFolders = [...S.settings.ignoredFolders.filter(x => x !== f), f]; set('romFolders', S.settings.romFolders.filter(x => x !== f)); call('scanLibrary'); } })),   // removed folders stay out of automatic discovery
      { label: 'Hide disc images used by native ports', desc: 'Shows each game once when a native port plays it', toggle: S.settings.hidePortRoms, run: () => { set('hidePortRoms', !S.settings.hidePortRoms); reload(); } },
      { label: 'Hide duplicate copies', desc: 'The same game kept twice (another region, a renamed file) shows once', toggle: S.settings.hideDupes, run: () => { set('hideDupes', !S.settings.hideDupes); Nav.refresh(true); } },
      { label: 'Sort games', desc: (SORTS.find(x => x[0] === sortOf()) || SORTS[0])[2], segment: SORTS.map(([k, l]) => [k, l]), current: sortOf(), cycle: true,
        run: d => { set('sort', SORTS[clamp(SORTS.findIndex(x => x[0] === sortOf()) + d, 0, SORTS.length - 1)][0]); Nav.refresh(true); } },
      { label: 'Hidden games', desc: 'Bring back anything you hid', value: `${S.items.filter(i => i.stats.hidden).length}`, go: true, run: () => hiddenGames() },
    ] },
    { name: 'Emulators', icon: 'pad', rows: () => {
      const list = systems().filter(p => p.exts && p.exts.length).map(p => {
        const auto = autoRef(p.id), cur = S.settings.platformEmulator[p.id];
        return { label: p.name, desc: `${p.count} ${p.count === 1 ? 'game' : 'games'}`, value: cur && refInstalled(cur) ? emuName(cur) : auto ? emuName(auto) : 'None installed', go: true, run: () => chooseEmu(p) };
      });
      return list.length ? list : [{ label: 'No game systems found yet', value: '' }];
    } },
    { name: 'Drivers', icon: 'chip', onOpen: () => Setup.load().then(() => Settings.repaint()), rows: () => {
      const gpu = Setup.gpuName(), rec = Setup.recommended(Setup.releases), dl = Setup.downloaded();
      const isAdreno = /adreno/i.test(gpu);
      return [
        { label: 'Your GPU', desc: isAdreno ? 'Custom drivers can make Switch, PS Vita and PC games run faster' : 'Custom drivers are for Snapdragon (Adreno) devices', value: gpu || 'Unknown' },
        isAdreno && rec ? { icon: 'starOn', label: `Get ${Setup.pretty(rec)}`, desc: `Recommended for your GPU · ${rec.rel.name} · ${Setup.day(rec.rel.date)}`, go: true, run: () => Setup.download(rec) }
          : isAdreno ? { label: Setup.releases === null ? 'Loading the latest drivers…' : 'No recommended driver found', desc: 'See all drivers below' } : null,
        isAdreno ? { icon: 'image', label: 'All drivers', desc: 'Turnip and Qualcomm builds, newest first', go: true, run: () => Setup.allDrivers() } : null,
        isAdreno ? { icon: 'pad', label: 'Install a driver in an emulator', desc: 'Shows where the option is in each emulator you have', go: true, run: () => Setup.installGuide(dl[0] && dl[0].file) } : null,
        ...dl.slice(0, 3).map(d => ({ icon: 'folder', label: d.name, desc: `Downloaded · Download › Alcove › ${d.file}` })),
      ];
    } },
    { name: 'BIOS', icon: 'disc', onOpen: () => Setup.checkBios(() => Settings.repaint()), rows: () => {
      const pids = [...new Set(S.items.filter(i => i.kind === 'rom').map(i => i.platform))].filter(p => Setup.BIOS[p]);
      if (!pids.length) return [{ label: 'None of your systems need BIOS files', desc: 'Some systems need files from the original console to run' }];
      return [
        ...pids.map(pid => {
          const st = Setup.biosState(pid);
          return { label: P(pid).name,
            desc: !st ? 'Checking…' : st.ok ? st.paths[0].replace(/^\/storage\/emulated\/0/, 'Internal storage') : st.own ? `${st.emu} keeps its own copy · fine if you added it there` : `${st.need ? 'Needed' : 'Optional'} · ${st.hint}`,
            value: !st ? '' : st.ok ? 'Found' : st.own ? `In ${st.emu}` : st.need ? 'Missing' : 'Not found', danger: !!st && !st.ok && st.need,
            run: () => st && !st.ok && Sheet.open({ title: `${P(pid).name} BIOS`, desc: st.own ? `${st.emu} stores its BIOS privately, so Alcove can’t see it. If games start, you’re set. If not, add ${st.hint} from your own console in ${st.emu}’s settings.` : `Copy ${st.hint} from your own console into Internal storage › Alcove › bios (RetroArch › system works too), then check again.`,
              items: [{ icon: 'refresh', label: 'Check again', run: () => Setup.checkBios(() => Settings.repaint()) }] }) };
        }),
        { icon: 'refresh', label: 'Check again', desc: 'Looks in Alcove › bios, RetroArch › system, BIOS folders and your game folders', run: () => Setup.checkBios(() => { Settings.repaint(); toast('BIOS check done'); }) },
      ];
    } },
    { name: 'Achievements', icon: 'trophy', rows: () => RA.on ? [
      { icon: 'trophy', label: 'Your achievements', desc: `${RA.user}${RA.summary ? ' · ' + raPoints(RA.summary) : ''} · also a tab on the home screen`, go: true, run: () => Nav.show('achievements') },
      { icon: 'refresh', label: 'Refresh', desc: 'Points, badges and progress for every game', run: () => { RA.load(true, true); toast('Refreshing…'); } },
      { icon: 'scan', label: 'Match my games again', desc: 'Looks up every game’s achievement set again', run: () => { call('raRematch'); toast('Matching your games…'); } },
      { icon: 'pad', label: 'Earning achievements', desc: 'They unlock in the emulator: sign in to RetroAchievements in RetroArch, PPSSPP, DuckStation and others too' },
      { icon: 'close', label: 'Sign out', danger: true, run: () => RA.signOut() },
    ] : [
      RA.lastUser ? { icon: 'trophy', label: `Sign back in as ${RA.lastUser}`, desc: 'Your name is filled in. Copy your Web API key and it fills in too', go: true, run: () => RA.signIn() }
        : { icon: 'trophy', label: 'Sign in to RetroAchievements', desc: 'Your username and Web API key. Free account', go: true, run: () => RA.signIn() },
      { icon: 'link', label: 'Get your Web API key', desc: 'retroachievements.org › Settings › Keys', go: true, run: () => call('openUrl', 'https://retroachievements.org/settings') },
      { icon: 'pad', label: 'How it works', desc: 'Achievements unlock in your emulator. Alcove shows progress and badges for every game, and your profile' },
    ] },
    { name: 'Artwork', icon: 'image', rows: () => [
      { label: 'Download missing artwork', desc: 'Box art, logos, screenshots and HD backgrounds', value: /Artwork/.test(S.busy) ? S.busy : '', go: true, run: () => { call('scrape', null, JSON.stringify(S.settings.scrapeKinds), false); toast('Getting artwork in the background'); } },
      { label: 'Download all artwork again', desc: 'Replaces what you have', go: true, run: () => { call('scrape', null, JSON.stringify(S.settings.scrapeKinds), true); toast('Refreshing all artwork'); } },
      { label: 'HD backgrounds', desc: '1080p fan art from TheGamesDB', toggle: S.settings.scrapeKinds.includes('fanart'),
        run: () => set('scrapeKinds', S.settings.scrapeKinds.includes('fanart') ? S.settings.scrapeKinds.filter(k => k !== 'fanart') : [...S.settings.scrapeKinds, 'fanart']) },
      { label: 'Get artwork after each scan', desc: 'New games get their art automatically', toggle: S.settings.autoScrape, run: () => set('autoScrape', !S.settings.autoScrape) },
      { label: 'SteamGridDB key', desc: 'Optional · more art for PC and Android games', value: S.secrets.sgdb ? 'Added' : 'Add', go: true, run: () => Text.ask('SteamGridDB API key', '', v => { if (v && v.trim()) { call('setSecret', 'sgdbKey', v.trim()); S.secrets = parse(call('getSecretStatus'), {}) || {}; toast('Key saved'); } }) },
    ] },
    { name: 'System', icon: 'gear', rows: () => [
      { label: 'Use Alcove as the home screen', desc: 'Opens when you press Home', value: S.info.isDefaultHome ? 'On' : 'Off', go: true, run: () => call('openHomeSettings') },
      { label: 'Wi-Fi', go: true, run: () => call('openWifiSettings') },
      { label: 'Android settings', go: true, run: () => call('openAndroidSettings') },
      Update.row(),
      { label: 'Check for updates automatically', desc: 'Looks for new versions and tells you once. You choose when to update', toggle: S.settings.autoUpdate !== false, run: () => set('autoUpdate', S.settings.autoUpdate === false) },
      Backup.row(),
      Saves.row(),
      { label: 'Session summary', desc: 'When you come back from a game, a note of how long you played', toggle: S.settings.sessionNote !== false, run: () => set('sessionNote', S.settings.sessionNote === false) },
      { label: 'Run setup again', desc: 'Find games, tidy up, match emulators and pick a layout, from the start', go: true, run: () => { while (Overlays.length) popOverlay(true); Onboarding.open(); } },
      { label: 'Reload interface', desc: 'Applies changes to the interface files', run: () => call('reloadUI') },
      { label: 'Restore the original interface files', desc: 'Undoes your edits to them', danger: true, run: () => call('resetUIFiles') },
      { label: 'About', desc: 'Credits and thanks', value: `Alcove ${S.info.version || ''}`, go: true, run: () => credits() },
    ] },
  ];
  const Settings = {
    open() {
      customSounds(true);   // pick up sound folders added since last time
      let si = 0, ii = 0, inList = false;
      const navUl = h('ul.list'), nav = h('nav', null, h('h2', { text: 'Settings' }), navUl);
      const ul = h('ul.list'), scroll = h('div.list-scroll', null, ul), title = h('h3'), sec = h('section', null, title, scroll);
      const el = h('div.ov', null, h('div.st', null, nav, sec), closeBtn());
      const rows = () => SECTIONS[si].rows().filter(Boolean);
      function paint() {
        put(navUl, SECTIONS.map((s, k) => h('li', { class: [k === si ? 'cur' : '', k === si && !inList ? 'f' : ''].join(' '), onclick: () => { si = k; ii = 0; inList = true; paint(); s.onOpen && s.onOpen(); } }, ic(s.icon, 'lic'), h('div.lb', null, h('b', { text: s.name })))));
        nav.classList.toggle('dim', inList);
        const r = rows(); ii = clamp(ii, 0, Math.max(0, r.length - 1)); title.textContent = SECTIONS[si].name;
        put(ul, r.map((x, k) => row(x, inList && k === ii, () => { ii = k; inList = true; act(1); },
          x.segment ? j => { ii = k; inList = true; const d = j - x.segment.findIndex(sg => sg[0] === x.current); if (d) act(d); else paint(); } : null)));
        scrollTo(ul, scroll, ii);
      }
      function act(d) { const x = rows()[ii]; if (!x || !x.run) return; haptic(x.toggle != null || x.segment ? 'toggle' : 'click'); x.run(d); if (top() === o) paint(); }
      const o = { el, hints: [['a', 'Select'], ['b', 'Back']], repaint: paint,
        step: ax => (ax === 'y' ? ((inList ? ul : navUl).children[0] || {}).offsetHeight || 60 : 0),
        dragStart(t) { const want = !nav.contains(t); if (want !== inList) { inList = want; paint(); } },
        input(b) {
        if (!inList) {
          if (b === 'up' || b === 'down') { si = clamp(si + (b === 'down' ? 1 : -1), 0, SECTIONS.length - 1); ii = 0; paint(); haptic(); SECTIONS[si].onOpen && SECTIONS[si].onOpen(); }
          else if (b === 'a' || b === 'right') { inList = true; paint(); }
          else if (b === 'b' || b === 'start' || b === 'select') popOverlay();
          return;
        }
        const x = rows()[ii];
        if (b === 'up' || b === 'down') {
          // just moving: shift the highlight (rebuilding every row on each step cost ~5 ms)
          const k = clamp(ii + (b === 'down' ? 1 : -1), 0, ul.children.length - 1);
          if (k !== ii) { ul.children[ii] && ul.children[ii].classList.remove('f'); ii = k; ul.children[ii].classList.add('f'); scrollTo(ul, scroll, ii); haptic(); }
        }
        else if (b === 'a') act(1);
        else if ((b === 'left' || b === 'right') && x && x.cycle) act(b === 'right' ? 1 : -1);
        else if (b === 'left' || b === 'b') { inList = false; paint(); }
        else if (b === 'start' || b === 'select') popOverlay();
      }, onClose: () => { applyLook(); Nav.refresh(); } };
      pushOverlay(o); requestAnimationFrame(paint); paint();
      Settings.cur = o;
    },
    repaint() { const o = top(); if (o && o === Settings.cur) o.repaint(); },
  };
  function chooseBackground() {
    const was = bgName();
    Sheet.open({ choice: true, title: 'Background', desc: 'Move to preview. Press A to keep it.',
      preview: x => { S.settings.background = x.key; applyLook(); }, onCancel: () => { S.settings.background = was; applyLook(); },
      items: BACKGROUNDS.map(([k, l, d]) => ({ key: k, label: l, desc: d, check: k === was, run: () => { set('background', k); Settings.repaint(); } })) });
  }
  // One system's emulator, chosen from what's on this device (like a game's "Play with…"): Automatic, each emulator
  // you have that plays it, "Ask every time" (Android's own list, so any other app you have works too), and the
  // ones you don't have yet tucked under "Get another emulator…".
  function chooseEmu(p, after) {
    loadEmus();
    const cur = S.settings.platformEmulator[p.id] || null, refs = refsFor(p.id), auto = autoRef(p.id);
    const pick = v => { const pe = { ...S.settings.platformEmulator }; if (v) pe[p.id] = v; else delete pe[p.id]; set('platformEmulator', pe); Settings.repaint && Settings.repaint(); after && after(); toast(`${p.name} games open in ${emuName(v || auto)}`); };
    const note = r => r.startsWith('retroarch:') ? `Needs the ${r.split(':')[1].replace(/_/g, ' ')} core in RetroArch` : r === 'chooser' ? 'Android asks which app, each time you play' : 'Installed';
    const have = refs.filter(r => r !== 'chooser' && refInstalled(r));
    const missing = [...new Map(refs.filter(r => r !== 'chooser' && !refInstalled(r)).map(r => [r.split(':')[0], S.emus[r.split(':')[0]]])).values()].filter(Boolean);
    Sheet.open({ choice: true, title: p.name, desc: have.length ? 'Which emulator opens these games. Each game can still use its own (Options › Play with…).' : 'You don’t have an emulator for these games yet.', items: [
      { label: 'Automatic', desc: auto ? `Now: ${emuName(auto)}` : 'Nothing installed yet', check: !cur, run: () => pick(null) },
      ...have.map(r => ({ label: emuName(r), desc: note(r), check: cur === r, run: () => pick(r) })),
      { label: 'Ask every time', desc: note('chooser'), check: cur === 'chooser', run: () => pick('chooser') },
      missing.length ? { icon: 'store', label: 'Get another emulator…', desc: missing.map(e => e.name).slice(0, 3).join(', ') + (missing.length > 3 ? ` and ${missing.length - 3} more` : ''), go: true,
        run: () => Sheet.open({ title: 'Get an emulator', desc: `These can play ${p.name} games.`, items: missing.map(e => ({ icon: 'store', label: e.name, desc: 'Opens its store page', run: () => call('openStore', e.packages[0]) })) }) } : null,
    ].filter(Boolean) });
  }
  function credits() {
    const row = (label, desc) => ({ label, desc, run: () => { } });
    Sheet.open({ title: `Alcove ${S.info.version || ''}`, desc: 'Made with care for handhelds. Thank you to the people whose work it stands on.', items: [
      row('Box art and screenshots', 'libretro-thumbnails, TheGamesDB, SteamGridDB and IGDB'),
      row('Game information', 'libretro-database, and ScreenScraper with your account'),
      row('Native ports', 'Identified with Recompa’s catalog (recompa.app)'),
      row('Achievements', 'RetroAchievements (retroachievements.org)'),
      row('Console logos', 'Wikimedia Commons'),
      row('Typeface', 'Inter by Rasmus Andersson, SIL Open Font License 1.1 (fonts/OFL.txt)'),
      row('Trademarks', 'Names and logos belong to their owners. Not affiliated with any of them.'),
    ] });
  }
  function hiddenGames() {
    const list = S.items.filter(i => i.stats.hidden).sort(byTitle);
    Sheet.open({ title: 'Hidden games', desc: list.length ? 'Choose a game to show it again.' : 'You haven’t hidden anything.',
      items: list.map(i => ({ icon: 'eyeOff', label: i.title, desc: P(i.platform).name, run: () => { call('setFlag', i.id, 'hidden', false); i.stats.hidden = false; toast(`${i.title} is back`); Settings.repaint(); } })) });
  }
  const Folders = {
    open(path) {
      const d = parse(call('listDir', path), null);
      if (!d || d.error) { toast('Can’t open that folder'); return; }
      const items = [
        path ? { icon: 'plus', label: 'Use this folder', desc: 'Add it to your library and scan', run: () => { S.settings.ignoredFolders = S.settings.ignoredFolders.filter(x => x !== d.path && !x.startsWith(d.path + '/')); if (!S.settings.romFolders.includes(d.path)) set('romFolders', [...S.settings.romFolders, d.path]); call('scanLibrary'); S.busy = 'Scanning'; renderStatus(); toast('Folder added. Scanning…'); Settings.repaint(); } } : null,
        d.parent ? { icon: 'up', label: 'Up one level', run: () => Folders.open(d.parent) } : null,
        ...(d.dirs || []).map(x => ({ icon: 'folder', go: true, label: x.name, desc: x.platform ? `Looks like ${P(x.platform).name}` : '', run: () => Folders.open(x.path) })),
      ].filter(Boolean);
      Sheet.open({ title: 'Add a folder', desc: d.path ? d.path.replace(/^\/storage\/emulated\/0/, 'Internal storage') : 'Choose a storage device', items });
    },
  };

  // ------------------------------------------------------------------ first-run setup
  // One continuous scene at dusk: the Alcove window draws itself in, then each step rises into the same sky.
  // Welcome → (file access) → finding games → choosing a look → artwork arriving as a wall of boxes → home.
  const MARK = `<svg class="ob-mark" viewBox="29 27 50 57" aria-hidden="true"><defs>
    <linearGradient id="obSky" x1="0" y1="32" x2="0" y2="78" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#2A2F6E"/><stop offset=".5" stop-color="#9C4C7E"/><stop offset=".8" stop-color="#F48A5A"/><stop offset="1" stop-color="#FFC48A"/></linearGradient>
    <radialGradient id="obSun" cx="54" cy="69" r="6.5" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#FFF6DC"/><stop offset="1" stop-color="#FFC266"/></radialGradient>
    <radialGradient id="obGlow" cx="54" cy="70" r="16" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#FFD9A0" stop-opacity=".6"/><stop offset="1" stop-color="#FFD9A0" stop-opacity="0"/></radialGradient>
    <linearGradient id="obW" x1="30" y1="28" x2="78" y2="80" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#fff"/><stop offset="1" stop-color="#C3CCFF"/></linearGradient>
    <clipPath id="obClip"><path d="M37,78 V49 A17,17 0 0,1 71,49 V78 Z"/></clipPath></defs>
    <g clip-path="url(#obClip)"><rect class="sky" x="37" y="30" width="34" height="48" fill="url(#obSky)"/>
      <g class="sun"><circle class="glow" cx="54" cy="70" r="16" fill="url(#obGlow)"/><circle cx="54" cy="69" r="6.5" fill="url(#obSun)"/></g>
      <path class="hills" d="M37,73 C43,69.5 48,71.5 54,72.5 C60,73.5 65,70 71,71.5 V78 H37 Z" fill="#1A1530"/></g>
    <path class="frame" pathLength="1" d="M37,78 V49 A17,17 0 0,1 71,49 V78" fill="none" stroke="url(#obW)" stroke-width="5" stroke-linejoin="round"/>
    <path class="ledge" d="M33.5,79.5 H74.5" stroke="url(#obW)" stroke-width="4.5" stroke-linecap="round"/></svg>`;
  const Onboarding = {
    step: null, o: null,
    // the shared scene: sky, stars, the step's card, and the progress dots along the bottom
    scene(o) {
      const card = h('div.card'), dots = h('div.ob-steps', null, ['hello', 'scan', 'layout', 'art'].map(k => h('i', { 'data-s': k })));
      o.el = h('div.ov.ob-ov', null, h('div.ob', null, h('i.ob-sky'), h('i.ob-stars'), card, dots));
      o.card = card; o.dots = dots; Onboarding.o = o; return o;
    },
    show(o, step, cls, ...kids) {
      Onboarding.step = step;
      const s = step === 'access' ? 'hello' : step === 'tidy' || step === 'found' || step === 'emus' ? 'scan' : step;
      o.dots.querySelectorAll('i').forEach((d, x, all) => { const at = [...all].findIndex(e => e.dataset.s === s); d.className = x < at ? 'done' : x === at ? 'on' : ''; });
      // never a hard cut between steps: the old one fades out, then the new one rises in (no sudden jumps in brightness)
      const swap = () => { o.swapT = 0; o.card.className = 'card ' + (cls || ''); put(o.card, ...kids); Hints.render(); };
      clearTimeout(o.swapT);
      if (o.card.children.length && !document.body.classList.contains('reduce')) { o.card.classList.add('fading'); o.swapT = setTimeout(swap, 450); } else swap();
    },
    open() {
      call('holdRefresh', true);   // one steady refresh rate for the whole of setup (released once home has settled)
      const o = Onboarding.scene({ hints: [['a', 'Continue']], input: () => {} });
      const go = step => {
        if (step === 'hello') {
          Onboarding.show(o, 'hello', 'hello', h('div.ob-art', { html: MARK }), h('h1', null, 'Welcome to ', h('em', { text: 'Alcove' })),
            h('p', { text: 'Every game you own, in one place: emulated classics, native ports and Android. Let’s find them.' }),
            h('div.btns', null, h('span.btn.primary.ob-go.f', { text: 'Get started', 'data-k': 'a' })));
          o.hints = [['a', 'Get started']]; o.input = b => { if (b === 'a') { haptic('click'); go(S.info.allFilesAccess === false ? 'access' : 'scan'); } };
        } else if (step === 'access') {
          Onboarding.show(o, 'access', 'small', h('div.ob-art', { html: MARK }), h('h1', { text: 'One switch first' }),
            h('p', { text: 'To find your games, Alcove needs to look through your storage. Android keeps this behind a switch:' }),
            h('div.ob-perm', null, h('span', { text: 'Allow access to manage all files' }), h('i.tog')),
            h('div.btns', null, h('span.btn.primary.ob-go.f', { text: 'Open settings', 'data-k': 'a' })),
            h('small.ob-note', { text: 'Turn it on, then press Back to return here. Alcove only reads; it never changes or uploads your files.' }));
          o.hints = [['a', 'Open settings']]; o.input = b => { if (b === 'a') call('requestStorageAccess'); };
          try { localStorage.setItem('ow.ob.access', '1'); } catch { }   // Android restarts the app when the switch goes on
          o.onResume = () => { S.info = parse(call('getInfo'), {}) || {}; if (S.info.allFilesAccess !== false) { o.onResume = null; go('scan'); } };
        } else if (step === 'scan') {
          Onboarding.show(o, 'scan', 'small scan', h('div.ob-art.radar', { html: MARK + '<i></i><i></i><i></i>' }), h('h1', { text: 'Finding your games' }),
            h('div.ob-count', null, h('b', { text: '0' }), h('span', { text: 'games found' })), h('p.prog-text', { text: 'Looking through your storage…' }));
          try { localStorage.removeItem('ow.ob.access'); } catch { }
          o.input = () => {}; o.hints = []; Hints.render(); S.busy = 'Looking for games'; renderStatus(); Onboarding.scanAt = performance.now(); call('smartScan');
        }
      };
      // back from Android's settings in a restarted app: carry straight on to finding games
      let resume = false; try { resume = localStorage.getItem('ow.ob.access') === '1'; } catch { }
      pushOverlay(o); go(resume && S.info.allFilesAccess !== false ? 'scan' : resume ? 'access' : 'hello');
    },
    // The scan is done (usually in a blink): roll the counter up to the total while each system you have games for
    // pops in beneath it with its logo and count, then carry on. About two to three seconds; instant with Reduce motion.
    reveal(next) {
      const b = $('.ob-count b'), card = Onboarding.o && Onboarding.o.card;
      const games = S.items.filter(i => visible(i)), total = games.length;
      const per = {}; for (const i of games) per[i.platform] = (per[i.platform] || 0) + 1;
      const sys = Object.keys(per).map(id => ({ p: P(id), n: per[id] })).sort((a, b) => b.n - a.n).slice(0, 8);
      if (!b || !card || document.body.classList.contains('reduce')) { if (b) b.textContent = total; return setTimeout(next, 600); }
      const from = +b.textContent || 0, dur = clamp(700 + total * 40, 1200, 2200), STEP = 280, t0 = performance.now();
      const chips = h('div.ob-found');
      const txt = $('.prog-text'); if (txt) txt.replaceWith(chips); else card.append(chips);
      let shown = 0;
      const frame = now => {
        const k = Math.min(1, (now - t0) / dur), e = 1 - Math.pow(1 - k, 3);
        b.textContent = Math.round(from + (total - from) * e);
        while (shown < sys.length && now - t0 >= 250 + shown * STEP) {
          const { p, n } = sys[shown++];
          chips.append(h('span.ob-chip', null, LOGOS[p.id] ? h('img', { class: LOGOS[p.id], src: `logos/${p.id}.webp`, alt: '' }) : h('b', { text: p.short || p.name }), h('i', { text: n })));
          haptic('tick');
        }
        if (k < 1 || shown < sys.length) return requestAnimationFrame(frame);
        b.classList.remove('tick'); void b.offsetWidth; b.classList.add('tick');   // one little bump as it lands
        setTimeout(next, 1100);
      };
      requestAnimationFrame(frame);
    },
    // the scan's running count (called from odinOnScanProgress)
    count(n) {
      const b = $('.ob-count b'); if (!b || n < 0 || b.textContent === String(n)) return;
      b.textContent = n; b.classList.remove('tick'); void b.offsetWidth; b.classList.add('tick');
    },
    // after the scan, if any game turned up more than once: a port and its disc, or two copies of one game.
    // Both tidy-ups are on already; this shows what they do and lets you keep everything instead.
    tidy() {
      const o = Onboarding.o, roms = S.items.filter(i => i.kind === 'rom' && !i.stats.hidden);
      const ported = roms.filter(r => r.portOf), dup = roms.filter(r => r.dupeOf);
      if (!o || (!ported.length && !dup.length)) return Onboarding.emus();
      const names = list => { const t = [...new Set(list.map(r => (S.byId.get(r.portOf || r.dupeOf) || r).title))]; return t.length <= 2 ? t.join(' and ') : `${t.slice(0, 2).join(', ')} and ${t.length - 2} more`; };
      const rows = [
        ported.length && { key: 'hidePortRoms', title: 'Play the native port', desc: `You have both the port and the disc of ${names(ported)}. Show just the port.` },
        dup.length && { key: 'hideDupes', title: 'Show each game once', desc: `${names(dup)} ${dup.length === 1 ? 'is' : 'are'} here more than once. Show one copy.` },
      ].filter(Boolean);
      let fi = rows.length;   // start on Continue
      const els = rows.map((r, x) => h('div.ob-opt', { onclick: () => { fi = x; o.input('a'); } }, h('div', null, h('b', { text: r.title }), h('small', { text: r.desc })), h('i.tog')));
      const go = h('span.btn.primary.ob-go', { text: 'Continue', onclick: () => { fi = rows.length; o.input('a'); } });
      const paint = () => { rows.forEach((r, x) => { els[x].classList.toggle('on', !!S.settings[r.key]); els[x].classList.toggle('f', fi === x); }); go.classList.toggle('f', fi === rows.length); };
      Onboarding.show(o, 'tidy', 'small', h('h1', null, 'Keep it ', h('em', { text: 'tidy' })),
        h('p', { text: 'Some of your games turned up twice. Alcove shows each one once, the best way to play it.' }),
        h('div.ob-opts', null, els), h('div.btns', null, go));
      paint();
      o.hints = [['a', 'Select']]; Hints.render();
      o.input = b => {
        if (b === 'up' || b === 'down') { const k = clamp(fi + (b === 'down' ? 1 : -1), 0, rows.length); if (k !== fi) { fi = k; paint(); haptic(); } }
        if (b === 'a') {
          haptic('click');
          if (fi < rows.length) { const k = rows[fi].key; S.settings[k] = !S.settings[k]; saveSettings(); paint(); }
          else Onboarding.emus();
        }
      };
    },
    // which emulator plays each system you have games for: what Alcove picked, a way to change it (left/right), and a
    // plain warning with a way to get one when a system has none
    emus() {
      const o = Onboarding.o; if (!o) return Onboarding.chooseLayout();
      loadEmus();
      const sys = systems().filter(p => p.exts && p.exts.length && !p.virtual);
      if (!sys.length) return Onboarding.chooseLayout();
      const opts = p => { const r = refsFor(p.id).filter(x => !x.startsWith('chooser') && refInstalled(x)); return r.filter((x, i) => r.indexOf(x) === i); };
      const pick = p => { const c = S.settings.platformEmulator[p.id]; return c && refInstalled(c) ? c : autoRef(p.id); };
      const want = p => refsFor(p.id).map(r => S.emus[r.split(':')[0]]).find(e => e && e.id !== 'retroarch') || S.emus.retroarch;   // what to suggest getting
      let fi = sys.length;   // start on Continue
      const list = h('div.ob-emus'), go = h('span.btn.primary.ob-go', { text: 'Continue', onclick: () => { fi = sys.length; o.input('a'); } });
      const head = h('h1'), sub = h('p');
      let painted = false;
      const paint = () => {
        loadEmus(); if (painted) list.classList.add('settled'); painted = true;   // rows rise in once, not on every move
        const missing = sys.filter(p => !pick(p)).length;
        put(head, missing ? 'Almost ' : 'Ready to ', h('em', { text: missing ? 'ready' : 'play' }));
        sub.textContent = missing ? `${missing === 1 ? 'One system needs' : `${missing} systems need`} an emulator. Press A to get one, or carry on and add it later.`
          : 'Each system opens in an emulator you have. Press left or right to choose a different one.';
        put(list, ...sys.map((p, x) => {
          const ref = pick(p), all = opts(p), e = !ref && want(p), ra = ref && ref.startsWith('retroarch:');
          return h('div.ob-emu', { class: (fi === x ? 'f ' : '') + (ref ? '' : 'miss'), onclick: () => { fi = x; o.input(ref ? 'right' : 'a'); } },
            LOGOS[p.id] ? h('img', { class: LOGOS[p.id], src: `logos/${p.id}.webp`, alt: '' }) : h('i.dot', { style: { background: p.color || '#888' } }),
            h('div', null, h('b', { text: p.name }), h('small', { text: `${p.count} ${p.count === 1 ? 'game' : 'games'}` + (ra ? ` · needs the ${ref.split(':')[1].replace(/_/g, ' ')} core in RetroArch` : '') })),
            ref ? h('span.ob-pick', null, all.length > 1 ? h('i', { text: '‹' }) : null, emuName(ref).replace(/ \(.*\)$/, ''), all.length > 1 ? h('i', { text: '›' }) : null)
              : h('span.ob-get', { text: e ? `Get ${e.name}` : 'No emulator' }));
        }));
        go.classList.toggle('f', fi === sys.length);
        const f = list.children[fi]; f && f.scrollIntoView({ block: 'nearest' });
        o.hints = fi < sys.length ? (pick(sys[fi]) ? (opts(sys[fi]).length > 1 ? [['◀ ▶', 'Change'], ['a', 'Next']] : [['a', 'Next']]) : [['a', 'Get it']]) : [['a', 'Continue']];
        Hints.render();
      };
      Onboarding.show(o, 'emus', 'small', h('div.ob-head', null, head, sub), list, h('div.btns', null, go));
      paint();
      o.onResume = () => { if (Onboarding.step === 'emus') paint(); };   // back from the Play Store
      o.input = b => {
        if (b === 'up' || b === 'down') { const k = clamp(fi + (b === 'down' ? 1 : -1), 0, sys.length); if (k !== fi) { fi = k; paint(); haptic(); } return; }
        const p = sys[fi];
        if ((b === 'left' || b === 'right') && p) {
          const all = opts(p); if (all.length < 2) return;
          const nx = all[(all.indexOf(pick(p)) + (b === 'right' ? 1 : all.length - 1)) % all.length];
          const pe = { ...S.settings.platformEmulator };
          if (nx === autoRef(p.id)) delete pe[p.id]; else pe[p.id] = nx;   // the automatic choice stays automatic
          S.settings.platformEmulator = pe; saveSettings(); haptic(); paint(); return;
        }
        if (b === 'a') {
          haptic('click');
          if (!p) { o.onResume = null; return Onboarding.chooseLayout(); }
          if (!pick(p)) { const e = want(p); if (e) call('openStore', e.packages[0]); return; }
          fi++; paint();
        }
      };
    },
    // after the first scan: pick a look, then wait for the artwork while it fills in a wall of boxes
    chooseLayout() {
      const o = Onboarding.o || Onboarding.scene({});
      const keys = Object.keys(LAYOUTS); let li = Math.max(0, keys.indexOf(S.settings.layout));
      const PV = { spotlight: [[0, 0, 100, 100, .08], [6, 72, 27, 20], [37, 72, 27, 20], [68, 72, 27, 20], [6, 28, 32, 9], [6, 42, 22, 5]],
        covers: [[38, 10, 24, 58], [12, 20, 20, 40], [68, 20, 20, 40], [40, 76, 20, 6]],
        library: [[4, 10, 18, 5], [4, 21, 18, 5], [4, 32, 18, 5], [30, 10, 15, 34], [48, 10, 15, 34], [66, 10, 15, 34], [30, 54, 15, 34], [48, 54, 15, 34]],
        calm: [[8, 22, 14, 44, .5], [26, 22, 14, 44, .7], [43, 16, 16, 52], [62, 22, 14, 44, .7], [80, 22, 14, 44, .5], [38, 76, 26, 6], [43, 87, 16, 5]],
        index: [[6, 14, 34, 5, .3], [6, 28, 40, 5, .5], [6, 44, 46, 8], [6, 62, 38, 5, .5], [6, 76, 30, 5, .3], [64, 14, 22, 56], [64, 78, 22, 5]], };
      const n = S.items.filter(i => visible(i)).length, cards = [];
      const pick = () => cards.forEach((c, x) => c.classList.toggle('f', x === li));
      Onboarding.show(o, 'layout', 'wide', h('h1', null, n ? h('em', { text: `${n} ${n === 1 ? 'game' : 'games'}` }) : null, n ? ' found' : 'Choose your look'),
        h('p', { text: 'Now choose how they’re shown. You can change this any time in Settings.' }),
        h('div.layouts', null, keys.map((k, x) => { const c = h('div.lay', { style: { '--d': x * 70 + 'ms' }, onclick: () => { if (li === x) o.input('a'); else { li = x; pick(); haptic(); } } },
          h('div.pv', null, PV[k].map(([l, t, w, hh, op]) => h('i', { style: { left: l + '%', top: t + '%', width: w + '%', height: hh + '%', opacity: op || 1 } }))),
          h('b', { text: LAYOUTS[k].name }), h('small', { text: LAYOUTS[k].desc })); cards.push(c); return c; })));
      pick();
      o.hints = [['a', 'Choose']]; Hints.render();
      o.input = b => {
        if (b === 'left' || b === 'right' || b === 'up' || b === 'down') {
          const k = clamp(li + ({ left: -1, right: 1, up: 0, down: 0 })[b], 0, keys.length - 1);   // (one row)
          if (k !== li) { li = k; pick(); haptic(); }
        }
        if (b === 'a') {
          haptic('click');
          S.settings.layout = keys[li]; S.settings.onboarded = true; saveSettings(); call('setupDone');   // (home is built at the very end, once the artwork is in)
          if (S.settings.autoScrape && n) call('scrape', null, JSON.stringify(S.settings.scrapeKinds), false);   // (already running: ignored)
          if (Art.running) waitForArt(); else done();
        }
      };
      if (!Overlays.includes(o)) pushOverlay(o);
      // home is built only now, with every picture that arrived, behind the scene; the sky lifts once its images are drawn
      const finish = () => {
        if (Onboarding.step === null) return; Art.listen = null; Onboarding.step = null; Onboarding.o = null;
        o.hints = []; o.input = () => {}; Hints.render();
        loadLibrary(); applyLook(); Nav.home();
        const imgs = [...$('#view').querySelectorAll('img')].filter(im => im.src);
        const ready = Promise.all(imgs.map(im => (im.decode ? im.decode() : Promise.resolve()).catch(() => { })));
        Promise.race([ready, new Promise(r => setTimeout(r, 2500))]).then(() => {
          o.el.classList.add('leave'); setTimeout(() => { popOverlay(true); setTimeout(() => call('holdRefresh', false), 1500); }, 700);
        });
      };
      function done(tiles) {
        Onboarding.show(o, 'art', 'small', tiles || h('div.ob-art', { html: MARK }), h('h1', null, 'You’re ', h('em', { text: 'all set' })), h('p', { text: 'Enjoy your games.' }));
        o.hints = []; o.input = () => {}; Hints.render(); setTimeout(finish, 1500);
      }
      // so home looks complete the first time you see it: the boxes fill in as they download (B skips; the rest keeps coming in behind)
      function waitForArt() {
        const games = S.items.filter(i => visible(i)).slice(0, 18), tiles = new Map(), bar = h('i'), txt = h('span');
        const wall = h('div.ob-wall', null, games.map((it, x) => {
          const p = P(it.platform), t = h('div.ob-tile', { style: { '--d': x * 40 + 'ms', '--c': p.color || `hsl(${hue(p.id)} 45% 40%)` } }, h('small', { text: it.title }));
          tiles.set(it.id, t); return t;
        }));
        Onboarding.show(o, 'art', 'wide', h('h1', null, 'Bringing in your ', h('em', { text: 'artwork' })),
          h('p', { text: 'Box art, logos and backgrounds for every game.' }), wall, h('div.ob-bar', null, bar), h('div.ob-sub', null, txt));
        let last = 0, t, stall;
        const fill = () => {
          last = performance.now(); loadLibrary();
          for (const it of S.items) {
            const tile = tiles.get(it.id), u = tile && !tile.dataset.on && coverUrl(it); if (!u) continue;
            tile.dataset.on = 1; const img = h('img', { alt: '', decoding: 'async', src: sized(u, 300) });
            img.onload = () => { tile.classList.add('on'); haptic('tick'); }; tile.prepend(img);
          }
        };
        const show = () => {
          clearTimeout(stall);
          if (!Art.running) { clearTimeout(t); fill(); Art.listen = null; setTimeout(() => done(wall), 900); return; }
          stall = setTimeout(() => { if (Onboarding.step === 'art') finish(); }, 15000);   // the download went quiet: don't keep you waiting
          bar.style.transform = `scaleX(${Art.total ? (Art.done / Art.total).toFixed(3) : .03})`;
          txt.textContent = Art.total ? `${Art.done} of ${Art.total} games` : 'Starting…';
          clearTimeout(t); if (performance.now() - last > 1200) fill(); else t = setTimeout(fill, 1200);
        };
        Art.listen = show; show();
        o.hints = [['b', 'Skip']]; o.input = b => { if (b === 'b') { clearTimeout(stall); finish(); } }; Hints.render();
      }
    },
  };

  // ------------------------------------------------------------------ status + hints
  function renderStatus() {
    const s = S.status || {};
    const d = new Date(s.epoch || Date.now()), t = s.time ? s.time + (s.ampm ? ' ' + s.ampm : '') : d.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
    put($('#status'), S.busy ? h('span.act', null, h('i'), S.busy) : null,
      s.battery >= 0 ? h('span.batt', { class: s.charging ? 'chg' : '' }, h('b', null, h('i', { style: { width: `calc(${clamp(s.battery, 0, 100)}% - .24rem)` } })), `${s.battery}%`) : null,
      h('span', { text: t }),
      h('span.me', { 'data-k': 'select', onclick: () => Profile.open() }, Profile.avatar()));
  }
  const pollStatus = () => { if (document.hidden) return; S.status = parse(call('getDeviceStatus'), null); renderStatus(); Power.apply(); };

  /** Low power mode: simpler effects (no reflections, no light sweep, pre-blurred backgrounds) and no 120 Hz boost.
   *  Auto turns it on for weaker graphics chips, under 4 GB of memory, or while Battery Saver is on. */
  const Power = (() => {
    let gpu = null, last = null;
    function chip() {
      if (gpu) return gpu;
      const key = 'ow.gpu.' + navigator.userAgent;
      try { const c = localStorage.getItem(key); if (c) return (gpu = JSON.parse(c)); } catch { }
      let name = '';
      try {
        const gl = document.createElement('canvas').getContext('webgl'), ext = gl && gl.getExtension('WEBGL_debug_renderer_info');
        name = String(ext ? gl.getParameter(ext.UNMASKED_RENDERER_WEBGL) : (gl && gl.getParameter(gl.RENDERER)) || '');
        const lose = gl && gl.getExtension('WEBGL_lose_context'); lose && lose.loseContext();
      } catch { }
      // entry-level mobile GPUs: Mali-4xx/T/G3x/G5x (Unisoc T6xx/T7xx, Helio), Adreno 3xx–5xx and 60x–61x, PowerVR
      const weak = /Mali-(4|T|G3|G5)|PowerVR|Adreno[^0-9]*([1-5]\d\d|6[01]\d)\b/i.test(name) || (navigator.deviceMemory > 0 && navigator.deviceMemory < 4);
      gpu = { name, weak };
      try { localStorage.setItem(key, JSON.stringify(gpu)); } catch { }
      return gpu;
    }
    const saver = () => !!(S.status && S.status.powerSave);
    const on = () => S.settings.lowPower === 'on' || (S.settings.lowPower !== 'off' && (chip().weak || saver()));
    function apply() {
      const v = on(); if (v === last) return; last = v;
      document.body.classList.toggle('lowpower', v); call('setLowPower', v);
      try { Bg.reset(); const it = Nav.view && Nav.view.item && Nav.view.item(); it && Bg.set(it, true); } catch { }   // reload the background at the right size
    }
    /** Why Auto is on/off, for the setting's description. */
    const reason = () => chip().weak ? `On: ${((/(Adreno|Mali|PowerVR|Xclipse|Immortalis)[^,)]*/i.exec(chip().name.replace(/\(TM\)/g, '')) || [])[0] || 'this device').replace(/\s+/g, ' ').trim()} is an entry-level chip` : saver() ? 'On while Battery Saver is on' : 'Off: this device has power to spare';
    return { apply, on, reason };
  })();
  const Hints = {
    render() {
      const o = top(), sw = S.settings.swapAB;
      const K = k => (k.length > 1 ? k.toUpperCase() : sw && k === 'a' ? 'B' : sw && k === 'b' ? 'A' : k.toUpperCase());
      let list;
      if (o) list = o.hints || [];
      else {
        const v = Nav.view, it = v && v.item && v.item();
        list = [];
        if (it) list.push(['a', v.apps ? 'Open' : playLabel(it)], ['x', 'Options'], ...(Nav.kind() === 'collection' ? [['y', 'Surprise me']] : []));
        else if (v && v.opens) list.push(['a', 'Open']);
        else if (v && v.search) list.push(...(v.hints || [['a', 'Type']]));
        else if (v && v.hints) list.push(...v.hints);
        if (Nav.depth > 1) list.push(['b', 'Back']);
        list.push(['l1', 'Tabs'], ['select', 'Profile'], ['start', 'Settings']);
      }
      const sig = sw + JSON.stringify(list); if (sig === Hints.sig) return; Hints.sig = sig;   // unchanged: don't rebuild (it repainted every step)
      put($('#hints'), list.map(([k, t]) => h('span', { 'data-k': k === 'l1' ? 'r1' : k }, h('kbd', { class: k.length > 1 ? 'wide' : '', text: K(k) }), t)));
    },
  };

  // ------------------------------------------------------------------ input
  let lastInput = 0;   // when you last pressed or swiped (background refreshes wait until you pause)
  function input(b, rep) {
    lastInput = performance.now();
    if (S.settings.swapAB) b = b === 'a' ? 'b' : b === 'b' ? 'a' : b;
    const o = top();
    if (Return.end) { Return.end(); return; }   // any button: skip the way back in
    if (o) { o.input(b, rep); return; }
    if ($('#launch').classList.contains('on')) return;
    const v = Nav.view;
    if ((b === 'l2' || b === 'r2') && HomeFilter.on()) { if (!rep) Nav.filter(b === 'r2' ? 1 : -1); return; }
    if (v && v.input(b, rep)) { Hints.render(); return; }
    const it = v && v.item && v.item();
    switch (b) {
      case 'a': if (it) launch(it); break;
      case 'x': if (it) options(it); break;
      case 'r3': case 'y': if (it && b === 'r3') Details.open(it); else if (b === 'y') { if (Nav.kind() === 'collection') Surprise.open(); else Nav.show('search'); } break;
      case 'start': Settings.open(); break;
      case 'select': Profile.open(); break;
      case 'b': if (!Nav.back() && Nav.tab() !== 0) Nav.setTab(0); break;
      case 'l1': Nav.setTab(Nav.tab() - 1); break;
      case 'r1': Nav.setTab(Nav.tab() + 1); break;
    }
    Hints.render();
  }
  const KEYS = { ArrowLeft: 'left', ArrowRight: 'right', ArrowUp: 'up', ArrowDown: 'down', Enter: 'a', Escape: 'b', PageUp: 'l2', PageDown: 'r2', Tab: 'r1' };
  const LETTERS = { x: 'x', y: 'y', q: 'l1', e: 'r1', s: 'start', d: 'r3' };
  addEventListener('keydown', e => {
    const v = Nav.view;
    if (!top() && v && v.key && v.key(e)) { e.preventDefault(); return; }
    const b = KEYS[e.key] || (!(v && v.search) && LETTERS[e.key]); if (!b) return;
    e.preventDefault(); input(b, e.repeat);
  });

  /** A tap on anything with data-k presses that button (on-screen buttons, hints, the back crumb). */
  const press = k => k === 'close' ? popOverlay() : input(S.settings.swapAB && (k === 'a' || k === 'b') ? (k === 'a' ? 'b' : 'a') : k);
  document.addEventListener('click', e => { const t = e.target.closest && e.target.closest('[data-k]'); if (t) { e.stopPropagation(); press(t.dataset.k); } });

  /** Touch: swipes move through rows, grids and lists exactly as the controller does, one item per item-width
   *  of finger travel, so whatever is under your finger follows it; a flick keeps going and eases to a stop.
   *  A drag never counts as a tap. */
  const Touch = (() => {
    let s = null, flingT = 0, suppress = false;
    const target = () => top() || Nav.view;
    const stopFling = () => { clearTimeout(flingT); flingT = 0; };
    addEventListener('pointerdown', e => {
      if (e.pointerType === 'mouse' && e.button !== 0) return;
      if (e.pointerType === 'touch') document.body.classList.add('touch');
      stopFling(); suppress = false;
      if (Return.end) { Return.end(); suppress = true; return; }
      s = { x: e.clientX, y: e.clientY, ax: null, done: 0, step: 0, pts: [[performance.now(), e.clientX, e.clientY]], el: e.target };
    }, { capture: true, passive: true });
    addEventListener('pointermove', e => {
      if (!s) return;
      const dx = e.clientX - s.x, dy = e.clientY - s.y, now = performance.now();
      s.pts.push([now, e.clientX, e.clientY]); if (s.pts.length > 8) s.pts.shift();
      if (!s.ax) {
        if (Math.hypot(dx, dy) < 14) return;
        const ax = Math.abs(dx) > Math.abs(dy) ? 'x' : 'y', t = target();
        if (t && t.dragStart) t.dragStart(s.el);
        const st = t && t.step && t.step(ax);
        if (!st) { s = null; return; }   // this screen doesn't scroll that way
        s.ax = ax; s.step = Math.max(24, st); s.base = ax === 'x' ? dx : dy; suppress = true;
      }
      const d = (s.ax === 'x' ? dx : dy) - s.base, want = Math.trunc(d / s.step);
      while (s.done !== want) {   // finger left/up → content follows → selection moves right/down
        const fwd = want > s.done; s.done += fwd ? 1 : -1;
        input(s.ax === 'x' ? (fwd ? 'left' : 'right') : (fwd ? 'up' : 'down'), true);
      }
    }, { capture: true, passive: true });
    const up = () => {
      if (!s) return;
      const g = s; s = null;
      if (!g.ax) return;
      // flick: carry on with the release speed, slowing down step by step
      const p = g.pts, a = p[0], b = p[p.length - 1], dt = Math.max(1, b[0] - a[0]);
      const v = ((g.ax === 'x' ? b[1] - a[1] : b[2] - a[2]) / dt) * 1000 / g.step;   // steps per second
      if (Math.abs(v) < 4 || performance.now() - b[0] > 90) return;
      const dir = g.ax === 'x' ? (v < 0 ? 'right' : 'left') : (v < 0 ? 'down' : 'up');
      let n = Math.min(40, Math.round(Math.abs(v) * .35)), gap = 1000 / Math.abs(v);
      const tick = () => { if (n-- <= 0) return stopFling(); input(dir, true); gap *= 1.16; flingT = setTimeout(tick, Math.min(gap, 220)); };
      flingT = setTimeout(tick, Math.min(gap, 120));
    };
    addEventListener('pointerup', up, { capture: true, passive: true });
    addEventListener('pointercancel', () => { s = null; }, { capture: true, passive: true });
    // a drag (or the tap that skipped the way back from a game) is not a click
    addEventListener('click', e => { if (suppress) { e.stopPropagation(); e.preventDefault(); suppress = false; } }, { capture: true });
    // the release after a long-press must not also click whatever just opened under the finger
    return { stop: stopFling, swallow() { suppress = true; } };
  })();

  // ------------------------------------------------------------------ native hooks
  // Data refreshes (scan finished, art arrived, a game was played): redraw in place, and only if something changed.
  function reload() { if (loadLibrary()) Nav.refresh(true); }
  document.addEventListener('visibilitychange', () => { document.body.classList.toggle('hidden', document.hidden); if (document.hidden) saveFocus(); });
  // window.__lat = [] turns on latency logging: press → handled → first frame drawn (ms), for testing only
  window.odinInput = (b, rep, at) => { document.body.classList.remove('touch');
    if (window.__lat && at) { const t0 = Date.now(); requestAnimationFrame(() => setTimeout(() => window.__lat.push([b, t0 - at, Date.now() - at]), 0)); }
    { const dir = /^(left|right|up|down)$/.test(b); Skim.step(!!rep && dir, dir); }
    try { input(b, !!rep); } catch (e) { console.error(e); } };
  /** "You played Jak and Daxter for 1 h 12 min" (sessions of 5 min or more; Settings › System › Session summary). */
  function sessionNote() {
    const l = parse(call('takeLastSession'), null);
    if (!l || S.settings.sessionNote === false || l.seconds < 300) return;
    const d = S.byId.get(l.id), it = d ? (d.discOf ? S.byId.get(d.discOf) || d : d) : null; if (!it) return;
    setTimeout(() => toast(`You played ${it.title} for ${dur(l.seconds)}${it.stats.seconds > l.seconds + 60 ? ` · ${dur(it.stats.seconds)} in total` : ''}`, 4200), 700);
  }
  window.odinOnResume = played => {
    loadEmus(); pollStatus();
    S.info = parse(call('getInfo'), S.info) || S.info;
    const back = document.body.classList.contains('launching');
    if (played) { reload(); RA.afterPlay(); sessionNote(); }
    { const note = call('updateNote'); if (note) setTimeout(() => toast(note, 5200), 1200); }   // an update couldn't install during the game
    if (back) Return.play();
    else $('#launch').classList.remove('on');
    const o = top(); if (o && o.onResume) o.onResume();
  };
  window.odinOnHome = () => { if (Onboarding.step) return; while (Overlays.length) popOverlay(); Nav.home(); };
  window.odinOnAppsChanged = () => { loadEmus(); reload(); };
  window.odinOnScanProgress = (n, dir) => {
    S.busy = n < 0 ? 'Looking for games' : `Scanning · ${n} found`; renderStatus();
    const p = $('.prog-text'); if (p) p.textContent = n < 0 ? `Looking in ${String(dir).replace(/^\/storage\/emulated\/0/, 'Internal storage')}` : `In ${String(dir).replace(/^\/storage\/emulated\/0\/?/, '') || 'Internal storage'}`;
    Onboarding.count(n);
  };
  window.odinOnFoldersChanged = list => { S.settings.romFolders = list || []; };
  window.odinOnLibraryChanged = n => {
    const had = new Set(S.items.filter(i => i.kind === 'rom').map(i => i.id));
    S.busy = ''; loadEmus(); reload(); renderStatus();
    if (RA.on) call('getRAState', true, false);   // new games: find their achievement sets
    const added = had.size ? S.items.filter(i => i.kind === 'rom' && !had.has(i.id)).length : 0;   // (not on the very first scan)
    if (added && Onboarding.step !== 'scan') toast(added === 1 ? 'Added 1 new game' : `Added ${added} new games`);
    if (Onboarding.step === 'scan') {
      if (S.settings.autoScrape && S.items.length) { Art.running = true; call('scrape', null, JSON.stringify(S.settings.scrapeKinds), false); }
      Onboarding.step = 'found';
      Onboarding.reveal(() => Onboarding.tidy());   // the count rolls up and each system pops in, then the next step
      return;
    }
    if (n > 0 && S.settings.autoScrape && S.settings.onboarded) call('scrape', null, JSON.stringify(S.settings.scrapeKinds), false);
  };
  /** Artwork fetching, as the UI sees it: progress for setup's last step, and new art shown as it arrives. */
  const Art = { running: false, done: 0, total: 0, found: 0, shown: 0, at: 0, listen: null };
  window.odinOnScrapeProgress = (d, t, f) => {
    Art.running = true; Art.done = d; Art.total = t; Art.found = f || 0;
    S.busy = `Artwork ${d} of ${t}`; renderStatus(); Art.listen && Art.listen();
    // pictures arrived: show them every few seconds rather than only at the end (never while a menu is open or you're mid-move)
    if (Art.found > Art.shown && !top() && performance.now() - Art.at > 3000 && performance.now() - lastInput > 1200) { Art.shown = Art.found; Art.at = performance.now(); reload(); }
  };
  const scrapeRefresh = debounce(() => { if (!top()) reload(); }, 600);
  window.odinOnScrapeDone = f => { Art.running = false; Art.shown = 0; S.busy = ''; renderStatus(); Art.listen && Art.listen(); if (f > 0) scrapeRefresh(); };   // art just appears; no interruption
  window.odinOnArtPicked = () => reload();
  window.odinOnText = (id, v) => Text.done(id, v);
  // Motion tuned for the refresh rate: at 60 Hz the big slides glide a little longer and start less abruptly, so each
  // frame moves ~30% less (48 → 34 px per frame for a cover) and reads as smooth instead of stepped. 120 Hz is unchanged.
  window.odinHz = hz => document.body.classList.toggle('hz60', hz > 0 && hz < 90);
  window.odinHz(+call('animHz') || +((parse(call('getInfo'), null) || {}).refreshRate) || 0);   // until the first press shows the real rate
  // the app made the WebView focusable for typing: focus the field again so the keyboard connects to it
  window.odinKeyboardReady = () => { const el = document.querySelector('.se-box.typing .se-in, .si-f.typing input'); if (el) { el.blur(); el.focus({ preventScroll: true }); const n = el.value.length; el.setSelectionRange(n, n); } };
  window.odinOnKeyboard = shown => { const a = document.activeElement; if (!shown && a && a.tagName === 'INPUT') a.blur(); };
  window.odinOnDownload = (id, path, err) => Setup.done(id, path, err);
  window.odinOnBios = (id, res) => Setup.done(id, res);

  // ------------------------------------------------------------------ boot
  function boot() {
    installSprings(); loadSettings(); applyLook(); setTimeout(() => Sound.preload(), 400);
    S.info = parse(call('getInfo'), {}) || {};
    if (S.info.debug) window.__ow = { S, Nav, reload, launch, Power, Onboarding, chooseEmu, playWith, P };   // test handle: debug builds only
    S.secrets = parse(call('getSecretStatus'), {}) || {};
    loadLibrary(); loadEmus(); RA.load(true, false);
    pollStatus(); setInterval(pollStatus, 30000);
    Setup.checkBios(() => { if (Nav.tab() === 1 && !top()) Nav.refresh(true); });
    Nav.home();
    requestAnimationFrame(() => document.body.classList.remove('booting'));
    if (S.settings.autoUpdate !== false && !S.info.debug) setTimeout(() => Update.check(false), 6000);
    if (S.info.updatedFrom && S.settings.onboarded) Update.welcome(S.info.updatedFrom, S.info.version);   // just restarted after an update   // (a debug build can't take a release anyway)
    if (!S.settings.onboarded || S.info.freshInstall) Onboarding.open();   // a reinstall keeps settings on storage, but deserves the setup
    else if (S.settings.autoScrape && S.items.some(i => (i.kind === 'rom' || ['ports', 'pc'].includes(i.platform)) && !coverUrl(i))) setTimeout(() => call('scrape', null, JSON.stringify(S.settings.scrapeKinds), false), 3000);
  }

  // ------------------------------------------------------------------ desktop mock (open index.html in Chrome)
  function mockBridge() {
    console.info('[alcove] desktop mock bridge');
    const A = '../../../../../mockups/v4/art/';
    const plats = [
      { id: 'ps2', name: 'PlayStation 2', short: 'PS2', maker: 'Sony', color: '#2846a8', exts: ['iso'], emulators: ['armsx2', 'nethersx2', 'chooser'] },
      { id: 'gc', name: 'GameCube', short: 'GC', maker: 'Nintendo', color: '#6a5acd', exts: ['iso'], emulators: ['dolphin', 'retroarch:dolphin', 'chooser'] },
      { id: 'ports', name: 'PC & Console Ports', short: 'Ports', color: '#ff7a45', virtual: true, exts: [], emulators: [] },
      { id: 'android', name: 'Android Games', short: 'Android', color: '#3ddc84', virtual: true, exts: [], emulators: [] },
      { id: 'apps', name: 'Apps', short: 'Apps', color: '#8892a6', virtual: true, exts: [], emulators: [] },
    ];
    const art = k => ({ boxart: A + k + '-box.jpg', boxart_hq: A + k + '-box.jpg', fanart: A + k + '-fan1.jpg', fanart2: A + k + '-fan2.jpg', logo: A + k + '-logo.png' });
    const R = (id, p, title, k, meta, stats = {}) => ({ id, kind: 'rom', platform: p, title, file: title + '.iso', media: art(k), meta, stats });
    const items = [
      R('g1', 'ps2', 'Jak and Daxter - The Precursor Legacy', 'jak', { year: '2001', genre: 'Platform', developer: 'Naughty Dog', synopsis: 'Jak and his friend Daxter, now an ottsel after falling into dark eco, set out to find the one sage who can change him back.' }, { last: Date.now() - 36e5 * 5, seconds: 7500 }),
      R('g2', 'ps2', 'Ratchet & Clank', 'ratchet', { year: '2002', genre: 'Action', developer: 'Insomniac Games', synopsis: 'Join space mechanic Ratchet and his robot pal Clank on a platform adventure that spans multiple worlds.' }),
      R('g3', 'gc', 'The Legend of Zelda - Twilight Princess', 'zelda', { year: '2006', genre: 'Action-adventure', developer: 'Nintendo EAD', synopsis: 'Twilight is spreading across Hyrule. Link, now able to turn into a wolf, teams up with the mysterious Midna to drive back the shadow.' }, { last: Date.now() - 864e5, seconds: 45600, favorite: true }),
      R('g4', 'gc', 'Star Fox Adventures', 'sfa', { year: '2002', genre: 'Action-adventure', developer: 'Rare' }),
      R('g5', 'ps2', 'Sly Cooper and the Thievius Raccoonus', 'sly', { year: '2002', genre: 'Platform', developer: 'Sucker Punch' }),
      R('g6', 'gc', 'Super Mario Sunshine', 'sunshine', { year: '2002', genre: 'Platform', developer: 'Nintendo EAD' }),
      R('g7', 'ps2', 'Namco Museum', 'namco', { year: '2001', genre: 'Arcade', developer: 'Namco' }, { last: Date.now() - 36e5 * 30, seconds: 1200 }),
    ];
    items.find(i => i.id === 'g7').media = { boxart: A + 'namco-box.jpg', logo: A + 'namco-logo.png' };
    // test switches: ?n=3000 (a big library), ?bare=1 (games without art), ?layout=library|covers|spotlight
    const q = new URLSearchParams(location.search), keys = ['jak', 'ratchet', 'zelda', 'sfa', 'sly', 'sunshine'];
    plats.push({ id: 'snes', name: 'Super Nintendo', short: 'SNES', maker: 'Nintendo', color: '#6b5fb5', exts: ['sfc'], emulators: ['retroarch:snes9x'] },
      { id: 'saturn', name: 'Sega Saturn', short: 'Saturn', maker: 'Sega', color: '#3b4a8c', exts: ['chd'], emulators: ['retroarch:yabasanshiro'] });
    const words = ['Super', 'Mega', 'Star', 'Dragon', 'Quest', 'Legend', 'Racer', 'Battle', 'Island', 'Shadow', 'Kingdom', 'Final', 'Ninja', 'Crystal', 'Thunder', 'Moon', 'Rocket', 'Puzzle', 'Knight', 'Zero'];
    for (let k = 0; k < (+q.get('n') || 0); k++) {
      const t = `${words[k * 7 % 20]} ${words[(k * 13 + 5) % 20]}${k % 3 ? '' : ' ' + (k % 9 + 2)}`;
      items.push({ id: 'n' + k, kind: 'rom', platform: ['ps2', 'gc', 'snes', 'saturn'][k % 4], title: t, file: t + '.iso', media: k % 5 ? art(keys[k % 6]) : {}, meta: { year: String(1990 + k % 15) }, stats: {} });
    }
    if (q.get('bare')) [['b1', 'snes', 'Super Mario World 2: Yoshi’s Island', '1995'], ['b2', 'saturn', 'Panzer Dragoon Saga', '1998'], ['b3', 'gc', 'Pikmin', '2001'], ['b4', 'ps2', 'Shin Megami Tensei: Digital Devil Saga 2', '2005']]
      .forEach(([id, p, title, year]) => items.unshift({ id, kind: 'rom', platform: p, title, file: title, media: {}, meta: { year }, stats: { last: Date.now() - 1000 } }));
    if (q.get('still')) document.head.append(Object.assign(document.createElement('style'), { textContent: '*,*::before,*::after{animation-duration:0s!important;animation-delay:0s!important;transition:none!important}' }));
    if (q.get('layout')) try { localStorage.setItem('ow.settings', JSON.stringify({ ...JSON.parse(localStorage.getItem('ow.settings') || '{"onboarded":true,"v":7}'), layout: q.get('layout'), ...(q.get('bg') ? { background: q.get('bg') } : {}) })); } catch { }
    if (q.get('at')) setTimeout(() => { for (let k = 0; k < +q.get('at'); k++) odinInput('right'); }, 300);
    // ?open=profile|ach|details|reward|settings: open a screen straight away (for screenshots)
    if (q.get('open')) setTimeout(() => { const w = q.get('open'), g = () => S.byId.get('g1');
      if (w === 'profile') Profile.open(); else if (w === 'signin') SignIn.open(); else if (w === 'hub') Nav.show('achievements'); else if (w === 'update') Update.open(); else if (w === 'welcome') Update.welcome('1.2.0', '1.2.1'); else if (w === 'ach') Achievements.open(g()); else if (w === 'details') Details.open(g());
      else if (w === 'reward') Reward.show(g(), { title: 'Jak', n: 8, max: 12, award: null }, [{ title: 'Precursor Door', points: 25, badge: 'data:image/svg+xml;utf8,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"><rect width="64" height="64" rx="8" fill="#b4542f"/></svg>') }]);
      else if (w === 'settings') { Settings.open(); for (let k = 0; k < +(q.get('sec') || 0); k++) odinInput('down'); }
      for (let k = 0; k < +(q.get('down') || 0); k++) odinInput('down');
      (q.get('press') || '').split(',').filter(Boolean).forEach((b, k) => setTimeout(() => odinInput(b), 300 * (k + 1))); }, 500);
    const icon = (l, hu) => 'data:image/svg+xml;utf8,' + encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" width="144" height="144"><rect rx="34" width="144" height="144" fill="hsl(${hu},65%,48%)"/><text x="72" y="96" font-size="70" font-family="sans-serif" font-weight="700" fill="white" text-anchor="middle">${l[0]}</text></svg>`);
    if (q.get('tidy')) {   // a second copy of a game and a port with its disc: setup's "Keep it tidy" step
      items.push({ ...items.find(i => /Namco/.test(i.title)), id: 'namco-eu', file: 'namco museum (europe).iso', media: {}, stats: {} });
      items.push({ id: 'org.projectcane.cane', kind: 'app', platform: 'ports', title: 'Cane', media: {}, meta: {}, stats: {} });
    }
    items.push({ id: 'io.nfsmw', kind: 'app', platform: 'ports', title: 'NFSMW', icon: icon('N', 20), media: art('nfsmw'), meta: { year: '2005', genre: 'Racing' }, stats: { last: Date.now() - 36e5 * 2, seconds: 3000 } });
    items.push({ id: 'dev.foxhollow.pocket', kind: 'app', platform: 'ports', title: 'pocket-hollow', icon: icon('P', 30), media: {}, meta: {}, stats: {} });
    items.push({ id: 'com.minecraft', kind: 'app', platform: 'android', title: 'Minecraft', icon: icon('M', 110), media: {}, meta: {}, stats: {} });
    items.push({ id: 'com.files', kind: 'app', platform: 'apps', title: 'Files', icon: icon('F', 210), media: {}, meta: {}, stats: {} });
    const ls = k => { try { return localStorage.getItem(k); } catch { return null; } };
    const sv = (k, v) => { try { localStorage.setItem(k, v); } catch { } return true; };
    return {
      getLibrary: () => JSON.stringify({ platforms: plats, items }),
      getEmulators: () => JSON.stringify([{ id: 'armsx2', name: 'ARMSX2', installed: true, packages: ['x'] }, { id: 'nethersx2', name: 'NetherSX2', installed: false, packages: ['x'] },
        { id: 'dolphin', name: 'Dolphin', installed: false, packages: ['x'] }, { id: 'retroarch', name: 'RetroArch', installed: true, packages: ['x'] }]),
      getSettings: () => ls('ow.settings') || JSON.stringify({ onboarded: true, v: 7, romFolders: ['/storage/emulated/0/Games'], ...(q.get('lastuser') ? { raUser: 'JAYHUD7' } : {}) }),
      saveSettings: s => sv('ow.settings', s),
      getDeviceStatus: () => JSON.stringify({ battery: 87, charging: false, epoch: Date.now() }),
      getInfo: () => JSON.stringify({ version: 'dev', allFilesAccess: true, isDefaultHome: false, debug: true }),
      getSecretStatus: () => '{}', launch: () => '', setFlag: () => {}, setOverride: () => {}, scrape: () => {}, haptic: () => {}, clearHistory: () => {},
      listSounds: () => JSON.stringify({ tactile: ['move.wav'], soft: ['move.wav'], retro: ['move.wav'], ...(new URLSearchParams(location.search).get('mysounds') ? { 'My sounds': ['select.wav', 'move.wav'] } : {}) }),
      listDir: () => JSON.stringify({ path: '/storage/emulated/0', dirs: [{ name: 'Games', path: '/storage/emulated/0/Games' }] }),
      // RetroAchievements (?ra=0: signed out)
      ...(() => {
        const on = () => q.get('ra') !== '0' && ls('ow.raMock') !== 'out';
        const badge = k => `data:image/svg+xml;utf8,${encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"><rect width="64" height="64" rx="8" fill="hsl(${k * 47 % 360},60%,42%)"/><path d="M22 18h20v12a10 10 0 0 1-20 0z" fill="#fff" opacity=".85"/><rect x="28" y="40" width="8" height="8" fill="#fff" opacity=".85"/></svg>`)}`;
        const NAMES = ['First Steps', 'Power Cell Collector', 'Precursor Door', 'Fisherman', 'Snowy Mountain', 'Boggy Billy', 'Lurker Ship', 'Blue Sage', 'Red Sage', 'Gol and Maia', 'No Death Run', 'Orb Hunter'];
        const ach = g => NAMES.map((t, k) => ({ id: k + 1, title: t, desc: `Do the ${t.toLowerCase()} thing in a single sitting without help.`, points: [5, 10, 10, 25, 5, 10, 25, 50, 10, 25, 50, 10][k], badge: badge(k + g),
          earned: k < (g === 1 ? 7 : 12) ? `2026-12-0${(k % 5) + 1} 18:${10 + k}:00` : null, hc: k % 2 === 0, rarity: 60 - k * 4.7 }));
        const st = () => ({ signedIn: on(), user: on() ? 'jaydusk' : null, matches: { g1: 1, g3: 2, g6: 3 }, sets: { 1: { max: 12, points: 235 }, 2: { max: 12, points: 235 }, 3: { max: 40, points: 600 } },
          progress: on() ? { 1: { n: 7, hc: 4, max: 12, award: 'beaten-softcore' }, 2: { n: 12, hc: 12, max: 12, award: 'mastered' }, 9: { n: 1, max: 206, title: 'Maximo: Ghosts to Glory', console: 'PlayStation 2', icon: badge(77) } } : {} });
        return {
          getRAState: () => JSON.stringify(st()),
          getRetroAchievements: () => on() ? JSON.stringify({ user: 'jaydusk', points: q.get('soft') ? 0 : 4210, softcore: 20, motto: 'LET’S GET IT', presence: 'Playing Midway Arcade Treasures', rank: 18342, since: '2019-04-02 10:00:00', avatar: badge(200),
            badges: [6, 5, 4, 3].map(k => ({ title: NAMES[k], desc: 'Mock', game: 'Jak and Daxter', gameId: 1, points: 10, date: `2026-12-0${k} 18:00:00`, badge: badge(k + 1) })) }) : null,
          getRAGame: (id, g) => { setTimeout(() => window.odinOnRAGame(id, { id: g, title: 'Mock', n: g === 1 ? 7 : 12, hc: 4, max: 12, award: g === 2 ? 'mastered' : null, achievements: ach(g) }), 400); return null; },
          raSignIn: (id, u, k) => setTimeout(() => { if (k === 'bad') return window.odinOnRASignIn(id, { ok: false, error: 'That username and key don’t match. Copy the Web API key from your RetroAchievements settings.' }); sv('ow.raMock', 'in'); window.odinOnRASignIn(id, { ok: true, user: u, points: 4210, avatar: badge(200) }); }, 900),
          clipboardKey: () => '',
          raSignOut: () => sv('ow.raMock', 'out'), raRematch: () => {}, openUrl: u => console.log('openUrl', u),
          checkUpdate: () => setTimeout(() => window.odinOnUpdate({ state: 'info', current: '1.1.0', latest: q.get('upd') === '0' ? '1.1.0' : '1.2.0', newer: q.get('upd') !== '0', published: '2026-12-08T12:00:00Z', url: 'x',
            notes: '# Alcove 1.2.0\n\nHey! A small one.\n\n## What\'s new\n\n- **Updates inside Alcove:** no more trips to GitHub.\n- **Faster start:** home appears sooner.\n\n## Good to know\n\n- Android asks you to confirm each update.', apk: { name: 'Alcove-1.2.0.apk', size: 7454797, url: 'x', sha256: '' } }), 300),
          prepareUpdate: () => {}, installNow: () => {},
          installUpdate: () => { let d = 0; const t = setInterval(() => { d += 900000; window.odinOnUpdate({ state: 'downloading', done: Math.min(d, 7454797), total: 7454797 }); if (d >= 7454797) { clearInterval(t); setTimeout(() => window.odinOnUpdate({ state: 'verifying' }), 300); setTimeout(() => window.odinOnUpdate({ state: q.get('approve') ? 'approve' : 'armed', version: '1.2.0' }), 1100); } }, 200); },
          getPlayStats: () => JSON.stringify({ days: Array.from({ length: 182 }, (_, k) => (Math.sin(k * 1.7) > .35 ? Math.round(Math.abs(Math.sin(k)) * 9000) : 0)), sessions: 64, longest: 11400, total: 54300 }),
        };
      })(),
    };
  }

  boot();
})();
