import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { runInNewContext } from 'node:vm';
import { createWorkoutPreview } from '../src/common/workout-preview.js';

const pageSource = readFileSync(new URL('../src/pages/workout/workout.ux', import.meta.url), 'utf8');

function setup() {
  let now = 1000;
  let next = 0;
  let exits = 0;
  const timers = new Map();
  const script = pageSource.match(/<script>([\s\S]*?)<\/script>/)[1]
    .replace(/^import .*$/m, '').replace('export default', 'result =');
  const definition = runInNewContext(script, {
    result: null,
    createWorkoutPreview,
    Date: { now: () => now },
    setTimeout(callback, delay) {
      const timer = ++next;
      timers.set(timer, { callback, at: now + delay });
      return timer;
    },
    clearTimeout(id) {
      timers.delete(id);
    },
  });
  const page = {
    ...definition, ...definition.private,
    $app: { exit: () => { exits += 1; } },
  };
  page.onInit();
  page.onShow();

  function advance(milliseconds) {
    const target = now + milliseconds;
    for (;;) {
      const entry = [...timers].sort(([, a], [, b]) => a.at - b.at)[0];
      if (!entry || entry[1].at > target) break;
      const [id, { callback, at }] = entry;
      timers.delete(id);
      now = at;
      callback();
    }
    now = target;
  }

  return { page, advance, timers, exitCount: () => exits };
}

test('confirmation appears in a separate tap target', () => {
  const slots = [...pageSource.matchAll(/<div class="slot">([\s\S]*?)<\/div>/g)];
  assert.equal(slots.length, 2);
  assert.match(slots[0][1], /@click="request"/);
  assert.match(slots[0][1], /@click="cancelConfirmation"/);
  assert.doesNotMatch(slots[0][1], /@click="confirm"/);
  assert.match(slots[1][1], /if="{{confirming}}"[^>]+@click="confirm"/);
});

test('a double confirmation completes only the displayed series', () => {
  const { page, advance } = setup();
  assert.equal(page.exercise, 'Press banca');
  assert.equal(page.series, 'Serie 2 de 4');
  assert.equal(page.count, 'Acciones: 0');
  page.request();
  assert.equal(page.confirming, true);
  assert.equal(page.count, 'Acciones: 0');
  page.confirm();
  page.confirm();
  assert.equal(page.confirming, false);
  assert.equal(page.canStart, false);
  assert.equal(page.status, 'Enviada');
  assert.equal(page.count, 'Acciones: 1');
  assert.equal(page.series, 'Serie 2 de 4');
  advance(350);
  assert.equal(page.series, 'Serie 3 de 4');
  assert.equal(page.count, 'Acciones: 1');
  assert.equal(page.status, 'Serie confirmada');
  assert.equal(page.canStart, true);
});

test('cancelling or hiding clears a confirmation and closing cancels pending work', () => {
  const { page, timers, exitCount, advance } = setup();
  page.request();
  page.cancelConfirmation();
  page.confirm();
  assert.equal(page.count, 'Acciones: 0');
  page.request();
  page.onHide();
  assert.equal(page.confirming, false);
  page.confirm();
  assert.equal(page.count, 'Acciones: 0');
  page.onShow();
  page.request();
  page.confirm();
  page.exit();
  assert.equal(exitCount(), 1);
  page.onDestroy();
  assert.equal(timers.size, 0);
  advance(1000);
  assert.equal(page.series, 'Serie 2 de 4');
});
