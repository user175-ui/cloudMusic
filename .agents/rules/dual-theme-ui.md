---
description: cloudMusic 项目新增或修改 UI 功能时必须严格适配深色/浅色双主题的配色与对比度规范
---

# cloudMusic 双主题 UI 适配铁律

本项目同时支持**深色暗夜**与**浅色冰透**双主题（见 `CloudPulseTheme.kt` 的 `CloudPulseColors` 与 `FullPlayerScreen.kt` 的 `PlayerSurfacePalette`）。每次新增或修改任何页面、弹窗（`ModalBottomSheet`）、卡片、按钮、标签、引用块或输入框时，必须遵守以下规则：

1. **双分支强制自检**：所有颜色均须同时检查 `isDark = true` 与 `isDark = false` 两种主题下的最终视觉效果与文字对比度，禁止只按深色模式直觉选色。
2. **禁止直接覆盖低透明度 Token 的 alpha**：
   - `pillBg`、`sheetCardBg`、`sheetTileBg`、`ringColor` 等色板 Token 在浅色模式下通常由深色前景色乘以极低透明度构成（如 `fg.copy(alpha = 0.10f)`）。
   - **严禁**对这类 Token 调用 `.copy(alpha = 较大常量)`（会覆盖原透明度，导致浅色模式下变成突兀的深灰/黑块）。
   - 需要更轻/更重的层次底色时，必须基于 `isDark` 显式区分（例如 `if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.045f)`），或按比例缩放原 alpha（`token.copy(alpha = token.alpha * factor)`）。
3. **语义色优先，克制背景套娃**：
   - 优先复用主题语义色（`fg` / `fgSecondary` / `fgMuted` / `accentCyan` / `primaryBtnBg` / `primaryBtnFg`），禁止硬编码仅在单一主题下可见的 `Color.White` 或 `Color.Black`。
   - 卡片内部的次级文字入口（如「查看回复」、辅助操作）保持简洁通透，避免在已有卡片底色上叠加厚重深色方框。
