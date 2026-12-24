import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { SCREEN, KINDS, HEIGHTS, buildConfirmView, buildView, clip, formatClock, layoutHeight } from '../src/common/workout-view.js';

// Snapshots like the ones the protocol client gives. Synthetic data only.
const link = (connection, state = null, remainingMs = null) => ({ connection, sid: 'a', state, remainingMs, commandStatus: 'idle' });
const set = (extra = {}) => ({
  phase: 'set', rev: 3, exercise: 'Press banca', set: 2, sets: 8, weight: '77 kg', reps: '13',
  actions: ['complete_set'], ...extra,
});
const rest = (extra = {}) => ({
  phase: 'rest', rev: 4, exercise: 'Press banca', set: 3, sets: 8, weight: '77 kg', reps: '13',
  rest: { remainingMs: 154000 }, actions: ['skip_rest', 'rest_plus', 'rest_minus'], ...extra,
});

test('a set shows the exercise, the series and the planned values', () => {
  const view = buildView(link('connected', set()));
  assert.equal(view.kind, 'set');
  assert.equal(view.exercise, 'Press banca');
  assert.equal(view.series, 'Serie 2 de 8');
  assert.equal(view.detail, '77 kg × 13');
  assert.deepEqual(view.actions, ['complete_set']);
});

test('planned values: only reps, a time, or nothing', () => {
  assert.equal(buildView(link('connected', set({ weight: null }))).detail, '13 reps');
  assert.equal(buildView(link('connected', set({ weight: null, reps: null, durationMs: 37000 }))).detail, '0:37 previsto');
  assert.equal(buildView(link('connected', set({ weight: null, reps: null }))).detail, '');
  assert.equal(buildView(link('connected', set({ sets: null }))).series, 'Serie 2');
  assert.equal(buildView(link('connected', set({ set: null }))).series, '');
});

test('rest shows the countdown and announces the next set', () => {
  const view = buildView(link('connected', rest(), 154000));
  assert.equal(view.kind, 'rest');
  assert.equal(view.countdown, '2:34');
  assert.equal(view.series, 'Luego: 3 de 8');
  assert.deepEqual(view.actions, ['skip_rest', 'rest_plus', 'rest_minus']);
  assert.equal(buildView(link('connected', rest(), null)).countdown, '');
});

test('the clock rounds up and never goes negative or past 99:59', () => {
  assert.equal(formatClock(154000), '2:34');
  assert.equal(formatClock(153001), '2:34');
  assert.equal(formatClock(1), '0:01');
  assert.equal(formatClock(0), '0:00');
  assert.equal(formatClock(-5000), '0:00');
  assert.equal(formatClock(100 * 60 * 1000), '99:59');
});

test('each of the other views says what is going on', () => {
  assert.equal(buildView(link('connected', { phase: 'none', rev: 1, actions: [] })).kind, 'none');
  assert.equal(buildView(link('connected', { phase: 'unknown_format', rev: 1, actions: [] })).kind, 'unknown');
  assert.equal(buildView(link('disconnected')).kind, 'disconnected');
  assert.equal(buildView(link('connecting')).kind, 'connecting');
  assert.equal(buildView(link('connected', null)).kind, 'syncing');
  assert.equal(buildView(link('disconnected'), { hasChannel: false }).kind, 'no_channel');
  assert.match(buildView(link('disconnected'), { sendFailed: true }).message, /fallido/);
  for (const kind of ['none', 'unknown', 'disconnected', 'connecting', 'syncing']) {
    const sample = {
      none: link('connected', { phase: 'none', rev: 1, actions: [] }),
      unknown: link('connected', { phase: 'unknown_format', rev: 1, actions: [] }),
      disconnected: link('disconnected'), connecting: link('connecting'), syncing: link('connected', null),
    }[kind];
    assert.deepEqual(buildView(sample).actions, [], kind);
  }
});

test('a long text is cut with an ellipsis by whole characters', () => {
  const long = 'Press de banca inclinado con mancuernas agarre neutro';
  const view = buildView(link('connected', set({ exercise: long })));
  assert.equal(Array.from(view.exercise).length, 26);
  assert.ok(view.exercise.endsWith('…'));
  assert.equal(clip('😀'.repeat(40), 5), '😀😀😀😀…');
  assert.equal(clip('corto', 26), 'corto');
  assert.equal(clip(null, 5), '');
});

test('every view fits the 212x520 screen with its buttons', () => {
  const room = SCREEN.height - SCREEN.marginTop - SCREEN.marginBottom;
  for (const kind of KINDS) {
    // set and confirm keep three rows. rest: "-15 s" and "+15 s", then "skip". Others: exit.
    const rows = kind === 'rest' ? 2 : kind === 'set' || kind === 'confirm' ? 3 : 1;
    assert.ok(layoutHeight(kind, rows) <= room, kind + ' ' + layoutHeight(kind, rows) + ' > ' + room);
  }
  assert.ok(HEIGHTS.button >= 60);
  // The question takes the same room as the set, so no button moves when it opens.
  assert.equal(layoutHeight('confirm', 3), layoutHeight('set', 3));
});

test('a line of text is never taller than its box', () => {
  const page = readFileSync(new URL('../src/pages/live/live.ux', import.meta.url), 'utf8');
  const css = page.slice(page.indexOf('<style>'));
  for (const name of ['title', 'countdown', 'exercise', 'series', 'detail', 'message', 'status']) {
    const rule = css.match(new RegExp('(?:^|\\n)\\.' + name + '\\s*\\{([^}]*)\\}'))[1];
    const lines = Number((rule.match(/lines:\s*(\d+)/) ?? [0, 1])[1]);
    // A line takes about 1.33 times the font size on this screen (docs/setup/DEVELOPMENT.md).
    assert.ok(Number(rule.match(/font-size:\s*(\d+)px/)[1]) * 1.33 * lines <= HEIGHTS[name], name);
  }
});

test('the question names the set and offers no action of the phone', () => {
  const view = buildConfirmView({ exercise: 'Press banca', set: 2, sets: 8 });
  assert.equal(view.kind, 'confirm');
  assert.equal(view.exercise, 'Press banca');
  assert.equal(view.series, 'Serie 2 de 8');
  assert.deepEqual(view.actions, []);
});

test('the page uses the same heights and fits the width of the screen', () => {
  const page = readFileSync(new URL('../src/pages/live/live.ux', import.meta.url), 'utf8');
  const css = page.slice(page.indexOf('<style>'));
  for (const name of ['title', 'countdown', 'exercise', 'series', 'detail', 'message', 'status']) {
    const rule = css.match(new RegExp('(?:^|\\n)\\.' + name + '\\s*\\{([^}]*)\\}'));
    assert.ok(rule, name);
    assert.equal(Number(rule[1].match(/height:\s*(\d+)px/)[1]), HEIGHTS[name], name);
  }
  const shared = css.match(/\.title, [^{]*\{([^}]*)\}/)[1];
  assert.ok(Number(shared.match(/width:\s*(\d+)px/)[1]) <= SCREEN.width - 2 * 20);
});

test('the rows of buttons are always on the page, because Vela misplaces a row that comes back', () => {
  const page = readFileSync(new URL('../src/pages/live/live.ux', import.meta.url), 'utf8');
  const rows = page.slice(0, page.indexOf('<script>')).match(/<div class="(?:row|{{\w+RowClass}})"[^>]*>/g);
  assert.equal(rows.length, 3);
  for (const row of rows) assert.doesNotMatch(row, /\bif=/);
});

test('the buttons are boxes with one class that has its own colour, because the band ignores the colour of an input', () => {
  const page = readFileSync(new URL('../src/pages/live/live.ux', import.meta.url), 'utf8');
  assert.doesNotMatch(page, /<input\b/);
  const css = page.slice(page.indexOf('<style>'));
  const names = new Set(page.match(/\b(?:wide|half)-[a-z]+/g));
  assert.equal(names.size, 7);
  for (const name of names) assert.match(css, new RegExp('\\.' + name + '(?:, [^{]*)? \\{\\s*background-color: #'), name);
  // A box has no "disabled" of its own.
  for (const key of ['main', 'left', 'right', 'skip']) assert.ok(page.includes('this.screen && this.' + key + 'Enabled'), key);
});

test('the buttons are only the announced actions, in fixed places', () => {
  const inSet = buildView(link('connected', set()));
  assert.deepEqual(inSet.buttons.main, { action: 'complete_set', label: 'Completar', enabled: true });
  assert.equal(inSet.buttons.left, null);
  assert.equal(inSet.buttons.right, null);

  const resting = buildView(link('connected', rest(), 100000));
  assert.deepEqual(resting.buttons.skip, { action: 'skip_rest', label: 'Omitir', enabled: true });
  assert.equal(resting.buttons.left.action, 'rest_minus');
  assert.equal(resting.buttons.right.action, 'rest_plus');

  // The phone announces only skip: no ±15 s buttons, even in the rest phase.
  const onlySkip = buildView(link('connected', rest({ actions: ['skip_rest'] }), 100000));
  assert.equal(onlySkip.buttons.left, null);
  assert.equal(onlySkip.buttons.right, null);
  // A set with no announced action (for example a locked phone) shows no button at all.
  const none = buildView(link('connected', set({ actions: [] })));
  assert.deepEqual(none.buttons, { main: null, left: null, right: null, skip: null });
  // An action of the other phase is never drawn, even if announced by mistake.
  const wrong = buildView(link('connected', set({ actions: ['skip_rest', 'rest_plus'] })));
  assert.deepEqual(wrong.buttons, { main: null, left: null, right: null, skip: null });
  assert.deepEqual(wrong.actions, []);
});

test('no button exists in the views without a workout', () => {
  for (const snapshot of [
    link('connected', { phase: 'none', rev: 1, actions: [] }),
    link('connected', { phase: 'unknown_format', rev: 1, actions: [] }),
    link('disconnected'), link('connecting'), link('connected', null),
  ]) {
    assert.deepEqual(buildView(snapshot).buttons, { main: null, left: null, right: null, skip: null });
  }
});

test('buttons are off while a command is on its way and the status says so', () => {
  for (const commandStatus of ['pending', 'accepted']) {
    const view = buildView({ ...link('connected', set()), commandStatus });
    assert.equal(view.buttons.main.enabled, false, commandStatus);
    assert.equal(view.status, 'Enviando…');
  }
  assert.equal(buildView({ ...link('connected', set()), commandStatus: 'idle' }).buttons.main.enabled, true);
});

test('the outcome of a command has its own text, and can be hidden', () => {
  const texts = { confirmed: 'Hecho', unconfirmed: 'Sin confirmar', rejected: 'Rechazado', failed: 'Error', timeout: 'Error' };
  for (const [commandStatus, text] of Object.entries(texts)) {
    const snapshot = { ...link('connected', set()), commandStatus };
    assert.equal(buildView(snapshot).status, text);
    assert.equal(buildView(snapshot).tone, commandStatus === 'confirmed' ? 'good' : commandStatus === 'unconfirmed' ? 'warn' : 'bad');
    assert.equal(buildView(snapshot, { showResult: false }).status, '');
    assert.equal(buildView(snapshot).buttons.main.enabled, true);
  }
});

test('the page draws the buttons at least 60 px tall inside the screen width', () => {
  const page = readFileSync(new URL('../src/pages/live/live.ux', import.meta.url), 'utf8');
  const css = page.slice(page.indexOf('<style>'));
  const rule = name => css.match(new RegExp('(?:^|\\n)\\.' + name + '\\s*\\{([^}]*)\\}'))[1];
  // The first rule is shared by every button; the second one makes the half ones narrower.
  const [, names, box] = css.match(/\n(\.wide-go, [^{]*) \{([^}]*)\}/);
  assert.deepEqual(names.split(', ').map(name => name.slice(1)).sort(), [...new Set(page.match(/\b(?:wide|half)-[a-z]+/g))].sort());
  assert.ok(Number(box.match(/height:\s*(\d+)px/)[1]) >= 60);
  assert.equal(Number(rule('status').match(/height:\s*(\d+)px/)[1]), HEIGHTS.status);
  assert.equal(Number(box.match(/width:\s*(\d+)px/)[1]), 172);
  // Two half buttons and the gap that remains fit in the same 172 px.
  assert.ok(2 * Number(rule('half-soft, .half-off').match(/width:\s*(\d+)px/)[1]) <= 172);
});
