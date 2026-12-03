import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createWorkoutScreen } from '../src/common/workout-screen.js';

// A fake connection, a fake phone and a clock moved by hand. Synthetic data only.
function setup({ channel = true } = {}) {
  let now = 1000;
  let next = 0;
  let phoneId = 0;
  const timers = new Map();
  const sent = [];
  const connection = {
    send({ data, success }) {
      sent.push(JSON.parse(data.str));
      success();
    },
  };
  const views = [];
  const screen = createWorkoutScreen({
    connection: channel ? connection : null,
    now: () => now,
    schedule: (callback, delay) => {
      const id = ++next;
      timers.set(id, { callback, at: now + delay });
      return id;
    },
    cancel: id => timers.delete(id),
    onChange: view => views.push(view),
  });
  const phone = (type, fields = {}) =>
    connection.onmessage({ data: JSON.stringify({ v: 1, t: type, id: 'p-' + (++phoneId), sid: '0000000a', ...fields }) });
  const welcome = () => phone('welcome', { ref: sent.filter(m => m.t === 'hello').at(-1).id });
  const rest = (rev, remainingMs) => phone('state', {
    rev, phase: 'rest', exercise: 'Ejercicio ficticio', set: 3, sets: 8, weight: '77 kg', reps: '13',
    rest: { remainingMs }, actions: ['skip_rest', 'rest_plus', 'rest_minus'],
  });
  function advance(ms) {
    const target = now + ms;
    for (;;) {
      const due = [...timers.entries()].filter(([, t]) => t.at <= target).sort((a, b) => a[1].at - b[1].at)[0];
      if (!due) break;
      timers.delete(due[0]);
      now = Math.max(now, due[1].at);
      due[1].callback();
    }
    now = target;
  }
  return { screen, sent, phone, welcome, rest, views, timers, advance, last: () => views.at(-1) };
}

test('without a channel it says so and does nothing else', () => {
  const { screen, last, timers } = setup({ channel: false });
  screen.start();
  screen.setVisible(true);
  assert.equal(last().kind, 'no_channel');
  assert.equal(timers.size, 0);
});

test('the countdown runs on the local clock and a new state corrects it', () => {
  const { screen, welcome, rest, last, advance } = setup();
  screen.start();
  welcome();
  screen.setVisible(true);
  rest(1, 154000);
  assert.equal(last().countdown, '2:34');
  advance(1000);
  assert.equal(last().countdown, '2:33');
  advance(30000);
  assert.equal(last().countdown, '2:03');
  // The phone says +15 s: same revision, a fresh state with the corrected time.
  rest(1, 135000);
  assert.equal(last().countdown, '2:15');
});

test('while the screen is hidden there are no timers, and showing it again asks for a fresh state', () => {
  const { screen, welcome, rest, timers, sent, advance } = setup();
  screen.start();
  welcome();
  screen.setVisible(true);
  rest(1, 154000);
  assert.ok(timers.size > 0);
  screen.setVisible(false);
  assert.equal(timers.size, 0);
  advance(60000);
  assert.equal(timers.size, 0);
  const before = sent.filter(m => m.t === 'get_state').length;
  screen.setVisible(true);
  assert.equal(sent.filter(m => m.t === 'get_state').length, before + 1);
});

test('the countdown timer stops when the rest ends', () => {
  const { screen, welcome, rest, phone, last, views, advance } = setup();
  screen.start();
  welcome();
  screen.setVisible(true);
  rest(1, 154000);
  phone('state', { rev: 2, phase: 'set', exercise: 'Ejercicio ficticio', set: 3, sets: 8, actions: ['complete_set'] });
  assert.equal(last().kind, 'set');
  // No more one-second ticks: nothing is drawn again while nothing changes.
  const drawn = views.length;
  advance(5000);
  assert.equal(views.length, drawn);
});

test('a lost link is retried by itself while the screen is seen', () => {
  const { screen, welcome, last, sent, advance, phone } = setup();
  screen.start();
  welcome();
  screen.setVisible(true);
  assert.equal(last().kind, 'syncing');
  // The phone stops answering pings: after two missed pongs the link counts as lost.
  advance(15000 + 5000);
  advance(10000 + 5000);
  assert.equal(last().kind, 'disconnected');
  const hellos = sent.filter(m => m.t === 'hello').length;
  advance(5000);
  assert.equal(sent.filter(m => m.t === 'hello').length, hellos + 1);
  assert.equal(last().kind, 'connecting');
  phone('welcome', { sid: '0000000b', ref: sent.filter(m => m.t === 'hello').at(-1).id });
  assert.equal(last().kind, 'syncing');
});

test('a hello nobody answers is repeated, and destroy leaves nothing behind', () => {
  const { screen, last, sent, advance, timers } = setup();
  screen.start();
  screen.setVisible(true);
  assert.equal(last().kind, 'connecting');
  advance(10000);
  assert.equal(sent.filter(m => m.t === 'hello').length, 2);
  screen.destroy();
  assert.equal(timers.size, 0);
  const count = sent.length;
  advance(120000);
  assert.equal(sent.length, count);
});
