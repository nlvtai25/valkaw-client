# Valkaw Client & Launcher — Technical Report

> English · Tiếng Việt: `docs/valkaw_truth_report_vi.md` · Versions: Client `1.0.9.2`, Launcher `v1.0.10`

Valkaw is a Fabric-based Minecraft QoL client (HUD / performance / utility
modules only) plus a Go + Wails desktop launcher for Linux and Windows.

**License:** Apache 2.0 · **Copyright:** © 2026 Confiac1563

## Repository layout

```
MinecraftClient/
├── <version>/valkaw-client/   # Client source per Minecraft version
│   ├── 1.21.11/               # Loom + remapJar (Mojang mappings), sodium + vulkan
│   ├── 26.1.2/                # Direct jar compile, sodium + vulkan
│   ├── 26.2/                  # Direct jar compile, sodium + vulkan (HUD split)
│   └── 26.3/                  # Direct jar compile, sodium only (SDL3 window layer)
├── valkaw-launcher/           # Linux launcher: Go + Wails
│   ├── core/                  # Shared logic (install, launch, GPU, Vulkan gate, ...)
│   └── frontend/              # Single Vue/Vite app, reused by the Windows shell
├── valkaw-launcher-win/       # Windows shell, cross-compiled from Linux
├── scripts/                   # build-all.sh, build-version.sh, release.sh, run-client.py
├── version/                   # Built jars: valkaw-<profile>-<mc-ver>-<client-ver>.jar
├── version-beta/              # Beta jars (auto-bumped patch)
├── assets/downloads/          # Launcher binaries + latest.json
├── Website/                   # React 19 + Vite site, deployed to GitHub Pages
└── docs/                      # In-tree docs + this report
```

The root `valkaw-client` is a symlink to `1.21.11/valkaw-client`.

## Client versions at a glance

| Version | Compile style | Profiles | Notable API |
| --- | --- | --- | --- |
| 1.21.11 | Loom + remapJar | sodium, vulkan | Baseline, Fabric API 0.141.6, Java 21 |
| 26.1.2 | Direct jar | sodium, vulkan | Single `Gui`, `mc.screen` |
| 26.2 | Direct jar | sodium, vulkan | HUD split (`mc.gui.hud`), render-state model |
| 26.3 | Direct jar | sodium only | GLFW → SDL3, scancode keybinds |

Each jar bundles its dependencies as nested jars in `META-INF/jars/`
(approx. 22 for sodium, 14 for vulkan). The `build.gradle` `doLast` step
rewrites the zip to do this because Loom `include files(...)` fails for
these artifacts.

## Launcher architecture

All shared logic lives in `valkaw-launcher/core/` (package `core`); both
`main.go` files are thin Wails shells calling `core.NewApp(version)`.

Key files:
- `install.go` — install pipeline, JVM flags, `CheckRequirements`, `InstallJava`.
- `instances.go` + `instances_launch.go` — profile/instance management and launch.
- `artifact.go` — jar discovery in `version/`.
- `bundled.go` + `offline.go` — vetting for offline / user-supplied jars.
- `modrinth.go` — search, versions, conflict scan.
- `gpu.go` + `vulkan*.go` — GL driver check and the Vulkan 1.3 gate.

User data lives under `~/.valkaw/`:
```
~/.valkaw/
├── launcher/config.json                        # Settings
├── launcher/clients/<mc>/<profile>-<client-ver>.jar
├── jre/<jdk-version>/                          # Temurin JRE downloaded by launcher
└── minecraft/                                  # Default gameDir
```

The launcher resolves the latest client jar from the redirect of
`https://github.com/nlvtai25/valkaw-client/releases/latest` (no API call,
so it is not rate-limited). Launcher updates come from
`assets/downloads/latest.json`.

JVM flags (G1GC tuned, `-XX:+UnlockExperimentalVMOptions` is mandatory)
are set in `install.go`.

## Build

Prerequisites: Java 21, Go 1.20+, Wails v2.17.1, Node.js + npm.
Linux build deps: `webkit2gtk-4.1`, `gtk3`, `pkgconf`, `gcc`.

```bash
git clone https://github.com/nlvtai25/valkaw-client.git MinecraftClient
cd MinecraftClient

./scripts/build-all.sh                 # everything
./scripts/build-all.sh --clients       # client jars only
./scripts/build-all.sh --launchers     # launchers only
./scripts/build-version.sh 26.3        # one snapshot

# Linux launcher
cd valkaw-launcher && go test ./... && go vet ./... && ./build.sh

# Windows launcher (cross-compile from Linux)
cd ../valkaw-launcher-win && ./build.sh

# Website
cd ../Website && npm ci && npm run build
```

Artifacts land in `version/` and the launcher can use them immediately,
no GitHub release required.

## Known risks

- `26.1.2` and `26.3` have never been launched on a real machine.
- The Windows launcher has never run on real Windows; only verified via
  cross-compile and `GOOS=windows go vet`.
- The GUI "Install" flow has not been click-tested.
- `26.3` config from 1.21.11/26.2 points at the wrong keys (SDL scancodes).
- `ixeris` is blocked on 26.3 (mixin reads a freed key buffer).
- Aggressive G1GC tuning may cause OOM on low-RAM machines.

## Release checklist

1. Bump the client version in every snapshot's `gradle.properties`.
2. `./scripts/build-all.sh` — confirm no new warnings.
3. `cd valkaw-launcher && go test ./... && go vet ./... && ./build.sh`.
4. `cd ../valkaw-launcher-win && ./build.sh`.
5. Update `assets/downloads/latest.json` if launcher binaries changed.
6. Update the Website stats and commit-push.
7. Publish the release on GitHub and update the release notes.
8. Remind users to fully quit and reopen the game to pick up the new jar.