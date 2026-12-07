# Modrinth Mode (Prism-style instances)

Spec for the *Modrinth mode* of the Valkaw launcher. This mode is fully separate
from Valkaw mode: it never touches the Valkaw client, `gl/`/`vk/` profiles, or
the bundled client jar. It turns the launcher into a general-purpose, instance
based Minecraft launcher (Prism-like) powered by Modrinth for content.

## Mode switch

- Sidebar gets a segmented control at the top: **Valkaw | Modrinth**.
- Valkaw mode keeps the existing `Play / Settings / Resources` pages untouched.
- Modrinth mode shows its own navigation:
  - **Instances** — list instances, create new, play, edit, delete, open folder.
  - **Settings** (shared with Valkaw) — global defaults.
- Contents of Valkaw mode are never visible inside Modrinth mode and vice versa.

## Instance model

An instance is a self-contained game directory under:

```
~/.valkaw/instances/<id>/
    mods/  shaderpacks/  resourcepacks/  datapacks/
    saves/  config/  options.txt
```

Each instance stores its metadata in `~/.valkaw/instances/registry.json`:

```jsonc
{
  "id": "my-cool-pack",          // stable, URL-safe
  "name": "My Cool Pack",        // display name
  "mcVersion": "1.21.1",
  "loader": "fabric",            // "vanilla" | "fabric" | "neoforge"
  "loaderVersion": "0.16.9",     // loader version ("" for vanilla)
  "javaOverride": "",            // "" = auto;  "17" = installed Temurin 17; else a path
  "memoryMB": 0,                 // 0 = inherit global setting
  "created": "2026-01-01T00:00:00Z"
}
```

### Shared files

Assets, libraries and version metadata are shared with Valkaw mode under
`~/.valkaw/minecraft/{assets,libraries,versions}` (content-addressed / Maven
paths, so sharing is safe and avoids re-downloading hundreds of MB per instance).

## Java

- Per-instance override (`javaOverride`), default **Auto**.
- **Auto**: pick Java from the Minecraft version:
  - ≤ 1.16.5 → 8
  - 1.17 – 1.20.4 → 17
  - 1.20.5 – 1.21.x → 21
  - 26.x → 25
- Installable sources: **Adoptium Temurin** (LTS) 8 / 11 / 17 / 21 / 25, stored
  under `~/.valkaw/jre/<major>/`.
- In Auto mode, if the required JRE is missing it is downloaded on first play.

## Creating an instance

"New Instance" dialog has two tabs:

1. **Custom**
   - Name
   - Minecraft version (full Mojang manifest, newest → oldest, latest preselected)
   - Loader: Vanilla / Fabric / NeoForge
   - Loader version (fetched for the selected MC version)
2. **Modpack**
   - Search Modrinth (project type `modpack`)
   - Pick a pack, pick a version
   - The instance inherits the pack's MC version + loader

## Instance detail

Opening an instance shows:

- Header: name, MC version + loader, big Play button, Open Folder, Delete.
- Edit: RAM (default: inherit global), Java (Auto / installed Temurin / custom path).
- Content tabs: **Mods | Datapacks | Shaderpacks | Resourcepacks** — each searches
  Modrinth filtered by the instance's MC version + loader, has a version picker,
  and installs into the corresponding instance folder.
- Datapacks: copied into `saves/*/datapacks/` for existing worlds, and staged in
  `<instance>/datapacks/` so worlds created afterwards can pick them up.

## Delete

Two-step confirmation (type the instance name). Removes the whole instance folder
permanently.

## Explicitly out of scope

- Forge, Quilt, CurseForge, CurseForge API keys.
- Microsoft / Mojang account login (offline only).
- Export / import of instances (`.mrpack` import deferred).
- Per-instance window size / username (global only).
- Downgrading/repair of instances.
