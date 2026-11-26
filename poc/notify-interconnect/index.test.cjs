const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')

function setup() {
  const page = fs.readFileSync(path.join(__dirname, 'index.ux'), 'utf8')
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

test('reply echoes only a received test token', () => {
  const { app, receive, sent } = setup()
  app.reply()
  assert.equal(sent.length, 0)
  receive('SET42')
  assert.equal(app.received, 'SET42')
  app.reply()
  app.reply()
  assert.equal(sent.length, 1)
  assert.equal(sent[0].data.str, 'ACK SET42')
  sent[0].fail('transport failure', 17)
  assert.equal(app.status, 'Send failed 17: transport failure')
  app.reply()
  assert.equal(sent[1].data.str, 'ACK SET42')
  sent[1].success()
  assert.equal(app.status, 'Sent')
})

test('new reception supersedes pending callbacks and invalidates stale replies', () => {
  const { app, receive, sent } = setup()
  receive('ONE')
  app.reply()
  receive('TWO')
  sent[0].success()
  assert.equal(app.status, 'Received')
  app.reply()
  assert.equal(sent[1].data.str, 'ACK TWO')
  receive({})
  app.reply()
  assert.equal(app.received, '')
  assert.equal(sent.length, 2)
})

test('distinguishes a thrown error and permits retry', () => {
  const { app, receive } = setup()
  receive('ONE')
  app.connection.send = () => { throw new Error('transport unavailable') }
  app.reply()
  assert.equal(app.status, 'Exception: transport unavailable')
  assert.equal(app.sending, false)
})

test('automatically acknowledges each of the 50 reserved tokens once per reception', () => {
  const { app, receive, sent } = setup()
  for (let n = 1; n <= 50; n++) {
    const token = 'P0123abcd' + String(n).padStart(2, '0')
    receive(token)
    assert.equal(sent.length, n)
    assert.deepEqual(Object.keys(sent[n - 1].data), ['str'])
    assert.equal(sent[n - 1].data.str, 'ACK ' + token)
    app.reply()
    sent[n - 1].success()
    app.reply()
    assert.equal(sent.length, n)
  }
})

test('manual messages and near matches never trigger automatic sends', () => {
  const { app, receive, sent } = setup()
  for (const token of ['abcdef012345', 'Pdeadbeef00', 'Pdeadbeef51', 'PDEADBEEF01',
    'pdeadbeef01', 'Pdeadbee01', 'Pdeadbeef1', 'Pdeadbeef001', 'Pdeadbeef01\n']) {
    receive(token)
  }
  assert.equal(sent.length, 0)
  receive('abcdef012345')
  app.reply()
  assert.equal(sent[0].data.str, 'ACK abcdef012345')
})

test('a failed measurement waits for another reception and ignores stale callbacks', () => {
  const { app, receive, sent } = setup()
  receive('Pdeadbeef01')
  sent[0].fail('timeout', 17)
  app.reply()
  assert.equal(sent.length, 1)
  assert.equal(app.status, 'Send failed 17: timeout')
  receive('Pdeadbeef01')
  sent[0].success()
  assert.equal(app.status, 'Sending')
  receive('Pdeadbeef02')
  sent[1].fail('old')
  assert.equal(app.status, 'Sending')
  sent[2].success()
  assert.equal(app.status, 'Sent')
  assert.deepEqual(sent.map(s => s.data.str), ['ACK Pdeadbeef01', 'ACK Pdeadbeef01', 'ACK Pdeadbeef02'])
})
