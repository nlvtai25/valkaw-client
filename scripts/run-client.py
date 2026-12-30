#!/usr/bin/env python3
"""Run the Valkaw client directly, bypassing the launcher GUI.

Replicates the launcher's Launch() logic (core/install.go):
merge the version JSONs (fabric-loader inherits from the MC version), build the
classpath from the resolved libraries + the vanilla jar, resolve the JVM and
game arguments, and start javaw.exe so we can test a client build quickly.

Usage:
    python scripts/run-client.py            # use saved launcher config
    python scripts/run-client.py --version 26.2 --profile vk
    python scripts/run-client.py --dry-run  # print the command, run nothing
"""
import argparse
import json
import os
import shlex
import subprocess
import sys

def home() -> str:
    return os.environ.get("USERPROFILE") or os.path.expanduser("~")

LAUNCHER_DIR = os.path.join(home(), ".valkaw", "launcher")
CONFIG_PATH = os.path.join(LAUNCHER_DIR, "config.json")
GAME_DIR_DEFAULT = os.path.join(home(), ".valkaw", "minecraft")

PROFILE_DIR = {"gl": "sodium", "vk": "vulkan"}


def load_config() -> dict:
    if os.path.isfile(CONFIG_PATH):
        with open(CONFIG_PATH, "r", encoding="utf-8") as f:
            return json.load(f)
    return {}


def load_version(game_dir: str, vid: str, depth: int = 0) -> dict:
    if depth > 5:
        raise RuntimeError("version inheritance too deep")
    p = os.path.join(game_dir, "versions", vid, vid + ".json")
    with open(p, "r", encoding="utf-8") as f:
        v = json.load(f)
    parent_id = v.get("inheritsFrom", "")
    if not parent_id:
        return v
    parent = load_version(game_dir, parent_id, depth + 1)
    parent["libraries"] = parent.get("libraries", []) + v.get("libraries", [])
    args = parent.setdefault("arguments", {})
    args.setdefault("game", []).extend(v.get("arguments", {}).get("game", []))
    args.setdefault("jvm", []).extend(v.get("arguments", {}).get("jvm", []))
    if v.get("mainClass"):
        parent["mainClass"] = v["mainClass"]
    if v.get("assetIndex", {}).get("id"):
        parent["assetIndex"] = v["assetIndex"]
    if v.get("downloads", {}).get("client", {}).get("url"):
        parent["downloads"] = v["downloads"]
    if v.get("logging", {}).get("client", {}).get("file", {}).get("url"):
        parent["logging"] = v["logging"]
    parent["id"] = v.get("id", parent.get("id"))
    return parent


def maven_path(name: str) -> str:
    parts = name.split(":")
    if len(parts) < 3:
        return ""
    group, artifact, version = parts[0], parts[1], parts[2]
    filename = f"{artifact}-{version}"
    if len(parts) > 3 and parts[3]:
        filename += "-" + parts[3]
    return f"{group.replace('.', '/')}/{artifact}/{version}/{filename}.jar"


def library_path(lib: dict) -> str:
    path = lib.get("downloads", {}).get("artifact", {}).get("path", "")
    if path:
        return path
    return maven_path(lib.get("name", ""))


def rules_allow(rules) -> bool:
    if not rules:
        return True
    allowed = False
    for r in rules:
        if rule_matches(r):
            allowed = r.get("action") == "allow"
    return allowed


def rule_matches(r: dict) -> bool:
    return_name = r.get("os", {}).get("name", "")
    arch = r.get("os", {}).get("arch", "")
    if return_name and return_name != "windows":
        return False
    if arch and arch != "x86_64":
        return False
    for feat, want in (r.get("features") or {}).items():
        if want and feat == "has_custom_resolution":
            continue
        if want:
            return False
    return True


def expand(s: str, repl: dict) -> str:
    import re
    return re.sub(r"\$\{([^}]+)\}", lambda m: repl.get(m.group(1), ""), s)


def resolve_args(args, repl: dict) -> list:
    out = []
    for a in args:
        if isinstance(a, str):
            out.append(expand(a, repl))
        elif isinstance(a, list):
            for x in a:
                if isinstance(x, str):
                    out.append(expand(x, repl))
        elif isinstance(a, dict):
            if not rules_allow(a.get("rules")):
                continue
            val = a.get("value")
            if isinstance(val, str):
                out.append(expand(val, repl))
            elif isinstance(val, list):
                for x in val:
                    if isinstance(x, str):
                        out.append(expand(x, repl))
    return out


def fullscreen_enabled(game_dir: str) -> bool:
    opt = os.path.join(game_dir, "options.txt")
    if not os.path.isfile(opt):
        return False
    with open(opt, "r", encoding="utf-8", errors="ignore") as f:
        return any(line.strip() == "fullscreen:true" for line in f)


def pick_java(cfg: dict) -> str:
    # The game is known to run on the JDK 25 build (see crash reports / the
    # launcher's resolveJavaForVersion). Prefer it over the stale jdk-21 path
    # stored in config.json, then fall back to the configured path.
    preferred = [
        os.path.join(os.environ.get("LOCALAPPDATA", ""), "Programs", "Eclipse Adoptium",
                     "jdk-25.0.5.1+2", "bin", "javaw.exe"),
        r"C:\Users\Admin\AppData\Local\Programs\Eclipse Adoptium\jdk-25.0.5.1+2\bin\javaw.exe",
    ]
    for p in preferred:
        if os.path.isfile(p):
            return p
    java = cfg.get("javaPath", "")
    if not java:
        raise SystemExit("error: no javaPath in config")
    base = os.path.dirname(java)
    return os.path.join(base, "javaw.exe") if os.path.isfile(os.path.join(base, "javaw.exe")) else java


def build_command(cfg: dict, version: str, profile: str, dry_run: bool):
    run_java = pick_java(cfg)

    game_dir = cfg.get("gameDir", GAME_DIR_DEFAULT)
    profile_dir = PROFILE_DIR.get(profile, "sodium")
    prof_game_dir = os.path.join(game_dir, profile_dir)
    os.makedirs(prof_game_dir, exist_ok=True)

    fid = f"fabric-loader-0.20.1-{version}"
    v = load_version(game_dir, fid)

    classpath = []
    for lib in v.get("libraries", []):
        if not rules_allow(lib.get("rules")):
            continue
        p = library_path(lib)
        if not p:
            continue
        jar = os.path.join(game_dir, "libraries", p.replace("/", os.sep))
        if os.path.isfile(jar):
            classpath.append(jar)
    client_jar = os.path.join(game_dir, "versions", version, version + ".jar")
    if os.path.isfile(client_jar):
        classpath.append(client_jar)
    natives = os.path.join(game_dir, "versions", fid, "natives")

    assets_index = v.get("assetIndex", {}).get("id", version)
    repl = {
        "natives_directory": natives,
        "launcher_name": "valkaw-launcher",
        "launcher_version": cfg.get("launcherVersion", ""),
        "classpath": os.pathsep.join(classpath),
        "classpath_separator": os.pathsep,
        "library_directory": os.path.join(game_dir, "libraries"),
        "version_name": fid,
        "game_directory": prof_game_dir,
        "assets_root": os.path.join(game_dir, "assets"),
        "assets_index_name": assets_index,
        "auth_player_name": cfg.get("username", "Player"),
        "auth_uuid": "00000000-0000-0000-0000-000000000000",
        "auth_access_token": "0",
        "clientid": "",
        "auth_xuid": "",
        "user_type": "legacy",
        "version_type": "release",
        "resolution_width": str(cfg.get("windowWidth", 1600)),
        "resolution_height": str(cfg.get("windowHeight", 900)),
        "quickPlayPath": "",
        "quickPlaySingleplayer": "",
        "quickPlayMultiplayer": "",
        "quickPlayRealms": "",
    }

    memory = int(cfg.get("memoryMB", 4096))
    jvm_args = [
        f"-Xms{max(memory // 4, 256)}M",
        f"-Xmx{memory}M",
        "-XX:+UnlockExperimentalVMOptions",
        "-XX:+UseG1GC",
        "-XX:+ParallelRefProcEnabled",
        "-XX:MaxGCPauseMillis=50",
        "-XX:+AlwaysPreTouch",
        "-XX:G1NewSizePercent=30",
        "-XX:G1MaxNewSizePercent=40",
        "-XX:G1HeapRegionSize=8M",
        "-XX:G1ReservePercent=20",
        "-XX:G1HeapWastePercent=5",
        "-XX:G1MixedGCCountTarget=4",
        "-XX:InitiatingHeapOccupancyPercent=15",
        "-XX:G1MixedGCLiveThresholdPercent=90",
        "-XX:G1RSetUpdatingPauseTimePercent=5",
        "-XX:SurvivorRatio=32",
        "-XX:+PerfDisableSharedMem",
        "-XX:MaxTenuringThreshold=1",
    ]
    jvm_args += [a for a in resolve_args(v.get("arguments", {}).get("jvm", []), repl) if a.strip()]
    log_file = v.get("logging", {}).get("client", {}).get("file", {}).get("id", "")
    if log_file:
        log_path = os.path.join(game_dir, "assets", "log_configs", log_file)
        if os.path.isfile(log_path):
            jvm_args.append(f"-Dlog4j.configurationFile={log_path}")
    jvm_args.append(v.get("mainClass", "net.minecraft.client.main.Main"))

    game_args = resolve_args(v.get("arguments", {}).get("game", []), repl)
    if fullscreen_enabled(prof_game_dir):
        game_args.append("--fullscreen")

    cmd = [run_java] + jvm_args + game_args
    return cmd, prof_game_dir


def main():
    ap = argparse.ArgumentParser(description="Run Valkaw client directly")
    ap.add_argument("--version", default=None, help="MC version, default from config")
    ap.add_argument("--profile", default=None, choices=["gl", "vk"], help="sodium (gl) or vulkan (vk)")
    ap.add_argument("--dry-run", action="store_true", help="print the command, do not run")
    ap.add_argument("--wait", action="store_true", help="wait until the game process exits")
    args = ap.parse_args()

    cfg = load_config()
    version = args.version or cfg.get("version", "26.2")
    profile = args.profile or cfg.get("profile", "vk")
    if profile not in PROFILE_DIR:
        profile = "gl"

    cmd, workdir = build_command(cfg, version, profile, args.dry_run)
    print("cwd:", workdir)
    print("cmd:", " ".join(shlex.quote(c) for c in cmd))
    print()
    if args.dry_run:
        return
    if args.wait:
        raise SystemExit(subprocess.call(cmd, cwd=workdir))
    subprocess.Popen(cmd, cwd=workdir)


if __name__ == "__main__":
    main()
