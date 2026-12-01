import { createProtocolClient } from './protocol-client.js'
import { createSetConfirmation } from './set-confirmation.js'

// Same screen as workout-preview.js, but the phone is the real one: messages go through an
// Interconnect connection instead of a simulated phone.
// connection: the object from interconnect.instance(). It has onmessage and
// send({ data: { str }, success, fail }), like the Notify demo.
export function createLiveWorkout({ connection, now, schedule, cancel, onChange }) {
  let presented = null
  let confirmedCount = 0
  let lastCommandStatus = 'idle'
  let sendFailed = false
  let closed = false

  const client = createProtocolClient({ send: toPhone, now, schedule, cancel, onChange: render })
  const confirmation = createSetConfirmation(client)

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

  connection.onmessage = event => {
    if (closed) return
    if (event && typeof event.data === 'string') client.receive(event.data)
  }

  function render() {
    if (closed) return
    const { connection: link, state, commandStatus } = client.snapshot()
    if (commandStatus === 'confirmed' && lastCommandStatus !== 'confirmed') confirmedCount += 1
    lastCommandStatus = commandStatus

    const pending = commandStatus === 'pending' || commandStatus === 'accepted'
    const displayed = presented || state
    const available = displayed && displayed.phase !== 'none' && typeof displayed.exercise === 'string'
    let status = link === 'connected' ? 'Conectado' : 'Sin conexión'
    if (presented) status = 'Completar esta serie'
    else if (sendFailed) status = 'Envío fallido'
    else if (pending) status = 'Enviada'
    else if (commandStatus === 'confirmed') status = 'Serie confirmada'
    else if (commandStatus === 'rejected') status = 'Rechazada'
    else if (commandStatus === 'unconfirmed') status = 'Sin confirmar'
    else if (commandStatus === 'failed' || commandStatus === 'timeout') status = 'Falló'
    onChange({
      exercise: available ? displayed.exercise : 'Sin entrenamiento',
      series: available && Number.isInteger(displayed.set) && Number.isInteger(displayed.sets)
        ? 'Serie ' + displayed.set + ' de ' + displayed.sets : '',
      count: 'Confirmadas: ' + confirmedCount,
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
    sendFailed = false
    confirmation.confirm()
    render()
  }

  function setVisible(visible) {
    if (!visible) cancelConfirmation()
    client.setVisible(visible)
  }

  function destroy() {
    closed = true
    client.disconnect()
  }

  return { start: client.connect, setVisible, request, confirm, cancelConfirmation, destroy }
}
