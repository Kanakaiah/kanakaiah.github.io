// Generate Lookup-only BSB text from the structured USFM source. The reader
// keeps its existing text and section headings in bible.db.
const fs = require('node:fs');
const path = require('node:path');
const { execFileSync } = require('node:child_process');
const { DatabaseSync } = require('node:sqlite');
const { toJSON } = require('usfm-js');
const { renderVerseObjects } = require('./build_bible.cjs');
const root = path.resolve(__dirname, '..');
const zip = path.join(root, 'bsb_usfm.zip');
const codes = 'GEN EXO LEV NUM DEU JOS JDG RUT 1SA 2SA 1KI 2KI 1CH 2CH EZR NEH EST JOB PSA PRO ECC SNG ISA JER LAM EZK DAN HOS JOL AMO OBA JON MIC NAM HAB ZEP HAG ZEC MAL MAT MRK LUK JHN ACT ROM 1CO 2CO GAL EPH PHP COL 1TH 2TH 1TI 2TI TIT PHM HEB JAS 1PE 2PE 1JN 2JN 3JN JUD REV'.split(' ');
const db = new DatabaseSync(path.join(root, 'android/app/src/main/assets/bible.db'), { readOnly: true });
const find = db.prepare('SELECT text_en FROM verses WHERE book_id = ? AND chapter = ? AND verse = ?');
const normalize = value => String(value || '').replace(/<[^>]+>/g, '').replace(/\s+/g, ' ').trim();
const corrections = {}; let count = 0;
for (let book = 1; book <= codes.length; book++) {
  const source = execFileSync('tar', ['-xOf', zip, `${codes[book - 1]}.usfm`], { encoding: 'utf8' });
  const parsed = toJSON(source); const state = { inWj: false };
  for (const [chapter, verses] of Object.entries(parsed.chapters)) for (const [verse, data] of Object.entries(verses)) {
    if (verse === 'front') continue;
    if (!/^\d+$/.test(verse)) throw new Error(`Unsupported verse range ${codes[book - 1]} ${chapter}:${verse}`);
    const wasInWj = state.inWj;
    let text = renderVerseObjects(data.verseObjects, state, { lookupOnly: true });
    if (state.inFootnote) throw new Error(`Unclosed note at ${codes[book - 1]} ${chapter}:${verse}`);
    if (state.inWj) text += '</span>';
    else if (text.includes('<span class="words-of-jesus">') && text.split('<span class="words-of-jesus">').length > text.split('</span>').length) text += '</span>';
    if (wasInWj) text = '<span class="words-of-jesus">' + text;
    text = text.replace(/\n/g, ' ').trim();
    const row = find.get(book, Number(chapter), Number(verse));
    if (!row || !normalize(text)) throw new Error(`Missing verse ${codes[book - 1]} ${chapter}:${verse}`);
    const original = normalize(row.text_en), clean = normalize(text);
    if (original !== clean) {
      // A correction may remove notes, but must not invent or reorder text.
      const a = original.replace(/\s/g, ''), b = clean.replace(/\s/g, ''); let i = 0;
      for (const char of a) if (char === b[i]) i++;
      if (i !== b.length) throw new Error(`Verse mismatch ${codes[book - 1]} ${chapter}:${verse}`);
      corrections[`${book}:${chapter}:${verse}`] = text;
    }
    count++;
  }
}
if (count !== 31086) throw new Error(`Unexpected verse count: ${count}`);
fs.writeFileSync(path.join(root, 'android/app/src/main/assets/bsb_lookup_corrections.json'), JSON.stringify(corrections));
console.log(`Validated ${count} BSB verses; wrote ${Object.keys(corrections).length} Lookup corrections.`);
