# Code Editor

A lightweight, mobile-first code editor for Android, inspired by VS Code.
Kotlin · Jetpack Compose · MVVM with a clean package layout · min SDK 26 (Android 8.0).

> **Status: version 0.2.** Editor, files, settings and **remote execution of C, C++ and Python** are implemented.
> **Notebooks (`.ipynb`) are not in this build yet** — see [Roadmap](#roadmap).

## What works in this build

**Editor** (native Compose editor, no WebView)
- Syntax highlighting for C, C++ and Python (own single-pass tokenizer; unit-tested)
- Line numbers (correct with word wrap), word-wrap toggle, configurable font size and font family
- Automatic indentation (brace/paren aware, Python `:` aware), auto-closing brackets and quotes with skip-over
- Bracket matching highlight
- Find & replace (case toggle, next/previous, replace, replace all, match highlighting)
- Undo / redo (typing is coalesced; memory is bounded)
- Multiple files with editor tabs, unsaved-change markers and a close confirmation
- Completion chips (language keywords + identifiers from the current file)
- Programming keyboard bar above the Android keyboard: `{ } [ ] ( ) ; : = + - * / < > ! & | # _ . , " '`, Tab, outdent and arrow keys
- Hardware keyboard: Tab / Shift+Tab, Ctrl+S, Ctrl+Z, Ctrl+Y
- Status bar: line, column, language, indentation, encoding, line endings

**Files** (Storage Access Framework — no broad storage permission, nothing stuck in a private folder)
- Open a project folder, browse the tree, create / rename / delete files and folders
- Open file, Save, Save As, Export a copy, Import a file into the project
- Recent files and recent project folders
- Default save location setting
- CRLF files keep their line endings; files over 2 MB and binary files are refused with a clear message
- Unsaved edits survive the app being killed (drafts + open-tab session are restored on next launch)

**UI**: dark theme by default (palette from the spec), light and system themes, collapsible and resizable bottom panel (Output / Terminal / Problems), Run button, side-by-side explorer on wide screens (tablets).

## Running code (remote)

Press **Run** on a `.c`, `.cpp` or `.py` file. The code is sent over HTTPS to a [Judge0](https://github.com/judge0/judge0) server,
compiled / interpreted there with a real GCC or CPython, and the real stdout, stderr and exit code come back.

- Default server: the free public instance `https://ce.judge0.com` (shared, rate limited, no uptime guarantee). The compiler and Python versions are
  read from the server (newest GCC and CPython 3 are picked automatically).
- Change the server or add API-key headers in **Settings → Remote execution** (works with a self-hosted Judge0 or RapidAPI); **Test connection** checks it.
- **Your code leaves the device.** Do not run code that contains secrets on a public server.
- Program input: type it in the **stdin** box on the Output tab before pressing Run.
- Compiler errors and warnings appear in **Problems**; tap one to jump to the line. Python tracebacks are shown the same way.
- A run only counts as successful when the program really exited with code 0. Crashes, timeouts, compile errors, rate limits and network failures are reported as failures.
- Limits (set by the server): single source file, roughly 5 s CPU time and 128 MB by default, no internet access for the program, no interactive `input()` (use stdin).
- A remote run cannot be aborted: **Stop** stops waiting, the server finishes the job by itself.

## Build

### Option A — GitHub Actions (nothing to install)
1. Create a new GitHub repository and upload the contents of this folder (keep the folder structure, including the hidden `.github` folder).
2. Open the **Actions** tab → **Build debug APK** → wait for the run to finish (it also runs the unit tests).
3. Open the finished run and download the **code-editor-debug-apk** artifact. Unzip it and install `app-debug.apk` on your phone (allow installs from your browser/file manager when Android asks).

You can also start the workflow manually: Actions → *Build debug APK* → *Run workflow*.

### Option B — Android Studio
Open this folder in Android Studio (Koala or newer, JDK 17), let Gradle sync, press Run.

### Option C — command line
```
./gradlew testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```
Requires JDK 17 and the Android SDK (platform 34).

## Architecture

Single Gradle module (`:app`) organised by package so the dependency direction is explicit and can be split into modules later without rewriting:

```
com.codeeditor
├─ app/            MainActivity, CodeEditorApp, MainViewModel (state + use-cases), dialogs, EditorSection
├─ core/
│  ├─ model/       Language
│  └─ designsystem/ colors (dark/light), fonts, theme
├─ editor/         tokenizer, highlighting, undo history, auto-edit, find, completion, CodeEditor UI
├─ explorer/       SAF repository + contracts, explorer / recent screens, persisted state
├─ execution/      ExecutionAdapter contract, events, registry; remote/ = Judge0 client, adapter, output parser
├─ terminal/       Output state + bottom panel
└─ settings/       DataStore repository + settings screen
```

The files in `editor/` that contain logic (`SyntaxTokenizer`, `AutoEdit`, `EditOps`, `UndoHistory`, `FindEngine`, `CompletionProvider`, `BracketMatcher`) have no Android dependencies and are covered by `app/src/test/.../EditorLogicTest.kt`.

### Execution contract (final shape)
```kotlin
interface ExecutionAdapter {
    fun supports(language: Language): Boolean
    suspend fun availability(): Availability            // Ready | Missing(reason)
    fun run(request: RunRequest): Flow<ExecutionEvent>  // Started, Stdout, Stderr, Problem, Exited(code), Failed
    suspend fun stop(sessionId: String)
}
```
A run is reported as successful **only** after an `Exited(0)` event. A backend that ends without one is shown as failed.

## Known limitations (honest list)

- **Execution needs internet** and a Judge0 server; the public one can be slow, rate limited or down.
- **Single-file programs only** (no multi-file projects, no custom libraries).
- **No Notebooks screen yet.** `.ipynb` files open as raw JSON text.
- **No code folding.** The editor is a native Compose text field; folding was marked "where practical" and is not practical on that foundation.
- **Large files:** files over 2 MB are refused; syntax highlighting switches off above 150,000 characters to keep typing responsive.
- Bracket matching is a simple scan and does not skip brackets inside strings/comments.
- This project was written without access to an Android SDK, so the first CI run is the first full compile. The pure-logic layer (tokenizer, auto-edit, undo, find, completion) was compiled and its tests were run with the Kotlin compiler before packaging. If the first build reports an error, please send the log.

## Roadmap

| Phase | Scope |
|---|---|
| 1 | UI, explorer, editor, highlighting, file I/O, settings |
| 2 (this build) | Remote execution of C, C++, Python via Judge0 (stdin, diagnostics, honest status) |
| 3 | Notebook UI (cells, Markdown, outputs) with a persistent Python kernel |
| 4 | Polish, performance, screen-size testing |

## Licenses
See `THIRD_PARTY.md`. Add your own `LICENSE` file for the project itself.
