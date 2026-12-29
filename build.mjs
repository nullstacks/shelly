// Refreshes the saved copies inside the documentation and policy pages.
// Run before publishing: node site/build.mjs
import { readFileSync as read, writeFileSync as write } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const here = p => fileURLToPath(new URL(p, import.meta.url)), text = p => read(here(p), 'utf8').replace(/\r\n/g, '\n');
// Load as plain scripts, the way the pages do.
for (const f of ['vendor/marked.umd.js', 'render.js']) vm.runInThisContext(text(f), { filename: f });
const D = globalThis.ShellyDocs;
const guide = text('../docs/GUIDE.md'), log = text('../CHANGELOG.md'), policy = text('../SECURITY.md');

let releases;
try {
  const r = await fetch('https://api.github.com/repos/nullstacks/shelly/releases?per_page=100&v=' + encodeURIComponent(log.match(/^# Shelly ([\d.]+)/)?.[1] || ''), { headers: { 'User-Agent': 'docs-build' } });
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  releases = D.slim(await r.json());
} catch (e) {
  releases = JSON.parse(text('changelog.html').match(/id="saved">(.*?)<\/script>/s)[1]).releases;
  console.warn(`Kept the saved release details (${e.message}).`);
}
const icon = n => text(`../icons/ui/${n}.svg`).trim().replace(/<svg[^>]*>/, m => m.replace(/ (width|height|xmlns)="[^"]*"/g, '').replace('<svg', '<svg class="i" aria-hidden="true"'));
const date = new Date().toISOString(), json = o => JSON.stringify(o).replace(/</g, '\\u003c');
const g = D.guide(guide), c = D.changelog(log, releases), s = D.security(policy, guide);

const page = ({ file, title, head, about, crab, size, night, main, saved, extra = '' }) => write(here(file), `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${title} · Shelly</title>
<meta name="description" content="${about}">
<link rel="canonical" href="https://nullstacks.github.io/shelly/${file}">
<meta property="og:url" content="https://nullstacks.github.io/shelly/${file}">
<meta property="og:image" content="https://nullstacks.github.io/shelly/assets/preview.png">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="Shelly: your servers, in your pocket">
<meta name="twitter:card" content="summary_large_image">
<meta property="og:title" content="${title} · Shelly">
<meta property="og:description" content="${about}">
<link rel="icon" href="assets/shelly-logo.svg" type="image/svg+xml">
<link rel="preload" href="assets/fonts/gabarito-latin.woff2" as="font" type="font/woff2" crossorigin>
<link rel="preload" href="assets/fonts/jetbrainsmono.woff2" as="font" type="font/woff2" crossorigin>
<script>document.documentElement.classList.add("js")</script>
<link rel="stylesheet" href="site.css">
<link rel="stylesheet" href="docs.css">
<script src="scene.js" defer></script>
<script src="common.js" defer></script>
<script src="vendor/marked.umd.js" defer></script>
<script src="vendor/purify.min.js" defer></script>
<script src="render.js" defer></script>
<script src="docs.js" defer></script>
</head>
<body class="docs ${file.replace('.html', '')}">
<!-- Made by build.mjs. Edit that file or the Markdown, not this page. -->
<a class="skip" href="#main">Skip to content</a>
<header class="bar">
  <a class="brand" href="index.html"><img src="assets/shelly-logo.svg" alt="" width="32" height="32"><span>Shelly</span></a>
  <nav aria-label="Main">
${[['guide.html', 'Guide'], ['changelog.html', 'Changelog'], ['security.html', 'Security']].map(([h, n]) => `    <a href="${h}"${h === file ? ' aria-current="page"' : ''}>${n}</a>`).join('\n')}
  </nav>
  <a class="btn small" href="https://github.com/nullstacks/shelly/releases/latest">Download</a>
</header>
<section class="shore" data-sky="${['privacy.html', 'terms.html'].includes(file) ? 'guide' : file.replace('.html', '')}"${night ? ' data-night' : ''}>
  <div class="scene" aria-hidden="true"></div>
  <div class="shore-copy">
    <h1>${head}</h1>
    <p>${about}</p>
${extra}  </div>
  <img class="shore-crab" src="assets/crab/${crab}.webp" width="${size[0]}" height="${size[1]}" alt="">
  <button class="still" type="button" hidden aria-label="Pause background">${icon('Pause')}${icon('PlayArrow')}</button>
</section>
${main}
<footer>
  <a class="brand" href="index.html"><img src="assets/shelly-logo-dark.svg" alt="" width="32" height="32">Shelly</a>
  <nav aria-label="Footer">
    <a href="guide.html">User guide</a>
    <a href="changelog.html">Changelog</a>
    <a href="security.html">Security</a>
    <a href="privacy.html">Privacy Policy</a>
    <a href="terms.html">Terms of Use</a>
    <a href="https://github.com/nullstacks/shelly">GitHub</a>
    <a href="https://github.com/nullstacks/shelly/issues/new/choose">Report a bug</a>
  </nav>
</footer>
<div class="pop" id="pop" role="status"></div>
<script type="application/json" id="saved">${json(saved)}</script>
</body>
</html>
`);

const status = src => `<p class="sync" id="sync"><span id="sync-text" role="status">Saved copy from ${D.day(date)}</span> <a href="https://github.com/nullstacks/shelly/blob/main/${src}">See the source</a></p>`;
const search = (label, hint) => `<div class="find js-only"><label for="find">${label}</label><div class="find-box">${icon('Search')}<input id="find" type="search" autocomplete="off" spellcheck="false" placeholder="${hint}"><kbd aria-hidden="true">/</kbd></div><p id="found" role="status"></p></div>`;

page({
  file: 'guide.html', title: 'User guide', head: 'User guide', crab: 'files', size: [128, 120],
  about: 'Every part of Shelly, with pictures. Look something up, or read it from the top.',
  main: `<main id="main" class="read">
<aside class="side"><details class="toc" open><summary>Contents${icon('ExpandMore')}</summary><ol id="toc">${g.toc}</ol></details></aside>
<div class="column">${search('Search the guide', 'Try tmux, backup or tunnels')}${status('docs/GUIDE.md')}<div class="prose" id="content">${g.body}</div><p class="none" id="none" hidden>Nothing in the guide matches that. Try a shorter word.</p></div>
</main>`,
  saved: { date, md: { 'docs/GUIDE.md': guide } },
});
page({
  file: 'changelog.html', title: 'Changelog', head: 'What’s new', crab: 'recent', size: [297, 276],
  about: 'Every change to Shelly, newest first.',
  main: `<main id="main" class="read">
<aside class="side"><details class="toc" open><summary>Versions${icon('ExpandMore')}</summary><ol id="toc">${c.toc}</ol></details></aside>
<div class="column">${search('Search every version', 'Try files, AI or keyboard')}<div class="kinds js-only" id="kinds" role="group" aria-label="Show">${['All', 'Added', 'Changed', 'Fixed', 'Removed'].map((k, i) => `<button type="button" data-kind="${i ? k.toLowerCase() : ''}" aria-pressed="${!i}">${k}</button>`).join('')}</div>${status('CHANGELOG.md')}<div class="prose" id="content">${c.body}</div><p class="none" id="none" hidden>No change matches that.</p></div>
</main>`,
  saved: { date, md: { 'CHANGELOG.md': log }, releases },
});
page({
  file: 'security.html', title: 'Security', head: 'Security', crab: 'access', size: [290, 269], night: true,
  about: 'How to report a problem, check a download and see what Shelly protects.',
  extra: '    <a class="btn pale" href="https://github.com/nullstacks/shelly/security/advisories/new">Report a problem privately</a>\n',
  main: `<main id="main" class="safe">
<div class="safe-in">${status('SECURITY.md')}<div class="prose cards" id="content">${s.body}</div></div>
<section class="check" id="check"><div class="safe-in">
  <h2>Check your download</h2>
  <p>Choose the APK you downloaded. This page works out its SHA-256 and compares it with every version published on GitHub. The file stays on your device.</p>
  <div class="js-only"><input id="apk" type="file" accept=".apk,application/vnd.android.package-archive"><label for="apk" id="drop">${icon('FileUpload')}<span>Choose an APK</span><small>or drop it here</small></label></div>
  <div id="result" role="status"></div>
  <noscript><p>This check needs JavaScript. You can compare the checksum yourself with the one on the <a href="https://github.com/nullstacks/shelly/releases">releases page</a>.</p></noscript>
  <p class="aside">A matching checksum means the file is the one published on GitHub. The signing fingerprint above answers a different question: who signed it.</p>
</div></section>
<section class="safe-in keeps"><h2>What Shelly protects</h2><div class="prose" id="data">${s.data}</div><p><a href="guide.html#data-and-security">Read this in the guide</a></p></section>
</main>`,
  saved: { date, md: { 'SECURITY.md': policy, 'docs/GUIDE.md': guide }, releases },
});
for (const [name, title, about, crab, size] of [
  ['privacy', 'Privacy Policy', 'What stays on your device and what you share when you connect.', 'access', [290, 269]],
  ['terms', 'Terms of Use', 'Using Shelly, connecting to hosts and sharing the software.', 'about', [396, 388]],
]) {
  const source = name.toUpperCase() + '.md', policyText = text('../' + source);
  const doc = D.guide(policyText);
  page({
    file: name + '.html', title, head: title, about, crab, size,
    main: `<main id="main" class="read">
<aside class="side"><details class="toc" open><summary>Contents${icon('ExpandMore')}</summary><ol id="toc">${doc.toc}</ol></details></aside>
<div class="column">${status(source)}<div class="prose" id="content">${doc.body}</div></div>
</main>`,
    saved: { date, md: { [source]: policyText } },
  });
}
console.log(`Saved the guide, ${releases.length} releases and the security, privacy and terms pages.`);
