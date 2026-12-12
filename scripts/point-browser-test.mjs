import { test } from 'node:test';
import assert from 'node:assert/strict';
import { chromium } from 'playwright';
import { startFakeBridge } from './console-fixture/fakeBridgeServer.mjs';

async function open(t) {
  const fixture = await startFakeBridge({scenario:'happy-path'});
  t.after(() => fixture.close());
  const browser = await chromium.launch();
  t.after(() => browser.close());
  const page = await browser.newPage({viewport:{width:1440,height:900}, reducedMotion:'reduce'});
  page.setDefaultTimeout(10000);
  await page.goto(fixture.url);
  await page.waitForFunction(() => document.querySelector('#snapshotImage')?.naturalWidth);
  await page.click('#annotateToolButton');
  await page.waitForSelector('#snapshot[data-tool-mode=annotate]');
  const editor = page.locator('#annotationCommentInput');
  async function add(comment) {
    const before = await page.evaluate(() => FixThisConsoleDebug.getDraftWorkspace().items.length);
    const {x,y} = await page.locator('#snapshotImage').boundingBox();
    await page.mouse.move(x+120,y+120);
    await page.mouse.down();
    await page.mouse.move(x+40,y+40);
    await page.mouse.up();
    await page.waitForFunction(n => FixThisConsoleDebug.getDraftWorkspace().items.length === n, before+1);
    await editor.fill(comment);
  }
  return {fixture,page,editor,add};
}

test('copy fallback leaves empty pins on the frozen frame and never marks delivery', async t => {
  const {fixture,page,add} = await open(t);
  await page.route('**/handoff-preview', route => route.fulfill({body:'manual markdown'}));
  await page.evaluate(() => {
    Object.defineProperty(navigator,'clipboard',{value:{writeText:async () => {throw Error('denied');}}});
    document.execCommand = () => false;
  });
  await add('첫 번째');
  await add('두 번째');
  await add('');
  await page.click('#copyPromptButton');
  await page.waitForSelector('#manualCopy[open]');
  assert.equal(await page.inputValue('#copyBody'), 'manual markdown');
  assert.equal(fixture.currentSession().items.length,2);
  assert.ok(!fixture.getRequestLog().some(r => /mark-handed-off|agent-handoffs/.test(r.path)));
  await page.keyboard.press('Escape');
  await page.waitForSelector('#manualCopy',{state:'hidden'});
  assert.equal(await page.locator('.selection-label').count(),1);
  assert.deepEqual(await page.evaluate(() => FixThisConsoleDebug.getDraftWorkspace().items.map(i=>i.comment)),['']);
});

test('resizing preserves Korean IME input, caret and keyboard access to the notes drawer', async t => {
  const {page,editor,add} = await open(t);
  await add('한글 편집');
  await editor.evaluate(el => el.setSelectionRange(2,2));
  await page.setViewportSize({width:390,height:844});
  await page.waitForSelector('body[data-notes-open]');
  for (const key of ['a','Escape','z']) {
    await editor.dispatchEvent('keydown',{key,isComposing:true,ctrlKey:key==='z',bubbles:true});
  }
  assert.deepEqual(await editor.evaluate(el => [el.value,el.selectionStart,el === document.activeElement]),['한글 편집',2,true]);
  await page.setViewportSize({width:1280,height:800});
  await page.waitForSelector('body[data-notes-open]',{state:'detached'});
  assert.equal(await editor.inputValue(),'한글 편집');
  await page.setViewportSize({width:390,height:844});
  await page.waitForSelector('body[data-notes-open]');
  await page.keyboard.press('Escape');
  await page.waitForSelector('#notesPanel',{state:'hidden'});
  await page.click('#historyToggleButton');
  await page.keyboard.press('Escape');
  await page.waitForSelector('#historyPanel',{state:'hidden'});
  assert.ok(await page.locator('#historyToggleButton').evaluate(el => el===document.activeElement));
});

test('cancel after fingerprint mismatch preserves both written and empty pins', async t => {
  const {page,add,fixture} = await open(t);
  await add('keep');
  await add('');
  fixture.rejectNextBatchForFingerprintMismatch();
  await page.click('#sendAgentButton');
  await page.waitForSelector('#sessionBoundarySheet:not([hidden])');
  await page.keyboard.press('Escape');
  await page.waitForSelector('#sessionBoundarySheet',{state:'hidden'});
  assert.deepEqual(await page.evaluate(() => FixThisConsoleDebug.getDraftWorkspace().items.map(i=>i.comment)),['keep','']);
  assert.equal(fixture.currentSession().items.length,0);
});

test('connected browser proofs select the requested serial with multiple emulators', async t => {
  const {selectProofDevice} = await import('./console-proof-device.mjs');
  const browser = await chromium.launch();
  t.after(() => browser.close());
  const page = await browser.newPage();
  await page.setContent('<select id="devicePicker"><option>first</option><option>requested</option></select>');
  await page.evaluate(() => {
    const connection = {current:{selectedDevice:null}};
    window.FixThisConsoleDebug = {getState:()=>({connection})};
    document.querySelector('select').onchange = () => setTimeout(() => {
      connection.current.selectedDevice = {serial:'requested'};
    },150);
  });
  await selectProofDevice(page, 'requested');
  assert.equal(await page.evaluate(()=>FixThisConsoleDebug.getState().connection.current.selectedDevice?.serial),'requested');
  assert.equal(await page.inputValue('#devicePicker'), 'requested');
});

test('403 provides a reload action, blocks repeat submission and retains the draft', async t => {
  const {page,add} = await open(t);
  await add('keep on reload');
  await page.route('**/api/items/batch', route => route.fulfill({status:403,json:{action:'reload_console'}}));
  await page.click('#sendAgentButton');
  await page.getByRole('button',{name:'Reload console'}).waitFor();
  assert.ok(await page.isDisabled('#sendAgentButton'));
  assert.ok(await page.isDisabled('#copyPromptButton'));
  assert.equal(await page.inputValue('#annotationCommentInput'),'keep on reload');
});

test('412 allows loading the saved session without submitting the rejected local version', async t => {
  const {page,add,fixture} = await open(t);
  await add('local');
  await page.route('**/api/items/batch', route => route.fulfill({status:412,json:{
    error:'STALE_PREVIEW',serverDraft:fixture.currentSession(),
  }}));
  await page.click('#sendAgentButton');
  await page.click('[data-boundary-action=useServer]');
  await page.waitForFunction(()=>!FixThisConsoleDebug.getDraftWorkspace().items.length);
  assert.ok(!fixture.getRequestLog().some(r=>r.path==='/api/agent-handoffs'));
});

test('a missing screenshot offers retry and no interactive coordinates', async t => {
  const {page} = await open(t);
  await page.route('**/api/preview', async route => {
    const response = await route.fetch();
    const json = await response.json();
    json.screen.screenshot = null;
    await route.fulfill({response,json});
  });
  await page.reload();
  await page.getByRole('button',{name:'Retry capture'}).waitFor();
  assert.equal(await page.locator('#snapshotImage').count(),0);
  await page.unroute('**/api/preview');
  await page.getByRole('button',{name:'Retry capture'}).click();
  await page.waitForFunction(()=>document.querySelector('#snapshotImage')?.naturalWidth);
});

test('built console exposes the frame and numeric protocol checks and renders compatibility banners', async t => {
  const {page} = await open(t);
  const result = await page.evaluate(async () => {
    await refreshSessions();
    render();
    renderPreviewRegion();
    const messages = [];
    for (const version of ['0.1','99.0']) {
      checkProtocolCompat({bridgeProtocolVersion:version});
      const banner = document.getElementById('stalenessBanner');
      messages.push([banner.hidden,banner.dataset.hash]);
    }
    return [StaleThresholdMs,compareProtocolVersion(parseProtocolVersion('1.10'),parseProtocolVersion('1.9')),messages];
  });
  assert.equal(result[0],300000);
  assert.ok(result[1]>0);
  assert.deepEqual(result[2],[[false,'protocol-sidekick-old-0.1'],[false,'protocol-console-old-99.0']]);
});

test('overflow group is operable with keyboard and the selected entry returns to the rail', async t => {
  const {page,add,editor} = await open(t);
  for (let i=1;i<=7;i++) await add('note '+i);
  await page.setViewportSize({width:1440,height:620});
  for (let i=0;i<5;i++) await page.click('#zoomOutButton');
  const group = page.locator('.selection-label').filter({hasText:/^\+/});
  await group.focus();
  const initial = await group.innerText();
  await page.setViewportSize({width:1440,height:500});
  await page.waitForFunction(previous => {
    const current = [...document.querySelectorAll('.selection-label')].find(el => el.textContent.startsWith('+'));
    return current && current.textContent !== previous;
  },initial);
  assert.ok(await group.evaluate(el => el === document.activeElement));
  await page.keyboard.press('Enter');
  const first = page.locator('#pinGroup section button').first();
  const number = (await first.innerText()).match(/^#(\d+)/)[1];
  await first.focus();
  await page.keyboard.press('Space');
  assert.equal(await editor.inputValue(),'note '+number);
  assert.equal(await page.locator('.selection-label.focused').innerText(),number);
  const targets = await page.locator('.selection-label').evaluateAll(buttons =>
    buttons.map(node=>node.getBoundingClientRect()).sort((a,b)=>a.top-b.top));
  assert.ok(targets.every((rect,i)=>i===0||rect.top>=targets[i-1].bottom));
  await page.click('[data-back-annotations]');
  assert.equal(await page.evaluate(()=>document.activeElement.dataset.focusPending),String(Number(number)-1));
});

test('screen mismatch permits only explicit force or recapture', async t => {
  const {fixture,page,add} = await open(t);
  await add('recapture this');
  fixture.rejectNextBatchForFingerprintMismatch();
  await page.click('#sendAgentButton');
  await page.click('[data-boundary-action=recapture]');
  await page.waitForSelector('#previewFrameStatus[data-state=live]');
  assert.equal(fixture.currentSession().items.length,0);
  await page.click('#annotateToolButton');
  await page.waitForSelector('#snapshot[data-tool-mode=annotate]');
  await add('force this');
  fixture.rejectNextBatchForFingerprintMismatch();
  await page.click('#sendAgentButton');
  await page.click('[data-boundary-action=force]');
  await page.waitForFunction(()=>FixThisConsoleDebug.getState().session?.items[0]?.delivery==='sent');
  assert.equal(fixture.currentSession().items.length,1);
});

test('reverse drag threshold uses natural pixels even at fractional display sizes', async t => {
  const {page} = await open(t);
  const counts = await page.evaluate(() => {
    const img = document.querySelector('#snapshotImage');
    return [7,8].map(height => {
      // The first, empty hit displays a notice and can resize the stage.
      const rect = img.getBoundingClientRect();
      for (const [type,x,y] of [['pointerdown',48,48],['pointermove',40,48-height],['pointerup',40,48-height]]) {
        img.dispatchEvent(new PointerEvent(type, {
          pointerId:1, bubbles:true,
          clientX:rect.x + x * rect.width / img.naturalWidth,
          clientY:rect.y + y * rect.height / img.naturalHeight,
        }));
      }
      return FixThisConsoleDebug.getDraftWorkspace().items.length;
    });
  });
  assert.deepEqual(counts,[0,1]);
});

test('frame updates keep the comment selection while focus is on zoom controls', async t => {
  const {page,fixture,add,editor} = await open(t);
  await add('한글 문장과 caret');
  await editor.evaluate(el => el.setSelectionRange(1,3,'backward'));
  await page.click('#zoomInButton');
  fixture.emitSessionUpdated();
  fixture.emitPreviewReady();
  await page.evaluate(() => render());
  assert.deepEqual(await editor.evaluate(el => [
    el.selectionStart,el.selectionEnd,el.selectionDirection,document.activeElement.id
  ]),[1,3,'backward','zoomInButton']);
});

test('a background bridge started by package replacement offers Open app before capture', async t => {
  const {page} = await open(t);
  let foreground = false;
  const status = () => ({
    state:foreground?'READY':'OPEN_APP',primaryAction:foreground?'CAPTURE':'OPEN_APP',connection:'connected',
    availability:{screenInteractive:true,keyguardLocked:false,appForeground:foreground,rootsCount:foreground?1:0}
  });
  await page.route('**/api/events*',route=>route.abort());
  await page.route('**/api/connection',route=>route.fulfill({json:status()}));
  await page.route('**/api/preview',async route=>{
    if(foreground) return route.continue();
    const response = await route.fetch();
    const json = await response.json();
    json.screen.screenshot = null;
    json.previewAvailable = false;
    json.readiness = {state:'CAPTURE_UNAVAILABLE',nextAction:'Retry capture'};
    await route.fulfill({response,json});
  });
  await page.route('**/api/app/launch',route=>{
    foreground = true;
    return route.fulfill({json:status()});
  });
  await page.reload();
  await page.waitForFunction(()=>FixThisConsoleDebug.getState().connection.current?.availability?.appForeground===false);
  const action = page.locator('#connectionPrimaryAction');
  assert.equal(await action.getAttribute('data-connection-action'),'OPEN_APP');
  await action.click();
  await page.waitForFunction(()=>FixThisConsoleDebug.getState().connection.current?.availability?.appForeground===true);
  assert.equal(await action.getAttribute('data-connection-action'),'CAPTURE');
});
