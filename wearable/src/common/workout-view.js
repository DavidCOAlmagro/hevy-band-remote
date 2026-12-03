// Turns the protocol client's snapshot into what the 212x520 screen shows. No timers and no
// commands here: it only decides the text of each view. Texts are Spanish like the rest of the app.

export const SCREEN = { width: 212, height: 520, marginTop: 40, marginBottom: 40 }

// The exercise box holds two lines of about 14 characters. A longer name is cut with an ellipsis.
const MAX_EXERCISE = 26

export function clip(text, max) {
  const letters = Array.from(String(text ?? ''))
  return letters.length <= max ? letters.join('') : letters.slice(0, max - 1).join('') + '…'
}

// Shows m:ss and rounds up, so 0:00 only appears when the time is really over.
export function formatClock(ms) {
  const seconds = Math.min(99 * 60 + 59, Math.ceil(Math.max(0, ms) / 1000))
  return Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0')
}

function seriesText(state) {
  if (!Number.isInteger(state.set)) return ''
  return 'Serie ' + state.set + (Number.isInteger(state.sets) ? ' de ' + state.sets : '')
}

// What the set is planned to be: weight and reps, only reps, or a time.
function detailText(state) {
  if (state.weight && state.reps) return state.weight + ' × ' + state.reps + ' reps'
  if (state.reps) return state.reps + ' reps'
  if (Number.isInteger(state.durationMs)) return formatClock(state.durationMs) + ' previsto'
  return ''
}

const PHASE_ACTIONS = {
  set: ['complete_set'],
  rest: ['skip_rest', 'rest_plus', 'rest_minus'],
}

const NO_BUTTONS = { main: null, left: null, right: null }
const EMPTY = {
  exercise: '', series: '', detail: '', countdown: '', status: '', actions: [], buttons: NO_BUTTONS, rev: null, sid: null,
}

// What the screen says about the last command. Only while it is recent (the controller decides).
const STATUS = {
  pending: 'Enviando…', accepted: 'Enviando…', confirmed: 'Hecho', unconfirmed: 'Sin confirmar',
  rejected: 'Rechazado', failed: 'Error', timeout: 'Error',
}

export const FINAL_STATUSES = ['confirmed', 'unconfirmed', 'rejected', 'failed', 'timeout']

const LABELS = {
  complete_set: 'Completar', skip_rest: 'Omitir', rest_minus: '−15 s', rest_plus: '+15 s',
}

// Fixed places on the screen: "main" is the wide button, "left" and "right" share the row below.
const PLACE = { complete_set: 'main', skip_rest: 'main', rest_minus: 'left', rest_plus: 'right' }

// One button per announced action and nothing else. All are off while a command is on its way.
function buttonsFor(actions, busy) {
  const buttons = { main: null, left: null, right: null }
  for (const action of actions) {
    if (PLACE[action]) buttons[PLACE[action]] = { action, label: LABELS[action], enabled: !busy }
  }
  return buttons
}

// kind: no_channel, disconnected, connecting, syncing, none, unknown, set, rest.
function view(kind, title, fields = {}) {
  return { ...EMPTY, buttons: { ...NO_BUTTONS }, kind, title, message: '', ...fields }
}

// snapshot: from createProtocolClient().snapshot(). hasChannel: false when this install has no
// way to talk to the phone. sendFailed: the last transmission to the phone failed.
// showResult: show the outcome of the last command (the controller hides it after a few seconds).
export function buildView(snapshot, { hasChannel = true, sendFailed = false, showResult = true } = {}) {
  if (!hasChannel) {
    return view('no_channel', 'Sin canal', { message: 'Esta instalación no puede hablar con el móvil' })
  }
  const { connection, sid, state, remainingMs, commandStatus } = snapshot
  if (connection === 'disconnected') {
    return view('disconnected', 'Sin conexión', {
      message: sendFailed ? 'Envío fallido. Se reintenta' : 'Abre Hevy en el móvil',
    })
  }
  if (connection === 'connecting') return view('connecting', 'Conectando…')
  if (!state) return view('syncing', 'Actualizando…')

  // Only actions the phone announced are offered (protocol rule 9), and only those that belong
  // to the phase on screen.
  const actions = state.actions.filter(action => (PHASE_ACTIONS[state.phase] ?? []).includes(action))
  const busy = commandStatus === 'pending' || commandStatus === 'accepted'
  const shared = {
    actions,
    buttons: buttonsFor(actions, busy),
    rev: state.rev,
    sid,
    status: busy || showResult ? STATUS[commandStatus] ?? '' : '',
  }
  switch (state.phase) {
    case 'set':
      return view('set', 'Serie', {
        exercise: clip(state.exercise, MAX_EXERCISE),
        series: seriesText(state),
        detail: detailText(state),
        ...shared,
      })
    case 'rest':
      return view('rest', 'Descanso', {
        countdown: remainingMs === null ? '' : formatClock(remainingMs),
        exercise: clip(state.exercise, MAX_EXERCISE),
        series: state.set ? 'Siguiente: ' + seriesText(state) : '',
        detail: detailText(state),
        ...shared,
      })
    case 'unknown_format':
      return view('unknown', 'Formato no reconocido', { message: 'Usa Hevy en el móvil' })
    default:
      return view('none', 'Sin entrenamiento', { message: 'Empieza uno en Hevy' })
  }
}

// Height of each element of the page, in px. The page uses the same numbers (the tests check it).
// A button is at least 60 px tall (RNF-005).
export const HEIGHTS = {
  title: 34, exercise: 62, series: 28, detail: 26, countdown: 60, message: 50, status: 26, button: 60, gap: 8,
}

// Which elements each view shows, top to bottom. Button rows are counted separately.
const ELEMENTS = {
  no_channel: ['title', 'message'],
  disconnected: ['title', 'message'],
  connecting: ['title'],
  syncing: ['title'],
  none: ['title', 'message'],
  unknown: ['title', 'message'],
  set: ['title', 'exercise', 'series', 'detail', 'status'],
  rest: ['title', 'countdown', 'exercise', 'series', 'detail', 'status'],
}

// Total height of a view with the given number of rows of buttons, to check that it fits the screen.
// In rest, "skip" takes a row and "-15 s" and "+15 s" share the next one.
export function layoutHeight(kind, buttonRows = 0) {
  const parts = ELEMENTS[kind].map(name => HEIGHTS[name])
  for (let i = 0; i < buttonRows; i++) parts.push(HEIGHTS.button)
  return parts.reduce((sum, part) => sum + part, 0) + HEIGHTS.gap * Math.max(0, parts.length - 1)
}

export const KINDS = Object.keys(ELEMENTS)
