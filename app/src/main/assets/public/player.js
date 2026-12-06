/* Mini DJ — the player (the page). A Spotify-like window over the DJ engine (lib/dj.cjs): it only shows what the server says and
   sends taps, one request per tap.

     import { createDjPlayer } from './player.js';
     const djp = createDjPlayer({ standalone, changed, onClose })    djp.open() · djp.close() · djp.isOpen()
       standalone  true: it fills the page, never closes, and has its own volume (it tells the server how loud, and that someone listens)
                   false: a centred modal over another page (✕, Esc or a click outside close it); the host page sends /api/dj/listen
       changed()   after an order, so a host page can read the state again
       onClose()   when the modal closes

   On the left what plays: its cover big (YouTube's thumbnail, its letterbox cropped to a square) or its live video, song and artist,
   📻 radio, 👎, ♥, where the song is, ⏮ ⏯ ⏭, the volume, where it comes from (a playlist, the vibe) and «Buscar una canción». On the
   right the tabs: «Para ti» (recommendations from what you play, infinite scroll), «Buscar» (any song on YouTube), «Cola» (what comes
   next: reorder, remove, play now), «Historial», «Mis canciones» (the liked songs) and «Playlists» (make, rename, delete, add and take
   songs out, play in order or shuffled). Song titles are put on the page as TEXT. Esc closes what is on top first; «/» or Ctrl+F
   goes to the search box. */
import { h } from './kit.js';
import { tx, LANG, LOCALE } from './i18n.js';

const P = {
  heart: 'M12 20.3s-7.6-4.6-7.6-10.4A4.3 4.3 0 0 1 12 7.4a4.3 4.3 0 0 1 7.6 2.5c0 5.8-7.6 10.4-7.6 10.4z',
  play: 'M8 5.2v13.6a.8.8 0 0 0 1.2.7l10.6-6.8a.8.8 0 0 0 0-1.4L9.2 4.5A.8.8 0 0 0 8 5.2z', pause: 'M7 5h3.4v14H7zM13.6 5H17v14h-3.4z',
  next: 'M5.5 5.6v12.8a.7.7 0 0 0 1.1.6l9-6.4a.7.7 0 0 0 0-1.2l-9-6.4a.7.7 0 0 0-1.1.6zM17 5h2.4v14H17z', prev: 'M18.5 5.6v12.8a.7.7 0 0 1-1.1.6l-9-6.4a.7.7 0 0 1 0-1.2l9-6.4a.7.7 0 0 1 1.1.6zM4.6 5H7v14H4.6z',
  shuffle: 'M3 7h3c4 0 6 10 10 10h5M3 17h3c1.6 0 2.8-1.6 3.8-3.5M13.5 8.6C14.4 7.6 15.2 7 16 7h5M18 4l3 3-3 3M18 14l3 3-3 3',
  clock: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3 2', plus: 'M12 5v14M5 12h14', minus: 'M5 12h14', queue: 'M4 6h12M4 12h12M4 18h7M17 15v6M14 18h6', back: 'M15 6l-6 6 6 6', x: 'M6 6l12 12M18 6L6 18', chat: 'M4 5h16v11H9l-5 4z',
  edit: 'M4 20h4L19.5 8.5a2.1 2.1 0 0 0-4-4L4 16v4zM13.5 6.5l4 4', trash: 'M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13', music: 'M9 18V5l11-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM20 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z',
  down1: 'M10 15v4a3 3 0 0 0 3 3l4-9V2H5.7a2 2 0 0 0-2 1.7l-1.4 9A2 2 0 0 0 4.3 15zM17 2h2.7A2.3 2.3 0 0 1 22 4.3v6.4a2.3 2.3 0 0 1-2.3 2.3H17', spark: 'M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z', refresh: 'M20 11a8 8 0 1 0-2.3 5.7M20 4v7h-7',
  up: 'M12 19V5M6 11l6-6 6 6', down: 'M12 5v14M6 13l6 6 6-6', top: 'M5 4h14M12 20V9M7 14l5-5 5 5', grip: 'M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01',
  radio: 'M4.9 19.1a10 10 0 0 1 0-14.2M7.8 16.2a6 6 0 0 1 0-8.4M16.2 7.8a6 6 0 0 1 0 8.4M19.1 4.9a10 10 0 0 1 0 14.2M12 13.2a1.2 1.2 0 1 0 0-2.4 1.2 1.2 0 0 0 0 2.4z',
  vol2: 'M4 9h4l5-4v14l-5-4H4zM16.5 8.5a5 5 0 0 1 0 7M19.5 5.5a9 9 0 0 1 0 13', vol1: 'M4 9h4l5-4v14l-5-4H4zM16.5 8.5a5 5 0 0 1 0 7', mute: 'M4 9h4l5-4v14l-5-4H4zM17 9.5l5 5M22 9.5l-5 5',
  video: 'M3 6h12v12H3zM15 10l6-3.5v11L15 14', image: 'M4 4h16v16H4zM4 16l5-5 4 4 3-3 4 4M15.5 8.5h.01',
  headphones: 'M3 14v-2a9 9 0 0 1 18 0v2M3 14h3v6H4a1 1 0 0 1-1-1zM21 14h-3v6h2a1 1 0 0 0 1-1z', shield: 'M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6z',
  check: 'M5 12.5l4.5 4.5L19 7.5', search: 'M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM20 20l-4-4', yt: 'M3.5 8.2a3 3 0 0 1 2.1-2.1C7.5 5.6 12 5.6 12 5.6s4.5 0 6.4.5a3 3 0 0 1 2.1 2.1c.5 1.9.5 3.8.5 3.8s0 1.9-.5 3.8a3 3 0 0 1-2.1 2.1c-1.9.5-6.4.5-6.4.5s-4.5 0-6.4-.5a3 3 0 0 1-2.1-2.1C3 13.9 3 12 3 12s0-1.9.5-3.8zM10 9.2v5.6l4.8-2.8z',
};
/* the search: without accents or case, every word must be in the song, the artist or the title */
const fold = s => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
const matcher = q => { const w = fold(q).split(/\s+/).filter(Boolean); return w.length ? it => { const t = fold([it.song, it.artist, it.title, it.name].join(' ')); return w.every(x => t.includes(x)); } : () => true; };
const FILLED = new Set(['play', 'pause', 'next', 'prev']);
function ic(name, size = 18, fill = FILLED.has(name)) {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'); s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('width', size); s.setAttribute('height', size); s.setAttribute('aria-hidden', 'true');
  s.setAttribute('fill', fill ? 'currentColor' : 'none'); s.setAttribute('stroke', fill && name !== 'heart' ? 'none' : 'currentColor'); s.setAttribute('stroke-width', '2'); s.setAttribute('stroke-linecap', 'round'); s.setAttribute('stroke-linejoin', 'round');
  if (name === 'yt') s.setAttribute('fill-rule', 'evenodd');   // its play triangle is a hole in the badge
  const p = document.createElementNS('http://www.w3.org/2000/svg', 'path'); p.setAttribute('d', P[name]); s.appendChild(p); return s;
}
const mmss = s => { s = Math.max(0, Math.floor(Number(s) || 0)); return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0'); };
const hhmm = t => (t ? new Date(t).toLocaleTimeString(LOCALE, { hour: '2-digit', minute: '2-digit' }) : '');
const dayOf = t => { if (!t) return ''; const d = new Date(t), n = new Date(); if (d.toDateString() === n.toDateString()) return tx('Hoy'); const y = new Date(n); y.setDate(n.getDate() - 1); if (d.toDateString() === y.toDateString()) return tx('Ayer');
  return d.toLocaleDateString(LOCALE, { day: 'numeric', month: 'short' }); };
const songs = n => n === 1 ? tx('1 canción') : n + tx(' canciones');
/* a cover: YouTube's hqdefault (4:3, letterboxed) scaled so the picture fills the square; if it fails, mqdefault (16:9, no bars) */
function cv(id) {
  return h('img', { class: 'djp-cv', src: `https://i.ytimg.com/vi/${id}/hqdefault.jpg`, alt: '', loading: 'lazy', draggable: 'false',
    onerror: e => { const im = e.currentTarget; if (im.dataset.mq) { im.remove(); return; } im.dataset.mq = '1'; im.classList.add('mq'); im.src = `https://i.ytimg.com/vi/${id}/mqdefault.jpg`; } });
}

export function createDjPlayer({ changed, onClose, standalone = false, desktop = false } = {}) {   // onClose: whoever opened it puts back what was in front
  if (!document.querySelector('link[data-djp]')) document.head.appendChild(h('link', { rel: 'stylesheet', href: new URL('./player.css', import.meta.url).href, 'data-djp': '1' }));
  const get = async p => { const r = await fetch(p, { cache: 'no-store' }); if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); };
  const post = async (p, b) => { try { const r = await fetch(p, { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-DJ': '1' }, body: JSON.stringify(b) }); return await r.json(); } catch (e) { return { ok: false, error: tx('El reproductor no contestó (¿está abierto su servidor?).') }; } };

  let open = false, L = null, tab = 'foryou', pid = null, layer = null, timer = 0, tickT = 0, seq = 0, sig = '', pending = '', toastT = 0, qy = '', qyShown = '';
  const busy = new Set();
  /* one request per tap: the same key twice while the first is out does nothing */
  async function once(key, fn) { if (busy.has(key)) return; busy.add(key); try { return await fn(); } finally { busy.delete(key); } }

  /* ── the window ── */
  const root = h('div', { class: 'djp', role: 'dialog', 'aria-modal': 'true', 'aria-label': tx('Reproductor del DJ') });
  const win = h('div', { class: 'djp-win', tabindex: '-1' });
  const tst = h('div', { class: 'djp-toast', role: 'status', 'aria-live': 'polite' });
  const say = (text, bad) => { tst.textContent = tx(text); tst.className = 'djp-toast show' + (bad ? ' bad' : ''); clearTimeout(toastT); toastT = setTimeout(() => { tst.className = 'djp-toast'; }, 2600); };
  if (standalone) root.classList.add('standalone');
  if (desktop) root.classList.add('desktop');   // the desktop app: the player IS the window
  /* the page closes (a tab, the browser): the music stops now, not minutes later */
  if (standalone) addEventListener('pagehide', () => { try { navigator.sendBeacon('/api/dj/bye'); } catch (e) {} });
  root.addEventListener('mousedown', e => { if (e.target === root && !standalone) api.close(); });
  root.addEventListener('keydown', e => { if (!(e.ctrlKey || e.metaKey)) e.stopPropagation(); });   // the host page's keys never hear what is typed here

  /* ── now playing ── */
  const amb = h('div', { class: 'djp-amb' }), srcT = h('span'), src = h('div', { class: 'djp-src' }, ic('music', 14), srcT);
  /* nothing playing yet: the brand */
  const brand = () => h('div', { class: 'djp-brand' }, h('img', { src: new URL('./favicon.svg', import.meta.url).href, alt: '', width: '88', height: '88' }), h('b', null, 'Mini DJ'));
  const big = h('div', { class: 'djp-big empty' }, brand());
  const tT = h('b'), tA = h('span');
  const heart = h('button', { class: 'djp-heart', type: 'button', title: tx('Me gusta: a Mis canciones'), 'aria-label': tx('Me gusta'), onclick: () => { const N = L && L.now; if (N && N.id) like({ id: N.id, title: N.title }, !N.liked, heart); } }, ic('heart', 24));
  const radioB = h('button', { class: 'djp-heart djp-radio', type: 'button', title: tx('Iniciar radio: canciones parecidas a la que suena'), 'aria-label': tx('Iniciar radio'), onclick: () => { const N = L && L.now; if (N && N.id) startRadio({ id: N.id, title: N.title, song: N.song }); } }, ic('radio', 22));
  const t0 = h('span', null, '0:00'), barI = h('i'), t1 = h('span', null, '0:00');
  /* THE BAR IS A SLIDER: tap or drag it (mouse, finger) to go to that moment of the song; ← → move 5 s. While a finger is on it the
     bar follows the finger, not the clock; on release ONE request (POST /api/dj/seek { t }) and the bar stays there until the
     player says where the song is. */
  const knob = h('b'), bar = h('div', { class: 'djp-bar' }, barI), seekEl = h('div', { class: 'djp-seek', role: 'slider', tabindex: '0', 'aria-label': tx('Posición en la canción') }, bar, knob);
  let drag = null;   // { t, d } while a finger or the mouse is on the bar
  const durNow = () => { const N = L && L.now; return N ? Number((N.pos || {}).d) || Number(N.dur) || 0 : 0; };
  const tAt = (x, d) => { const r = bar.getBoundingClientRect(); return Math.max(0, Math.min(1, (x - r.left) / Math.max(1, r.width))) * d; };
  function paintSeek(t, d) { const f = d ? Math.min(1, t / d) : 0; barI.style.width = (100 * f).toFixed(2) + '%'; knob.style.left = (100 * f).toFixed(2) + '%'; t0.textContent = mmss(t); seekEl.setAttribute('aria-valuenow', String(Math.round(t))); seekEl.setAttribute('aria-valuetext', mmss(t)); }
  async function seekTo(t) { const N = L && L.now; if (!N || !N.id) return;
    const d = durNow(); t = Math.max(0, Math.min(d ? d - 1 : t, t));
    N.pos = { t, d, at: Date.now() }; paintSeek(t, d);   // there at once; the server's answer confirms it
    const r = await post('/api/dj/seek', { t }); if (!r.ok) { say(tx(r.error) || tx('No pude moverla.'), true); reload(); } }
  seekEl.addEventListener('pointerdown', e => { const d = durNow(); if (!d || e.button > 0) return; e.preventDefault();
    try { seekEl.setPointerCapture(e.pointerId); } catch (x) {} drag = { t: tAt(e.clientX, d), d }; seekEl.classList.add('drag'); paintSeek(drag.t, d); });
  seekEl.addEventListener('pointermove', e => { if (!drag) return; drag.t = tAt(e.clientX, drag.d); paintSeek(drag.t, drag.d); });
  const endDrag = go => { if (!drag) return; const t = drag.t; drag = null; seekEl.classList.remove('drag'); if (go) seekTo(t); else progress(); };
  seekEl.addEventListener('pointerup', () => endDrag(true));
  seekEl.addEventListener('pointercancel', () => endDrag(false));
  seekEl.addEventListener('keydown', e => { if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return; e.preventDefault(); e.stopPropagation();
    const N = L && L.now, p = (N && N.pos) || {}; let t = Number(p.t) || 0; if (N && N.playing && p.at) t += (Date.now() - p.at) / 1000; seekTo(t + (e.key === 'ArrowRight' ? 5 : -5)); });
  const prevB = h('button', { class: 'djp-ib', type: 'button', title: tx('La anterior (del historial)'), 'aria-label': tx('Anterior'), onclick: () => { const p = L && L.history && L.history[0]; if (p) play(p); } }, ic('prev', 22));
  const ppB = h('button', { class: 'djp-pp', type: 'button', onclick: () => toggle() });
  const nextB = h('button', { class: 'djp-ib', type: 'button', title: tx('La siguiente'), 'aria-label': tx('Siguiente'), onclick: () => skip() }, ic('next', 22));
  const why = h('div', { class: 'djp-why' });
  /* where «Háblale al DJ» was: the way to the song search — the «Buscar» tab, its box ready to type in */
  const findB = h('button', { class: 'djp-talk djp-findb', type: 'button', title: tx('Busca cualquier canción en YouTube ( / )'), onclick: () => { setTab('find'); qIn.focus(); qIn.select(); } }, ic('search', 15), tx('Buscar una canción'));
  /* «No me gusta»: it goes to the next one, and never comes back by itself */
  const hate = h('button', { class: 'djp-heart djp-hate', type: 'button', title: tx('No me gusta: pasa a otra y no vuelve a sonar sola'), 'aria-label': tx('No me gusta'),
    onclick: () => { const N = L && L.now; if (N && N.id) dislike({ id: N.id, title: N.title }, true); } }, ic('down1', 22));
  /* ── THE VOLUME (standalone): the server's player follows it. The page says it every few seconds (POST /api/dj/listen): that is also
     how the server knows someone is listening — with no page for a while, it pauses. ── */
  const VOLK = 'minidj.vol', MUTEK = 'minidj.muted';
  let vol = (() => { const v = Number(localStorage.getItem(VOLK)); return Number.isFinite(v) && localStorage.getItem(VOLK) !== null ? Math.max(0, Math.min(100, v)) : 70; })(), muted = localStorage.getItem(MUTEK) === '1', listenT = 0;
  const volIn = h('input', { class: 'djp-volr', type: 'range', min: '0', max: '100', step: '1', 'aria-label': 'Volumen', title: 'Volumen' });
  const muteB = h('button', { class: 'djp-ib djp-mute', type: 'button', onclick: () => { muted = !muted; try { localStorage.setItem(MUTEK, muted ? '1' : '0'); } catch (e) {} paintVol(); listen(); } });
  function paintVol() { volIn.value = String(vol); volIn.style.setProperty('--v', (muted ? 0 : vol) + '%'); muteB.replaceChildren(ic(muted || !vol ? 'mute' : vol < 45 ? 'vol1' : 'vol2', 19));
    muteB.title = muted ? tx('Activar el sonido') : tx('Silenciar'); muteB.setAttribute('aria-label', muteB.title); volIn.classList.toggle('off', muted); }
  volIn.addEventListener('input', () => { vol = Number(volIn.value) || 0; if (muted && vol) { muted = false; try { localStorage.setItem(MUTEK, '0'); } catch (e) {} } try { localStorage.setItem(VOLK, String(vol)); } catch (e) {} paintVol(); listen(); });
  const listen = () => { if (!standalone) return; fetch('/api/dj/listen', { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-DJ': '1' }, body: JSON.stringify({ vol: muted ? 0 : vol }) }).catch(() => {}); };
  const volRow = standalone ? h('div', { class: 'djp-vol' }, muteB, volIn) : null;
  paintVol();

  /* ── THE LIVE VIDEO: the cover becomes the song's video (the server's browser tab, streamed as JPEG frames while this asks for them;
     X-Crop says where the video sits in the tab). Off by default: the frames cost the PC a little. ── */
  const VIDK = 'minidj.video';
  let vidOn = localStorage.getItem(VIDK) === '1', vidT = 0, vidBusy = false;
  const vcan = h('canvas', { class: 'djp-vid', 'aria-hidden': 'true' });
  const vidB = h('button', { class: 'djp-vbtn', type: 'button', onclick: e => { e.stopPropagation(); vidOn = !vidOn; try { localStorage.setItem(VIDK, vidOn ? '1' : '0'); } catch (x) {} paintBig(true); if (vidOn) frameLoop(); } });
  async function frameLoop() {
    clearTimeout(vidT); if (!vidOn || !open || vidBusy) return; vidBusy = true;
    try { const r = await fetch('/api/dj/frame', { cache: 'no-store' });
      if (r.status === 200) { const c = String(r.headers.get('X-Crop') || '0,0,1,1').split(',').map(Number), bmp = await createImageBitmap(await r.blob());
        const sx = c[0] * bmp.width, sy = c[1] * bmp.height, sw = Math.max(1, c[2] * bmp.width), sh = Math.max(1, c[3] * bmp.height);
        if (vcan.width !== Math.round(sw) || vcan.height !== Math.round(sh)) { vcan.width = Math.round(sw); vcan.height = Math.round(sh); }
        vcan.getContext('2d').drawImage(bmp, sx, sy, sw, sh, 0, 0, vcan.width, vcan.height); bmp.close(); vcan.classList.add('ready'); } } catch (e) {}
    vidBusy = false; vidT = setTimeout(frameLoop, 110);
  }

  /* SOLO AUDIO (dj.cjs setAudio): no video decoded or streamed to this page; the cover stays */
  const audioB = h('button', { class: 'djp-talk djp-audiob', type: 'button', onclick: () => toggleAudio() }, ic('headphones', 15), tx('Solo audio'));
  /* what Brave's ad blocker did (dj.cjs → lib/shields.cjs) */
  const shieldEl = h('div', { class: 'djp-shield' });
  const now = h('section', { class: 'djp-now' }, amb, src, big,
    h('div', { class: 'djp-meta' }, h('div', { class: 't' }, tT, tA), radioB, hate, heart),
    h('div', { class: 'djp-prog' }, t0, seekEl, t1),
    h('div', { class: 'djp-ctl' }, prevB, ppB, nextB), volRow, why, h('div', { class: 'djp-pills' }, findB, audioB), shieldEl);

  /* ── the library ── */
  const tabsEl = h('div', { class: 'djp-tabs', role: 'tablist' }), scroll = h('div', { class: 'djp-scroll' });
  /* THE SEARCH: one box over the active
     tab, filtering as he types by song, artist and title, without accents or case. It lives outside the list, so a refresh (every 2 s)
     repaints the songs and never the box: the focus and the caret stay. ✕ clears it, Esc clears it before closing the window; with
     nothing in his library that matches, one row offers to look for it on YouTube (the DJ's own search: songs only, never a mix). */
  const qIn = h('input', { class: 'djp-q', type: 'search', placeholder: tx('Buscar en el historial'), 'aria-label': tx('Buscar'), autocomplete: 'off', spellcheck: 'false', maxlength: '80' });
  const qX = h('button', { class: 'djp-qx', type: 'button', title: tx('Borrar la búsqueda'), 'aria-label': tx('Borrar la búsqueda'), hidden: true, onclick: () => { setQuery(''); qIn.focus(); } }, ic('x', 14));
  const qBox = h('label', { class: 'djp-search' }, ic('search', 16), qIn, qX);
  function setQuery(v) { if (qIn.value !== v) qIn.value = v; qy = v; qX.hidden = !v; if (tab === 'find') findSoon(); paintLib(true); }
  qIn.addEventListener('input', () => setQuery(qIn.value));
  /* Enter: in «Buscar», search now (or, with its results already there, play the first); elsewhere, play the first song listed */
  qIn.addEventListener('keydown', e => { if (e.key !== 'Enter') return; e.preventDefault();
    if (tab === 'find' && (F.q !== qy.trim() || !F.raw)) { findSoon(true); return; }
    const f = scroll.querySelector('.djp-row'); if (f) f.click(); });

  /* ── THE SONG SEARCH, the «Buscar» tab (dj.cjs find): what was written is searched as it is after a short pause, no AI. An answer for an older text is never painted. Rows like every song of the
     player: cover, song, artist, length; a tap plays it now, ♥ keeps it, ⊕ puts it after the song that plays. ── */
  const F = { q: '', raw: null, loading: false, err: '' };
  let rawT = 0;
  const RECENT = 'minidj.finds', recent = () => { try { return JSON.parse(localStorage.getItem(RECENT) || '[]').filter(x => typeof x === 'string').slice(0, 6); } catch (e) { return []; } };
  const remember = q => { q = String(q || '').trim(); if (q.length < 2) return; try { localStorage.setItem(RECENT, JSON.stringify([q, ...recent().filter(x => x.toLowerCase() !== q.toLowerCase())].slice(0, 6))); } catch (e) {} };
  function findSoon(now) {
    clearTimeout(rawT); const q = qy.trim();
    if (q.length < 2) { Object.assign(F, { q: '', raw: null, loading: false, err: '' }); return; }
    if (q !== F.q) Object.assign(F, { q, raw: null, err: '', loading: true });
    rawT = setTimeout(() => findRun(q), now ? 0 : 450);
  }
  async function findRun(q) {
    const r = await post('/api/dj/find', { q });
    if (!open || q !== qy.trim()) return;                     // he typed on: this answer is for an older text
    F.loading = false; if (r.ok) F.raw = r.items || []; else F.err = tx(r.error) || tx('YouTube no contestó.');
    if (tab === 'find') paintLib(true);
  }
  async function enqueue(it) {
    await once('queue:' + it.id, async () => { const r = await post('/api/dj/queue', { id: it.id, title: it.title, author: it.author || it.artist || '' });
      if (r.ok) { remember(F.q); say(tx('En la cola: ') + (it.song || it.title)); } else say(tx(r.error) || tx('No pude ponerla en la cola.'), true); reload(); });
  }
  const lib = h('section', { class: 'djp-lib' }, tabsEl, qBox, scroll);
  win.append(...(standalone ? [] : [h('button', { class: 'djp-x', type: 'button', title: tx('Cerrar (Esc)'), 'aria-label': tx('Cerrar'), onclick: () => api.close() }, ic('x', 18))]), now, lib, tst);
  root.appendChild(win); document.body.appendChild(root);

  async function load() {
    const my = ++seq; let j; try { j = await get('/api/dj/library'); } catch (e) { return; }
    if (!open || my !== seq) return;          // an older answer never paints over a newer one
    L = j; paintNow(); paintLib();
  }
  const reload = () => { load(); if (changed) changed(); };

  let shownId = null;
  /* the big square: the cover, or (live video on) the song's video in 16:9; the toggle sits on it */
  function paintBig(force) {
    const N = (L && L.now) || {};
    const key = N.id + (N.audio ? ':a' : ''); if (!force && key === shownId) return; shownId = key;
    const showVid = vidOn && !N.audio; vidB.hidden = !!N.audio;
    vidB.replaceChildren(ic(vidOn ? 'image' : 'video', 15), vidOn ? tx('Carátula') : tx('Vídeo')); vidB.title = vidOn ? tx('Ver la carátula') : tx('Ver el vídeo de la canción en vivo');
    if (N.id) { big.className = 'djp-big' + (showVid ? ' video' : ''); big.replaceChildren(...(showVid ? [vcan] : [cv(N.id)]), vidB); amb.style.backgroundImage = `url("https://i.ytimg.com/vi/${N.id}/hqdefault.jpg")`; }
    else { big.className = 'djp-big empty'; big.replaceChildren(brand()); amb.style.backgroundImage = ''; }
  }
  function paintNow() {
    const N = (L && L.now) || {};
    paintBig();
    tT.textContent = N.song || N.title || tx('Nada sonando todavía'); tA.textContent = N.artist || N.author || (N.id ? '' : tx('Busca una canción y dale play'));
    heart.classList.toggle('on', !!N.liked); heart.hidden = !N.id; heart.title = N.liked ? tx('Quitar de Mis canciones') : tx('Me gusta: a Mis canciones');
    heart.firstChild.setAttribute('fill', N.liked ? 'currentColor' : 'none'); radioB.hidden = !N.id; hate.hidden = !N.id;
    srcT.textContent = pending ? tx('Cambiando de canción…') : N.list && N.list.radio ? tx(`📻 ${N.list.name} · sigue sola`) : N.list ? tx(`Tu playlist · ${N.list.name} · ${Math.min(N.list.i, N.list.n)}/${N.list.n}${N.list.shuffle ? ' · aleatorio' : ''}`)
      : N.on === false ? tx('En pausa') : N.playing ? tx('Sonando') : tx('Esperando…');
    const on = N.on !== false; ppB.replaceChildren(ic(on ? 'pause' : 'play', 26)); ppB.title = on ? tx('Pausar') : tx('Reproducir'); ppB.setAttribute('aria-label', on ? tx('Pausar') : tx('Reproducir'));
    prevB.disabled = !(L && L.history && L.history.length); nextB.disabled = !!pending;
    audioB.classList.toggle('on', !!N.audio); audioB.title = N.audio ? tx('Solo audio activado: toca para volver al vídeo') : tx('Solo audio: no se decodifica vídeo (gasta menos)'); audioB.setAttribute('aria-pressed', String(!!N.audio));
    const sh = N.shields || {}; shieldEl.hidden = !sh.on;
    if (sh.on) { const n = (sh.blocked || 0) + (sh.redirected || 0) + (N.ads_seen || 0);
      shieldEl.replaceChildren(ic('shield', 12), h('span', { text: tx('Escudos de Brave') + (n ? ' · ' + n + (n === 1 ? tx(' bloqueo') : tx(' bloqueos')) : tx(' · activos')) }));
      shieldEl.title = LANG === 'es'
        ? `Bloqueador de anuncios de Brave (${sh.source === 'brave-local' ? 'de tu Brave instalado' : 'listas públicas de Brave'}): ${sh.scriptlets} scriptlets en YouTube, ${sh.rules} reglas de red. Peticiones bloqueadas: ${sh.blocked || 0} · respuestas neutras: ${sh.redirected || 0} · anuncios que aun así aparecieron (silenciados y saltados): ${N.ads_seen || 0}.`
        : `Brave's ad blocker (${sh.source === 'brave-local' ? 'from your installed Brave' : "Brave's public lists"}): ${sh.scriptlets} scriptlets on YouTube, ${sh.rules} network rules. Requests blocked: ${sh.blocked || 0} · neutral answers: ${sh.redirected || 0} · ads that still showed up (muted and skipped): ${N.ads_seen || 0}.`; }
    why.textContent = N.note ? '⚠ ' + tx(N.note) : N.queue && N.queue.length ? tx('⏭ Después: ') + N.queue[0] + (N.queue.length > 1 ? ` (+${N.queue.length - 1})` : '') : N.why ? '♪ ' + tx(N.why) : ''; why.title = why.textContent;
    const hasNext = !!(L && ((L.queue || []).length || (L.list || []).length)); why.classList.toggle('go', hasNext); why.onclick = hasNext ? () => setTab('queue') : null;   // «Después: …» opens the queue
    progress();
  }
  /* where the song is: what the DJ read last (every 2 s), moved on by the clock while it plays */
  function progress() {
    if (drag) return;   // a finger is on the bar: it shows where the finger is
    const N = L && L.now; if (!N || !N.id) { barI.style.width = '0'; knob.style.left = '0'; t0.textContent = t1.textContent = '0:00'; seekEl.classList.add('off'); return; }
    const p = N.pos || {}, d = Number(p.d) || Number(N.dur) || 0;
    let t = Number(p.t) || 0; if (N.playing && p.at) t += Math.min(8, (Date.now() - p.at) / 1000);
    if (d) t = Math.min(t, d);
    seekEl.classList.toggle('off', !d); seekEl.setAttribute('aria-valuemax', String(Math.round(d))); paintSeek(t, d); t1.textContent = d ? mmss(d) : '–:––';
  }

  /* ── the orders ── */
  async function toggleAudio() { const on = !(L && L.now && L.now.audio);
    await once('audio', async () => { const r = await post('/api/dj/mode', { audio: on }); if (!r.ok) say(tx(r.error) || tx('No salió.'), true);
      else say(on ? tx('Solo audio: sin vídeo, menos consumo') : tx('Vídeo activado')); reload(); }); }
  async function toggle() { const on = !(L && L.now && L.now.on === false);
    await once('pp', async () => { const r = await post('/api/dj', { cmd: on ? 'stop' : 'start' }); if (!r.ok) say(tx(r.error) || tx('No salió.'), true); reload(); }); }
  async function skip() { if (pending) return; pending = 'next'; paintNow();
    await once('next', async () => { const r = await post('/api/dj', { cmd: 'next' }); pending = ''; if (!r.ok) say(tx(r.error) || tx('No pude cambiarla.'), true); reload(); }); pending = ''; }
  async function play(item) { if (pending) return; pending = item.id; paintNow(); paintLib(true);
    await once('play', async () => { const r = await post('/api/dj/play', { id: item.id, title: item.title }); pending = '';
      if (!r.ok) say(tx(r.error) || tx('No pude ponerla.'), true); else if (tab === 'find') remember(F.q); reload(); }); pending = ''; }
  async function playList(p, shuffle, from) { if (pending) return; pending = from || 'list'; paintNow(); paintLib(true);
    await once('play', async () => { const r = await post('/api/dj/play', p === 'mine' ? { mine: true, shuffle, from } : { pid: p, shuffle, from }); pending = '';
      if (!r.ok) say(tx(r.error) || tx('No pude ponerla.'), true); else say(shuffle ? tx('En aleatorio ♪') : tx('Sonando ♪')); reload(); }); pending = ''; }
  /* RADIO from a song (dj.cjs radio): building it reads YouTube a few times, so it says so first; then it plays and the queue shows it */
  async function startRadio(it) { if (pending) return; pending = it.id; paintNow(); paintLib(true); say(tx('Armando la radio de «') + (it.song || it.title) + tx('»…'));
    await once('radio', async () => { const r = await post('/api/dj/radio', { id: it.id, title: it.title }); pending = '';
      if (!r.ok) say(tx(r.error) || tx('No pude armar la radio.'), true); else say('📻 ' + (r.radio || tx('Radio')) + ' · ' + r.n + tx(' canciones, y sigue sola')); reload(); }); pending = ''; }
  /* a ♥: shown at once everywhere, then the DJ's answer */
  async function like(item, on, btnEl) {
    const mark = x => { if (x && x.id === item.id) x.liked = on; };
    if (L) { mark(L.now); (L.history || []).forEach(mark); (L.likes || []).forEach(mark); (L.playlists || []).forEach(p => p.songs.forEach(mark));
      (F.raw || []).forEach(mark); ((R && R.items) || []).forEach(mark);
      /* «Mis canciones» is where every row reads its ♥ (likedNow): it changes here at once, the DJ's answer confirms it */
      if (on && !L.likes.some(x => x.id === item.id)) L.likes = [{ ...item, liked: true, liked_at: Date.now() }, ...L.likes];
      if (!on) L.likes = L.likes.filter(x => x.id !== item.id);
      paintNow(); paintLib(true); }
    if (btnEl && on) { btnEl.classList.remove('pop'); void btnEl.offsetWidth; btnEl.classList.add('pop'); }
    await once('like:' + item.id, async () => { const r = await post('/api/dj/like', { id: item.id, on, title: item.title });
      if (!r.ok) say(tx(r.error) || tx('No salió.'), true); else say(on ? tx('Añadida a Mis canciones') : tx('Quitada de Mis canciones')); reload(); });
  }

  async function dislike(item, on) {
    if (on && L && L.now && L.now.id === item.id) { pending = 'next'; paintNow(); }
    await once('dis:' + item.id, async () => { const r = await post('/api/dj/dislike', { id: item.id, on, title: item.title }); pending = '';
      if (!r.ok) say(tx(r.error) || tx('No salió.'), true); else say(on ? (r.skipped ? tx('No volverá a sonar · pasé a otra') : tx('No volverá a sonar')) : tx('Ya puede volver a sonar'));
      if (R) R.items = R.items.filter(x => x.id !== item.id); reload(); });
    pending = '';
  }

  /* ── FOR YOU, the «Para ti» tab (dj.cjs /api/dj/feed): recommendations from what you play, no AI, as a list with infinite scroll.
     The same rows as the history: the cover, the song, its artist and why it is here («Porque escuchaste …»); a tap plays it, ⊕ queues
     it, 👎 takes it away for good. Reaching the bottom loads the next 20; ↻ Recargar starts a new feed from what he hears now. ── */
  let R = null, rLoading = false, rErr = '';
  async function loadRecs(fresh) {
    if (rLoading) return; if (!fresh && R && !R.more) return; rLoading = true; rErr = ''; if (tab === 'foryou') paintLib(true);
    const page = fresh || !R ? 0 : R.page + 1;
    let j = null; try { j = await get('/api/dj/feed?page=' + page + (fresh ? '&fresh=1' : '')); } catch (e) {}
    rLoading = false;
    if (j && j.ok) { const seen = new Set(page && R ? R.items.map(x => x.id) : []); R = { page, more: !!j.more, at: j.at, items: (page && R ? R.items : []).concat(j.items.filter(x => !seen.has(x.id))) }; if (fresh) scroll.scrollTop = 0; }
    else rErr = tx(j && j.error) || tx('YouTube no contestó.');
    if (tab === 'foryou') paintLib(true);
  }
  /* near the bottom of the list: the next page */
  scroll.addEventListener('scroll', () => { if (tab === 'foryou' && R && R.more && !rLoading && scroll.scrollTop + scroll.clientHeight > scroll.scrollHeight - 420) loadRecs(false); }, { passive: true });
  function forYou(out) {
    out.push(h('div', { class: 'djp-sec djp-secq' }, h('span', null, tx('Para ti · lo parecido a lo que escuchas')),
      h('button', { class: 'djp-mini', type: 'button', title: tx('Recargar: recomendaciones nuevas desde lo que escuchas ahora'), disabled: rLoading && !(R && R.items.length), onclick: () => loadRecs(true) }, ic('refresh', 13), rLoading && !(R && R.items.length) ? tx('Buscando…') : tx('Recargar'))));
    const skel = n => Array.from({ length: n }, (_, i) => h('div', { class: 'djp-row djp-sk', style: 'opacity:' + (1 - i * .13) }, h('span', { class: 'n' }), h('div', { class: 'c' }), h('div', { class: 'tt' }, h('i'), h('i')), h('span'), h('span'), h('span')));
    if (!R || (!R.items.length && rLoading)) { if (rLoading || !rErr) { out.push(...skel(7)); return; } }
    if (!R || !R.items.length) { out.push(empty(rErr ? tx('No pude traer recomendaciones') : tx('Aún no hay de dónde recomendar'), rErr || tx('Pon unas canciones (o dales ♥) y aquí salen las parecidas.'))); return; }
    out.push(...R.items.map((it, i) => row(it, i, { queue: true, dis: true, sub: x => [x.artist, tx(x.why)].filter(Boolean).join(' · '), meta: x => (x.dur ? mmss(x.dur) : '') })));
    if (rLoading) out.push(...skel(3));
    else if (rErr) out.push(h('div', { class: 'djp-qempty' }, rErr + ' ', h('button', { class: 'djp-mini', type: 'button', onclick: () => loadRecs(false) }, tx('Reintentar'))));
    else if (!R.more) out.push(h('div', { class: 'djp-qempty' }, tx('Eso es todo por ahora. '), h('button', { class: 'djp-mini', type: 'button', onclick: () => loadRecs(true) }, ic('refresh', 13), tx('Recargar'))));
  }

  /* ── a window over the window: always centred; Esc or a tap outside closes it ── */
  function showLayer(dlg) { closeLayer(); layer = h('div', { class: 'djp-layer', onmousedown: e => { if (e.target === layer) closeLayer(); } }, dlg); win.appendChild(layer);
    setTimeout(() => { const f = dlg.querySelector('input, button.pri, button'); if (f) f.focus(); }, 0); }
  function closeLayer() { if (layer) { layer.remove(); layer = null; win.focus({ preventScroll: true }); } }
  /* a name: create or rename */
  function nameDialog(title, value, okLabel, submit) {
    const inp = h('input', { class: 'djp-in', maxlength: '40', placeholder: tx('Nombre de la playlist'), value: value || '' }), err = h('div', { class: 'err' });
    const ok = h('button', { class: 'djp-btn pri', type: 'button', onclick: () => go() }, okLabel);
    async function go() { const n = inp.value.trim(); if (!n) { err.textContent = tx('Ponle un nombre.'); return; } ok.disabled = true; const r = await submit(n); ok.disabled = false; if (r && !r.ok) err.textContent = tx(r.error) || tx('No salió.'); }
    inp.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); go(); } });
    showLayer(h('div', { class: 'djp-dlg' }, h('h4', null, title), inp, err, h('div', { class: 'row' }, h('button', { class: 'djp-btn', type: 'button', onclick: closeLayer }, tx('Cancelar')), ok)));
  }
  const create = (then) => nameDialog(tx('Nueva playlist'), '', tx('Crear'), n => once('pl', async () => { const r = await post('/api/dj/playlist', { op: 'create', name: n });
    if (r.ok) { closeLayer(); if (then) await then(r.playlist); else { tab = 'lists'; pid = r.playlist.id; say(tx('Playlist creada')); } reload(); } return r; }));
  function addTo(item) {
    const lists = (L && L.playlists) || [];
    const put = p => once('add:' + p.id, async () => { const r = await post('/api/dj/playlist', { op: 'add', pid: p.id, id: item.id, title: item.title });
      if (r.ok) { closeLayer(); say(r.already ? tx(`Ya estaba en «${p.name}»`) : tx(`Añadida a «${p.name}»`)); reload(); } else say(tx(r.error) || tx('No salió.'), true); return r; });
    const ls = h('div', { class: 'ls' }, ...lists.map(p => { const inIt = p.songs.some(s => s.id === item.id);
      return h('button', { class: 'li' + (inIt ? ' in' : ''), type: 'button', onclick: () => { if (!inIt) put(p); } }, ic(inIt ? 'check' : 'music', 16), h('span', { text: p.name }), h('small', null, inIt ? tx('ya está') : songs(p.n))); }));
    showLayer(h('div', { class: 'djp-dlg' }, h('h4', null, tx('Añadir a una playlist')), h('p', { text: item.song || item.title }),
      lists.length ? ls : h('p', null, tx('Aún no tienes playlists: crea la primera.')),
      h('div', { class: 'row' }, h('button', { class: 'djp-btn', type: 'button', onclick: closeLayer }, tx('Cancelar')),
        h('button', { class: 'djp-btn pri', type: 'button', onclick: () => create(p => put(p)) }, ic('plus', 15), tx('Nueva playlist')))));
  }
  function delDialog(p) {
    const ok = h('button', { class: 'djp-btn pri', type: 'button', onclick: () => once('del:' + p.id, async () => { ok.disabled = true; const r = await post('/api/dj/playlist', { op: 'delete', pid: p.id }); ok.disabled = false;
      if (r.ok) { closeLayer(); pid = null; say(tx('Playlist borrada')); reload(); } else say(tx(r.error) || tx('No salió.'), true); }) }, tx('Borrar'));
    showLayer(h('div', { class: 'djp-dlg' }, h('h4', null, tx('¿Borrar la playlist?')), h('p', { text: tx(`«${p.name}» y su lista de canciones. Las canciones siguen en Mis canciones.`) }),
      h('div', { class: 'row' }, h('button', { class: 'djp-btn', type: 'button', onclick: closeLayer }, tx('Cancelar')), ok)));
  }

  /* ── the library's views ── */
  function setTab(t) { tab = t; pid = null; sig = ''; if (t === 'find' && qy.trim() !== F.q) findSoon(true); paintLib(); scroll.scrollTop = 0; }
  function paintTabs() {
    const n = { history: 0, mine: (L && L.likes || []).length, lists: (L && L.playlists || []).length, queue: L ? (L.queue || []).length + (L.list_left || 0) : 0 };
    const T = [['foryou', tx('Para ti')], ['find', tx('Buscar')], ['queue', tx('Cola')], ['history', tx('Historial')], ['mine', tx('Mis canciones')], ['lists', tx('Playlists')]];
    tabsEl.replaceChildren(...T.map(([id, name]) => h('button', { class: 'djp-tab' + (tab === id ? ' on' : ''), type: 'button', role: 'tab', 'aria-selected': String(tab === id), onclick: () => setTab(id) },
      id === 'find' ? ic('search', 14) : id === 'queue' ? ic('queue', 14) : id === 'foryou' ? ic('spark', 14) : null, name, n[id] ? h('small', null, String(n[id])) : null)));
  }
  const likedNow = it => (L && Array.isArray(L.likes) ? L.likes.some(x => x.id === it.id) : !!it.liked);
  /* one song: its number (or the bars if it plays), cover, song and artist, a meta, ♥, and + (or − in a playlist) */
  function row(it, i, o = {}) {
    const N = (L && L.now) || {}, cur = it.id === N.id && (tab !== 'history' || !!it.now), wait = pending && pending === it.id;   // in the history only its first row is «now»
    const lead = cur || wait ? h('span', { class: 'djp-eq' + (N.playing && !wait ? '' : ' still') }, h('i'), h('i'), h('i')) : h('span', null, String(i + 1));
    /* its ♥ from «Mis canciones», not from the row: a YouTube result or a recommendation never carries `liked` (2026-11-26: he liked
       «Orula» in the player and its row in Buscar stayed without its heart) */
    const liked = likedNow(it);
    const hb = h('button', { class: 'djp-rb' + (liked ? ' on' : ' hov'), type: 'button', title: liked ? tx('Quitar de Mis canciones') : tx('Me gusta'), 'aria-label': tx('Me gusta'),
      onclick: e => { e.stopPropagation(); like(it, !liked, hb); } }, ic('heart', 18, liked));
    const rb = o.radio && it.id ? h('button', { class: 'djp-rb hov', type: 'button', title: tx('Iniciar radio: una lista de canciones parecidas a esta'), 'aria-label': tx('Iniciar radio'), onclick: e => { e.stopPropagation(); startRadio(it); } }, ic('radio', 18)) : null;
    const xb = o.queue ? h('button', { class: 'djp-rb', type: 'button', title: tx('Añadir a la cola (suena después de esta)'), 'aria-label': tx('Añadir a la cola'), onclick: e => { e.stopPropagation(); enqueue(it); } }, ic('queue', 18))
      : o.remove ? h('button', { class: 'djp-rb hov', type: 'button', title: o.removeTitle || tx('Quitar de esta playlist'), 'aria-label': o.removeTitle || tx('Quitar de esta playlist'), onclick: e => { e.stopPropagation(); o.remove(it); } }, ic('minus', 18))
      : h('button', { class: 'djp-rb hov', type: 'button', title: tx('Añadir a una playlist'), 'aria-label': tx('Añadir a una playlist'), onclick: e => { e.stopPropagation(); addTo(it); } }, ic('plus', 18));
    return h('div', { class: 'djp-row' + (cur ? ' cur' : ''), role: 'button', tabindex: '0', title: tx('Ponerla'), onclick: () => (o.play ? o.play(it) : play(it)),
      onkeydown: e => { if (e.key === 'Enter') { e.preventDefault(); (o.play ? o.play(it) : play(it)); } } },
      h('span', { class: 'n' }, lead), h('div', { class: 'c' }, cv(it.id), h('span', { class: 'pl' }, ic('play', 18))),
      h('div', { class: 'tt' }, h('b', { text: it.song || it.title }), h('span', { text: o.sub ? o.sub(it) : tx(it.artist) || '' })),
      h('span', { class: 'm' }, o.meta ? o.meta(it) : '', o.dis ? h('button', { class: 'djp-rb hov djp-addq', type: 'button', title: tx('No me gusta (no vuelve a salir)'), 'aria-label': tx('No me gusta'), onclick: e => { e.stopPropagation(); dislike(it, true); } }, ic('down1', 17)) : null, o.addq && it.id ? h('button', { class: 'djp-rb hov djp-addq', type: 'button', title: tx('A la cola (suena después de lo que ya está en ella)'), 'aria-label': tx('Añadir a la cola'),
        onclick: e => { e.stopPropagation(); enqueue(it); } }, ic('queue', 17)) : null, rb), hb, xb);
  }

  /* ── THE QUEUE, in the order it will sound:
     his queue (drag a row, or ↑ ↓, to reorder it; ⤒ makes one the next; ✕ takes it out; a tap plays it now), then the rest of the
     playlist that plays (✕ skips one this time only; a tap plays from there), then where the songs after those come from.
     Every edit is one request (dj.cjs /api/dj/queue/edit) and the list follows the server's answer. ── */
  const qEdit = (key, body, okMsg) => once('qe:' + key, async () => { const r = await post('/api/dj/queue/edit', body);
    if (!r.ok) say(tx(r.error) || tx('No salió.'), true); else if (okMsg) say(okMsg); reload(); });
  let dragQ = null;
  function qrow(it, i, o) {
    const N = (L && L.now) || {}, wait = pending && pending === (it.qid || it.id);
    const btnI = (name, title, fn, cls = '') => h('button', { class: 'djp-rb ' + cls, type: 'button', title, 'aria-label': title, onclick: e => { e.stopPropagation(); fn(); } }, ic(name, 16));
    const acts = h('div', { class: 'djp-qacts' }, ...(o.kind === 'q' ? [
      i > 0 ? btnI('top', tx('Que suene la siguiente'), () => qEdit(it.qid, { op: 'top', qid: it.qid }, tx('Será la siguiente'))) : null,
      btnI('up', tx('Subir'), () => qEdit(it.qid, { op: 'move', qid: it.qid, to: i - 1 }), i > 0 ? '' : 'dis'),
      btnI('down', tx('Bajar'), () => qEdit(it.qid, { op: 'move', qid: it.qid, to: i + 1 }), i < o.n - 1 ? '' : 'dis'),
      btnI('x', tx('Quitar de la cola'), () => qEdit(it.qid, { op: 'remove', qid: it.qid }, tx('Quitada de la cola')))]
      : [btnI('x', tx('Saltarla esta vez (sigue en tu playlist)'), () => qEdit('l' + it.li, { op: 'list_skip', li: it.li }, tx('La saltará esta vez')))]));
    const playIt = () => { if (pending) return; pending = it.qid || it.id; paintLib(true);
      const body = o.kind === 'q' ? { op: 'play', qid: it.qid } : { op: 'list_play', li: it.li };
      once('qplay', async () => { const r = await post('/api/dj/queue/edit', body); pending = ''; if (!r.ok) say(tx(r.error) || tx('No pude ponerla.'), true); reload(); }); };
    const el = h('div', { class: 'djp-row djp-qrow' + (o.kind === 'q' ? ' drag' : ''), role: 'button', tabindex: '0', title: tx('Ponerla ya'), onclick: playIt,
      onkeydown: e => { if (e.key === 'Enter') { e.preventDefault(); playIt(); } } },
      h('span', { class: 'n' }, o.kind === 'q' ? h('span', { class: 'grip', title: tx('Arrastra para cambiarla de sitio') }, ic('grip', 16)) : null,
        wait ? h('span', { class: 'djp-eq still' }, h('i'), h('i'), h('i')) : h('span', { class: 'num' }, String(i + 1))),
      it.search ? h('div', { class: 'c yt' }, ic('search', 18)) : h('div', { class: 'c' }, cv(it.id), h('span', { class: 'pl' }, ic('play', 18))),
      h('div', { class: 'tt' }, h('b', { text: it.song || it.title }), h('span', { text: tx(it.artist) || '' })), acts);
    if (o.kind === 'q') {   /* drag to reorder */
      el.draggable = true;
      el.addEventListener('dragstart', e => { dragQ = { qid: it.qid, i }; el.classList.add('dragging'); e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', it.qid); });
      el.addEventListener('dragend', () => { dragQ = null; el.classList.remove('dragging'); scroll.querySelectorAll('.djp-qrow.over').forEach(x => x.classList.remove('over', 'above')); });
      el.addEventListener('dragover', e => { if (!dragQ || dragQ.qid === it.qid) return; e.preventDefault(); const r = el.getBoundingClientRect(); el.classList.add('over'); el.classList.toggle('above', e.clientY < r.top + r.height / 2); });
      el.addEventListener('dragleave', () => el.classList.remove('over', 'above'));
      el.addEventListener('drop', e => { if (!dragQ || dragQ.qid === it.qid) return; e.preventDefault(); const r = el.getBoundingClientRect(), above = e.clientY < r.top + r.height / 2;
        let to = above ? i : i + 1; if (dragQ.i < to) to--; const from = dragQ; el.classList.remove('over', 'above');
        if (to !== from.i) { const [x] = L.queue.splice(from.i, 1); L.queue.splice(to, 0, x); paintLib(true); qEdit(from.qid, { op: 'move', qid: from.qid, to }); } });
    }
    return el;
  }
  function queueView(out) {
    const N = L.now || {}, Q = L.queue || [], LS = L.list || [];
    if (N.id) out.push(h('div', { class: 'djp-sec' }, tx('Sonando ahora')), row({ id: N.id, title: N.title, song: N.song, artist: N.artist || N.author, liked: N.liked, now: true }, 0, { meta: () => tx('Ahora') }));
    out.push(h('div', { class: 'djp-sec djp-secq' }, h('span', null, tx(`En tu cola · ${Q.length}`)),
      Q.length > 1 ? h('button', { class: 'djp-mini', type: 'button', onclick: () => showLayer(h('div', { class: 'djp-dlg' }, h('h4', null, tx('¿Vaciar la cola?')), h('p', null, tx(`Se quitan las ${Q.length} canciones que esperan. La que suena sigue.`)),
        h('div', { class: 'row' }, h('button', { class: 'djp-btn', type: 'button', onclick: closeLayer }, tx('Cancelar')),
          h('button', { class: 'djp-btn pri', type: 'button', onclick: () => { closeLayer(); qEdit('clear', { op: 'clear' }, tx('Cola vacía')); } }, tx('Vaciar'))))) }, ic('trash', 13), tx('Vaciar')) : null));
    if (!Q.length) out.push(h('div', { class: 'djp-qempty' }, tx('Nada en tu cola. Añade canciones con '), ic('queue', 14), tx(' desde Buscar, el Historial, Mis canciones o una playlist.')));
    else out.push(...Q.map((it, i) => qrow(it, i, { kind: 'q', n: Q.length })));
    if (LS.length) out.push(h('div', { class: 'djp-sec djp-secq' }, h('span', null, tx(`Después, de tu playlist «${L.list_name}» · ${L.list_left}`)),
        h('button', { class: 'djp-mini', type: 'button', title: tx('Deja de seguir la playlist; vuelve a tu ambiente'), onclick: () => qEdit('lstop', { op: 'list_stop' }, tx('Ya no sigue la playlist')) }, ic('x', 13), tx('Dejar la playlist'))),
      ...LS.map((it, i) => qrow(it, i, { kind: 'l' })));
    if (L.after) out.push(h('div', { class: 'djp-after' }, ic('music', 15), h('span', { text: tx(L.after) })));
  }
  function mosaic(list, liked) {
    if (liked) return h('div', { class: 'djp-mosaic liked' }, ic('heart', 34, true));
    const ids = [...new Set(list.map(s => s.id))].slice(0, 4);
    if (!ids.length) return h('div', { class: 'djp-mosaic one', style: 'display:grid;place-items:center;color:#8a92a6' }, ic('music', 30));
    if (ids.length < 4) return h('div', { class: 'djp-mosaic one' }, h('div', null, cv(ids[0])));
    return h('div', { class: 'djp-mosaic' }, ...ids.map(id => h('div', null, cv(id))));
  }
  const empty = (title, text) => h('div', { class: 'djp-empty' }, h('b', { text: title }), text);
  function paintLib(force) {
    if (!L) { tabsEl.replaceChildren(); scroll.replaceChildren(empty('Cargando…', '')); return; }
    const N = L.now || {};
    const s = JSON.stringify([tab, pid, N.id, N.playing, pending, qy, L.history.map(x => x.id + x.liked), L.likes.map(x => x.id), L.playlists.map(p => [p.id, p.name, p.songs.map(x => x.id + x.liked)]),
      tab === 'find' ? [F.q, F.loading, (F.raw || []).map(x => x.id)] : tab === 'queue' ? [(L.queue || []).map(x => x.qid + x.liked), (L.list || []).map(x => x.li + x.id), L.after] : 0,
      (L.queue || []).length + (L.list_left || 0), tab === 'foryou' ? [R && R.at, rLoading, rErr, R && R.items.length, R && R.more] : 0, (L.dislikes || []).length]);
    if (!force && s === sig) return; sig = s;
    paintTabs();
    const cur = tab === 'lists' && pid ? L.playlists.find(x => x.id === pid) : null;
    qIn.placeholder = tab === 'find' ? tx('¿Qué quieres escuchar? Canción, artista o un trozo de la letra') : tab === 'history' ? tx('Buscar en el historial') : tab === 'mine' ? tx('Buscar en Mis canciones') : cur ? tx(`Buscar en «${cur.name}»`) : tx('Buscar playlists o canciones');
    qBox.classList.toggle('big', tab === 'find'); qBox.hidden = tab === 'queue' || tab === 'foryou';   // the queue and the feed: no filter over them
    if (tab === 'foryou' && !R && !rLoading && !rErr) setTimeout(() => loadRecs(false), 0);
    const keep = qy !== qyShown ? 0 : scroll.scrollTop, out = []; qyShown = qy;
    /* the search: each song keeps its number in the whole list; with nothing here, where else it is, or YouTube */
    const ok = matcher(qy), q = qy.trim(), pick = list => list.map((it, i) => [it, i]).filter(([it]) => ok(it));
    const listHas = p => ok({ name: p.name }) || p.songs.some(ok);
    function none() {
      const where = [['history', tx('Historial'), L.history.filter(ok).length], ['mine', tx('Mis canciones'), L.likes.filter(ok).length], ['lists', tx('Playlists'), L.playlists.filter(listHas).length]].filter(w => w[2] && w[0] !== tab);
      const els = [empty(tx(`Nada coincide con «${q}»`), where.length ? tx('Pero sí está en tu biblioteca:') : tx('No está en tu historial, ni en tus canciones, ni en tus playlists.'))];
      if (where.length) els.push(h('div', { class: 'djp-acts', style: 'justify-content:center;margin-top:-22px;margin-bottom:12px' }, ...where.map(([id, name, n]) => h('button', { class: 'djp-btn', type: 'button', onclick: () => setTab(id) }, `${name} · ${n}`))));
      else if (q.length >= 2) els.push(h('div', { class: 'djp-row djp-yt', role: 'button', tabindex: '0', title: tx('Lo busca en YouTube, en la pestaña Buscar'), onclick: () => setTab('find'), onkeydown: e => { if (e.key === 'Enter') { e.preventDefault(); setTab('find'); } } },
        h('span', { class: 'n' }), h('div', { class: 'c yt' }, ic('yt', 22, true)), h('div', { class: 'tt' }, h('b', { text: tx(`Buscar «${q}» en YouTube`) }), h('span', null, tx('Solo canciones: nunca mixes ni recopilaciones'))),
        h('span'), h('span'), h('span')));
      return els;
    }
    if (tab === 'foryou') forYou(out);
    else if (tab === 'queue') queueView(out);
    else if (tab === 'find') {
      const items = F.raw || [], lk = [];
      if (!q) {
        const rec = recent();
        out.push(h('div', { class: 'djp-hero' }, h('div', { class: 'ic' }, ic('search', 30)), h('b', null, tx('¿Qué quieres escuchar?')),
          h('p', null, tx('Escribe la canción, el artista o un trozo de la letra. Se busca tal cual en YouTube y suena sin cortar la música: solo canciones, nunca mixes.')),
          rec.length ? h('div', { class: 'djp-chips' }, h('small', null, tx('Lo último que buscaste')), ...rec.map(x => h('button', { class: 'djp-chip', type: 'button', onclick: () => { setQuery(x); findSoon(true); qIn.focus(); } }, ic('clock', 13), h('span', { text: x })))) : null));
      } else {
        /* first what he already has (his songs, his history), then YouTube */
        for (const x of [...L.likes, ...L.history]) if (ok(x) && !lk.some(y => y.id === x.id) && lk.length < 3) lk.push(x);
        if (lk.length) out.push(h('div', { class: 'djp-sec' }, tx('En tu biblioteca')), ...lk.map((it, i) => row(it, i, { addq: true, meta: x => (x.liked_at ? '♥' : '') })));
        out.push(h('div', { class: 'djp-sec' }, tx('En YouTube'),
          F.loading ? h('span', { class: 'djp-ai' }, h('i', { class: 'djp-spin' }), tx('Buscando…')) : null));
        if (!items.length && F.loading) out.push(...Array.from({ length: 6 }, (_, i) => h('div', { class: 'djp-row djp-sk', style: `opacity:${1 - i * .13}` },
          h('span', { class: 'n' }), h('div', { class: 'c' }), h('div', { class: 'tt' }, h('i'), h('i')), h('span'), h('span'), h('span'))));
        else if (!items.length) out.push(empty(tx(`No encontré «${q}» como canción`), F.err ? F.err : tx('Prueba con el título y el artista. Nunca pone mixes, recopilaciones ni nada de más de 8 minutos.')));
        else out.push(...items.map((it, i) => row(it, i, { meta: x => (x.dur ? mmss(x.dur) : ''), queue: true })));
      }
    } else if (tab === 'history') {
      const list = (N.id ? [{ id: N.id, title: N.title, song: N.song, artist: N.artist || N.author, liked: N.liked, at: N.at, now: true }] : []).concat(L.history), hits = pick(list);
      if (!list.length && !q) out.push(empty(tx('Nada ha sonado todavía'), tx('Lo que ponga el DJ aparece aquí: dale ♥ a las que te gusten.')));
      else if (!hits.length) out.push(...none());
      else out.push(...hits.map(([it, i]) => row(it, i, { addq: !it.now, meta: x => (x.now ? tx('Ahora') : (dayOf(x.at) === tx('Hoy') ? '' : dayOf(x.at) + ' ') + hhmm(x.at)) })));
      /* the ones he said no to: here, to take one back */
      const ds = (L.dislikes || []).filter(ok); if (ds.length && !q) out.push(h('div', { class: 'djp-sec' }, tx(`No me gusta · ${ds.length}`)),
        ...ds.map((it, i) => row(it, i, { meta: () => tx('No suena'), remove: x => dislike(x, false), removeTitle: tx('Deshacer: que pueda volver a sonar') })));
    } else if (tab === 'mine') {
      const n = L.likes.length;
      out.push(h('div', { class: 'djp-head' }, mosaic([], true), h('div', { class: 'ht' }, h('small', null, tx('Playlist')), h('h3', null, tx('Mis canciones')), h('div', { class: 'hs' }, songs(n)),
        h('div', { class: 'djp-acts' }, h('button', { class: 'djp-btn pri', type: 'button', disabled: !n, onclick: () => playList('mine', false) }, ic('play', 15), tx('Reproducir')),
          h('button', { class: 'djp-btn', type: 'button', disabled: !n, onclick: () => playList('mine', true) }, ic('shuffle', 15), tx('Aleatorio'))))));
      const hits = pick(L.likes);
      if (!n && !q) out.push(empty(tx('Aún no te gusta ninguna'), tx('Dale ♥ a una canción del historial (o a la que suena) y se guarda aquí.')));
      else if (!hits.length) out.push(...none());
      else out.push(...hits.map(([it, i]) => row(it, i, { addq: true, radio: true, meta: x => dayOf(x.liked_at), play: x => playList('mine', false, x.id) })));
    } else if (tab === 'lists' && pid) {
      const p = L.playlists.find(x => x.id === pid);
      if (!p) { pid = null; return paintLib(true); }
      const remove = it => once('rm:' + it.id, async () => { const r = await post('/api/dj/playlist', { op: 'remove', pid: p.id, id: it.id }); if (r.ok) say(tx('Quitada de «') + p.name + tx('»')); else say(tx(r.error) || tx('No salió.'), true); reload(); });
      out.push(h('button', { class: 'djp-back', type: 'button', onclick: () => { pid = null; sig = ''; paintLib(); } }, ic('back', 15), tx('Playlists')),
        h('div', { class: 'djp-head' }, mosaic(p.songs), h('div', { class: 'ht' }, h('small', null, tx('Playlist')), h('h3', { text: p.name }), h('div', { class: 'hs' }, songs(p.n)),
          h('div', { class: 'djp-acts' }, h('button', { class: 'djp-btn pri', type: 'button', disabled: !p.n, onclick: () => playList(p.id, false) }, ic('play', 15), tx('Reproducir')),
            h('button', { class: 'djp-btn', type: 'button', disabled: !p.n, onclick: () => playList(p.id, true) }, ic('shuffle', 15), tx('Aleatorio')),
            h('button', { class: 'djp-btn', type: 'button', title: tx('Renombrar'), onclick: () => nameDialog(tx('Renombrar playlist'), p.name, tx('Guardar'), n => once('pl', async () => {
              const r = await post('/api/dj/playlist', { op: 'rename', pid: p.id, name: n }); if (r.ok) { closeLayer(); say('Renombrada'); reload(); } return r; })) }, ic('edit', 15), tx('Renombrar')),
            h('button', { class: 'djp-btn danger', type: 'button', title: tx('Borrar la playlist'), onclick: () => delDialog(p) }, ic('trash', 15), tx('Borrar'))))));
      const hits = pick(p.songs);
      if (!p.n && !q) out.push(empty(tx('Está vacía'), tx('En el historial o en Mis canciones, toca + en una canción para añadirla aquí.')));
      else if (!hits.length) out.push(...none());
      else out.push(...hits.map(([it, i]) => row(it, i, { remove, addq: true, play: x => playList(p.id, false, x.id) })));
    } else {
      /* searching here: the playlists whose name or songs match, each saying how many of its songs do */
      const mineHits = L.likes.filter(ok).length, showMine = !q || ok({ name: tx('Mis canciones') }) || mineHits, lists = L.playlists.filter(p => !q || listHas(p));
      const cnt = (p, all) => (q && !ok({ name: p.name || tx('Mis canciones') }) ? `${p.songs ? p.songs.filter(ok).length : mineHits} ${LANG === 'es' ? 'de' : 'of'} ${songs(all)}` : songs(all));
      if (q && !showMine && !lists.length) out.push(...none());
      else out.push(h('div', { class: 'djp-grid' },
        showMine ? h('button', { class: 'djp-card', type: 'button', onclick: () => setTab('mine') }, mosaic([], true), h('b', null, tx('Mis canciones')), h('span', null, cnt({}, L.likes.length))) : null,
        ...lists.map(p => h('button', { class: 'djp-card', type: 'button', onclick: () => { pid = p.id; sig = ''; paintLib(); scroll.scrollTop = 0; } }, mosaic(p.songs), h('b', { text: p.name }), h('span', null, cnt(p, p.n)))),
        q ? null : h('button', { class: 'djp-card new', type: 'button', onclick: () => create() }, h('div', null, ic('plus', 30), h('div', { style: 'margin-top:8px;font-weight:800' }, tx('Nueva playlist'))))));
    }
    scroll.replaceChildren(...out); scroll.scrollTop = keep;
  }

  /* the keyboard while it is open: Esc closes what is on top; nothing reaches the host page */
  addEventListener('keydown', e => {
    if (!open) return;
    if (e.key === 'Escape') { e.preventDefault(); e.stopImmediatePropagation(); if (layer) closeLayer(); else if (qy) { setQuery(''); } else if (!standalone) api.close(); return; }
    /* «/» or Ctrl+F: to the search box (not while typing somewhere else) */
    if (!layer && ((e.key === '/' && !/INPUT|TEXTAREA/.test(e.target.tagName)) || ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'f'))) { e.preventDefault(); e.stopImmediatePropagation(); if (qBox.hidden) setTab('find'); qIn.focus(); qIn.select(); return; }
    if (!root.contains(e.target) && !(e.ctrlKey || e.metaKey)) e.stopImmediatePropagation();
  }, true);

  const api = {
    open() {
      if (open) return; open = true; sig = ''; shownId = null;
      if (document.pointerLockElement) document.exitPointerLock();
      root.classList.add('on'); paintNow(); paintLib(true); load();
      timer = setInterval(load, 2000); tickT = setInterval(progress, 250);
      if (standalone) { listen(); listenT = setInterval(listen, 5000); } if (vidOn) frameLoop();
      setTimeout(() => win.focus({ preventScroll: true }), 0);
    },
    close() { if (!open) return; open = false; closeLayer(); root.classList.remove('on'); clearInterval(timer); clearInterval(tickT); clearInterval(listenT); clearTimeout(vidT); if (onClose) try { onClose(); } catch (e) {} },
    isOpen: () => open,
  };
  return api;
}
