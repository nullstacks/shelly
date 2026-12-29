// Turns the Markdown files on GitHub into page content. The browser and build.mjs both use this file.
(root => {
  const REPO = 'https://github.com/nullstacks/shelly', RAW = 'https://raw.githubusercontent.com/nullstacks/shelly/main/';
  const PAGES = { 'docs/GUIDE.md': 'guide.html', 'CHANGELOG.md': 'changelog.html', 'SECURITY.md': 'security.html', 'PRIVACY.md': 'privacy.html', 'TERMS.md': 'terms.html' };
  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const plain = tokens => (tokens || []).map(t => (t.tokens ? plain(t.tokens) : t.type === 'html' ? '' : t.text ?? '')).join('')
    .replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;/g, "'");
  const slug = s => s.toLowerCase().trim().replace(/[^\p{L}\p{N}\s_-]/gu, '').replace(/\s/g, '-');

  // A path in the repo, seen from the folder of the file being shown.
  function resolve(href, dir) {
    if (/^[a-z][a-z\d+.-]*:/i.test(href)) return /^(https?|mailto):/i.test(href) ? href : '#';
    if (href.startsWith('#')) return href;
    const [path, hash] = href.split('#'), parts = dir ? dir.split('/') : [];
    for (const p of path.split('/')) { if (p === '..') parts.pop(); else if (p && p !== '.') parts.push(p); }
    const file = parts.join('/');
    if (file === 'README.md') return hash === 'get-started' ? 'index.html#start' : 'index.html';
    if (PAGES[file]) return PAGES[file] + (hash ? `#${hash}` : '');
    return /\.(png|webp|jpe?g|svg|gif)$/i.test(file) ? RAW + file : `${REPO}/blob/main/${file}${hash ? `#${hash}` : ''}`;
  }

  function writer(dir, prefix = '') {
    const used = new Map();
    const id = text => { const s = prefix + slug(text), n = used.get(s) || 0; used.set(s, n + 1); return n ? `${s}-${n}` : s; };
    const picture = html => {
      const a = n => (html.match(new RegExp(`\\b${n}="([^"]*)"`)) || [])[1] || '';
      return /^<img\b/i.test(html.trim()) && a('src') ? { src: resolve(a('src'), dir), alt: a('alt') } : null;
    };
    const shot = (p, label) => `<figure class="shot"><a href="${esc(p.src)}"><img src="${esc(p.src)}" alt="${esc(p.alt)}" width="585" height="1266" loading="lazy"></a>${label ? `<figcaption>${label}</figcaption>` : ''}</figure>`;
    const md = new root.marked.Marked({
      renderer: {
        heading({ tokens, depth }) {
          const text = plain(tokens), a = id(text);
          return `<h${depth} id="${esc(a)}">${this.parser.parseInline(tokens)}<a class="anchor" href="#${esc(a)}" aria-label="Link to ${esc(text)}">#</a></h${depth}>\n`;
        },
        strong({ tokens, text }) {
          const inner = this.parser.parseInline(tokens);
          return text.includes('→') ? `<strong class="path">${inner.split(/\s*→\s*/).map(p => `<span>${p}</span>`).join('<i> → </i>')}</strong>` : `<strong>${inner}</strong>`;
        },
        link({ href, tokens }) { return `<a href="${esc(resolve(href, dir))}">${this.parser.parseInline(tokens)}</a>`; },
        image({ href, text }) { return shot({ src: resolve(href, dir), alt: text }); },
        html({ text }) { const p = picture(text); return p ? shot(p) : esc(text); },
        code({ text }) { return `<pre><code>${esc(text)}</code></pre>\n`; },
        paragraph({ tokens }) {
          const real = tokens.filter(t => t.raw.trim());
          if (real.length === 1 && real[0].type === 'html' && picture(real[0].text)) return `<div class="shots one">${shot(picture(real[0].text))}</div>\n`;
          return `<p>${this.parser.parseInline(tokens)}</p>\n`;
        },
        table({ header, rows }) {
          const pics = rows.map(r => r.map(c => (c.tokens.length === 1 && c.tokens[0].type === 'html' ? picture(c.tokens[0].text) : null)));
          if (pics.length && pics.every(r => r.every(Boolean))) {
            // The guide uses a second header row inside the same table shape for more screens.
            return `<div class="shots">${pics.map(r => r.map((p, i) => shot(p, this.parser.parseInline(header[i].tokens))).join('')).join('')}</div>\n`;
          }
          const row = (cells, tag) => `<tr>${cells.map(c => `<${tag}>${this.parser.parseInline(c.tokens)}</${tag}>`).join('')}</tr>`;
          return `<div class="table" tabindex="0" role="region" aria-label="Table"><table><thead>${row(header, 'th')}</thead><tbody>${rows.map(r => row(r, 'td')).join('')}</tbody></table></div>\n`;
        },
      },
    });
    return { id, html: tokens => md.parser(tokens), inline: tokens => md.Parser?.parseInline?.(tokens) ?? md.parser([{ type: 'text', tokens, text: plain(tokens) }]) };
  }

  const lex = md => root.marked.lexer(md.replace(/\r\n?/g, '\n'));
  function split(tokens, depth) {
    const parts = [{ head: null, body: [] }];
    for (const t of tokens) if (t.type === 'heading' && t.depth === depth) parts.push({ head: t, body: [] }); else parts.at(-1).body.push(t);
    return parts;
  }

  function guide(md) {
    const w = writer('docs'), [intro, ...parts] = split(lex(md), 2);
    const lead = w.html(intro.body.filter(t => !(t.type === 'heading' && t.depth === 1)));
    const shown = parts.filter(p => slug(plain(p.head.tokens)) !== 'contents');
    const names = shown.map(p => plain(p.head.tokens)), html = shown.map(p => w.html([p.head, ...p.body]));
    const ids = html.map(h => (h.match(/<h2 id="([^"]*)"/) || [])[1]);
    const step = (i, cls, word) => (names[i] === undefined || i < 0 ? '' : `<a class="${cls}" href="#${ids[i]}"><span>${word}</span> ${esc(names[i])}</a>`);
    return {
      toc: names.map((n, i) => `<li><a href="#${ids[i]}">${esc(n)}</a></li>`).join(''),
      body: `<div class="lead">${lead}</div>` + html.map((h, i) => `<section class="part">${h}<nav class="steps-nav" aria-label="After ${esc(names[i])}">${step(i - 1, 'prev', 'Previous')}${step(i + 1, 'next', 'Next')}</nav></section>`).join('\n'),
    };
  }

  const KINDS = [
    ['removed', /^(remov|drop|delet)/i], ['fixed', /^(fix|correct|resolv|prevent|repair|this update addresses)/i], ['added', /^(add|new\b|introduc|meet\b)/i],
    ['changed', /^(chang|redesign|replac|updat|align|improv|renam|mov|rework|moderni|simpl|smaller|larger|faster|rounded|matching|merge|make\b)/i],
  ];
  const kind = text => (KINDS.find(([, re]) => re.test(text.trim())) || [''])[0];
  const mb = n => `${(n / 1048576).toFixed(1)} MB`;
  const day = iso => new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' });

  // Only what the pages use from GitHub's release list.
  const slim = list => list.filter(r => !r.draft && !r.prerelease).map(r => {
    const a = (r.assets || []).find(x => /\.apk$/i.test(x.name)) || {};
    return { v: r.tag_name.replace(/^v/, ''), date: r.published_at, page: r.html_url, file: a.name, size: a.size, url: a.browser_download_url, sha: /^sha256:[\da-f]{64}$/i.test(a.digest || '') ? a.digest.slice(7).toLowerCase() : '' };
  });

  function changelog(md, releases = []) {
    const [before, ...parts] = split(lex(md), 1), toc = [];
    const body = parts.map((p, i) => {
      const title = plain(p.head.tokens), m = title.match(/^Shelly\s+(\d[\w.]*)\s*(?:·\s*(.*))?$/);
      const v = m ? m[1] : title, name = m ? m[2] || '' : '', id = m ? `v${v}` : slug(title), rel = releases.find(r => r.v === v);
      const w = writer('', `${id}-`);
      toc.push(`<li><a href="#${esc(id)}">${esc(v)}${name ? ` <span>${esc(name)}</span>` : ''}</a></li>`);
      const mark = tokens => tokens.map(t => (t.type === 'list' ? `<ul class="changes">${t.items.map(it => { const k = kind(plain(it.tokens)); return `<li${k ? ` data-kind="${k}"` : ''}>${k ? `<span class="tag">${k[0].toUpperCase() + k.slice(1)}</span>` : ''}${w.html(it.tokens)}</li>`; }).join('')}</ul>` : w.html([t]))).join('');
      const [top, ...subs] = split(p.body, 2);
      const inner = mark(top.body) + subs.map(s => (/^engineering/i.test(plain(s.head.tokens)) ? `<details class="eng"><summary>${esc(plain(s.head.tokens))}</summary>${mark(s.body)}</details>` : `<h3 id="${esc(w.id(plain(s.head.tokens)))}">${esc(plain(s.head.tokens))}</h3>${mark(s.body)}`)).join('');
      const when = rel ? `<time datetime="${esc(rel.date)}">${day(rel.date)}</time>` : '';
      const get = i || !rel || !rel.url ? '' : `<div class="get"><a class="btn" href="${esc(rel.url)}">Download ${esc(v)}</a><p>${esc(rel.file)}, ${mb(rel.size)}</p></div>`
        + (rel.sha ? `<div class="sum"><h3>SHA-256 checksum</h3><code data-copy="${rel.sha}">${rel.sha}</code><p><a href="security.html#check">Check your download</a></p></div>` : '');
      return `<article class="release${i ? '' : ' latest'}" id="${esc(id)}"><header><h2>${esc(v)}<a class="anchor" href="#${esc(id)}" aria-label="Link to ${esc(title)}">#</a></h2>${name ? `<p class="name">${esc(name)}</p>` : ''}<p class="when">${when}${rel && i ? ` <a href="${esc(rel.page)}">On GitHub</a>` : ''}</p></header><div class="notes">${inner}${get}</div></article>`;
    }).join('\n');
    return { toc: toc.join(''), body: writer('').html(before.body) + body };
  }

  function security(md, guideMd) {
    const w = writer(''), [intro, ...parts] = split(lex(md), 2);
    const key = p => slug(plain(p.head.tokens)), first = parts.findIndex(p => key(p).startsWith('report'));
    if (first > 0) parts.unshift(...parts.splice(first, 1));
    const body = `<div class="lead">${w.html(intro.body.filter(t => !(t.type === 'heading' && t.depth === 1)))}</div>` + parts.map(p => {
      const html = w.html([p.head, ...p.body]).replace(/<pre><code>([\da-f]{64})<\/code><\/pre>/gi, (_, f) => `<div class="finger"><code data-copy="${f}">${f.match(/.{4}/g).map(x => `<span>${x}</span>`).join('')}</code></div>`);
      return `<section class="card ${esc(key(p))}">${html}</section>`;
    }).join('\n');
    const data = guideMd && split(lex(guideMd), 2).find(p => p.head && slug(plain(p.head.tokens)) === 'data-and-security');
    return { body, data: data ? writer('docs').html(data.body) : '' };
  }

  root.ShellyDocs = { guide, changelog, security, slim, day, esc, RAW, REPO };
})(globalThis);
