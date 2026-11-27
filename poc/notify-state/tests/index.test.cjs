const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')

function setup() {
  const page = fs.readFileSync(path.join(__dirname, '../vela/index.ux'), 'utf8')
  const script = page.match(/<script>([\s\S]*?)<\/script>/)[1]
    .replace("import interconnect from '@system.interconnect'", '')
    .replace('export default', 'module.exports =')
  const sent = []
  const connection = { send: options => sent.push(options) }
  const context = { module: {}, interconnect: { instance: () => connection } }
  vm.runInNewContext(script, context)
  const definition = context.module.exports
  const app = Object.assign({}, definition, definition.private)
  app.onInit()
  return { app, sent, receive: data => connection.onmessage({ data }) }
}

function example(phase) {
  return fs.readFileSync(path.join(__dirname, '../../../protocol/examples', 'ok-state-' + phase + '.json'), 'utf8')
}

test('displays the fixture fields and echoes both messages unchanged', () => {
  const { app, sent, receive } = setup()
  const set = example('set')
  const rest = example('rest')
  receive(set)
  assert.deepEqual([app.title, app.exercise, app.series, app.detail],
    ['Set', 'Press banca', 'Set 2 / 4', '60 kg · 8 reps'])
  receive(rest)
  assert.deepEqual([app.title, app.exercise, app.series, app.detail],
    ['Rest', 'Press banca', 'Set 3 / 4', '87 / 90 s'])
  assert.deepEqual(sent.map(message => Object.keys(message.data)), [['str'], ['str']])
  assert.deepEqual(sent.map(message => message.data.str), [set, rest])
  sent[0].success()
  assert.equal(app.status, 'Sending p-3')
  sent[1].success()
  assert.equal(app.status, 'Echo sent p-3')
})

for (const size of [1023, 1024, 1025]) {
  test(`displays the set and echoes a ${size}-byte UTF-8 probe unchanged`, () => {
    const { app, sent, receive } = setup()
    const state = JSON.parse(example('set'))
    state.id = `p-10000${size}`
    state.exercise = 'Press banca · probe'
    state.probePadding = ''
    state.probePadding = 'x'.repeat(size - Buffer.byteLength(JSON.stringify(state), 'utf8'))
    const message = JSON.stringify(state)

    assert.equal(Buffer.byteLength(message, 'utf8'), size)
    assert.ok(message.length < size)
    receive(message)
    assert.deepEqual([app.title, app.exercise, app.series, app.detail],
      ['Set', 'Press banca · probe', 'Set 2 / 4', '60 kg · 8 reps'])
    assert.equal(app.status, `Sending ${state.id}`)
    assert.deepEqual(sent.map(({ data }) => Object.entries(data)), [[['str', message]]])
    sent[0].success()
    assert.equal(app.status, `Echo sent ${state.id}`)
  })
}

test('preserves multibyte text and reports transport failures', () => {
  const { app, sent, receive } = setup()
  const message = example('set').replace('Press banca', 'Press con elevación')
  receive(message)
  assert.equal(app.exercise, 'Press con elevación')
  assert.equal(sent[0].data.str, message)
  sent[0].fail('send failed', 202)
  assert.equal(app.status, 'Failed 202 p-2')
})

test('rejects invalid inputs without sending an echo', () => {
  const { app, sent, receive } = setup()
  for (const value of [{}, '{', '{}', example('rest').replace('87000', 'null'),
    example('set').replace('p-2', 'p-invalid'), example('set').replace('"8"', 'null')]) {
    receive(value)
    assert.equal(app.status, 'Invalid state')
  }
  assert.deepEqual(sent, [])
})
