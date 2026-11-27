import { createProtocolClient } from './protocol-client.js'
import { createSetConfirmation } from './set-confirmation.js'

const EXERCISE = 'Press banca'
const SID = '0a1b2c3d'
const TOTAL_SETS = 4

export function createWorkoutPreview({ now, schedule, cancel, onChange }) {
  let phoneId = 0
  let set = 2
  let revision = 1
  let executions = 0
  let presented = null
  let active = null
  let lastAck = null
  let closed = false

  const client = createProtocolClient({ send: fromWatch, now, schedule, cancel, onChange: render })
  const confirmation = createSetConfirmation(client)

  function send(type, fields) {
    client.receive(JSON.stringify({ v: 1, t: type, id: 'p-' + (++phoneId), sid: SID, ...fields }))
  }

  function sendState() {
    const available = set <= TOTAL_SETS
    send('state', {
      rev: revision, phase: available ? 'set' : 'none', exercise: available ? EXERCISE : null,
      set: available ? set : null, sets: available ? TOTAL_SETS : null,
      actions: available ? ['complete_set'] : [],
    })
  }

  function acknowledge(ref, status, reason) {
    send('ack', { ref, status, reason })
  }

  function fromWatch(text) {
    const message = JSON.parse(text)
    if (message.t === 'hello') {
      send('welcome', { ref: message.id })
    } else if (message.t === 'get_state') {
      sendState()
    } else if (message.t === 'ping') {
      send('pong', { ref: message.id })
    } else if (message.t === 'cmd') {
      const { id } = message
      if (lastAck && lastAck.id === id) {
        acknowledge(id, lastAck.status)
        return
      }
      if (message.sid !== SID || message.rev !== revision) {
        acknowledge(id, 'rejected', 'stale')
        sendState()
        return
      }
      if (active !== null) {
        acknowledge(id, 'rejected', 'busy')
        return
      }
      if (set > TOTAL_SETS || message.action !== 'complete_set') {
        acknowledge(id, 'rejected', 'unavailable')
        return
      }

      lastAck = { id, status: 'accepted' }
      acknowledge(id, 'accepted')
      executions += 1
      active = schedule(() => {
        active = null
        set += 1
        revision += 1
        lastAck = { id, status: 'confirmed' }
        sendState()
        acknowledge(id, 'confirmed')
      }, 350)
      render()
    }
  }

  function render() {
    if (closed) return
    const { state, commandStatus } = client.snapshot()
    const pending = commandStatus === 'pending' || commandStatus === 'accepted'
    const displayed = presented || state
    const available = displayed && displayed.phase !== 'none'
    let status = 'Simulación local'
    if (presented) status = 'Completar esta serie'
    else if (pending) status = 'Enviada'
    else if (commandStatus === 'confirmed') status = 'Serie confirmada'
    onChange({
      exercise: available ? displayed.exercise : EXERCISE,
      series: available ? 'Serie ' + displayed.set + ' de ' + displayed.sets : 'Fin de la prueba',
      count: 'Acciones: ' + executions,
      status,
      confirming: presented !== null,
      canStart: !presented && !!state && state.phase === 'set' && !pending,
    })
  }

  function request() {
    presented = confirmation.open()
    render()
  }

  function cancelConfirmation() {
    confirmation.cancel()
    presented = null
    render()
  }

  function confirm() {
    presented = null
    confirmation.confirm()
    render()
  }

  function setVisible(visible) {
    if (!visible) cancelConfirmation()
    client.setVisible(visible)
  }

  function destroy() {
    closed = true
    if (active !== null) cancel(active)
    client.disconnect()
  }

  return { start: client.connect, setVisible, request, confirm, cancelConfirmation, destroy }
}
