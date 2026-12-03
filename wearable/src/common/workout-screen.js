import { createProtocolClient } from './protocol-client.js'
import { buildView, FINAL_STATUSES } from './workout-view.js'

const RECONNECT_AFTER_LOSS_MS = 5000
const RECONNECT_WITHOUT_ANSWER_MS = 10000
const RESULT_SHOWN_MS = 3000

// The workout screen: the protocol client plus the view and the buttons.
// connection: the object from interconnect.instance() (onmessage, send({ data: { str }, success, fail })),
// or null when this install has no way to talk to the phone.
// vibrate(mode): a short buzz when a command ends, whatever the result.
// While the screen is hidden it keeps no timers: the countdown and the reconnection only run when seen.
export function createWorkoutScreen({ connection, now, schedule, cancel, onChange, vibrate = () => {} }) {
  const hasChannel = Boolean(connection)
  let visible = false
  let closed = false
  let sendFailed = false
  let tick = null
  let retry = null
  let resultTimer = null
  let lastStatus = 'idle'
  let resultAt = -Infinity

  const client = createProtocolClient({ send: toPhone, now, schedule, cancel, onChange: render })

  function toPhone(text) {
    connection.send({
      data: { str: text },
      success: () => {},
      fail: () => {
        sendFailed = true
        render()
      },
    })
  }

  if (hasChannel) {
    connection.onmessage = event => {
      if (!closed && event && typeof event.data === 'string') client.receive(event.data)
    }
  }

  function stopTimers() {
    if (tick !== null) cancel(tick)
    if (retry !== null) cancel(retry)
    if (resultTimer !== null) cancel(resultTimer)
    tick = null
    retry = null
    resultTimer = null
  }

  function keepTimers(view, link) {
    // Local countdown: one tick a second, only while a rest is on screen.
    if (visible && view.kind === 'rest') {
      if (tick === null) tick = schedule(() => { tick = null; render() }, 1000)
    } else if (tick !== null) {
      cancel(tick)
      tick = null
    }
    // Reconnect by itself while the screen is seen and there is no link.
    const waiting = link === 'disconnected' || link === 'connecting'
    if (visible && hasChannel && waiting) {
      if (retry === null) {
        const delay = link === 'disconnected' ? RECONNECT_AFTER_LOSS_MS : RECONNECT_WITHOUT_ANSWER_MS
        retry = schedule(() => { retry = null; if (!closed) client.connect() }, delay)
      }
    } else if (retry !== null) {
      cancel(retry)
      retry = null
    }
  }

  // The outcome of a command: a short buzz once, and it is shown for a few seconds.
  function noteStatus(status) {
    if (status === lastStatus) return
    lastStatus = status
    if (!FINAL_STATUSES.includes(status)) return
    resultAt = now()
    try {
      vibrate('short')
    } catch (error) {
      // A buzz that fails must not hide the result.
    }
    if (visible && resultTimer === null) {
      resultTimer = schedule(() => { resultTimer = null; render() }, RESULT_SHOWN_MS)
    }
  }

  function render() {
    if (closed) return
    const snapshot = client.snapshot()
    if (snapshot.connection === 'connected') sendFailed = false
    noteStatus(snapshot.commandStatus)
    const showResult = now() - resultAt < RESULT_SHOWN_MS
    const view = buildView(snapshot, { hasChannel, sendFailed, showResult })
    keepTimers(view, snapshot.connection)
    onChange(view)
  }

  function start() {
    if (hasChannel) client.connect()
    else render()
  }

  // A tap carries what was on screen. If the phone moved on meanwhile, nothing is sent and the
  // screen is drawn again. The client allows one command at a time and ignores taps for 1.5 s.
  // Returns: sent, blocked (a command is on its way or too soon), stale, unavailable or ignored.
  function tap(action, shownRev, shownSid) {
    if (closed || !visible || !hasChannel) return 'ignored'
    const { sid, state } = client.snapshot()
    if (!state || state.rev !== shownRev || sid !== shownSid) {
      render()
      return 'stale'
    }
    if (!state.actions.includes(action)) return 'unavailable'
    const sent = client.command(action)
    render()
    return sent ? 'sent' : 'blocked'
  }

  function setVisible(value) {
    if (closed || visible === value) return
    visible = value
    client.setVisible(value)
    if (value) {
      client.refresh()
      render()
    } else {
      stopTimers()
    }
  }

  function destroy() {
    closed = true
    stopTimers()
    client.disconnect()
  }

  return { start, setVisible, tap, destroy }
}
