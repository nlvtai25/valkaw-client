# Valkaw Client & Launcher — Báo cáo Kỹ thuật

> Ngôn ngữ: Tiếng Việt · Bản tiếng Anh: `docs/valkaw_truth_report_en.md`
>
> Báo cáo này mô tả cấu trúc thật, logic build và các bước clone/rebuild có
> thể tái lập của kho `Documents/MinecraftClient` (remote
> `nlvtai25/valkaw-client`). Dựa trên cây mã nguồn tại commit mới nhất
> (`7df523a`).

---

## 1. Kho này là gì

Valkaw là **client chất lượng cuộc sống (QoL) cho Minecraft, dựng trên
Fabric**, kèm **launcher desktop viết bằng Go + Wails** cho Linux và Windows.

- Client = chỉ gồm module **HUD / hiệu năng / tiện ích**. Không cheat.
- Launcher = chọn renderer, cài profile, tải đúng jar client, tự cài JRE nếu
  thiếu và khởi động game. **Hoạt động offline được.**
- Hỗ trợ **4 phiên bản Minecraft**: `1.21.11`, `26.1.2`, `26.2`, `26.3`.
- Hỗ trợ **2 profile renderer**:
  | Profile | Renderer | Phiên bản có |
  | --- | --- | --- |
  | Sodium | OpenGL | 1.21.11, 26.1.2, 26.2, 26.3 |
  | VulkanMod | Vulkan | 1.21.11, 26.1.2, 26.2 |

**Giấy phép:** Apache 2.0 · **Bản quyền:** © 2026 Confiac1563.

---

## 2. Cấu trúc kho

```
MinecraftClient/
├── AGENTS.md                 # Quy tắc làm việc của maintainer (quan trọng nhất)
├── HANDOFF.md                # Nhật ký thay đổi / bàn giao
├── README.md                 # Readme công khai
├── CODE_OF_CONDUCT.md
├── LICENSE                   # Apache 2.0
├── .gitignore
├── .github/                  # Cấu hình GitHub / workflows
├── valkaw-client/            # SYMLINK → 1.21.11/valkaw-client (cây mặc định)
│
├── 1.21.11/
│   ├── README.md
│   └── valkaw-client/        # Mã nguồn mod Fabric cho 1.21.11 (Loom + remapJar)
├── 26.1.2/
│   ├── README.md
│   └── valkaw-client/        # Nguồn cho 26.1.2 (biên dịch trực tiếp, không remap)
├── 26.2/
│   ├── README.md
│   ├── PORTING_26.2.md
│   └── valkaw-client/        # Nguồn cho 26.2 (HUD split, render-state model)
├── 26.3/
│   ├── README.md
│   └── valkaw-client/        # Nguồn cho 26.3 (chỉ sodium, lớp cửa sổ SDL3)
│
├── valkaw-launcher/          # Launcher Linux (Go + Wails)
├── valkaw-launcher-win/      # Vỏ launcher Windows (cross-compile từ Linux)
├── scripts/
│   ├── build-all.sh          # Điểm vào build mọi thứ
│   ├── build-version.sh      # Build 1 snapshot / 1 profile
│   ├── release.sh            # Phát hành phiên bản mới
│   └── run-client.py         # Trợ lý dev để chạy client
├── version/                  # Jar client đã build: valkaw-<profile>-<mc-ver>-<client-ver>.jar
├── version-beta/             # Jar beta (tự tăng patch)
├── assets/
│   └── downloads/            # Binary launcher đã build + latest.json
├── Website/                  # Site Vue + Vite, deploy lên GitHub Pages
└── docs/                     # Tài liệu trong repo (MODRINTH_MODE.md, PLAN.md, ...)
```

### Quy ước đặt tên snapshot
- Mỗi thư mục cấp 1 mang tên một phiên bản Minecraft và chứa một cây
  `valkaw-client/` đầy đủ cho phiên bản đó.
- `valkaw-client` ở gốc là **symlink** vào `1.21.11/valkaw-client` để IDE và
  script có một đường dẫn ổn định duy nhất.

---

## 3. Client: khác biệt giữa các phiên bản

Cả 4 snapshot dùng chung bố cục package
(`com.valkaw.client.{gui,hud,module,mixin,...}`) nhưng khác nhau ở cách
thích ứng API. Nguồn sự thật của từng bản: `AGENTS.md` và
`<ver>/README.md`.

| Phiên bản | Kiểu biên dịch | Profile | Điểm API đáng chú ý |
| --- | --- | --- | --- |
| 1.21.11 | Loom + `remapJar` (mapping Mojang) | sodium, vulkan | Bản gốc. Fabric API 0.141.6, Java 21. |
| 26.1.2 | Biên dịch jar trực tiếp (không remap) | sodium, vulkan | Vẫn còn một class `Gui`. `mc.screen` / `mc.setScreen`. `thickness` của block-outline vô hiệu. 25 mixin đã verify bằng `javap`. |
| 26.2 | Biên dịch jar trực tiếp | sodium, vulkan | HUD split (`mc.gui.hud`), render-state model, `GuiGraphicsExtractor`, `KeyMapping` accessor. VulkanMod dev build nằm trong `libs/`. |
| 26.3 | Biên dịch jar trực tiếp | **chỉ sodium** | GLFW → SDL3 (scancode SDL). `ItemInHandRenderer` → `FirstPersonHandsAndItemsRenderer`. Config cũ từ 1.21.11/26.2 sẽ trỏ sai phím. |

**Mod lồng (đóng gói vào jar client):**
- Sodium: ~22 jar lồng lúc runtime (`Loading 129 mods` trên 1.21.11).
- Vulkan: ~14 jar lồng (`Loading 111 mods`).
- Jar nguồn nằm trong `<ver>/valkaw-client/libs/` và được commit.
- Lý do (từ `AGENTS.md`): Loom `include files(...)` báo lỗi
  *"Attempted to nest artifact … not a module component"* và metadata
  Modrinth của `entityculling` sai, nên `build.gradle` có bước `doLast` tự
  viết lại zip và append từng jar vào `META-INF/jars/`.

---

## 4. Kiến trúc Launcher

Toàn bộ logic dùng chung nằm ở `valkaw-launcher/core/` (Go package `core`).
`valkaw-launcher/main.go` và `valkaw-launcher-win/main.go` chỉ là vỏ Wails
gọi `core.NewApp(version)`.

| File | Vai trò (ước lượng dòng) |
| --- | --- |
| `core/app.go` | Các method App bind với Wails (~640) |
| `core/install.go` | Pipeline cài đặt, JVM flags, `CheckRequirements`, `InstallJava` (~1800) |
| `core/instances.go` | Quản lý profile / instance (~720) |
| `core/instances_launch.go` | Luồng launch, chọn Java theo version (~800) |
| `core/artifact.go` | Tìm jar trong `version/` (~220) |
| `core/bundled.go` | Vetting jar offline / đóng gói sẵn (~400) |
| `core/modrinth.go` | Search/versions Modrinth, quét xung đột (~455) |
| `core/gpu.go` | Kiểm tra driver GL (~205) |
| `core/vulkan.go` / `vulkan_windows.go` / `vulkan_other.go` | Cổng Vulkan 1.3 |
| `core/offline.go` | `InstallOffline` (vet jar do user chọn rồi cài) |
| `core/crash.go` | Thu thập crash log |
| `core/icon.go` | `AppIcon()` cho icon cửa sổ |

**Frontend:** một app Vue/Vite duy nhất trong `valkaw-launcher/frontend/`.
Vỏ Windows tái dùng đúng frontend đó; `valkaw-launcher-win/build.sh` copy
`frontend/dist` sang rồi chạy `wails build -platform windows/amd64`.

**Khác biệt theo nền tảng:**
- `valkaw-launcher-win/webview2.go` đóng gói `MicrosoftEdgeWebView2Setup.exe`
  và cài WebView2 silently nếu máy chưa có (per-user).
- Windows dùng `javaw.exe` (subsystem GUI) thay vì `java.exe`.
- GPU preference ghi vào
  `HKCU\Software\Microsoft\DirectX\UserGpuPreferences` qua `reg.exe`
  (không thêm dependency).

**Bố cục dữ liệu người dùng (cả 2 OS):**
```
~/.valkaw/
├── launcher/config.json       # Cấu hình launcher
├── launcher/clients/<mc>/<profile>-<client-ver>.jar   # Cache jar client
├── jre/<jdk-version>/         # Temurin JRE do launcher tải
└── minecraft/                 # gameDir mặc định (assets, libraries, versions, gl/, vk/)
```

**Luồng cập nhật:**
- `CheckUpdate` dùng GitHub API (tần suất thấp, chấp nhận 403).
- Binary launcher mới lấy từ `assets/downloads/` theo dõi trong repo bằng
  `latest.json`.
- Windows dùng `update.bat` (`ping` chờ → `move /y` → `start`) vì Windows
  khoá file exe đang chạy.

**JVM flags (G1GC đã tune, trong `install.go`):**
```
-Xms<mem>M -Xmx<mem>M
-XX:+UnlockExperimentalVMOptions   # bắt buộc, thiếu là JVM chết
-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=50
-XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40
-XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5
-XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15
-XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5
-XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1
```

---

## 5. Script build & release

| Script | Mục đích |
| --- | --- |
| `scripts/build-all.sh` | Build mọi snapshot client + cả 2 launcher. Flag: `--clients`, `--launchers`. |
| `scripts/build-version.sh <ver> [--profiles all]` | Build một snapshot. Tự phát hiện `remapJar` hay `jar` qua plugin id `fabric-loom-remap`. |
| `scripts/release.sh` | Phát hành phiên bản mới (chấp nhận version 4 phần như `1.0.9.1`). |
| `scripts/run-client.py` | Trợ lý dev để chạy client đã build. |

Tên output: `version/valkaw-<profile>-<mc-ver>-<client-ver>.jar`,
ví dụ `valkaw-sodium-1.21.11-1.0.8.jar`. Launcher đọc trực tiếp `version/`
(xem `core/artifact.go`), nên build xong là chơi được ngay, không cần
GitHub Releases.

`version-beta/` dùng version client 4 phần (`1.x.x.<n>`) và mỗi lần thêm
beta mới **bắt buộc** phải tăng `<n>`.

---

## 6. Rebuild từ bản clone mới

### 6.1 Yêu cầu
- **Java 21** (Temurin hoặc tương đương) cho client.
- **Go 1.20+** và `wails` v2.17.1 cho launcher.
  `go install github.com/wailsapp/wails/v2/cmd/wails@v2.17.1`.
- **Node.js + npm** cho frontend launcher và Website.
- **Thư viện build Linux:** `webkit2gtk-4.1`, `gtk3`, `pkgconf`, `gcc`.
  Launcher phải build với tag Wails `webkit2_41` (đã có sẵn trong `build.sh`).

### 6.2 Clone
```bash
git clone https://github.com/nlvtai25/valkaw-client.git MinecraftClient
cd MinecraftClient
```

### 6.3 Build tất cả
```bash
./scripts/build-all.sh            # mọi snapshot client + cả 2 launcher
# hoặc
./scripts/build-all.sh --clients  # chỉ jar client
./scripts/build-all.sh --launchers
```

### 6.4 Build một snapshot
```bash
./scripts/build-version.sh 1.21.11 --profiles all   # sodium + vulkan
./scripts/build-version.sh 26.3                     # chỉ sodium (26.3 không có vulkan)
```
Artifact rơi vào `version/` với tên chuẩn. Launcher dùng được ngay.

### 6.5 Build launcher Linux
```bash
cd valkaw-launcher
go test ./... && go vet ./...
./build.sh                         # wails build -tags webkit2_41
```

### 6.6 Cross-build launcher Windows (từ Linux)
```bash
cd valkaw-launcher-win
./build.sh                         # chạy wails build -platform windows/amd64 -skipbindings
```
Ghi chú từ `AGENTS.md`:
- `-skipbindings` là bắt buộc vì bộ sinh binding của Wails chạy theo `GOOS`
  của host (Linux) và sẽ fail với các hàm `//go:build windows` trong
  `main.go`. Binding dùng chung sinh từ bản Linux dùng lại được.
- `valkaw-launcher-win/go.mod` có
  `replace valkaw-launcher => ../valkaw-launcher`.
- Trên **máy Windows thật**: chạy `npm ci` trong `valkaw-launcher/frontend`
  (bản `node_modules` copy từ Linux sẽ fail `vite build`), rồi
  `wails build -platform windows/amd64`.

### 6.7 Build Website
```bash
cd Website
npm ci
npm run build
```
Mọi push chạm `Website/**` tự deploy GitHub Pages (xem `Website/README.md`).

---

## 7. Test & kiểm tra

- Unit test launcher: `cd valkaw-launcher && go test ./...`.
  Nếu đổi `HOME`, phải truyền kèm `GOMODCACHE` và `GOPATH` để tái dùng
  module cache.
- Kiểm tra tĩnh: `go vet ./...`.
- Client: không có test tự động; kiểm tra thủ công trong game.
  Lưu ý: game đang chạy giữ jar cũ — **thoát hẳn rồi mở lại** để thấy bản
  mới (`stat -c '%y' <jar>` so với `ps -o lstart= -p <java-pid>`).
- Kiểm tra một class đã biên dịch có thật sự chứa thay đổi:
  `unzip -p <jar> com/valkaw/client/gui/X.class > /tmp/x.class && javap -p -c /tmp/x.class`.

---

## 8. Rủi ro & khoảng trống đã biết

| # | Rủi ro / khoảng trống | Tác động | Nơi xem |
| --- | --- | --- | --- |
| 1 | `26.1.2` và `26.3` **chưa từng launch** trên máy thật; mới chỉ compile + (26.1.2) verify mixin. | Có thể lỗi UI / mixin lúc runtime. | `26.1.2/`, `26.3/`, `HANDOFF.md` mục "Việc còn lại". |
| 2 | **Launcher Windows chưa từng chạy trên Windows thật.** Chỉ verify qua cross-compile, `GOOS=windows go vet`, PE subsystem và chuỗi UI trong exe. WebView2 tự cài, check Vulkan, registry GPU, updater vẫn phải test thật. | Bug production trên Windows. | `valkaw-launcher-win/`, `HANDOFF.md`. |
| 3 | Luồng bấm nút "Install" trên GUI **chưa được test click** (môi trường Wayland native, không tự động click được). `ensureClientJar` + `installMods` đã có Go test. | Happy path từ UI chưa được kiểm chứng. | `core/install.go`, `core/install_test.go`. |
| 4 | `Launch()` cũ dùng Java 21 cho 26.x, gây lỗi "wrong JRE version". Đã sửa bằng `resolveJavaForVersion` (26.x → Java 25, 1.21.x → 21) nhưng vẫn còn rủi ro hồi quy. | Launch fail nếu thiếu đúng JRE. | `core/instances_launch.go`, `core/install.go`. |
| 5 | Config 26.3 từ 1.21.11/26.2 (`valkaw-client.json`) trỏ sai phím (scancode SDL khác). | Sai keybind sau khi nâng cấp. | `26.3/valkaw-client/src/.../keybinds`. |
| 6 | `ixeris` bị chặn trên 26.3 vì mixin đọc freed key buffer lúc đóng màn (IndexOutOfBoundsException). | Mod không cài được trên 26.3. | `core/modrinth.go`, `versionIncompatibleMods`. |
| 7 | `-XX:+UnlockExperimentalVMOptions` là bắt buộc. Bỏ nó JVM chết với `VM option 'G1NewSizePercent' is experimental`. | Launch hỏng nếu ai đó sửa flags. | `core/install.go`. |
| 8 | GitHub API không auth bị rate limit (60 req/h/IP); vì vậy bước tìm release mới nhất dùng redirect thay vì API. | 403 khi nhiều người dùng chung IP. | `core/artifact.go`, `AGENTS.md`. |
| 9 | Tuning G1GC khá mạnh, có thể OOM trên máy RAM thấp. | Crash trên cấu hình nhỏ. | `core/install.go`. |
| 10 | Contributors trên GitHub chỉ hiện `nlvtai25`; các commit có `OpenCode` không render. | Chỉ là thẩm mỹ. | Không sửa được bằng code. |

---

## 9. Checklist phát hành

1. Tăng version client patch (hoặc version beta 4 phần) trong
   `gradle.properties` của mọi snapshot.
2. Chạy `./scripts/build-all.sh` và xác nhận mọi snapshot build không có
   warning mới.
3. `cd valkaw-launcher && go test ./... && go vet ./... && ./build.sh`.
4. `cd ../valkaw-launcher-win && ./build.sh`.
5. Cập nhật `assets/downloads/latest.json` nếu binary launcher thay đổi.
6. Cập nhật số liệu Website
   (`Website/src/data/content.ts`, `FALLBACK_BUILDS` trong
   `Website/src/lib/launcher.ts`, chuỗi version ở Navbar/Features/Download,
   bộ đếm module ở STATS) rồi commit-push.
7. Publish release trên GitHub. Cập nhật release notes (repo không còn
   `CHANGELOG.md`) và, nếu trạng thái thay đổi, `HANDOFF.md`.
8. Nhắc người dùng: **thoát hẳn game rồi mở lại** để nhận jar mới.

---

## 10. Bảng thuật ngữ

| Thuật ngữ | Nghĩa |
| --- | --- |
| Snapshot | Một bản copy cây nguồn client theo từng phiên bản Minecraft. |
| Profile | Bộ renderer: `sodium` (OpenGL) hoặc `vulkan` (VulkanMod). |
| Nested jar | Jar mod được nhúng trong `META-INF/jars/` của jar client. |
| Remap | Bước của Loom chuyển tên Mojang-official cho 1.21.x. 26.x bỏ qua. |
| Instance | Một thư mục game theo profile trong `~/.valkaw/minecraft/{gl,vk}/`. |
| WebView2 | Runtime web của Microsoft Edge, dùng cho UI launcher Windows. |