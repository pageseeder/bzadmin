import assert from 'node:assert/strict';
import { test } from 'node:test';

import { tokenize } from './xml-tokens.js';
import { resolveStylesheet, stylesheetReferences } from './xslt-refs.js';

const references = (source, base = 'xslt/html/main.xsl') => {
  const tokens = tokenize(source);
  return [...stylesheetReferences(tokens, base)].map(([index, path]) => [tokens[index][1], path]);
};

test('resolves relative references against the stylesheet', () => {
  assert.equal(resolveStylesheet('common.xsl', 'xslt/html/main.xsl'), 'xslt/html/common.xsl');
  assert.equal(resolveStylesheet('../lib/a.xslt', 'xslt/html/main.xsl'), 'xslt/lib/a.xslt');
  assert.equal(resolveStylesheet('sub/b%20c.xsl', 'xslt/main.xsl'), 'xslt/sub/b c.xsl');
  assert.equal(resolveStylesheet('/xslt/x.xsl', 'xslt/html/main.xsl'), 'xslt/x.xsl');
});

test('maps classpath references to JAR overlays', () => {
  assert.equal(
    resolveStylesheet('classpath:META-INF/berlioz/xslt/fixture/main.xsl', 'xslt/html/a.xsl'),
    'xslt/fixture/main.xsl'
  );
  assert.equal(resolveStylesheet('classpath:org/example/a.xsl', 'xslt/html/a.xsl'), null);
  assert.equal(resolveStylesheet('classpath:META-INF/berlioz/config/a.xsl', 'xslt/html/a.xsl'), null);
});

test('ignores references that the source view cannot show', () => {
  assert.equal(resolveStylesheet('../../WEB-INF/a.xsl', 'xslt/html/main.xsl'), null);
  assert.equal(resolveStylesheet('http://example.org/a.xsl', 'xslt/main.xsl'), null);
  assert.equal(resolveStylesheet('file:///etc/a.xsl', 'xslt/main.xsl'), null);
  assert.equal(resolveStylesheet('//example.org/a.xsl', 'xslt/main.xsl'), null);
  assert.equal(resolveStylesheet('a.xml', 'xslt/main.xsl'), null);
  assert.equal(resolveStylesheet('a&amp;b.xsl', 'xslt/main.xsl'), null);
  assert.equal(resolveStylesheet('', 'xslt/main.xsl'), null);
});

test('finds the href of imports and includes', () => {
  const source = `<xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
<xsl:import href="a.xsl"/><xsl:include
  href='../b.xsl' />
<xsl:template match="x"><a href="c.xsl"/></xsl:template>
<xsl:import _href="d.xsl"/>
</xsl:stylesheet>`;
  assert.deepEqual(references(source), [
    ['"a.xsl"', 'xslt/html/a.xsl'],
    ["'../b.xsl'", 'xslt/b.xsl']
  ]);
});

test('uses the prefixes bound to the XSLT namespace', () => {
  const source = `<t:transform xmlns:t="http://www.w3.org/1999/XSL/Transform" xmlns:xsl="urn:other">
<t:include href="a.xsl"/><xsl:include href="b.xsl"/></t:transform>`;
  assert.deepEqual(references(source), [['"a.xsl"', 'xslt/html/a.xsl']]);
  const unprefixed = `<transform xmlns="http://www.w3.org/1999/XSL/Transform"><import href="a.xsl"/></transform>`;
  assert.deepEqual(references(unprefixed), [['"a.xsl"', 'xslt/html/a.xsl']]);
});

test('tolerates truncated sources', () => {
  assert.deepEqual(references('<xsl:import href="a.xsl'), []);
  assert.deepEqual(references('<xsl:import href='), []);
});
