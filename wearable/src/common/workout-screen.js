import { createProtocolClient } from './protocol-client.js'
import { createSetConfirmation } from './set-confirmation.js'
import { buildConfirmView, buildView, FINAL_STATUSES } from './workout-view.js'

const RECONNECT_AFTER_LOSS_MS = 5000
const RECONNECT_WITHOUT_ANSWER_MS = 10000
const RESULT_SHOWN_MS = 3000
const DOUBLE_TAP_MS = 600
const STATE_TIMEOUT_MS = 5000
const HELLO_WAIT_MS = 2000

// What the phone sends while this page is silent. The band cannot send anything (error 1006) until
// it has received something, so this is the moment to say hello. Same text as NotifyBandLink.kt.
const WAKE = 'hevy-notify-probe-v1'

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
  let stateTimer = null
  let stateBefore = null
  let helloAt = -Infinity
  let lastStatus = 'idle'
  let resultAt = -Infinity
  let notice = ''
  let presented = null
  let askedAt = 0

  const client = createProtocolClient({ send: toPhone, now, schedule, cancel, onChange: render })
  const confirmation = createSetConfirmation(client)

  function toPhone(text) {
    const { sid } = client.snapshot()
    connection.send({
      data: { str: text },
      success: () => {},
      fail: () => {
        if (closed) return
        sendFailed = true
        // The session that sent it is still the current one: it is not working any more.
        const { connection: link, sid: current } = client.snapshot()
        if (link === 'connected' && sid === current) {
          if (commandRunning()) buzz()
          client.disconnect()
        } else render()
      },
    })
  }

  if (hasChannel) {
    connection.onmessage = event => {
      if (closed || !event || typeof event.data !== 'string') return
      if (event.data !== WAKE) client.receive(event.data)
      else if (visible) lookForPhone()
    }
  }

  function commandRunning() {
    return ['pending', 'accepted'].includes(client.snapshot().commandStatus)
  }

  // When the screen is shown, and when the phone calls: it has just opened its side or has heard
  // nothing for a while.
  function lookForPhone() {
    const link = client.snapshot().connection
    if (link === 'connected') {
      // Perhaps the phone app started again and does not know this session: ask, do not cut.
      if (stateTimer === null) askState()
    } else if (link === 'disconnected' || sendFailed || now() - helloAt >= HELLO_WAIT_MS) {
      reconnect()
    }
  }

  function reconnect() {
    if (retry !== null) cancel(retry)
    retry = null
    sendFailed = false
    helloAt = now()
    client.connect()
  }

  function stopTimers() {
    if (tick !== null) cancel(tick)
    if (retry !== null) cancel(retry)
    if (resultTimer !== null) cancel(resultTimer)
    if (stateTimer !== null) cancel(stateTimer)
    tick = null
    retry = null
    resultTimer = null
    stateTimer = null
  }

  // Pings only start after 15 s and a glance at the band is shorter. So a state that was asked for
  // has to arrive in 5 s, or the link counts as lost and a new greeting starts.
  // keepTimers() drops the timer as soon as the state arrives.
  function expectState() {
    if (stateTimer !== null) cancel(stateTimer)
    stateBefore = client.snapshot().state?.id ?? null
    stateTimer = schedule(() => {
      stateTimer = null
      // A command has its own 5 s and has to tell how it ended. Then the state is asked for again.
      if (!commandRunning()) reconnect()
    }, STATE_TIMEOUT_MS)
  }

  function askState() {
    expectState()
    client.refresh()
  }

  // One second of the countdown. At zero it stops, and asks once in case the end of the rest was lost.
  function countDown() {
    tick = null
    if (client.snapshot().remainingMs === 0 && stateTimer === null) askState()
    render()
  }

  function keepTimers(view, { connection: link, state, remainingMs }) {
    // Local countdown: one tick a second, only while a rest is on screen.
    if (visible && view.kind === 'rest' && remainingMs > 0) {
      if (tick === null) tick = schedule(countDown, 1000)
    } else if (tick !== null) {
      cancel(tick)
      tick = null
    }
    // Reconnect by itself while the screen is seen and there is no link.
    const waiting = link === 'disconnected' || link === 'connecting'
    if (visible && hasChannel && waiting) {
      if (retry === null) {
        const delay = link === 'disconnected' ? RECONNECT_AFTER_LOSS_MS : RECONNECT_WITHOUT_ANSWER_MS
        retry = schedule(() => { retry = null; if (!closed) reconnect() }, delay)
      }
    } else if (retry !== null) {
      cancel(retry)
      retry = null
    }
    if (stateTimer !== null && (link !== 'connected' || (state?.id ?? null) !== stateBefore)) {
      cancel(stateTimer)
      stateTimer = null
    }
    if (visible && link === 'connected' && !state && stateTimer === null) expectState()
    // The outcome of a command goes away by itself.
    const left = resultAt + RESULT_SHOWN_MS - now()
    if (visible && left > 0 && resultTimer === null) {
      resultTimer = schedule(() => { resultTimer = null; render() }, left)
    }
  }

  function showNotice(text) {
    notice = text
    resultAt = now()
  }

  // The outcome of a command: a short buzz once, and it is shown for a few seconds.
  function noteStatus(status) {
    if (status === lastStatus) return
    lastStatus = status
    if (!FINAL_STATUSES.includes(status)) return
    showNotice('')
    buzz()
  }

  function buzz() {
    try {
      vibrate('short')
    } catch (error) {
      // A buzz that fails must not hide the result.
    }
  }

  function render() {
    if (closed) return
    const snapshot = client.snapshot()
    if (snapshot.connection === 'connected') {
      sendFailed = false
    } else {
      // Without a link there is nothing to confirm, and an old notice says nothing about the next session.
      if (presented) confirmation.cancel()
      presented = null
      notice = ''
    }
    noteStatus(snapshot.commandStatus)
    const showResult = now() - resultAt < RESULT_SHOWN_MS
    // The question stays as it was asked, even if Hevy moves on: a tap meant for "Confirmar" must
    // never land on a button of another screen. confirm() then finds out that it is stale.
    const view = presented ? buildConfirmView(presented)
      : buildView(snapshot, { hasChannel, sendFailed, showResult, notice })
    keepTimers(view, snapshot)
    onChange(view)
  }

  function start() {
    if (hasChannel) reconnect()
    else render()
  }

  // A tap carries what was on screen. If the phone moved on meanwhile, nothing is sent and the
  // screen is drawn again. The client allows one command at a time and ignores taps for 1.5 s.
  // Completing a set asks first (ADR-0002); the rest buttons act at once.
  // Returns: asking, sent, blocked (a command is on its way or too soon), stale, unavailable or ignored.
  function tap(action, shownRev, shownSid) {
    if (closed || !visible || !hasChannel || presented) return 'ignored'
    const { sid, state } = client.snapshot()
    if (!state || state.rev !== shownRev || sid !== shownSid) {
      render()
      return 'stale'
    }
    if (!state.actions.includes(action)) return 'unavailable'
    if (action === 'complete_set') {
      presented = confirmation.open()
      askedAt = now()
      render()
      return presented ? 'asking' : 'blocked'
    }
    const sent = client.command(action)
    if (!sent && client.snapshot().state) showNotice('Espera y repite')
    render()
    return sent ? 'sent' : 'blocked'
  }

  // Returns: sent, blocked, stale (the set on screen is no longer the current one) or ignored.
  function confirm() {
    if (closed || !visible || !presented) return 'ignored'
    presented = null
    const result = confirmation.confirm()
    if (result === 'stale') showNotice('La serie cambió')
    // Nothing was sent. Without this, the "Hecho" of the previous command would still be on screen.
    if (result === 'blocked') showNotice('Espera y repite')
    render()
    return result
  }

  // "Cancelar" takes the place of "Completar", so the second half of a double tap does not count.
  function cancelConfirmation() {
    if (now() - askedAt >= DOUBLE_TAP_MS) closeQuestion()
  }

  function closeQuestion() {
    if (!presented) return
    presented = null
    confirmation.cancel()
    render()
  }

  function setVisible(value) {
    if (closed || visible === value) return
    visible = value
    client.setVisible(value)
    if (value) {
      if (hasChannel) lookForPhone()
      render()
    } else {
      closeQuestion()
      stopTimers()
    }
  }

  function destroy() {
    closed = true
    stopTimers()
    client.disconnect()
  }

  return { start, setVisible, tap, confirm, cancelConfirmation, destroy }
}
