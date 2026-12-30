package core

import (
	"archive/zip"
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"time"

	wailsruntime "github.com/wailsapp/wails/v2/pkg/runtime"
)

const maxGameLogLines = 400

// GameState describes the currently tracked Minecraft process.
type GameState struct {
	Running bool   `json:"running"`
	PID     int    `json:"pid"`
	Started int64  `json:"started"` // Unix milliseconds
	Profile string `json:"profile"`
	Version string `json:"version"`
}

// QuickResumeItem represents a recent singleplayer world or multiplayer server.
type QuickResumeItem struct {
	Kind   string `json:"kind"` // "singleplayer" | "multiplayer"
	Name   string `json:"name"`
	Target string `json:"target"`
	Meta   string `json:"meta"`
}

// JavaRuntimeInfo summarizes one Temurin LTS slot for the Java Runtime Manager.
type JavaRuntimeInfo struct {
	Major   int    `json:"major"`
	McRange string `json:"mcRange"`
	Status  string `json:"status"` // "Active" | "Installed" | "Not installed"
	Path    string `json:"path"`
}

// ProfileMod describes an installed jar inside the active profile's mods/ folder.
type ProfileMod struct {
	Name     string `json:"name"`
	Filename string `json:"filename"`
	Enabled  bool   `json:"enabled"`
	Conflict bool   `json:"conflict"`
	SizeKB   int64  `json:"sizeKB"`
}

// GetSystemMemoryMB returns total physical RAM in MiB.
func (a *App) GetSystemMemoryMB() int {
	return systemMemoryMB()
}

// GetGameState returns the live status of the tracked game process.
func (a *App) GetGameState() GameState {
	a.gameMu.Lock()
	defer a.gameMu.Unlock()
	if a.gameCmd == nil {
		return GameState{}
	}
	return GameState{
		Running: true,
		PID:     a.gamePID,
		Started: a.gameStarted.UnixMilli(),
		Profile: a.gameProfile,
		Version: a.gameVer,
	}
}

// GetGameLogs returns a copy of the buffered live game log lines.
func (a *App) GetGameLogs() []string {
	a.gameMu.Lock()
	defer a.gameMu.Unlock()
	out := make([]string, len(a.gameLogs))
	copy(out, a.gameLogs)
	return out
}

// StopGame terminates the currently running Minecraft process if tracked.
func (a *App) StopGame() error {
	a.gameMu.Lock()
	cmd := a.gameCmd
	a.gameMu.Unlock()
	if cmd == nil || cmd.Process == nil {
		return errors.New("no game is currently running")
	}
	return cmd.Process.Kill()
}

// OpenLogFolder opens the logs/ directory of the active game or profile.
func (a *App) OpenLogFolder() error {
	a.gameMu.Lock()
	dir := a.gameDir
	a.gameMu.Unlock()
	if dir == "" {
		dir = a.gamePath(a.activeProfile())
	}
	logsDir := filepath.Join(dir, "logs")
	if err := os.MkdirAll(logsDir, 0755); err != nil {
		return err
	}
	return openFolder(logsDir)
}

// LaunchQuickPlay launches the active profile directly into a world or server.
func (a *App) LaunchQuickPlay(kind, target string) string {
	return a.launchWithQuickPlay(kind, target)
}

func (a *App) isGameRunning() bool {
	a.gameMu.Lock()
	defer a.gameMu.Unlock()
	return a.gameCmd != nil
}

func (a *App) trackGameStart(cmd *exec.Cmd, gameDir, profile, version string) {
	stop := make(chan struct{})
	pid := 0
	if cmd.Process != nil {
		pid = cmd.Process.Pid
	}
	a.gameMu.Lock()
	if a.logStop != nil {
		close(a.logStop)
	}
	a.gameCmd = cmd
	a.gamePID = pid
	a.gameStarted = time.Now()
	a.gameProfile = profile
	a.gameVer = version
	a.gameDir = gameDir
	a.gameLogs = nil
	a.logStop = stop
	state := GameState{
		Running: true,
		PID:     a.gamePID,
		Started: a.gameStarted.UnixMilli(),
		Profile: profile,
		Version: version,
	}
	a.gameMu.Unlock()

	if a.ctx != nil {
		wailsruntime.EventsEmit(a.ctx, "game:state", state)
	}
	go a.tailGameLog(filepath.Join(gameDir, "logs", "latest.log"), stop)
}

func (a *App) trackGameStop() {
	a.gameMu.Lock()
	if a.logStop != nil {
		close(a.logStop)
		a.logStop = nil
	}
	a.gameCmd = nil
	a.gamePID = 0
	a.gameMu.Unlock()

	if a.ctx != nil {
		wailsruntime.EventsEmit(a.ctx, "game:state", GameState{Running: false})
	}
}

func (a *App) appendGameLog(line string) {
	a.gameMu.Lock()
	a.gameLogs = append(a.gameLogs, line)
	if len(a.gameLogs) > maxGameLogLines {
		a.gameLogs = a.gameLogs[len(a.gameLogs)-maxGameLogLines:]
	}
	a.gameMu.Unlock()
	if a.ctx != nil {
		wailsruntime.EventsEmit(a.ctx, "game:log", line)
	}
}

func (a *App) tailGameLog(logPath string, stop <-chan struct{}) {
	var offset int64
	var partial string
	// Start from end if an old log exists so we only stream new lines once Minecraft rotates/writes.
	if fi, err := os.Stat(logPath); err == nil {
		offset = fi.Size()
	}
	ticker := time.NewTicker(400 * time.Millisecond)
	defer ticker.Stop()

	for {
		select {
		case <-stop:
			return
		case <-ticker.C:
			fi, err := os.Stat(logPath)
			if err != nil {
				continue
			}
			if fi.Size() < offset {
				// Log rotated / truncated on startup.
				offset = 0
				partial = ""
			}
			if fi.Size() == offset {
				continue
			}
			f, err := os.Open(logPath)
			if err != nil {
				continue
			}
			if _, err := f.Seek(offset, io.SeekStart); err != nil {
				f.Close()
				continue
			}
			chunk, err := io.ReadAll(io.LimitReader(f, 256<<10))
			f.Close()
			if err != nil || len(chunk) == 0 {
				continue
			}
			offset += int64(len(chunk))
			text := partial + string(chunk)
			lines := strings.Split(text, "\n")
			partial = lines[len(lines)-1]
			for _, line := range lines[:len(lines)-1] {
				line = strings.TrimRight(line, "\r")
				if strings.TrimSpace(line) != "" {
					a.appendGameLog(line)
				}
			}
		}
	}
}

var connectHostRe = regexp.MustCompile(`Connecting to ([A-Za-z0-9.\-:\[\]]+?)(?:,\s*\d+)?\s*$`)

// GetQuickResume returns up to 2 recent singleplayer worlds and 2 recent servers.
func (a *App) GetQuickResume() []QuickResumeItem {
	profile := a.activeProfile()
	gameDir := a.gamePath(profile)
	ver := a.gameVersion()
	var items []QuickResumeItem

	// Singleplayer worlds sorted by level.dat mtime desc.
	type worldEntry struct {
		name  string
		mtime time.Time
	}
	var worlds []worldEntry
	savesDir := filepath.Join(gameDir, "saves")
	if entries, err := os.ReadDir(savesDir); err == nil {
		for _, e := range entries {
			if !e.IsDir() {
				continue
			}
			lvl := filepath.Join(savesDir, e.Name(), "level.dat")
			if fi, err := os.Stat(lvl); err == nil {
				worlds = append(worlds, worldEntry{name: e.Name(), mtime: fi.ModTime()})
			}
		}
	}
	sort.Slice(worlds, func(i, j int) bool { return worlds[i].mtime.After(worlds[j].mtime) })
	for i := 0; i < len(worlds) && i < 2; i++ {
		items = append(items, QuickResumeItem{
			Kind:   "singleplayer",
			Name:   worlds[i].name,
			Target: worlds[i].name,
			Meta:   fmt.Sprintf("MC %s • %s", ver, relativeTime(worlds[i].mtime)),
		})
	}

	// Recent multiplayer servers from latest.log.
	logPath := filepath.Join(gameDir, "logs", "latest.log")
	if data, err := os.ReadFile(logPath); err == nil {
		lines := strings.Split(string(data), "\n")
		seen := map[string]bool{}
		count := 0
		for i := len(lines) - 1; i >= 0 && count < 2; i-- {
			line := strings.TrimSpace(lines[i])
			m := connectHostRe.FindStringSubmatch(line)
			if len(m) < 2 {
				continue
			}
			host := strings.TrimSuffix(m[1], ".")
			if host == "" || seen[host] {
				continue
			}
			seen[host] = true
			name := host
			if parts := strings.Split(strings.TrimPrefix(host, "play."), "."); len(parts) > 0 && parts[0] != "" {
				name = parts[0]
			}
			items = append(items, QuickResumeItem{
				Kind:   "multiplayer",
				Name:   name,
				Target: host,
				Meta:   host,
			})
			count++
		}
	}
	return items
}

func relativeTime(t time.Time) string {
	d := time.Since(t)
	if d < time.Minute {
		return "just now"
	}
	if d < time.Hour {
		return fmt.Sprintf("%dm ago", int(d.Minutes()))
	}
	if d < 24*time.Hour {
		return fmt.Sprintf("%dh ago", int(d.Hours()))
	}
	days := int(d.Hours() / 24)
	if days == 1 {
		return "yesterday"
	}
	return fmt.Sprintf("%dd ago", days)
}

// SwitchAccount sets the active offline username and keeps up to 8 recent accounts.
func (a *App) SwitchAccount(username string) (Config, error) {
	u := strings.TrimSpace(username)
	if u == "" || len(u) > 32 {
		return a.config, errors.New("username must be 1–32 characters")
	}
	saved := []string{u}
	for _, old := range a.config.SavedAccounts {
		old = strings.TrimSpace(old)
		if old == "" || strings.EqualFold(old, u) {
			continue
		}
		saved = append(saved, old)
		if len(saved) >= 8 {
			break
		}
	}
	cfg := a.config
	cfg.Username = u
	cfg.SavedAccounts = saved
	if res := a.SaveConfig(cfg); strings.HasPrefix(res, "error:") {
		return a.config, errors.New(strings.TrimSpace(strings.TrimPrefix(res, "error:")))
	}
	return a.config, nil
}

// ListJavaRuntimes reports the status of Temurin LTS 25 / 21 / 17 / 8 runtimes.
func (a *App) ListJavaRuntimes() []JavaRuntimeInfo {
	required := requireJavaForMC(a.gameVersion())
	detectedPath, detectedMajor, _ := findJava(a.config.JavaPath)

	slots := []struct {
		major   int
		mcRange string
	}{
		{25, "26.x"},
		{21, "1.20.5–1.21.x"},
		{17, "1.17–1.20.4"},
		{8, "≤ 1.16.5"},
	}

	out := make([]JavaRuntimeInfo, 0, len(slots))
	activeIdx := -1
	fallbackIdx := -1
	for i, s := range slots {
		path := findTemurin(s.major)
		if path == "" && detectedMajor == s.major && detectedPath != "" {
			path = detectedPath
		}
		status := "Not installed"
		if path != "" {
			status = "Installed"
			if s.major == required && activeIdx == -1 {
				activeIdx = i
			}
			if s.major == detectedMajor && fallbackIdx == -1 {
				fallbackIdx = i
			}
		}
		out = append(out, JavaRuntimeInfo{
			Major:   s.major,
			McRange: s.mcRange,
			Status:  status,
			Path:    path,
		})
	}
	if activeIdx != -1 {
		out[activeIdx].Status = "Active"
	} else if fallbackIdx != -1 {
		out[fallbackIdx].Status = "Active"
	}
	return out
}

// TestJavaMajor executes `<java> -version` for the given major slot and returns the first line.
func (a *App) TestJavaMajor(major int) (string, error) {
	path := findTemurin(major)
	if path == "" {
		if dp, dm, err := findJava(a.config.JavaPath); err == nil && dm == major {
			path = dp
		}
	}
	if path == "" {
		return "", fmt.Errorf("Java %d is not installed", major)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	cmd := exec.CommandContext(ctx, path, "-version")
	hideWindow(cmd)
	out, err := cmd.CombinedOutput()
	if err != nil {
		return "", fmt.Errorf("Java %d check failed: %v", major, err)
	}
	scanner := bufio.NewScanner(strings.NewReader(string(out)))
	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		if line != "" {
			return line, nil
		}
	}
	return fmt.Sprintf("Java %d OK (%s)", major, path), nil
}

// ListProfileMods lists user-installed jars in the active profile's mods/ directory.
func (a *App) ListProfileMods() ([]ProfileMod, error) {
	profile := a.activeProfile()
	modsDir := a.gamePath(profile, "mods")
	entries, err := os.ReadDir(modsDir)
	if err != nil {
		if os.IsNotExist(err) {
			return nil, nil
		}
		return nil, err
	}
	conflictFiles := map[string]bool{}
	if conflicts, err := a.scanConflictingMods(profile); err == nil {
		for _, c := range conflicts {
			conflictFiles[strings.ToLower(c.File)] = true
		}
	}
	var out []ProfileMod
	for _, e := range entries {
		if e.IsDir() {
			continue
		}
		name := e.Name()
		lower := strings.ToLower(name)
		if lower == "valkawclient.jar" {
			continue
		}
		enabled := strings.HasSuffix(lower, ".jar")
		disabled := strings.HasSuffix(lower, ".jar.disabled")
		if !enabled && !disabled {
			continue
		}
		display := strings.TrimSuffix(name, ".disabled")
		display = strings.TrimSuffix(display, ".jar")
		var sizeKB int64
		if fi, err := e.Info(); err == nil {
			sizeKB = fi.Size() / 1024
		}
		out = append(out, ProfileMod{
			Name:     display,
			Filename: name,
			Enabled:  enabled,
			Conflict: conflictFiles[lower],
			SizeKB:   sizeKB,
		})
	}
	sort.Slice(out, func(i, j int) bool {
		return strings.ToLower(out[i].Name) < strings.ToLower(out[j].Name)
	})
	return out, nil
}

// ToggleProfileMod renames a mod between `.jar` and `.jar.disabled`.
func (a *App) ToggleProfileMod(filename string) (bool, error) {
	clean := filepath.Base(strings.TrimSpace(filename))
	lower := strings.ToLower(clean)
	if clean == "" || lower == "valkawclient.jar" {
		return false, errors.New("cannot toggle protected mod")
	}
	if !strings.HasSuffix(lower, ".jar") && !strings.HasSuffix(lower, ".jar.disabled") {
		return false, errors.New("unsupported mod filename")
	}
	modsDir := a.gamePath(a.activeProfile(), "mods")
	src := filepath.Join(modsDir, clean)
	var dest string
	var newEnabled bool
	if strings.HasSuffix(lower, ".jar.disabled") {
		dest = filepath.Join(modsDir, clean[:len(clean)-len(".disabled")])
		newEnabled = true
	} else {
		dest = src + ".disabled"
		newEnabled = false
	}
	if err := os.Rename(src, dest); err != nil {
		return false, err
	}
	return newEnabled, nil
}

// CloneInstance duplicates an existing instance's metadata and config/mods (skipping saves/logs).
func (a *App) CloneInstance(id, newName string) (Instance, error) {
	src, err := a.findInstance(id)
	if err != nil {
		return Instance{}, err
	}
	name := strings.TrimSpace(newName)
	if name == "" {
		name = src.Name + " Copy"
	}
	base := slugify(name)
	newID := base
	for n := 2; !a.instanceIDAvailable(newID); n++ {
		newID = fmt.Sprintf("%s-%d", base, n)
	}
	dstRoot := instanceDir(newID)
	srcRoot := instanceDir(src.ID)
	if err := os.MkdirAll(dstRoot, 0755); err != nil {
		return Instance{}, err
	}
	for _, sub := range []string{"mods", "config", "shaderpacks", "resourcepacks"} {
		if dirExists(filepath.Join(srcRoot, sub)) {
			if err := copyDirRecursive(filepath.Join(srcRoot, sub), filepath.Join(dstRoot, sub)); err != nil {
				return Instance{}, err
			}
		}
	}
	if fileExists(filepath.Join(srcRoot, "options.txt")) {
		_ = copyFile(filepath.Join(srcRoot, "options.txt"), filepath.Join(dstRoot, "options.txt"))
	}
	cloned := *src
	cloned.ID = newID
	cloned.Name = name
	cloned.Created = time.Now().UTC()
	list, err := loadRegistry()
	if err != nil {
		return Instance{}, err
	}
	list = append(list, cloned)
	if err := saveRegistry(list); err != nil {
		return Instance{}, err
	}
	return cloned, nil
}

func copyDirRecursive(src, dst string) error {
	return filepath.Walk(src, func(path string, info os.FileInfo, err error) error {
		if err != nil {
			return err
		}
		rel, err := filepath.Rel(src, path)
		if err != nil {
			return err
		}
		target := filepath.Join(dst, rel)
		if info.IsDir() {
			return os.MkdirAll(target, 0755)
		}
		if err := os.MkdirAll(filepath.Dir(target), 0755); err != nil {
			return err
		}
		return copyFile(path, target)
	})
}

// ImportMrpackDialog opens a file chooser for a local .mrpack modpack and imports it.
func (a *App) ImportMrpackDialog() (string, error) {
	if a.ctx == nil {
		return "", errors.New("dialog unavailable")
	}
	path, err := wailsruntime.OpenFileDialog(a.ctx, wailsruntime.OpenDialogOptions{
		Title: "Select a Modrinth modpack (.mrpack)",
		Filters: []wailsruntime.FileFilter{
			{DisplayName: "Modrinth Modpack (*.mrpack)", Pattern: "*.mrpack"},
		},
	})
	if err != nil {
		return "", err
	}
	if strings.TrimSpace(path) == "" {
		return "", nil
	}
	return a.ImportMrpackPath(path)
}

// ImportMrpackPath creates an instance from a local .mrpack archive and installs it.
func (a *App) ImportMrpackPath(path string) (string, error) {
	path = strings.TrimSpace(path)
	if path == "" || !fileExists(path) {
		return "", errors.New("modpack file not found")
	}
	zr, err := zip.OpenReader(path)
	if err != nil {
		return "", fmt.Errorf("open mrpack: %w", err)
	}
	var idx struct {
		Name         string         `json:"name"`
		Dependencies map[string]any `json:"dependencies"`
	}
	found := false
	for _, f := range zr.File {
		if f.Name == "modrinth.index.json" {
			rc, err := f.Open()
			if err != nil {
				zr.Close()
				return "", err
			}
			err = json.NewDecoder(io.LimitReader(rc, 16<<20)).Decode(&idx)
			rc.Close()
			if err != nil {
				zr.Close()
				return "", fmt.Errorf("parse modrinth.index.json: %w", err)
			}
			found = true
			break
		}
	}
	zr.Close()
	if !found {
		return "", errors.New("modrinth.index.json missing from .mrpack")
	}
	mcVersion, _ := idx.Dependencies["minecraft"].(string)
	if mcVersion == "" {
		return "", errors.New("minecraft version missing in modpack metadata")
	}
	loader := "vanilla"
	loaderVer := ""
	if v, _ := idx.Dependencies["fabric-loader"].(string); v != "" {
		loader = "fabric"
		loaderVer = v
	} else if v, _ := idx.Dependencies["neoforge"].(string); v != "" {
		loader = "neoforge"
		loaderVer = v
	}
	name := strings.TrimSpace(idx.Name)
	if name == "" {
		name = strings.TrimSuffix(filepath.Base(path), filepath.Ext(path))
	}
	in, err := a.CreateInstance(name, mcVersion, loader, loaderVer)
	if err != nil {
		return "", err
	}
	in.ModpackName = name
	_ = a.saveInstance(in)
	if err := a.installMrpack(path, in); err != nil {
		return "", err
	}
	return in.ID, nil
}
