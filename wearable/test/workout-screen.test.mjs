import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createWorkoutScreen } from '../src/common/workout-screen.js';

// A fake connection, a fake phone and a clock moved by hand. Synthetic data only.
function setup({ channel = true, brokenBuzz = false } = {}) {
  let failing = false;
  let now = 1000;
  let next = 0;
  let phoneId = 0;
  const timers = new Map();
  const sent = [];
  const connection = {
    send({ data, success, fail }) {
      sent.push(JSON.parse(data.str));
      if (failing) fail(null, 1006);
      else success();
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
  const complete = (rev, sid) => {
    const asked = screen.tap('complete_set', rev, sid);
    return asked === 'asking' ? screen.confirm() : asked;
  };
  const ack = (status, reason) => phone('ack', { ref: commands().at(-1).id, status, reason });
  return { screen, connection, cut: value => { failing = value; }, complete, sent, phone, welcome, rest, set, commands, ack, buzzes, views, timers, advance, last: () => views.at(-1) };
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
  const { screen, welcome, set, last, sent, advance, phone } = setup();
  screen.start();
  welcome();
  screen.setVisible(true);
  assert.equal(last().kind, 'syncing');
  set(1, 2);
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

test('completing a set sends one command with the revision on screen and turns the buttons off', () => {
  const rig = ready();
  const { rev, sid } = shown(rig);
  assert.equal(rig.last().buttons.main.enabled, true);
  assert.equal(rig.screen.tap('complete_set', rev, sid), 'asking');
  assert.equal(rig.last().kind, 'confirm');
  assert.equal(rig.commands().length, 0);
  assert.equal(rig.screen.confirm(), 'sent');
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
  rig.complete(rev, sid);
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
    rig.complete(rev, sid);
    rig.ack(ending().status, ending().reason);
    assert.deepEqual(rig.buzzes, ['short'], name);
    if (name === 'rejected') assert.equal(rig.last().status, text, name);
  }
  // A failure or a stale answer makes the client ask for a new state: the screen waits for it.
  const failed = ready();
  failed.complete(1, failed.last().sid);
  failed.ack('failed');
  assert.deepEqual(failed.buzzes, ['short']);
  assert.ok(failed.sent.filter(m => m.t === 'get_state').length >= 2);
  assert.equal(failed.commands().length, 1);

  // No answer in 5 s: an error, one buzz, and the command is never sent again.
  const silent = ready();
  silent.complete(1, silent.last().sid);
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
  for (const [action, key] of [['skip_rest', 'skip'], ['rest_minus', 'left'], ['rest_plus', 'right']]) {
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
    const first = rig.complete(rev, sid);
    rig.advance(80);
    answerPings(rig);
    const second = rig.screen.confirm();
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
  rig.complete(rig.last().rev, rig.last().sid);
  rig.ack('confirmed');
  assert.equal(rig.last().status, 'Hecho');
});

test('if the set changes while the question is open, confirming sends nothing', () => {
  const rig = ready();
  const { rev, sid } = shown(rig);
  rig.screen.tap('complete_set', rev, sid);
  rig.rest(2, 90000);
  // The question stays, so a tap on its way cannot land on a rest button.
  assert.equal(rig.last().kind, 'confirm');
  assert.equal(rig.screen.tap('rest_plus', 2, sid), 'ignored');
  assert.equal(rig.screen.confirm(), 'stale');
  assert.equal(rig.last().kind, 'rest');
  assert.equal(rig.last().status, 'La serie cambió');
  assert.equal(rig.commands().length, 0);
  rig.advance(3000);
  assert.equal(rig.last().status, '');
});

test('cancel and hiding the screen drop the question, but a double tap does not', () => {
  const rig = ready();
  const { rev, sid } = shown(rig);
  rig.screen.tap('complete_set', rev, sid);
  rig.advance(200);
  rig.screen.cancelConfirmation();
  assert.equal(rig.last().kind, 'confirm');
  rig.advance(1000);
  rig.screen.cancelConfirmation();
  assert.equal(rig.last().kind, 'set');
  assert.equal(rig.screen.confirm(), 'ignored');
  rig.screen.tap('complete_set', rev, sid);
  rig.screen.setVisible(false);
  rig.screen.setVisible(true);
  assert.equal(rig.last().kind, 'set');
  assert.equal(rig.commands().length, 0);
});

test('the wake-up of the phone starts the greeting only when there is no link', () => {
  const rig = setup();
  const hellos = () => rig.sent.filter(m => m.t === 'hello').length;
  // As seen on the band: the first hello fails (1006) until the phone says something.
  rig.cut(true);
  rig.screen.start();
  rig.screen.setVisible(true);
  const before = hellos();
  rig.cut(false);
  rig.connection.onmessage({ data: 'hevy-notify-probe-v1' });
  assert.equal(hellos(), before + 1);
  rig.welcome();
  assert.equal(rig.last().kind, 'syncing');
  rig.connection.onmessage({ data: 'hevy-notify-probe-v1' });
  assert.equal(hellos(), before + 1);
});

test('a command that cannot be sent says so at once and the link is started again', () => {
  const rig = ready();
  rig.cut(true);
  rig.complete(1, rig.last().sid);
  assert.equal(rig.last().kind, 'disconnected');
  assert.match(rig.last().message, /fallido/);
  rig.cut(false);
  rig.connection.onmessage({ data: 'hevy-notify-probe-v1' });
  assert.equal(rig.last().kind, 'connecting');
  assert.equal(rig.commands().length, 1);
});

test('a short look at the band is enough to notice that the phone is gone', () => {
  const rig = ready();
  const hellos = () => rig.sent.filter(m => m.t === 'hello').length;
  rig.screen.setVisible(false);
  rig.screen.setVisible(true);
  rig.advance(4999);
  assert.equal(rig.last().kind, 'set');
  rig.advance(1);
  assert.equal(rig.last().kind, 'connecting');
  assert.equal(hellos(), 2);

  // With an answer, nothing happens.
  const fine = ready();
  fine.screen.setVisible(false);
  fine.screen.setVisible(true);
  fine.set(1, 2);
  fine.advance(6000);
  assert.equal(fine.last().kind, 'set');
});

test('the wait for a state ends when it arrives, so a later one starts from zero', () => {
  const rig = ready();
  const hellos = () => rig.sent.filter(m => m.t === 'hello').length;
  rig.screen.setVisible(false);
  rig.screen.setVisible(true);
  rig.set(1, 2);
  rig.advance(4800);
  rig.complete(1, rig.last().sid);
  rig.ack('unconfirmed');
  rig.advance(1000);
  assert.equal(hellos(), 1);
  assert.equal(rig.last().kind, 'syncing');
});

test('a doubtful result starts the wait again, even if another state was on its way', () => {
  const rig = ready();
  rig.screen.setVisible(false);
  rig.screen.setVisible(true);
  rig.advance(4500);
  rig.complete(1, rig.last().sid);
  rig.ack('unconfirmed');
  rig.advance(4900);
  assert.equal(rig.last().kind, 'syncing');
  rig.advance(100);
  assert.equal(rig.last().kind, 'connecting');
});

test('a confirmation that comes too soon never shows the "Hecho" of the previous command', () => {
  const rig = ready();
  rig.complete(1, rig.last().sid);
  rig.ack('confirmed');
  rig.set(2, 3);
  rig.advance(700);
  assert.equal(rig.screen.tap('complete_set', 2, rig.last().sid), 'asking');
  assert.equal(rig.screen.confirm(), 'blocked');
  assert.equal(rig.last().status, 'Espera y repite');
  assert.equal(rig.last().tone, 'warn');
  assert.equal(rig.commands().length, 1);
});

test('the question closes if the link is lost', () => {
  const rig = ready();
  rig.screen.tap('complete_set', 1, rig.last().sid);
  assert.equal(rig.last().kind, 'confirm');
  rig.cut(true);
  rig.advance(15000);
  assert.equal(rig.last().kind, 'disconnected');
  assert.equal(rig.screen.confirm(), 'ignored');
});

test('the call of the phone: checks a live link, waits for a hello on its way and is ignored when hidden', () => {
  const rig = ready();
  const count = type => rig.sent.filter(m => m.t === type).length;
  const wake = () => rig.connection.onmessage({ data: 'hevy-notify-probe-v1' });
  // Connected: it asks. If the phone app started again nobody answers, and it greets in 5 s.
  const asked = count('get_state');
  wake();
  wake();
  assert.equal(count('get_state'), asked + 1);
  assert.equal(count('hello'), 1);
  rig.advance(5000);
  assert.equal(count('hello'), 2);
  // That hello may still be answered.
  wake();
  assert.equal(count('hello'), 2);
  rig.advance(2000);
  wake();
  assert.equal(count('hello'), 3);
  rig.screen.setVisible(false);
  rig.advance(9000);
  wake();
  assert.equal(count('hello'), 3);
});

test('at zero the countdown stops and asks once', () => {
  const rig = setup();
  rig.screen.start();
  rig.welcome();
  rig.screen.setVisible(true);
  rig.rest(1, 2000);
  const asked = () => rig.sent.filter(m => m.t === 'get_state').length;
  const before = asked();
  rig.advance(2000);
  assert.equal(rig.last().countdown, '0:00');
  assert.equal(asked(), before + 1);
  rig.rest(1, 0);
  const drawn = rig.views.length;
  rig.advance(10000);
  assert.equal(asked(), before + 1);
  assert.equal(rig.views.length, drawn);
  // The phone gives more time: the count runs again, and asks again at its end.
  rig.rest(1, 15000);
  rig.advance(15000);
  assert.equal(rig.last().countdown, '0:00');
  assert.ok(asked() > before + 1);
});

test('a second tap on a rest button too soon says so instead of keeping "Hecho"', () => {
  const rig = setup();
  rig.screen.start();
  rig.welcome();
  rig.screen.setVisible(true);
  rig.rest(1, 60000);
  assert.equal(rig.screen.tap('rest_plus', 1, rig.last().sid), 'sent');
  rig.ack('confirmed');
  assert.equal(rig.last().status, 'Hecho');
  rig.advance(700);
  assert.equal(rig.screen.tap('rest_plus', 1, rig.last().sid), 'blocked');
  assert.equal(rig.last().status, 'Espera y repite');
});

test('a command on its way is not cut by the wait for a state', () => {
  const rig = ready();
  rig.screen.setVisible(false);
  rig.screen.setVisible(true);
  rig.advance(2000);
  rig.complete(1, rig.last().sid);
  rig.advance(3500);
  assert.equal(rig.last().status, 'Enviando…');
  rig.advance(1500);
  assert.equal(rig.last().kind, 'syncing');
  assert.equal(rig.last().message, 'Error');
  assert.equal(rig.buzzes.length, 1);
  rig.advance(5000);
  assert.equal(rig.last().kind, 'connecting');
});

test('a doubtful result is shown while the new state arrives', () => {
  const rig = ready();
  rig.complete(1, rig.last().sid);
  rig.ack('unconfirmed');
  assert.equal(rig.last().kind, 'syncing');
  assert.equal(rig.last().message, 'Sin confirmar');
});

test('two results in a row: the second one also goes away', () => {
  const rig = ready();
  rig.complete(1, rig.last().sid);
  rig.ack('confirmed');
  rig.set(2, 3);
  rig.advance(1600);
  rig.complete(2, rig.last().sid);
  rig.ack('confirmed');
  rig.advance(2999);
  assert.equal(rig.last().status, 'Hecho');
  rig.advance(1);
  assert.equal(rig.last().status, '');
});
