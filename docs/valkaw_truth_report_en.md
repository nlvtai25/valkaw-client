# Valkaw Client & Launcher — Technical Report

> Language: English · Vietnamese version: `docs/valkaw_truth_report_vi.md`
>
> This report describes the real structure, build logic, and reproducible
> clone/rebuild steps of the `Documents/MinecraftClient` repository
> (remote `nlvtai25/valkaw-client`). It is based on the source tree as of
> the latest commit (`7df523a`).

---

## 1. What this repo is

Valkaw is a **Fabric-based Minecraft quality-of-life client** plus a
**Go + Wails desktop launcher** for Linux and Windows.

- Client = HUD / performance / utility modules only. No cheats.
- Launcher = installs profiles, downloads the matching client jar,
  sets up a Java JRE if needed, and starts the game. Offline-friendly.
- Targets **4 Minecraft versions**: `1.21.11`, `26.1.2`, `26.2`, `26.3`.
- Targets **2 renderer profiles**:
  | Profile | Renderer | Available versions |
  | --- | --- | --- |
  | Sodium | OpenGL | 1.21.11, 26.1.2, 26.2, 26.3 |
  | VulkanMod | Vulkan | 1.21.11, 26.1.2, 26.2 |

**License:** Apache 2.0 · **Copyright:** © 2026 Confiac1563.

---

## 2. Repository layout

```
MinecraftClient/
├── AGENTS.md                 # Maintainer working rules (authoritative)
├── HANDOFF.md                # Change log / handoff notes
├── README.md                 # Public readme
├── CODE_OF_CONDUCT.md
├── LICENSE                   # Apache 2.0
├── .gitignore
├── .github/                  # GitHub config / workflows
├── valkaw-client/            # SYMLINK → 1.21.11/valkaw-client (default tree)
│
├── 1.21.11/
│   ├── README.md
│   └── valkaw-client/        # Fabric mod source for 1.21.11 (Loom + remapJar)
├── 26.1.2/
│   ├── README.md
│   └── valkaw-client/        # Source for 26.1.2 (direct-compile, no remap)
├── 26.2/
│   ├── README.md
│   ├── PORTING_26.2.md
│   └── valkaw-client/        # Source for 26.2 (HUD split, render-state model)
├── 26.3/
│   ├── README.md
│   └── valkaw-client/        # Source for 26.3 (sodium-only, SDL3 window layer)
│
├── valkaw-launcher/          # Linux launcher (Go + Wails)
├── valkaw-launcher-win/      # Windows launcher shell (cross-compiled from Linux)
├── scripts/
│   ├── build-all.sh          # Entry point for everything
│   ├── build-version.sh      # Build one snapshot / profile
│   ├── release.sh            # Publish a new version
│   └── run-client.py         # Dev helper to run the client
├── version/                  # Built client jars: valkaw-<profile>-<mc-ver>-<client-ver>.jar
├── version-beta/             # Beta jars (auto-bumped patch)
├── assets/
│   └── downloads/            # Pre-built launcher binaries + latest.json
├── Website/                  # Vue + Vite site, deployed to GitHub Pages
└── docs/                     # In-tree docs (MODRINTH_MODE.md, PLAN.md, ...)
```

### Snapshot naming convention
- Each top-level folder named after a Minecraft version holds a full
  `valkaw-client/` source tree for that version.
- The root `valkaw-client` is a symlink into `1.21.11/valkaw-client` so
  IDEs and scripts have a single stable working path.

---

## 3. Client: per-version differences

All four snapshots share the same package layout
(`com.valkaw.client.{gui,hud,module,mixin,...}`) but differ in API
adaptation. Source of truth for each version: `AGENTS.md` and the
`<ver>/README.md` files.

| Version | Compile style | Renderer profiles | Notable API facts |
| --- | --- | --- | --- |
| 1.21.11 | Loom + `remapJar` (Mojang mappings) | sodium, vulkan | Baseline. Fabric API 0.141.6, Java 21. |
| 26.1.2 | Direct jar compile (no remap) | sodium, vulkan | Still a single `Gui` class. `mc.screen` / `mc.setScreen`. Block-outline `thickness` is inert. 25 mixins verified with `javap`. |
| 26.2 | Direct jar compile | sodium, vulkan | HUD split (`mc.gui.hud`), render-state model, `GuiGraphicsExtractor`, `KeyMapping` accessor. VulkanMod dev build lives in `libs/`. |
| 26.3 | Direct jar compile | **sodium only** | GLFW → SDL3 window layer (SDL scancodes). `ItemInHandRenderer` → `FirstPersonHandsAndItemsRenderer`. Old configs from 1.21.11/26.2 will have wrong keybinds. |

**Nested mods (bundled into the client jar):**
- Sodium profile: ~22 nested jars at runtime (`Loading 129 mods` on 1.21.11).
- Vulkan profile: ~14 nested jars (`Loading 111 mods`).
- Source jars live in `<ver>/valkaw-client/libs/` and are committed.
- Reason (from `AGENTS.md`): Loom `include files(...)` fails with
  *"Attempted to nest artifact … not a module component"* and Modrinth
  metadata for `entityculling` is wrong, so `build.gradle` has a `doLast`
  step that rewrites the zip and appends each jar to `META-INF/jars/`.

---

## 4. Launcher architecture

Shared logic lives in `valkaw-launcher/core/` (Go package `core`).
`valkaw-launcher/main.go` and `valkaw-launcher-win/main.go` are thin Wails
shells that call `core.NewApp(version)`.

| File | Role (approx. LOC) |
| --- | --- |
| `core/app.go` | Wails-bound App methods (~640) |
| `core/install.go` | Install pipeline, JVM flags, `CheckRequirements`, `InstallJava` (~1800) |
| `core/instances.go` | Profile / instance management (~720) |
| `core/instances_launch.go` | Launch flow, per-version Java resolution (~800) |
| `core/artifact.go` | Jar discovery in `version/` (~220) |
| `core/bundled.go` | Vetting of offline / bundled jars (~400) |
| `core/modrinth.go` | Modrinth search/versions, conflict scan (~455) |
| `core/gpu.go` | GL driver check (~205) |
| `core/vulkan.go` / `vulkan_windows.go` / `vulkan_other.go` | Vulkan 1.3 gate |
| `core/offline.go` | `InstallOffline` (vet user-supplied jar, then install) |
| `core/crash.go` | Crash log collection |
| `core/icon.go` | `AppIcon()` bytes for the window icon |

**Frontend:** single Vue/Vite app in `valkaw-launcher/frontend/`.
The Windows shell re-uses the same frontend; `valkaw-launcher-win/build.sh`
copies `frontend/dist` before running `wails build -platform windows/amd64`.

**Platform-specific:**
- `valkaw-launcher-win/webview2.go` bundles `MicrosoftEdgeWebView2Setup.exe`
  and installs WebView2 silently if missing (per-user).
- Windows uses `javaw.exe` (GUI subsystem) instead of `java.exe`.
- GPU preference is written to `HKCU\Software\Microsoft\DirectX\UserGpuPreferences`
  via `reg.exe` (no extra dependency).

**User data layout (both OSes):**
```
~/.valkaw/
├── launcher/config.json       # Launcher settings
├── launcher/clients/<mc>/<profile>-<client-ver>.jar   # Cached client jars
├── jre/<jdk-version>/         # Temurin JRE downloaded by launcher
└── minecraft/                 # Default gameDir (assets, libraries, versions, gl/, vk/)
```

**Update flow:**
- `CheckUpdate` uses the GitHub API (low frequency, so 403 is acceptable).
- New launcher binaries come from `assets/downloads/` tracked in-repo
  by `latest.json`.
- Windows uses `update.bat` (`ping` wait → `move /y` → `start`) because
  Windows locks the running exe.

**JVM flags (G1GC tuned, from `install.go`):**
```
-Xms<mem>M -Xmx<mem>M
-XX:+UnlockExperimentalVMOptions   # required, or the JVM aborts
-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=50
-XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40
-XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5
-XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15
-XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5
-XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1
```

---

## 5. Build & release scripts

| Script | Purpose |
| --- | --- |
| `scripts/build-all.sh` | Build every client snapshot + both launchers. Flags: `--clients`, `--launchers`. |
| `scripts/build-version.sh <ver> [--profiles all]` | Build one snapshot. Auto-detects `remapJar` vs `jar` via the `fabric-loom-remap` plugin id. |
| `scripts/release.sh` | Publish a new version (accepts 4-part versions like `1.0.9.1`). |
| `scripts/run-client.py` | Dev helper for launching a built client. |

Output naming: `version/valkaw-<profile>-<mc-ver>-<client-ver>.jar`,
e.g. `valkaw-sodium-1.21.11-1.0.8.jar`. The launcher reads `version/`
directly (see `core/artifact.go`), so a local build is playable immediately
without going through GitHub Releases.

`version-beta/` uses a 4-part client version (`1.x.x.<n>`) and each new
beta **must** bump `<n>`.

---

## 6. Rebuild from a fresh clone

### 6.1 Prerequisites
- **Java 21** (Temurin or equivalent) for the client.
- **Go 1.20+** and `wails` v2.17.1 for the launchers.
  `go install github.com/wailsapp/wails/v2/cmd/wails@v2.17.1`.
- **Node.js + npm** for the launcher frontend and the Website.
- **Linux build deps:** `webkit2gtk-4.1`, `gtk3`, `pkgconf`, `gcc`.
  The launcher build must use the `webkit2_41` Wails tag (already set in `build.sh`).

### 6.2 Clone
```bash
git clone https://github.com/nlvtai25/valkaw-client.git MinecraftClient
cd MinecraftClient
```

### 6.3 Build everything
```bash
./scripts/build-all.sh            # all client snapshots + both launchers
# or
./scripts/build-all.sh --clients  # client jars only
./scripts/build-all.sh --launchers
```

### 6.4 Build one snapshot
```bash
./scripts/build-version.sh 1.21.11 --profiles all   # sodium + vulkan
./scripts/build-version.sh 26.3                     # sodium only (no vulkan for 26.3)
```
Artifacts land in `version/` with the standard name. The launcher can use
them immediately.

### 6.5 Build the Linux launcher
```bash
cd valkaw-launcher
go test ./... && go vet ./...
./build.sh                         # wails build -tags webkit2_41
```

### 6.6 Cross-build the Windows launcher (from Linux)
```bash
cd valkaw-launcher-win
./build.sh                         # runs wails build -platform windows/amd64 -skipbindings
```
Notes from `AGENTS.md`:
- `-skipbindings` is required because the Wails binding generator runs with
  the host's `GOOS` (Linux) and would fail on the `//go:build windows`
  functions in `main.go`. The shared bindings generated during the Linux
  build are safe to reuse.
- `valkaw-launcher-win/go.mod` uses
  `replace valkaw-launcher => ../valkaw-launcher`.
- On a *real* Windows machine: run `npm ci` inside `valkaw-launcher/frontend`
  (a POSIX `node_modules` copy will fail `vite build`), then
  `wails build -platform windows/amd64`.

### 6.7 Build the Website
```bash
cd Website
npm ci
npm run build
```
Any push touching `Website/**` auto-deploys GitHub Pages (see
`Website/README.md`).

---

## 7. Test & verify

- Launcher unit tests: `cd valkaw-launcher && go test ./...`.
  With a custom `HOME`, also pass `GOMODCACHE` and `GOPATH` so the module
  cache is reused.
- Static checks: `go vet ./...`.
- Client: no automated tests; verify manually in-game.
  Remember: a running game keeps the old jar — **fully quit and reopen** to
  see the new build (`stat -c '%y' <jar>` vs `ps -o lstart= -p <java-pid>`).
- Verify a compiled class really contains a change:
  `unzip -p <jar> com/valkaw/client/gui/X.class > /tmp/x.class && javap -p -c /tmp/x.class`.

---

## 8. Known risks & gaps

| # | Risk / gap | Impact | Where to look |
| --- | --- | --- | --- |
| 1 | `26.1.2` and `26.3` have **never been launched** on a real machine; only compiled + (26.1.2) mixin-verified. | Possible runtime UI / mixin failures. | `26.1.2/`, `26.3/`, `HANDOFF.md` §"Việc còn lại". |
| 2 | **Windows launcher never run on real Windows.** Verified only via cross-compile, `GOOS=windows go vet`, PE subsystem, and UI strings in the exe. WebView2 auto-install, Vulkan check, registry GPU pref, updater still need a real test. | Production bugs on Windows. | `valkaw-launcher-win/`, `HANDOFF.md`. |
| 3 | The GUI "Install" button flow has **not been click-tested** (Wayland native, no automation). `ensureClientJar` + `installMods` are covered by Go tests. | Untested happy path from the UI. | `core/install.go`, `core/install_test.go`. |
| 4 | Legacy `Launch()` used Java 21 for 26.x, causing "wrong JRE version" errors. Fixed by `resolveJavaForVersion` (26.x → Java 25, 1.21.x → 21) but regression risk remains. | Launch failures if a required JRE is missing. | `core/instances_launch.go`, `core/install.go`. |
| 5 | `26.3` config from 1.21.11/26.2 (`valkaw-client.json`) points at wrong keys (SDL scancodes differ). | Wrong keybinds after upgrade. | `26.3/valkaw-client/src/.../keybinds`. |
| 6 | `ixeris` is blocked on 26.3 because its mixin reads a freed key buffer on close (IndexOutOfBoundsException). | Mod cannot be installed on 26.3. | `core/modrinth.go`, `versionIncompatibleMods`. |
| 7 | `-XX:+UnlockExperimentalVMOptions` is mandatory. Removing it makes the JVM abort with `VM option 'G1NewSizePercent' is experimental`. | Launch aborts if flags are edited. | `core/install.go`. |
| 8 | Unauthenticated GitHub API is rate-limited (60 req/h/IP); that's why the redirect-based latest-release lookup is used for jar downloads. | 403 under heavy IP sharing. | `core/artifact.go`, `AGENTS.md`. |
| 9 | Aggressive G1GC tuning may cause OOM on low-RAM machines. | Crashes on small systems. | `core/install.go`. |
| 10 | Contributors show only `nlvtai25` on GitHub; `OpenCode` co-author commits do not render. | Cosmetic. | Not fixable in code. |

---

## 9. Release checklist

1. Bump the client patch version (or the 4-part beta version) in every
   snapshot's `gradle.properties`.
2. Run `./scripts/build-all.sh` and confirm all snapshots build without new
   warnings.
3. `cd valkaw-launcher && go test ./... && go vet ./... && ./build.sh`.
4. `cd ../valkaw-launcher-win && ./build.sh`.
5. Update `assets/downloads/latest.json` if launcher binaries change.
6. Update Website stats
   (`Website/src/data/content.ts`, `Website/src/lib/launcher.ts`
   `FALLBACK_BUILDS`, Navbar/Features/Download version strings,
   STATS module counters) and commit-push.
7. Publish the release on GitHub. Update release notes (there is no
   `CHANGELOG.md` anymore) and, if state changed, `HANDOFF.md`.
8. Remind users to fully quit and reopen the game to pick up the new jar.

---

## 10. Glossary

| Term | Meaning |
| --- | --- |
| Snapshot | A per-Minecraft-version copy of the client source tree. |
| Profile | Renderer bundle: `sodium` (OpenGL) or `vulkan` (VulkanMod). |
| Nested jar | A mod jar embedded inside the client jar's `META-INF/jars/`. |
| Remap | Loom step that translates Mojang-official names for 1.21.x. 26.x skips this. |
| Instance | A per-profile game directory under `~/.valkaw/minecraft/{gl,vk}/`. |
| WebView2 | Microsoft's Edge-based web runtime used by the Windows launcher UI. |