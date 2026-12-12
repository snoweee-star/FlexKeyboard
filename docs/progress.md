# FlexKey — Progress Notes (for agents)

Read this first instead of re-exploring the repo. Specs: `docs/spec.md`, `docs/requirements.md`, `docs/plan.md` (phases table). Do one phase at a time.

## Status
| Phase | Covers | State |
|---|---|---|
| 0 | FR-01 empty IME registered | done, verified on device |
| 1+2 | FR-02 layout JSON → 8 rows (top bar + R1–R7) | done, verified on device |
| 3 | FR-03 tap-on-release typing + highlight | done, built/installed; "hello" check reported by user pending |
| 4 | FR-04 shift, FR-05 bksp/enter/space/tab | done, built/installed; user device check pending |
| 5 | FR-20 pair keys `() [] {}` | **next** |

## Code map (`app/src/main/`)
- `java/com/flexkey/keyboard/ime/FlexKeyService.kt` — InputMethodService. `onKeyTap(key)` dispatches by `key.label`. Holds shift state (`ShiftState` OFF/ONCE/LOCKED; double-tap < 300 ms = lock; resets in `onStartInput`).
- `ime/KeyboardView.kt` — Canvas `View`. Fixed row height 40dp, each row fills the width (unit = width / sum of `w`). Single-pointer touch: highlight on down, `onKeyTap` on up only if still on the same key. Draws letters uppercase when shift active; shift key tinted by state.
- `ime/ShiftState.kt` — enum.
- `model/Layout.kt` — `Key(label, w)`, `Layout(name, rows)`. No `action` field yet.
- `layout/LayoutLoader.kt` — parses `assets/layouts/main.json` with `org.json`.
- `assets/layouts/main.json` — the layout; rows match spec §2. Labels double as action ids for now (`space`, `bksp`, `[]`...).

## Decisions / deviations from plan
- JSON via Android `org.json`, not kotlinx.serialization (AGP 9.0.0 built-in Kotlin; avoids plugin version mismatch). Revisit at phase 19 if needed.
- Behavior is keyed off `key.label` strings. Introduce `KeyAction` (spec §5) when phase 5/6 needs it.
- `enter` uses `sendDownUpKeyEvents(KEYCODE_ENTER)`; does not call `performEditorAction` (search/go fields won't trigger action).
- Typing cancels if the finger leaves the key before release (placeholder until GestureEngine, phase 7).
- Not done yet: multitouch (ph 10), bksp hold-repeat (ph 10), compact/height (ph 22), `esc/ctrl/alt/hide/compact/undo/redo/copy/paste` keys are drawn but inert (ph 6).

## Build / test on device
- Env: Windows, PowerShell. **Python is not installed** — don't use it for edits. adb: `C:\Users\Admin\AppData\Local\Android\Sdk\platform-tools\adb.exe` (on PATH).
- Phone: MEIZU Lucky 08, Android 14, serial `431QHFHF228LX`. A WSA emulator entry `127.0.0.1:58526` may also appear in `adb devices`; set `$env:ANDROID_SERIAL="431QHFHF228LX"` or pass `-s`.
- Install: `.\gradlew.bat installDebug -q` (from repo root).
- Select IME: `adb -s 431QHFHF228LX shell ime set com.flexkey.keyboard/.ime.FlexKeyService` (already enabled in settings).
- Logs: `adb -s 431QHFHF228LX logcat *:E`.
- Package: `com.flexkey.keyboard`. minSdk 26, compileSdk/targetSdk 36, AGP 9.0.0.

## Working style
- User prefers: do exactly the named phase, minimal diff, finish with "how to verify". Keep replies short.
- No git commits made yet (repo has no commits; spec/plan files staged as added/deleted oddly — ask before committing).
