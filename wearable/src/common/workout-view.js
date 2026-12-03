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

const EMPTY = { exercise: '', series: '', detail: '', countdown: '', actions: [] }

// kind: no_channel, disconnected, connecting, syncing, none, unknown, set, rest.
function view(kind, title, fields = {}) {
  return { ...EMPTY, kind, title, message: '', ...fields }
}

// snapshot: from createProtocolClient().snapshot(). hasChannel: false when this install has no
// way to talk to the phone. sendFailed: the last transmission to the phone failed.
export function buildView(snapshot, { hasChannel = true, sendFailed = false } = {}) {
  if (!hasChannel) {
    return view('no_channel', 'Sin canal', { message: 'Esta instalación no puede hablar con el móvil' })
  }
  const { connection, state, remainingMs } = snapshot
  if (connection === 'disconnected') {
    return view('disconnected', 'Sin conexión', {
      message: sendFailed ? 'Envío fallido. Se reintenta' : 'Abre Hevy en el móvil',
    })
  }
  if (connection === 'connecting') return view('connecting', 'Conectando…')
  if (!state) return view('syncing', 'Actualizando…')

  // Only actions the phone announced are offered (protocol rule 9).
  const actions = state.actions.slice()
  switch (state.phase) {
    case 'set':
      return view('set', 'Serie', {
        exercise: clip(state.exercise, MAX_EXERCISE),
        series: seriesText(state),
        detail: detailText(state),
        actions,
      })
    case 'rest':
      return view('rest', 'Descanso', {
        countdown: remainingMs === null ? '' : formatClock(remainingMs),
        exercise: clip(state.exercise, MAX_EXERCISE),
        series: state.set ? 'Siguiente: ' + seriesText(state) : '',
        detail: detailText(state),
        actions,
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
