# 5GICON

**目标环境：用户指定的 Android 11 + crDroid + LSPosed。** 本项目只针对该设备/ROM 调整，不承诺适配其他 ROM。

5GICON 只替换 SystemUI 状态栏中独立显示的 `LTE` 文字为 `5G` 或 `NR`。不修改信号格、信号图标、Telephony 网络状态，也不会让设备获得真实 5G 网络。

## 当前实现
- LSPosed legacy Xposed 入口：`MainHook`
- 仅在 `com.android.systemui` 进程生效
- 仅匹配内容去除首尾空白后严格等于 `LTE` 的 TextView
- 设置页可选择显示 `5G` 或 `NR`
- 配套 GitHub Actions 编译 Debug APK 并上传为 Artifact

## 编译
GitHub Actions → **Build 5GICON** → Run workflow。完成后在对应运行记录的 Artifacts 下载 `5GICON-debug`。

## 安装测试
1. 安装生成的 APK。
2. 在 LSPosed 中启用 5GICON，作用域仅选 SystemUI。
3. 重启 SystemUI 或重启手机。
4. 打开 5GICON 选择显示为 5G 或 NR。

## 设备验证说明
当前 Hook 依据状态栏文字控件的实际文本匹配。只有当这台 crDroid 的 LTE 标签由普通 TextView 输出且文本值为 LTE 时才会生效。若未生效，需要从这台设备的 SystemUI 层级或日志定位真实控件后再针对性调整。首次云编译成功不代表已经通过实机验证。
