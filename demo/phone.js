// The phone side of the demo: a made-up workout that answers the band with the real protocol (v1).
// It knows nothing about the page, so the test can use it with a fake clock.

const REST_MS = 90000
const ANSWER_MS = 350
const NO_ANSWER_MS = 3000

const WORKOUT = [
  { exercise: 'Press banca', weight: '60 kg', reps: '10', sets: 4 },
  { exercise: 'Sentadilla (Barra)', weight: '80 kg', reps: '8', sets: 3 },
  { exercise: 'Remo con barra', weight: '50 kg', reps: '12', sets: 3 },
]
const SETS = WORKOUT.flatMap(item =>
  Array.from({ length: item.sets }, (_, index) => ({ ...item, set: index + 1 })))

export function createPhone({ now, schedule, cancel, onChange = () => {}, onMessage = () => {} }) {
  let mode = 'normal' // normal, slow (Hevy answers too late) or off (no link)
  let index = 0
  let restEndsAt = null
  let restTimer = null
  let rev = 1
  let nextId = 0
  let busy = false
  let sid = null
  let sessions = 0
  let pressed = null

  // Same shape as the object that interconnect.instance() returns on the band.
  const connection = {
    onmessage: null,
    send({ data, success, fail }) {
      if (mode === 'off') {
        schedule(fail, 50)
        return
      }
      success()
      onMessage('band', data.str)
      schedule(() => receive(JSON.parse(data.str)), 30)
    },
  }

  function send(type, fields) {
    if (mode === 'off') return
    const text = JSON.stringify({ v: 1, t: type, id: 'p-' + (++nextId), sid, ...fields })
    onMessage('phone', text)
    if (connection.onmessage) connection.onmessage({ data: text })
  }

  function actions() {
    if (index >= SETS.length) return []
    return restEndsAt === null ? ['complete_set'] : ['skip_rest', 'rest_minus', 'rest_plus']
  }

  function snapshot() {
    return {
      mode, pressed, done: index, total: SETS.length, current: SETS[index] ?? null, actions: actions(),
      phase: index >= SETS.length ? 'none' : restEndsAt === null ? 'set' : 'rest',
      restMs: restEndsAt === null ? null : Math.max(0, Math.round(restEndsAt - now())),
    }
  }

  function sendState() {
    const { phase, current, restMs } = snapshot()
    send('state', {
      rev, phase, actions: actions(),
      ...(current && {
        exercise: current.exercise, set: current.set, sets: current.sets, weight: current.weight, reps: current.reps,
      }),
      ...(phase === 'rest' && { rest: { remainingMs: restMs } }),
    })
  }

  function changed() {
    rev += 1
    sendState()
    onChange()
  }

  function setRest(endsAt) {
    if (restTimer !== null) cancel(restTimer)
    restTimer = null
    restEndsAt = endsAt !== null && endsAt > now() ? endsAt : null
    if (restEndsAt !== null) restTimer = schedule(() => { setRest(null); changed() }, restEndsAt - now())
  }

  function apply(action) {
    if (action === 'complete_set') {
      index += 1
      setRest(index < SETS.length ? now() + REST_MS : null)
    } else if (action === 'skip_rest') setRest(null)
    else setRest(restEndsAt + (action === 'rest_plus' ? 15000 : -15000))
    changed()
  }

  function receive(message) {
    if (message.t === 'hello') {
      // The band refuses a session it already had, so each greeting starts a new one.
      sid = (++sessions).toString(16).padStart(8, '0')
      send('welcome', { ref: message.id })
    } else if (message.t === 'get_state') sendState()
    else if (message.t === 'ping') send('pong', { ref: message.id })
    else if (message.t === 'cmd') command(message)
  }

  function command({ id, action, rev: shown, sid: session }) {
    const reason = session !== sid || shown !== rev ? 'stale' : busy ? 'busy'
      : actions().includes(action) ? null : 'unavailable'
    if (reason) {
      send('ack', { ref: id, status: 'rejected', reason })
      return
    }
    busy = true
    pressed = action
    send('ack', { ref: id, status: 'accepted' })
    onChange()
    const slow = mode === 'slow'
    schedule(() => {
      busy = false
      pressed = null
      // Never "confirmed" without having seen the change: that is the rule of the real app.
      if (slow) send('ack', { ref: id, status: 'unconfirmed' })
      if (shown === rev) apply(action)
      if (!slow) send('ack', { ref: id, status: 'confirmed' })
    }, slow ? NO_ANSWER_MS : ANSWER_MS)
  }

  // The buttons of the notification on the phone itself.
  function press(action) {
    if (!busy && actions().includes(action)) apply(action)
  }

  function setMode(value) {
    mode = value
    onChange()
  }

  function restart() {
    index = 0
    setRest(null)
    changed()
  }

  return { connection, snapshot, press, setMode, restart }
}
