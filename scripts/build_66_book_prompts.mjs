import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { OT_BOOKS } from '../src/data/otBooks.ts';
import { NT_BOOKS } from '../src/data/ntBooks.ts';

const filename = fileURLToPath(import.meta.url);
const root = path.resolve(path.dirname(filename), '..');
const output = path.join(root, 'prompts/66-books-cover-prompts.md');
const scenes = JSON.parse(fs.readFileSync(path.join(root, 'prompts/book-cover-scenes.json'), 'utf8'));
const books = [...OT_BOOKS, ...NT_BOOKS];
for (const [id, scene] of Object.entries(scenes)) {
  if (!books.some(book => book.id === id) || !scene.reference || !scene.scene) {
    throw new Error(`Invalid approved cover scene: ${id}`);
  }
}

export const COVER_STYLE = 'Warm atmospheric classical biblical oil painting, rich earth tones, natural materials, coherent lighting and realistic anatomy. Full-bleed horizontal 4:3 composition, readable focal subject at phone size, no outer frame or empty padding. No baked-in book title, theme word, chapter number, caption, watermark or signature. Fine ancient inscription texture is allowed on required scrolls or tablets; no invented readable modern lettering. Book labels are supplied outside the image by the app.';

export function promptForBook(book) {
  const scene = scenes[book.id];
  if (!scene) throw new Error(`No approved scene for ${book.id}; preserve its published prompt.`);
  return `Use case: illustration-story. Asset: ${book.name} book cover for Remora. Visual theme: ${book.themeWord}; key idea: ${book.keyWord}. Passage references: ${scene.reference}. Scene: ${scene.scene} ${COVER_STYLE}`;
}

function renderBook(book, number) {
  return `#### ${number}. ${book.name} — ${book.themeWord}\n` +
    `- **Theme Word:** ${book.themeWord} (Visual Anchor)\n` +
    `- **Key Word:** ${book.keyWord} (Theological Heartbeat)\n` +
    `- **Subtitle:** ${book.subtitle}\n` +
    `- **Chapters:** ${book.chapters} chapters\n` +
    `- **Filename:** \`${book.id}.png\`\n` +
    `- **Passages:** ${scenes[book.id].reference}\n\n` +
    '```text\n' + promptForBook(book) + '\n```\n';
}

export function generateMarkdown() {
  // Keep unapproved proposals out of the published prompt set.
  let md = fs.readFileSync(output, 'utf8').replaceAll('\r\n', '\n');
  const found = new Set();
  md = md.replace(/^#### (\d+)\.[^\n]*\n[\s\S]*?^```(?:text)?[ \t]*\n[\s\S]*?^```[ \t]*\n/gm, (block, number) => {
    const id = block.match(/\*\*Filename:\*\* `([^`]+)\.png`/)?.[1];
    if (!id || found.has(id) || !books.some(book => book.id === id)) throw new Error('Invalid cover prompt section');
    found.add(id);
    return scenes[id] ? renderBook(books.find(book => book.id === id), number) : block;
  });
  if (found.size !== 66) throw new Error(`Expected 66 cover prompt sections; found ${found.size}`);
  const note = 'Approved cover revisions (2026-12-02) use book-specific scenes and passage references from `prompts/book-cover-scenes.json`. Rebuild with `node scripts/build_66_book_prompts.mjs`. Sections without an approved scene are preserved unchanged.\n\n';
  if (!md.includes('Approved cover revisions (2026-12-02)')) md = md.replace(/^(# [^\n]+\n\n)/, '$1' + note);
  fs.writeFileSync(output, md);
  console.log(`Updated ${Object.keys(scenes).length} approved cover prompts; retained all other sections.`);
}

if (process.argv[1] && path.resolve(process.argv[1]) === filename) generateMarkdown();
