// @requires annotations.js, draftWorkspace.js, presentation/pinRail.js
function renderOverlayBox(overlay, image, bounds, label, extra = '') {
  if (!bounds) return;
  const box = document.createElement('div');
  box.className = 'selection-box ' + extra;
  box.style.left = bounds.left * 100 / image.naturalWidth + '%';
  box.style.top = bounds.top * 100 / image.naturalHeight + '%';
  box.style.width = (bounds.right - bounds.left) * 100 / image.naturalWidth + '%';
  box.style.height = (bounds.bottom - bounds.top) * 100 / image.naturalHeight + '%';
  if (label) box.textContent = label;
  if (extra.includes('focused')) {
    for (let i = 0; i < 4; i++) box.append(document.createElement('i'));
  }
  overlay.appendChild(box);
}

function annotationDisplayNumber(item, index) {
  return item?.sequenceNumber ?? (index + 1);
}

function showPinGroup(group) {
  const dialog = document.getElementById('pinGroup');
  const list = dialog.querySelector('section');
  list.replaceChildren();
  for (const pin of group) {
    const button = document.createElement('button');
    button.textContent = '#' + pin.number + '  ' + pin.title;
    button.onclick = () => {
      dialog.close();
      pin.select();
    };
    list.append(button);
  }
  dialog.showModal();
}

function renderPinRail(overlay, image, targets) {
  if (!targets.length) return;
  const {width, height} = image.getBoundingClientRect();
  if (!width || !height) return;
  const sx = width / image.naturalWidth;
  const sy = height / image.naturalHeight;
  const touch = matchMedia('(pointer: coarse)').matches;
  const pins = targets.filter(target => target.bounds).map(target => {
    const {left, top, right, bottom} = target.bounds;
    const x = left * sx;
    const y = top * sy + Math.min(34, (bottom - top) * sy / 2);
    return {...target, x, y, mid: (left + right) * sx / 2, top: top * sy};
  });
  const rows = layoutPins(pins, height, touch);
  const extra = Math.max(0, ...rows.map(p => String(p.group ? '+' + p.group.length : p.number).length - 2)) * 9;
  const start = -31 - extra / 2;
  image.closest('.snapshot-stage').style.setProperty('--rail-extra', extra + 'px');
  const rail = document.createElement('div');
  rail.className = 'pin-rail';
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('aria-hidden', 'true');
  const lines = [];
  // Spatial layout is independent of the list / keyboard order.
  for (const pin of rows.sort((a, b) => a.number - b.number)) {
    const {number, group, active, center} = pin;
    const button = document.createElement('button');
    button.className = 'selection-label' + (active ? ' focused' : '');
    button.style.left = start + 'px';
    button.style.top = center + 'px';
    button.dataset.pinNumbers = group ? group.map(item => item.number).join(' ') : String(number);
    button.textContent = group ? '+' + group.length : number;
    button.setAttribute('aria-label', group ? 'Show ' + group.length + ' annotations' : 'Select annotation ' + number + ' · ' + pin.title);
    button.setAttribute('aria-pressed', String(!!active));
    button.onclick = event => {
      event.stopPropagation();
      if (group) showPinGroup(group);
      else pin.select();
    };
    rail.append(button);
    if (group) continue;
    const upper = pins.some(other => other.x < pin.x && Math.abs(other.top - pin.top) < 4);
    const x = upper ? pin.mid : pin.x;
    const y = upper ? pin.top : pin.y;
    const lane = upper ? y - 9 : y;
    const path = 'M' + start + ' ' + center + ' H-12 L-5 ' + lane + ' H' + x + ' V' + y;
    lines.push('<g class="' + (active ? 'focused' : '') + '"><path d="' + path + '"/><circle cx="' + x + '" cy="' + y + '" r="2.8"/></g>');
    renderOverlayBox(overlay, image, pin.bounds, null, 'annotation-pin' + (active ? ' focused' : ''));
  }
  svg.innerHTML = lines.join('');
  rail.prepend(svg);
  overlay.append(rail);
}

function renderNumberedFeedbackOverlay(overlay, image) {
  const workspace = draftWorkspace;
  renderPinRail(overlay, image, draftWorkspaceItems(draftWorkspace).map((item, index) => ({
    bounds: item.bounds, title: annotationTitle(item, index), number: index + 1, active: index === draftFocusIndex(),
    select() {
      if (workspace.workspaceId !== draftWorkspace?.workspaceId) return;
      const current = draftItemList().findIndex(candidate => candidate.draftItemId === item.draftItemId);
      if (current >= 0) focusPendingFeedbackItem(current);
    },
  })));
}

function renderSelectionOverlay() {
  const overlay = document.getElementById('selectionOverlay');
  const image = document.getElementById('snapshotImage');
  if (!overlay || !image) return updateComposerState();
  const focus = document.activeElement?.closest('.pin-rail') && document.activeElement.dataset.pinNumbers;
  overlay.innerHTML = '';
  if (!image.naturalWidth || !image.naturalHeight) return updateComposerState();
  const toolModeState = toolMode.getState();
  if (!draftFlow()) {
    const focusedItem = savedEvidenceItems().find(item => item.itemId === toolModeState.focusedSavedItemId);
    const savedScreenId = focusedItem?.screenId || toolModeState.focusedSavedScreenId;
    if (!savedScreenId) return updateComposerState();
    const sameScreenItems = savedEvidenceItems().filter(item => item.screenId === savedScreenId);
    if (sameScreenItems.length) renderSavedEvidenceOverlay(overlay, image, sameScreenItems);
  } else {
    renderNumberedFeedbackOverlay(overlay, image);
  }
  if (focus) {
    // The overflow button's count changes with rail capacity. Keep focus on
    // the group, or its first member when the group expands completely.
    const buttons = Array.from(overlay.querySelectorAll('[data-pin-numbers]'));
    const group = focus.includes(' ') && buttons.find(button => button.dataset.pinNumbers.includes(' '));
    const first = focus.split(' ')[0];
    const target = group || buttons.find(button => button.dataset.pinNumbers.split(' ').includes(first));
    target?.focus({preventScroll:true});
  }
  if (draftSelection()) renderOverlayBox(overlay, image, draftSelection().bounds, draftSelection().label);
  if (draftFlow() && toolMode.isAnnotateMode() && toolModeState.hoveredTarget && !toolModeState.drag?.preview) {
    renderOverlayBox(overlay, image, toolModeState.hoveredTarget.bounds, null, 'hover-preview');
  }
  if (toolModeState.drag?.preview) renderOverlayBox(overlay, image, toolModeState.drag.preview, null, 'drag-preview');
  updateComposerState();
}

function renderSavedEvidenceOverlay(overlay, image, items) {
  const sessionId = state.session.sessionId;
  const focused = toolMode.getState().focusedSavedItemId;
  const positions = new Map(savedEvidenceItems().map((item, index) => [item.itemId, index]));
  renderPinRail(overlay, image, items.map(item => ({
    bounds: itemBounds(item),
    title: targetLabel(item),
    number: annotationDisplayNumber(item, positions.get(item.itemId)),
    active: item.itemId === focused,
    select() {
      if (state.session?.sessionId === sessionId && savedEvidenceItems().some(row => row.itemId === item.itemId)) {
        focusSavedEvidenceItem(item.itemId);
      }
    },
  })));
}
