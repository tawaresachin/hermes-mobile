(function () {
  'use strict';

  var Bridge = window.HermesBridge;
  // UMD wrappers differ per package: xterm exports the class directly,
  // the addons export a namespace object.
  var TerminalCtor = window.Terminal && window.Terminal.Terminal
    ? window.Terminal.Terminal : window.Terminal;
  var FitCtor = window.FitAddon && window.FitAddon.FitAddon
    ? window.FitAddon.FitAddon : window.FitAddon;
  var SearchCtor = window.SearchAddon && window.SearchAddon.SearchAddon
    ? window.SearchAddon.SearchAddon : window.SearchAddon;

  // Palette taken from the installed Hermes CLI default skin
  // (~/.hermes/hermes-agent/hermes_cli/skin_engine.py: status_bar_bg #1a1a2e,
  // banner_text/prompt #FFF8DC, ui_accent #FFBF00, selection_bg #3a3a55) and
  // the desktop terminal's fixed ANSI table
  // (apps/desktop/src/app/right-sidebar/terminal/selection.ts). The 16 ANSI
  // slots are xterm's 256-colour-capable palette; no colour is guessed.
  var term = new TerminalCtor({
    fontFamily: "'JetBrains Mono', ui-monospace, SFMono-Regular, Menlo, Consolas, monospace",
    fontSize: 11,
    lineHeight: 1.2,
    scrollback: 10000,
    cursorBlink: true,
    cursorStyle: 'block',
    convertEol: false,
    screenReaderMode: false,
    // The bundled xterm defaults to its DOM renderer; naming it keeps this
    // explicit if the bundle is ever swapped for a canvas-default build.
    rendererType: 'dom',
    // The search addon highlights matches with decorations, which xterm 6
    // still gates behind the proposed API.
    allowProposedApi: true,
    minimumContrastRatio: 4.5,
    theme: {
      background: '#1a1a2e',
      foreground: '#FFF8DC',
      cursor: '#FFBF00',
      cursorAccent: '#1a1a2e',
      selectionBackground: '#3a3a55',
      black: '#000000',
      red: '#cd3131',
      green: '#0dbc79',
      yellow: '#e5e510',
      blue: '#2472c8',
      magenta: '#bc3fbc',
      cyan: '#11a8cd',
      white: '#e5e5e5',
      brightBlack: '#666666',
      brightRed: '#f14c4c',
      brightGreen: '#23d18b',
      brightYellow: '#f5f543',
      brightBlue: '#3b8eea',
      brightMagenta: '#d670d6',
      brightCyan: '#29b8db',
      brightWhite: '#e5e5e5'
    }
  });

  var fit = new FitCtor();
  var search = new SearchCtor();
  term.loadAddon(fit);
  term.loadAddon(search);

  var root = document.getElementById('terminal');
  term.open(root);

  var textarea = term.textarea;
  if (textarea) {
    textarea.setAttribute('aria-label', 'Terminal input');
    textarea.setAttribute('autocorrect', 'off');
    textarea.setAttribute('autocapitalize', 'off');
    textarea.setAttribute('autocomplete', 'off');
    textarea.spellcheck = false;
  }

  // ── Paint: xterm parses writes asynchronously. A refresh scheduled
  // immediately after write() can run against a half-parsed buffer, which
  // collapses a full-screen repaint (cursor addressing + 256-colour SGR)
  // to its last line. Refresh from the write callback instead, coalesced
  // onto the next frame with a short timer fallback for WebViews whose
  // rAF pump has not started yet.
  var rafQueued = false;
  var timerQueued = false;
  function doRefresh() {
    try { term.refresh(0, term.rows - 1); } catch (_) {}
  }
  function scheduleRefresh() {
    if (!rafQueued && window.requestAnimationFrame) {
      rafQueued = true;
      window.requestAnimationFrame(function () { rafQueued = false; doRefresh(); });
    }
    if (!timerQueued) {
      timerQueued = true;
      setTimeout(function () { timerQueued = false; doRefresh(); }, 60);
    }
  }
  function write(data) {
    term.write(data, function () { scheduleRefresh(); });
  }

  // ── Fit: keyboard, rotation, split-screen. The PTY follows on resize.
  // Kotlin calls fit() from onSizeChanged as well, because a WebView that
  // reports its size late never fires the observer and xterm would keep
  // whatever row count it measured first (the "one line" bug).
  var lastCols = 0;
  var lastRows = 0;
  var fitting = false;
  function refit() {
    if (fitting || !root.clientWidth || !root.clientHeight) return false;
    fitting = true;
    var ok = false;
    try {
      fit.fit();
      ok = term.cols > 0 && term.rows > 0;
    } catch (_) {
      // Layout not measurable yet; a retry below picks it up.
    }
    fitting = false;
    if (term.cols !== lastCols || term.rows !== lastRows) {
      lastCols = term.cols;
      lastRows = term.rows;
      Bridge.resized(term.cols, term.rows);
    }
    // A resize invalidates the renderer's cell cache: repaint immediately.
    if (ok) scheduleRefresh();
    return ok;
  }
  new ResizeObserver(function () { refit(); }).observe(root);
  window.addEventListener('orientationchange', function () {
    setTimeout(refit, 100);
  });
  // A shell can start before the WebView has its final size; refit until
  // the reported geometry stops changing.
  var retries = 0;
  (function retryFit() {
    if (refit() || retries++ > 20) return;
    setTimeout(retryFit, 200);
  })();

  // ── Input: every keystroke goes straight to the PTY. ──
  term.onData(function (data) { Bridge.input(data); });

// Android IMEs commit text as insertText input events between keydown
// and keyup; xterm.js _inputEvent requires _keyDownSeen=false (only true
// after keyup), so those commits never reach onData. Forward them here.
// Capture on the ancestor #terminal, not the textarea: at the target,
// listeners run in registration order, so xterm's own input handler
// (registered at open()) always beats one added here — an at-target
// patch re-sends every commit xterm already emitted (doubled chars).
// Intercept before the event reaches the textarea, forward once via
// term.input(), and clear the value as xterm's handler would have.
// Composing events pass through: xterm delivers them on compositionend.
(function installInputPatch() {
if (!textarea) return;
// A real keydown (hardware keyboard) already reaches onData through
// xterm's keydown path; swallow the echo input event it provokes.
var keydownChar = null;
root.addEventListener('keydown', function (e) {
if (e.key && e.key.length === 1) keydownChar = e.key;
}, true);
root.addEventListener('keyup', function () { keydownChar = null; }, true);
root.addEventListener('input', function (e) {
if (e.target !== textarea || e.isComposing || !e.data) return;
if (e.inputType && e.inputType.indexOf('insert') !== 0) return;
e.stopPropagation();
textarea.value = '';
if (e.data === keydownChar) { keydownChar = null; return; }
keydownChar = null;
term.input(e.data, true);
}, true);
})();

  (function installTouch() {
    var start;
    var selecting = false;
    var moved = false;
    var lastY = 0;
    var remainder = 0;
    var timer;
    function position(touch) {
      var screen = root.querySelector('.xterm-screen').getBoundingClientRect();
      return {
        x: touch.clientX,
        y: touch.clientY,
        col: Math.max(0, Math.min(term.cols - 1,
          Math.floor((touch.clientX - screen.left) / (screen.width / term.cols)))),
        row: term.buffer.active.viewportY + Math.max(0, Math.min(term.rows - 1,
          Math.floor((touch.clientY - screen.top) / (screen.height / term.rows))))
      };
    }
    function begin(event) {
      if (event.touches.length !== 1) {
        clearTimeout(timer);
        start = undefined;
        return;
      }
      event.stopImmediatePropagation();
      start = position(event.touches[0]);
      lastY = start.y;
      remainder = 0;
      moved = false;
      selecting = false;
      timer = setTimeout(function () {
        if (!start) return;
        var line = term.buffer.active.getLine(start.row);
        var left = start.col;
        var right = left + 1;
        function isWord(col) {
          return /[\p{L}\p{N}_./~-]/u.test(
            (line && line.getCell(col) && line.getCell(col).getChars()) || '');
        }
        if (line && line.getCell(left) && line.getCell(left).getWidth() === 0 && left > 0) left--;
        if (isWord(left)) {
          while (left > 0 && (isWord(left - 1) ||
            (line && line.getCell(left - 1) && line.getCell(left - 1).getWidth() === 0))) left--;
          while (right < term.cols && (isWord(right) ||
            (line && line.getCell(right) && line.getCell(right).getWidth() === 0))) right++;
        }
        term.select(left, start.row, right - left);
        start.col = left;
        selecting = true;
      }, 450);
    }
    function move(event) {
      if (!start || event.touches.length !== 1) return;
      event.stopImmediatePropagation();
      event.preventDefault();
      var current = position(event.touches[0]);
      if (selecting) {
        var first = start.row * term.cols + start.col;
        var last = current.row * term.cols + current.col;
        var lo = Math.min(first, last);
        term.select(lo % term.cols, Math.floor(lo / term.cols), Math.abs(last - first) + 1);
      } else if (Math.abs(current.y - start.y) + Math.abs(current.x - start.x) > 8) {
        moved = true;
        clearTimeout(timer);
        var screen = root.querySelector('.xterm-screen').getBoundingClientRect();
        remainder += lastY - current.y;
        var lines = Math.trunc(remainder / (screen.height / term.rows));
        if (lines) {
          term.scrollLines(lines);
          remainder -= lines * screen.height / term.rows;
        }
        lastY = current.y;
      }
    }
    function end(event) {
      if (!start) return;
      clearTimeout(timer);
      event.stopImmediatePropagation();
      if (selecting || moved) event.preventDefault();
      else {
        term.clearSelection();
        term.focus();
      }
      start = undefined;
    }
    root.addEventListener('touchstart', begin, { capture: true, passive: false });
    root.addEventListener('touchmove', move, { capture: true, passive: false });
    root.addEventListener('touchend', end, { capture: true, passive: false });
    root.addEventListener('touchcancel', end, { capture: true, passive: false });
  })();

  var DECORATIONS = {
    matchBackground: '#623315',
    matchBorder: '#e8a33d',
    matchOverviewRuler: '#e8a33d',
    activeMatchBackground: '#e8a33d',
    activeMatchBorder: '#ffffff',
    activeMatchColorOverviewRuler: '#ffffff'
  };
  search.onDidChangeResults(function (e) {
    Bridge.findResult(e.resultIndex, e.resultCount);
  });

  function bytesFromBase64(b64) {
    var bin = atob(b64);
    var out = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  window.HermesTerminal = {
    writeBase64: function (b64) { write(bytesFromBase64(b64)); },
    writeText: function (text) { write(text); },
    clear: function () { term.reset(); scheduleRefresh(); },
    focus: function () { term.focus(); },
    fit: refit,
    find: function (query, incremental, backwards) {
      if (!query) { search.clearDecorations(); return; }
      var options = { incremental: !!incremental, decorations: DECORATIONS };
      if (backwards) search.findPrevious(query, options);
      else search.findNext(query, options);
    },
    clearFind: function () { search.clearDecorations(); },
    copySelection: function () {
      var text = term.getSelection();
      if (text) Bridge.copy(text);
    },
    scrollToBottom: function () { term.scrollToBottom(); }
  };

  // Ready is unconditional: queued PTY output must not depend on the
  // WebView having reported a usable size yet.
  Bridge.ready();
  refit();
})();
