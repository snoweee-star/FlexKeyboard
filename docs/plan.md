# FlexKey — Implementation Plan

## Tech stack
- Kotlin, minSdk 26, Gradle KTS.
- **Keyboard UI**: custom `View` drawn with Canvas (no Compose in the IME, for latency and touch control).
- **Settings and editor UI**: Jetpack Compose + Material 3.
- **Storage and data**: kotlinx.serialization (layout JSON), DataStore (settings).
- **Tests**: JUnit5 for `gesture` and `textops`; manual device checks for the rest.

## Modules / packages
```
app/
  ime/        FlexKeyService (InputMethodService), KeyboardView, TopBar
  model/      Layout, Row, Key, KeyAction (sealed), Profile
  layout/     JSON load/save, validation, built-in fallback
  gesture/    GestureEngine (pure Kotlin state machine)  ← tested
  textops/    TextOps (pairs, indent, case, select)      ← tested
  exec/       ActionExecutor (InputConnection bridge)
  clip/       ClipboardHistory
  settings/   Compose screens + DataStore
  editor/     Compose layout editor
```

**Rule:** `gesture` and `textops` must not import `android.*`. They take plain inputs (touch points, strings) and return commands that `exec` applies.

## Phases
Do one phase at a time. Move on only after its check passes.

| # | Phase | Covers | Check |
|---|---|---|---|
| 0 | Project + empty IME registered | FR-01 | Enable in Settings → Keyboards |
| 1 | Blank gray keyboard, fixed height | — | Appears in Notes |
| 2 | Layout JSON → render 7 rows | FR-02 | Matches spec §2; label edit shows after rebuild |
| 3 | Tap-on-release typing + highlight | FR-03 | Type "hello" |
| 4 | Shift, bksp, enter, space, tab | FR-04, FR-05 | Type "Hello WORLD", delete, new line |
| 5 | Pair keys (basic) + symbols | FR-20 | `()` → `(|)` |
| 6 | Top bar esc/ctrl/alt + action row | FR-06, FR-07 | Ctrl+C in Termux; copy/paste |
| 7 | GestureEngine + unit tests | FR-10..14 logic | `./gradlew test` green: tap→type, >slop→cursor, 3×step→3 moves, multi-pointer |
| 8 | Wire horizontal cursor drag | FR-10, FR-16 | Drag from `h`, no char typed |
| 9 | Vertical + Shift select | FR-11, FR-12 | Lines change; selection appears |
| 10 | Multitouch + bksp repeat | FR-13, FR-14 | Fast typing ok; hold vs drag on bksp |
| 11 | TextOps + tests: wrap, skip, pair delete | FR-21..23 | Tests green + device checks |
| 12 | Auto-indent + smart bksp | FR-24, FR-25 | `if (x) {` + Enter indents; bksp removes a level |
| 13 | Settings screen (slop, step, haptic, height, indent) | FR-41 | Values persist and apply |
| 14 | Operator popups | FR-26 | Hold `-` → `->`; quick drag still moves cursor |
| 15 | Word jump + edge auto-repeat | FR-15 | Visible on long text |
| 16 | Select tools + case convert | FR-30, FR-31 | `user_name` → `userName` |
| 17 | Snippets | FR-32 | Cursor lands at `$|` |
| 18 | Clipboard history | FR-33 | 3 entries; none from password fields |
| 19 | Import/export JSON + fallback | FR-42, NFR-07 | Broken JSON shows an error and does not crash |
| 20 | Key editor + action row reorder | FR-43, FR-44 | Edit `#`; reorder works |
| 21 | App profiles | FR-40 | Termux loads the terminal layout |
| 22 | Top bar switch/hide/compact, themes, presets | FR-45, FR-46 | Each works |
| 23 | Perf + privacy pass | NFR-01..03 | No jank in profiler; no INTERNET permission in manifest |

**Milestones**
- **M1 — usable for typing**: end of phase 6.
- **M2 — cursor done**: end of phase 10.
- **M3 — coding MVP**: end of phase 13.
- **M4 — v1.0**: end of phase 23.

## Risks
| Risk | Mitigation |
|---|---|
| Apps return little or no text from `getTextBeforeCursor` (e.g. Termux) | Per-profile TextOps toggle; fall back to plain input |
| Editor auto-indents too, so lines get double indentation | Per-profile auto-indent off |
| Slop too small makes sloppy taps start cursor mode | Tunable slop; default 0.5 key width; test with real typing |
| 7 rows take too much screen height | Compact mode + height setting |
| Ctrl/meta key events ignored by some apps | Use `performContextMenuAction` where an equivalent exists |

## AI prompt (per phase)
Give the AI `docs/spec.md`, `docs/requirements.md` and `docs/plan.md` once, then for each phase:
```
Do phase N only. Minimal diff, full changed files. End with: how I verify.
```
