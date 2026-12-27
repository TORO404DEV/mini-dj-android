/* Mini DJ for Android — the brain's side of the wire (Brain.kt is the other one). Mini DJ's own brain (dj/core/brain.js, not of this project)
   gets here the hands it asks for, and they are Kotlin's.
     from Kotlin   __take(n) what number n carries · __do(name, n, args) starts a job · __answer(n, code, json) · __read · __write · __has · __mine · __told
     for Kotlin    __done(n) that job ended · __api(n) the page asks something · __on(what) something happened */
(function () {
  'use strict';
  const jobs = new Map(); let n = 0;
  /* a hand that takes its time: started here, it comes back with __done */
  const hand = name => (...a) => new Promise((ok, no) => { jobs.set(++n, { ok, no }); __do(name, n, JSON.stringify(a)); });
  globalThis.__done = k => {
    const j = jobs.get(k), r = JSON.parse(__take(k)); jobs.delete(k); if (!j) return;
    if ('error' in r) j.no(Object.assign(new Error(r.error), r.offline ? { offline: true } : {})); else j.ok(r.value);
  };
  const player = { ready: async () => true, has: id => __has(id), mine: ids => __mine(JSON.stringify(ids)) };
  for (const name of ['load', 'look', 'play', 'pause', 'seek', 'volume', 'soon']) player[name] = hand(name);

  /* it plays whether its page is open or not (listenMs: 0): what stops it is ⏸, a call or the headphones */
  const dj = MiniDJBrain({ http: hand('http'), wait: hand('wait'), read: name => __read(name), write: (name, text) => __write(name, text), player,
    told: s => __told(!!s.on, !!s.track), extra: () => ({ audio: true, ads_seen: 0, shields: { on: false } }) }, { ...JSON.parse(__take(0)), listenMs: 0, vol: 100 });

  const body = t => { try { return JSON.parse(t); } catch (e) { return {}; } };
  globalThis.__api = k => {
    const q = JSON.parse(__take(k)), say = (code, j) => __answer(k, code, JSON.stringify(j));
    dj.api(q.method, q.path, q.query, body(q.body)).then(r => (r ? say(r.code, r.json) : say(404, { ok: false, error: 'No existe.' })), e => say(500, { ok: false, error: String((e && e.message) || e).slice(0, 160) }));
  };
  const events = { tick: dj.tick, ended: dj.ended, next: () => dj.next(), prev: () => dj.prev(), play: () => dj.command('start'), pause: () => dj.command('stop'), off: () => dj.turn(false) };
  globalThis.__on = what => { Promise.resolve(events[what]()).catch(() => {}); };
})();
