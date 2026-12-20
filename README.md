# Lucky for Android

Lucky for Android 是 Lucky 的 Android 客户端，使用 mihomo 作为代理内核。

- 应用名称：Lucky
- applicationId：`lucky.app`（Alpha 版为 `lucky.app.alpha`）
- 代码包名：`lucky`
- 内核目录：`core/go/mihomo`
- 原生内核库：`liblucky.so`
- 正式版构建：`app:assembleStableRelease`
- Alpha 版构建：`app:assembleAlphaRelease`

Lucky 使用自己的应用标识、服务、广播、深链和数据目录。配置使用
`lucky-for-android` 段，导入链接使用 `lucky://install-config`。

本项目按 GNU General Public License v3.0 分发，详见 `LICENSE`。
mihomo 内核的许可证见 `core/go/mihomo/LICENSE`。
