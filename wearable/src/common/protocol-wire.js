const MAX_BYTES = 1024;
const PHONE_ID = /^p-[0-9]{1,9}$/;
const WATCH_ID = /^w-[0-9]{1,9}$/;
const SID = /^[0-9a-f]{8}$/;
const PHONE_TYPES = ['welcome', 'state', 'ack', 'pong', 'error'];
const WATCH_TYPES = ['hello', 'get_state', 'cmd', 'ping', 'error'];
const PHASES = ['none', 'set', 'rest', 'unknown_format'];
const ACTIONS = ['complete_set', 'skip_rest', 'rest_plus', 'rest_minus'];
const ACK_STATUSES = ['accepted', 'confirmed', 'unconfirmed', 'rejected', 'failed'];
const REASONS = ['stale', 'busy', 'unavailable', 'locked', 'unknown_format', 'no_workout', 'version'];

function fitsWire(text) {
  if (typeof text !== 'string' || text.length > MAX_BYTES) return false;
  let bytes = 0;
  for (let index = 0; index < text.length; index += 1) {
    const unit = text.charCodeAt(index);
    if (unit <= 0x7f) bytes += 1;
    else if (unit <= 0x7ff) bytes += 2;
    else if (unit >= 0xd800 && unit <= 0xdbff) {
      const next = text.charCodeAt(index + 1);
      if (!(next >= 0xdc00 && next <= 0xdfff)) return false;
      index += 1;
      bytes += 4;
    } else {
      if (unit >= 0xdc00 && unit <= 0xdfff) return false;
      bytes += 3;
    }
    if (bytes > MAX_BYTES) return false;
  }
  return true;
}

function object(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function matches(pattern, value) {
  return typeof value === 'string' && pattern.test(value);
}

function nonnegative(value) {
  return Number.isSafeInteger(value) && value >= 0;
}

function positive(value) {
  return nonnegative(value) && value > 0;
}

function boundedText(value, maxLength) {
  if (typeof value !== 'string') return false;
  let length = 0;
  for (const character of value) {
    length += 1;
    if (length > maxLength) return false;
  }
  return true;
}

function copy(input, output, key, valid, { required = false, nullable = false } = {}) {
  if (!Object.prototype.hasOwnProperty.call(input, key)) return !required;
  const value = input[key];
  if (!(value === null && nullable) && !valid(value)) return false;
  output[key] = value;
  return true;
}

function parseState(input, message) {
  const required = { required: true };
  const nullable = { nullable: true };
  if (!copy(input, message, 'rev', nonnegative, required) ||
      !copy(input, message, 'phase', (value) => PHASES.includes(value), required) ||
      !copy(input, message, 'actions', (value) => Array.isArray(value) &&
        value.every((action) => ACTIONS.includes(action)) && new Set(value).size === value.length,
      required) ||
      !copy(input, message, 'exercise', (value) => boundedText(value, 60), nullable) ||
      !copy(input, message, 'set', positive, nullable) ||
      !copy(input, message, 'sets', positive, nullable) ||
      !copy(input, message, 'weight', (value) => boundedText(value, 16), nullable) ||
      !copy(input, message, 'reps', (value) => boundedText(value, 16), nullable) ||
      !copy(input, message, 'durationMs', nonnegative, nullable) ||
      !copy(input, message, 'rest', object, nullable)) return null;
  if (message.rest) {
    const rest = {};
    if (!copy(message.rest, rest, 'remainingMs', nonnegative, required) ||
        !copy(message.rest, rest, 'totalMs', nonnegative, nullable)) return null;
    message.rest = rest;
  }
  return message;
}

function validateV1(input, fromPhone) {
  const { v, t, id } = input;
  if (!(fromPhone ? PHONE_TYPES : WATCH_TYPES).includes(t)) return null;
  const message = { v, t, id };
  const required = { required: true };
  const reference = fromPhone ? WATCH_ID : PHONE_ID;
  if (!copy(input, message, 'sid', (value) => matches(SID, value)) ||
      !copy(input, message, 'ref', (value) => matches(reference, value)) ||
      !copy(input, message, 'reason', (value) => REASONS.includes(value))) return null;

  switch (t) {
    case 'welcome':
      return message.sid && message.ref ? message : null;
    case 'state':
      return message.sid ? parseState(input, message) : null;
    case 'cmd':
      return message.sid &&
        copy(input, message, 'rev', nonnegative, required) &&
        copy(input, message, 'action', (value) => ACTIONS.includes(value), required) ? message : null;
    case 'ack':
      return message.sid && message.ref &&
        copy(input, message, 'status', (value) => ACK_STATUSES.includes(value), required) &&
        (message.status !== 'rejected' || message.reason) ? message : null;
    case 'pong':
      return message.ref ? message : null;
    case 'error':
      // Either endpoint can report a version mismatch. Other errors originate on the phone.
      return message.reason && (fromPhone || message.reason === 'version') ? message : null;
    default:
      return message;
  }
}

export function decodePhoneMessage(text) {
  if (!fitsWire(text)) return null;
  let input;
  try {
    input = JSON.parse(text);
  } catch (error) {
    return null;
  }
  if (!object(input) || !matches(PHONE_ID, input.id) ||
      !Number.isSafeInteger(input.v) || typeof input.t !== 'string') return null;
  if (input.v !== 1) return { type: 'unsupported_version', id: input.id };
  return validateV1(input, true);
}

export function encodeWatchMessage(message) {
  let text;
  try {
    text = JSON.stringify(message);
  } catch (error) {
    throw new TypeError('Message cannot be serialized');
  }
  if (!fitsWire(text)) throw new TypeError('Message is invalid or exceeds 1024 UTF-8 bytes');
  const input = JSON.parse(text);
  if (!object(input) || input.v !== 1 || !matches(WATCH_ID, input.id) || !validateV1(input, false)) {
    throw new TypeError('Message does not meet watch protocol v1');
  }
  return text;
}
