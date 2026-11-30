import assert from 'node:assert/strict';
import { test } from 'node:test';

import { refusalMessage } from './refusal.js';

test('keeps the plain-text message of the filter', () => {
  const message = 'Berlioz administration operations are disabled by its configuration (berlioz.admin.access=view).';
  assert.equal(refusalMessage('text/plain;charset=UTF-8', message), message);
  assert.equal(refusalMessage('text/plain', ' one\n line '), 'one line');
});

test('ignores other bodies', () => {
  assert.equal(refusalMessage('text/html', '<p>Denied</p>'), null);
  assert.equal(refusalMessage('application/xml', '<denied/>'), null);
  assert.equal(refusalMessage(null, 'text'), null);
  assert.equal(refusalMessage('text/plain', '  '), null);
});

test('bounds a long message', () => {
  const message = refusalMessage('text/plain', 'x'.repeat(1000));
  assert.equal(message.length, 301);
  assert.ok(message.endsWith('…'));
});
