# AGENTS.md — FlexKey

Read `docs/progress.md` first (status, code map, build/test). Specs: `docs/spec.md`, `docs/requirements.md`, `docs/plan.md`.
Do one phase at a time, minimal diff, finish with "how to verify".

## 🔒 Sealed features — do not remove or change behavior

These work and match the spec. When you refactor (e.g. introduce `KeyAction`, settings, profiles),
**every contract below must still hold afterwards**. You may move code or make values configurable,
but keep the defaults and behavior. If a task seems to require breaking one, stop and ask the user.

Before finishing any phase, re-check this list against your diff.

### S1. IME + layout (FR-01, FR-02)
- `FlexKeyService` is the registered IME (`com.flexkey.keyboard/.ime.FlexKeyService`).
- Layout comes from `assets/layouts/main.json` via `LayoutLoader` (built-in; used whenever no valid imported layout exists, and as the fallback — never remove that fallback, NFR-07); top bar + R1–R7 as in spec §2.
- Each row fills the width minus a 10dp side margin on each side (unit = (width − 2×margin) / sum of `w`; `SIDE_PADDING_DP`, user-requested); touches in the margin hit no key. Row height 40dp.

### S2. Typing (FR-03, FR-04, FR-05)
- **Typing happens on finger UP, never on DOWN.** Pressed key is highlighted.
- A tap still types if the finger slid off the key but stayed within slop.
- Shift: tap = one-shot, double-tap (< 300 ms) = lock, tap again = off. Letters drawn uppercase when shift is on. Modifiers reset in `onStartInput`.
- `bksp` = KEYCODE_DEL, `enter` = KEYCODE_ENTER, `space` / `tab` commit text.

### S3. Pairs (FR-20)
- `()` `[]` `{}` commit open + close and leave the cursor between them (`typePair`, batch edit).

### S4. Modifiers + action keys (FR-06, FR-07)
- Ctrl/Alt: same one-shot/lock rules as shift (`mods` map). Ctrl/Alt + char → real `KeyEvent` with meta state (Termux Ctrl+C must work). Don't replace with `commitText`.
- `undo` = Ctrl+Z, `redo` = Ctrl+Shift+Z, `copy`/`paste` = `performContextMenuAction`, `hide` = `requestHideSelf`, `esc` = KEYCODE_ESCAPE.
- One-shot modifiers clear after the next non-modifier key; locked ones stay.

### S5. GestureEngine (`gesture/GestureEngine.kt`)
- **Pure Kotlin — must not import `android.*`.** Generic over key type; emits `GestureEvent`s; the view applies them.
- Per-pointer state: `PENDING → TYPE` (up) or `CURSOR` (moved > slop). Each pointer is independent (multitouch).
- Slop = 0.5 × pressed key width. Step = 18dp horizontal, 2 × step vertical.

### S6. Cursor drag — the most important feature (FR-10, FR-11, FR-12, FR-15 part, FR-16)
Do not simplify these away:
- Drag past slop → cursor mode: the key is cancelled (nothing typed), keys dimmed, overlay "◀ cursor ▶" / "◀ select ▶", haptic VIRTUAL_KEY on start.
- Horizontal steps → DPAD L/R, vertical steps → DPAD U/D. Haptic CLOCK_TICK per step that actually moved.
- **Fractional accumulation** (`accX`/`accY`): no sub-step movement is lost.
- **Drift absorption**: horizontal motion absorbs vertical (×0.25 per step), vertical absorbs horizontal (×0.5), so slanted horizontal drags don't change line.
- **Speed acceleration** 1× → 4× (ramp 0.3 → 1.5 dp/ms, smoothed). Slow drags stay 1 char/step.
- **Edge auto-repeat**: finger in the 22dp left/right edge zone keeps moving the cursor (every 45 ms), only toward the side the finger moved to. Driven by `engine.edgeTick()` from the view's `edgeRepeat` runnable.
- **Focus-escape guard** (`atTextEdge` in service): never send an arrow when there is no text in that direction; otherwise Android moves focus out of the editor. Skipped for editors without `getExtractedText` (Termux). `onCursorMove` returns whether anything was sent.
- Selection: shift active (once/locked) **or held by another finger** → arrows sent with SHIFT meta. One-shot shift clears on `CursorEnd`. A shift held as a chord does not toggle on release.

### S7. Backspace repeat (FR-14)
- Hold bksp still → repeat after 400 ms, every 50 ms. Release after repeating does **not** delete one extra.
- Hold bksp + drag past slop → repeat stops, cursor mode instead — **except a mostly-leftward drag, which is swipe-delete (user-approved change, pending device check):** each ~28dp adds a word, ≥220dp = whole line, the text is highlighted live when the editor gives absolute offsets (`getExtractedText`), release deletes, swiping back to the start cancels, ignored if a selection already exists. Right/up/down drags from bksp are still cursor mode. Words/line lengths come from `TextOps.wordsBackLength` / `lineBackLength`.
- In the **terminal profile** (Termux exposes no text) the swipe sends Ctrl+W per word / Ctrl+U for the line on release instead of measuring text.
- Mechanism: `suppressTap` in `KeyboardView` turns the pointer's up into `engine.cancel`. Shares this with the shift chord (S6).

### S8. TextOps — pairs, indent (FR-21, FR-23, FR-24, FR-25; FR-22 wired, untestable until a `)` key exists)
- `textops/TextOps.kt` is a pure Kotlin `object` (no `android.*`); it returns `Edit`s, the service applies them.
- Wrap: selection + `()` `[]` `{}` → `[abc]`. Without a selection `typePair` is unchanged (S3).
- `bksp`: empty pair `(|)` deletes both; then smart bksp inside leading whitespace removes one indent level (to the previous multiple of the unit, tab = 1); otherwise plain KEYCODE_DEL. Both skipped when ctrl/alt is active.
- `enter`: auto-indent only in multi-line fields (`TYPE_TEXT_FLAG_MULTI_LINE`) with no ctrl/alt: copy leading whitespace, +1 level after a line ending in `{ ( [ :`, and `{|}` splits to 3 lines. Otherwise (Termux, single-line fields, no text returned) a plain ENTER key. Indent unit default = 2 spaces (`TextOps.DEFAULT_INDENT`).
- Skip-close: typing a close char when the next char is the same moves right instead of inserting (in `typeText`).
- **App profiles (phase 21):** these rules are gated by `TextRules` from `Profiles.rulesFor`. The **default profile keeps all of them on** (user decision, differs from spec §9) — don't switch rules off for default apps. Terminal (Termux) turns them all off and adds a terminal row; code editors keep them on (auto-indent off only for self-indenting editors like Acode).

### Settings (FR-41, phase 13 — pending device check, then seal)
- `FlexSettings` **defaults must stay the sealed values** above (slop 0.5, step 18dp, height 100%, side margin 10dp, 2-space indent, dark theme, haptics on). New tunables get a default equal to today's hardcoded value.

## Testing on the phone with adb (lessons learned)
- Before injecting taps/typing, check the foreground app: `adb shell dumpsys activity activities | grep topResumedActivity`. A wrong foreground app receives the input (this once typed junk into another app and moved settings sliders).
- `am force-stop com.flexkey.keyboard` makes Android switch to another keyboard: run `adb shell ime set com.flexkey.keyboard/.ime.FlexKeyService` again afterwards.
- Git Bash rewrites `/data/...` paths: set `MSYS_NO_PATHCONV=1` and use Windows-style local paths (`C:/...`) for `adb push`. Save screenshots from bash (`adb exec-out screencap -p > file`), not PowerShell.
- `run-as com.flexkey.keyboard` only works on the debuggable build (`installDebug`); reinstall `installRelease` afterwards.
- The settings page scrolls and grows as sections are added: take a screenshot to find the "Try it" field instead of reusing old coordinates.

## Rules
- `gesture/` and (future) `textops/` must not import `android.*`.
- Env: Windows + PowerShell; Python is not installed. Build/install: `.\gradlew.bat installDebug -q` (debuggable, laggy: only for debugging) or `.\gradlew.bat installRelease -q` (smooth, use for real typing/perf checks). Device serial in `docs/progress.md`.
- No git commits unless the user asks.
- When you finish a phase: update `docs/progress.md`. When the user confirms a feature works on device, add it here as a sealed item.
