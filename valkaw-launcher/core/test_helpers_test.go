package core

import "testing"

// setTempHome points the launcher's data directory (derived from the user's
// home) at a fresh temporary folder. On Windows os.UserHomeDir() reads
// %USERPROFILE%, not $HOME, so both variables must be set for a test to be
// isolated from the real ~/.valkaw cache.
func setTempHome(t *testing.T) string {
	t.Helper()
	dir := t.TempDir()
	t.Setenv("HOME", dir)
	t.Setenv("USERPROFILE", dir)
	return dir
}
