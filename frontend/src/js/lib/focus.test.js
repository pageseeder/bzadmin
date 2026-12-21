import assert from 'node:assert/strict';
import { test } from 'node:test';
import { keepFocus } from './focus.js';

/** A document with the few members that the focus helpers use. */
function fakeDocument() {
  const doc = { body: {}, elements: [] };
  doc.activeElement = doc.body;
  doc.getElementById = (id) => doc.elements.find((e) => e.id === id && e.isConnected) ?? null;
  doc.add = (id = '', tabIndex = 0) => {
    const attributes = new Map();
    const element = {
      id,
      tabIndex,
      isConnected: true,
      disabled: false,
      visible: true,
      checkVisibility: () => element.visible,
      hasAttribute: (name) => attributes.has(name),
      getAttribute: (name) => attributes.get(name) ?? null,
      setAttribute: (name, value) => attributes.set(name, value),
      focus: () => {
        doc.activeElement = element;
      }
    };
    doc.elements.push(element);
    return element;
  };
  /** What browsers do when the focused element is disabled, hidden or removed. */
  doc.lose = () => {
    doc.activeElement = doc.body;
  };
  return doc;
}

test('focus returns to a control disabled during the operation', () => {
  const doc = fakeDocument();
  const button = doc.add();
  button.focus();
  const restore = keepFocus(doc);
  doc.lose();
  restore(doc.add());
  assert.equal(doc.activeElement, button);
});

test('focus goes to the element with the same id when the control was replaced', () => {
  const doc = fakeDocument();
  const button = doc.add('refresh');
  button.focus();
  const restore = keepFocus(doc);
  button.isConnected = false;
  doc.lose();
  const replacement = doc.add('refresh');
  restore(doc.add());
  assert.equal(doc.activeElement, replacement);
});

test('focus goes to the fallback when the control is gone, hidden or still disabled', () => {
  for (const change of [{ isConnected: false }, { visible: false }, { disabled: true }]) {
    const doc = fakeDocument();
    const button = doc.add('gone');
    button.focus();
    const restore = keepFocus(doc);
    Object.assign(button, change);
    doc.lose();
    const heading = doc.add('', -1);
    restore(heading);
    assert.equal(doc.activeElement, heading, JSON.stringify(change));
    assert.equal(heading.getAttribute('tabindex'), '-1');
  }
});

test('focus stays where the user moved it', () => {
  const doc = fakeDocument();
  doc.add().focus();
  const restore = keepFocus(doc);
  const other = doc.add();
  other.focus();
  restore(doc.add());
  assert.equal(doc.activeElement, other);
});

test('nothing is focused when nothing was', () => {
  const doc = fakeDocument();
  const restore = keepFocus(doc);
  restore(doc.add());
  assert.equal(doc.activeElement, doc.body);
});

test('focus leaves a hidden control that the browser has not blurred yet', () => {
  const doc = fakeDocument();
  const button = doc.add();
  button.focus();
  const restore = keepFocus(doc);
  button.visible = false;
  const log = doc.add();
  restore(log);
  assert.equal(doc.activeElement, log);
});

test('a control disabled by an operation in progress is left to that operation', () => {
  const doc = fakeDocument();
  const button = doc.add();
  button.focus();
  const outer = keepFocus(doc);
  button.disabled = true;
  const inner = keepFocus(doc);
  doc.lose();
  inner(doc.add());
  assert.equal(doc.activeElement, doc.body);
  button.disabled = false;
  outer();
  assert.equal(doc.activeElement, button);
});
