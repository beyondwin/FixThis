// @requires api.js

function sourceLocations(item) {
  return (item.sourceCandidates || []).flatMap((candidate, candidateIndex) => {
    const sites = candidate.callSites || [];
    const confidence = String(candidate.confidence || 'unknown').toLowerCase();
    const hint = candidate.stale ? confidence + ' · stale' : confidence;
    const location = (kind, file, line, callSiteIndex = null) => ({
      label: kind + ' · ' + file + (line == null ? '' : ':' + line) + ' · ' + hint,
      candidateIndex, callSiteIndex, expectedFile: file, expectedLine: line ?? null,
    });
    return [
      location(sites.length ? 'Definition' : 'Source', candidate.repoFile || candidate.file, candidate.line),
      ...sites.map((site, index) => location(
        site.recommendedEditSite ? 'Call site (recommended)' : 'Call site', site.file, site.line, index,
      )),
    ];
  });
}

function sourceNavigationHtml(item) {
  const locations = sourceLocations(item);
  if (!locations.length) return '';
  const first = item.sourceCandidates[0];
  const choose = locations.length > 1 || first.stale || String(first.confidence).toLowerCase() !== 'high';
  return '<div class="source-navigation">' +
    '<select aria-label="Source location">' +
      (choose ? '<option value="">Choose a source location…</option>' : '') +
      locations.map((location, index) =>
        '<option value="' + index + '">' + escapeHtml(location.label) + '</option>').join('') +
    '</select>' +
    '<span class="source-path" dir="auto"></span>' +
    '<button type="button"' + (choose ? ' disabled' : '') + '>Open in Android Studio</button>' +
    '<p role="status"></p></div>';
}

function bindSourceNavigation(root, sessionId, item) {
  const panel = root.querySelector('.source-navigation');
  if (!panel) return;
  const select = panel.querySelector('select');
  const button = panel.querySelector('button');
  const status = panel.querySelector('[role="status"]');
  const path = panel.querySelector('.source-path');
  const locations = sourceLocations(item);
  function update() {
    const selected = locations[select.value];
    button.disabled = !selected;
    path.textContent = selected
      ? selected.expectedFile + (selected.expectedLine == null ? '' : ':' + selected.expectedLine)
      : '';
    status.textContent = '';
  }
  update();
  select.addEventListener('change', update);
  button.addEventListener('click', async () => {
    const selected = locations[select.value];
    if (!selected || button.disabled || sessionId !== state.session?.sessionId) return;
    const { candidateIndex, callSiteIndex, expectedFile, expectedLine } = selected;
    select.disabled = button.disabled = true;
    status.textContent = 'Opening…';
    try {
      await requestJson('/api/open-source', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ sessionId, itemId: item.itemId, candidateIndex, callSiteIndex, expectedFile, expectedLine }),
      });
      status.textContent = 'Sent to Android Studio.';
    } catch (error) {
      status.textContent = error.message || 'Open this location manually in Android Studio.';
    } finally {
      select.disabled = button.disabled = false;
    }
  });
}
