// [together] runs some work and sends all the input it causes in one piece.
window.installTerminalTouchScroll = (terminal, container, together) => {
  const screen = terminal.element.querySelector('.xterm-screen');
  const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  let gesture = null;
  let pendingPixels = 0;
  let paintFrame = 0;
  let flingFrame = 0;
  let cellHeight = 1;
  let awayFromBottom = false;

  // A program that takes over scrolling hears of wheel steps, and moves by as many lines as it likes for each. Some speed up.
  // So this compares the screen before and after, and sends the steps that are still missing to where the finger is.
  const wheel = {
    x: 0, y: 0, direction: 0, // Where the swipe began, so that it stays with the part of the screen it started on.
    owed: 0, // Lines the text still has to move. Steps on their way count as moved.
    step: 3, known: false, // Lines for one step.
    flight: 0, sentAt: 0, heardAt: 0, delay: 170, // Steps without a visible answer, and how long the first one takes.
    pace: 12, full: false, // Milliseconds between the answers to two steps, and whether more steps wait than may be sent.
    until: Infinity, // Nothing more is sent after this. Set when the finger lifts.
    rows: null, looking: 0, timer: 0,
  };

  function usesWheel() { return terminal.modes.mouseTrackingMode !== 'none'; }

  function forgetProgram() {
    endWheel();
    wheel.step = 3;
    wheel.known = false;
    wheel.pace = 12;
  }

  function endWheel() {
    clearTimeout(wheel.timer);
    if (wheel.looking) cancelAnimationFrame(wheel.looking);
    wheel.timer = wheel.looking = wheel.owed = wheel.flight = 0;
    wheel.rows = null;
  }

  // Without the last columns, where a program may draw a scroll bar.
  function screenRows() {
    const buffer = terminal.buffer.active;
    return Array.from({ length: terminal.rows }, (_, i) => buffer.getLine(buffer.baseY + i)?.translateToString(true, 0, Math.max(1, terminal.cols - 3)).trimEnd() || '');
  }

  function wheelEvents(count) {
    together(() => {
      for (let i = 0; i < Math.abs(count); i++) {
        // xterm counts small pixel distances as less than a step. One line is always one step.
        screen.dispatchEvent(new WheelEvent('wheel', {
          bubbles: true, cancelable: true, deltaMode: WheelEvent.DOM_DELTA_LINE, deltaY: Math.sign(count), clientX: wheel.x, clientY: wheel.y,
        }));
      }
    });
  }

  function sendWheel() {
    if (!usesWheel()) { endWheel(); return; }
    if (performance.now() > wheel.until) { wheel.owed = 0; return; }
    // More than a screenful behind is lost. Playing it back later looks like slow motion.
    wheel.owed = Math.max(-terminal.rows, Math.min(terminal.rows, wheel.owed));
    // Until one step has been seen, send them one by one. After that, only as many as the program soon gets to:
    // steps on their way can't be taken back when the finger stops.
    const most = Math.min(terminal.rows / wheel.step, (Math.min(wheel.delay, 300) + 80) / wheel.pace);
    const room = (wheel.known ? Math.max(1, Math.ceil(most)) : 1) - wheel.flight;
    const wanted = Math.round(Math.abs(wheel.owed) / wheel.step);
    const count = Math.min(room, wanted);
    wheel.full = wanted > room;
    if (count <= 0) return;
    const now = performance.now();
    if (!wheel.flight) { wheel.rows = screenRows(); wheel.sentAt = wheel.heardAt = now; }
    wheel.flight += count;
    wheel.owed -= Math.sign(wheel.owed) * count * wheel.step;
    wheelEvents(Math.sign(wheel.direction) * count);
    watchWheel();
  }

  // No answer usually means that this is the end of the text.
  function watchWheel() {
    clearTimeout(wheel.timer);
    const patience = Math.min(1500, Math.max(300, wheel.delay * 3));
    wheel.timer = setTimeout(() => {
      if (performance.now() - wheel.heardAt < patience - 20) { watchWheel(); return; }
      if (flingFrame) cancelAnimationFrame(flingFrame);
      flingFrame = 0;
      endWheel();
    }, patience);
  }

  // How many lines the text moved up between two screens: 0 for a small change elsewhere, null when it can't be told.
  function movedLines(before, after) {
    const changed = [];
    for (let i = 0; i < after.length; i++) if (before[i] !== after[i]) changed.push(i);
    if (changed.length < 3) return 0;
    let best = 0, most = 0;
    for (let by = 1 - after.length; by < after.length; by++) {
      if (!by) continue;
      let same = 0;
      for (const i of changed) if (after[i] && before[i + by] === after[i]) same++;
      if (same > most || same === most && Math.abs(by) < Math.abs(best)) { most = same; best = by; }
    }
    // Rows that came into view match nothing.
    const possible = changed.filter(i => after[i] && i + best >= 0 && i + best < after.length).length;
    return most >= 2 && most >= possible * .5 ? best : changed.length > after.length * .4 ? null : 0;
  }

  function seeWheel() {
    wheel.looking = 0;
    if (!wheel.flight || !wheel.rows) return;
    const rows = screenRows();
    let moved = movedLines(wheel.rows, rows);
    if (moved === 0 && rows.every((row, i) => row === wheel.rows[i])) return;
    const now = performance.now();
    if (moved === null) moved = Math.sign(wheel.direction) * wheel.flight * wheel.step;
    // tmux only opens its scrolled view on the first step.
    if (!moved && (wheel.known || wheel.flight > 1)) return;
    if (moved && Math.sign(moved) !== Math.sign(wheel.direction)) { wheel.rows = rows; return; }
    const first = wheel.heardAt === wheel.sentAt;
    if (first) wheel.delay = wheel.delay * .6 + (now - wheel.sentAt) * .4;
    else if (wheel.known && moved) {
      // Answers also come slowly when the finger is slow. Only a program that is behind shows its own pace.
      const pace = (now - wheel.heardAt) * wheel.step / Math.abs(moved);
      if (pace < wheel.pace || wheel.full) wheel.pace = (wheel.pace + pace) / 2;
    }
    wheel.heardAt = now;
    wheel.rows = rows;
    const lines = Math.abs(moved);
    const expected = wheel.flight * wheel.step;
    if (lines && (wheel.flight === 1 || lines > expected)) {
      // The steps on their way moved further, or less, than was counted for them.
      wheel.owed += Math.sign(wheel.direction) * (expected - lines);
      wheel.step = lines / wheel.flight;
      wheel.known = true;
      wheel.flight = 0;
    } else if (!lines) {
      wheel.owed += Math.sign(wheel.direction) * expected;
      wheel.flight = 0;
    } else {
      const answered = Math.min(wheel.flight, Math.max(1, Math.round(lines / wheel.step)));
      wheel.owed += Math.sign(wheel.direction) * (answered * wheel.step - lines);
      wheel.flight -= answered;
    }
    // Never against the finger.
    if (Math.sign(wheel.owed) !== Math.sign(wheel.direction) && Math.abs(wheel.owed) > terminal.rows) wheel.owed = 0;
    if (!wheel.flight) clearTimeout(wheel.timer);
    if (Math.sign(wheel.owed) === Math.sign(wheel.direction)) sendWheel();
  }
  // A frame later, so that a screen that arrives in parts counts once.
  terminal.onWriteParsed(() => { if (wheel.flight && !wheel.looking) wheel.looking = requestAnimationFrame(seeWheel); });

  function delegatesScroll() {
    return terminal.buffer.active.type === 'alternate' || terminal.modes.mouseTrackingMode !== 'none';
  }

  function syncPosition() {
    const buffer = terminal.buffer.active;
    const away = buffer.type === 'normal' && buffer.viewportY < buffer.baseY;
    if (away !== awayFromBottom) {
      awayFromBottom = away;
      Shelly.scrollPosition(away);
    }
  }

  function drawScroll() {
    paintFrame = 0;
    if (usesWheel()) {
      const lines = pendingPixels / cellHeight;
      pendingPixels = 0;
      if (!lines) return;
      // What was still to come belongs to the way the finger went before.
      if (Math.sign(lines) !== Math.sign(wheel.direction)) { endWheel(); wheel.direction = Math.sign(lines); }
      wheel.owed += lines;
      if (Math.sign(wheel.owed) === wheel.direction) sendWheel();
      return;
    }
    const lines = Math.trunc(pendingPixels / cellHeight);
    if (lines === 0) return;
    pendingPixels -= lines * cellHeight;
    // Without a mouse, xterm sends an arrow key for each step.
    if (delegatesScroll()) wheelEvents(Math.sign(lines) * Math.min(Math.abs(lines), 40));
    else terminal.scrollLines(lines);
  }

  function enqueueScroll(pixels) {
    pendingPixels += pixels;
    if (!paintFrame) paintFrame = requestAnimationFrame(drawScroll);
  }

  function stopScrolling() {
    if (flingFrame) cancelAnimationFrame(flingFrame);
    if (paintFrame) cancelAnimationFrame(paintFrame);
    flingFrame = 0;
    paintFrame = 0;
    pendingPixels = 0;
    // Steps on their way still count, or their answers would be taken for those of the next swipe.
    wheel.owed = 0;
  }

  function fling(speed) {
    let previous = performance.now();
    // Conversations are long, so there a quick swipe goes further. It moves by whole lines, so it stops before those come one by one.
    const far = usesWheel();
    const end = previous + (far ? 650 : 420);
    if (far) wheel.until = end;
    function step(now) {
      flingFrame = 0;
      const elapsed = Math.min(now - previous, 32);
      previous = now;
      speed *= Math.exp(-elapsed / (far ? 220 : 105));
      if (now >= end || Math.abs(speed) < (far ? .2 : .035) || far !== usesWheel() || !far && delegatesScroll()) {
        if (far) wheel.owed = 0;
        return;
      }
      enqueueScroll(speed * elapsed);
      flingFrame = requestAnimationFrame(step);
    }
    flingFrame = requestAnimationFrame(step);
  }

  // xterm draws a grid. Android's native selection sees only the hidden IME textarea.
  // Keep ranges in xterm buffer coordinates so wrapped lines and scrollback copy correctly.
  let hold = 0;
  let drag = null;
  let edgeTimer = 0;
  function handle(side) {
    const node = document.createElement('div');
    node.className = 'selection-handle ' + side;
    node.hidden = true;
    container.appendChild(node);
    return node;
  }
  const startHandle = handle('start');
  const endHandle = handle('end');
  function cellAt(touch) {
    const rect = screen.getBoundingClientRect();
    const x = Math.floor((touch.clientX - rect.left) * terminal.cols / rect.width);
    const y = Math.floor((touch.clientY - rect.top) * terminal.rows / rect.height);
    const row = terminal.buffer.active.viewportY + Math.max(0, Math.min(terminal.rows - 1, y));
    const line = terminal.buffer.active.getLine(row);
    let col = Math.max(0, Math.min(terminal.cols - 1, x));
    if (col > 0 && line?.getCell(col)?.getWidth() === 0) col--;
    return { row, col, line };
  }
  function showHandles() {
    const range = terminal.getSelectionPosition();
    function place(node, point, end) {
      if (!point) { node.hidden = true; return; }
      const row = point.y - terminal.buffer.active.viewportY;
      node.hidden = row < 0 || row >= terminal.rows;
      if (node.hidden) return;
      const x = point.x * screen.clientWidth / terminal.cols;
      const y = (row + (end ? 1 : 0)) * screen.clientHeight / terminal.rows;
      node.style.left = x + 'px';
      node.style.top = y + 'px';
    }
    place(startHandle, range?.start, false);
    place(endHandle, range?.end, true);
  }
  let selectionVisible = false;
  function syncSelection() {
    showHandles();
    const selected = terminal.hasSelection();
    if (selected !== selectionVisible) {
      selectionVisible = selected;
      Shelly.selection(selected);
    }
  }
  // Programmatic xterm selection changes may skip the event for a repeated range.
  terminal.onSelectionChange(syncSelection);
  terminal.onScroll(showHandles);
  terminal.onResize(showHandles);
  container.addEventListener('contextmenu', event => event.preventDefault());

  function selectWord(touch) {
    const { row, col, line } = cellAt(touch);
    if (!line) return;
    function space(i) {
      const cell = line.getCell(i);
      return cell.getWidth() !== 0 && !cell.getChars().trim();
    }
    let left = col, right = col + 1;
    if (space(col)) {
      left = 0;
      right = terminal.cols;
      while (right > 1 && space(right - 1)) right--;
    } else {
      while (left > 0 && !space(left - 1)) left--;
      while (right < terminal.cols && !space(right)) right++;
    }
    const base = row * terminal.cols;
    drag = { start: base + left, end: base + right };
    terminal.select(left, row, right - left);
    syncSelection();
  }
  function extend(touch) {
    const { row, col, line } = cellAt(touch);
    const pos = row * terminal.cols + col;
    const start = Math.min(drag.start, pos);
    const end = Math.max(drag.end, pos + (line?.getCell(col)?.getWidth() || 1));
    terminal.select(start % terminal.cols, Math.floor(start / terminal.cols), end - start);
    syncSelection();
  }
  function cancelHold() {
    clearTimeout(hold);
    hold = 0;
  }
  function endDrag() {
    cancelHold();
    clearInterval(edgeTimer);
    edgeTimer = 0;
    drag = null;
  }
  function beginSelection(touch, target) {
    const range = terminal.getSelectionPosition();
    if (range && (target === startHandle || target === endHandle)) {
      const p = target === startHandle ? range.end : range.start;
      const anchor = p.y * terminal.cols + p.x;
      drag = { start: anchor, end: anchor, handle: target };
    } else {
      hold = setTimeout(() => {
        hold = 0;
        if (gesture && !gesture.scrolling) selectWord(touch);
      }, 400);
    }
  }
  function moveSelection(touch) {
    const rect = screen.getBoundingClientRect();
    const offset = drag.handle === startHandle ? 12 : drag.handle === endHandle ? -12 : 0;
    const point = { clientX: touch.clientX, clientY: touch.clientY + offset };
    extend(point);
    clearInterval(edgeTimer);
    const direction = point.clientY < rect.top + 6 ? -1 : point.clientY > rect.bottom - 6 ? 1 : 0;
    if (direction && !delegatesScroll()) {
      edgeTimer = setInterval(() => {
        terminal.scrollLines(direction);
        extend(point);
      }, 80);
    }
  }
  window.shellySelectVisible = () => {
    stopScrolling();
    const first = terminal.buffer.active.viewportY;
    let last = first + terminal.rows - 1;
    while (last > first && !terminal.buffer.active.getLine(last)?.translateToString(true)) last--;
    terminal.selectLines(first, last);
    syncSelection();
  };
  window.shellyClearSelection = () => { endDrag(); terminal.clearSelection(); syncSelection(); };
  window.shellyCopySelection = () => {
    const text = terminal.getSelection();
    return text.length <= 100000 ? text : null;
  };

  container.addEventListener('touchstart', event => {
    endDrag();
    stopScrolling();
    if (event.touches.length !== 1) {
      gesture = null;
      return;
    }
    const touch = event.touches[0];
    beginSelection(touch, event.target);
    cellHeight = Math.max(1, screen.clientHeight / terminal.rows);
    wheel.x = touch.clientX;
    wheel.y = touch.clientY;
    wheel.until = Infinity;
    gesture = {
      id: touch.identifier, startX: touch.clientX, startY: touch.clientY,
      x: touch.clientX, y: touch.clientY, time: event.timeStamp, speed: 0, scrolling: false,
    };
  }, { passive: true });

  container.addEventListener('touchmove', event => {
    if (!gesture || event.touches.length !== 1) return;
    const touch = event.touches[0];
    if (touch.identifier !== gesture.id) return;
    if (drag) {
      if (event.cancelable) event.preventDefault();
      event.stopPropagation();
      moveSelection(touch);
      return;
    }
    if (!gesture.scrolling) {
      const horizontal = Math.abs(touch.clientX - gesture.startX);
      const vertical = Math.abs(touch.clientY - gesture.startY);
      if (vertical >= 7 || horizontal >= 7) cancelHold();
      if (vertical < 7 || vertical <= horizontal) return;
      gesture.scrolling = true;
    }
    if (event.cancelable) event.preventDefault();
    const pixels = gesture.y - touch.clientY;
    const elapsed = Math.max(1, event.timeStamp - gesture.time);
    const speed = Math.max(-4, Math.min(4, pixels / elapsed));
    gesture.speed = gesture.speed * .55 + speed * .45;
    gesture.x = touch.clientX;
    gesture.y = touch.clientY;
    gesture.time = event.timeStamp;
    enqueueScroll(pixels);
  }, { capture: true, passive: false });

  container.addEventListener('touchend', event => {
    const selecting = !!drag;
    endDrag();
    if (selecting) {
      if (event.cancelable) event.preventDefault();
      event.stopPropagation();
      gesture = null;
      return;
    }
    if (!gesture) return;
    if (gesture.scrolling && paintFrame) {
      cancelAnimationFrame(paintFrame);
      drawScroll();
    }
    const speed = gesture.speed;
    wheel.until = performance.now() + 400;
    const releasedDuringDrag = gesture.scrolling && event.timeStamp - gesture.time < 90;
    gesture = null;
    if (releasedDuringDrag && Math.abs(speed) > .12 && !reduceMotion.matches && (usesWheel() || !delegatesScroll())) fling(speed);
  }, { capture: true, passive: false });

  container.addEventListener('touchcancel', () => {
    endDrag();
    gesture = null;
    stopScrolling();
  }, { passive: true });

  terminal.onScroll(syncPosition);
  terminal.onResize(syncPosition);
  terminal.buffer.onBufferChange(buffer => {
    forgetProgram();
    syncPosition();
    Shelly.alternate(buffer.type === 'alternate');
  });

  window.shellyLatestOutput = () => {
    stopScrolling();
    terminal.scrollToBottom();
    syncPosition();
  };
};

