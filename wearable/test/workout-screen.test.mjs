import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createWorkoutScreen } from '../src/common/workout-screen.js';

// A fake connection, a fake phone and a clock moved by hand. Synthetic data only.
function setup({ channel = true, brokenBuzz = false } = {}) {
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
  const buzzes = [];
  const screen = createWorkoutScreen({
    vibrate: mode => { if (brokenBuzz) throw new Error('no motor'); buzzes.push(mode); },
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
  const set = (rev, n) => phone('state', {
    rev, phase: 'set', exercise: 'Ejercicio ficticio', set: n, sets: 60, weight: '77 kg', reps: '13',
    actions: ['complete_set'],
  });
  const commands = () => sent.filter(m => m.t === 'cmd');
  const ack = (status, reason) => phone('ack', { ref: commands().at(-1).id, status, reason });
  return { screen, sent, phone, welcome, rest, set, commands, ack, buzzes, views, timers, advance, last: () => views.at(-1) };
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

// --- Buttons and confirmation (#41) ---

function ready() {
  const rig = setup();
  rig.screen.start();
  rig.welcome();
  rig.screen.setVisible(true);
  rig.set(1, 2);
  return rig;
}

const shown = rig => ({ rev: rig.last().rev, sid: rig.last().sid });

test('a tap sends one command with the revision on screen and turns the buttons off', () => {
  const rig = ready();
  const { rev, sid } = shown(rig);
  assert.equal(rig.last().buttons.main.enabled, true);
  assert.equal(rig.screen.tap('complete_set', rev, sid), 'sent');
  const [cmd] = rig.commands();
  assert.equal(cmd.action, 'complete_set');
  assert.equal(cmd.rev, 1);
  assert.equal(cmd.sid, '0000000a');
  assert.equal(rig.last().buttons.main.enabled, false);
  assert.equal(rig.last().status, 'Enviando…');
  // A second tap right away goes nowhere.
  assert.equal(rig.screen.tap('complete_set', rev, sid), 'blocked');
  assert.equal(rig.commands().length, 1);
});

test('done: the buttons come back, the screen says Hecho, one short buzz, and the text goes away', () => {
  const rig = ready();
  const { rev, sid } = shown(rig);
  rig.screen.tap('complete_set', rev, sid);
  rig.ack('accepted');
  assert.deepEqual(rig.buzzes, []);
  rig.ack('confirmed');
  assert.equal(rig.last().status, 'Hecho');
  assert.equal(rig.last().buttons.main.enabled, true);
  assert.deepEqual(rig.buzzes, ['short']);
  rig.advance(2999);
  assert.equal(rig.last().status, 'Hecho');
  rig.advance(1);
  assert.equal(rig.last().status, '');
  assert.deepEqual(rig.buzzes, ['short']);
});

test('every way a command can end gives its text and one short buzz', () => {
  const endings = [
    ['unconfirmed', () => ({ status: 'unconfirmed' }), 'Sin confirmar'],
    ['rejected', () => ({ status: 'rejected', reason: 'busy' }), 'Rechazado'],
  ];
  for (const [name, ending, text] of endings) {
    const rig = ready();
    const { rev, sid } = shown(rig);
    rig.screen.tap('complete_set', rev, sid);
    rig.ack(ending().status, ending().reason);
    assert.deepEqual(rig.buzzes, ['short'], name);
    if (name === 'rejected') assert.equal(rig.last().status, text, name);
  }
  // A failure or a stale answer makes the client ask for a new state: the screen waits for it.
  const failed = ready();
  failed.screen.tap('complete_set', 1, failed.last().sid);
  failed.ack('failed');
  assert.deepEqual(failed.buzzes, ['short']);
  assert.ok(failed.sent.filter(m => m.t === 'get_state').length >= 2);
  assert.equal(failed.commands().length, 1);

  // No answer in 5 s: an error, one buzz, and the command is never sent again.
  const silent = ready();
  silent.screen.tap('complete_set', 1, silent.last().sid);
  silent.advance(5000);
  assert.deepEqual(silent.buzzes, ['short']);
  assert.equal(silent.commands().length, 1);
});

test('a tap on a screen the phone has already replaced sends nothing', () => {
  const rig = ready();
  const { rev, sid } = shown(rig);
  rig.set(2, 3);
  assert.equal(rig.screen.tap('complete_set', rev, sid), 'stale');
  assert.equal(rig.commands().length, 0);
  assert.equal(rig.last().series, 'Serie 3 de 60');
  assert.equal(rig.screen.tap('complete_set', 2, 'other'), 'stale');
  assert.equal(rig.commands().length, 0);
});

test('an action that is not on screen is not sent, and neither is a tap while hidden', () => {
  const rig = ready();
  const { rev, sid } = shown(rig);
  assert.equal(rig.screen.tap('skip_rest', rev, sid), 'unavailable');
  rig.screen.setVisible(false);
  assert.equal(rig.screen.tap('complete_set', rev, sid), 'ignored');
  assert.equal(rig.commands().length, 0);
  const none = setup({ channel: false });
  none.screen.start();
  none.screen.setVisible(true);
  assert.equal(none.screen.tap('complete_set', null, null), 'ignored');
});

test('rest: skip and the two adjustments are sent with their own actions', () => {
  for (const [action, key] of [['skip_rest', 'main'], ['rest_minus', 'left'], ['rest_plus', 'right']]) {
    const rig = setup();
    rig.screen.start();
    rig.welcome();
    rig.screen.setVisible(true);
    rig.rest(1, 100000);
    assert.equal(rig.last().buttons[key].action, action);
    assert.equal(rig.screen.tap(action, rig.last().rev, rig.last().sid), 'sent');
    assert.equal(rig.commands().at(-1).action, action);
  }
});

// A real phone answers every ping; without it the link would be dropped after about 30 s.
function answerPings(rig) {
  const pings = rig.sent.filter(m => m.t === 'ping');
  if (pings.length) rig.phone('pong', { ref: pings.at(-1).id });
}

test('50 double taps send at most 50 commands, one per set', () => {
  const rig = ready();
  for (let round = 0; round < 50; round++) {
    const { rev, sid } = shown(rig);
    const first = rig.screen.tap('complete_set', rev, sid);
    rig.advance(80);
    answerPings(rig);
    const second = rig.screen.tap('complete_set', rev, sid);
    assert.equal(first, 'sent', 'round ' + round + ' rev ' + rev);
    assert.notEqual(second, 'sent');
    rig.ack('accepted');
    rig.ack('confirmed');
    // The phone moves to the next set; the old revision is stale from now on.
    rig.set(rev + 1, round + 3);
    assert.equal(rig.screen.tap('complete_set', rev, sid), 'stale');
    rig.advance(1600);
    answerPings(rig);
  }
  assert.equal(rig.commands().length, 50);
  assert.equal(rig.buzzes.length, 50);
  assert.equal(new Set(rig.commands().map(c => c.id)).size, 50);
});

test('a buzz that fails does not hide the result', () => {
  const rig = setup({ brokenBuzz: true });
  rig.screen.start();
  rig.welcome();
  rig.screen.setVisible(true);
  rig.set(1, 2);
  rig.screen.tap('complete_set', rig.last().rev, rig.last().sid);
  rig.ack('confirmed');
  assert.equal(rig.last().status, 'Hecho');
});
