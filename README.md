# 5GICON

**目标环境：用户指定的 Android 11 + crDroid + LSPosed。** 本项目优先适配这台设备，不承诺其他 ROM 未经验证即可使用。

5GICON 在 SystemUI 加载状态栏移动网络图标资源时，按资源名称替换对应 Drawable。它只改变图标外观，不修改 modem、ServiceState、TelephonyDisplayInfo 或真实网络连接状态。

## 当前实现

- LSPosed libxposed Modern API 102
- 仅在 `com.android.systemui` 进程生效
- 在 `Resources.getDrawable` / `getDrawableForDensity` 加载阶段替换图标
- 网络类型支持 5G、NR、5G+、4G+、4G、LTE（原样）
- 信号强度支持 0–4 级，并提供 Android 10–16 外观预设
- 设置通过 ContentProvider 动态读取；图标在 SystemUI 下一次重新加载对应资源时应用新设置

## 图标资源适配

Android 11 AOSP SystemUI 的常见资源名包括：

- 网络类型：`stat_sys_data_fully_connected_lte`
- 信号强度：`stat_sys_signal_0` 至 `stat_sys_signal_4`
- 满格样式：`stat_sys_signal_0_fully` 至 `stat_sys_signal_4_fully`

crDroid 可能修改资源名称或图标加载路径，需在目标设备验证。若 ROM 没有经过资源加载方法，就需要按该 ROM 的实际实现增加对应 Hook。

## 编译

GitHub Actions → **Build 5GICON** → 对应运行记录 → Artifacts → `5GICON-debug`。

## 安装测试

1. 安装生成的 APK。
2. 在 LSPosed 中启用 5GICON，作用域只选择 SystemUI。
3. 按 LSPosed 提示重新加载 SystemUI。
4. 打开 5GICON 调整网络类型和信号图标样式。

云编译成功不代表已通过实机验证；最终需要在 Android 11 crDroid 上确认状态栏和下拉面板的资源加载路径。
