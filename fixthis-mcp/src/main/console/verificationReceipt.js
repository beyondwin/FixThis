// @requires state.js, api.js

function receiptForItem(session, item) {
  if (!item?.itemId) return null;
  const receipts = (session?.verificationReceipts || [])
    .filter(receipt => receipt?.itemId === item.itemId)
    .sort((left, right) =>
      ((Number(right?.createdAtEpochMillis) || 0) - (Number(left?.createdAtEpochMillis) || 0)) ||
      String(right?.receiptId || '').localeCompare(String(left?.receiptId || ''))
    );
  if (item.status === 'resolved') {
    if (!item.resolutionVerificationReceiptId) return null;
    return receipts.find(receipt => receipt.receiptId === item.resolutionVerificationReceiptId) || null;
  }
  return receipts[0] || null;
}

function verificationBadgeModel(session, item) {
  const receipt = receiptForItem(session, item);
  if (item?.status === 'resolved' && receipt?.verdict === 'pass') {
    return { tone: 'success', label: 'verified' };
  }
  if (item?.status === 'resolved' && receipt?.verdict === 'warn') {
    return { tone: 'warning', label: 'warning' };
  }
  if (item?.status !== 'resolved' && receipt?.verdict === 'fail') {
    return { tone: 'danger', label: 'verification failed' };
  }
  if (item?.status === 'resolved' && !item.resolutionVerificationReceiptId) {
    return { tone: 'neutral', label: 'unverified' };
  }
  return null;
}

function verificationBadgeHtml(session, item) {
  const model = verificationBadgeModel(session, item);
  if (!model) return '';
  const label = escapeHtml(model.label);
  return '<span class="verification-badge" data-tone="' + escapeHtml(model.tone) +
    '" aria-label="Verification: ' + label + '">' + label + '</span>';
}

function verificationTokenLabel(value) {
  return String(value ?? '')
    .replaceAll('_', ' ')
    .trim() || '-';
}

function verificationVerdictModel(verdict) {
  if (verdict === 'pass') return { tone: 'success', label: 'PASS' };
  if (verdict === 'warn') return { tone: 'warning', label: 'REVIEWED WITH WARNING' };
  if (verdict === 'fail') return { tone: 'danger', label: 'FAIL' };
  return { tone: 'neutral', label: verificationTokenLabel(verdict) };
}

function verificationOutcomeTone(outcome) {
  if (outcome === 'passed') return 'success';
  if (outcome === 'warning') return 'warning';
  if (outcome === 'failed') return 'danger';
  return 'neutral';
}

function verificationChecksHtml(receipt) {
  const checks = Array.isArray(receipt?.checks) ? receipt.checks : [];
  if (!checks.length) return '<p class="verification-empty">No checks recorded.</p>';
  return '<ul class="verification-list verification-check-list">' + checks.map(check => {
    const tone = verificationOutcomeTone(check?.outcome);
    return '<li data-tone="' + escapeHtml(tone) + '">' +
      '<div class="verification-entry-heading">' +
        '<strong dir="auto">' + escapeHtml(verificationTokenLabel(check?.kind)) + '</strong>' +
        '<span dir="auto">' + escapeHtml(verificationTokenLabel(check?.outcome)) + '</span>' +
      '</div>' +
      '<p class="verification-entry-message" dir="auto">' + escapeHtml(check?.message) + '</p>' +
    '</li>';
  }).join('') + '</ul>';
}

function verificationAssertionsHtml(receipt) {
  const assertions = Array.isArray(receipt?.assertions) ? receipt.assertions : [];
  if (!assertions.length) return '<p class="verification-empty">No explicit assertions.</p>';
  return '<ul class="verification-list verification-assertion-list">' + assertions.map(assertion => {
    const details = [];
    if (assertion?.value != null) {
      details.push('<span><b>Value</b> <span dir="auto">' + escapeHtml(assertion.value) + '</span></span>');
    }
    if (assertion?.role != null) {
      details.push('<span><b>Role</b> <span dir="auto">' + escapeHtml(assertion.role) + '</span></span>');
    }
    return '<li>' +
      '<strong dir="auto">' + escapeHtml(verificationTokenLabel(assertion?.kind)) + '</strong>' +
      (details.length ? '<div class="verification-assertion-details">' + details.join('') + '</div>' : '') +
    '</li>';
  }).join('') + '</ul>';
}

function verificationBaselineScreenshotUrl(session, receipt) {
  const screen = (session?.screens || []).find(candidate => candidate?.screenId === receipt?.baselineScreenId);
  if (!session?.sessionId || !screen?.screenshot?.desktopFullPath) return null;
  return '/api/screens/' + encodeURIComponent(String(receipt.baselineScreenId)) +
    '/screenshot/full?sessionId=' + encodeURIComponent(String(session.sessionId));
}

function verificationAfterScreenshotUrl(session, receipt) {
  if (!receipt?.afterScreenshot?.desktopFullPath || !session?.sessionId) return null;
  return '/api/verification-receipts/' + encodeURIComponent(String(receipt.receiptId)) +
    '/screenshot/after?sessionId=' + encodeURIComponent(String(session.sessionId));
}

function comparisonAllowed(receipt, item) {
  const checks = Array.isArray(receipt.checks) ? receipt.checks : [];
  const passed = kind => checks.some(check => check?.kind === kind && check.outcome === 'passed');
  return item.screenId === receipt.baselineScreenId && passed('APP_AVAILABLE') &&
    passed('SCREEN_CONTEXT_MATCH') && (passed('TARGET_HIGH') || passed('TARGET_MEDIUM')) &&
    !checks.some(check => ['PACKAGE_MISMATCH', 'APP_UNAVAILABLE', 'SCREEN_CONTEXT_UNKNOWN',
      'SCREEN_CONTEXT_MISMATCH', 'TARGET_NOT_FOUND', 'TARGET_LOW_CONFIDENCE',
      'MANUAL_VISUAL_REVIEW_REQUIRED'].includes(check?.kind));
}

function verificationScreenshotsHtml(session, receipt, item) {
  const baselineUrl = verificationBaselineScreenshotUrl(session, receipt);
  const afterUrl = verificationAfterScreenshotUrl(session, receipt);
  if (!baselineUrl && !afterUrl) return '<p>Before unavailable · After unavailable</p>';
  const comparable = baselineUrl && afterUrl && comparisonAllowed(receipt, item);
  const figure = (path, caption, alt, ariaLabel) => {
    const url = consoleCapabilityUrl(path);
    return '<figure class="verification-screenshot">' +
    '<a href="' + escapeHtml(url) + '" target="_blank" rel="noopener" aria-label="' + escapeHtml(ariaLabel) + '">' +
      '<img src="' + escapeHtml(url) + '" alt="' + escapeHtml(alt) + '" loading="lazy" decoding="async">' +
    '</a>' +
    '<figcaption>' + escapeHtml(caption) + '</figcaption>' +
    '</figure>';
  };
  return '<div class="verification-screenshots" aria-label="Verification screenshots">' +
    (baselineUrl ? figure(
      baselineUrl,
      'Before',
      'Baseline screenshot captured before the change',
      'Open baseline screenshot',
    ) : '<span>Before unavailable</span>') +
    (afterUrl ? figure(
      afterUrl,
      'After',
      'Screenshot captured for this verification receipt',
      'Open verification screenshot',
    ) : '<span>After unavailable</span>') +
    '</div>' +
    '<p class="comparison-note" role="status">' +
      (comparable ? '' : baselineUrl && afterUrl
        ? 'Compare unavailable. The same screen and target could not be confirmed.'
        : 'Compare needs both saved screenshots.') +
    '</p>' +
    (comparable ? '<div class="comparison" hidden dir="ltr">' +
      '<div class="comparison-stage"></div>' +
      '<input type="range" min="0" max="100" value="50" aria-label="Compare before and after">' +
    '</div>' : '');
}

function verificationReceiptSectionHtml(session, item) {
  const receipt = receiptForItem(session, item);
  if (!receipt) return '';
  const verdict = verificationVerdictModel(receipt.verdict);
  const capturedAt = formatTime(receipt.createdAtEpochMillis);
  return '<section class="annotation-section verification-receipt-section" aria-label="Verification receipt details">' +
    '<div class="verification-receipt-heading">' +
      '<h3>Verification receipt</h3>' +
      '<span class="verification-badge" data-tone="' + escapeHtml(verdict.tone) + '">' +
        escapeHtml(verdict.label) +
      '</span>' +
    '</div>' +
    '<dl class="verification-meta">' +
      '<div><dt>Receipt</dt><dd dir="auto">' + escapeHtml(receipt.receiptId) + '</dd></div>' +
      '<div><dt>Captured</dt><dd dir="auto">' + escapeHtml(capturedAt) + '</dd></div>' +
    '</dl>' +
    '<div class="verification-subsection"><h4>Checks</h4>' + verificationChecksHtml(receipt) + '</div>' +
    '<div class="verification-subsection"><h4>Assertions</h4>' + verificationAssertionsHtml(receipt) + '</div>' +
    verificationScreenshotsHtml(session, receipt, item) +
  '</section>';
}

function markComparisonTarget(layer, image, bounds) {
  if (!bounds) return false;
  const { left, top, right, bottom } = bounds;
  const { naturalWidth: width, naturalHeight: height } = image;
  if (![left, top, right, bottom].every(Number.isFinite) ||
      left < 0 || top < 0 || right > width || bottom > height || right <= left || bottom <= top) return false;
  const mark = document.createElement('span');
  mark.className = 'comparison-target';
  Object.assign(mark.style, {
    left: left * 100 / width + '%', top: top * 100 / height + '%',
    width: (right - left) * 100 / width + '%', height: (bottom - top) * 100 / height + '%',
  });
  layer.append(mark);
  return true;
}

function bindVerificationComparison(root, session, item) {
  const note = root.querySelector('.comparison-note');
  if (!note) return;
  const comparison = root.querySelector('.comparison');
  const images = [...root.querySelectorAll('.verification-screenshot img')];
  const receipt = receiptForItem(session, item);
  function refresh() {
    if (images.some(image => !image.complete)) return;
    if (images.some(image => !image.naturalWidth)) {
      note.textContent = 'Compare unavailable. A saved screenshot could not be loaded.';
      images.filter(image => !image.naturalWidth).forEach(image => image.closest('a').hidden = true);
      return;
    }
    if (!comparison || !comparison.hidden) return;
    const [before, after] = images;
    if (before.naturalWidth !== after.naturalWidth || before.naturalHeight !== after.naturalHeight) {
      note.textContent = 'Compare unavailable. Screenshot sizes differ.';
      return;
    }
    const stage = comparison.querySelector('.comparison-stage');
    const slider = comparison.querySelector('input');
    const bounds = [itemBounds(item), receipt.matchedTargetSummary?.boundsInWindow];
    const marked = images.map((image, index) => {
      const link = image.closest('a');
      const caption = link.nextElementSibling;
      link.textContent = caption.textContent + ' ↗';
      caption.hidden = true;
      const layer = document.createElement('div');
      layer.append(image);
      stage.append(layer);
      return markComparisonTarget(layer, image, bounds[index]);
    });
    note.textContent = marked.every(Boolean) ? 'Drag to compare the outlined target.' :
      'Drag to compare. Some target bounds are unavailable.';
    function update() {
      const value = Number(slider.value);
      stage.style.setProperty('--split', value + '%');
      slider.setAttribute('aria-valuetext', value + '% before, ' + (100 - value) + '% after');
    }
    function drag(event) {
      const rect = stage.getBoundingClientRect();
      slider.value = String(100 * (event.clientX - rect.left) / rect.width);
      update();
    }
    stage.addEventListener('pointerdown', event => {
      if (!event.isPrimary || event.button !== 0) return;
      stage.setPointerCapture(event.pointerId);
      drag(event);
    });
    stage.addEventListener('pointermove', event => {
      if (stage.hasPointerCapture(event.pointerId)) drag(event);
    });
    slider.addEventListener('input', update);
    update();
    comparison.hidden = false;
  }
  images.forEach(image => {
    image.addEventListener('load', refresh, { once: true });
    image.addEventListener('error', refresh, { once: true });
  });
  refresh();
}
