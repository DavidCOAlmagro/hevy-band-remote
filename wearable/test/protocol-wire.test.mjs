import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { test } from 'node:test';
import { decodePhoneMessage, encodeWatchMessage } from '../src/common/protocol-wire.js';

const EXAMPLES = new URL('../../protocol/examples/', import.meta.url);
const SID = '0a1b2c3d';
const state = { v: 1, t: 'state', id: 'p-4', sid: SID, rev: 12, phase: 'set', actions: ['complete_set'] };
const command = { v: 1, t: 'cmd', id: 'w-7', sid: SID, rev: 12, action: 'complete_set' };
const decode = (message) => decodePhoneMessage(JSON.stringify(message));

test('matches protocol example validity in the respective direction', () => {
  const fixtures = readdirSync(EXAMPLES).filter((name) => name.endsWith('.json')).sort();
  assert.ok(fixtures.length >= 16);
  for (const filename of fixtures) {
    const text = readFileSync(new URL(filename, EXAMPLES), 'utf8');
    const fixture = JSON.parse(text);
    const valid = filename.startsWith('ok-');
    if (fixture.id.startsWith('p-')) {
      assert.deepEqual(decodePhoneMessage(text), valid ? fixture : null, filename);
      assert.throws(() => encodeWatchMessage(fixture), TypeError, filename);
    } else {
      assert.equal(decodePhoneMessage(text), null, filename);
      if (valid) assert.deepEqual(JSON.parse(encodeWatchMessage(fixture)), fixture, filename);
      else assert.throws(() => encodeWatchMessage(fixture), TypeError, filename);
    }
  }
});

test('supports ping, pong, state requests and a version report in the watch direction', () => {
  for (const message of [
    { v: 1, t: 'get_state', id: 'w-2', sid: SID },
    { v: 1, t: 'ping', id: 'w-3' },
    { v: 1, t: 'error', id: 'w-4', ref: 'p-3', reason: 'version' },
  ]) {
    assert.equal(encodeWatchMessage(message), JSON.stringify(message));
  }
  const pong = { v: 1, t: 'pong', id: 'p-3', ref: 'w-3', sid: SID };
  assert.deepEqual(decode(pong), pong);
  assert.equal(decode({ ...pong, ref: 'p-3' }), null);
  assert.equal(decode({ ...pong, ref: undefined }), null);
  assert.throws(() => encodeWatchMessage({ v: 1, t: 'error', id: 'w-4', reason: 'busy' }), TypeError);
});

test('ignores unknown fields without losing known optional values', () => {
  const source = JSON.parse('{"extra":{"value":42},"__proto__":{"polluted":true}}');
  const incoming = {
    ...source,
    ...state,
    exercise: 'Flexión',
    rest: { remainingMs: 2000, totalMs: null, future: [1, true, null, ''] },
    weight: null,
    durationMs: 0,
  };
  assert.deepEqual(decode(incoming), {
    ...state,
    exercise: 'Flexión',
    rest: { remainingMs: 2000, totalMs: null },
    weight: null,
    durationMs: 0,
  });
});

test('counts the original UTF-8 message in either direction', () => {
  const phone = { v: 1, t: 'error', id: 'p-1', reason: 'version' };
  const watch = { v: 1, t: 'ping', id: 'w-1' };
  const padding = (message, size) => {
    const prefix = 'á漢😀';
    const base = Buffer.byteLength(JSON.stringify({ ...message, padding: prefix }));
    return prefix + 'x'.repeat(size - base);
  };
  for (const size of [1023, 1024, 1025]) {
    const incoming = JSON.stringify({ ...phone, padding: padding(phone, size) });
    const outgoing = { ...watch, padding: padding(watch, size) };
    assert.equal(Buffer.byteLength(incoming), size);
    assert.equal(Buffer.byteLength(JSON.stringify(outgoing)), size);
    assert.ok(incoming.length < size && JSON.stringify(outgoing).length < size);
    assert.deepEqual(decodePhoneMessage(incoming), size <= 1024 ? phone : null);
    if (size <= 1024) assert.equal(Buffer.byteLength(encodeWatchMessage(outgoing)), size);
    else assert.throws(() => encodeWatchMessage(outgoing), TypeError);
  }
  const prefix = ' '.repeat(1024 - Buffer.byteLength(JSON.stringify(phone)));
  assert.deepEqual(decodePhoneMessage(prefix + JSON.stringify(phone)), phone);
  assert.equal(decodePhoneMessage(prefix + JSON.stringify(phone) + '\n'), null);
});

test('rejects raw lone surrogates while counting JSON escapes on the wire', () => {
  const template = '{"v":1,"t":"error","id":"p-1","reason":"version","extra":"PLACEHOLDER"}';
  const expected = { v: 1, t: 'error', id: 'p-1', reason: 'version' };
  assert.equal(decodePhoneMessage(template.replace('PLACEHOLDER', '\uD800')), null);
  assert.equal(decodePhoneMessage(template.replace('PLACEHOLDER', '\uDC00')), null);
  assert.deepEqual(decodePhoneMessage(template.replace('PLACEHOLDER', '\\ud800')), expected);
  assert.deepEqual(decodePhoneMessage(template.replace('PLACEHOLDER', '\\udc00')), expected);
  assert.deepEqual(decodePhoneMessage(template.replace('PLACEHOLDER', '😀')), expected);
});

test('identifies an incompatible version with an identifiable mobile envelope', () => {
  assert.deepEqual(
    decode({ v: 2, t: 'future_type', id: 'p-25', sid: 'future_sid' }),
    { type: 'unsupported_version', id: 'p-25' },
  );
  assert.equal(decode({ v: 2, t: 'welcome', id: 'w-25' }), null);
  assert.equal(decode({ v: 2, id: 'p-25' }), null);
  assert.equal(decode({ v: 1, t: 'future_type', id: 'p-25' }), null);
  for (const v of [null, '2', 2.5, 2 ** 53, undefined]) {
    assert.equal(decode({ v, t: 'welcome', id: 'p-25' }), null);
  }
});

test('validates global fields, state fields, and acknowledgment fields', () => {
  for (const patch of [
    { id: 'p-1234567890' }, { id: 'p-4\n' }, { sid: null }, { sid: '0a1b2c3d\n' },
    { sid: undefined }, { sid: '0A1B2C3D' }, { ref: 'p-2' }, { reason: null },
    { rev: -1 }, { rev: 1.5 }, { rev: '12' }, { rev: 2 ** 53 }, { rev: undefined },
    { phase: 'new_phase' }, { actions: undefined }, { actions: null }, { actions: 'complete_set' },
    { actions: ['complete_set', 'complete_set'] }, { actions: ['unknown'] },
    { exercise: 1 }, { exercise: '😀'.repeat(61) }, { reps: '8'.repeat(17) },
    { weight: 'kg'.repeat(9) }, { sets: 0 }, { set: 1.5 }, { durationMs: -1 },
    { rest: [] }, { rest: {} }, { rest: { remainingMs: null } },
    { rest: { remainingMs: 0, totalMs: -1 } }, { rest: { remainingMs: 2 ** 53 } },
  ]) {
    assert.equal(decode({ ...state, ...patch }), null, JSON.stringify(patch));
  }
  const maximumTitle = { ...state, exercise: '😀'.repeat(60), rev: Number.MAX_SAFE_INTEGER, rest: null };
  assert.deepEqual(decode(maximumTitle), maximumTitle);
  const ack = { v: 1, t: 'ack', id: 'p-9', sid: SID, ref: 'w-7', status: 'rejected', reason: 'busy' };
  assert.deepEqual(decode(ack), ack);
  assert.equal(decode({ ...ack, status: 'pending' }), null);
  assert.equal(decode({ ...ack, reason: undefined }), null);
  assert.equal(decode({ ...ack, reason: 'bogus' }), null);
  assert.equal(decode({ ...ack, sid: undefined }), null);
  assert.equal(decode({ ...ack, ref: undefined }), null);
});

test('rejects malformed text and invalid objects before sending', () => {
  for (const invalid of [null, {}, Buffer.from('{}'), '', 'null', '42', '[]', '{', '{}{}']) {
    assert.equal(decodePhoneMessage(invalid), null);
  }
  const cyclic = { ...command };
  cyclic.cyclic = cyclic;
  for (const invalid of [
    cyclic, undefined, null, {}, [], 'ping',
    { ...command, v: 2 }, { ...command, id: 'p-7' }, { ...command, rev: 2 ** 53 },
    { ...command, rev: -1 }, { ...command, action: 'unknown' }, { ...command, sid: undefined },
    { ...command, toJSON: () => ({ ...command, rev: '12' }) },
  ]) {
    assert.throws(() => encodeWatchMessage(invalid), TypeError);
  }
});
