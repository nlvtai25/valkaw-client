//go:build !windows

package core

import (
	"os"
	"os/exec"
	"strconv"
	"strings"
)

// applyGpuPreference is a no-op outside Windows: Linux picks the GPU through
// DRI_PRIME or VK_ICD_FILENAMES at launch time.
func applyGpuPreference(string, int) error { return nil }

func hideWindow(*exec.Cmd) {}

// systemMemoryMB returns total physical RAM in MiB by reading /proc/meminfo.
func systemMemoryMB() int {
	data, err := os.ReadFile("/proc/meminfo")
	if err != nil {
		return 8192
	}
	for _, line := range strings.Split(string(data), "\n") {
		if strings.HasPrefix(line, "MemTotal:") {
			fields := strings.Fields(line)
			if len(fields) >= 2 {
				if kb, err := strconv.ParseInt(fields[1], 10, 64); err == nil && kb > 0 {
					return int(kb / 1024)
				}
			}
			break
		}
	}
	return 8192
}
