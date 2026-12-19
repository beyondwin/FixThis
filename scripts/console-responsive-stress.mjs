#!/usr/bin/env node
import assert from 'node:assert/strict';
import { mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { startFakeBridge } from './console-fixture/fakeBridgeServer.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const outputDir = resolve(root, 'output/playwright');
mkdirSync(outputDir, { recursive: true });

const viewports = [
  ...[320, 385, 386, 640, 641, 780, 781, 930, 931, 1060, 1061, 1190, 1191]
    .map(width => ({ name: 'point-' + width, width, height: 900 })),
  { name: 'desktop', width: 1440, height: 900 },
  { name: 'mobile-390', width: 390, height: 844 },
  { name: 'tablet', width: 900, height: 900 },
  { name: 'breakpoint-900', width: 900, height: 900 },
  { name: 'compact-1024', width: 1024, height: 768 },
  { name: 'desktop-1280', width: 1280, height: 800 },
];

async function loadPlaywright() {
  try {
    return await import('playwright');
  } catch (directImportError) {
    for (const pathEntry of (process.env.PATH || '').split(':')) {
      if (!pathEntry.endsWith('/node_modules/.bin')) continue;
      const candidate = resolve(pathEntry, '..', 'playwright/index.mjs');
      try {
        return await import(pathToFileURL(candidate).href);
      } catch (_) {
        // Keep scanning package-manager injected node_modules paths.
      }
    }
    throw directImportError;
  }
}

function trackPageRequestDrain(page) {
  const active = new Set();
  let drainWaiters = [];
  const tracked = request => new URL(request.url()).pathname !== '/api/events';
  page.on('request', request => {
    if (tracked(request)) active.add(request);
  });
  const complete = request => {
    if (!active.delete(request) || active.size) return;
    const waiters = drainWaiters;
    drainWaiters = [];
    waiters.forEach(resolve => resolve());
  };
  page.on('requestfinished', complete);
  page.on('requestfailed', complete);
  return async () => {
    do {
      if (active.size) await new Promise(resolve => drainWaiters.push(resolve));
      await page.evaluate(() => new Promise(resolve => {
        requestAnimationFrame(() => requestAnimationFrame(resolve));
      }));
    } while (active.size);
  };
}

async function injectStressState(page) {
  await page.evaluate(() => {
    const longPath = '/Users/dev/source/android/FixThis/sample/src/main/java/io/github/beyondwin/fixthis/sample/screens/DiagnosticsScreen.kt:63:VeryLongComposableNameWithoutNaturalBreakpoints'.repeat(2);
    const stalenessBanner = document.getElementById('stalenessBanner');
    stalenessBanner.hidden = false;
    stalenessBanner.dataset.severity = 'critical';
    stalenessBanner.querySelector('[data-headline]').textContent = 'Build output is stale';
    stalenessBanner.querySelector('[data-detail]').textContent = longPath;

    const connectionCard = document.getElementById('connectionCard');
    connectionCard.dataset.connectionState = 'reconnect';
    document.getElementById('connectionHeadline').textContent = 'Connection paused';
    document.getElementById('connectionMessage').textContent = 'Could not connect to FixThis bridge while preserving the current annotation workspace.';
    document.getElementById('connectionDetails').open = true;
    document.getElementById('connectionDetailsBody').textContent =
      'Bridge timed out while reading current screen. Raw detail: ' + longPath;

    document.getElementById('deviceName').textContent = 'Pixel Fold Extremely Long Device Name';
    document.getElementById('deviceConnectionState').textContent = 'Unavailable because bridge timed out';
    const status = document.getElementById('error');
    status.hidden = false;
    status.className = 'global-status status-warning';
    status.textContent =
      'Copied, but MCP handoff status was not updated. Copy again after the connection recovers to update item lifecycle metadata. ' + longPath;

    document.getElementById('sessionCount').textContent = '2';
    const draftLockBar = document.getElementById('draftLockBar');
    draftLockBar.hidden = false;
    draftLockBar.textContent = 'Locked: Session 2 · Preview preview-stress';
    const staleNotice = document.getElementById('canvasStaleNotice');
    staleNotice.hidden = false;
    staleNotice.querySelector('[data-stale-title]')?.replaceChildren('Recovered draft');
    staleNotice.querySelector('[data-stale-detail]')?.replaceChildren('Live preview paused for this frozen frame.');
    staleNotice.querySelector('[data-use-latest]')?.replaceChildren('Use latest frame');
    document.getElementById('sessions').innerHTML =
      '<div class="history-item session-row" role="button" tabindex="0" data-session-id="session-1">' +
        '<span class="hi-head">' +
          '<span class="hi-title">Session 1</span>' +
          '<button type="button" class="hi-del" aria-label="Delete history item Session 1">x</button>' +
        '</span>' +
        '<span class="hi-meta">1 screen · May 13 · 21:06</span>' +
        '<span class="hi-stats"><span class="hi-pip open">1 open</span></span>' +
        '<span class="hi-strip"><span class="hi-strip-cell"></span></span>' +
      '</div>' +
      '<div class="history-item session-row is-active" role="button" tabindex="0" data-session-id="session-2">' +
        '<span class="hi-head">' +
          '<span class="hi-title">Session 2</span>' +
          '<button type="button" class="hi-del" aria-label="Delete history item Session 2">x</button>' +
        '</span>' +
        '<span class="hi-meta">1 screen · May 13 · 21:06</span>' +
        '<span class="hi-stats"><span class="hi-pip open">2 open</span><span class="hi-pip done">0 resolved</span></span>' +
        '<span class="hi-strip"><span class="hi-strip-cell"></span><span class="hi-strip-cell"></span></span>' +
      '</div>' +
      '<button type="button" class="history-item history-add-row" aria-label="Start annotating">' +
        '<svg viewBox="0 0 24 24" fill="none" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 5v14"/><path d="M5 12h14"/></svg>' +
      '</button>';

    const previewSvg =
      '<svg xmlns="http://www.w3.org/2000/svg" width="392" height="852" viewBox="0 0 392 852">' +
        '<rect width="392" height="852" fill="#f7faf8"/>' +
        '<text x="48" y="96" font-size="28" font-family="Arial" fill="#10201c">FixThis Studio</text>' +
        '<rect x="32" y="140" width="328" height="128" rx="12" fill="#ffffff"/>' +
        '<rect x="32" y="292" width="328" height="128" rx="12" fill="#ffffff"/>' +
        '<rect x="32" y="444" width="328" height="128" rx="12" fill="#ffffff"/>' +
      '</svg>';
    const badge = document.getElementById('previewFrameStatus');
    badge.dataset.state = 'frozen';
    badge.textContent = 'Frozen for annotation';
    document.getElementById('snapshot').innerHTML =
      '<div id="annotateHintSlot" class="annotate-hint-slot" aria-live="polite">' +
        '<div id="annotateHint" class="annotate-hint">Annotate mode</div>' +
      '</div>' +
      '<div id="snapshotFrame" class="snapshot-frame" data-mode="frozen">' +
        '<img id="snapshotImage" alt="FixThis preview" aria-label="FixThis preview" src="data:image/svg+xml,' + encodeURIComponent(previewSvg) + '">' +
        '<div id="selectionOverlay" class="selection-overlay"></div>' +
      '</div>';

    const pendingRecoveryBanner = document.getElementById('pendingRecoveryBanner');
    pendingRecoveryBanner.hidden = false;
    pendingRecoveryBanner.className = 'annotation-banner annotation-banner-warn pending-recovery-banner';
    pendingRecoveryBanner.setAttribute('role', 'status');
    pendingRecoveryBanner.setAttribute('aria-live', 'polite');
    pendingRecoveryBanner.innerHTML =
        '<div class="pending-recovery-copy" data-pending-recovery-copy>' +
          '<strong>Unsaved 1 annotation found</strong>' +
          '<div>Recover restores the frozen preview and pins from this session.</div>' +
        '</div>' +
        '<div class="annotation-actions pending-recovery-actions">' +
          '<button type="button" class="annotation-done">Recover</button>' +
          '<button type="button" class="annotation-done">Recapture</button>' +
          '<button type="button" class="annotation-danger">Discard</button>' +
        '</div>';
    document.getElementById('pendingItems').innerHTML =
      '<div class="activity-drift-warning" role="status" aria-live="polite" data-activity-drift>' +
        '<div class="activity-drift-warning-body">' +
          '<div class="activity-drift-warning-title">Activity changed during freeze</div>' +
          '<div class="activity-drift-warning-detail">Frozen: io.github.beyondwin.fixthis.sample.MainActivity · Now: io.github.beyondwin.fixthis.sample.DeepLinkReviewActivityWithLongName</div>' +
        '</div>' +
        '<button type="button" class="activity-drift-warning-button" data-activity-drift-restart>Start new freeze</button>' +
      '</div>';

    document.getElementById('draftItems').innerHTML =
      '<div class="ann-list">' +
        '<button type="button" class="ann-row saved-item-row" data-phase="in_progress">' +
          '<span class="ann-row-num">1</span><span class="ann-row-body"><span class="ann-row-title">Agent working</span><span class="ann-row-comment">Agent note should wrap and remain readable.</span></span><span class="ann-row-status st-in-progress">In Progress</span>' +
        '</button>' +
        '<button type="button" class="ann-row saved-item-row" data-phase="needs_clarification">' +
          '<span class="ann-row-num">2</span><span class="ann-row-body"><span class="ann-row-title">Question for user</span><span class="ann-row-comment">Needs clarification should not look resolved.</span></span><span class="ann-row-status st-needs-clarification">Needs Clarification</span>' +
        '</button>' +
        '<button type="button" class="ann-row saved-item-row" data-phase="wont_fix">' +
          "<span class=\"ann-row-num\">3</span><span class=\"ann-row-body\"><span class=\"ann-row-title\">Won't fix</span><span class=\"ann-row-comment\">Terminal but not successful.</span></span><span class=\"ann-row-status st-wont-fix\">Won't Fix</span>" +
        '</button>' +
      '</div>' +
      '<div class="annotation-detail" data-phase="resolved">' +
        '<div class="annotation-banner annotation-banner-done">' +
          '<div>Agent completed</div>' +
          '<pre class="annotation-summary">' + longPath + '</pre>' +
        '</div>' +
      '</div>';
    document.getElementById('draftItems').insertAdjacentHTML('beforeend',
      '<details class="evidence-details" open>' +
        '<summary>Evidence</summary>' +
        '<div class="evidence-grid">' +
          '<span>Target</span><strong>Button "Checkout"</strong>' +
          '<span>Bounds</span><strong>70,110 - 330,190</strong>' +
          '<span>Source</span><strong>' + longPath + '</strong>' +
        '</div>' +
      '</details>'
    );
  });
}

async function assertNoHorizontalOverflow(page, viewportName) {
  const failures = await page.evaluate(() => {
    const selectors = [
      'html',
      'body',
      '.studio-shell',
      '.studio-topbar',
      '.studio-context',
      '.studio-actions',
      '.studio-body',
      '#error',
      '#connectionDetailsBody',
      '#stalenessBanner',
      '.annotation-summary',
      '.activity-drift-warning',
      '.evidence-details',
      '.evidence-grid',
      '#previewFrameStatus',
      '#draftLockBar',
      '#sessionBoundarySheet',
    ];
    return selectors.flatMap(selector => Array.from(document.querySelectorAll(selector)).map(element => {
      const overflow = element.scrollWidth - element.clientWidth;
      return {
        selector,
        overflow,
        clientWidth: element.clientWidth,
        scrollWidth: element.scrollWidth,
      };
    })).filter(result => result.overflow > 1);
  });
  assert.deepEqual(failures, [], `${viewportName} has horizontal overflow`);
}

async function expectVisibleText(page, text) {
  const visible = await page.locator(`text=${text}`).first().isVisible();
  if (!visible) throw new Error(`Expected visible text: ${text}`);
}

async function assertHistoryRowsAreStacked(page, viewportName) {
  const failures = await page.evaluate(() =>
    Array.from(document.querySelectorAll('.session-row')).map(element => {
      const style = getComputedStyle(element);
      const childBottom = Math.max(...Array.from(element.children).map(child => child.getBoundingClientRect().bottom));
      const rowBottom = element.getBoundingClientRect().bottom;
      return {
        display: style.display,
        clippedBy: childBottom - rowBottom,
        text: element.querySelector('.hi-title')?.textContent || '',
      };
    }).filter(result => result.display !== 'grid' || result.clippedBy > 1)
  );
  assert.deepEqual(failures, [], `${viewportName} has compressed history rows`);

  const activeRowClipping = await page.evaluate(() => {
    if (window.innerWidth > 1060) return null;
    const activeRow = document.querySelector('.session-row.is-active');
    const history = document.querySelector('.studio-history');
    if (!activeRow || !history) return null;
    if (getComputedStyle(history).display === 'none') return null;
    return activeRow.getBoundingClientRect().bottom - history.getBoundingClientRect().bottom;
  });
  assert.ok(activeRowClipping == null || activeRowClipping <= 1, `${viewportName} clips the active history row`);
}

async function assertPreviewFrameMatchesImage(page, viewportName) {
  await page.locator('#snapshotImage').waitFor({ state: 'visible' });
  await page.waitForFunction(() => {
    const image = document.getElementById('snapshotImage');
    return image?.complete && image.naturalWidth > 0 && image.naturalHeight > 0;
  });
  const mismatch = await page.evaluate(() => {
    const frame = document.getElementById('snapshotFrame');
    const image = document.getElementById('snapshotImage');
    const overlay = document.getElementById('selectionOverlay');
    if (!frame || !image || !overlay) return { missing: true };
    const frameBox = frame.getBoundingClientRect();
    const imageBox = image.getBoundingClientRect();
    const overlayBox = overlay.getBoundingClientRect();
    return {
      frameImageWidthDelta: Math.abs(frameBox.width - imageBox.width),
      frameImageHeightDelta: Math.abs(frameBox.height - imageBox.height),
      overlayImageWidthDelta: Math.abs(overlayBox.width - imageBox.width),
      overlayImageHeightDelta: Math.abs(overlayBox.height - imageBox.height),
    };
  });
  assert.deepEqual(
    Object.fromEntries(Object.entries(mismatch).filter(([, value]) => value > 1 || value === true)),
    {},
    `${viewportName} preview frame does not match image bounds`,
  );
}

async function assertPreviewFrameStatusBadge(page, viewportName) {
  const failure = await page.evaluate(() => {
    const badge = document.getElementById('previewFrameStatus');
    if (!badge) return { missing: true };
    const box = badge.getBoundingClientRect();
    const bar = document.getElementById('canvasToolbar').getBoundingClientRect();
    const frame = document.getElementById('snapshotFrame').getBoundingClientRect();
    return {
      text: badge.textContent?.trim() || '',
      outsideToolbar: box.left < bar.left - 1 || box.right > bar.right + 1 || box.top < bar.top - 1 || box.bottom > bar.bottom + 1,
      coversFrame: box.bottom > frame.top + 1,
      overflow: badge.scrollWidth - badge.clientWidth,
    };
  });
  assert.deepEqual(
    Object.fromEntries(Object.entries(failure).filter(([key, value]) => {
      if (key === 'missing') return value === true;
      if (key === 'text') return value !== 'Frozen for annotation';
      if (typeof value === 'number') return value > 1;
      if (typeof value === 'boolean') return value === true;
      return true;
    })),
    {},
    `${viewportName} preview frame status badge is invalid`,
  );
}

async function assertAnnotateModeBadgeDoesNotWrap(page, viewportName) {
  const failure = await page.evaluate(() => {
    const badge = document.getElementById('annotateHint');
    if (!badge) return { missing: true };
    const style = getComputedStyle(badge);
    const box = badge.getBoundingClientRect();
    return {
      text: badge.textContent?.trim() || '',
      whiteSpace: style.whiteSpace,
      wrappedHeight: box.height,
    };
  });
  assert.deepEqual(
    Object.fromEntries(Object.entries(failure).filter(([key, value]) => {
      if (key === 'missing') return value === true;
      if (key === 'text') return value !== 'Annotate mode';
      if (key === 'whiteSpace') return value !== 'nowrap';
      if (key === 'wrappedHeight') return value > 32;
      return true;
    })),
    {},
    `${viewportName} annotate mode badge wraps`,
  );
}

async function assertPendingRecoveryBannerIsReadable(page, viewportName) {
  const failure = await page.evaluate(() => {
    const banners = document.querySelectorAll('#pendingRecoveryBanner');
    const banner = document.getElementById('pendingRecoveryBanner');
    const text = banner?.querySelector('[data-pending-recovery-copy]') || banner?.firstElementChild;
    const actions = banner?.querySelector('.annotation-actions');
    if (!banner || !text || !actions) return { missing: true };
    const textBox = text.getBoundingClientRect();
    const actionsBox = actions.getBoundingClientRect();
    const bannerBox = banner.getBoundingClientRect();
    const actionButtons = Array.from(actions.querySelectorAll('button'));
    const clippedButtons = actionButtons.filter(button => {
      const box = button.getBoundingClientRect();
      return box.left < bannerBox.left - 1 || box.right > bannerBox.right + 1;
    }).map(button => button.textContent);
    return {
      bannerCount: banners.length,
      stacked: actionsBox.top >= textBox.bottom - 1,
      clippedButtons,
      textOverflow: text.scrollWidth - text.clientWidth,
      actionsOverflow: actions.scrollWidth - actions.clientWidth,
    };
  });
  assert.deepEqual(
    Object.fromEntries(Object.entries(failure).filter(([key, value]) => {
      if (key === 'missing') return value === true;
      if (key === 'bannerCount') return value !== 1;
      if (Array.isArray(value)) return value.length > 0;
      if (typeof value === 'number') return value > 1;
      if (typeof value === 'boolean') return value === false;
      return true;
    })),
    {},
    `${viewportName} pending recovery banner is cramped`,
  );
}

async function assertCanvasStaleNoticeIsCompact(page, viewportName) {
  const failure = await page.evaluate(() => {
    const notice = document.getElementById('canvasStaleNotice');
    const copy = notice?.querySelector('.canvas-stale__copy');
    const action = notice?.querySelector('[data-use-latest]');
    const frame = document.getElementById('snapshotFrame');
    const toolbar = document.querySelector('.canvas-toolbar');
    if (!notice || !copy || !action || !frame || !toolbar) return { missing: true };
    const noticeBox = notice.getBoundingClientRect();
    const frameBox = frame.getBoundingClientRect();
    const canvas = document.querySelector('.studio-canvas').getBoundingClientRect();
    const toolbarBox = toolbar.getBoundingClientRect();
    return {
      tooTall: noticeBox.height > 76,
      outsideCanvas: noticeBox.left < canvas.left - 1 || noticeBox.right > canvas.right + 1,
      coversImage: noticeBox.top < Math.min(frameBox.bottom, document.getElementById('snapshot').getBoundingClientRect().bottom) - 1,
      coversDock: noticeBox.bottom > document.querySelector('.canvas-dock').getBoundingClientRect().top + 1,
      overlapsToolbar: noticeBox.top < toolbarBox.bottom - 1,
      textOverflow: copy.scrollWidth - copy.clientWidth,
      actionsOverflow: action.scrollWidth - action.clientWidth,
    };
  });
  assert.deepEqual(
    Object.fromEntries(Object.entries(failure).filter(([key, value]) => {
      if (key === 'missing') return value === true;
      if (typeof value === 'number') return value > 1;
      return value === true;
    })),
    {},
    `${viewportName} stale frame notice is not compact`,
  );
}

async function assertCompactHistoryReachable(page, viewportName) {
  const failure = await page.evaluate(() => {
    const toggle = document.getElementById('historyToggleButton');
    const history = document.querySelector('.studio-history');
    const scrim = document.getElementById('historyDrawerScrim');
    const compact = window.innerWidth <= 1060;
    if (!compact) {
      return { desktopToggleVisible: toggle ? getComputedStyle(toggle).display !== 'none' : false };
    }
    if (!toggle || !history || !scrim) return { missing: true };
    const closedToggleVisible = getComputedStyle(toggle).display !== 'none';
    const closedHistoryOffCanvas = getComputedStyle(history).position === 'fixed';
    document.body.dataset.historyDrawerOpen = 'true';
    const openHistoryVisible = getComputedStyle(history).display !== 'none';
    const openScrimVisible = getComputedStyle(scrim).display !== 'none';
    delete document.body.dataset.historyDrawerOpen;
    return {
      closedToggleVisible,
      closedHistoryOffCanvas,
      openHistoryVisible,
      openScrimVisible,
    };
  });
  assert.deepEqual(
    Object.fromEntries(Object.entries(failure).filter(([key, value]) => {
      if (key === 'desktopToggleVisible') return value === true;
      if (key === 'missing') return value === true;
      return value === false;
    })),
    {},
    `${viewportName} compact history is not reachable`,
  );
}

async function run(baseUrl) {
  const { chromium } = await loadPlaywright();
  const browser = await chromium.launch({ headless: true });
  try {
    for (const viewport of viewports) {
      const page = await browser.newPage({ viewport: { width: viewport.width, height: viewport.height } });
      const waitForRequestDrain = trackPageRequestDrain(page);
      await page.addInitScript(() => {
        const addEventListener = EventSource.prototype.addEventListener;
        EventSource.prototype.addEventListener = function addTrackedEventListener(type, listener, options) {
          if (type !== 'snapshot' || typeof listener !== 'function') {
            return addEventListener.call(this, type, listener, options);
          }
          return addEventListener.call(this, type, function trackInitialSnapshot(event) {
            const result = listener.call(this, event);
            window.__fixthisInitialSnapshotApplied = true;
            return result;
          }, options);
        };
      });
      await page.goto(baseUrl, { waitUntil: 'domcontentloaded' });
      // Let the console's initial async refresh finish before replacing the DOM
      // with deterministic stress fixtures. EventSource opens before its initial
      // snapshot callback runs, so both barriers are required to prevent the
      // application render from erasing an injected fixture.
      await page.waitForFunction(() => (
        window.FixThisConsoleDebug?.isConsoleEventsConnected?.() === true &&
        window.__fixthisInitialSnapshotApplied === true
      ));
      await waitForRequestDrain();
      await injectStressState(page);
      await page.screenshot({
        path: resolve(outputDir, `fixthis-responsive-stress-${viewport.name}.png`),
        fullPage: true,
      });
      await expectVisibleText(page, 'Locked:');
      await expectVisibleText(page, 'Live preview paused');
      await assertNoHorizontalOverflow(page, viewport.name);
      await assertHistoryRowsAreStacked(page, viewport.name);
      await assertPreviewFrameMatchesImage(page, viewport.name);
      await assertPreviewFrameStatusBadge(page, viewport.name);
      await assertAnnotateModeBadgeDoesNotWrap(page, viewport.name);
      if (viewport.width <= 780) await page.click('#notesToggle');
      await assertPendingRecoveryBannerIsReadable(page, viewport.name);
      if (viewport.width <= 780) await page.click('#notesClose');
      await assertCanvasStaleNoticeIsCompact(page, viewport.name);
      await assertCompactHistoryReachable(page, viewport.name);
      await page.close();
    }
  } finally {
    await browser.close();
  }
}

const fixture = await startFakeBridge({ scenario: 'happy-path' });
const pageUrl = fixture.url;
try {
  await run(`${pageUrl}/`);
  console.log('Console responsive stress passed.');
} catch (error) {
  console.error(`CONSOLE_RESPONSIVE_STRESS_FAILED: ${error?.message || error}`);
  process.exitCode = 1;
} finally {
  await fixture.close();
}
