// Live content and tools for the guide, changelog and security pages.
const saved = JSON.parse($('#saved').textContent), D = window.ShellyDocs;
const kindOfPage = ['guide', 'changelog', 'security', 'privacy', 'terms'].find(k => document.body.classList.contains(k));
const content = $('#content'), toc = $('#toc'), find = $('#find'), found = $('#found'), none = $('#none');
let releases = saved.releases || [], md = { ...saved.md }, chosen = '';

function button(text, label, run) {
  const b = document.createElement('button');
  b.type = 'button'; b.className = 'copy'; b.textContent = text; b.setAttribute('aria-label', label);
  b.addEventListener('click', () => run(b));
  return b;
}
async function copy(text, b) {
  const was = b.textContent;
  try { await navigator.clipboard.writeText(text); b.textContent = 'Copied'; } catch { b.textContent = 'Press Ctrl+C'; }
  setTimeout(() => { b.textContent = was; }, 1600);
}

// Copy buttons for commands, checksums and fingerprints.
function dress() {
  $$('pre, [data-copy]').forEach(el => {
    const box = el.matches('pre') ? el : el.parentElement;
    if ($('.copy', box)) return;
    const text = el.dataset.copy || el.textContent;
    box.append(button('Copy', el.dataset.copy ? 'Copy these characters' : 'Copy this command', b => copy(text, b)));
  });
}

// Replace the text without moving the reader.
function render() {
  const out = ['guide', 'privacy', 'terms'].includes(kindOfPage) ? D.guide(Object.values(md)[0]) : kindOfPage === 'changelog' ? D.changelog(md['CHANGELOG.md'], releases) : D.security(md['SECURITY.md'], md['docs/GUIDE.md']);
  if (out.body.replace(/<[^>]*>/g, '').trim().length < 80) throw new Error('empty');
  const clean = h => DOMPurify.sanitize(h, { FORBID_TAGS: ['style', 'form', 'input'], FORBID_ATTR: ['style'] });
  const mark = scrollY > 200 && $$('#content [id]').filter(e => e.getBoundingClientRect().top < 140).at(-1);
  const at = mark && [mark.id, mark.getBoundingClientRect().top];
  const open = $$('#content details[open]').length, active = document.activeElement?.closest?.('#content') && document.activeElement.getAttribute('href');
  content.innerHTML = clean(out.body);
  if (toc) toc.innerHTML = clean(out.toc);
  if (out.data) $('#data').innerHTML = clean(out.data);
  if (open) $$('#content details').forEach(d => { d.open = true; });
  dress(); filter(); spy();
  if (at) { const e = document.getElementById(at[0]); if (e) scrollBy({ top: e.getBoundingClientRect().top - at[1], behavior: 'instant' }); }
  if (active) $(`#content [href="${CSS.escape(active)}"]`)?.focus({ preventScroll: true });
}

async function get(url, type) {
  const stop = new AbortController(), t = setTimeout(() => stop.abort(), 9000);
  try {
    const r = await fetch(url, { signal: stop.signal });
    if (!r.ok) throw new Error(r.status);
    return await r[type]();
  } finally { clearTimeout(t); }
}
async function liveReleases() {
  const version = saved.releases?.[0]?.v || '';
  const cacheKey = 'releases-' + version;
  try {
    const kept = JSON.parse(localStorage.getItem(cacheKey));
    if (kept && Date.now() - kept.at < 600000 && kept.list?.length) return kept.list;
  } catch { /* nothing kept */ }
  const list = D.slim(await get('https://api.github.com/repos/nullstacks/shelly/releases?per_page=100&v=' + encodeURIComponent(version), 'json'));
  if (!list.length) throw new Error('no releases');
  try { localStorage.setItem(cacheKey, JSON.stringify({ at: Date.now(), list })); } catch { /* private window */ }
  return list;
}
let releasesLive = false;
async function sync() {
  const say = $('#sync'), text = $('#sync-text'), files = Object.keys(md);
  const [rel, ...docs] = await Promise.allSettled([saved.releases ? liveReleases() : null, ...files.map(f => get(D.RAW + f, 'text'))]);
  let changed = false;
  if (saved.releases && rel.status === 'fulfilled') {
    releasesLive = true;
    if (JSON.stringify(rel.value) !== JSON.stringify(releases)) { releases = rel.value; changed = kindOfPage === 'changelog'; }
  }
  const before = { ...md };
  docs.forEach((d, i) => {
    if (d.status !== 'fulfilled' || d.value.trim().length < 80) return;
    const next = d.value.replace(/\r\n?/g, '\n');
    if (next !== md[files[i]]) { md[files[i]] = next; changed = true; }
  });
  let ok = docs.every(d => d.status === 'fulfilled' && d.value.trim().length >= 80);
  if (changed) try { render(); } catch { md = before; ok = false; }
  say.classList.toggle('live', ok);
  text.textContent = ok ? 'Up to date with GitHub' : `Couldn't reach GitHub. Showing the saved copy from ${D.day(saved.date)}`;
}

// Search and filters
const range = globalThis.Highlight && CSS.highlights ? new Highlight() : null;
if (range) CSS.highlights.set('found', range);
function filter() {
  if (!find) return;
  const q = find.value.trim().toLowerCase(), blocks = $$('#content > .part, #content > .release');
  let shown = 0, lines = 0;
  range?.clear();
  content.classList.toggle('filtering', !!(q || chosen));
  for (const b of blocks) {
    const items = $$('.changes > li', b);
    let hit = b.textContent.toLowerCase().includes(q);
    if (kindOfPage === 'changelog') {
      const whole = q && $('header', b).textContent.toLowerCase().includes(q);
      items.forEach(li => { li.hidden = !!((chosen && li.dataset.kind !== chosen) || (q && !whole && !li.textContent.toLowerCase().includes(q))); if (!li.hidden) lines++; });
      if (chosen) hit = items.some(li => !li.hidden);
      $$('.eng', b).forEach(d => { if (q && d.textContent.toLowerCase().includes(q)) d.open = true; });
    }
    b.hidden = !hit;
    if (hit) shown++;
    if (hit && q && range) {
      const walk = document.createTreeWalker(b, NodeFilter.SHOW_TEXT);
      for (let n = walk.nextNode(); n; n = walk.nextNode()) for (let i = n.data.toLowerCase().indexOf(q); i > -1; i = n.data.toLowerCase().indexOf(q, i + q.length)) {
        const r = new Range(); r.setStart(n, i); r.setEnd(n, i + q.length); range.add(r);
      }
    }
  }
  const s = $('.lead', content); if (s) s.hidden = !!q;
  none.hidden = shown > 0;
  const word = kindOfPage === 'guide' ? 'section' : 'version';
  found.textContent = q || chosen ? (shown ? `${chosen && !q ? `${lines} ${lines === 1 ? 'change' : 'changes'} in ` : ''}${shown} ${shown === 1 ? word : `${word}s`}` : 'No matches') : '';
}
find?.addEventListener('input', filter);
find?.addEventListener('keydown', e => { if (e.key === 'Escape') { find.value = ''; filter(); find.blur(); } });
addEventListener('keydown', e => {
  if (e.key === '/' && find && !e.ctrlKey && !e.metaKey && !e.altKey && !e.target.closest?.('input, textarea') && !$('dialog[open]')) { e.preventDefault(); find.focus(); }
});
$('#kinds')?.addEventListener('click', e => {
  const b = e.target.closest('button');
  if (!b) return;
  chosen = b.dataset.kind;
  $$('#kinds button').forEach(o => o.setAttribute('aria-pressed', o === b));
  filter();
});
// A link to a hidden section clears the search first.
document.addEventListener('click', e => {
  const a = e.target.closest('a[href^="#"]');
  if (!a) return;
  const to = document.getElementById(decodeURIComponent(a.hash.slice(1)));
  if (to?.closest('[hidden]')) { find.value = ''; chosen = ''; $$('#kinds button').forEach((b, i) => b.setAttribute('aria-pressed', !i)); filter(); }
  if (a.matches('.anchor')) navigator.clipboard?.writeText(a.href).then(() => { a.classList.add('ok'); setTimeout(() => a.classList.remove('ok'), 1400); }, () => {});
  if (a.closest('#toc') && small.matches) $('.toc').open = false;
});

// Contents
const small = matchMedia('(max-width: 60em)');
const fold = () => { const t = $('.toc'); if (t) t.open = !small.matches; };
small.addEventListener('change', fold); fold();
let current;
function spy() {
  if (!toc) return;
  const marks = $$('#content h2[id], #content > .release').filter(h => !h.closest('[hidden]'));
  const end = innerHeight + scrollY >= document.documentElement.scrollHeight - 4;
  const now = (end ? marks.filter(h => h.getBoundingClientRect().top < innerHeight) : marks.filter(h => h.getBoundingClientRect().top < 170)).at(-1) || marks[0];
  const link = now && $(`a[href="#${CSS.escape(now.id)}"]`, toc);
  if (!link || (link === current && link.hasAttribute('aria-current'))) return;
  $$('a[aria-current]', toc).forEach(a => a.removeAttribute('aria-current'));
  link.setAttribute('aria-current', 'location'); current = link;
  if (!small.matches) { const r = link.offsetTop - toc.offsetTop; if (r < toc.scrollTop || r > toc.scrollTop + toc.clientHeight - 60) toc.scrollTop = r - toc.clientHeight / 2; }
}
let waiting = false;
addEventListener('scroll', () => { if (!waiting) { waiting = true; requestAnimationFrame(() => { waiting = false; spy(); }); } }, { passive: true });

// Picture viewer
const view = document.createElement('dialog');
view.className = 'viewer'; view.setAttribute('aria-label', 'Screenshot');
view.innerHTML = '<div class="viewer-in"><button type="button" class="v-prev" aria-label="Previous picture">‹</button><figure><img alt=""><figcaption></figcaption></figure><button type="button" class="v-next" aria-label="Next picture">›</button></div><button type="button" class="v-close">Close</button>';
document.body.append(view);
let pics = [], n = 0, from = null;
function look(i) {
  n = (i + pics.length) % pics.length;
  const img = $('img', pics[n]), cap = $('figcaption', pics[n]);
  Object.assign($('img', view), { src: img.src, alt: img.alt });
  $('figcaption', view).innerHTML = `<b>${cap ? D.esc(cap.textContent) : ''}</b> ${D.esc(img.alt)}`;
}
document.addEventListener('click', e => {
  const a = e.target.closest('.shot a');
  if (!a || e.ctrlKey || e.metaKey || e.shiftKey) return;
  e.preventDefault();
  pics = $$('.shot').filter(f => !f.closest('[hidden]')); from = a;
  look(pics.indexOf(a.parentElement)); view.showModal();
});
$('.v-prev', view).addEventListener('click', () => look(n - 1));
$('.v-next', view).addEventListener('click', () => look(n + 1));
$('.v-close', view).addEventListener('click', () => view.close());
view.addEventListener('click', e => { if (e.target === view) view.close(); });
view.addEventListener('close', () => from?.focus());
view.addEventListener('keydown', e => { if (e.key === 'ArrowLeft') look(n - 1); if (e.key === 'ArrowRight') look(n + 1); });
let x0 = null;
view.addEventListener('pointerdown', e => { x0 = e.clientX; });
view.addEventListener('pointerup', e => { if (x0 !== null && Math.abs(e.clientX - x0) > 50) look(n + (e.clientX < x0 ? 1 : -1)); x0 = null; });
$('img', view).draggable = false;

// APK check. Everything happens on this device.
const apk = $('#apk');
if (apk) {
  const result = $('#result'), drop = $('#drop');
  const tell = (mood, title, text, sum) => {
    result.className = mood;
    result.innerHTML = `<h3>${D.esc(title)}</h3><p>${D.esc(text)}</p>${sum ? `<code>${sum}</code>` : ''}`;
  };
  let turn = 0;
  const check = async file => {
    if (!file) return;
    const mine = ++turn;
    if (file.size > 300e6) return tell('bad', 'That file is too large', 'Choose the APK you downloaded from GitHub.');
    if (!globalThis.crypto?.subtle) return tell('bad', 'This browser can\'t check files here', 'Open this page over https and try again.');
    tell('', 'Checking…', file.name);
    try {
      const sum = [...new Uint8Array(await crypto.subtle.digest('SHA-256', await file.arrayBuffer()))].map(b => b.toString(16).padStart(2, '0')).join('');
      await ready;
      if (mine !== turn) return;
      const i = releases.findIndex(r => r.sha === sum);
      if (i === 0) tell('good', `This is Shelly ${releases[0].v}`, 'It matches the file published on GitHub exactly.', sum);
      else if (i > 0) tell('good', `This is Shelly ${releases[i].v}`, `It matches the published file, but ${releases[0].v} is newer. Only the latest version gets security fixes.`, sum);
      else tell('bad', 'No published version matches', releasesLive ? 'Don\'t install this file. Delete it and download Shelly again from GitHub.' : 'GitHub\'s list couldn\'t be loaded, so this was compared with a saved one. A newer release may be missing. Reconnect and check again before you install it.', sum);
    } catch { if (mine === turn) tell('bad', 'The file couldn\'t be read', 'Choose it again, or download a new copy.'); }
  };
  apk.addEventListener('change', () => { check(apk.files[0]); apk.value = ''; });
  for (const t of ['dragenter', 'dragover']) drop.addEventListener(t, e => { e.preventDefault(); drop.classList.add('over'); });
  drop.addEventListener('dragleave', () => drop.classList.remove('over'));
  drop.addEventListener('drop', e => { e.preventDefault(); drop.classList.remove('over'); check(e.dataTransfer.files[0]); });
}

dress(); spy();
const ready = sync();
