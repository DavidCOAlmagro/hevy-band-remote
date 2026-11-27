import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createProtocolClient } from '../src/common/protocol-client.js';

const SID = '0a1b2c3d';
const NEXT_SID = '1234abcd';

function setup(onOutgoing = () => {}) {
  let now = 0;
  let timerId = 0;
  let phoneId = 0;
  const timers = new Map();
  const sent = [];
  const changes = [];

  const phone = {
    send(type, fields) {
      client.receive(JSON.stringify({ v: 1, t: type, id: `p-${++phoneId}`, ...fields }));
    },
    state(fields = {}) {
      phone.send('state', {
        sid: SID, rev: 41, phase: 'set', exercise: 'Press banca',
        set: 2, sets: 4, actions: ['complete_set'], ...fields,
      });
    },
    acceptHello(sid = SID) {
      const hello = sent.findLast(message => message.t === 'hello');
      phone.send('welcome', { sid, ref: hello.id });
    },
    ack(ref, status, fields = {}) {
      phone.send('ack', { sid: SID, ref, status, ...fields });
    },
  };

  const client = createProtocolClient({
    send(text) {
      const message = JSON.parse(text);
      sent.push(message);
      onOutgoing(message, phone);
    },
    now: () => now,
    schedule(callback, delay) {
      const id = ++timerId;
      timers.set(id, { callback, due: now + delay });
      return id;
    },
    cancel(id) {
      timers.delete(id);
    },
    onChange: snapshot => changes.push(snapshot),
  });

  function advance(milliseconds) {
    const target = now + milliseconds;
    while (true) {
      const next = [...timers].sort(([, a], [, b]) => a.due - b.due)[0];
      if (!next || next[1].due > target) break;
      const [id, { callback, due }] = next;
      timers.delete(id);
      now = Math.max(now, due);
      callback();
    }
    now = target;
  }

  return {
    client, phone, sent, changes, advance,
    elapseWithoutCallbacks: milliseconds => { now += milliseconds; },
  };
}

function connect({ client, phone }) {
  client.connect();
  phone.acceptHello();
  phone.state();
}

test('new hello and welcome after reconnect lead to a full snapshot for the new sid', () => {
  const { client, sent, phone, changes } = setup();
  client.connect();
  const firstHello = sent[0];
  phone.send('welcome', { sid: SID, ref: 'w-99' });
  assert.equal(client.snapshot().connection, 'connecting');
  assert.equal(client.command('complete_set'), false);
  phone.acceptHello();
  assert.equal(sent.at(-1).t, 'get_state');
  assert.equal(sent.at(-1).sid, SID);
  phone.state();
  assert.equal(client.snapshot().state.exercise, 'Press banca');

  client.disconnect();
  assert.equal(client.snapshot().state, null);
  client.connect();
  assert.notEqual(sent.at(-1).id, firstHello.id);
  phone.send('welcome', { sid: SID, ref: firstHello.id });
  assert.equal(client.snapshot().connection, 'connecting');
  phone.acceptHello(NEXT_SID);
  assert.equal(sent.at(-1).sid, NEXT_SID);
  phone.state();
  assert.equal(client.snapshot().state, null);
  phone.state({ sid: NEXT_SID, rev: 0, exercise: 'Sentadilla', set: 1 });
  assert.equal(client.snapshot().connection, 'connected');
  assert.equal(client.snapshot().state.exercise, 'Sentadilla');
  assert.ok(changes.some(change => change.sid === NEXT_SID));
});

test('a synchronous simulated phone can answer hello and the initial state request', () => {
  const { client, sent } = setup((message, phone) => {
    if (message.t === 'hello') phone.send('welcome', { sid: SID, ref: message.id });
    if (message.t === 'get_state') phone.state();
  });
  client.connect();
  assert.deepEqual(sent.map(message => message.t), ['hello', 'get_state']);
  assert.equal(client.snapshot().state.rev, 41);
});

test('double tap sends one command and accepted ACK keeps it in flight', () => {
  const harness = setup();
  const { client, phone, sent, advance } = harness;
  connect(harness);
  assert.equal(client.command('skip_rest'), false);
  assert.equal(client.command('complete_set'), true);
  const command = sent.at(-1);
  assert.deepEqual(command, {
    v: 1, t: 'cmd', id: command.id, sid: SID, rev: 41, action: 'complete_set',
  });
  assert.equal(client.command('complete_set'), false);
  phone.ack(command.id, 'confirmed', { sid: NEXT_SID });
  assert.equal(client.snapshot().commandStatus, 'pending');
  phone.ack(command.id, 'accepted');
  assert.equal(client.snapshot().commandStatus, 'accepted');
  assert.equal(client.command('complete_set'), false);
  phone.state({ rev: 42, set: 3 });
  phone.ack(command.id, 'confirmed');
  assert.equal(client.snapshot().commandStatus, 'confirmed');
  advance(1499);
  assert.equal(client.command('complete_set'), false);
  advance(1);
  assert.equal(client.command('complete_set'), true);
  assert.equal(sent.at(-1).rev, 42);
  assert.equal(sent.filter(message => message.t === 'cmd').length, 2);
});

test('command timeout requests state at 5 seconds without repeating the action', () => {
  const harness = setup();
  const { client, phone, sent, advance } = harness;
  connect(harness);
  client.command('complete_set');
  const command = sent.at(-1);
  phone.ack(command.id, 'accepted');
  advance(4999);
  assert.equal(client.snapshot().commandStatus, 'accepted');
  advance(1);
  assert.equal(client.snapshot().commandStatus, 'timeout');
  assert.equal(sent.at(-1).t, 'get_state');
  assert.equal(client.command('complete_set'), false);
  phone.ack(command.id, 'confirmed');
  assert.equal(client.snapshot().commandStatus, 'timeout');
  phone.state({ rev: 40 });
  assert.equal(client.snapshot().state, null);
  phone.state({ rev: 42, set: 3 });
  assert.equal(client.snapshot().state.rev, 42);
  assert.equal(sent.filter(message => message.t === 'cmd').length, 1);
});

test('a reply after the deadline cannot confirm an action before its timer runs', () => {
  const harness = setup();
  const { client, phone, sent, elapseWithoutCallbacks } = harness;
  connect(harness);
  client.command('complete_set');
  const command = sent.at(-1);
  elapseWithoutCallbacks(5000);
  phone.ack(command.id, 'confirmed');
  assert.equal(client.snapshot().commandStatus, 'timeout');
  assert.equal(sent.at(-1).t, 'get_state');
  assert.equal(sent.filter(message => message.t === 'cmd').length, 1);
});

for (const [status, fields] of [
  ['failed', {}], ['unconfirmed', {}], ['rejected', { reason: 'stale' }],
]) {
  test(`${status} locks commands until state is refreshed`, () => {
    const harness = setup();
    const { client, phone, sent, advance } = harness;
    connect(harness);
    client.command('complete_set');
    const command = sent.at(-1);
    phone.ack(command.id, status, fields);
    assert.equal(client.snapshot().commandStatus, status);
    assert.equal(client.snapshot().state, null);
    assert.equal(sent.at(-1).t, 'get_state');
    advance(1500);
    assert.equal(client.command('complete_set'), false);
    phone.state({ rev: 42 });
    assert.equal(client.snapshot().state.rev, 42);
    assert.equal(sent.filter(message => message.t === 'cmd').length, 1);
  });
}

test('rest countdown runs locally and a full snapshot corrects or clears it', () => {
  const harness = setup();
  const { client, phone, advance } = harness;
  connect(harness);
  phone.state({
    rev: 42, phase: 'rest', rest: { remainingMs: 5000, totalMs: 9000 },
    actions: ['skip_rest'],
  });
  advance(2400);
  assert.equal(client.snapshot().remainingMs, 2600);
  phone.state({
    rev: 42, phase: 'rest', rest: { remainingMs: 3500 }, actions: ['skip_rest'],
  });
  advance(1000);
  assert.equal(client.snapshot().remainingMs, 2500);
  assert.equal(client.command('rest_plus'), false);
  advance(3000);
  assert.equal(client.snapshot().remainingMs, 0);
  phone.state({ rev: 43, exercise: 'Sentadilla' });
  assert.equal(client.snapshot().remainingMs, null);
  assert.equal(client.snapshot().state.exercise, 'Sentadilla');
});

test('pings are visible-only and two unanswered pings disconnect the current session', () => {
  const harness = setup();
  const { client, phone, sent, advance } = harness;
  connect(harness);
  advance(30000);
  assert.equal(sent.filter(message => message.t === 'ping').length, 0);
  client.setVisible(true);
  advance(15000);
  const firstPing = sent.at(-1);
  assert.equal(firstPing.t, 'ping');
  phone.send('pong', { sid: SID, ref: firstPing.id });
  advance(15000);
  const missing = sent.at(-1);
  assert.equal(missing.t, 'ping');
  assert.notEqual(missing.id, firstPing.id);
  phone.send('pong', { sid: SID, ref: firstPing.id });
  advance(15000);
  assert.equal(client.snapshot().connection, 'connected');
  assert.equal(sent.at(-1).t, 'ping');
  advance(4999);
  assert.equal(client.snapshot().connection, 'connected');
  advance(1);
  assert.equal(client.snapshot().connection, 'disconnected');
  assert.equal(client.snapshot().state, null);
  assert.equal(client.command('complete_set'), false);
});

test('hiding cancels the heartbeat without silently retrying an action', () => {
  const harness = setup();
  const { client, sent, advance } = harness;
  connect(harness);
  client.setVisible(true);
  advance(15000);
  assert.equal(sent.at(-1).t, 'ping');
  client.setVisible(false);
  advance(45000);
  assert.equal(sent.filter(message => message.t === 'ping').length, 1);
  assert.equal(client.snapshot().connection, 'connected');
  client.setVisible(true);
  advance(14999);
  assert.equal(sent.filter(message => message.t === 'ping').length, 1);
  advance(1);
  assert.equal(sent.filter(message => message.t === 'ping').length, 2);
});

test('an incompatible version gets a correlated v1 version error', () => {
  const { client, sent } = setup();
  client.connect();
  client.receive('{"v":2,"t":"welcome","id":"p-9"}');
  const failure = sent.at(-1);
  assert.equal(failure.v, 1);
  assert.equal(failure.t, 'error');
  assert.equal(failure.reason, 'version');
  assert.equal(failure.ref, 'p-9');
  assert.equal(client.snapshot().connection, 'connecting');
});

test('a late pong cannot reset the miss counter before its timer runs', () => {
  const harness = setup();
  const { client, phone, sent, advance, elapseWithoutCallbacks } = harness;
  connect(harness);
  client.setVisible(true);
  advance(15000);
  const ping = sent.at(-1);
  elapseWithoutCallbacks(5000);
  phone.send('pong', { sid: SID, ref: ping.id });
  advance(0);
  advance(10000);
  assert.equal(sent.at(-1).t, 'ping');
  assert.notEqual(sent.at(-1).id, ping.id);
  advance(5000);
  assert.equal(client.snapshot().connection, 'disconnected');
});

test('reconnect cancels the old command timer and ignores late ACKs', () => {
  const harness = setup();
  const { client, phone, sent, advance } = harness;
  connect(harness);
  client.command('complete_set');
  const command = sent.at(-1);
  phone.ack(command.id, 'accepted');
  client.connect();
  phone.acceptHello(NEXT_SID);
  phone.state({ sid: NEXT_SID, rev: 0 });
  const count = sent.length;
  phone.ack(command.id, 'confirmed');
  advance(5000);
  assert.equal(sent.length, count);
  assert.equal(client.snapshot().commandStatus, 'idle');
  assert.equal(client.snapshot().sid, NEXT_SID);
});
