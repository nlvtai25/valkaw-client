package core

import (
	"os"
	"path/filepath"
	"testing"
)

func TestGetSystemMemoryMB(t *testing.T) {
	a := NewApp("v1.0.10")
	if mb := a.GetSystemMemoryMB(); mb <= 0 {
		t.Fatalf("expected positive system memory MB, got %d", mb)
	}
}

func TestSwitchAccountDedupAndLimit(t *testing.T) {
	tmp := t.TempDir()
	a := NewApp("v1.0.10")
	a.cfgPath = filepath.Join(tmp, "config.json")
	a.config.GameDir = filepath.Join(tmp, "mc")

	cfg, err := a.SwitchAccount("Alice")
	if err != nil {
		t.Fatalf("SwitchAccount(Alice): %v", err)
	}
	if cfg.Username != "Alice" || len(cfg.SavedAccounts) != 1 || cfg.SavedAccounts[0] != "Alice" {
		t.Fatalf("unexpected accounts: %+v", cfg.SavedAccounts)
	}
	cfg, err = a.SwitchAccount("Bob")
	if err != nil {
		t.Fatalf("SwitchAccount(Bob): %v", err)
	}
	cfg, err = a.SwitchAccount("alice")
	if err != nil {
		t.Fatalf("SwitchAccount(alice): %v", err)
	}
	if len(cfg.SavedAccounts) != 2 || cfg.SavedAccounts[0] != "alice" || cfg.SavedAccounts[1] != "Bob" {
		t.Fatalf("expected deduped recent-first accounts, got %+v", cfg.SavedAccounts)
	}
	if _, err := a.SwitchAccount("   "); err == nil {
		t.Fatalf("expected error on blank username")
	}
}

func TestToggleProfileMod(t *testing.T) {
	tmp := t.TempDir()
	a := NewApp("v1.0.10")
	a.config.GameDir = tmp
	a.config.Profile = "gl"

	modsDir := a.gamePath("gl", "mods")
	if err := os.MkdirAll(modsDir, 0755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(modsDir, "example-1.0.jar"), []byte("x"), 0644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(modsDir, "valkawclient.jar"), []byte("x"), 0644); err != nil {
		t.Fatal(err)
	}

	if _, err := a.ToggleProfileMod("valkawclient.jar"); err == nil {
		t.Fatal("expected refusal for valkawclient.jar")
	}
	enabled, err := a.ToggleProfileMod("example-1.0.jar")
	if err != nil || enabled {
		t.Fatalf("expected disabled=false, err=nil; got enabled=%v err=%v", enabled, err)
	}
	if !fileExists(filepath.Join(modsDir, "example-1.0.jar.disabled")) {
		t.Fatal("expected .jar.disabled file")
	}
	enabled, err = a.ToggleProfileMod("example-1.0.jar.disabled")
	if err != nil || !enabled {
		t.Fatalf("expected enabled=true, err=nil; got enabled=%v err=%v", enabled, err)
	}
	if !fileExists(filepath.Join(modsDir, "example-1.0.jar")) {
		t.Fatal("expected re-enabled .jar file")
	}
}

func TestGetQuickResume(t *testing.T) {
	tmp := t.TempDir()
	a := NewApp("v1.0.10")
	a.config.GameDir = tmp
	a.config.Profile = "vk"
	a.config.Version = "26.2"

	worldDir := filepath.Join(a.gamePath("vk", "saves"), "MyWorld")
	if err := os.MkdirAll(worldDir, 0755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(worldDir, "level.dat"), []byte{1}, 0644); err != nil {
		t.Fatal(err)
	}
	logsDir := a.gamePath("vk", "logs")
	if err := os.MkdirAll(logsDir, 0755); err != nil {
		t.Fatal(err)
	}
	logContent := "[22:00:00] [Render thread/INFO]: Connecting to play.luckyvn.com, 25565\n"
	if err := os.WriteFile(filepath.Join(logsDir, "latest.log"), []byte(logContent), 0644); err != nil {
		t.Fatal(err)
	}

	items := a.GetQuickResume()
	if len(items) != 2 {
		t.Fatalf("expected 2 quick-resume items, got %d: %+v", len(items), items)
	}
	if items[0].Kind != "singleplayer" || items[0].Target != "MyWorld" {
		t.Fatalf("unexpected world item: %+v", items[0])
	}
	if items[1].Kind != "multiplayer" || items[1].Target != "play.luckyvn.com" {
		t.Fatalf("unexpected server item: %+v", items[1])
	}
}

func TestListJavaRuntimes(t *testing.T) {
	a := NewApp("v1.0.10")
	runtimes := a.ListJavaRuntimes()
	if len(runtimes) != 4 {
		t.Fatalf("expected 4 Java runtime slots, got %d", len(runtimes))
	}
	if runtimes[0].Major != 25 || runtimes[1].Major != 21 || runtimes[2].Major != 17 || runtimes[3].Major != 8 {
		t.Fatalf("unexpected major order: %+v", runtimes)
	}
	active := 0
	for _, r := range runtimes {
		if r.Status == "Active" {
			active++
		}
	}
	if active > 1 {
		t.Fatalf("expected at most 1 active Java runtime, got %d: %+v", active, runtimes)
	}
}
