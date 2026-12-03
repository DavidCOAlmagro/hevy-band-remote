import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { SCREEN, KINDS, HEIGHTS, buildView, clip, formatClock, layoutHeight } from '../src/common/workout-view.js';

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
  assert.equal(view.detail, '77 kg × 13 reps');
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
  assert.equal(view.series, 'Siguiente: Serie 3 de 8');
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
    // set: one button. rest: "skip" alone and "-15 s" next to "+15 s", so two rows.
    const rows = kind === 'rest' ? 2 : kind === 'set' ? 1 : 0;
    assert.ok(layoutHeight(kind, rows) <= room, kind + ' ' + layoutHeight(kind, rows) + ' > ' + room);
  }
  assert.ok(HEIGHTS.button >= 60);
});

test('the page uses the same heights and fits the width of the screen', () => {
  const page = readFileSync(new URL('../src/pages/live/live.ux', import.meta.url), 'utf8');
  const css = page.slice(page.indexOf('<style>'));
  for (const name of ['title', 'countdown', 'exercise', 'series', 'detail', 'message']) {
    const rule = css.match(new RegExp('(?:^|\\n)\\.' + name + '\\s*\\{([^}]*)\\}'));
    assert.ok(rule, name);
    assert.equal(Number(rule[1].match(/height:\s*(\d+)px/)[1]), HEIGHTS[name], name);
  }
  const shared = css.match(/\.title, [^{]*\{([^}]*)\}/)[1];
  assert.ok(Number(shared.match(/width:\s*(\d+)px/)[1]) <= SCREEN.width - 2 * 20);
});
