# Valkaw Client / Valkaw Launcher — Plan (Historical v1 Draft)

> **Lưu ý:** Đây là bản kế hoạch ban đầu (chỉ nhắm `1.21.11`, trước khi tách snapshot `26.x`). Trạng thái hiện tại xem `HANDOFF.md` và `docs/valkaw_truth_report_vi.md`.
> - Đã chốt: **Wails (Go)**, **KHÔNG** module cheat/ghost, shader **tắt mặc định**, có **auto-update launcher**, artifact chuẩn `valkaw-<profile>-<game-ver>-<client-ver>.jar`.

## 1. Mục tiêu
- Client Minecraft Java **1.21.11**, mod loader **Fabric** (loader mới nhất, hiện 0.20.1 cho 1.21.11).
- Hai hồ sơ render: **OpenGL (Sodium)** và **Vulkan (VulkanMod)**, tối ưu và đồng bộ danh sách mod.
- Client PvP/Optimize nhẹ, UI sci-fi, cài đặt gọn.
- Launcher nhẹ, cross-platform, dễ thiết kế UI.

## 2. Fabric baseline
- Minecraft: 1.21.11
- Fabric Loader: 0.20.1 (latest stable)
- Fabric API: 0.141.4+1.21.11 (hoặc mới hơn)
- Java runtime: JDK 21 (client & dev)
- Loom (dev): 1.14

## 3. Mod tối ưu — danh sách đồng bộ

### 3.1 Dùng chung (cả GL & VK) — bắt buộc/nên có
| Mod | Vai trò |
|---|---|
| Fabric API | API nền |
| Lithium | Tối ưu logic game (server+client) |
| FerriteCore | Giảm RAM |
| Krypton | Tối ưu network |
| ModernFix | Nhiều micro-opt |
| EntityCulling | Ẩn entity ngoài tầm nhìn |
| ImmediatelyFast | Render HUD/GUI nhanh |
| DynamicFPS | Giảm FPS khi unfocus |
| C2ME | Chunk gen nhanh (tuỳ chọn) |
| MoreCulling | Culling block/entity |
| Bobby | Cache chunk (tùy server) |
| LambDynamicLights | Đèn động nhẹ |
| ModMenu | Menu mod |
| Cloth Config / YACL | UI config |
| Zoom (Ok Zoomer / Logical Zoom) | Zoom |
| Indium | Fabric rendering API compat |

### 3.2 Hồ sơ OpenGL (Sodium)
- Sodium (latest 0.8.x cho 1.21.11)
- Iris (shader, tuỳ chọn)
- Sodium Extra (tuỳ chọn)
- Reese's Sodium Options (UI Sodium)
- Continuity (connected textures, tuỳ chọn)

### 3.3 Hồ sơ Vulkan (VulkanMod)
- VulkanMod (hỗ trợ 1.21.9–1.21.11)
- Not Enough Vulkan (fork Sodium Extra cho VulkanMod)
- Beryl (shader support cho Vulkan, tuỳ chọn)
- VulkanMod Extra (nếu có)

### 3.4 Lưu ý đồng bộ
- **Không load Sodium và VulkanMod cùng lúc** (hai renderer). Tạo 2 profile riêng.
- Mod chung phải test với cả hai profile trước khi release.
- Config file tách theo profile (`config/gl/`, `config/vk/`).
- Shader **tắt mặc định** (Iris/Beryl không bật sẵn).
- Xuất **2 artifact riêng**: `valkaw-client-<ver>-gl.jar` (Sodium) và `valkaw-client-<ver>-vk.jar` (VulkanMod), không trộn.

## 4. Modules / features (chỉ HUD, Performance, Utility — KHÔNG cheat/hack)

### HUD
- ArmorHUD, ArrowHUD, PotionHUD, TargetHUD
- Keystrokes, CPS/FPS, Coordinates, Ping, TPS, Memory
- Minimap (không cave-mode), Crosshair custom, ServerIP
- HUD editor, layout profiles

### Performance
- FPS boost, chunk fade, entity limits
- Particle control, fog control, animation reduction
- Memory cleaner, dynamic FPS, VSync toggle
- LowFire, NoExplosionParticles (visual only)

### Utility (QoL, không ảnh hưởng gameplay)
- Zoom, Waypoints, ShulkerPreview, ItemPhysics
- BetterChat, InventoryTweaks (sắp xếp)
- ClickGUI, config profiles, keybinds, themes, notifications
- ToggleSprint, ToggleSneak (QoL)

### Loại bỏ có chủ đích
- Không AutoTotem, CrystalESP, HoleESP, PlayerESP, Tracers, XRay, Freecam, Macros, AutoGG, AimAssist, TriggerBot.

## 5. UI/UX thiết kế

### Main Menu (sci-fi, tự thiết kế)
- Nền: starfield + nebula nhẹ (particle ít, parallax)
- Panel phát sáng cyan/purple, font monospace
- Nút: Play / Mods / Settings / Quit, hover glow + sound nhẹ
- Giữ FPS: không animation nặng, lazy render

### Client Settings
- Sidebar tab: Video / Audio / Controls / PvP / HUD / Optimization / Profiles
- Search box lọc option
- Toggle/Slider/Dropdown + tooltip giải thích
- Dùng YACL/Cloth Config để đồng bộ config screen, tránh tự viết UI phức tạp

### Launcher
- Sidebar: Play / Instances / Mods / Settings / Accounts
- Instance cards, progress bar download, log collapsible
- Dark theme, animation tối thiểu
- **Auto-update** (kiểm tra version từ GitHub Releases, tải & thay thế an toàn)

### Nguyên tắc nhẹ
- Dùng renderer có sẵn của Minecraft (DrawContext), không thêm framework UI nặng
- Không bundle browser trong client
- Giảm allocation trong render loop

## 6. Ngôn ngữ Launcher (gợi ý)
- **Ưu tiên: Wails (Go + web UI)** — binary ~15MB, startup <0.5s, Go dễ học cho SV năm 2, UI bằng HTML/CSS dễ thiết kế.
- Thay thế: Tauri (Rust + web UI) — nhẹ nhất (~600KB) nhưng Rust khó hơn.
- Không khuyến nghị Electron (nặng) cho launcher "nhẹ".
- Nếu muốn tái dùng ecosystem Minecraft: Java + JavaFX (nặng hơn, cross-platform OK).

## 7. MCP Reborn
- Clone: `Documents/Minecraft Client/MCP-Reborn` (branch 1.21, target 1.21.11)
- JDK 21, Gradle 8.10
- Build: `./gradlew setup` (đang chạy) → decompile vào `src/main/java`, assets vào `run/assets`
- Dùng để tham khảo code vanilla, **không publish code sinh ra**.
- Giữ riêng, không đưa vào repo client/launcher.

## 8. Dọn dẹp repo trước GitHub upload
- Loại: `build/`, `.gradle/`, `run/`, `src/` (MCP), `*.log`, temp
- `.gitignore` chuẩn cho Java/Gradle + Node/Go (launcher)
- Kiểm tra README/Changelog bằng no-ai-slop plugin
- Tách repo: `valkaw-client` và `valkaw-launcher` (hoặc monorepo với folders)
- Repo client/launcher: https://github.com/nlvtai25/valkaw-client — **chỉ upload khi bạn ra lệnh**.

## 9. Câu hỏi cho bạn
1. Launcher dùng **Wails (Go)** hay **Tauri (Rust)**?
2. Có bao gồm module "ghost" (TriggerBot/AimAssist) không? (rủi ro ban server)
3. Muốn shader mặc định? (Iris/Beryl) hay tắt để tối ưu FPS?
4. Profile mặc định khi mở client: GL hay VK?
5. Có cần auto-update launcher không? (phức tạp, có thể bỏ v1)
