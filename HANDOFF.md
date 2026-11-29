# Valkaw Client v1.0.8 — Handoff

Ghi chú bàn giao: toàn bộ thay đổi đã làm cho client và launcher. Dùng khi cần tiếp tục công việc mà không có lịch sử chat.

## Trạng thái hiện tại

| Mục | Giá trị |
| --- | --- |
| Repo | https://github.com/nlvtai25/valkaw-client (public, branch `main`) |
| Commit mới nhất | `docs(website): publish client v1.0.8 downloads` (`33fd32c`, 2026-11-29) |
| Tag / Release | Chỉ Client có GitHub Release: `v1.0.8` — https://github.com/nlvtai25/valkaw-client/releases/tag/v1.0.8 · Launcher KHÔNG có Release (chỉ ở assets/downloads) |
| Version client | `1.0.8` (dùng chung cho mọi snapshot Minecraft) |
| Client artifacts | `version/valkaw-<profile>-<game-ver>-1.0.8.jar` — 7 file: sodium ×4 (1.21.11 / 26.1.2 / 26.2 / 26.3), vulkan ×3 (1.21.11 / 26.1.2 / 26.2) |
| Version launcher | `v1.0.9` (Linux và Windows dùng chung số) |
| Launcher binary | `assets/downloads/valkaw-launcher-v1.0.9-linux-amd64`, `assets/downloads/valkaw-launcher-win-v1.0.9-windows-amd64.exe` |
| Target game | Minecraft Java **1.21.11 / 26.1.2 / 26.2 / 26.3**, Fabric loader 0.20.1 |

## Cấu trúc repo

```
MinecraftClient/
├── 1.21.11/valkaw-client/      # snapshot client cho MC 1.21.11 (sodium + vulkan)
├── 26.1.2/valkaw-client/        # snapshot cho 26.1.2 (sodium + vulkan)
├── 26.2/valkaw-client/          # snapshot cho 26.2 (sodium + vulkan)
├── 26.3/valkaw-client/          # snapshot cho 26.3 (sodium-only — chưa có VulkanMod cho 26.3)
├── valkaw-client → 1.21.11/valkaw-client   # symlink, working tree chính
├── scripts/                      # build-all.sh, build-version.sh
├── version/                      # artifact jar chuẩn: valkaw-<profile>-<game-ver>-<client-ver>.jar
├── assets/downloads/             # binary launcher (Linux + Windows), latest.json
├── valkaw-launcher/              # launcher Linux (Go + Wails), core/ dùng chung
├── valkaw-launcher-win/          # vỏ Windows: main.go, icon, build.sh
└── Website/                      # marketing site (GitHub Pages)
```

Không publish (working notes, gitignored): `AGENTS.md`, `HANDOFF.md`, `docs/PLAN.md`, `graphify-out/`, .design-os/.

**Client đa phiên bản:** source snapshot theo từng phiên bản Minecraft, mỗi thư mục là một bản `valkaw-client/` độc lập. Phiên bản client (`1.0.8`) giống nhau ở mọi snapshot; version game nằm trong tên artifact. Chi tiết từng bản (API khác biệt, lệnh build, trạng thái) xem README trong từng snapshot: `1.21.11/README.md`, `26.1.2/README.md`, `26.2/README.md` (+ `26.2/PORTING_26.2.md`), `26.3/README.md`.

## Client — tính năng

Tiêu đề cửa sổ: `Valkaw <profile> v<version>` → `Valkaw Sodium v1.0.1` / `Valkaw Vulkan v1.0.1`.

### HUD (16 module)
ArmorHud, Combo, Coordinates, Cps, Crosshair, Fps, Keystrokes, PcInfo, Ping, PotionHud, ServerIp, SneakHud, Speed, SprintHud, Time, Tps.

- ArmorHud: **một module duy nhất**, chế độ Split là option bên trong Options.
- Coordinates: có toggle riêng `LAYOUT`, `DIMENSION`, `BIOME`, `DIRECTION` (mặc định SHOW hết).
- Mọi HUD module có `SIDE: LEFT/RIGHT` để bám mép trái/phải màn hình.
- HUD Editor mở bằng cách giữ `F6` (~0.3 s), kéo thả được, thả gần mép sẽ tự link trái/phải.

### Performance (5 module)
ClearFluids, Clouds, NoFog, Particles, RenderDistance.

### Utility (13 module)
BlockOutline, ChatTimestamps, CopyChat, CopyCoords, Freelook, Fullbright, NoBobbing, NoFire, NoHurtCam, NoPumpkin, ToggleSneak, ToggleSprint, Zoom.

- Freelook: giống Toggle Perspective nhưng camera xoay tự do, hướng nhân vật không đổi. Options: `WHEN PRESSING` = THIRD-PERSON BACK / THIRD-PERSON FRONT, `MODE` = TOGGLE / PRESSING (giữ phím).
- Ẩn panel TEXT STYLE (không có option màu/prefix) cho: Freelook, Copy Chat, Chat Timestamps, No Bobbing, No Hurt Cam, Copy Coords, No Fire, Clear Water/Lava, No Pumpkin, Zoom, Toggle Sprint, Toggle Sneak. Panel options của các module này rộng hết bề ngang.

### Tính năng khác
- **Main menu sci-fi** tự viết, không dùng mod thay thế.
- **Custom Symbols panel** trong chat (bấm / hoặc T): tab ngang 44×14 nằm ngay trên thanh chat, icon ✦, hover hiện tooltip "Custom Symbols". Hai tab con:
  - Symbols: 2278 ký tự Unicode (17 block), grid 10×10, scroll 3 hàng/lần.
  - Color: 16 mã &0–&f kèm swatch màu, và 6 format (&k &l &m &n &o &r) kèm preview "Sample" để thấy hiệu ứng.
  - Click là chèn vào ô chat tại con trỏ qua screen.insertText(text, false).
- **Crosshair Editor**: lưới pixel 15×15, ô bật có viền trắng cho dễ nhìn, nút CLEAR / CANCEL / SAVE.

## Client — sửa lỗi đáng nhớ

**Flicker main menu trên Vulkan (Beryl).**
Nguyên nhân: main menu là màn duy nhất dùng nhiều lớp nền alpha + sao nhấp nháy alpha mỗi frame; shader pass của Beryl blend mấy quad đó sai nên frame sáng/tối xen kẽ. Cách sửa **không tắt Beryl**: `ValkawMainMenu` kiểm tra `FabricLoader.isModLoaded("beryl")`, nếu có thì dùng nhánh render **opaque hoàn toàn** (gradient không alpha, sao tĩnh, panel/nút màu đục). Đã test 12 frame liên tiếp, độ sáng ổn định.

**Click lệch dòng trong Options.**
Danh sách vẽ và danh sách click lệch nhau 1 dòng (lúc vẽ thiếu `SIDE`). Sửa bằng cách dùng **chung một list** cho cả vẽ và click.

**Grid line lạ dưới footer menu chỉ có ở Vulkan.**
Do vòng lặp vẽ 4 đường ngang nằm trong nhánh Beryl. Đã bỏ hẳn, footer giờ một đường đục duy nhất, hai profile giống nhau.

## Client — tối ưu hiệu năng

**HUD hot spots (đã dọn, ~40 dòng):**
- `HudRenderer.layout()`: bỏ `new ArrayList<>()` mỗi frame → dùng pool `COLUMNS` + biến `used`; comparator thành hằng `BY_X_Y` / `BY_Y`.
- `Hud.width()`: cache width theo font, map tối đa 256 entry, reset khi đổi font.
- `Hud.component()`: bỏ `root.getString()` chỉ để test rỗng, dùng cờ `any`.
- `ArmorHudModule`: dùng lại mảng `ItemStack[4]` thay vì cấp phát mỗi frame.
- `PcInfoModule`: resolve đường dẫn sysfs GPU **một lần**, không `Files.list("/sys/class/drm")` mỗi 500 ms.

**Mod lồng trong jar (jar-in-jar).**
`valkawclient.jar` giờ chứa sẵn cả mod phụ, không cần thả file lẻ vào `mods/`.

| Profile | Mod lồng thêm |
| --- | --- |
| Sodium | entityculling, greedy-meshing, lambdynamiclights, sodiumfpscapfix |
| Vulkan | greedy-meshing, lambdynamiclights, ImmediatelyFast |

- Sodium: **22 nested jar**, runtime `Loading 129 mods` (1.21.11).
- Vulkan: **14 nested jar**, runtime `Loading 111 mods` (1.21.11).
- File nguồn nằm ở `valkaw-client/libs/` (5 file, ~4.1 MB, có commit vào repo).

Lý do phải tự đóng gói: Loom `include files(...)` báo `Attempted to nest artifact ... which is not a module component and has no capabilities`; còn `maven.modrinth:entityculling:1.11.3` trên Maven có metadata sai (`minecraft: 1.19.4`). Nên `build.gradle` có `doLast` tự viết lại zip: chép toàn bộ entry qua, sửa `fabric.mod.json` thêm đường dẫn vào mảng `jars`, rồi append từng jar vào `META-INF/jars/`.

**Greedy Meshing.**
Bản dùng đúng là project `greedy-meshing-mod` (id `yOnoFrVo`), **không phải** `greedy-meshing` (id `zxS4Jf8h` — bản này chỉ có mixin Sodium, không có Vulkan). Bản 0.6.1 có `greedy_meshing.vulkan.mixins.json` trỏ vào `BuildTask`, `ChunkTask`, `SPIRVUtils` của VulkanMod 0.6.8 — đã kiểm tra cả 3 class tồn tại.

**Kết quả đo:** cả hai profile cho FPS trung bình như nhau (200–300), nhưng Vulkan cảm giác mượt hơn.

## Client — port đa phiên bản (sau v1.0.6)

Repo đã restructure thành **per-version snapshots** (xem phần cấu trúc). Điểm chính của từng bản:

- **1.21.11** — bản gốc, Loom + `remapJar`, mappings Mojang official, Fabric API 0.141.6, Java 21.
- **26.1.2** — port từ cây 26.2. API khác 26.2 ở chỗ chưa split HUD: vẫn `Gui` (một class) thay vì `Hud`; `mc.screen` / `mc.setScreen(...)`; `renderHitOutline` không có tham số width (option `thickness` của block-outline vô hiệu trên bản này). 25 mixin đã verify bằng `javap`, 0 lệch.
- **26.2** — port đầy đủ: HUD split (`mc.gui.hud`), render-state model, `GuiGraphicsExtractor`, `KeyMapping` accessor. Bỏ stale `yarn_mappings`. VulkanMod dev build trong `libs/`. Xem `26.2/PORTING_26.2.md`.
- **26.3** — port từ 26.2, **sodium-only**. Chuyển window layer GLFW → SDL3 (`org.lwjgl.glfw` biến mất; `SDL2Handler`). Key codes đổi sang SDL scancodes (`KEY_ESCAPE=41`, `KEY_SPACE=44`, `KEY_F6=63`) — config `valkaw-client.json` cũ từ 1.21.11/26.2 sẽ trỏ sai phím. `ItemInHandRenderer` → `FirstPersonHandsAndItemsRenderer`; `ScreenEffectRenderer` đọc `PlayerRenderState`.

Cả 4 bản đều build & package được (sodium: 33 mod lồng trên 26.x; vulkan 26.1.2: 26). **26.1.2 và 26.3 chưa từng launch thực tế** — mới chỉ compile/package + verify mixin (26.1.2) hoặc code (26.3).

## Launcher

**Version-aware (mới, sau v1.0.9):**
- Selector game version: `baseVersions = ["1.21.11", "26.1.2", "26.2"]`, default `1.21.11`; `26.3` và các bản khác được thêm vào khi có jar trong `version/` (`builtGameVersions()`).
- `supportedProfiles(gameVersion)` trả profile khả dụng theo version (vd 26.3 chỉ `gl`); UI ẩn profile pill không có build (chỉ có `gl`).
- `ensureClientJar(gameVersion, profile)` tải jar client **theo game version** từ release, cache ở `~/.valkaw/launcher/clients/<mc-version>/<profile>-<client-ver>.jar`; legacy <profile>.jar bị xoá khi cài mới.
- Đọc `version/` local trước (findSourceClientJar → installLocalClientJar): build xong là chạy được ngay, không cần release. `VALKAW_VERSION_DIR` env ghi đè toàn bộ đường tìm.
- `InstallOffline(profile)`: chọn file jar do user cung cấp, **vetting** trước khi copy vào cache (id `fabric.mod.json` phải là `valkawclient`, đúng game version, quét dấu hiệu tamper/virus), sau đó chạy `installPipeline`.
- `ScanConflictMods()`: quét mod trùng lồng trong profile; `DownloadResource` chặn mod đã bundled và mod **không tương thích theo version** (`versionIncompatibleMods`: `ixeris` bị chặn trên 26.3 — mixin đọc freed key buffer khi đóng màn load → IndexOutOfBoundsException).
- Modrinth search/versions lọc theo game version đang chọn.

**JVM flags** (`install.go`) — G1GC tuned:
```
-Xms<mem>M -Xmx<mem>M
-XX:+UnlockExperimentalVMOptions
-XX:+UseG1GC -XX:+ParallelRefProcEnabled
-XX:MaxGCPauseMillis=50 -XX:+AlwaysPreTouch
-XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40
-XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20
-XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4
-XX:InitiatingHeapOccupancyPercent=15
-XX:G1MixedGCLiveThresholdPercent=90
-XX:G1RSetUpdatingPauseTimePercent=5
-XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1
```
Flag `-XX:+UnlockExperimentalVMOptions` là **bắt buộc**, thiếu là JVM chết ngay: `VM option 'G1NewSizePercent' is experimental`.

**Không còn nhúng jar client** (62 MB → 11 MB):
- Xoá `//go:embed assets/clients/*/*.jar` và `embed.FS`.
- Launcher đọc tag mới nhất từ redirect của `https://github.com/nlvtai25/valkaw-client/releases/latest` (302 → /releases/tag/v1.0.1, bỏ tiền tố `v`), rồi tải `.../releases/latest/download/valkawclient-<client-version>-<profile>.jar`. Không còn `clientVersion` hard-code trong Go.
- Cố tình **không dùng GitHub REST API** cho bước này: API không auth bị `HTTP 403` rate limit 60 req/giờ/IP. Cả redirect `releases/latest` và URL tĩnh `releases/latest/download/...` đều không bị giới hạn.
- `CheckUpdate` / `InstallUpdate` vẫn dùng API (hành động tự nguyện, tần suất thấp) — vẫn có thể 403 nếu IP chung.
- `InstallUpdate` lấy binary từ `assets/downloads/valkaw-launcher-<tag>-linux-amd64` trong repo, không tìm asset trong Release nữa (asset đó đã bị xoá).

**Cấu hình:** mọi thứ launcher tạo ra nằm trong `~/.valkaw` (`%USERPROFILE%.valkaw` trên Windows), áp dụng cho cả Linux:
- `~/.valkaw/launcher/config.json` — cấu hình; cache jar client ở `~/.valkaw/launcher/clients/<mc-version>/<profile>.jar`.
- `~/.valkaw/jre/<jdk-…>` — Java do launcher tự tải.
- `~/.valkaw/minecraft` — `gameDir` mặc định (assets, libraries, versions, `gl/`, `vk/`).

`migrateLayout()` chuyển dữ liệu cũ `~/.valkaw-launcher` sang `~/.valkaw/launcher` (và `java/` sang `~/.valkaw/jre`) một lần lúc `Startup`; `adoptGameDir()` dời game files từ `~/.valkaw` sang `~/.valkaw/minecraft` nếu config còn trỏ vào thư mục gốc cũ. `javaPath` trỏ tới file không còn tồn tại thì reset về `java`. Mặc định `memoryMB 4096`, `profile gl`, `afterRun hide` (`appear` trên Windows), `autoUpdate true`.

**Popup kiểm tra điều kiện (v1.0.2):**
- `CheckRequirements()` trong `install.go` trả `Prereq{java, javaText, files, filesText, graphics, graphicsApi, graphicsText, ready}`. `ready = java && files` — thiếu driver **không** chặn chơi.
- `InstallJava()` tải Temurin JRE 21 từ `api.adoptium.net/v3/binary/latest/21/ga/<os>/<arch>/jre/hotspot/normal/eclipse`, giải nén vào `~/.valkaw/jre`, tìm `*/bin/java` (Linux/macOS) hoặc `*/bin/java.exe` (Windows), kiểm tra major ≥ 21 rồi ghi vào `javaPath`.
- `findJava` quét thêm thư mục JRE do launcher tự cài, nên lần sau không tải lại.
- Luồng legacy `Launch()` giờ dùng `resolveJavaForVersion(gameVersion)` (giống `resolveJavaForInstance`): chọn Temurin đúng major theo version (26.x cần Java 25, 1.21.x cần 21), tự tải nếu thiếu, rồi mới fallback về Java ≥ yêu cầu. Trước đây chỉ dùng Java 21 nên chạy 26.x báo lỗi JRE.
- `graphicsState(profile)` ở `gpu.go`: profile `gl` kiểm `libGL.so.1`; profile `vk` gọi `checkVulkan()` (xem mục Vulkan bên dưới) nên thông báo có cả tên GPU, phiên bản Vulkan và cách xử lý.
- Popup (`#prereqModal`) chỉ tự mở khi thiếu Java hoặc game files. Thiếu driver thì chỉ hiện khi bấm Play lần đầu, nút đổi thành `Continue anyway`, và không hỏi lại trong phiên đó.

**Vulkan gate (profile `vk`):**
- `checkVulkan()` (`core/vulkan.go`) trả `VulkanCheck{supported, loader, verified, device, apiVersion, driverVersion, reason, fix, fixText, driverUrl, summary}` và yêu cầu **Vulkan 1.3**.
- Windows: `core/vulkan_windows.go` nạp `vulkan-1.dll` bằng `syscall.NewLazyDLL` rồi gọi `vkCreateInstance` / `vkEnumeratePhysicalDevices` / `vkGetPhysicalDeviceProperties` qua buffer byte với offset cố định — không cgo, không phụ thuộc padding struct của Go.
- Linux/macOS: `core/vulkan_other.go` kiểm ICD; có `vulkaninfo` thì đọc `--summary`, không có thì coi như đạt (`verified=false`) và không chặn.
- Phân loại `fix`: `install-driver` (không thấy loader) → cài driver; `update-driver` (GPU thuộc dòng lên được 1.3 nhưng driver báo thấp hơn) → cập nhật driver; `upgrade-gpu` (dòng GPU không lên được 1.3) → không chơi được bằng Vulkan, gợi ý Sodium hoặc card hỗ trợ Vulkan 1.3.
- Chặn 2 lớp: `Launch()` trả lỗi khi `profile == vk` mà `!supported`; frontend gọi `CheckVulkan()` ngay khi bấm card Vulkan, không đạt thì trả radio về profile cũ và mở `#vkModal` (lý do, GPU/Vulkan/driver, nút tải driver theo hãng, nút chuyển sang Sodium). Bấm Play với profile `vk` cũng kiểm lại.

**Bản Windows (v1.0.2):**
- Kiến trúc: `valkaw-launcher/core/` là package `core` dùng chung toàn bộ logic (Config, App, tải/cài game, Java, GPU, update). `valkaw-launcher/main.go` và `valkaw-launcher-win/main.go` chỉ là vỏ Wails; số version truyền vào `core.NewApp(version)`.
- Frontend chỉ có một bản: `valkaw-launcher/frontend`. `valkaw-launcher-win/build.sh` build ở đó, copy `dist` sang rồi mới `wails build -platform windows/amd64`. Không có bản sao HTML/CSS/JS. Giao diện tự đổi theo `cfg.platform`: Windows hiện ô GPU preference (Auto / Power saving / High performance), Linux hiện danh sách GPU như cũ.
- `valkaw-launcher-win/go.mod` riêng: `require valkaw-launcher v0.0.0` + `replace valkaw-launcher => ../valkaw-launcher`. Wails bắt buộc có `go.mod` trong thư mục project (thiếu là `no go.mod file found`).
- Chạy game bằng `javaw.exe` (cùng thư mục với `java.exe`): `java.exe` là console app, chạy từ app GUI sẽ bật cửa sổ đen bên cạnh game. Linux vẫn dùng `java` và nối stdout/stderr.
- `SetGpuPreference(pref)`: 0 xoá, 1 `GpuPreference=1;`, 2 `GpuPreference=2;` ghi vào `HKCUSoftwareMicrosoftDirectXUserGpuPreferences`, key là đường dẫn `javaw.exe`. Áp lại mỗi lần `Launch` khi `gpuPref != 0` để không mất khi Java đổi đường dẫn. Dùng `reg.exe`, không thêm dependency.
- Auto-update: `InstallUpdate` tải `assets/downloads/valkaw-launcher-win-<tag>-windows-amd64.exe` rồi giao cho `exe.update.bat` (`ping -n 4` chờ process thoát → `move /y` → `start`), vì Windows khoá file exe đang chạy. Script chạy ẩn (`SysProcAttr.HideWindow`).
- `updatePrefix()`: Windows chỉ nhận release có asset bắt đầu bằng `valkaw-launcher-win-`; Linux giữ `releases/latest`. Release không có file Windows thì bản Windows báo "up to date" thay vì tải nhầm.
- Build từ Linux, không cần Windows hay mingw: `wails build -platform windows/amd64` ra PE32+ GUI (subsystem 2). Icon sinh từ `build/appicon.png` thành `build/windows/icon.ico` + .syso lúc build.
- WebView2: `valkaw-launcher-win/webview2.go` nhúng `MicrosoftEdgeWebView2Setup.exe` (~1.9 MB, `build.sh` tải về `webview2/`, đã gitignore) rồi chạy /silent /install khi máy chưa có runtime (kiểm registry `EdgeUpdateClients{F3017226-…}` + thư mục `EdgeWebView2Application`). Cài per-user, không cần admin; lỗi thì hiện `MessageBoxW` kèm link tải.
- **Chưa chạy thử trên Windows.** Đã kiểm: biên dịch, `GOOS=windows go vet`, PE header subsystem = GUI, chuỗi UI có trong exe. Còn phải thử trên máy thật: WebView2 (cả nhánh tự cài), `CheckVulkan` với driver thật, cài Java, registry GPU, updater.

## Build & deploy

Client:
```bash
# Mọi snapshot + cả 2 launcher
./scripts/build-all.sh
# Một snapshot: 1.21.x dùng remapJar, 26.x dùng jar (tự phát hiện)
./scripts/build-version.sh 1.21.11 --profiles all
./scripts/build-version.sh 26.3
```
Artifact rơi vào `version/valkaw-<profile>-<game-ver>-<client-ver>.jar`; launcher đọc trực tiếp thư mục này nên chạy được ngay sau build.

Launcher:
```bash
cd valkaw-launcher
PATH=$HOME/go/bin:$PATH go test ./... && go vet ./...
PATH=$HOME/go/bin:$PATH ./build.sh        # wails build -tags webkit2_41
cd ../valkaw-launcher-win
PATH=$HOME/go/bin:$PATH ./build.sh        # .exe, cross-compile từ Linux
```

Git (identity chưa cấu hình, phải truyền inline):
```bash
git -c user.name=nlvtai25 -c user.email=nlvtai25@users.noreply.github.com commit -am "..."
git -c credential.helper='!/home/itzzparsher/.local/bin/gh auth git-credential' push origin main
```

## Việc còn lại / khoảng trống

1. ~~**`version/README.md` còn thiếu**~~ — **đã tạo** (grammar đặt tên artifact + thứ tự tìm, vẫn còn trong git HEAD).
2. **Contributors chỉ hiện `nlvtai25`.** Các commit có `Co-authored-by: OpenCode <noreply@opencode.ai>` (5 commit) nhưng GitHub không có user nào tên OpenCode, và organization không hiện ở sidebar. Đây là hạn chế của GitHub, không sửa được bằng code.
3. **Release notes ghi launcher nằm trong repo** — nếu sau này muốn đẩy launcher lên Release thì phải sửa lại README + notes và `InstallUpdate`.
4. **26.1.2 và 26.3 chưa launch thực tế** — mới chỉ compile/package (+ verify mixin cho 26.1.2). Cần thử trên máy thật trước khi coi là release.
5. **Chưa test luồng bấm Install trên GUI** (môi trường này là Wayland native, không tự động click được). Đã test `ensureClientJar` + `installMods` bằng Go test, cả hai pass.
6. **License đã điền** `Copyright 2026 Confiac1563` (mục placeholder trước đây đã xong).

## Bài học khi làm tiếp

- Sau mỗi lần build, **game đang chạy vẫn giữ jar cũ**. Phải thoát hẳn rồi mở lại mới thấy thay đổi UI. Kiểm tra: `stat -c '%y' ~/.valkaw/sodium/mods/valkawclient.jar` so với `ps -o lstart= -p <java pid>`.
- Kiểm tra hằng số Java thật sự đã vào jar: `unzip -p <jar> com/valkaw/client/gui/X.class > /tmp/x.class && javap -p -c /tmp/x.class | grep bipush`.
- **Không dùng input tự động** (XTEST/ydotool). Đã một lần click lạc vào cửa sổ browser của người dùng. Chỉ dùng `spectacle` để chụp và `wmctrl -lG` để xem.
- Không chạy `pkill -f '<pattern>'` khi chuỗi đó cũng xuất hiện trong chính command line — nó tự giết shell đang chạy.
- `go test` với `HOME=<thư mục khác>` sẽ tạo module cache mới trong HOME đó; phải truyền kèm `GOMODCACHE=$HOME/go/pkg/mod GOPATH=$HOME/go`.
- GitHub API không auth bị rate limit theo IP → dùng `gh api` thay `curl`.
- File >50 MB trong git sẽ bị GitHub cảnh báo (chặn cứng ở 100 MB). Hiện không còn file nào vượt ngưỡng.
- 26.x không có `remapJar`; build bằng `jar` (phát hiện qua `fabric-loom-remap` trong `build.gradle`). Test mixin trên 26.x phải verify bằng `javap` vì sai tên chỉ fail lúc class load.
