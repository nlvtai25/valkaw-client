package main

import (
	"embed"

	"valkaw-launcher/core"

	"github.com/wailsapp/wails/v2"
	"github.com/wailsapp/wails/v2/pkg/options"
	"github.com/wailsapp/wails/v2/pkg/options/assetserver"
	"github.com/wailsapp/wails/v2/pkg/options/linux"
)

//go:embed all:frontend/dist
var assets embed.FS

// launcherVersion follows the repository release tags, so the Linux and Windows
// launchers update from the same numbers.
const launcherVersion = "v1.0.10"

func main() {
	app := core.NewApp(launcherVersion)

	err := wails.Run(&options.App{
		Title:  "Valkaw Launcher " + launcherVersion,
		Width:  1600,
		Height: 900,
		// The layout is designed for one fixed frame, so resize is disabled and
		// the frontend measures the Saturn scene a single time instead of on
		// every resize event.
		DisableResize: true,
		AssetServer: &assetserver.Options{
			Assets: assets,
		},
		BackgroundColour: &options.RGBA{R: 10, G: 9, B: 7, A: 1},
		Linux: &linux.Options{
			Icon:        core.AppIcon(),
			ProgramName: "valkaw-launcher",
			Messages:    linux.DefaultMessages(),
		},
		OnStartup: app.Startup,
		Bind: []interface{}{
			app,
		},
	})

	if err != nil {
		println("Error:", err.Error())
	}
}
