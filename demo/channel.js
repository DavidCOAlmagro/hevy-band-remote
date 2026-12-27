// Takes the place of wearable/src/common/channel.js, the only file that also changes in the private build.
import { createPhone } from './phone.js'

const listeners = { change: () => {}, message: () => {} }

export const phone = createPhone({
  now: () => performance.now(),
  schedule: (callback, delay) => setTimeout(callback, delay),
  cancel: timer => clearTimeout(timer),
  onChange: () => listeners.change(),
  onMessage: (from, text) => listeners.message(from, text),
})

export function listen(change, message) {
  Object.assign(listeners, { change, message })
}

export function openChannel() {
  return phone.connection
}
