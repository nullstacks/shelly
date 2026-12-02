(() => {
  const container = document.getElementById('terminal');
  const themes = {
    Midnight: { background: '#10151d', foreground: '#dfe9fa', cursor: '#8bd9ff' },
    Solarized: { background: '#002b36', foreground: '#93a1a1', cursor: '#2aa198' },
    Dracula: { background: '#282a36', foreground: '#f8f8f2', cursor: '#bd93f9' },
    Paper: {
      background: '#f8f5ed', foreground: '#242421', cursor: '#242421', black: '#242421',
      red: '#aa2538', green: '#27643c', yellow: '#825500', blue: '#315b93',
      magenta: '#85447a', cyan: '#14636e', white: '#5e5b51', brightBlack: '#62625d',
      brightRed: '#aa2538', brightGreen: '#27643c', brightYellow: '#825500',
      brightBlue: '#315b93', brightMagenta: '#85447a', brightCyan: '#14636e', brightWhite: '#242421'
    }
  };
  const terminal = new Terminal({
    fontFamily: 'monospace', cursorBlink: true, scrollback: 3000, theme: themes.Midnight,
    linkHandler: { activate() {} }
  });
  const fit = new FitAddon.FitAddon();
  terminal.loadAddon(fit);
  terminal.open(container);
  installTerminalTouchScroll(terminal, container);

  let modifier = '';
  function handleInput(data) {
    if (modifier && data.length === 1) {
      if (modifier === 'Ctrl') {
        const code = data.toUpperCase().charCodeAt(0);
        if (code === 63) data = '\x7f';
        else if (code >= 64 && code <= 95) data = String.fromCharCode(code & 31);
        else if (code === 32) data = '\x00';
      } else {
        data = '\x1b' + data;
      }
      modifier = '';
      Shelly.modifier('');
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
  terminal.onData(handleInput);
  terminal.onBinary(data => Shelly.binary(data));
  terminal.onResize(({ cols, rows }) => Shelly.resize(cols, rows, container.clientWidth, container.clientHeight));
  let pendingFit = 0;
  function scheduleFit() {
    if (pendingFit) return;
    pendingFit = requestAnimationFrame(() => {
      pendingFit = 0;
      fit.fit();
    });
  }
  new ResizeObserver(scheduleFit).observe(container);
  window.addEventListener("resize", scheduleFit);

  window.shellyConfigure = (fontSize, scheme) => {
    terminal.options.fontSize = fontSize;
    terminal.options.theme = themes[scheme] || themes.Midnight;
    document.body.style.backgroundColor = terminal.options.theme.background;
    fit.fit();
    Shelly.resize(terminal.cols, terminal.rows, container.clientWidth, container.clientHeight);
  };

  window.shellyWrite = (base64, token, replay) => {
    const bytes = Uint8Array.from(atob(base64), character => character.charCodeAt(0));
    // Replayed device-status queries must not send replies back to a live shell.
    terminal.options.disableStdin = replay;
    terminal.write(bytes, () => {
      terminal.options.disableStdin = false;
      Shelly.written(token);
    });
  };

  window.shellyFocus = () => terminal.focus();

  window.shellyKey = key => {
    if (key === 'Ctrl' || key === 'Alt') {
      modifier = modifier === key ? '' : key;
      Shelly.modifier(modifier);
      return;
    }
    const prefix = terminal.modes.applicationCursorKeys ? '\x1bO' : '\x1b[';
    const sequences = { Esc: '\x1b', Tab: '\t', '↑': prefix + 'A', '↓': prefix + 'B',
      '→': prefix + 'C', '←': prefix + 'D' };
    handleInput(sequences[key] || key);
  };

  fit.fit();
  Shelly.ready();
})();

