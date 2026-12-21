<div align="center">

<img src="docs/banner.svg" alt="Code Editor — a lightweight, mobile-first code editor for Android" width="100%">

<br>

[![Build](https://img.shields.io/github/actions/workflow/status/Mohammadi-Matin/CodeEditor/build.yml?branch=main&style=for-the-badge&logo=githubactions&logoColor=white&label=build&color=2ea043)](https://github.com/Mohammadi-Matin/CodeEditor/actions/workflows/build.yml)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#build)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Download APK](https://img.shields.io/badge/Download-APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Mohammadi-Matin/CodeEditor/releases/latest)
[![Version](https://img.shields.io/badge/version-0.2.0-4C8DFF?style=for-the-badge)](#roadmap)

**A native, VS Code–inspired code editor for your phone.**
Write, save and run C, C++ and Python — no WebView, no broad storage permission.

[Features](#-features) · [Run code](#-running-code) · [Build](#-build) · [Architecture](#-architecture) · [Roadmap](#-roadmap)

</div>

---

<!--
  📸 Add real screenshots here (take them on your phone, ~1080 px wide):

  <p align="center">
    <img src="docs/screenshots/editor.png"   width="24%" alt="Editor">
    <img src="docs/screenshots/output.png"   width="24%" alt="Run output">
    <img src="docs/screenshots/explorer.png" width="24%" alt="File explorer">
    <img src="docs/screenshots/light.png"    width="24%" alt="Light theme">
  </p>
-->

## ✨ Features

<table>
<tr>
<td width="50%" valign="top">

### ⌨️ Editor
*Native Compose — no WebView*

- Syntax highlighting for **C, C++, Python** (own single-pass tokenizer, unit-tested)
- Line numbers (correct with word wrap) · configurable font & size
- Smart indentation · auto-closing brackets & quotes
- Bracket matching · **find & replace**
- Undo / redo with coalesced typing
- Multiple files with tabs & unsaved markers
- Completion chips (keywords + identifiers in the file)
- **Programming keyboard bar** — `{ } [ ] ( ) ; : = + - * /` Tab, outdent, arrows
- Hardware keyboard: `Ctrl+S` `Ctrl+Z` `Ctrl+Y` `Tab` / `Shift+Tab`
- Status bar: line, column, language, indentation, encoding, line endings

</td>
<td width="50%" valign="top">

### 📁 Files
*Storage Access Framework — nothing stuck in a private folder*

- Open a project folder, browse the tree
- Create / rename / delete files and folders
- Open · Save · Save As · Export a copy · Import
- Recent files and recent projects
- CRLF files keep their line endings
- Big (> 2 MB) and binary files are refused with a clear message
- **Unsaved edits survive the app being killed** (drafts + open tabs restored)

### 🎨 UI
- Dark theme by default · light & system themes
- Collapsible, resizable bottom panel: **Output / Terminal / Problems**
- Run button
- Side-by-side explorer on tablets

</td>
</tr>
</table>

## ▶️ Running code

Press **Run** on a `.c`, `.cpp` or `.py` file. The code is sent over HTTPS to a [Judge0](https://github.com/judge0/judge0) server, compiled / interpreted with a real GCC or CPython, and the real **stdout, stderr and exit code** come back.

```mermaid
flowchart LR
    A["📱 Code Editor<br/>Run"] -- "source + stdin (HTTPS)" --> B["☁️ Judge0 server<br/>GCC / CPython"]
    B -- "stdout · stderr · exit code" --> A
    A --> C["Output panel"]
    A --> D["Problems panel<br/>tap to jump to line"]
```

- **Default server:** the free public instance `https://ce.judge0.com` (shared, rate limited, no uptime guarantee). Compiler and Python versions are read from the server — the newest GCC and CPython 3 are picked automatically.
- **Your own server:** change it (or add API-key headers) in **Settings → Remote execution**. Works with a self-hosted Judge0 or RapidAPI. **Test connection** checks it.
- **Input:** type it in the **stdin** box on the Output tab before pressing Run.
- **Diagnostics:** compiler errors / warnings and Python tracebacks appear in **Problems** — tap one to jump to the line.
- **Honest status:** a run is a success only if the program really exited with code `0`. Crashes, timeouts, compile errors, rate limits and network failures are reported as failures.

> [!WARNING]
> **Your code leaves the device.** Don't run code that contains secrets on a public server.

<details>
<summary><b>Limits</b> (set by the server)</summary>

- Single source file
- ≈ 5 s CPU time and 128 MB by default
- No internet access for the program
- No interactive `input()` — use stdin
- A remote run can't be aborted: **Stop** stops waiting, the server finishes the job by itself

</details>

## 🛠 Build

<details open>
<summary><b>Option A — GitHub Actions</b> (nothing to install)</summary>

1. Open the **Actions** tab → **Build debug APK** → wait for the run to finish (it also runs the unit tests).
2. Download the **code-editor-debug-apk** artifact, unzip it and install `app-debug.apk` on your phone.

You can also start it manually: *Actions → Build debug APK → Run workflow*.

</details>

<details>
<summary><b>Option B — Android Studio</b></summary>

Open the folder in Android Studio (Koala or newer, JDK 17), let Gradle sync, press **Run**.

</details>

<details>
<summary><b>Option C — Command line</b></summary>

```bash
./gradlew testDebugUnitTest assembleDebug
# APK → app/build/outputs/apk/debug/app-debug.apk
```

Requires JDK 17 and the Android SDK (platform 34).

</details>

## 🏗 Architecture

Single Gradle module (`:app`), organised by package so the dependency direction is explicit and the code can be split into modules later without a rewrite.

```
com.codeeditor
├─ app/             MainActivity, CodeEditorApp, MainViewModel, dialogs, EditorSection
├─ core/
│  ├─ model/        Language
│  └─ designsystem/ colors (dark/light), fonts, theme
├─ editor/          tokenizer, highlighting, undo history, auto-edit, find, completion, CodeEditor UI
├─ explorer/        SAF repository + contracts, explorer / recent screens, persisted state
├─ execution/       ExecutionAdapter contract, events, registry
│  └─ remote/       Judge0 client, adapter, output parser
├─ terminal/        output state + bottom panel
└─ settings/        DataStore repository + settings screen
```

The logic-heavy files in `editor/` (`SyntaxTokenizer`, `AutoEdit`, `EditOps`, `UndoHistory`, `FindEngine`, `CompletionProvider`, `BracketMatcher`) have **no Android dependencies** and are covered by `EditorLogicTest.kt`.

<details>
<summary><b>Execution contract</b></summary>

```kotlin
interface ExecutionAdapter {
    fun supports(language: Language): Boolean
    suspend fun availability(): Availability            // Ready | Missing(reason)
    fun run(request: RunRequest): Flow<ExecutionEvent>  // Started, Stdout, Stderr, Problem, Exited(code), Failed
    suspend fun stop(sessionId: String)
}
```

A run is reported as successful **only** after an `Exited(0)` event. A backend that ends without one is shown as failed.

</details>

## ⚠️ Known limitations

- Execution needs internet and a Judge0 server; the public one can be slow, rate limited or down.
- Single-file programs only (no multi-file projects, no custom libraries).
- No Notebooks screen yet — `.ipynb` files open as raw JSON text.
- No code folding (not practical on a native Compose text field).
- Files over 2 MB are refused; highlighting switches off above 150,000 characters to keep typing responsive.
- Bracket matching is a simple scan and doesn't skip brackets inside strings/comments.

## 🗺 Roadmap

- [x] **Phase 1** — UI, explorer, editor, highlighting, file I/O, settings
- [x] **Phase 2** — Remote execution of C, C++, Python via Judge0 (stdin, diagnostics, honest status) ← *you are here (v0.2)*
- [ ] **Phase 3** — Notebook UI (cells, Markdown, outputs) with a persistent Python kernel
- [ ] **Phase 4** — Polish, performance, screen-size testing

## 📄 License

Third-party components are listed in [`THIRD_PARTY.md`](THIRD_PARTY.md) (JetBrains Mono — OFL 1.1, Jetpack / Compose / Coroutines — Apache 2.0).

<!-- TODO: add a LICENSE file for the project itself and a license badge above. -->

<div align="center">
<sub>Built with Kotlin & Jetpack Compose · Contributions and issues welcome</sub>
</div>
