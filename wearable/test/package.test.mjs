import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, rmdirSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { test } from 'node:test';

const source = new URL('../src/', import.meta.url);

test('manifest targets the 212 px watch screen with only local capabilities and no permissions', () => {
  const manifest = JSON.parse(readFileSync(new URL('manifest.json', source), 'utf8'));
  assert.equal(manifest.package, 'io.github.davidcoalmagro.hevybandremote');
  assert.equal(manifest.config.designWidth, 212);
  assert.deepEqual(manifest.deviceTypeList, ['watch']);
  assert.deepEqual(manifest.features, [
    { name: 'system.vibrator' },
    { name: 'system.brightness' },
    { name: 'system.storage' },
    { name: 'system.router' },
  ]);
  assert.equal(manifest.config.background, undefined);
  assert.deepEqual(manifest.permissions ?? [], []);
  assert.deepEqual(manifest.router, {
    entry: 'pages/live',
    pages: {
      'pages/live': { component: 'live' },
      'pages/index': { component: 'index' },
      'pages/workout': { component: 'workout' },
    },
  });
  assert.ok(readFileSync(new URL(manifest.icon.slice(1), source)).length > 0);
});

test('the page leaves back to the system and offers a separate exit button', () => {
  const page = readFileSync(new URL('pages/index/index.ux', source), 'utf8');
  assert.doesNotMatch(page, /\bonBackPress\b|\b(?:on|@)swipe\b/);
  assert.match(page, /<input\b[^>]*\btype="button"[^>]*\bvalue="Exit"[^>]*@click="exitApp"/);
  assert.match(page, /exitApp\(\)\s*\{\s*this\.\$app\.exit\(\)/);
});

test('local signing guard fails when no signing files are present', (t) => {
  const cwd = mkdtempSync(join(tmpdir(), 'vela-signing-test-'));
  t.after(() => rmdirSync(cwd));
  const script = fileURLToPath(new URL('../scripts/check-debug-signing.mjs', import.meta.url));
  const result = spawnSync(process.execPath, [script], { cwd, encoding: 'utf8' });
  assert.ifError(result.error);
  assert.equal(result.status, 1);
  assert.match(result.stderr, /Provide your own debug signing pair/);
});
