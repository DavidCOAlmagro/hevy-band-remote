import assert from 'node:assert/strict'
import test from 'node:test'
import { createWorkoutScreen } from '../wearable/src/common/workout-screen.js'
import { createPhone } from './phone.js'

function rig() {
  let time = 0
  let jobs = []
  const clock = {
    now: () => (time += 0.01), // like performance.now(), never a whole number
    schedule: (run, delay) => { const job = { at: time + delay, run }; jobs.push(job); return job },
    cancel: job => { jobs = jobs.filter(other => other !== job) },
  }
  const phone = createPhone(clock)
  const band = { phone }
  const screen = createWorkoutScreen({
    ...clock, connection: phone.connection, onChange: view => { band.view = view },
  })
  band.wait = ms => {
    const end = time + ms
    for (;;) {
      const job = jobs.filter(({ at }) => at <= end).sort((a, b) => a.at - b.at)[0]
      if (!job) break
      jobs = jobs.filter(other => other !== job)
      time = Math.max(time, job.at)
      job.run()
    }
    time = Math.max(time, end)
  }
  band.tap = action => screen.tap(action, band.view.rev, band.view.sid)
  band.complete = () => { band.tap('complete_set'); return screen.confirm() }
  screen.start()
  screen.setVisible(true)
  band.wait(200)
  return band
}

test('the real band screen finishes the made-up workout', () => {
  const band = rig()
  const { total } = band.phone.snapshot()
  for (let done = 1; done <= total; done++) {
    assert.equal(band.view.kind, 'set')
    assert.equal(band.complete(), 'sent')
    band.wait(2000)
    assert.equal(band.phone.snapshot().done, done)
    if (done === total) break
    assert.equal(band.view.kind, 'rest')
    assert.equal(band.view.status, 'Hecho')
    assert.equal(band.tap('skip_rest'), 'sent')
    band.wait(2000)
  }
  assert.equal(band.view.kind, 'none')
})

test('a slow Hevy is not shown as done, and a lost link comes back', () => {
  const band = rig()
  band.phone.setMode('slow')
  band.complete()
  band.wait(3100)
  assert.equal(band.view.status, 'Sin confirmar')

  band.phone.setMode('off')
  band.tap('skip_rest')
  band.wait(200)
  assert.equal(band.view.kind, 'disconnected')
  band.phone.setMode('normal')
  band.wait(12000)
  assert.equal(band.view.kind, 'rest')
})
