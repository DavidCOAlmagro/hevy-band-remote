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
