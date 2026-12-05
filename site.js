/* Shelly site — interaction. No framework, no network calls. */
(function () {
  "use strict";

  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  /* ------------------------------------------------ mobile sheet */
  var menuBtn = document.getElementById("menuBtn");
  var sheet = document.getElementById("sheet");
  if (menuBtn && sheet) {
    var setMenu = function (open) {
      menuBtn.setAttribute("aria-expanded", String(open));
      sheet.classList.toggle("is-open", open);
    };
    menuBtn.addEventListener("click", function (e) {
      e.stopPropagation();
      setMenu(menuBtn.getAttribute("aria-expanded") !== "true");
    });
    sheet.addEventListener("click", function (e) {
      if (e.target.closest("a")) setMenu(false);
    });
    document.addEventListener("pointerdown", function (e) {
      if (!sheet.contains(e.target) && !menuBtn.contains(e.target)) setMenu(false);
    });
    document.addEventListener("keydown", function (e) {
      if (e.key === "Escape" && menuBtn.getAttribute("aria-expanded") === "true") {
        setMenu(false);
        menuBtn.focus();
      }
    });
    window.addEventListener("resize", function () {
      if (window.innerWidth > 760) setMenu(false);
    });
  }

  /* ------------------------------------------------ download menu */
  var dlBtn = document.getElementById("dlMore");
  var dlMenu = document.getElementById("dlMenu");
  if (dlBtn && dlMenu) {
    var setDl = function (open) {
      dlBtn.setAttribute("aria-expanded", String(open));
      dlMenu.classList.toggle("is-open", open);
    };
    dlBtn.addEventListener("click", function (e) {
      e.stopPropagation();
      setDl(dlBtn.getAttribute("aria-expanded") !== "true");
    });
    document.addEventListener("pointerdown", function (e) {
      if (!dlMenu.contains(e.target) && !dlBtn.contains(e.target)) setDl(false);
    });
    document.addEventListener("keydown", function (e) {
      if (e.key === "Escape" && dlBtn.getAttribute("aria-expanded") === "true") {
        setDl(false);
        dlBtn.focus();
      }
    });
    dlMenu.addEventListener("click", function (e) {
      if (e.target.closest("a")) setDl(false);
    });
  }

  /* ------------------------------------------------ screen tour */
  var SCREENS = [
    {
      label: "connections",
      img: "assets/shots/connections.png",
      alt: "Connections screen: Quick connect field, an open Dev box session, and one recent host",
      title: "one field to connect",
      body:
        "Paste <code>ssh user@server.example -p 22</code> into Quick connect, confirm the fingerprint your administrator gave you, and you are in. Saved hosts keep their own jump host, keepalive and startup command.",
      list: [
        ["ic-key", "<b>Quick connect</b> parses a full ssh command, including the port."],
        ["ic-lock", "<b>Fingerprint check</b> before the first prompt, every time."],
        ["ic-folder", "<b>Open sessions</b> stay reachable from the top of the screen."]
      ]
    },
    {
      label: "terminal",
      img: "assets/shots/terminal.png",
      alt: "Terminal screen: a live shell on Dev box with a host pill, command output and the extra-keys row",
      title: "a tab per host",
      body:
        "Switch between live shells with terminal tabs, keep them running in the background, and reach Tab, Ctrl and the arrows without folding the keyboard away.",
      list: [
        ["ic-terminal", "<b>Tabs</b> keep several hosts a swipe apart."],
        ["ic-clock", "<b>Background sessions</b> survive leaving the app until you end them."],
        ["ic-key", "<b>More keys</b> adds Esc, Alt, Home, End, Page Up and Page Down."]
      ]
    },
    {
      label: "file browser",
      img: "assets/shots/sftp.png",
      alt: "File browser: /srv/devbox listing with sizes, permissions and dates, plus an upload button",
      title: "look before you download",
      body:
        "Search the current folder, sort by name or size, hide dotfiles and pull down to refresh. Tap a file to preview text, code, logs or images without transferring it.",
      list: [
        ["ic-folder", "<b>Preview</b> opens text, code, logs and images in place."],
        ["ic-pencil", "<b>Edit</b> writes a text file straight back to the server."],
        ["ic-box", "<b>Transfers</b> show progress and can be cancelled."]
      ]
    },
    {
      label: "command history",
      img: "assets/shots/history.png",
      alt: "Command history for Dev box, grouped by day with search and a host filter",
      title: "the command you ran last week",
      body:
        "Every command you run is grouped by day with search and a host filter. Copy it, save it as a snippet, or run it again from Terminal actions → Run from history.",
      list: [
        ["ic-clock", "<b>Recorded as the shell ran it</b>, completions included."],
        ["ic-star", "<b>Save as snippet</b> from any history row."],
        ["ic-lock", "<b>Passwords are never saved</b>; the shell hides that input."]
      ]
    }
  ];

  var img = document.getElementById("shotImg");
  var label = document.getElementById("shotLabel");
  var title = document.getElementById("shotTitle");
  var body = document.getElementById("shotBody");
  var listEl = document.getElementById("shotList");
  var tabs = Array.prototype.slice.call(document.querySelectorAll(".tabs button"));
  var dots = Array.prototype.slice.call(document.querySelectorAll(".shot-dots i"));
  var panel = document.getElementById("panel");
  var current = 0;

  var cache = {};
  function preload(src) {
    if (!cache[src]) {
      var im = new Image();
      im.src = src;
      cache[src] = im;
    }
    return cache[src];
  }
  SCREENS.forEach(function (s) { preload(s.img); });

  /** Swap the shot only once the new file has decoded, so the pane never blanks. */
  function renderScreen(i, focusTab) {
    i = (i + SCREENS.length) % SCREENS.length;
    var s = SCREENS[i];
    current = i;
    if (img) {
      var next = preload(s.img);
      var apply = function () {
        img.src = s.img;
        img.alt = s.alt;
        img.style.opacity = "1";
      };
      if (next.complete && next.naturalWidth) {
        apply();
      } else {
        img.style.opacity = "0";
        next.onload = apply;
        next.onerror = apply;
      }
    }
    if (label) label.textContent = s.label;
    if (title) title.textContent = s.title;
    if (body) body.innerHTML = s.body;
    if (listEl) {
      listEl.innerHTML = s.list
        .map(function (row) {
          return '<li><img src="assets/art/' + row[0] + '.svg" alt=""><span>' + row[1] + "</span></li>";
        })
        .join("");
    }
    tabs.forEach(function (t, n) {
      t.setAttribute("aria-selected", String(n === i));
      t.tabIndex = n === i ? 0 : -1;
    });
    dots.forEach(function (d, n) {
      d.classList.toggle("on", n === i);
    });
    if (panel) panel.setAttribute("aria-labelledby", "tab-" + i);
    if (focusTab && tabs[i]) tabs[i].focus();
  }

  tabs.forEach(function (t, n) {
    t.addEventListener("click", function () {
      renderScreen(n, false);
    });
    t.addEventListener("keydown", function (e) {
      var d = e.key === "ArrowRight" ? 1 : e.key === "ArrowLeft" ? -1 : 0;
      if (d) {
        e.preventDefault();
        renderScreen(n + d, true);
      }
    });
  });
  var prev = document.getElementById("shotPrev");
  var next = document.getElementById("shotNext");
  if (prev) prev.addEventListener("click", function () { renderScreen(current - 1, false); });
  if (next) next.addEventListener("click", function () { renderScreen(current + 1, false); });

  /* ------------------------------------------------ terminal replay */
  var term = document.getElementById("term");
  var PROMPT = '<span class="pmt"><b>demo@devbox</b>:<span class="dir">~</span>$</span> ';
  var LINES = [
    { t: '<span class="pmt"><b>demo@devbox</b>:<span class="dir">~</span>$</span> pwd', keep: true },
    { t: "/srv/devbox" },
    { t: '<span class="pmt"><b>demo@devbox</b>:<span class="dir">~</span>$</span> ls', keep: true },
    { t: '<span class="dir">backups</span>  <span class="dir">logs</span>  <span class="exe">deploy.sh</span>' },
    { t: 'README.md  metrics.csv  app-release.tar.gz  topology.png' },
    { t: '<span class="pmt"><b>demo@devbox</b>:<span class="dir">~</span>$</span> git status --short', keep: true },
    { t: '<span class="warn"> M</span> deploy.sh' },
    { t: '<span class="warn">??</span> metrics.csv' },
    { t: '<span class="pmt"><b>demo@devbox</b>:<span class="dir">~</span>$</span> git log --oneline -3', keep: true },
    { t: '<span class="ok">9f3c2e1</span> Reload nginx after deploy' },
    { t: '<span class="ok">4b81d07</span> Keep five releases' },
    { t: '<span class="ok">e02a9c4</span> Add deploy script' }
  ];

  var running = false;
  function drawRest() {
    if (!term) return;
    term.innerHTML =
      LINES.map(function (l) {
        return '<div class="ln">' + l.t + "</div>";
      }).join("") + '<div class="ln">' + PROMPT + '<span class="caret" aria-hidden="true"></span></div>';
  }

  function replay() {
    if (!term || running) return;
    if (reduce) { drawRest(); return; }
    running = true;
    term.innerHTML = "";
    var i = 0;
    var step = function () {
      if (i >= LINES.length) {
        var live = document.createElement("div");
        live.className = "ln";
        live.innerHTML = PROMPT + '<span class="caret" aria-hidden="true"></span>';
        term.appendChild(live);
        running = false;
        return;
      }
      var d = document.createElement("div");
      d.className = "ln";
      d.innerHTML = LINES[i].t;
      d.style.opacity = "0";
      term.appendChild(d);
      requestAnimationFrame(function () { d.style.opacity = "1"; });
      term.scrollTop = term.scrollHeight;
      i++;
      window.setTimeout(step, LINES[i - 1].keep ? 260 : 130);
    };
    step();
  }

  if (term) {
    drawRest();
    var btn = document.getElementById("replay");
    if (btn) btn.addEventListener("click", replay);
    // reveal once, when it scrolls into view
    if ("IntersectionObserver" in window && !reduce) {
      var once = new IntersectionObserver(function (entries) {
        entries.forEach(function (en) {
          if (en.isIntersecting) {
            once.disconnect();
            replay();
          }
        });
      }, { threshold: 0.4 });
      once.observe(term);
    }
  }

  /* ------------------------------------------------ reveal on scroll */
  if ("IntersectionObserver" in window && !reduce) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (en.isIntersecting) {
          en.target.classList.add("in");
          io.unobserve(en.target);
        }
      });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.12 });
    document.querySelectorAll(".reveal").forEach(function (el) { io.observe(el); });
  } else {
    document.querySelectorAll(".reveal").forEach(function (el) { el.classList.add("in"); });
  }

  /* ------------------------------------------------ copy support in prose */
  document.querySelectorAll('a[href^="#"]').forEach(function (a) {
    a.addEventListener("click", function () {
      var id = a.getAttribute("href").slice(1);
      var t = id && document.getElementById(id);
      if (t && document.activeElement !== t) t.setAttribute("tabindex", "-1");
    });
  });
})();
