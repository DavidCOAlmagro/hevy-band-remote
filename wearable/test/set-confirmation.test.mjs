import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createProtocolClient } from '../src/common/protocol-client.js';
import { createSetConfirmation } from '../src/common/set-confirmation.js';

const FIRST_SID = '0a1b2c3d';

function setup() {
  let phoneId = 0;
  let timerId = 0;
  let sid = FIRST_SID;
  const sent = [];
  const client = createProtocolClient({
    send: text => sent.push(JSON.parse(text)),
    now: () => 0,
    schedule: () => ++timerId,
    cancel: () => {},
  });
  const confirmation = createSetConfirmation(client);

  function phone(t, fields) {
    client.receive(JSON.stringify({ v: 1, t, id: `p-${++phoneId}`, sid, ...fields }));
  }

  function state({ rev = 41, set = 2, ...fields } = {}) {
    phone('state', {
      rev, phase: 'set', exercise: 'Press banca', set, sets: 4, actions: ['complete_set'], ...fields,
    });
  }

  function connect(sessionId = FIRST_SID) {
    sid = sessionId;
    client.connect();
    phone('welcome', { ref: sent.at(-1).id });
    state();
  }

  function commands() {
    return sent.filter(({ t }) => t === 'cmd');
  }

  return { client, confirmation, connect, phone, state, commands };
}

test('the confirmed display context produces one command and waits for the final result', () => {
  const { client, confirmation, connect, phone, state, commands } = setup();
  connect();
  assert.deepEqual(confirmation.open(), { exercise: 'Press banca', set: 2, sets: 4 });
  assert.equal(commands().length, 0);
  assert.equal(confirmation.confirm(), 'sent');
  assert.equal(confirmation.confirm(), 'not_open');
  assert.equal(commands().length, 1);
  const [{ id, sid, rev, action }] = commands();
  assert.deepEqual({ sid, rev, action }, { sid: FIRST_SID, rev: 41, action: 'complete_set' });

  phone('ack', { ref: id, status: 'accepted' });
  assert.equal(client.snapshot().commandStatus, 'accepted');
  assert.equal(confirmation.open(), null);
  state({ rev: 42, set: 3 });
  phone('ack', { ref: id, status: 'confirmed' });
  assert.equal(client.snapshot().commandStatus, 'confirmed');
  assert.equal(commands().length, 1);
});

test('cancel consumes the request without sending anything', () => {
  const { confirmation, connect, commands } = setup();
  connect();
  assert.ok(confirmation.open());
  confirmation.cancel();
  assert.equal(confirmation.confirm(), 'not_open');
  assert.equal(commands().length, 0);
});

test('an open confirmation cannot apply to a new revision or reconnect', () => {
  const { confirmation, connect, state, commands } = setup();
  connect();
  confirmation.open();
  state({ rev: 42, set: 3 });
  assert.equal(confirmation.confirm(), 'stale');
  assert.equal(confirmation.confirm(), 'not_open');

  assert.ok(confirmation.open());
  connect('1234abcd');
  assert.equal(confirmation.confirm(), 'stale');
  assert.equal(commands().length, 0);
});

test('unavailable actions and an unnamed exercise cannot be confirmed', () => {
  const { confirmation, connect, state, commands } = setup();
  assert.equal(confirmation.open(), null);
  connect();
  state({ rev: 42, phase: 'rest', actions: ['skip_rest'] });
  assert.equal(confirmation.open(), null);
  state({ rev: 43, exercise: '  ' });
  assert.equal(confirmation.open(), null);
  state({ rev: 44, set: null });
  assert.equal(confirmation.open(), null);
  assert.equal(confirmation.confirm(), 'not_open');
  assert.equal(commands().length, 0);
});
