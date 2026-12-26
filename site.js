// Things that arrive once, when they scroll into view.
$$('.wall li').forEach((li, i) => li.style.setProperty('--n', i));
const seen = new IntersectionObserver(entries => {
  for (const e of entries) if (e.isIntersecting) { e.target.classList.add('in'); seen.unobserve(e.target); }
}, { threshold: 0.2 });
$$('.show, .wall, .rise, .privacy-head, .night').forEach(el => seen.observe(el));

// The sentence inks in word by word as you read down it.
const say = $('#say'), words = [];
for (const node of [...say.childNodes]) {
  if (node.nodeType !== Node.TEXT_NODE) { words.push(node); continue; }
  const bits = node.textContent.split(/(\s+)/).map(t => {
    if (!t.trim()) return t;
    const s = document.createElement('span');
    s.className = 'word'; s.textContent = t; words.push(s);
    return s;
  });
  node.replaceWith(...bits);
}

// Everything tied to scroll position: tide, sun, walk, rows.
const drifters = $$('[data-drift]'), rows = $$('[data-slide]');
const boards = $('.boards'), trail = $('#trail'), steps = $$('#start li');
const between = (v, a, b) => Math.max(0, Math.min(1, (v - a) / (b - a)));
function frame() {
  queued = false;
  const vh = innerHeight, y = scrollY;
  const s = say.getBoundingClientRect();
  const lit = calm.matches ? words.length : Math.ceil(between(vh * 0.85 - s.top, 0, s.height + vh * 0.25) * words.length);
  words.forEach((w, i) => w.classList.toggle('lit', i < lit));
  if (calm.matches) { steps.forEach(li => li.classList.remove('here')); return; }

  for (const d of drifters) d.style.transform = `translateX(${(y * d.dataset.drift) % 240}px)`;
  if (y < hero.offsetHeight) {
    boards.style.translate = `0 ${y * 0.16}px`;
  }
  for (const r of rows) {
    const b = r.parentElement.getBoundingClientRect();
    if (b.bottom > 0 && b.top < vh) r.style.transform = `translateX(${(b.top + b.height / 2 - vh / 2) * 0.35 * r.dataset.slide}px)`;
  }
  const t = trail.getBoundingClientRect();
  if (t.width && t.bottom > -200 && t.top < vh) {
    const p = between(vh * 0.85 - t.top, 0, vh * 0.55), x = p * (t.width - 84);
    trail.style.setProperty('--walk', `${x}px`);
    trail.style.setProperty('--sway', `${p > 0 && p < 1 ? Math.sin(x / 14) * 6 : 0}deg`);
    steps.forEach((li, i) => li.classList.toggle('here', Math.min(2, Math.floor(p * 3)) === i));
  }
}
let queued = false;
const ask = () => { if (!queued) { queued = true; requestAnimationFrame(frame); } };
addEventListener('scroll', ask, { passive: true });
addEventListener('resize', ask);
calm.addEventListener('change', () => location.reload());
frame();

// A chapter taller than the window scrolls to its end before it pins.
const pin = new ResizeObserver(() => $$('.chapter').forEach(c => { c.style.top = `${Math.min(0, innerHeight - c.offsetHeight)}px`; }));
$$('.chapter').forEach(c => pin.observe(c));
pin.observe(document.documentElement);

// Switch the real screens inside a chapter's phone.
$$('.chapter').forEach((chapter, i, all) => {
  const buttons = $$('.seg button', chapter), shots = $$('.phone img', chapter);
  buttons.forEach((b, n) => b.addEventListener('click', () => {
    if (b.getAttribute('aria-pressed') === 'true') return;
    buttons.forEach(o => o.setAttribute('aria-pressed', o === b));
    shots.forEach((img, k) => {
      img.classList.remove('swap', 'was');
      if (!img.hidden) img.classList.add('was');
      img.hidden = k !== n;
    });
    shots[n].classList.add('swap');
  }));
  // A pinned chapter can sit under the next one. Bring it back when the keyboard lands in it.
  chapter.addEventListener('focusin', e => {
    if (!e.target.matches(':focus-visible') || getComputedStyle(chapter).position !== 'sticky') return;
    const next = all[i + 1], r = e.target.getBoundingClientRect();
    if (r.top > 90 && r.bottom < (next ? next.getBoundingClientRect().top - 32 : innerHeight)) return;
    const from = $('#tide').offsetTop + 32 + all.slice(0, i).reduce((h, c) => h + c.offsetHeight, 0);
    const inside = r.top - chapter.getBoundingClientRect().top;
    scrollTo({ top: from + Math.max(0, inside - innerHeight * 0.6), behavior: 'instant' });
  });
});

const crab = $('.hero-crab');
crab.addEventListener('click', () => {
  crab.classList.remove('hi');
  void crab.offsetWidth;
  crab.classList.add('hi');
});

// The laptop command types itself. The full text stays in the page for screen readers.
function type(code) {
  const text = code.textContent, shown = document.createElement('span'), rest = document.createElement('span');
  rest.className = 'to-come';
  code.replaceChildren(shown, rest);
  let n = 0;
  const tick = setInterval(() => {
    shown.textContent = text.slice(0, ++n); rest.textContent = text.slice(n);
    if (n >= text.length) { clearInterval(tick); code.textContent = text; }
  }, 32);
  rest.textContent = text;
}
if (!calm.matches) {
  const once = new IntersectionObserver(entries => {
    for (const e of entries) if (e.isIntersecting) { once.unobserve(e.target); (e.target.matches('code') ? type : decode)(e.target); }
  }, { threshold: 0.9 });
  document.fonts.ready.then(() => $$('main h2, .cmd code').forEach(el => once.observe(el)));
}

// The moon wakes Shelly for a moment.
const sleeper = $('#sleeper');
let nap;
$('.night').addEventListener('moon', () => {
  sleeper.src = 'assets/crab/home.webp';
  clearTimeout(nap);
  nap = setTimeout(() => { sleeper.src = 'assets/crab/paused.webp'; }, 2400);
});

