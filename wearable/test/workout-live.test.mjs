import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createLiveWorkout } from '../src/common/workout-live.js';

// A fake Interconnect connection and a fake phone. Synthetic data only.
function setup({ failSend = false } = {}) {
  let now = 1000;
  let next = 0;
  let phoneId = 0;
  const timers = new Map();
  const sent = [];
  const connection = {
    send({ data, success, fail }) {
      sent.push(JSON.parse(data.str));
      if (failSend) fail(new Error('synthetic'), 1);
      else success();
    },
  };
  const views = [];
  const live = createLiveWorkout({
    connection,
    now: () => now,
    schedule: (callback, delay) => {
      const timer = ++next;
      timers.set(timer, { callback, at: now + delay });
      return timer;
    },
    cancel: timer => timers.delete(timer),
    onChange: view => views.push(view),
  });

  const phone = (type, fields = {}) =>
    connection.onmessage({ data: JSON.stringify({ v: 1, t: type, id: 'p-' + (++phoneId), sid: '0000000a', ...fields }) });
  const state = (rev, set) => phone('state', {
    rev, phase: 'set', exercise: 'Ejercicio ficticio', set, sets: 4, actions: ['complete_set'],
  });

  live.start();
  const hello = sent.at(-1);
  phone('welcome', { ref: hello.id });
  state(1, 2);

  return {
    live, sent, phone, state, views, timers, connection,
    last: () => views.at(-1),
    advance(ms) { now += ms; },
  };
}

test('the real state shows on the screen and uses the connection', () => {
  const { sent, last } = setup();
  assert.equal(sent[0].t, 'hello');
  assert.equal(sent[1].t, 'get_state');
  assert.equal(last().exercise, 'Ejercicio ficticio');
  assert.equal(last().series, 'Serie 2 de 4');
  assert.equal(last().canStart, true);
});

test('nothing is sent until the confirmation is accepted, then one command goes out', () => {
  const { live, sent, last, advance } = setup();
  const before = sent.length;
  live.request();
  assert.equal(last().confirming, true);
  assert.equal(sent.length, before);

  advance(2000);
  live.confirm();
  const commands = sent.filter(message => message.t === 'cmd');
  assert.equal(commands.length, 1);
  assert.equal(commands[0].action, 'complete_set');
  assert.equal(commands[0].rev, 1);
  assert.equal(commands[0].sid, '0000000a');

  // A second tap while the first is pending sends nothing.
  live.request();
  live.confirm();
  assert.equal(sent.filter(message => message.t === 'cmd').length, 1);
});

test('the accepted ack is not a confirmation; the final one is', () => {
  const { live, sent, phone, state, last, advance } = setup();
  advance(2000);
  live.request();
  live.confirm();
  const cmd = sent.find(message => message.t === 'cmd');

  phone('ack', { ref: cmd.id, status: 'accepted' });
  assert.equal(last().status, 'Enviada');
  assert.equal(last().count, 'Confirmadas: 0');

  state(2, 3);
  phone('ack', { ref: cmd.id, status: 'confirmed' });
  assert.equal(last().status, 'Serie confirmada');
  assert.equal(last().count, 'Confirmadas: 1');
  assert.equal(last().series, 'Serie 3 de 4');
});

test('an old screen is rejected when the set changed after opening it', () => {
  const { live, sent, state, last, advance } = setup();
  advance(2000);
  live.request();
  state(2, 3);
  live.confirm();
  assert.equal(sent.filter(message => message.t === 'cmd').length, 0);
  assert.equal(last().confirming, false);
});

test('a rejected command is shown and a failed send is reported', () => {
  const rejected = setup();
  rejected.advance(2000);
  rejected.live.request();
  rejected.live.confirm();
  const cmd = rejected.sent.find(message => message.t === 'cmd');
  rejected.phone('ack', { ref: cmd.id, status: 'rejected', reason: 'stale' });
  assert.equal(rejected.last().status, 'Rechazada');

  const failing = setup({ failSend: true });
  failing.advance(2000);
  failing.live.request();
  failing.live.confirm();
  assert.equal(failing.last().status, 'Envío fallido');
});

test('ignores messages that are not text and stops after destroy', () => {
  const { live, connection, views } = setup();
  const count = views.length;
  connection.onmessage({ data: { str: 'x' } });
  connection.onmessage(null);
  assert.equal(views.length, count);
  live.destroy();
  connection.onmessage({ data: '{"v":1,"t":"ping","id":"p-99"}' });
  assert.equal(views.length, count);
});
