# Approved book cover updates — 2026-12-02

Reviewed all 66 book covers and their prompts. This release applies only the 11 completed proposals approved by the user on December 2, 2026.

## Published scope

- Updated 11 covers and their matching Android bundled copies: Joshua, 2 Samuel, 1 Chronicles, Ecclesiastes, Isaiah, Zephaniah, Zechariah, Matthew, Mark, Luke and John.
- Updated only those 11 prompt sections, adding specific scenes and passage references. The other 55 published prompt sections are preserved.
- Matthew, Mark, Luke and John combine narrative scenes with framed King, lion, ox and eagle pictures in the upper-right corner.
- Kept the existing 2 Kings cover at the user’s request.
- The remaining 55 covers and six legacy filename aliases are unchanged.
- Images were created or edited with built-in image generation and visually reviewed.

## Approved corrections

| Book | References | Change |
|---|---|---|
| [Joshua](../public/books/joshua.png) | Joshua 6:6–20; Numbers 4:5–6 | Cover the exposed ark during transport while preserving the Jericho scene. |
| [2 Samuel](../public/books/2samuel.png) | 2 Samuel 6:12–16; Numbers 4:5–6 | Cover the transported ark and dress the dancing David in simple linen. |
| [1 Chronicles](../public/books/1chronicles.png) | 1 Chronicles 22:1–5; 28:9–19; 29:1–9 | A temple under construction beside David conflates his preparations with Solomon’s later building. |
| [Ecclesiastes](../public/books/ecclesiastes.png) | Ecclesiastes 1:2–11; 3:1–13 | Remove the prominent glass hourglass from the otherwise effective four-seasons composition. |
| [Isaiah](../public/books/isaiah.png) | Isaiah 6:1–7 | Make the foreground seraph’s six-wing arrangement match the passage, including covered face and feet. |
| [Zephaniah](../public/books/zephaniah.png) | Zephaniah 1:12–13; 3:12–17 | Replace the later glass-and-metal lantern with an ancient clay oil lamp. |
| [Zechariah](../public/books/zechariah.png) | Zechariah 4:1–14 | Restore the vision’s distinctive reservoir bowl and seven supplied lamps, rather than a generic menorah. |
| [Matthew](../public/books/matthew.png) | Matthew 21:1–11; 28:18–20 | Use the royal entry as the main scene and retain a King portrait in the user-requested framed inset. |
| [Mark](../public/books/mark.png) | Mark 1:29–34; 10:42–45 | Use narrated healing and service as the main scene, retaining the lion in a framed inset. |
| [Luke](../public/books/luke.png) | Luke 10:30–37 | Use the compassionate Samaritan as the main scene, retaining the ox in a framed inset. |
| [John](../public/books/john.png) | John 1:1–14,35–39 | Use the incarnate Word and disciples in light as the main scene, retaining the eagle in a framed inset. |

## Awaiting a separate review

No replacement has been applied for these seven earlier proposals: 1 Corinthians, Galatians, Philippians, Philemon, James, Jude, Revelation. Their existing images and published prompts remain unchanged.

## Prompt maintenance

- [Published prompt catalog](66-books-cover-prompts.md)
- [Approved scene source](book-cover-scenes.json)
- Run `node scripts/build_66_book_prompts.mjs` to rebuild the approved sections. The generator preserves all other sections rather than publishing unapproved drafts.

## Delivery and validation

The approved images use the existing PNG paths in `public/books/` and `android/app/src/main/assets/books/`. A dedicated web cover cache bypasses older shell-cached covers while preserving offline Scripture and chapter art. Android covers are bundled, so displaying them on a phone requires the updated APK.

Validation includes approved-source hashes, equality of web/Android copies, unchanged-cover hashes, preservation of all other prompt sections, reproducible prompt generation, and service-worker routing/activation checks.

Review baseline: `649b4a655ae1087bca7177f1d75adb30fd8f2410`.
