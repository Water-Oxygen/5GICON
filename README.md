# 5GICON

**目标环境：Android 11 + crDroid + LSPosed。** 本项目优先适配该环境；其他 ROM 尚未实机验证。

5GICON 通过修改系统收到的 `TelephonyDisplayInfo` 显示覆盖值，让系统的网络显示监听者按所选类型显示 5G、5G+ 或 4G+；同时保留 SystemUI 图标 Drawable 替换作为显示层兜底。它不修改 modem、真实注册网络、`ServiceState` 或实际数据连接。

## 当前实现

- LSPosed libxposed Modern API 102
- 作用域包含：
  - `com.android.systemui`：状态栏图标替换和显示类型兜底
  - `com.android.phone`：电话进程内的显示类型兜底
  - `system`：libxposed API 102 中的 system_server 特殊作用域，在 `TelephonyRegistry.notifyDisplayInfoChanged` 边界替换发送给监听者的 `TelephonyDisplayInfo`
- 5G、NR、5G+、4G+、4G、LTE（原样）
- 信号强度 0–4 级，并提供 Android 10–16 外观预设
- 设置通过导出的 ContentProvider 动态读取

## 作用域说明

`META-INF/xposed/scope.list` 中的 `system` 是现代 libxposed API 对 system_server 的特殊作用域，不要误改成 `android`。电话服务对应 `com.android.phone`。

## Android 11 Hook 依据

Android 11 的 AOSP `TelephonyRegistry.notifyDisplayInfoChanged` 参数为 `(int phoneId, int subId, TelephonyDisplayInfo)`，当前 Hook 按该签名查找目标方法。crDroid 若修改了 framework 实现，仍需通过 LSPosed 日志确认目标方法是否命中。

## 编译与测试

GitHub Actions → **Build 5GICON** → 对应运行记录 → Artifacts → `5GICON-debug`。

安装后，在 LSPosed 中启用模块并确认以下作用域已包含：SystemUI、电话服务、系统框架（system）。之后按 LSPosed 提示重新加载相关进程或重启设备。

**注意：云编译成功不代表实机 Hook 已命中。** 若仍不生效，需要查看 LSPosed 日志中是否出现 system_server 的 TelephonyRegistry Hook 安装成功信息，以及是否出现目标方法未找到或配置读取失败。
