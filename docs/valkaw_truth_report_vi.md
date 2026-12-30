# Valkaw Client & Launcher — Báo cáo Kỹ thuật

> Tiếng Việt · English: `docs/valkaw_truth_report_en.md` · Phiên bản: Client `1.0.9.2`, Launcher `v1.0.10`

Valkaw là client Minecraft QoL (chỉ HUD / hiệu năng / tiện ích) dựng trên
Fabric, kèm launcher desktop viết bằng Go + Wails cho Linux và Windows.

**Giấy phép:** Apache 2.0 · **Bản quyền:** © 2026 Confiac1563

## Cấu trúc kho

```
MinecraftClient/
├── <version>/valkaw-client/   # Mã nguồn client theo từng phiên bản Minecraft
│   ├── 1.21.11/               # Loom + remapJar (mapping Mojang), sodium + vulkan
│   ├── 26.1.2/                # Biên dịch jar trực tiếp, sodium + vulkan
│   ├── 26.2/                  # Biên dịch jar trực tiếp, sodium + vulkan (HUD split)
│   └── 26.3/                  # Biên dịch jar trực tiếp, chỉ sodium (lớp cửa sổ SDL3)
├── valkaw-launcher/           # Launcher Linux: Go + Wails
│   ├── core/                  # Logic dùng chung (install, launch, GPU, cổng Vulkan, ...)
│   └── frontend/              # Một app Vue/Vite duy nhất, tái dùng cho vỏ Windows
├── valkaw-launcher-win/       # Vỏ Windows, cross-compile từ Linux
├── scripts/                   # build-all.sh, build-version.sh, release.sh, run-client.py
├── version/                   # Jar đã build: valkaw-<profile>-<mc-ver>-<client-ver>.jar
├── version-beta/              # Jar beta (tự tăng patch)
├── assets/downloads/          # Binary launcher + latest.json
├── Website/                   # Site React 19 + Vite, deploy lên GitHub Pages
└── docs/                      # Tài liệu trong repo + báo cáo này
```

`valkaw-client` ở gốc là symlink tới `1.21.11/valkaw-client`.

## So sánh nhanh các bản client

| Phiên bản | Kiểu biên dịch | Profile | API đáng chú ý |
| --- | --- | --- | --- |
| 1.21.11 | Loom + remapJar | sodium, vulkan | Bản gốc, Fabric API 0.141.6, Java 21 |
| 26.1.2 | Jar trực tiếp | sodium, vulkan | Một `Gui`, `mc.screen` |
| 26.2 | Jar trực tiếp | sodium, vulkan | HUD split (`mc.gui.hud`), render-state model |
| 26.3 | Jar trực tiếp | chỉ sodium | GLFW → SDL3, keybind theo scancode |

Mỗi jar đóng gói dependency thành nested jar trong `META-INF/jars/`
(khoảng 22 cho sodium, 14 cho vulkan). Bước `doLast` trong `build.gradle`
tự viết lại zip để làm điều này vì Loom `include files(...)` bị lỗi với
các artifact này.

## Kiến trúc Launcher

Toàn bộ logic dùng chung nằm ở `valkaw-launcher/core/` (package `core`);
cả hai file `main.go` chỉ là vỏ Wails gọi `core.NewApp(version)`.

Các file chính:
- `install.go` — pipeline cài đặt, JVM flags, `CheckRequirements`, `InstallJava`.
- `instances.go` + `instances_launch.go` — quản lý profile/instance và launch.
- `artifact.go` — tìm jar trong `version/`.
- `bundled.go` + `offline.go` — vetting cho jar offline / do user chọn.
- `modrinth.go` — search, versions, quét xung đột.
- `gpu.go` + `vulkan*.go` — kiểm tra driver GL và cổng Vulkan 1.3.

Dữ liệu người dùng nằm dưới `~/.valkaw/`:
```
~/.valkaw/
├── launcher/config.json                        # Cấu hình
├── launcher/clients/<mc>/<profile>-<client-ver>.jar
├── jre/<jdk-version>/                          # Temurin JRE do launcher tải
└── minecraft/                                  # gameDir mặc định
```

Launcher lấy jar client mới nhất từ redirect của
`https://github.com/nlvtai25/valkaw-client/releases/latest` (không dùng API
nên không bị rate-limit). Launcher tự cập nhật qua
`assets/downloads/latest.json`.

JVM flags (G1GC đã tune, `-XX:+UnlockExperimentalVMOptions` là bắt buộc)
được đặt trong `install.go`.

## Build

Yêu cầu: Java 21, Go 1.20+, Wails v2.17.1, Node.js + npm.
Thư viện build Linux: `webkit2gtk-4.1`, `gtk3`, `pkgconf`, `gcc`.

```bash
git clone https://github.com/nlvtai25/valkaw-client.git MinecraftClient
cd MinecraftClient

./scripts/build-all.sh                 # tất cả
./scripts/build-all.sh --clients       # chỉ jar client
./scripts/build-all.sh --launchers     # chỉ launcher
./scripts/build-version.sh 26.3        # một snapshot

# Launcher Linux
cd valkaw-launcher && go test ./... && go vet ./... && ./build.sh

# Launcher Windows (cross-compile từ Linux)
cd ../valkaw-launcher-win && ./build.sh

# Website
cd ../Website && npm ci && npm run build
```

Artifact rơi vào `version/` và launcher dùng được ngay, không cần GitHub
release.

## Rủi ro đã biết

- `26.1.2` và `26.3` chưa từng launch trên máy thật.
- Launcher Windows chưa từng chạy trên Windows thật; chỉ verify qua
  cross-compile và `GOOS=windows go vet`.
- Luồng bấm nút "Install" trên GUI chưa được test click.
- Config 26.3 từ 1.21.11/26.2 trỏ sai phím (scancode SDL).
- `ixeris` bị chặn trên 26.3 (mixin đọc freed key buffer).
- Tuning G1GC khá mạnh, có thể OOM trên máy RAM thấp.

## Checklist phát hành

1. Tăng version client trong `gradle.properties` của mọi snapshot.
2. `./scripts/build-all.sh` — xác nhận không có warning mới.
3. `cd valkaw-launcher && go test ./... && go vet ./... && ./build.sh`.
4. `cd ../valkaw-launcher-win && ./build.sh`.
5. Cập nhật `assets/downloads/latest.json` nếu binary launcher thay đổi.
6. Cập nhật số liệu Website và commit-push.
7. Publish release trên GitHub và cập nhật release notes.
8. Nhắc người dùng thoát hẳn game rồi mở lại để nhận jar mới.