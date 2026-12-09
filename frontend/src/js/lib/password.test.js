import assert from 'node:assert/strict';
import { test } from 'node:test';

import { CHARACTERS, DEFAULT_LENGTH, MAX_LENGTH, MIN_LENGTH, passwordLength, randomPassword } from './password.js';

test('CHARACTERS are the 94 printable ASCII characters without the space', () => {
  assert.equal(CHARACTERS.length, 94);
  assert.equal(CHARACTERS[0], '!');
  assert.equal(CHARACTERS.at(-1), '~');
  assert.ok(!CHARACTERS.includes(' '));
});

test('randomPassword has the length asked, 20 by default, in printable ASCII', () => {
  assert.equal(randomPassword().length, DEFAULT_LENGTH);
  for (const length of [MIN_LENGTH, 33, MAX_LENGTH]) {
    const password = randomPassword(length);
    assert.equal(password.length, length);
    assert.match(password, /^[!-~]+$/);
  }
});

test('randomPassword refuses a length out of range', () => {
  for (const length of [0, MIN_LENGTH - 1, MAX_LENGTH + 1, 12.5, Number.NaN]) {
    assert.throws(() => randomPassword(length), RangeError, String(length));
  }
});

test('randomPassword draws again the bytes that would bias the characters', () => {
  // 188 = 2 × 94 is the first biased byte: skipped, as is 255
  const draws = [
    [188, 255, 0, 93, 94, 1],
    [2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13]
  ];
  const fill = (bytes) => {
    bytes.fill(255);
    bytes.set(draws.shift());
    return bytes;
  };
  assert.equal(randomPassword(MIN_LENGTH, fill), '!~!"#$%&\'()*');
});

test('randomPassword uses every character', () => {
  const seen = new Set(randomPassword(MAX_LENGTH).split(''));
  for (let i = 0; i < 100; i++) for (const c of randomPassword(MAX_LENGTH)) seen.add(c);
  assert.equal(seen.size, CHARACTERS.length);
});

test('passwordLength bounds the length typed', () => {
  assert.equal(passwordLength('16'), 16);
  assert.equal(passwordLength('4'), MIN_LENGTH);
  assert.equal(passwordLength('500'), MAX_LENGTH);
  assert.equal(passwordLength(''), DEFAULT_LENGTH);
  assert.equal(passwordLength('abc'), DEFAULT_LENGTH);
});
