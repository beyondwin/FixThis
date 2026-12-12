// @requires state.js, history.js
// Keep the original panels mounted, including live input nodes and scroll
// offsets. Browser-only focus state has the lifetime of this console tab.
function initStudioPanels() {
  const byId = id => document.getElementById(id);
  const history = byId('historyPanel');
  const notes = byId('notesPanel');
  const toggle = byId('notesToggle');
  const boundary = byId('sessionBoundarySheet');
  const shell = document.querySelector('.studio-shell');
  const compact = matchMedia('(max-width: 1060px)');
  const narrow = matchMedia('(max-width: 780px)');
  const abort = new AbortController();
  const on = (node, type, handler, capture = false) => node.addEventListener(type, handler, {signal: abort.signal, capture});
  let drawer = null;
  let opener = null;
  let prior = null;

  function setDrawer(panel, restore = true) {
    if (drawer === panel) return;
    if (drawer) {
      drawer.removeAttribute('role');
      drawer.removeAttribute('aria-modal');
    }
    if (panel) opener = panel.contains(document.activeElement) ? toggle : document.activeElement;
    drawer = panel;
    for (const node of shell.querySelectorAll(':scope > :not(main, #historyDrawerScrim), main > *')) {
      node.inert = !!drawer && node !== drawer;
    }
    toggle.setAttribute('aria-expanded', String(panel === notes));
    document.body.toggleAttribute('data-notes-open', panel === notes);
    byId('stalenessBanner').inert = !!drawer;
    if (drawer) {
      drawer.setAttribute('role', 'dialog');
      drawer.setAttribute('aria-modal', 'true');
      if (!drawer.contains(document.activeElement)) drawer.focus({preventScroll:true});
    } else if (restore && !shell.inert) {
      (opener?.isConnected && opener !== document.body ? opener : toggle).focus({preventScroll:true});
    }
  }

  function close() {
    if (drawer === history) closeHistoryDrawer();
    else setDrawer(null);
  }

  function resize() {
    if (!compact.matches && toolMode.getState().historyDrawerOpen) closeHistoryDrawer({returnFocus:false});
    if (!narrow.matches && drawer === notes) setDrawer(null, false);
    if (compact.matches && history.contains(document.activeElement)) openHistoryDrawer();
    if (narrow.matches && notes.contains(document.activeElement)) setDrawer(notes);
  }

  function syncModal() {
    if (shell.inert === !boundary.hidden) return;
    byId('stalenessBanner').inert = !boundary.hidden;
    shell.inert = !boundary.hidden;
    if (!boundary.hidden) {
      prior = document.activeElement;
      boundary.querySelector('[data-boundary-action="cancel"],button:not([hidden])')?.focus();
    } else {
      (prior?.isConnected && prior !== document.body ? prior : drawer || annotateToolButton).focus({preventScroll:true});
    }
  }

  function keys(event) {
    if (event.isComposing || event.keyCode === 229) return;
    if (document.querySelector('dialog[open]')) {
      event.stopPropagation();
      return;
    }
    const top = boundary.hidden ? drawer : boundary;
    if (!top) return;
    if (event.key === 'Escape') {
      event.preventDefault();
      event.stopImmediatePropagation();
      if (event.repeat) return;
      if (top === boundary) boundary.querySelector('[data-boundary-action="cancel"]')?.click();
      else close();
    } else if (event.key === 'Tab') {
      const stops = Array.from(top.querySelectorAll('button, input, textarea, summary, select, a, [tabindex="0"]'))
        .filter(node => !node.disabled && node.getClientRects().length);
      if (document.activeElement === top || document.activeElement === (event.shiftKey ? stops[0] : stops.at(-1))) {
        event.preventDefault();
        (event.shiftKey ? stops.at(-1) : stops[0])?.focus();
      }
    } else if (top === boundary || event.ctrlKey || event.metaKey || event.key.toLowerCase() === 'a') {
      event.stopPropagation();
    }
  }

  const observer = new MutationObserver(syncModal);
  observer.observe(boundary, {attributes:true, attributeFilter:['hidden']});
  on(document,'keydown',keys,true);
  on(toggle,'click',() => setDrawer(notes));
  on(byId('notesClose'),'click',close);
  on(byId('historyClose'),'click',close);
  on(historyDrawerScrim,'click',close);
  on(byId('closeCurrent'), 'click', () => closeSession().catch(showError));
  on(byId('clearLocal'), 'click', () => clearLocalDraft().catch(showError));
  on(byId('clearServer'), 'click', () => clearServerDrafts().catch(showError));
  on(byId('chooseDevice'),'click',() => {
    openHistoryDrawer();
    devicePicker.focus();
  });
  on(window,'resize',resize);
  on(compact,'change',resize);
  on(narrow,'change',resize);
  on(byId('handoffReviewButton'), 'click', () => {
    byId('reviewScope').textContent = handoffReviewText();
    byId('handoffReview').showModal();
  });
  on(byId('handoffReview'), 'close', () => byId('handoffReviewButton').focus());
  on(byId('manualCopy'),'close',() => { byId('copyBody').value = ''; });
  on(notes, 'click', event => {
    if (event.target.closest('[data-start-annotating]')) close();
  });
  on(document,'focusin',event => {
    if (history.contains(event.target) && compact.matches) setDrawer(history);
    if (notes.contains(event.target) && narrow.matches) setDrawer(notes);
  });
  return {
    historyChanged(open) {
      if (open && compact.matches) setDrawer(history);
      else if (drawer === history) setDrawer(null, false);
    },
    inspect(created) {
      if (narrow.matches) setDrawer(notes);
      const detail = notes.querySelector('.annotation-detail');
      detail?.scrollIntoView({block:'nearest'});
      if (created) byId('annotationCommentInput')?.focus();
      else if (detail) {
        detail.tabIndex = -1;
        detail.focus({preventScroll:true});
      }
      byId('selectionOverlay')?.querySelector('.annotation-pin.focused')?.scrollIntoView({block:'nearest', inline:'nearest'});
    },
    dispose() { observer.disconnect(); abort.abort(); },
  };
}

function syncHistoryDrawerState() {
  if (!historyToggleButton || !historyDrawerScrim) return;
  const open = toolMode.getState().historyDrawerOpen;
  if (open) {
    document.body.dataset.historyDrawerOpen = 'true';
  } else {
    delete document.body.dataset.historyDrawerOpen;
  }
  historyToggleButton.setAttribute('aria-expanded', String(open));
}

function openHistoryDrawer() {
  toolMode.setHistoryDrawer(true);
  syncHistoryDrawerState();
  studioPanels.historyChanged(true);
  document.getElementById('historyPanel')?.focus({ preventScroll: true });
}

function closeHistoryDrawer(options = {}) {
  const wasOpen = toolMode.getState().historyDrawerOpen;
  toolMode.setHistoryDrawer(false);
  syncHistoryDrawerState();
  if (wasOpen) studioPanels.historyChanged(false);
  if (wasOpen && options.returnFocus !== false) historyToggleButton?.focus({ preventScroll: true });
}
