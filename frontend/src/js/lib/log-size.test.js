import assert from 'node:assert/strict';
import { afterEach, test } from 'node:test';
import { loadLogSize, saveLogSize, toLogSize } from './log-size.js';

const original = Object.getOwnPropertyDescriptor(globalThis, 'localStorage');

/** Replaces the storage of the browser, which Node may not have. */
const useStorage = (descriptor) =>
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, ...descriptor });

const memory = () => {
  const items = new Map();
  return {
    items,
    getItem: (key) => items.get(key) ?? null,
    setItem: (key, value) => items.set(key, value),
    removeItem: (key) => items.delete(key)
  };
};

afterEach(() => {
  if (original) Object.defineProperty(globalThis, 'localStorage', original);
  else delete globalThis.localStorage;
});

test('accepts only the known sizes', () => {
  assert.equal(toLogSize('smaller'), 'smaller');
  assert.equal(toLogSize('smallest'), 'smallest');
  for (const value of ['default', 'larger', '', null, undefined]) assert.equal(toLogSize(value), 'default');
});

test('remembers the size, but not the default', () => {
  const storage = memory();
  useStorage({ value: storage });
  assert.equal(loadLogSize(), 'default');
  saveLogSize('smallest');
  assert.equal(loadLogSize(), 'smallest');
  saveLogSize('default');
  assert.equal(storage.items.size, 0);
  assert.equal(loadLogSize(), 'default');
});

test('uses the default when the storage is blocked', () => {
  useStorage({
    get() {
      throw new Error('blocked');
    }
  });
  assert.equal(loadLogSize(), 'default');
  assert.doesNotThrow(() => saveLogSize('smaller'));
});
