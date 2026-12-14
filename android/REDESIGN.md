# Material 3 redesign

## Sequence

1. Establish a build, test and screenshot baseline of the active application.
2. Define navigation restoration and app/reader theme precedence.
3. Review Today, Reader and Practice mockups, including the four palettes,
   Telugu text and large text, before rolling out visual changes.
4. Consolidate theme ownership and validate Today → Reader → return.
5. Apply approved components to the remaining screens and adaptive layouts.
6. Validate existing data, accessibility, offline use and speech/review flows.

## Baseline — October 30, 2026

- Standard debug APK builds successfully.
- A forced rerun of all 162 unit tests passes (28 suites, no failures/errors).
- The active entry point is `MainActivity` → `MainScaffold`. The existing
  `MainScreenTest` exercises the unused sample screen.
- `AppBaselineTest` exercises actual app navigation and settings-screen
  restoration after Activity recreation, and saves reference screenshots.
- The isolated app and instrumentation APK both compile. Both smoke tests pass
  on the connected Samsung SM-F971U1 (API 37). Reference captures of Today,
  Lookup, Bible and Settings are in `app/build/reports/baseline/`.
- The installed Windows emulator binary rejects the available ARM64 AVD as
  incompatible with its reported x86_64 host. Device UI validation uses a
  separate test application ID instead.

## Navigation and appearance contract

Foundation validation (October 30, 2026): app and instrumentation APK builds
pass; all 166 unit tests pass; all four navigation/theme UI tests pass on the
isolated Samsung device install. Full process-death restoration, reader/drill
continuation, contrast, and adaptive layouts remain later acceptance checks.

The four top-level destinations remain Today, Lookup, Practice and Bible.
Back closes the visible reader, guide, settings or retention screen before
changing the selected tab. At a non-Today root, Back returns to Today; at Today,
Android handles exit. An in-app Back button and system Back must agree about
the destination they reveal. Settings opened from Lookup returns to Lookup.
A reader opened from a guide returns to that guide, preserving the parent book.

The M3 shell will keep global navigation visible at all four root destinations
(bar on compact windows, rail on wider windows). Active reading and drills
use focused layouts. The mockup is approved; the current Bible and Practice
layouts remain intact until their respective implementation stages.
Tab scroll positions, selected book/chapter, search queries and drill progress
need explicit restoration tests as those screens migrate. Activity recreation
is tested separately from process-death restoration; passing one does not prove
the other.

There is one saved palette choice: `black`, `dark`, `sepia` or `white`. Choosing
it from either Settings or the reader updates the same preference. Reader
typography and its existing palette rendering remain deliberate reading styles,
not independent global theme state. Existing aliases stay accepted. Dynamic
color is deferred until the mockups establish its interaction with fixed palettes.

`MainScaffold` owns the app's theme. Legacy color tokens read its composition
scope instead of mutable global state, so nested themes cannot overwrite parent
colors. View models save preferences, then publish a settings revision for the
other screen to reload. Reloading settings does not publish another revision;
this avoids a synchronization loop and the former read-before-save race.

System font scaling remains enabled. The app text-size preference is applied
once to app chrome, while the reader applies its own existing scale to Scripture.
The M3 typography pass must verify large-text and Telugu layouts before changing
that behavior. Contrast corrections and full M3 role mapping are part of the
visual foundation step, not established by these state-management changes.

## Mockup review — Daily focus approved

The user approved Daily focus on October 30, 2026.

Two interactive home-screen alternatives share the same reader and practice
screens: **Daily focus** puts the next review first; **Library first** leads with
collections. Daily focus is the recommended starting point for the daily habit.

The preview includes Paper, Midnight, Walnut and Sepia palettes, English and
Telugu Scripture specimens, and text scaling from 100–150%. Progress and library
counts are illustrative. The prototype explores appearance and transitions; it
does not run the Android scheduler or write application data.

Browser QA covered the recall/reveal/grade/completion sequence, switching
palettes and variants, and the reader and Library first layout at 320px with
150% text. No horizontal overflow was found in those tested states. This is
visual-prototype QA, not native Android accessibility certification.

Approval applies to the chosen hierarchy, palette direction, typography and
component treatment. Implementation should retain existing drills, saved
preferences and scheduling behavior, then validate the native screens on device.

## Implementation — Today and visual foundation

The first approved visual slice implements the four fixed palettes as M3 semantic
roles, the standard M3 UI type scale, the navigation bar treatment, and the Today
hierarchy: daily review, reading, then collections. Content is capped at 640dp on
wide windows. Controls wrap or grow with text; collection actions use M3 buttons.
Existing collection inspection, add/create actions, review scope and order remain
available. Review scope and order now sit under Review options.

The hero reports real **verse** counts and retains the existing verse scheduler.
Chapter and book-theme practice remain separate collection actions in this slice.
Empty libraries offer Add verses; zero-due libraries offer optional practice.
The reading card starts at the current reader chapter and follows chapter changes
within the running app. The subsequent Reader stage adds persistence across
process restarts, as described below.

Collections now show learned progress only: the former fallback incorrectly used
due verses as learned progress. The default streak is zero when no saved value exists; the former repository
fallback fabricated a 14-day streak. Hard-coded labels on accent-filled buttons were updated to onPrimary so
legacy screens remain legible with the new palette. The Reader stage follows
below; practice layouts, navigation at Bible/Practice roots and the wide-window
rail remain subsequent stages.

Validation includes unit checks for semantic text contrast in every palette and
native checks for empty-library actions, collection/order selection, 320dp layout
at 150% text, Telugu book labels, and Today → Reader → Today navigation. Native
screenshots are written to the isolated app's baseline folder. On October 30,
2026, both APKs built, all 166 unit tests passed, and all seven native tests passed
on the isolated Samsung install (API 37). The compact text check measures visible
line bounds with one pixel of raster-rounding tolerance and rejects ellipsis.
This does not establish full accessibility compliance.

## Implementation — Reader and saved chapter

The reader now shares the app's four palettes. Its header has Back, a wrapping
chapter title, reading settings, and an overflow menu for listening, immersed
reading, and commentary. Translation/chapter selection remains available below
the title and from the bottom chapter control. Header and footer are measured so
Scripture has sufficient padding at larger text sizes. Reading settings now use
M3 filter chips, switches, tonal surfaces and a live typography preview.

Scripture retains the saved typeface and size. Section headings preserve source
casing. Line spacing now uses the selected font size and spacing multiplier once;
the former calculation multiplied an already expanded line height a second time.
Verse selection, references, recall grading and the existing study sheets remain.

The last successfully loaded chapter is stored atomically as book:chapter under
reader_position in the existing session_state table. This adds no schema migration
and uses a separate key from practice sessions. Startup validates the book, clamps
the chapter to the book's range, and falls back to Genesis 1 for invalid data.
Today shows Continue reading only when there is a saved reference. Restoration is
at chapter granularity; precise scroll/verse position is not saved.

Newer chapter requests cancel previous loads. A mutex serializes database commits
even if an older SQLite write completes after cancellation. This prevents an older
request or startup load from replacing the latest selection. Checks cover
saved-chapter restoration in a new view model, invalid saved data, rapid requests,
palette consistency, reader activity recreation, large-text English/Telugu layouts,
and a separate force-stop/relaunch validation on the isolated install.

Validation on October 30, 2026: the full 170-test unit suite passed; all 18 Reader
unit tests were rerun and passed after the final persistence safeguard. Both APKs
build. Eight navigation/theme/layout tests pass on the isolated Samsung install,
plus one separate test after force-stopping the app confirms Genesis 2 restores
from the saved database value. Reader and settings screenshots are in
app/build/reports/baseline. Full unit reports are preserved under
app/build/reports/reader-full-unit-suite.

## Practice — focused verse review

Verse Practice now uses a Material 3 header, queue progress, a compact mode menu,
serif reference, tonal answer card and a two-by-two Again / Hard / Good / Easy
grade group. Recall is the initial mode for new sessions; saved mode identifiers
remain compatible. Existing drills stay available. Puzzle completion now waits
for an explicit grade rather than recording Good automatically. Listening keeps
its existing audio completion behavior.

The grade buttons use the existing view-model ceiling for hints and measured
attempts. No scheduler thresholds were changed. Both practice view models reject
duplicate grade submissions while saving, with regression tests that verify a
single review/outcome. The mixed daily player shares the header, mode menu and
verse grade controls; its specialized anchor/theme cards are a later design pass.

The verse screen scrolls for large text and keyboard use, limits reading width
on larger windows, resets drill composition between verses, and provides an
explicit exit to Today. Completion describes the reviewed queue rather than
claiming all material is mastered. Existing drill surfaces use theme roles.

Validation on October 30, 2026: the full 172-test unit suite passes. Eight existing
navigation, theme, Today and Reader device checks pass. All four Practice device
tests pass on the final build: Recall reveal/grade/completion, hint-limited grades,
typed-answer review with measured-accuracy logging, and compact 320 dp
English/Telugu review layouts at 150% text across all four palettes. Fixtures create and remove
only their own verses and collection in the isolated test app. Screenshots are
under app/build/reports/baseline/practice-*.png.

Remaining acceptance coverage includes microphone/TTS behavior, every drill at
large text, process restoration of hint/attempt details, and full accessibility.

## Chapter-anchor and book-theme practice

The standalone anchor and theme drills now share the focused Material 3 header,
scrolling 640 dp maximum content width, tonal answer cards, minimum 48 dp action
buttons, and explicit Again / Hard / Good / Easy grades. Theme scope chips wrap
and retain their whole-Bible, Old Testament and New Testament filters. Skipping
is labeled as ungraded. Completion describes reaching the end of the queue,
without claiming every item is mastered or that nothing is due.

Anchor number-to-word, word-to-number and numeric-plate cues remain available.
The answer form dismisses the keyboard on Check or Show, displays existing
correct/near/confused-chapter feedback, and retains the supplied answer. System
Back now follows the anchor screen's exit action into verse practice. Theme Back
returns to Today. The existing numeric plate placeholder remains; this stage
does not add downloaded artwork or localize the anchor/theme content database.

Both view models reject repeated grades while saving. Theme skip/filter/restart
actions cannot change the queue mid-save. A selected anchor book cancels the
initial queue load so startup cannot replace that selection. The scheduler and
answer-judging thresholds are unchanged. Shared cards inside the separate mixed
daily session player remain a later pass.

The full unit suite passes (175 tests). Device regression testing also identified
a keyboard/scroll issue in the prior verse typing screen: nested scroll areas
could leave Check beneath the keyboard. The focused verse form now uses its
parent scroll container, and submission clears keyboard focus. The typing test
uses a compact 400 dp by 700 dp fixture, waits for keyboard visibility before
entering text, captures the keyboard-open screen, and asserts that tapping Check
reveals the submitted answer. This avoids passing only on the unfolded display
with its keyboard hidden and avoids injecting text during keyboard startup.

Device validation on October 30, 2026: all 17 distinct checks pass across the stage.
The initial 17-check run passed 16 and exposed the typing keyboard issue; all four
verse-practice checks were rerun successfully on the final build after its fix.
The new coverage includes anchor directions and answer feedback, theme filters,
ungraded skipping, explicit grades, completion and next-item scroll restoration,
real Today-to-anchor/theme navigation and Back behavior, plus 320 dp layouts at
150% text size across four palettes with English and Telugu content samples.
These samples test rendering, not a new database translation feature.
The two APKs build successfully. Device logs are in
app/build/reports/study-practice-device-tests.txt and
app/build/reports/practice-keyboard-regression.txt; screenshots are under
app/build/reports/baseline/anchors-*.png and themes-*.png.

## Bible library

The library retains the large 4:3 covers and adds testament and section filters,
whole-Bible search, responsive columns, and restoration of the library's scroll
position when returning from a book guide. Clearing a search restores the chosen
testament and section.

Validation on November 2, 2026: both isolated APKs built and all 177 unit tests
passed. Two focused checks passed on the isolated Samsung app, covering navigation,
testament filtering, whole-Bible search, and return from a guide. A screenshot is
at app/build/reports/baseline/bible-library.png. Additional compact layout coverage
is described below; unfolded library layout coverage remains open.

## Book Guide

The approved guide design adds direct chapter and book selection, chapter anchor
controls, and refreshed structure, key verse, memory sentence and resource sections.
Returning from the reader retains the guide's scroll position and reveal state.
The isolated APKs build and 178 unit tests pass. Three focused phone checks pass
for library navigation, search, selecting Genesis 2 and returning through the guide.
The guide screenshot is at app/build/reports/baseline/book-guide.png.

LibraryGuideDesignTest passes both device tests on November 2, 2026. The layout
matrix covers 320 dp width at 150% font scale, all four themes, and English/Telugu
book titles for both screens, checking text layout at overview, card, key-verse,
and memory-sentence positions. It caught a clipped chapter-artwork badge: that
badge now has minimum dimensions and padding instead of a fixed 28 dp size.
The second test covers guide anchor reveal, entering chain practice, correct and
missed answers, the resulting callback values, and exiting back to the guide.
Fixtures do not write practice progress. Both isolated APKs build. Accessibility
coverage here is limited to selected semantic labels, actions, disabled states,
and text clipping; TalkBack navigation, contrast measurement and a full touch-target
audit remain open. Chain practice at enlarged text remains a separate check.

## Chapter Themes book picker

The picker uses wrapping testament filters, whole-Bible name search and tappable
Material 3 book cards. Due and learned counts use the existing mastery data;
clearing search restores the selected testament. The isolated APKs build and two
focused device checks pass for filtering, cross-testament search, progress values,
selection and Today-to-anchor-practice navigation. A device screenshot is at
app/build/reports/baseline/chapter-picker.png. Large-text, theme and accessibility
coverage for this picker remains open.

## Shared foundation follow-up

The approved foundation now defines explicit interface typography roles. Reader
section headings use the same size and line height regardless of paragraph index.
Scramble and Listen surfaces/highlights, Eraser placeholders, and the Speech
microphone use semantic surface/content pairs instead of the problematic fixed
dark/light combinations. This is the first foundation increment, not completion
of the full screen migration; other literal styles and feedback colors remain.

Both isolated APKs build and all 178 unit tests pass, including palette contrast
checks. Eight device checks pass on the isolated phone across Reader, nested theme
scope, Today, Practice, Bible Library, Book Guide and Chapter Themes picker.
ReaderDesignTest compares first and subsequent heading font size, line height and
weight at 150% text across four palettes and English/Telugu samples. Its fixture
screenshot is at app/build/reports/baseline/reader-compact-white-en-150.png.
These checks do not establish full contrast coverage for every practice state,
TalkBack behavior or the separately planned Reader/Immerse redesign.

### Repeat the checks

Run from this directory:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --console=plain
# Force test execution rather than accepting Gradle's up-to-date result:
.\gradlew.bat :app:testDebugUnitTest --rerun --console=plain

# Build an isolated copy; ordinary debug/release application IDs stay unchanged.
.\gradlew.bat -PisolatedUiTests=true :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
```

Use an explicit device serial for installation and execution:

```powershell
$uiAppId = (Get-Content app/build/outputs/apk/debug/output-metadata.json -Raw | ConvertFrom-Json).applicationId
if (-not $uiAppId.EndsWith('.uitest')) { throw 'Build the isolated UI test app first.' }
adb -s DEVICE_SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
adb -s DEVICE_SERIAL install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s DEVICE_SERIAL shell am instrument -w -e class io.github.kanakaiah.remora.AppBaselineTest "${uiAppId}.test/androidx.test.runner.AndroidJUnitRunner"
adb -s DEVICE_SERIAL pull "/sdcard/Android/data/$uiAppId/files/baseline" app/build/reports/baseline
```

For the navigation/theme foundation regression suite, use
`io.github.kanakaiah.remora.AppBaselineTest,io.github.kanakaiah.remora.ThemeScopeTest,io.github.kanakaiah.remora.TodayDesignTest,io.github.kanakaiah.remora.ReaderDesignTest`
as the instrumentation `class` argument. This adds Lookup → Settings → Lookup
→ Today navigation and verifies nested theme isolation and theme recomposition.

The UI suite requires the isolated `.uitest` install. It does not
clear databases or seed personal progress. Screenshots belong under ignored
build output, not in the bundled application assets. Full accessibility and
upgrade migration remain separate acceptance checks. Run PracticeFlowTest and
PracticeDesignTest for the isolated review fixtures and compact layout checks.
StudyPracticeDesignTest adds the anchor/theme interaction and large-text fixtures;
AppBaselineTest also checks both drills through real application navigation.

To verify chapter persistence, run the suite above (it ends the real-reader test
at Genesis 2), run `adb -s DEVICE_SERIAL shell am force-stop $uiAppId`, then run
`io.github.kanakaiah.remora.ReaderResumeTest` in a separate instrumentation invocation.
This is separate from the Activity recreation test and does not clear user data.

## Immerse sentence reading — November 3, 2026

The approved one-verse reader now defaults to left-aligned sentence blocks,
26sp text, 1.6 line spacing, and modest separation between complete sentences.
An appearance sheet saves text size, line spacing, serif/sans/system font,
sentence/continuous layout, and app/paper/night palette independently of the
chapter reader. Long verses scroll instead of shrinking. Focus retains the
layout of hidden controls, removes their accessibility actions, and keeps
Restore and an active audio Stop reachable. The shared memory-practice reader
retains recall masking and exposure scoring.

Reading boundaries use locale-aware ICU sentence analysis rather than the
recall clause splitter. Tests cover raw-text preservation, abbreviations,
quotes, punctuation, blank lines, fragments, Telugu, and Tamil. Sentence layout
does not rewrite the verse; Continuous text remains available.

Validation: six `ImmersedReaderDesignTest` local tests passed. On the connected
Samsung, both `ImmersedReadingDesignTest` cases and
`AppBaselineTest#immerseKeepsChapterAndRestoresControls` passed. These cover
stable Focus bounds, saved appearance after reopening, audio Stop availability,
320dp / 200% text scrolling in three scripts and light/dark palettes, and actual
Reader entry, verse navigation, single-verse audio, exit, and selection retention.
The appearance sheet is tested on-device; nested dialog interaction under
Robolectric was unreliable. Full TalkBack walkthrough and all fold/rotation
combinations remain separate acceptance checks.

Approved follow-up: Immerse's default layout is now **Phrase blocks**. It also
breaks after commas and semicolons, retaining punctuation, closing quotes, and
source whitespace. Commas within numbers such as `1,000` stay intact; colons
retain their existing behavior. Continuous text and recall scoring are unchanged.
Seven local Immerse tests passed, including phrase boundaries in English, Telugu,
and Tamil. Both device Immerse tests passed after the phone was unlocked,
covering the visible comma breaks, continuous layout, appearance persistence,
Focus, and large-text scrolling. The regular app was updated in place.

## Chapter artwork refresh — November 3, 2026

The chapter gallery previously returned cached images indefinitely. Job's old
42 images remained on the phone despite the updated PNG files being published.
The loader now displays cached artwork immediately and revalidates on first use
in each process, or when reopened after a five-minute memory-cache interval.
ETag/Last-Modified conditional requests avoid downloading unchanged images;
failed requests retain the offline image and can retry after one minute.
PNG remains preferred over JPG, including when a newer PNG replaces an older
JPG. Decoding succeeds before atomic disk replacement, and decoded memory is
bounded to 32 MiB with image dimensions sampled to at most 1536 pixels.

Seven native Android cache tests passed: legacy replacement, memory expiration
and 304 responses, restart refresh, offline/invalid-image recovery, JPG-to-PNG
migration, corrupt cache recovery, and cancellation. These run on-device because
Windows/Robolectric file-rename behavior differs from Android's AtomicFile.
All 42 Job PNGs were fetched from the published site and copied into the regular
app's image cache; all 42 on-device SHA-256 hashes matched the downloaded files.
During delivery Android reported a new installation time and package UID, with
the previous cache gone. No uninstall or app-data-clear command was performed;
preservation of earlier personal progress could not be confirmed.

## Verse and collection import fixes — November 13, 2026

Memory previews and saved passages now exclude editorial headings. BSB uses the
clean source-text corrections; remote text removes heading markup, with known
LSB Psalm superscriptions handled separately. Verified the reported Psalm 14:1,
Psalm 32:1–2, and John 1:1 examples against live LSB on the phone. Existing saved
references use the same cleanup when reloaded.

Add Verse search uses only the selected translation and displays one book name
in that translation's language. Today's redundant New collection shortcut was
removed; creation remains in Manage collections.

Preset import keeps progress visible through saving, chapter downloads, and
library refresh. Missing chapters download with concurrency limited to three;
the artificial per-entry delay is removed. Repeated taps cannot overlap imports.
Collection totals reflect actual saved passages: the 75-entry Well-Known preset
contains both 2 Corinthians 5:17 and 5:17–19, resulting in 74 unique passages.

Validation: 261 of 262 tests passed in the full unit run; the new import test
initially assumed 75 unique passages. After correcting that assumption and the
displayed total, all 20 focused repository, Today, and text-cleanup tests passed.
All 14 device checks passed, including English/Telugu labels, collection actions,
large text and themes, and a live uncached import. That import fetched all 63
required LSB chapters in 5.074 seconds on the test connection and verified that
every passage had selected-version text cached.
The regular app was updated in place and launched successfully. Android retained
its first-install timestamp, and the original 30-second screen timeout was restored.

## Practice position and ordering — November 13, 2026

Immerse now shows `Verse N of total` below the reference, including when controls
are hidden. Practice has a Verse order menu beside its mode picker; Immerse has
the same options through the sort icon beside audio. Bible order uses book,
chapter, and verse; Random order reshuffles the current queue and supports
Shuffle again. Selecting any order starts at the first verse of the reordered
queue, including selecting Bible order again or choosing Shuffle again.

Queue IDs, position, and order are saved together in a database transaction.
Restoring the session keeps the saved permutation. Reordering preserves review
history, attempts, and hint exposure; it pauses active practice audio and clears
its old playback position before the next playback uses the new queue.

All 26 focused local tests passed, including restoration and exposure retention.
All six phone checks passed across navigation, ordering menus, focus mode,
English/Telugu/Tamil at double text size, themes, and reveal/grade flows. The
large-text test measures visible line edges because a paragraph's available
width can exceed the measured box of a short counter without clipping its text.
The regular app was updated in place and launched; its first-install timestamp
was retained and the original 30-second screen timeout was restored.

## Practice memory redesign — November 13, 2026

Implemented the approved Practice/Immerse proposal. Practice starts with Learn,
Recall, and Listen, with due/whole-collection choices and a shared order control.
Counts describe saved passages (a verse range is one item). Reordering and
changing the practice set restart at passage 1 and stop the old audio queue.
Due counts refresh after a saved review, and feedback uses the actual next due
date from the existing scheduler, including at the end of the queue.

Recall starts without text cues. Type and Recite share sequence-aligned word
feedback for missing, changed, and extra words. Speech transcripts can be edited
before comparison; recording remains explicitly initiated by the user. Partial
word matches cannot receive a successful unaided recall grade. First letters,
Blanks, Word order, reading, and listening save assisted-practice records without
changing the verse's recall schedule. Exposure survives mode/order changes and
session restoration. Reference recall has a separate history. Existing saved
verses and review records are retained, with no database reset or schema change.

Build a passage supports cumulative read/hide/check practice, smaller user-chosen
parts, joining adjacent thoughts, whole-passage context, and optional reflection.
First letters preserves script graphemes and can hide all cues before a check.
Blanks offers selected words, a complete thought, or the whole passage. Word
order uses sentence boundaries, independently selectable duplicate words, undo,
and reset. These are learning supports, not evidence of lasting mastery.

Listen offers Pause for recall and Continuous listening. Completion in the first
style hides the passage for a manual attempt; continuous playback retains repeat,
speed, background audio, and queue advancement. Listening does not award a recall
grade. Repeat/advance controls only appear for continuous playback.

Immerse defaults to coherent paragraphs, preserving verse boundaries in saved
ranges. Optional Thought focus keeps adjacent context available and hides that
context during recall. Movement remains manual. Appearance includes typeface,
size, line spacing, reading width, and palette. Thought boundaries use complete
sentences as a conservative fallback, not automatic comma/semicolon splitting
or a claim of semantic understanding. Source wording is not rewritten.

Theme recall withholds the image until requested or revealed. Requesting the
image cannot award a recall grade, including after rotation. Anchor logs retain
the target direction. Daily mixed practice applies the same assisted/unaided
distinction; retention summaries exclude practice/reference activity from verse
recall metrics. The existing scheduling algorithm is unchanged.

All 271 local tests passed with no failures or skips, including pause-for-recall,
guided learning at double text size, transcript states, word alignment, separate
activity histories, rollback, restoration, and order changes. Both regular and
isolated debug builds succeeded. The isolated app and its instrumentation APK
are installed. Phone validation was completed on November 14: all 24 distinct
device checks passed (25 executions, including one repeated screenshot check).
Coverage includes all learning modes, recall/reference histories, aligned typed
feedback, ordering, theme/anchor flows, listening errors, real pause-for-recall,
continuous background playback and return position, and next-chapter playback
with the screen off. Long English, Telugu, and Tamil passages scroll at double
text size without horizontal text clipping. Appearance settings persist, and
quiet reading retains its text viewport. Test expectations were updated for
coherent paragraphs and passage counters; dialog screenshots now capture the
composited display instead of relying on Compose-root ordering.

The regular app was updated in place and launched successfully. The user database
SHA-256 was identical immediately before and after installation, and Android
retained the original first-install timestamp. The updated Practice screen shows
262 existing passages. Visually checked the regular app's start screen and LSB
John 1:1 in Immerse, including the visible counter and compact bottom controls.
No grades were submitted to the regular app during validation. The original
30-second screen timeout was restored. No claim of improved long-term memory is
made from UI or automated tests; delayed-recall evaluation remains a separate
user study.

## Complete key-verse collection import — November 14, 2026

The guide contains 206 source entries. Seventy-seven entries, from Job through
Malachi, store only chapter:verse; the importer previously omitted them because
it did not supply their stored book. It also kept only the first parsed reference
from `Philemon 1:10, 16`. Imports now qualify bare references with the row's book,
retain every parsed reference, and reject unreadable or mismatched references
before writing passages. The complete result is 207 distinct saved passages
covering all 66 books, including both Philemon 1:10 and 1:16.

Collection metadata derives its count from the entries. Removed misleading
66/206-verse labels from the import choices. Progress uses the actual distinct
passage total, and completion separates new passages from already-saved ones.
Re-importing attaches existing passages to the collection without resetting their
review records or inserting duplicates.

Validation: all 21 targeted repository/Today local tests and both phone checks
passed. The regression fixture reproduces the old 129-passage result, confirms
78 additions, preserves an existing graded record, checks all book memberships,
and verifies that a second import adds zero. Malformed-source validation confirms
that no partial import is written. The regular app was updated in place; its
library was empty immediately before this update, so the live import added the
full 207 passages. Verified the collection card's 207 total, all 66 book IDs,
both Philemon entries, and cached LSB text for every imported verse. Restored the
original 30-second screen timeout.

## Awake Immerse and continuous Bible reading — November 19, 2026

Approved for both silent reading and audio. Both Immerse entry points now share
an enabled-by-default Keep Immerse awake preference. The Compose screen-on
request belongs to the visible dialog content; it does not alter the device's
timeout, brightness, or lock settings. Reading appearance exposes the switch,
and regular reader settings expose the same preference.

Bible Immerse keeps its session open across chapter/book boundaries, goes back
to the previous chapter's actual last verse, and displays the selected version.
Listen from here queues the remaining chapter and follows service playback into
the next chapter. Explicit exit stops that session; backgrounding or rotating
the Bible Immerse screen does not stop the foreground speech service. Collection
Immerse retains its collection order and navigation.

The regular reader renders a bounded window of up to five chapters with stable
paragraph keys. Prefetching does not change the active chapter or saved position.
Scrolling updates the chapter picker and saves a verse position; explicit jumps
reset the viewport. Prepending and evicting chapters retain the visible anchor.
Verse selection/reference actions remain scoped to their chapter. Scrolling away
from speech suspends automatic following and provides Return to audio.

Continue chapters defaults on for Bible reading and listening and persists in
existing settings storage. Disabling it retains explicit chapter navigation.
Selected-verse speech stays bounded, the Bible never wraps at Revelation, and
loading failures retain the current text with Retry. Reader/service loads use
the selected translation without substituting bundled BSB on network failure.
Headings remain those supplied by the selected edition; loading a chapter no
longer requires fetching another edition's headings. Highlighting metadata is
read without downloading the saved practice library.

Validation: all 57 targeted local tests passed, with no failures or skips.
Coverage includes the 27 existing reader regressions, chapter/book boundaries,
position restoration, cancellation, unavailable chapters, scoped selections,
remaining-verse speech queues, audio follow/return, settings, and Immerse.
Native-rendered Compose tests cover short-chapter scrolling, keeping Immerse
open across both directions of a boundary, and the shared awake preference at
double text size. Reviewed the generated reader and Immerse previews. Both the
regular APK and isolated app/test APKs build successfully; package identities
were checked.

All eight targeted tests passed on the Samsung SM_F971U1 in the isolated app:
Immerse forward/reverse chapter navigation, continuous-scroll position tracking,
both Immerse screens staying awake through 18 seconds of inactivity with a
15-second device timeout, Immerse audio continuation with manual screen lock,
reader audio crossing a chapter boundary with the screen off, audio crossing a
book boundary, and selected-verse speech stopping after its queue. Reviewed
phone captures of the chapter transition and continuous reader. Test fixtures
restore reading preferences/position and remove their temporary practice data.

Updated regular Remora in place on November 19 at 11:46. The complete user
database had the same SHA-256 before and after installation, preserving all
207 saved passages, their collection memberships, and the existing review
record. The original November 13 first-install timestamp remains unchanged.
The app launched successfully and restored Psalms 99 in LSB; its Today screen
still showed 207 verses. Restored the original 30-second device screen timeout.

## Chapter book picker and gallery layout controls — December 2, 2026

Implemented the approved Android design. The chapter guide's book name opens a
Material 3 bottom sheet with cover thumbnails, chapter counts, theme words,
selected-book state, and Old/New Testament filters. Search spans all 66 books;
results display names from the selected Bible edition. Selecting a book closes
the sheet immediately. Previous/next book navigation remains at the bottom.

Bible and chapter galleries share compact one/two-column icon controls and one
saved preference. Both controls have 48dp targets and accessible descriptions.
Narrow screens and large text show the effective one-column state and disable
two columns while retaining the saved preference for wider layouts. Full-width
art and existing reading, guide, anchor, and practice actions remain available.
Picker thumbnails use sampled image decoding. The Bible tab consumes its
parent's applied window insets to avoid duplicate top and bottom padding.

Validation: six BookGuideViewModel local tests and all nine targeted isolated
phone tests passed. Device coverage includes cross-testament search, immediate
selection, selected-edition names, empty results, shared layout persistence,
narrow-layout fallback, large English/Telugu text in four themes, image widths,
reader/guide entry points, anchor actions, and chapter-theme jump behavior.
The final regular build passed and was installed in place on the Samsung
SM_F971U1. The installed APK matches the build's SHA-256; app identity and the
November 13 first-install time are unchanged. The user database's SHA-256 is
identical immediately before and after installation. Manually checked the final
Bible header spacing and full-width gallery on the installed regular app.
Restored and verified the original one-column preference and 30-second device
screen timeout. The final manual picker capture remains pending because the
phone was changing screens between actions; the isolated picker tests passed.
