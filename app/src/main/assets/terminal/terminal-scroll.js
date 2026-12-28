window.installTerminalTouchScroll = (terminal, container) => {
  const screen = terminal.element.querySelector('.xterm-screen');
  const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  let gesture = null;
  let pendingPixels = 0;
  let paintFrame = 0;
  let flingFrame = 0;
  let cellHeight = 1;
  let awayFromBottom = false;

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
    const lines = Math.trunc(pendingPixels / cellHeight);
    if (lines === 0) return;
    pendingPixels -= lines * cellHeight;
    if (delegatesScroll()) {
      // A program hears of each event, not of its size. One for each line keeps up with a quick swipe.
      for (let i = 0; gesture && i < Math.min(Math.abs(lines), 40); i++) {
        screen.dispatchEvent(new WheelEvent('wheel', {
          bubbles: true, cancelable: true, deltaMode: WheelEvent.DOM_DELTA_PIXEL,
          deltaY: Math.sign(lines) * cellHeight, clientX: gesture.x, clientY: gesture.y,
        }));
      }
    } else {
      terminal.scrollLines(lines);
    }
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
  }

  function fling(speed) {
    let previous = performance.now();
    const end = previous + 420;
    function step(now) {
      flingFrame = 0;
      const elapsed = Math.min(now - previous, 32);
      previous = now;
      speed *= Math.exp(-elapsed / 105);
      if (now >= end || Math.abs(speed) < .035 || delegatesScroll()) return;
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
    const releasedDuringDrag = gesture.scrolling && event.timeStamp - gesture.time < 90;
    gesture = null;
    if (releasedDuringDrag && Math.abs(speed) > .12 && !reduceMotion.matches && !delegatesScroll()) fling(speed);
  }, { capture: true, passive: false });

  container.addEventListener('touchcancel', () => {
    endDrag();
    gesture = null;
    stopScrolling();
  }, { passive: true });

  terminal.onScroll(syncPosition);
  terminal.onResize(syncPosition);
  terminal.buffer.onBufferChange(buffer => {
    syncPosition();
    Shelly.alternate(buffer.type === 'alternate');
  });

  window.shellyLatestOutput = () => {
    stopScrolling();
    terminal.scrollToBottom();
    syncPosition();
  };
};

