// The beach, drawn from terminal characters. Each scene fills its .scene box and runs only while it is visible.
(() => {
  const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const store = { get() { try { return localStorage.getItem('still') === '1'; } catch { return false; } }, set(v) { try { localStorage.setItem('still', v ? '1' : '0'); } catch { /* private window */ } } };
  let still = store.get();

  const DAY = {
    sky: '#d9c6ff', dust: '#bd9ff3', near: '#7d4fd0', cloud: '#f3edff', cloudInk: '#cbb2f6',
    orb: '#ffd23f', orbInk: ['#ffe68c', '#f7bd22', '#e9a30c'], glint: ['#fff3bf', '#ffe071'],
    sea: ['#74dccb', '#3fc4b6', '#1fa79f'], ink: [['#58c6b6', '#a8efe2'], ['#2aa99d', '#7fe0d4'], ['#128a84', '#5fcdc2']],
    foam: '#ffffff', wet: '#e3b365', sand: '#f9cf7c', grain: ['#dba74b', '#e8bb63', '#fff0c4'], front: '#ffe2a0', frontGrain: ['#e6b961', '#f3cd80', '#fff6dc'], shell: ['#ff7352', '#8a4be0'],
  };
  const NIGHT = {
    sky: '#1b1036', dust: '#6b55a3', near: '#b79bf0', cloud: '#261848', cloudInk: '#43306f',
    orb: '#f6eaff', orbInk: ['#e6d3f8', '#cdb3ea', '#b497d8'], glint: ['#f6eaff', '#c9aef0'],
    sea: ['#35226a', '#432c82', '#54389b'], ink: [['#48318a', '#6f55b5'], ['#573da0', '#8468cc'], ['#694bb6', '#9a7fdd']],
    foam: '#d9c6ff', wet: '#5d4299', sand: '#6b4eb0', grain: ['#8a6dcc', '#7a5cc0', '#a78be2'], front: '#7a5cc0', frontGrain: ['#9478d6', '#8769cb', '#b79fea'], shell: ['#ff9d83', '#d9c6ff'],
  };
  // Page headers keep the same coast under a different sky.
  const SEA = { sea: ['#86b4ff', '#6594f0', '#4d79d8'], ink: [['#6fa0f2', '#b5d1ff'], ['#4f7fdf', '#98bbff'], ['#3b66c4', '#83a8f5']] };
  const SKIES = {
    privacy: { ...NIGHT, sky: '#102947', bands: ['#102947', '#103858', '#13516b', '#16667a'], dust: '#6ab8cd',
      near: '#9bf7e3', cloud: '#1a4863', cloudInk: '#265b77', orb: '#defff7', orbInk: ['#b3ebed', '#91d7db', '#72becf'],
      sea: ['#0a465c', '#0b6471', '#098687'], ink: [['#146384', '#53b9bb'], ['#0e7889', '#6cdfd0'], ['#126579', '#79e9cd']],
      foam: '#c8fff1', glint: ['#dcfff5', '#79efdf'], wet: '#246183', sand: '#284669', grain: ['#41688a', '#417da3', '#8dbad6'] },
    terms: { ...DAY, sky: '#ffb796', bands: ['#ffa6a4', '#ffb69d', '#ffca96', '#ffdb8b'], dusts: ['#e38492', '#f09889', '#f2ab80', '#eab468'],
      cloud: '#ffdfc2', cloudInk: '#ffba9c', near: '#933f60', orb: '#fff4bf', orbInk: ['#ffe995', '#ffcc64', '#ffb654'],
      sea: ['#cc79ae', '#996cb0', '#725eaa'], ink: [['#bb659e', '#ffd1c5'], ['#80549a', '#f39fb5'], ['#624b98', '#bf9cd6']],
      foam: '#fff0ce', glint: ['#fff7ba', '#ffbd7d'], wet: '#ef8e72', sand: '#ffba78', grain: ['#df715f', '#f59c5d', '#ffebad'] },
    guide: { ...DAY, sky: '#ffd23f', dust: '#e3a90f', near: '#7a4e00', cloud: '#ffe996', cloudInk: '#eebd35', orb: '#ff8a66', orbInk: ['#ffb097', '#f07048', '#d9552e'], glint: ['#ffd9cb', '#ffb49c'] },
    changelog: { ...DAY, ...SEA, sky: '#8fe8cf', dust: '#4fbf9f', near: '#0c6b52', cloud: '#d8faef', cloudInk: '#86d6bf' },
    security: { ...NIGHT, sky: '#6426bd', dust: '#9c70e2', near: '#e3cfff', cloud: '#7335cd', cloudInk: '#9562de', sea: ['#4a2398', '#3b1b80', '#2d1469'], ink: [['#5d33b0', '#8a5fd8'], ['#4e2a9c', '#7a52c8'], ['#40207f', '#6b45b8']], wet: '#6d49b3', sand: '#8a63cf', grain: ['#a582e2', '#9871da', '#c4a8f2'] },
  };
  // The landing page: Shelly's purple in three close tones, one yellow sun, one sea.
  const VIOLET = { ...DAY, bands: ['#a96fff', '#b27dff', '#bd8dff'], dusts: ['#c9a3ff', '#d0afff', '#d9beff'],
    sky: '#b27dff', near: '#35125f', cloud: '#e6d5ff', cloudInk: '#b58cf5', shell: ['#8a4be0', '#8a4be0'] };
  const hash = (x, y) => { let n = Math.imul(x | 0, 374761393) + Math.imul(y | 0, 668265263); n = Math.imul(n ^ (n >>> 13), 1274126177); return ((n ^ (n >>> 16)) >>> 0) / 4294967296; };
  const ease = p => 1 - Math.pow(1 - Math.max(0, Math.min(1, p)), 4);
  const { sin, cos, floor, abs, sqrt, max, min, round, PI } = Math;
  const NEAR = '$~/|>_#&*01';

  class Scene {
    constructor(section, night) {
      this.el = section; this.night = night; this.strip = section.matches('.shore'); this.pal = SKIES[section.dataset.sky] || (night ? NIGHT : VIOLET);
      this.box = section.querySelector('.scene');
      this.back = this.canvas(this.box);
      const front = section.querySelector('.scene.front');
      this.front = front && this.canvas(front);
      this.t = 40; this.born = null; this.rings = []; this.shots = []; this.mouse = null;
      this.frames = 0; this.cost = 0; this.zoom = 1; this.visible = false; this.last = 0;
      section.classList.add('live');
      new ResizeObserver(() => { this.fit(); this.draw(); }).observe(section);
      new IntersectionObserver(([e]) => {
        this.visible = e.isIntersecting;
        if (this.visible) { this.born ??= this.t; this.wake(); }
      }, { threshold: 0.04 }).observe(section);
      this.listen();
    }

    canvas(parent) { const c = document.createElement('canvas'); parent.append(c); return c; }

    theme(night) { this.night = night || this.el.hasAttribute('data-night'); this.pal = night ? NIGHT : SKIES[this.el.dataset.sky] || VIOLET; this.born = this.t; this.fit(); this.draw(); }

    fit() {
      const w = this.el.clientWidth, h = this.el.clientHeight, d = min(2, devicePixelRatio || 1);
      const base = (w < 700 ? 9 : 11) * this.zoom;
      this.w = w; this.h = h; this.d = d;
      this.pw = max(4, round(base * d)); this.ph = max(6, round(base * 1.42 * d));
      this.cw = this.pw / d; this.ch = this.ph / d;
      this.cols = Math.ceil(w / this.cw); this.rows = Math.ceil(h / this.ch);
      for (const c of [this.back, this.front]) if (c) { c.width = round(w * d); c.height = round(h * d); }
      this.ctx = this.back.getContext('2d', { alpha: false });
      this.atlas = document.createElement('canvas'); this.atlas.width = this.pw * 64; this.atlas.height = this.ph * 16;
      this.ink = this.atlas.getContext('2d'); this.glyphs = new Map();
      this.ink.font = `700 ${this.ph * 0.86}px "JetBrains Mono", monospace`; this.ink.textAlign = 'center'; this.ink.textBaseline = 'middle';

      // Keep characters away from the words.
      const o = this.el.getBoundingClientRect();
      this.quiet = new Uint8Array(this.cols * this.rows);
      let low = 0;
      for (const e of this.el.querySelectorAll('.hero-copy > *, .night-copy > *, .shore-copy > *')) {
        // Measure the words themselves. A heading's box can be as wide as the page.
        const rects = [];
        for (const b of e.matches('.btn') ? [e] : e.querySelectorAll('.btn')) rects.push(b.getBoundingClientRect());
        if (!rects.length) {
          const walk = document.createTreeWalker(e, NodeFilter.SHOW_TEXT), range = document.createRange();
          while (walk.nextNode()) { range.selectNodeContents(walk.currentNode); rects.push(...range.getClientRects()); }
        }
        for (const r of rects) {
          const pad = 14;
          low = max(low, r.bottom - o.top);
          const c0 = max(0, floor((r.left - o.left - pad) / this.cw)), c1 = min(this.cols - 1, floor((r.right - o.left + pad) / this.cw));
          const r0 = max(0, floor((r.top - o.top - pad) / this.ch)), r1 = min(this.rows - 1, floor((r.bottom - o.top + pad) / this.ch));
          for (let y = r0; y <= r1; y++) this.quiet.fill(1, y * this.cols + c0, y * this.cols + c1 + 1);
        }
      }
      const hero = !!this.front, small = w < 700;
      this.sea = max(h * (hero ? (small ? 0.65 : 0.6) : 0.6), low + (hero ? 26 : 11.5 * this.ch));
      this.shore = h * (hero ? 0.82 : 0.8);
      const gap = (this.shore - this.sea) / 3;
      this.tops = [this.sea, this.sea + gap * 0.85, this.sea + gap * 1.85];
      this.orbR = min(w * 0.13, hero ? 138 : 72) * (small ? 1.15 : 1);
      this.orbX = hero ? w * (small ? 0.1 : 0.15) : w * (small ? 0.8 : 0.84);
      this.orbY = this.sea - this.orbR * (hero ? (small ? 0.45 : 0.62) : 1.35);
      this.towerX = floor(this.cols * (hero ? 0.9 : small ? 0.12 : 0.13));
      if (this.strip) {
        const custom = this.pal === SKIES.privacy || this.pal === SKIES.terms;
        // Leave room for the skyline even when the subtitle wraps or glyphs get larger.
        const clearance = custom ? min(8 * this.ch + 12, h - low - 108) : small ? 44 : 26;
        this.sea = max(h * 0.7, low + clearance);
        this.shore = max(h * 0.88, this.sea + 40);
        this.firstSceneryRow = Math.ceil((low + 10) / this.ch);
        const g = (this.shore - this.sea) / 3;
        this.tops = [this.sea, this.sea + g * 0.85, this.sea + g * 1.85];
        this.orbR = small ? 34 : min(84, w * 0.08); this.orbX = w * (small ? 0.2 : 0.63); this.orbY = this.sea - this.orbR * (small ? 0.2 : 0.75);
        this.towerX = floor(this.cols * 0.5);
        if (custom) {
          this.orbX = w * (small ? (this.night ? .28 : .72) : .66);
          this.orbR = min(this.orbR, (this.sea - low - 12) / (this.night ? 2.16 : 1.45));
          this.orbY = this.sea - this.orbR * (this.night ? 1.16 : .45);
        }
      }
      this.paintSky();
      if (this.front) this.drawFront();
    }

    // Color bands that break into each other cell by cell. Painted once per size.
    paintSky() {
      this.sky = null;
      const { bands } = this.pal;
      if (!bands) return;
      this.sky = document.createElement('canvas'); this.sky.width = this.back.width; this.sky.height = this.back.height;
      const g = this.sky.getContext('2d'), deep = this.sea / this.ch + 1;
      this.band = new Uint8Array(this.cols * this.rows);
      for (let y = 0; y < this.rows; y++) for (let x = 0; x < this.cols; x++) {
        const at = y / deep * bands.length + (hash(x + 11, y + 5) - 0.5) * (this.quiet[y * this.cols + x] ? 0.06 : 0.5) + sin(x * 0.05) * 0.16;
        const b = max(0, min(bands.length - 1, floor(at)));
        this.band[y * this.cols + x] = b;
        g.fillStyle = bands[b]; g.fillRect(x * this.pw, y * this.ph, this.pw, this.ph);
      }
    }

    // One cached picture for every character and color pair.
    put(ctx, ch, color, x, y) {
      const key = ch + color;
      let i = this.glyphs.get(key);
      if (i === undefined) {
        i = this.glyphs.size;
        if (i >= 1024) return;
        this.glyphs.set(key, i);
        this.ink.fillStyle = color;
        this.ink.fillText(ch, (i % 64 + 0.5) * this.pw, (floor(i / 64) + 0.54) * this.ph);
      }
      ctx.drawImage(this.atlas, i % 64 * this.pw, floor(i / 64) * this.ph, this.pw, this.ph, round(x), round(y), this.pw, this.ph);
    }
    at(ch, color, c, r) { if (c >= 0 && r >= 0 && c < this.cols && r < this.rows) this.put(this.ctx, ch, color, c * this.pw, r * this.ph); }
    text(lines, color, c, r) { lines.forEach((l, j) => [...l].forEach((ch, i) => { if (ch !== ' ') this.at(ch, color, c + i, r + j); })); }
    cell(color, c, r, w = 1, h = 1) { this.ctx.fillStyle = color; this.ctx.fillRect(c * this.pw, r * this.ph, w * this.pw, h * this.ph); }

    frontTop(x) { const u = x / this.w; return this.h * (0.905 - 0.022 * sin(u * 5.2 + 0.4) + 0.008 * sin(u * 13)); }
    sandTop(x) { const u = x / this.w; return this.shore - this.h * 0.022 * sin(u * 4.4 + 0.3) + this.h * 0.012 * cos(u * 9); }

    grains(ctx, c, r, colors, depth) {
      const n = hash(c + 7, r + 91);
      if (n < 0.012 && depth > 1) this.put(ctx, '@', this.pal.shell[n < 0.007 ? 0 : 1], c * this.pw, r * this.ph);
      else if (n < 0.03) this.put(ctx, 'o', colors[0], c * this.pw, r * this.ph);
      else if (n < 0.46) this.put(ctx, ".,:'`"[floor(n * 97) % 5], colors[floor(n * 531) % 3], c * this.pw, r * this.ph);
    }

    drawFront() {
      const g = this.front.getContext('2d'), { pal, pw, ph, d } = this;
      g.clearRect(0, 0, this.front.width, this.front.height);
      for (let c = 0; c < this.cols; c++) {
        const top = round(this.frontTop(c * this.cw) * d / 2) * 2;
        g.fillStyle = pal.front; g.fillRect(c * pw, top, pw, this.front.height - top);
        for (let r = Math.ceil(top / ph); r < this.rows; r++) this.grains(g, c, r, pal.frontGrain, r - top / ph);
      }
    }

    // The headlands leave a channel of moonlight between them.
    cove(horizon) {
      const { cols, t } = this;
      for (let c = 0; c < cols; c++) {
        const edge = min(c, cols - 1 - c);
        const height = floor((1 - edge / (cols * .28)) * (4 + sin(c * .38)) + hash(c, 3));
        if (height < 1) continue;
        this.cell('#092b42', c, horizon - height + 1, 1, height + 2);
        this.at('^', '#59adac', c, horizon - height + 1);
      }
      // A sheltered cabin with a flickering window.
      const x = floor(cols * .49) - 3, y = max(this.firstSceneryRow + 2, horizon - 3);
      this.cell('#092b42', x - 3, y + 3, 13, 3);
      this.cell('#123248', x, y, 7, 4);
      for (let i = 0; i < 3; i++) {
        this.cell('#54d5bd', x + 2 - i, y - 2 + i, 3 + 2 * i);
        this.text(['='.repeat(3 + 2 * i)], '#148b8a', x + 2 - i, y - 2 + i);
      }
      this.cell('#092b42', x - 1, y, 9);
      this.cell(sin(t * 2) > 0 ? '#ffce75' : '#ffe49d', x + 1, y + 1, 2);
      this.text(['[]'], '#9b623c', x + 1, y + 1);
      this.cell('#19536a', x + 4, y + 1, 2, 2);
      for (const side of [-1, 1]) {
        const trunk = x + 3 + side * 6;
        for (let i = 0; i < 3; i++) {
          this.cell('#093c48', trunk - i, y + i, 1 + 2 * i);
          this.at('^', '#379c91', trunk - i, y + i);
        }
      }
    }

    // Timber jetty, striped posts and a pennant blowing out over the water.
    pier(horizon) {
      const { cols, t } = this;
      const end = min(floor(cols * .38), 36), y = horizon - 2;
      for (let c = end - 1; c >= 0; c -= 5) {
        this.cell('#432b58', c, y - 1, 1, 6);
        this.cell('#fff0cb', c, y - 1);
        this.at('=', '#f79373', c, y - 1);
      }
      this.cell('#542c51', 0, y, end + 1);
      this.text(['='.repeat(end + 1)], '#b06768', 0, y);
      const mast = end - 2, top = max(this.firstSceneryRow, y - 5);
      this.cell('#542c51', mast, top, 1, y - top);
      for (let i = 0; i < 6; i++) {
        const row = top + (i > 2 && sin(t * 2.3 - i * .45) > 0 ? 1 : 0);
        this.cell('#d34555', mast + i + 1, row, 1, i < 3 ? 2 : 1);
        this.at('>', '#ffbb80', mast + i + 1, row);
      }
    }

    draw() {
      if (!this.ctx) return;
      const began = performance.now();
      const { ctx, pal, pw, ph, cw, ch, cols, rows, d, quiet, t } = this;
      const full = calm || still, life = full ? 9 : this.born === null ? 0 : t - this.born;
      const drop = this.front ? scrollY * 0.45 : 0;
      const orbY = this.orbY + (1 - ease(life / 1.8)) * this.orbR * 2.6 + (calm ? 0 : drop), { orbX, orbR } = this;
      const horizon = floor(this.sea / ch);
      if (this.sky) ctx.drawImage(this.sky, 0, 0); else { ctx.fillStyle = pal.sky; ctx.fillRect(0, 0, this.back.width, this.back.height); }

      this.rings = this.rings.filter(k => t - k.t < k.life);
      const beam = this.night ? sin(t * 0.32) * 0.95 : 0;
      const lampX = (this.towerX + 2.5) * cw, lampY = (horizon - 7.5) * ch;
      const beamSide = cos(t * 0.16) > 0 ? 1 : -1;

      // Sky: dust by day, three depths of stars at night. The cursor stirs up shell characters.
      const m = this.mouse;
      for (let r = 0; r <= horizon; r++) for (let c = 0; c < cols; c++) {
        if (quiet[r * cols + c]) continue;
        const n = hash(c, r);
        if (m && abs(m.x - c * cw) < 120) {
          const dx = c * cw - m.x, dy = r * ch - m.y, q = sqrt(dx * dx + dy * dy);
          if (q < 116 && hash(c + floor(t * 7), r) > 0.3 + q / 170) { this.at(NEAR[floor(hash(c, r + floor(t * 5)) * NEAR.length)], pal.near, c, r); continue; }
        }
        if (this.night) {
          if (n > 0.045) continue;
          const tw = sin(t * (0.6 + n * 40) + n * 900);
          this.at(n < 0.006 ? (tw > 0.2 ? '✶' : '+') : n < 0.018 ? (tw > 0 ? '+' : '·') : '·', n < 0.018 ? (tw > -0.3 ? '#f6eaff' : '#a48bd8') : pal.dust, c, r);
        } else if (this.sky) {
          if (n < 0.13 && (n > 0.05 || sin(t * 1.3 + n * 900) > -0.4)) this.at(".'+·*"[floor(n * 700) % 5], pal.dusts[this.band[r * cols + c]], c, r);
        } else if (n < 0.05) this.at(".'+·"[floor(n * 80)], pal.dust, c, r);
      }

      // Sun or moon, one bar per column like a block graph.
      const oc0 = max(0, floor((orbX - orbR) / cw)), oc1 = min(cols - 1, Math.ceil((orbX + orbR) / cw));
      for (let c = oc0; c <= oc1; c++) {
        const dx = (c + 0.5) * cw - orbX, half = sqrt(max(0, orbR * orbR - dx * dx));
        if (half < ch * 0.6) continue;
        ctx.fillStyle = pal.orb; ctx.fillRect(c * pw, round((orbY - half) * d), pw, round(half * 2 * d));
        for (let r = Math.ceil((orbY - half) / ch); (r + 1) * ch < orbY + half && r <= horizon + 1; r++) {
          const dy = (r + 0.5) * ch - orbY, lit = (dx * 0.7 + dy) / orbR, n = hash(c - oc0 + 300, r - floor(orbY / ch));
          if (this.night) {
            const u = dx / orbR, v = dy / orbR;
            const crater = [[-0.35, -0.3, 0.24], [0.3, 0.1, 0.3], [-0.2, 0.45, 0.17], [0.42, -0.5, 0.14]].some(([a, b, s]) => (u - a) ** 2 + (v - b) ** 2 < s * s);
            if (crater) this.at(n < 0.5 ? 'o' : '%', pal.orbInk[1], c, r); else if (lit + n * 0.5 > 0.35) this.at(':', pal.orbInk[lit > 0.7 ? 2 : 0], c, r); else if (n < 0.2) this.at('.', pal.orbInk[0], c, r);
          } else {
            const s = lit + sin(t * 0.9 + c * 0.5 + r) * 0.18;
            this.at(s > 0.75 ? '#' : s > 0.35 ? '*' : s > -0.1 ? '+' : s > -0.6 ? '=' : '-', pal.orbInk[s > 0.55 ? 2 : s > -0.2 ? 1 : 0], c, r);
          }
        }
      }

      // Clouds
      (this.w < 700 ? [[0.04, 0.03, 0.8, 0.2], [0.95, 0.09, 0.7, 0.15]] : [[0.1, 0.24, 1, 0.2], [0.88, 0.33, 1.25, 0.14], [0.76, 0.1, 0.7, 0.25], [0.02, 0.52, 0.7, 0.17]]).forEach(([x, y, s, v], i) => {
        const cx = x * cols + sin(t * v + i * 2) * 5, cy = y * this.sea / ch, wide = 12 * s;
        const inside = (c, r) => [[0, 0, 11, 1.7], [-3, -1.6, 4.6, 2.3], [3.4, -2.1, 5.2, 3]].some(([a, b, p, q]) => ((c - cx - a * s) / (p * s)) ** 2 + ((r - cy - b * s) / (q * s)) ** 2 < 1);
        for (let r = max(0, floor(cy - 6 * s)); r < min(horizon, cy + 3 * s); r++) for (let c = max(0, floor(cx - wide)); c < min(cols, cx + wide); c++) {
          if (!inside(c, r)) continue;
          this.cell(pal.cloud, c, r);
          if (quiet[r * cols + c]) continue;
          const under = !inside(c, r + 1), n = hash(c - floor(cx) + i * 50, r);
          if (under) this.at('~', pal.cloudInk, c, r); else if (!inside(c - 1, r)) this.at('(', pal.cloudInk, c, r); else if (!inside(c + 1, r)) this.at(')', pal.cloudInk, c, r); else if (n < 0.3) this.at(n < 0.15 ? '.' : ':', pal.cloudInk, c, r);
        }
      });

      if (pal === SKIES.privacy) {
        this.cove(horizon);
      } else if (pal === SKIES.terms) {
        this.pier(horizon);
      } else if (this.night && !(this.strip && this.w < 900)) {
        // Lighthouse beam
        const a = beamSide > 0 ? beam * 0.35 - 0.12 : PI - beam * 0.35 + 0.12, L = this.w * 0.75;
        ctx.save(); ctx.scale(d, d);
        const glow = ctx.createLinearGradient(lampX, lampY, lampX + cos(a) * L, lampY + sin(a) * L);
        glow.addColorStop(0, 'rgb(255 226 160 / .34)'); glow.addColorStop(1, 'rgb(255 226 160 / 0)');
        ctx.fillStyle = glow; ctx.beginPath(); ctx.moveTo(lampX, lampY); ctx.lineTo(lampX + cos(a - 0.075) * L, lampY + sin(a - 0.075) * L); ctx.lineTo(lampX + cos(a + 0.075) * L, lampY + sin(a + 0.075) * L); ctx.fill(); ctx.restore();
        this.shots = this.shots.filter(s => t - s.t < 1.1);
        if (!full && hash(floor(t / 7), 5) > 0.5 && this.lucky !== floor(t / 7)) { this.lucky = floor(t / 7); this.shoot((0.2 + hash(this.lucky, 9) * 0.6) * this.w, this.h * 0.08); }
        for (const s of this.shots) for (let k = 0; k < 9; k++) {
          const p = (t - s.t) * 38 - k, c = floor(s.x / cw + p * s.dir), r = floor(s.y / ch + p * 0.32);
          if (p > 0 && r < horizon && !quiet[r * cols + c]) this.at(k ? (k < 4 ? '=' : '-') : '*', k < 3 ? '#ffffff' : k < 6 ? '#b79bf0' : '#6b55a3', c, r);
        }
        // Racks on the skyline
        const racks = this.front || this.strip ? [] : this.w < 700 ? [[0.34, 3], [0.46, 5], [0.58, 2]] : [[0.36, 3], [0.405, 5], [0.45, 2], [0.53, 4], [0.575, 6], [0.62, 3], [0.68, 2]];
        racks.forEach(([x, tall], i) => {
          const c = floor(x * cols), top = horizon - tall;
          this.cell('#0f0822', c, top, 6, tall + 2);
          this.text(['______'], '#5b4394', c, top - 1);
          for (let r = top; r <= horizon + 1; r++) {
            this.at('|', '#5b4394', c, r); this.at('|', '#5b4394', c + 5, r);
            const on = hash(i * 31 + r, floor(t * (1 + hash(i, r) * 3))) > 0.35;
            this.at('•', on ? (hash(i, r + 4) > 0.86 ? '#ff9d83' : '#8fe8cf') : '#3a2a66', c + 1, r);
            this.text(['=='], '#4a367d', c + 3, r);
          }
        });
        // Lighthouse
        const L0 = this.towerX, y0 = horizon - 8;
        this.cell('#f6eaff', L0 + 1, y0 + 2, 4, 9); this.cell('#ff7352', L0 + 1, y0 + 4, 4, 2); this.cell('#ff7352', L0 + 1, y0 + 8, 4, 2);
        this.cell('#ffd23f', L0 + 2, y0, 2, 1); this.cell('#25103f', L0 + 1, y0 + 1, 4, 1);
        this.text([' /^^\\', ' |##|', ' ===='], '#d9c6ff', L0, y0 - 1); this.text(['[]'], '#25103f', L0 + 2, y0 + 6);
      } else if (!this.night) {
        if (this.front && this.w >= 900) {
          // A small island with two palms
          const x = cols - 24, y = horizon;
          [[5, 9], [2, 16], [0, 21]].forEach(([a, b], j) => { this.cell(j < 2 ? '#178f88' : '#f9cf7c', x + a, y - 2 + j, b); this.text([(j < 2 ? '^"^^' : '.:..').repeat(6).slice(0, b)], j < 2 ? '#3fc4b6' : '#dba74b', x + a, y - 2 + j); });
          const sway = sin(t * 0.8) > 0 ? 1 : 0;
          for (const [px, tall] of [[5, 6], [14, 4]]) {
            for (let k = 0; k < tall; k++) { this.cell('#4b2a80', x + px, y - 3 - k); this.at('=', '#7d55bd', x + px, y - 3 - k); }
            const top = y - 3 - tall;
            // Fronds: offset from the trunk, row, length
            for (const [a, b, n] of [[-2, -1, 5], [-4, 0, 4], [1, 0, 4], [-5, 1, 2], [4, 1, 2]]) {
              const c = x + px + a + (b < 1 ? sway : 0);
              this.cell('#12817b', c, top + b, n); this.text([(a < 0 ? '////' : '\\\\\\\\').slice(0, n)], '#3fc4b6', c, top + b);
            }
          }
        }
        // Gulls and a boat
        for (let i = 0; i < 4; i++) {
          const c = floor((i * 0.27 * cols + t * (1.6 + i * 0.3)) % (cols + 12)) - 6, r = floor((0.16 + 0.17 * i) * this.sea / ch + sin(t * 0.7 + i * 2));
          if (c >= 0 && c < cols - 3 && !quiet[r * cols + c] && !quiet[r * cols + c + 2]) this.text([sin(t * 5 + i * 2) > 0 ? '\\v/' : '-v-'], '#5a3f8f', c, r);
        }
        const b = floor((cols * 0.66 + t * 0.35) % (cols + 20)) - 10, bob = sin(t * 0.9) > 0.6 ? 1 : 0, y = horizon - 5 + bob;
        [1, 2, 3].forEach((n, j) => this.cell('#ffffff', b + 4, y + j, n + 1));
        this.text(['   |', '   |\\', '   | \\', '   |__\\'], '#25103f', b, y);
        this.cell(this.front ? '#ffd23f' : '#ff7352', b + 1, y + 4, 8); this.text(['\\______/'], '#25103f', b + 1, y + 4);
      }

      // Sea and sand, column by column.
      const wash = 0.5 + 0.5 * sin(t * 0.55), H = this.back.height;
      for (let c = 0; c < cols; c++) {
        const x = c * cw, tops = this.tops.map((y, k) => y + sin(c * (0.115 - k * 0.012) + t * (0.7 + k * 0.22) * (k % 2 ? -1 : 1) + k * 2) * (7 + k * 2.5) + sin(c * 0.043 + t * 0.4 + k) * 4);
        const dry = this.sandTop(x) + 6 * sin(c * 0.09 + t * 0.3), edge = dry + wash * ch * 1.7 - ch * 0.4, wetEnd = dry + ch * 2.1;
        for (let k = 0; k < 3; k++) { ctx.fillStyle = pal.sea[k]; ctx.fillRect(c * pw, round(tops[k] * d / 2) * 2, pw, H); }
        ctx.fillStyle = pal.wet; ctx.fillRect(c * pw, round(edge * d), pw, H);
        ctx.fillStyle = pal.sand; ctx.fillRect(c * pw, round(max(edge, wetEnd) * d), pw, H);
        for (let r = max(0, floor(tops[0] / ch)); r < rows; r++) {
          const y = r * ch;
          if (y + ch > edge) { if (y > max(edge, wetEnd)) this.grains(ctx, c, r, pal.grain, 2); else if (y <= edge) this.at(hash(c, floor(t * 2)) > 0.3 ? '≈' : '~', pal.foam, c, r); continue; }
          if (y < tops[0]) continue;
          const k = y >= tops[2] ? 2 : y >= tops[1] ? 1 : 0;
          let v = sin(c * 0.21 + t * 1.1 + r * 1.3) + sin(c * 0.087 - t * 0.8 + r * 0.7) * 0.9, ring = 0;
          for (const s of this.rings) {
            const age = t - s.t, dx = x - s.x, dy = (y - s.y) * 2.1, reach = age * s.speed;
            if (abs(dx) > reach + 40 || abs(dy) > reach + 40) continue;
            const off = (sqrt(dx * dx + dy * dy) - reach) / s.width;
            if (abs(off) < 2) ring += s.a * (1 - age / s.life) * Math.exp(-off * off);
          }
          v += ring * 2;
          const away = abs(x - orbX), deep = (y - this.sea) / (this.shore - this.sea), path = orbR * (0.35 + deep * 0.75);
          const crest = y - tops[k] < ch * 0.9 && sin(c * 0.115 + t * 0.7 + k * 2) < -0.15;
          let glyph, color;
          if (ring > 0.42) { glyph = ring > 0.75 ? '≈' : '~'; color = pal.foam; }
          else if (crest && hash(c, r + k) > 0.25) { glyph = '~'; color = pal.foam; }
          else if (away < path && hash(c + floor(t * 1.6), r) > 0.35 + away / path * 0.5) { glyph = v > 0 ? '=' : '-'; color = pal.glint[away < path * 0.5 ? 0 : 1]; }
          else if (v > 1.15) { glyph = '≈'; color = pal.ink[k][1]; }
          else if (v > 0.45) { glyph = '~'; color = pal.ink[k][1]; }
          else if (v > -0.35) { glyph = '-'; color = pal.ink[k][0]; }
          else if (v > -1.1) { glyph = '_'; color = pal.ink[k][0]; }
          else continue;
          this.at(glyph, color, c, r);
        }
      }
      this.frames++;
      const ms = performance.now() - began;
      this.cost = this.cost ? this.cost * 0.92 + ms * 0.08 : ms;
    }

    wake() { if (!this.running && !calm) { this.running = true; this.last = 0; requestAnimationFrame(n => this.loop(n)); } }
    loop(now) {
      if (!this.visible || still || document.hidden) { this.running = false; return; }
      requestAnimationFrame(n => this.loop(n));
      if (!this.last) this.last = now - 42;
      const dt = now - this.last;
      if (dt < 40) return;
      this.last = now; this.t += min(dt, 120) / 1000;
      this.draw();
      // Slow device: fewer, larger characters.
      if (this.frames > 30 && this.cost > 16 && this.zoom < 1.6) { this.zoom *= 1.25; this.frames = 0; this.cost = 0; this.fit(); }
    }

    ring(x, y, a, speed, life, width) { this.rings.push({ x, y, a, speed, life, width, t: this.t }); if (this.rings.length > 9) this.rings.shift(); }
    shoot(x, y) { this.shots.push({ x, y, t: this.t, dir: x > this.w / 2 ? -1 : 1 }); }
    listen() {
      if (calm) return;
      const spot = e => { const r = this.el.getBoundingClientRect(); return { x: e.clientX - r.left, y: e.clientY - r.top }; };
      let was = null;
      this.el.addEventListener('pointermove', e => {
        if (e.pointerType === 'touch') return;
        const p = spot(e);
        this.mouse = p;
        if (p.y > this.sea && (!was || Math.hypot(p.x - was.x, p.y - was.y) > 34)) { this.ring(p.x, p.y, 0.62, 90, 1.3, 16); was = p; }
      }, { passive: true });
      this.el.addEventListener('pointerleave', () => { this.mouse = null; });
      this.el.addEventListener('click', e => {
        if (still || e.target.closest('a, button')) return;
        const p = spot(e);
        if (this.night && Math.hypot(p.x - this.orbX, p.y - this.orbY) < this.orbR) this.el.dispatchEvent(new CustomEvent('moon'));
        else if (p.y > this.sea) { this.ring(p.x, p.y, 1.5, 190, 2.6, 24); this.ring(p.x, p.y, 1, 110, 2.4, 18); }
        else if (this.night) this.shoot(p.x, p.y);
      });
    }
  }

  const start = () => {
    const scenes = window.scenes = [...document.querySelectorAll('.hero, .shore, .night')].map(s => new Scene(s, s.matches('.night, [data-night]')));
    const buttons = [...document.querySelectorAll('.still')];
    const label = () => buttons.forEach(b => { b.setAttribute('aria-label', still ? 'Play background' : 'Pause background'); b.classList.toggle('off', still); });
    if (!calm) buttons.forEach(b => {
      b.hidden = false;
      b.addEventListener('click', () => { still = !still; store.set(still); label(); scenes.forEach(s => (still ? s.draw() : s.wake())); });
    });
    label();
    document.addEventListener('visibilitychange', () => scenes.forEach(s => s.wake()));
  };
  document.fonts.load('700 16px "JetBrains Mono"', '~≈').then(start, start);
})();
