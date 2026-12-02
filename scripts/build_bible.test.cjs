const test = require('node:test');
const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const path = require('node:path');
const { toJSON } = require('usfm-js');
const { renderVerseObjects } = require('./build_bible.cjs');

test('BSB verse rendering excludes nested notes and section headings', () => {
  const zip = path.join(__dirname, '..', 'bsb_usfm.zip');
  const source = execFileSync('tar', ['-xOf', zip, 'JHN.usfm'], { encoding: 'utf8' });
  const chapter = toJSON(source).chapters['3'];
  const render = verse => renderVerseObjects(chapter[verse].verseObjects, { inWj: false }, { lookupOnly: true });
  const verse3 = render('3');
  assert.match(verse3, /born again\./);
  assert.doesNotMatch(verse3, /born from above|3:3|verse 7/);
  const verse16 = render('16');
  assert.match(verse16, /one and only/);
  assert.match(verse16, /Son, that everyone/);
  assert.doesNotMatch(verse16, /3:16|only begotten|verse 18/);
  assert.doesNotMatch(render('21'), /John’s Testimony about Jesus/);
});

test('a self-contained footnote does not suppress the following verse text', () => {
  const output = renderVerseObjects([
    { type: 'text', text: 'Before ' },
    { type: 'footnote', tag: 'f', content: 'note', endTag: 'f*' },
    { type: 'text', text: 'after' }
  ], { inWj: false }, { lookupOnly: true });
  assert.equal(output, 'Before after');
});

test('malformed nested Mark footnotes preserve subsequent verse text', () => {
  const zip = path.join(__dirname, '..', 'bsb_usfm.zip');
  const source = execFileSync('tar', ['-xOf', zip, 'MRK.usfm'], { encoding: 'utf8' });
  const verse = toJSON(source).chapters['13']['14'];
  const state = { inWj: false };
  const output = renderVerseObjects(verse.verseObjects, state, { lookupOnly: true });
  assert.match(output, /standing where it should not be/);
  assert.match(output, /flee to the mountains/);
  assert.doesNotMatch(output, /spoken of by Daniel the prophet|where he should not be|\\f/);
  assert.notEqual(state.inFootnote, true);
});

test('the normal Bible conversion retains its existing section rendering', () => {
  const objects = [{ type: 'text', text: 'Verse. ' }, { type: 'section', tag: 's1', content: 'Heading' }];
  assert.equal(renderVerseObjects(objects), 'Verse. Heading');
  assert.equal(renderVerseObjects(objects, { inWj: false }, { lookupOnly: true }), 'Verse. ');
});
