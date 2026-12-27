import page, { template } from './live.js'
import { listen, phone } from './channel.js'
import { formatClock } from './workout-view.js'

const $ = selector => document.querySelector(selector)

// --- The band: just enough of Vela to run the real page (text, if, class and @click) -------------

// The page asks for the vibrator like this on the band.
window.require = () => ({
  vibrate() {
    const band = $('.band')
    band.classList.remove('buzz')
    void band.offsetWidth // starts the animation again
    band.classList.add('buzz')
  },
})

function openPage(root, onExit) {
  const updates = []
  let queued = false
  const data = { ...structuredClone(page.private), $app: { exit: onExit } }
  const self = new Proxy(Object.assign(Object.create(page), data), {
    set(target, key, value) {
      target[key] = value
      if (!queued) {
        queued = true
        queueMicrotask(() => { queued = false; updates.forEach(update => update()) })
      }
      return true
    },
  })
  const read = expression => {
    const value = expression.trim()
    return value.startsWith('!') ? !self[value.slice(1)] : self[value]
  }
  const fill = text => text.replace(/\{\{(.+?)\}\}/g, (_, expression) => read(expression))

  // Elements are made once and then updated, so a tap is never lost in the middle of a redraw.
  function build(source, parent) {
    const element = document.createElement(source.localName)
    const condition = source.getAttribute('if')
    const className = source.getAttribute('class') ?? ''
    const action = source.getAttribute('@click')
    const text = source.children.length ? null : source.textContent
    updates.push(() => {
      element.className = fill(className)
      if (condition) element.hidden = !read(condition.slice(2, -2))
      if (text !== null) element.textContent = fill(text)
    })
    if (action) {
      element.tabIndex = 0
      element.setAttribute('role', 'button')
      element.addEventListener('click', () => self[action]())
      element.addEventListener('keydown', event => {
        if (event.key !== 'Enter' && event.key !== ' ') return
        event.preventDefault()
        self[action]()
      })
    }
    parent.append(element)
    for (const child of source.children) build(child, element)
  }

  const source = new DOMParser().parseFromString(template, 'text/html').body
  root.replaceChildren()
  for (const child of source.children) build(child, root)
  updates.forEach(update => update())
  self.onInit()
  self.onShow()
  return self
}

let current = null
function openBand() {
  $('.face').hidden = true
  current = openPage($('.vela'), () => {
    current.onHide()
    current.onDestroy()
    $('.face').hidden = false
  })
}
$('.face').addEventListener('click', openBand)

// --- The phone ----------------------------------------------------------------------------------

const LABELS = { complete_set: 'Completar serie', skip_rest: 'Omitir', rest_minus: '−15 s', rest_plus: '+15 s' }

const buttons = Object.entries(LABELS).map(([action, label]) => {
  const button = document.createElement('button')
  button.textContent = label
  button.addEventListener('click', () => phone.press(action))
  $('.notice-actions').append(button)
  return { action, button }
})

function drawPhone() {
  const { phase, current: set, actions, pressed, restMs, done, total } = phone.snapshot()
  $('.notice-title').textContent = phase === 'none' ? 'Entrenamiento terminado'
    : phase === 'rest' ? 'Descanso ' + formatClock(restMs) : set.exercise
  $('.notice-text').textContent = phase === 'none' ? 'Has completado todas las series'
    : (phase === 'rest' ? 'Luego: ' + set.exercise + ' · ' : '') +
      `Serie ${set.set}/${set.sets} · ${set.weight} × ${set.reps}`.replaceAll(' ', '\u00a0')
  for (const { action, button } of buttons) {
    button.hidden = !actions.includes(action)
    button.classList.toggle('pressed', pressed === action)
  }
  $('.progress-bar').style.width = (100 * done / total) + '%'
  $('.progress-text').textContent = done + ' de ' + total + ' series'
  $('.restart').hidden = phase !== 'none'
}
$('.restart').addEventListener('click', () => phone.restart())

function drawClock() {
  const time = new Date().toLocaleTimeString('es-ES', { hour: '2-digit', minute: '2-digit' })
  document.querySelectorAll('.time').forEach(element => { element.textContent = time })
}

// --- Messages and failures ----------------------------------------------------------------------

function logMessage(from, text) {
  const { t, action, status, phase } = JSON.parse(text)
  if (t === 'ping' || t === 'pong') return
  const row = document.createElement('li')
  row.className = 'from-' + from
  const who = document.createElement('b')
  who.textContent = from === 'band' ? 'Pulsera → móvil' : 'Móvil → pulsera'
  const what = document.createElement('span')
  what.textContent = [t, action ?? status ?? phase].filter(Boolean).join(' · ')
  const raw = document.createElement('code')
  raw.textContent = text
  row.append(who, what, raw)
  $('.log').prepend(row)
  while ($('.log').children.length > 30) $('.log').lastChild.remove()
}

const HINTS = {
  normal: 'Todo va bien: la pulsera dice «Hecho» solo cuando ve el cambio en Hevy.',
  slow: 'Completa una serie: Hevy tarda y la pulsera dice «Sin confirmar» en vez de inventarse el resultado.',
  off: 'Toca un botón de la pulsera: se queda sin conexión y vuelve sola cuando elijas otra opción.',
}
document.querySelectorAll('[name=mode]').forEach(input => input.addEventListener('change', () => {
  phone.setMode(input.value)
  $('.hint').textContent = HINTS[input.value]
}))

listen(drawPhone, logMessage)
$('.hint').textContent = HINTS.normal
$('.demo').hidden = false
drawPhone()
drawClock()
setInterval(() => { drawPhone(); drawClock() }, 500)
openBand()
