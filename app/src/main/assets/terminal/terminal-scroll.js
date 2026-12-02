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
      if (gesture) {
        screen.dispatchEvent(new WheelEvent('wheel', {
          bubbles: true, cancelable: true, deltaMode: WheelEvent.DOM_DELTA_PIXEL,
          deltaY: lines * cellHeight, clientX: gesture.x, clientY: gesture.y,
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

  container.addEventListener('touchstart', event => {
    stopScrolling();
    if (event.touches.length !== 1) {
      gesture = null;
      return;
    }
    const touch = event.touches[0];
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
    if (!gesture.scrolling) {
      const horizontal = Math.abs(touch.clientX - gesture.startX);
      const vertical = Math.abs(touch.clientY - gesture.startY);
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
    if (!gesture) return;
    if (gesture.scrolling && paintFrame) {
      cancelAnimationFrame(paintFrame);
      drawScroll();
    }
    const speed = gesture.speed;
    const releasedDuringDrag = gesture.scrolling && event.timeStamp - gesture.time < 90;
    gesture = null;
    if (releasedDuringDrag && Math.abs(speed) > .12 && !reduceMotion.matches && !delegatesScroll()) fling(speed);
  }, { passive: true });

  container.addEventListener('touchcancel', () => {
    gesture = null;
    stopScrolling();
  }, { passive: true });

  terminal.onScroll(syncPosition);
  terminal.onResize(syncPosition);
  terminal.buffer.onBufferChange(syncPosition);

  window.shellyLatestOutput = () => {
    stopScrolling();
    terminal.scrollToBottom();
    syncPosition();
  };
};

