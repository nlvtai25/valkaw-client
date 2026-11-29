# AGENTS.md — Valkaw Client / Valkaw Launcher
- `java`, `javac`, `go` are symlinked into `~/.local/bin`.
- The system already has `webkit2gtk-4.1`, `gtk3`, `pkgconf`, `gcc` → building the launcher must use the `webkit2_41` tag (already in `build.sh`).
- If `frontend/node_modules` is missing `vite` (build reports `ERR_MODULE_NOT_FOUND ... node_modules/dist`): run `npm ci` inside `valkaw-launcher/frontend` and rebuild.
- `valkaw-launcher-win/build.sh` uses `-skipbindings`: the Wails bindings generation step compiles per the host's GOOS (Linux) so it fails with a `main.go` that calls `//go:build windows` functions. The shared bindings already generated from the Linux build are safe to skip; if you change the API in `core`, build Linux first so the bindings can be regenerated.

## Multi-version client structure
- The client is a Fabric mod; source is snapshotted **per Minecraft version**: `1.21.11/`, `26.1.2/`, `26.2/`, `26.3/`, each directory containing `valkaw-client/` (source only, no `build/`, `.gradle/`). The root symlink `valkaw-client -> 1.21.11/valkaw-client` is the main working tree.
- **1.21.x** uses Loom + `remapJar` (Mojang official mappings). **26.x** compiles directly onto the unobfuscated jar — only the `jar` task is needed (no remap). The scripts auto-detect this via the plugin id (`fabric-loom-remap`) in `build.gradle`.
- **26.3** only has the sodium profile; `-Pvalkaw_variant=vulkan` intentionally fails (no VulkanMod / Not Enough Vulkan for 26.3 yet).
- Current client version: `1.0.8`, shared across all snapshots.

## Build (official commands)
```bash
# Everything: all client snapshots + both launchers
./scripts/build-all.sh
# Client only / launcher only
./scripts/build-all.sh --clients
./scripts/build-all.sh --launchers
# One specific snapshot
./scripts/build-version.sh 1.21.11 --profiles all     # sodium + vulkan
./scripts/build-version.sh 26.3                        # default sodium (26.3 has no vulkan)

# Launcher
cd valkaw-launcher && go test ./... && go vet ./... && ./build.sh   # wails build -tags webkit2_41
cd ../valkaw-launcher-win && ./build.sh                             # .exe, cross-compiled from Linux

# Website
cd Website && npm ci && npm run build

# Git (identity must be passed inline)
git -c user.name=nlvtai25 -c user.email=nlvtai25@users.noreply.github.com commit -am "..."
```
- Artifacts land in `version/` using the standard name `valkaw-<profile>-<game-ver>-<client-ver>.jar` (e.g. `valkaw-sodium-1.21.11-1.0.8.jar`). The launcher reads this directory directly (see `core/artifact.go`), so once built it runs immediately — no GitHub release needed.

## Windows launcher notes
- Windows builds need a Go toolchain + `wails` CLI installed on Windows itself (`go install github.com/wailsapp/wails/v2/cmd/wails@v2.17.1`); they are not bundled. `valkaw-launcher-win/build.sh` runs `wails build -platform windows/amd64 -skipbindings`.
- The frontend `node_modules` must be installed on Windows: a copy built on Linux only has POSIX `.bin` shims, so `vite build` fails with "'vite' is not recognized". Fix: `rm -rf node_modules package-lock.json && npm install` inside `valkaw-launcher/frontend`, and approve esbuild's postinstall (`npm install-scripts approve esbuild`) if npm blocks it.
- WebView2 detection (`webview2.go`) matches `Microsoft\*WebView*\Application\<ver>\msedgewebview2.exe`, covering both the standard `EdgeWebView2` layout and non-standard `EdgeWebView` installs that skip the registry client GUID. If a machine has a valid runtime only as `EdgeWebView` (no registration), register the Evergreen client keys (`pv`/`name`/`location`) under `HKLM\SOFTWARE\WOW6432Node\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A4C4E6}` (and HKLM 64-bit + HKCU) pointing at the existing runtime.
- `error: Java 21+ not found` is a *detection* error, not an install failure: the JRE just is not on disk yet. `InstallJava()` fetches Temurin JRE 21 into `~/.valkaw/jre`; after it runs, `config.json` `javaPath` should point at the extracted `bin/java.exe`. Linux usually ships OpenJDK (via `/usr/lib/jvm/*/bin/java`, `JAVA_HOME`, or PATH), so this never triggers there.

## Working rules
- UI/UX should be nice and lightweight; avoid heavy design. The main menu should be modern, user-friendly, compact, and follow UI/UX logic; **write it ourselves** — do not replace it with another mod.
- Only **HUD / Performance / Utility** modules. No cheats/hacks. No default shader (not installed; to use one you must install it yourself).
- Offline client/launcher: ignore Realms-related errors.
- Anything written into the repository that gets pushed to GitHub must be in **English** — code, identifiers, comments, docstrings, commit messages, CHANGELOG entries, README and docs; these are English translations of Vietnamese-origin content. Chat with the user: Vietnamese (keep the user's Vietnamese prompt as-is, don't force translation).
- Keep code tight but don't break tested functionality. Don't change style outside the scope of the request.
- The user does their own testing of modules/options/features. Only self-test when instructed.
- Before uploading: run the `no-ai-slop` plugin on `README.md` and the release changelog; clean up leftover files/directories.
- Publish or delete a launcher build → update `assets/downloads/latest.json`.
- After publishing a new client/launcher → update the website stats (`Website/src/data/content.ts`, `FALLBACK_BUILDS` in `Website/src/lib/launcher.ts`, version strings in Navbar/Features/Download, module counters in STATS/Index/index.html) then commit-push: any push touching `Website/**` auto-deploys GitHub Pages — full flow in `Website/README.md` (section "Keeping the site in sync").
- Explain every step simply, easy for a 2nd-year IT student to understand; ask when a request is unclear.
- **SELF-COMMIT after every fix or addition** (don't wait for instruction): stage the relevant files and commit with a short English message describing the change, passing identity inline: `git -c user.name=nlvtai25 -c user.email=nlvtai25@users.noreply.github.com commit`. Commit each logically separate group of changes (restructure / launcher fix / feature) rather than one giant commit. Don't push on your own — pushing still requires instruction. Before committing a large restructure (removing/adding directories), confirm with the user first.

## Version & release
- Ask **Yes / No / Custom** before bumping. Yes → bump the patch (v1.0.1 → v1.0.2). Custom → use the number the user gives.
- Linux and Windows share the same launcher version number.
- Client and launcher have separate versions; jar/exe filenames reflect their respective versions.
- The client keeps **the same version** across every Minecraft snapshot (currently `1.0.8`); the game version lives in the artifact filename, not the client version.
- **version-beta/ auto-bump rule:** every time a build is copied into `version-beta/`, the client patch version MUST be bumped up by one (format `1.x.x.<n>` where `<n>` increments, e.g. `1.0.7.1` → `1.0.7.2`). Never place identical-version jars in `version-beta/` — each `version-beta/` generation must be a distinct, higher version than the last.

## Done when
- The build runs (if there is a build) and introduces no new warnings.
- The change stays in scope — no touching files outside the request.
- Major feature/fix: update the release notes on GitHub (the repo no longer has `CHANGELOG.md`); if the state changes: update `HANDOFF.md`.
- Remind the user: **fully quit the game** then reopen to see the new jar.

## Lessons paid in advance
- `pkill -f <pattern>` also kills the shell if the pattern appears in the command line → use `pgrep -x` + PID.
- No automated input (XTEST/ydotool); only `spectacle` for screenshots, `wmctrl -lG` to inspect windows.
- Unauthenticated GitHub API is 403 by IP → use `gh api`.
- `go test` with a different `HOME` must also pass `GOMODCACHE` and `GOPATH`.
- 26.x has no `remapJar`; build with `jar`. Grep `fabric-loom-remap` in `build.gradle` to pick the task.
- A running game keeps the old jar; you must fully quit then reopen (check `stat -c '%y'` vs `ps -o lstart=`).
- HUD plate padding: chip/box drawn via `Hud.chip/chipRaw/prefix/value` + self-drawn modules (`PcInfoModule.row`, `PotionHudModule`, `ArmorHudModule`, `KeystrokesModule`). Final decisions: `Hud.BLEED = 0` (plate starts exactly at `module.x`, no bleed), horizontal padding inside the plate = **1px**, screen margin left/right = **3px** (`HudModule` default `x=3`, `rightOffset=3`, `linkTo(LEFT)` → `x=3`). When changing margins, update both the `super(...)` of each HUD module and the saved `valkaw-client.json` (saved config overrides defaults).
