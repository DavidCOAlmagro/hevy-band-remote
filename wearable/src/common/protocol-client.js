import { decodePhoneMessage, encodeWatchMessage } from './protocol-wire.js'

const COMMAND_TIMEOUT_MS = 5000
const TAP_INTERVAL_MS = 1500
const PING_INTERVAL_MS = 15000
const PONG_TIMEOUT_MS = 5000

// schedule and now use milliseconds; now must be monotonic. send receives one JSON string.
// commandStatus: idle, pending, accepted, confirmed, rejected, failed, unconfirmed, timeout.
// The latest final status persists until the next command or connection change.
export function createProtocolClient({ send, now, schedule, cancel, onChange = () => {} }) {
  let connection = 'disconnected'
  let visible = false
  let sequence = 0
  let helloId = null
  let previousSid = null
  let sid = null
  let state = null
  let lastState = null
  let stateReceivedAt = 0
  let commandStatus = 'idle'
  let lastTap = -Infinity
  let pending = null
  let heartbeat = null
  let pingId = null
  let pongDeadline = 0
  let missedPongs = 0

  function message(t) {
    return { v: 1, t, id: 'w-' + (++sequence) }
  }

  function snapshot() {
    const remainingMs = state && state.phase === 'rest' && state.rest
      ? Math.max(0, state.rest.remainingMs - (now() - stateReceivedAt))
      : null
    return {
      connection, sid, state: state && JSON.parse(JSON.stringify(state)), remainingMs, commandStatus,
    }
  }

  function changed() {
    onChange(snapshot())
  }

  function transmit(outgoing) {
    const text = encodeWatchMessage(outgoing)
    try {
      send(text)
      return true
    } catch {
      disconnect()
      return false
    }
  }

  function clearPending() {
    if (pending) cancel(pending.timer)
    pending = null
  }

  function stopHeartbeat() {
    if (heartbeat) cancel(heartbeat.timer)
    heartbeat = null
    pingId = null
    missedPongs = 0
  }

  function reset() {
    clearPending()
    stopHeartbeat()
    if (sid) previousSid = sid
    sid = null
    helloId = null
    state = null
    lastState = null
    lastTap = -Infinity
    commandStatus = 'idle'
  }

  function disconnect() {
    reset()
    connection = 'disconnected'
    changed()
  }

  function connect() {
    reset()
    connection = 'connecting'
    const hello = message('hello')
    helloId = hello.id
    transmit(hello)
    changed()
  }

  // A queued callback from an earlier visibility period or session cannot run its successor.
  function armHeartbeat(callback, delay) {
    const ticket = {}
    heartbeat = ticket
    ticket.timer = schedule(() => {
      if (heartbeat !== ticket) return
      heartbeat = null
      callback()
    }, delay)
  }

  function sendPing() {
    const ping = { ...message('ping'), sid }
    pingId = ping.id
    pongDeadline = now() + PONG_TIMEOUT_MS
    armHeartbeat(() => {
      if (pingId !== null) missedPongs++
      pingId = null
      if (missedPongs === 2) disconnect()
      else armHeartbeat(sendPing, PING_INTERVAL_MS - PONG_TIMEOUT_MS)
    }, PONG_TIMEOUT_MS)
    transmit(ping)
  }

  function setVisible(value) {
    if (visible === value) return
    visible = value
    stopHeartbeat()
    if (visible && connection === 'connected') armHeartbeat(sendPing, PING_INTERVAL_MS)
  }

  function requestState() {
    transmit({ ...message('get_state'), sid })
  }

  function resync(status) {
    clearPending()
    commandStatus = status
    state = null
    requestState()
    changed()
  }

  function expireIfDue() {
    if (!pending || now() < pending.deadline) return false
    resync('timeout')
    return true
  }

  function command(action) {
    if (expireIfDue() || !state || pending || now() - lastTap < TAP_INTERVAL_MS) return false
    if (!state.actions.includes(action)) return false
    const allowed = state.phase === 'set' ? action === 'complete_set' :
      state.phase === 'rest' && ['skip_rest', 'rest_plus', 'rest_minus'].includes(action)
    if (!allowed) return false
    const cmd = { ...message('cmd'), sid, rev: state.rev, action }
    lastTap = now()
    const ticket = { id: cmd.id, deadline: lastTap + COMMAND_TIMEOUT_MS }
    pending = ticket
    commandStatus = 'pending'
    function checkDeadline() {
      if (pending !== ticket) return
      if (!expireIfDue()) ticket.timer = schedule(checkDeadline, ticket.deadline - now())
    }
    ticket.timer = schedule(checkDeadline, COMMAND_TIMEOUT_MS)
    const sent = transmit(cmd)
    changed()
    return sent
  }

  function sameRevisionContext(previous, incoming) {
    return previous.phase === incoming.phase &&
      (previous.exercise ?? null) === (incoming.exercise ?? null) &&
      (previous.set ?? null) === (incoming.set ?? null) &&
      (previous.sets ?? null) === (incoming.sets ?? null) &&
      previous.actions.length === incoming.actions.length &&
      previous.actions.every(action => incoming.actions.includes(action))
  }

  function receive(text) {
    const incoming = decodePhoneMessage(text)
    if (!incoming || connection === 'disconnected') return
    if (incoming.type === 'unsupported_version') {
      transmit({ ...message('error'), ref: incoming.id, reason: 'version' })
      return
    }
    if (incoming.t === 'welcome') {
      if (connection !== 'connecting' || incoming.ref !== helloId || incoming.sid === previousSid) return
      connection = 'connected'
      sid = incoming.sid
      helloId = null
      if (visible) armHeartbeat(sendPing, PING_INTERVAL_MS)
      requestState()
      changed()
      return
    }
    if (connection !== 'connected') return
    if (incoming.t === 'pong') {
      if (incoming.ref === pingId && now() < pongDeadline && (incoming.sid == null || incoming.sid === sid)) {
        pingId = null
        missedPongs = 0
      }
      return
    }
    if (incoming.sid !== sid) return
    if (incoming.t === 'state') {
      if (lastState && (incoming.rev < lastState.rev || incoming.id === lastState.id)) return
      if (lastState && incoming.rev === lastState.rev && !sameRevisionContext(lastState, incoming)) return
      state = incoming
      lastState = incoming
      stateReceivedAt = now()
      changed()
      return
    }
    if (incoming.t !== 'ack' || !pending || incoming.ref !== pending.id || expireIfDue()) return
    const status = incoming.status
    if (status === 'failed' || status === 'unconfirmed' ||
        (status === 'rejected' && incoming.reason === 'stale')) {
      resync(status)
      return
    }
    commandStatus = status
    if (status !== 'accepted') clearPending()
    changed()
  }

  // Asks the phone for a fresh full state, for example when the screen is shown again.
  function refresh() {
    if (connection === 'connected') requestState()
  }

  return { connect, disconnect, setVisible, receive, command, snapshot, refresh }
}
