import { createProtocolClient } from './protocol-client.js'
import { buildView } from './workout-view.js'

const RECONNECT_AFTER_LOSS_MS = 5000
const RECONNECT_WITHOUT_ANSWER_MS = 10000

// The workout screen: the protocol client plus the view. It only shows; it sends no commands.
// connection: the object from interconnect.instance() (onmessage, send({ data: { str }, success, fail })),
// or null when this install has no way to talk to the phone.
// While the screen is hidden it keeps no timers: the countdown and the reconnection only run when seen.
export function createWorkoutScreen({ connection, now, schedule, cancel, onChange }) {
  const hasChannel = Boolean(connection)
  let visible = false
  let closed = false
  let sendFailed = false
  let tick = null
  let retry = null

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
    tick = null
    retry = null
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

  function render() {
    if (closed) return
    const snapshot = client.snapshot()
    if (snapshot.connection === 'connected') sendFailed = false
    const view = buildView(snapshot, { hasChannel, sendFailed })
    keepTimers(view, snapshot.connection)
    onChange(view)
  }

  function start() {
    if (hasChannel) client.connect()
    else render()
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

  return { start, setVisible, destroy }
}
