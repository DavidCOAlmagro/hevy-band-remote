import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { runInNewContext } from 'node:vm';

const source = readFileSync(new URL('../src/pages/index/index.ux', import.meta.url), 'utf8');
const script = source.match(/<script>([\s\S]*?)<\/script>/)[1];

function makeProbe({ disk = new Map(), modules = {}, now = 100000 } = {}) {
  const calls = { vibration: [], screen: [], exit: 0 };
  let interval;
  const platform = {
    '@system.storage': {
      get: ({ key, success }) => success(disk.get(key) ?? ''),
      set: ({ key, value, success }) => {
        disk.set(key, value);
        success();
      },
    },
    '@system.vibrator': {
      vibrate: ({ mode }) => calls.vibration.push(mode),
    },
    '@system.brightness': {
      setKeepScreenOn: (request) => calls.screen.push(request),
    },
    ...modules,
  };
  const definition = runInNewContext(script.replace('export default', 'result ='), {
    result: null,
    require: (name) => platform[name],
    Date: class extends Date {
      static now() { return now; }
    },
    setInterval: (callback, delay) => {
      assert.equal(delay, 1000);
      interval = callback;
      return 1;
    },
    clearInterval: (id) => {
      assert.equal(id, 1);
      interval = undefined;
    },
  });
  const page = {
    ...definition,
    ...definition.private,
    $valid: true,
    $app: { exit: () => { calls.exit += 1; } },
  };
  return {
    page,
    calls,
    advance: (milliseconds) => { now += milliseconds; },
    tick: () => interval?.(),
  };
}

test('short and long request their own mode and show independent feedback', () => {
  const probe = makeProbe();
  probe.page.vibrateShort();
  probe.page.vibrateLong();
  assert.deepEqual(probe.calls.vibration, ['short', 'long']);
  assert.equal(probe.page.shortLabel, 'Short: sent');
  assert.equal(probe.page.longLabel, 'Long: sent');

  const unavailable = makeProbe({ modules: { '@system.vibrator': undefined } });
  unavailable.page.vibrateShort();
  unavailable.page.vibrateLong();
  assert.equal(unavailable.page.shortLabel, 'Short: failed');
  assert.equal(unavailable.page.longLabel, 'Long: failed');
});

test('keep-screen requests, callbacks, and cleanup preserve an independent exit', () => {
  const { page, calls } = makeProbe();
  page.onInit();
  page.toggleScreen();
  const enable = calls.screen[0];
  assert.equal(enable.keepScreenOn, true);
  assert.equal(page.screenStatus, 'Screen: requested');
  enable.success();
  assert.equal(page.screenStatus, 'Keep on: accepted');
  page.toggleScreen();
  const disable = calls.screen[1];
  assert.equal(disable.keepScreenOn, false);
  disable.fail('', 200);
  enable.success();
  assert.equal(page.screenStatus, 'Screen: error 200');

  page.exitApp();
  assert.equal(calls.exit, 1);
  page.onDestroy();
  assert.equal(calls.screen[2].keepScreenOn, false);

  const unavailable = makeProbe({ modules: { '@system.brightness': undefined } });
  unavailable.page.toggleScreen();
  assert.equal(unavailable.page.screenStatus, 'Screen: failed');
});

test('the elapsed clock catches up across a suspension even when ticks stop', () => {
  const probe = makeProbe();
  probe.page.onInit();
  probe.page.onShow();
  const firstShow = probe.page.showTime;
  probe.advance(1000);
  probe.tick();
  probe.page.onHide();
  probe.advance(60000);
  probe.page.onShow();
  assert.equal(probe.page.elapsed, 61);
  assert.equal(probe.page.ticks, 1);
  assert.notEqual(probe.page.showTime, firstShow);
  assert.notEqual(probe.page.hideTime, '--:--:--');
  probe.advance(1000);
  probe.tick();
  assert.equal(probe.page.ticks, 2);
});

test('reopening restores the start and last hide and destroy marks', () => {
  const disk = new Map();
  const first = makeProbe({ disk });
  first.page.onInit();
  assert.equal(first.page.storageStatus, 'Start saved');
  first.advance(1000);
  first.page.onHide();
  first.advance(1000);
  first.page.onDestroy();
  first.tick();
  assert.equal(first.page.ticks, 0);

  const reopened = makeProbe({ disk, now: 104000 });
  reopened.page.onInit();
  reopened.page.onShow();
  assert.equal(reopened.page.storageStatus, 'Start restored');
  assert.equal(reopened.page.startTime, first.page.startTime);
  assert.equal(reopened.page.elapsed, 4);
  assert.equal(reopened.page.ticks, 0);
  assert.equal(reopened.page.hideTime, first.page.hideTime);
  assert.notEqual(reopened.page.destroyTime, '--:--:--');
  assert.notEqual(reopened.page.destroyTime, reopened.page.hideTime);
});

test('storage errors are visible and a failed read leaves the timer usable', () => {
  const probe = makeProbe({
    modules: {
      '@system.storage': {
        get: ({ fail }) => fail(),
        set: ({ fail }) => fail(),
      },
    },
  });
  probe.page.onInit();
  assert.equal(probe.page.storageStatus, 'Local read failed');
  probe.advance(1000);
  probe.tick();
  assert.equal(probe.page.elapsed, 1);
  probe.page.onHide();
  assert.equal(probe.page.storageStatus, 'Local save failed');
});

test('the probe opens the simulated series page', () => {
  let uri;
  const { page } = makeProbe({
    modules: { '@system.router': { push(request) { uri = request.uri; } } },
  });
  page.openWorkout();
  assert.equal(uri, '/pages/workout');
});
