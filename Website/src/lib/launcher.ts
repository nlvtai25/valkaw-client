import { useEffect, useState } from 'react';

/**
 * Launcher builds live in assets/downloads and nowhere else. Reading that
 * folder keeps the site in step with what the launcher's own updater sees.
 */
const REPO = 'nlvtai25/valkaw-client';
const LATEST_MANIFEST = `https://raw.githubusercontent.com/${REPO}/main/assets/downloads/latest.json`;
const RAW_BASE = `https://github.com/${REPO}/raw/main/assets/downloads/`;

export type Platform = 'linux' | 'windows' | 'darwin';

export interface LauncherBuild {
  version: string;
  os: Platform;
  arch: string;
  file: string;
  sizeMB: number;
  url: string;
}

export interface LauncherBuilds {
  version: string;
  builds: LauncherBuild[];
  /** False when the numbers come from the bundled fallback rather than GitHub. */
  live: boolean;
}

/** Last published release. Shown when the API is unreachable or rate limited. */
export const FALLBACK_BUILDS: LauncherBuilds = {
  version: '1.0.11',
  live: false,
  builds: [
    {
      version: '1.0.10',
      os: 'linux',
      arch: 'amd64',
      file: 'valkaw-launcher-v1.0.10-linux-amd64',
      sizeMB: 10.6,
      url: `${RAW_BASE}valkaw-launcher-v1.0.10-linux-amd64`,
    },
    {
      version: '1.0.11',
      os: 'windows',
      arch: 'amd64',
      file: 'valkaw-launcher-win-v1.0.11-windows-amd64.exe',
      sizeMB: 14.2,
      url: `${RAW_BASE}valkaw-launcher-win-v1.0.11-windows-amd64.exe`,
    },
  ],
};

export const PLATFORM_LABEL: Record<Platform, string> = {
  linux: 'Linux x64',
  windows: 'Windows x64',
  darwin: 'macOS',
};

/** Matches both `valkaw-launcher-v1.0.10-linux-amd64` and the `-win-` variant. */
const FILE_NAME = /^valkaw-launcher-(?:win-)?v?(\d+(?:\.\d+)*)-(linux|windows|darwin)-([a-z0-9]+)(?:\.exe)?$/;

interface LatestManifest {
  files?: string[];
}

function isNewer(a: string, b: string): boolean {
  const left = a.split('.').map(Number);
  const right = b.split('.').map(Number);
  for (let i = 0; i < Math.max(left.length, right.length); i++) {
    const diff = (left[i] ?? 0) - (right[i] ?? 0);
    if (diff !== 0) return diff > 0;
  }
  return false;
}

function parseManifest(manifest: LatestManifest): LauncherBuilds | null {
  const files = manifest.files ?? [];
  const builds: LauncherBuild[] = [];
  for (const name of files) {
    const match = FILE_NAME.exec(name);
    if (!match) continue;
    const known = FALLBACK_BUILDS.builds.find(build => build.file === name);
    builds.push({
      version: match[1],
      os: match[2] as Platform,
      arch: match[3],
      file: name,
      sizeMB: known?.sizeMB ?? 0,
      url: RAW_BASE + name,
    });
  }
  if (builds.length === 0) return null;

  const version = builds.reduce((best, build) => (isNewer(build.version, best) ? build.version : best), builds[0].version);
  const perOs = new Map<Platform, LauncherBuild>();
  for (const build of builds) {
    const prev = perOs.get(build.os);
    if (!prev || isNewer(build.version, prev.version)) {
      perOs.set(build.os, build);
    }
  }
  const latest = Array.from(perOs.values()).sort((a, b) => a.os.localeCompare(b.os));
  return { version, builds: latest, live: true };
}

let pending: Promise<LauncherBuilds> | null = null;

/** One request per page load, shared by every component that asks for it. */
export function loadLauncherBuilds(): Promise<LauncherBuilds> {
  if (pending) return pending;

  pending = (async () => {
    const controller = new AbortController();
    const timer = window.setTimeout(() => controller.abort(), 8000);
    try {
      const res = await fetch(LATEST_MANIFEST, {
        signal: controller.signal,
      });
      if (!res.ok) throw new Error(`GitHub responded ${res.status}`);
      return parseManifest((await res.json()) as LatestManifest) ?? FALLBACK_BUILDS;
    } finally {
      window.clearTimeout(timer);
    }
  })().catch(() => FALLBACK_BUILDS);

  return pending;
}

export function detectPlatform(): Platform | null {
  if (typeof navigator === 'undefined') return null;
  const ua = navigator.userAgent;
  if (/Windows/i.test(ua)) return 'windows';
  if (/Mac OS X|Macintosh/i.test(ua)) return 'darwin';
  if (/Linux|X11|CrOS/i.test(ua)) return 'linux';
  return null;
}

/** Phone and tablet browsers report Linux or macOS, but cannot run the launcher. */
export function isMobileUA(): boolean {
  if (typeof navigator === 'undefined') return false;
  return /Android|iPhone|iPad|iPod|Mobile/i.test(navigator.userAgent);
}

/** Starts on the bundled fallback so the first paint never waits on the network. */
export function useLauncherBuilds(): LauncherBuilds {
  const [state, setState] = useState<LauncherBuilds>(FALLBACK_BUILDS);

  useEffect(() => {
    let active = true;
    loadLauncherBuilds().then(next => {
      if (active) setState(next);
    });
    return () => {
      active = false;
    };
  }, []);

  return state;
}

/** The build to offer first: the visitor's OS, then Linux, then whatever exists. */
export function preferredBuild(builds: LauncherBuild[], platform: Platform | null): LauncherBuild | undefined {
  return (
    builds.find(build => build.os === platform && build.arch === 'amd64') ??
    builds.find(build => build.os === platform) ??
    builds.find(build => build.os === 'linux' && build.arch === 'amd64') ??
    builds[0]
  );
}
