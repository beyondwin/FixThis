import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';

function load(name, expression) {
  const source = readFileSync(new URL('../fixthis-mcp/src/main/console/' + name + '.js', import.meta.url), 'utf8');
  return runInNewContext(source + '\n' + expression);
}

test('Point rail separates equal anchors, keeps the active pin and groups without loss', () => {
  const layout = load('presentation/pinRail', 'layoutPins');
  const pins = Array.from({length: 6}, (_, i) => ({number: 101 + i, y: 200, active: i === 4}));
  assert.deepEqual(Array.from(layout(pins, 800, false), p => p.center), [200,240,280,320,360,400]);
  for (const touch of [false,true]) {
    for (const height of [90,140,230,300]) {
      const rows = layout(pins, height, touch);
      const edge = touch ? 22 : 18;
      assert.ok(rows.some(row => row.active && row.number === 105));
      assert.ok(rows[0].center >= edge && rows.at(-1).center <= height - edge);
      assert.ok(rows.every((p,i) => !i || p.center - rows[i-1].center >= (touch ? 44 : 40)));
      assert.deepEqual(Array.from(rows.flatMap(p => p.group || [p]), p => p.number).sort(), pins.map(p => p.number));
    }
  }
});

test('composition and auto-repeat never trigger draft history', () => {
  const {matchesUndo,matchesRedo} = load('undoKeymatch', '({matchesUndo,matchesRedo})');
  for (const flag of [{isComposing:true},{repeat:true},{keyCode:229}]) {
    const event = {ctrlKey:true,key:'z',...flag};
    assert.equal(matchesUndo(event), false);
    assert.equal(matchesRedo({...event,shiftKey:true}), false);
  }
});

test('natural coordinates round trip at all zoom levels and in landscape', () => {
  const project = load('annotations', 'function clamp(v,a,b){return Math.min(b,Math.max(a,v))} naturalPointFromEvent');
  for (const [width,height] of [[1080,2400],[2400,1080]]) {
    for (const zoom of [0.5,1,2]) {
      const rect = {left:100-zoom*80,top:80-zoom*120,width:width*zoom/3,height:height*zoom/3};
      const image = {naturalWidth:width,naturalHeight:height,getBoundingClientRect:()=>rect};
      const p = project({clientX:rect.left+90*zoom,clientY:rect.top+200*zoom},image);
      assert.ok(Math.abs(p.x-270)<=1 && Math.abs(p.y-600)<=1);
    }
  }
});
