// Shared by every page.
const $ = (s, el = document) => el.querySelector(s), $$ = (s, el = document) => [...el.querySelectorAll(s)];
const calm = matchMedia('(prefers-reduced-motion: reduce)');

// Headings decode once. Word widths are held so no line moves.
const NOISE = '01$#/_~*+<>=';
const scramble = () => NOISE[Math.floor(Math.random() * NOISE.length)];
function decode(el) {
  const text = el.textContent;
  el.setAttribute('aria-label', text);
  const words = text.split(' ').map(w => {
    const s = document.createElement('span');
    s.className = 'word-box'; s.textContent = w;
    return s;
  });
  el.replaceChildren(...words.flatMap((w, i) => (i ? [' ', w] : [w])));
  words.map(w => w.getBoundingClientRect().width).forEach((w, i) => { words[i].style.width = `${w}px`; });
  const plain = words.map(w => w.textContent), total = text.length, began = performance.now();
  (function step(now) {
    const done = Math.max(0, now - began) / 560 * total;
    if (done >= total) { el.textContent = text; el.removeAttribute('aria-label'); return; }
    let n = 0;
    words.forEach((w, i) => { w.textContent = [...plain[i]].map(ch => (n++ < done ? ch : scramble())).join(''); });
    requestAnimationFrame(step);
  })(began);
}

// Small secrets for people who type at web pages.
const pop = $('#pop'), hero = $('.hero, .shore');
let away;
function answer(crabName, text) {
  const img = new Image();
  img.src = `assets/crab/${crabName}.webp`; img.alt = '';
  const p = document.createElement('p');
  p.textContent = text;
  pop.replaceChildren(img, p);
  pop.classList.add('up');
  clearTimeout(away);
  away = setTimeout(() => pop.classList.remove('up'), 5000);
}
const replies = {
  ls: ['files', 'hosts  keys  snippets  tunnels  snacks'],
  sudo: ['access', 'No root needed. Not even on your phone.'],
  exit: ['home', 'Leaving already? Your sessions will keep running.'],
};
const secret = 'ArrowUp ArrowUp ArrowDown ArrowDown ArrowLeft ArrowRight ArrowLeft ArrowRight b a'.split(' ');
let typed = '', keys = [];
addEventListener('keydown', e => {
  if (e.ctrlKey || e.metaKey || e.altKey || e.target.closest?.('input, textarea')) return;
  keys = [...keys, e.key].slice(-secret.length);
  if (hero && keys.join() === secret.join()) {
    const dark = hero.classList.toggle('dark');
    window.scenes?.[0]?.theme(dark);
    scrollTo({ top: 0, behavior: calm.matches ? 'instant' : 'smooth' });
    answer(dark ? 'paused' : 'home', dark ? 'Night shift. Same code to bring back the sun.' : 'Good morning.');
  }
  if (e.key.length !== 1) return;
  typed = (typed + e.key.toLowerCase()).slice(-8);
  const hit = Object.keys(replies).find(k => typed.endsWith(k));
  if (hit && !document.querySelector('dialog[open]')) { typed = ''; answer(...replies[hit]); }
});

console.log(`%c
     .-""-.
   .'  .-. '.
  /   ( @ )  \\
  \\    '-'   /__
   '-.____.-'___)   Hi. You look like you own a server.
`, 'color:#8a4be0;font:700 13px monospace');
console.log('Read the source: https://github.com/nullstacks/shelly');
