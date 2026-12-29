(() => {
  const container = document.getElementById('terminal');
  const terminal = new Terminal({
    fontFamily: 'monospace', cursorBlink: false, scrollback: 3000, theme: { background: '#10151d', foreground: '#dfe9fa', cursor: '#8bd9ff' },
    linkHandler: { activate() {} }
  });
  const fit = new FitAddon.FitAddon();
  terminal.loadAddon(fit);
  terminal.open(container);
  let held = null;
  installTerminalTouchScroll(terminal, container, work => {
    held = '';
    try { work(); } finally {
      const data = held;
      held = null;
      // Each of these only has characters that are also single bytes.
      if (data) Shelly.binary(data);
    }
  });

  let modifier = '';
  function takeModifier() {
    const current = modifier;
    if (current) {
      modifier = '';
      Shelly.modifier('');
    }
    return current;
  }

  // Command history. On Enter, read the command line the shell actually shows, so tab completion,
  // history recall, and line editing are all reflected, and input the shell does not echo
  // (such as passwords) is never captured.
  let promptMark = null;  // Where typing started on the current command line: { marker, col }.
  let pasting = false;
  const promptEnd = /^.*?[$#%>❯»]\s+/;  // Fallback when typing began before Shelly saw the prompt.
  const terminalReport = /^\x1b(\[[\d;?>]*[Rcn]|\[[IO]|\])/;  // Replies the terminal sends on its own.

  function cursorRow() {
    const buffer = terminal.buffer.active;
    return buffer.baseY + buffer.cursorY;
  }

  function onCommandLine(mark) {
    if (!mark || mark.marker.isDisposed) return false;
    const buffer = terminal.buffer.active;
    for (let row = mark.marker.line + 1; row <= cursorRow(); row++) {
      if (!buffer.getLine(row)?.isWrapped) return false;
    }
    return true;
  }

  function markPrompt(col) {
    promptMark?.marker.dispose();
    const marker = terminal.registerMarker(0);
    promptMark = marker ? { marker, col } : null;
  }

  function noteTyping(data) {
    if (pasting || terminal.buffer.active.type === 'alternate' || terminalReport.test(data)) return;
    if (!onCommandLine(promptMark)) markPrompt(terminal.buffer.active.cursorX);
  }

  function readCommand(mark) {
    const buffer = terminal.buffer.active;
    let row = mark.marker.line;
    let text = '';
    for (let line = buffer.getLine(row); line; line = buffer.getLine(++row)) {
      const continues = buffer.getLine(row + 1)?.isWrapped === true;
      text += line.translateToString(!continues);
      if (!continues) break;
    }
    return mark.col >= 0 ? text.slice(mark.col) : text.replace(promptEnd, '');
  }

  function captureCommand() {
    if (pasting) return;
    if (terminal.buffer.active.type === 'alternate') {
      promptMark?.marker.dispose();
      promptMark = null;
      return;
    }
    if (!onCommandLine(promptMark)) markPrompt(-1);
    const mark = promptMark;
    promptMark = null;
    if (!mark) return;
    let attempts = 0;
    const finish = () => {
      if (mark.marker.isDisposed) return;
      const row = cursorRow();
      const echoed = row > mark.marker.line && !terminal.buffer.active.getLine(row)?.isWrapped;
      // Wait for the shell to echo the line and move past it, so a slow connection does not cut it short.
      if (!echoed && ++attempts < 14) {
        setTimeout(finish, 150);
        return;
      }
      const command = readCommand(mark);
      mark.marker.dispose();
      if (command.trim()) Shelly.command(command);
    };
    setTimeout(finish, 60);
  }

  function handleInput(data) {
    if (!/^[\r\n]+$/.test(data)) noteTyping(data);
    if (data.includes('\r')) captureCommand();
    if (modifier && data.length === 1) {
      if (takeModifier() === 'Ctrl') {
        const code = data.toUpperCase().charCodeAt(0);
        if (code === 63) data = '\x7f';
        else if (code >= 64 && code <= 95) data = String.fromCharCode(code & 31);
        else if (code === 32) data = '\x00';
      } else {
        data = '\x1b' + data;
      }
    }
    Shelly.input(data);
  }
  // Chromium on Android batches synthetic key events. Handle each non-composing
  // edit directly so xterm does not compare overlapping textarea snapshots.
  let androidEditKey = false;
  container.addEventListener('keydown', event => {
    androidEditKey = event.keyCode === 229 && !event.isComposing;
    if (androidEditKey) event.stopPropagation();
  }, true);

  function handleAndroidEdit(event) {
    if (!androidEditKey || event.isComposing) return;
    const edits = { deleteContentBackward: '\x7f', insertLineBreak: '\r', insertParagraph: '\r' };
    const data = event.inputType === 'insertText' ? event.data : edits[event.inputType];
    if (data == null) return;
    if (event.type === 'beforeinput' && !event.cancelable) return;
    event.preventDefault();
    event.stopPropagation();
    androidEditKey = false;
    handleInput(data);
  }
  container.addEventListener('beforeinput', handleAndroidEdit, true);
  container.addEventListener('input', handleAndroidEdit, true);
  terminal.onData(data => { if (held === null) handleInput(data); else held += data; });
  terminal.onBinary(data => { if (held === null) Shelly.binary(data); else held += data; });
  // Fit locally on each frame. Only report settled cell geometry to the remote PTY.
  let resizeTimer;
  terminal.onResize(() => {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(() => {
      Shelly.resize(terminal.cols, terminal.rows, container.clientWidth, container.clientHeight);
    }, 90);
  });
  let pendingFit = 0;
  let configuring = true;
  let minFontSize = 8, maxFontSize = 32;
  let pinch = null;
  const fitFontSize = size => Math.min(maxFontSize, Math.max(minFontSize, Math.round(size)));
  // Use the full width, with the same margin on both sides. The addon keeps 14 px free on the right for a scrollbar;
  // here a thin one lies in the margin instead. What is left of a column goes to both sides.
  const margin = 6;
  function fitScreen() {
    const size = fit.proposeDimensions();
    const cell = terminal._core._renderService.dimensions.css.cell.width;
    if (!size || !cell || isNaN(size.rows)) return;
    const width = document.documentElement.clientWidth;
    const cols = Math.max(2, Math.floor((width - 2 * margin) / cell));
    container.style.left = Math.max(0, (width - cols * cell) / 2) + 'px';
    if (cols !== terminal.cols || size.rows !== terminal.rows) {
      terminal._core._renderService.clear();
      terminal.resize(cols, size.rows);
    }
  }
  function scheduleFit() {
    if (configuring || pendingFit) return;
    pendingFit = requestAnimationFrame(() => {
      pendingFit = 0;
      if (!configuring) fitScreen();
    });
  }
  new ResizeObserver(scheduleFit).observe(container);
  window.addEventListener("resize", scheduleFit);

  // Keep a small read-only sample of the live screen for this tab's Sessions card.
  // Capture rendered cells (not input, escapes, links, or hidden scrollback).
  let previews = false, previewTimer = 0, lastPreviewAt = -250, lastPreview = '';
  function publishSessionPreview() {
    previewTimer = 0;
    if (!previews) return;
    const buffer = terminal.buffer.active;
    const lines = [];
    for (let row = buffer.baseY; row < buffer.baseY + terminal.rows; row++) {
      const line = buffer.getLine(row);
      if (line) lines.push(line.translateToString(true).slice(0, 100));
    }
    while (lines.length && !lines[lines.length - 1].trim()) lines.pop();
    const excerpt = lines.slice(-7).join('\n');
    if (excerpt !== lastPreview) {
      lastPreview = excerpt;
      lastPreviewAt = performance.now();
      Shelly.sessionPreview(excerpt);
    }
  }
  function scheduleSessionPreview() {
    if (!previews || previewTimer) return;
    const wait = 250 - (performance.now() - lastPreviewAt);
    if (wait <= 0) publishSessionPreview();
    else previewTimer = setTimeout(publishSessionPreview, wait);
  }
  window.shellySessionPreview = scheduleSessionPreview;
  terminal.onResize(scheduleSessionPreview);
  const loadedFonts = new Map();
  let configuration = 0;
  window.shellyConfigure = async (fontSize, theme, fontFile, min = 8, max = 32, sessionPreviews = false, blink = true) => {
    const version = ++configuration;
    configuring = true;
    terminal.options.cursorBlink = blink && !window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    terminal.options.theme = theme;
    document.body.style.backgroundColor = theme.background;
    let fontFamily = 'monospace';
    if (fontFile) {
      try {
        if (!loadedFonts.has(fontFile)) {
          const face = new FontFace('ShellyTerminal' + loadedFonts.size, 'url(' + fontFile + ')', { weight: '100 900' });
          loadedFonts.set(fontFile, face.load().then(font => {
            document.fonts.add(font);
            return font.family;
          }));
        }
        fontFamily = (await loadedFonts.get(fontFile)) + ', monospace';
      } catch {
        // Keep the terminal available if a bundled font fails to load.
      }
    }
    if (version !== configuration) return;
    if (Number.isFinite(min) && Number.isFinite(max) && min <= max) {
      minFontSize = min;
      maxFontSize = max;
    }
    // A late settings echo must not jump the text under an active pinch.
    if (!pinch) terminal.options.fontSize = fitFontSize(fontSize);
    terminal.options.fontFamily = fontFamily;
    previews = sessionPreviews === true;
    if (!previews) {
      clearTimeout(previewTimer);
      previewTimer = 0;
      lastPreview = '';
      lastPreviewAt = -250;
    }
    configuring = false;
    fitScreen();
    scheduleSessionPreview();
    Shelly.resize(terminal.cols, terminal.rows, container.clientWidth, container.clientHeight);
    Shelly.configured();
  };

  function decodeOutput(base64) {
    if (typeof Uint8Array.fromBase64 === 'function') return Uint8Array.fromBase64(base64);
    const decoded = atob(base64);
    const bytes = new Uint8Array(decoded.length);
    for (let index = 0; index < decoded.length; index++) bytes[index] = decoded.charCodeAt(index);
    return bytes;
  }

  window.shellyWrite = (base64, token, replay) => {
    const bytes = decodeOutput(base64);
    // Replayed device-status queries must not send replies back to a live shell.
    terminal.options.disableStdin = replay;
    terminal.write(bytes, () => {
      terminal.options.disableStdin = false;
      if (!replay) scheduleSessionPreview();
      Shelly.written(token);
    });
  };

  window.shellyReadOutput = selected => {
    if (selected) return terminal.getSelection().slice(0, 12000);
    const buffer = terminal.buffer.active;
    const first = buffer.viewportY;
    let text = '';
    for (let row = first; row < first + terminal.rows; row++) {
      const line = buffer.getLine(row);
      if (!line) break;
      if (row > first && !line.isWrapped) text += '\n';
      text += line.translateToString(true);
    }
    return text.trimEnd().slice(-12000);
  };

  window.shellyFocus = () => terminal.focus();
  // Free-hand mode: taps keep focus for hardware keys and shortcuts but never raise the on-screen keyboard.
  window.shellyLockKeyboard = locked => {
    const input = terminal.textarea;
    if (!input) return;
    if (locked) input.setAttribute('inputmode', 'none');
    else input.removeAttribute('inputmode');
  };
  window.shellyPaste = text => {
    takeModifier();
    // Shelly records complete pasted lines itself; a trailing partial line is captured when Enter is pressed.
    pasting = true;
    try {
      terminal.paste(text);
    } finally {
      pasting = false;
    }
  };

  // Only a program that takes a paste as one piece may get line breaks.
  window.shellyType = (text, block) => window.shellyPaste(
    block && terminal.modes.bracketedPasteMode ? text : text.replace(/\s*\n\s*/g, ' '));

  const cursorKeys = new Map([['↑', 'A'], ['↓', 'B'], ['→', 'C'], ['←', 'D'], ['Home', 'H'], ['End', 'F']]);
  const pageKeys = new Map([['PgUp', '5'], ['PgDn', '6']]);
  // Search logical lines, then map UTF-16 offsets back to terminal cells only for the
  // chosen match. A wide glyph or combining accent may occupy a different number of cells.
  let result = -1, previous = '', matches = null;
  terminal.onWriteParsed(() => { matches = null; });
  terminal.onResize(() => { matches = null; });
  window.shellyFind = (query, direction) => {
    const buffer = terminal.buffer.active;
    if (!query || previous !== query || direction === 0) result = -1;
    if (query !== previous) matches = null;
    previous = query;
    let count = 0, chosen, first, last;
    const wanted = result < 0 ? (direction < 0 ? -1 : 0) : result + direction;
    // Cache ordinary searches. Stream very frequent matches with bounded memory.
    const hits = [];
    if (matches) {
      count = matches.length;
      first = matches[0];
      last = matches[count - 1];
      chosen = matches[wanted];
    } else if (query) for (let row = 0; row < buffer.length; row++) {
      const start = row;
      let text = '';
      while (buffer.getLine(row + 1)?.isWrapped) {
        text += buffer.getLine(row++).translateToString(false);
      }
      text += buffer.getLine(row).translateToString(true);
      for (let i = text.indexOf(query); i >= 0; i = text.indexOf(query, i + query.length)) {
        last = {start, row, offset: i};
        if (count < 4096) hits.push(last);
        if (count === 0) first = last;
        if (count === wanted) chosen = last;
        count++;
      }
    }
    if (!matches && count && count === hits.length) matches = hits;
    if (!count) {
      result = -1;
      terminal.clearSelection();
      return [0, 0];
    }
    result = chosen ? wanted : wanted < 0 ? count - 1 : 0;
    const hit = chosen || (result === 0 ? first : last);
    let offset = 0, from = -1;
    for (let y = hit.start; y <= hit.row; y++) {
      const line = buffer.getLine(y);
      for (let x = 0; x < terminal.cols; x++) {
        const cell = line.getCell(x);
        if (!cell || cell.getWidth() === 0) continue;
        const pos = (y - hit.start) * terminal.cols + x;
        offset += cell.getChars().length || 1;
        if (from < 0 && offset > hit.offset) from = pos;
        if (offset >= hit.offset + query.length) {
          const top = hit.start + Math.floor(from / terminal.cols);
          terminal.scrollToLine(Math.max(0, top - 2));
          terminal.select(from % terminal.cols, top, pos + cell.getWidth() - from);
          return [result + 1, count];
        }
      }
    }
    terminal.clearSelection();
    return [0, 0];
  };
  terminal.parser.registerOscHandler(7, data=>{
    try { const url=new URL(data); if(url.protocol==='file:') Shelly.directory(decodeURIComponent(url.pathname)) } catch {}
    return false;
  });
  let from,to;
  terminal.parser.registerOscHandler(133,data=>{
    if(data.startsWith('C')){from=terminal.registerMarker(0);to=null}
    if(data.startsWith('D'))to=terminal.registerMarker(0);
    return false;
  });
  window.shellyLast=()=>{
    if(from&&to&&!from.isDisposed&&!to.isDisposed&&to.line>from.line) terminal.selectLines(from.line,to.line-1);
    else terminal.selectLines(terminal.buffer.active.viewportY,terminal.buffer.active.viewportY+terminal.rows-1);
  };
  const span = t => Math.hypot(t[1].clientX - t[0].clientX, t[1].clientY - t[0].clientY);
  container.addEventListener('touchstart', e => {
    if (!configuring && !pinch && e.touches.length === 2) {
      pinch = {distance: Math.max(1, span(e.touches)), startSize: terminal.options.fontSize};
    }
  }, true);
  container.addEventListener('touchmove', e => {
    if (!pinch || e.touches.length !== 2) return;
    e.preventDefault();
    const size = fitFontSize(pinch.startSize * span(e.touches) / pinch.distance);
    if (size !== terminal.options.fontSize) {
      terminal.options.fontSize = size;
      fitScreen();
    }
  }, {passive: false, capture: true});
  const finishPinch = e => {
    if (!pinch || e.touches.length >= 2) return;
    const start = pinch.startSize;
    pinch = null;
    const size = terminal.options.fontSize;
    // Draw immediately while zooming, then save only the completed gesture.
    if (size !== start) Shelly.fontSize(size);
  };
  container.addEventListener('touchend', finishPinch, true);
  container.addEventListener('touchcancel', finishPinch, true);
  terminal.attachCustomKeyEventHandler(e=>{
    if(e.ctrlKey&&e.shiftKey&&e.code==='KeyC'&&terminal.hasSelection()){if(e.type==='keydown')Shelly.copyShortcut();return false}
    return true;
  });
  window.shellyChord = value => {
    const match = /^(Ctrl|Alt)\+([A-Z])$/.exec(value);
    if (!match) return;
    takeModifier();
    noteTyping('');
    const [, modifierName, letter] = match;
    Shelly.input(modifierName === 'Ctrl' ? String.fromCharCode(letter.charCodeAt(0) & 31) : '\x1b' + letter.toLowerCase());
  };

  window.shellyKey = key => {
    if(/^F([1-9]|1[0-2])$/.test(key)){
      const n=Number(key.slice(1));handleInput(n<5?'\x1bO'+'PQRS'[n-1]:'\x1b['+[15,17,18,19,20,21,23,24][n-5]+'~');return;
    }
    if (key === 'Ctrl' || key === 'Alt') {
      modifier = modifier === key ? '' : key;
      Shelly.modifier(modifier);
      return;
    }
    const cursor = cursorKeys.get(key);
    const page = pageKeys.get(key);
    if (cursor || page) {
      noteTyping('');
      const armed = takeModifier();
      const parameter = armed === 'Ctrl' ? ';5' : armed === 'Alt' ? ';3' : '';
      const prefix = terminal.modes.applicationCursorKeys ? '\x1bO' : '\x1b[';
      Shelly.input(cursor
        ? (parameter ? '\x1b[1' + parameter : prefix) + cursor
        : '\x1b[' + page + parameter + '~');
      return;
    }
    handleInput(key === 'Esc' ? '\x1b' : key === 'Tab' ? '\t' : key);
  };

  Shelly.ready();
})();

