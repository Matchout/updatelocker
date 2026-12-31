# UpdateLocker

UpdateLocker 是面向 LSPosed API 102 的 Android 模块。它在纳入作用域的应用商店进程中修改指定应用的版本查询结果，让商店跳过对应的更新。使用其他更新渠道或不同查询方式的商店可能不受影响。

## 正式下载

项目处于稳定维护阶段。后续优先处理商店兼容性、LSPosed 或 Android 适配及可复现的性能问题。

| 版本 | 用途 | 原始签名 APK |
| --- | --- | --- |
| [v1.0.35](https://github.com/Matchout/updatelocker/releases/tag/v1.0.35) | 当前稳定版，已通过真机验收 | [UpdateLocker-v1.0.35.apk](https://github.com/Matchout/updatelocker/releases/download/v1.0.35/UpdateLocker-v1.0.35.apk) |
| [v1.0.33](https://github.com/Matchout/updatelocker/releases/tag/v1.0.33) | 长期回退版，保留新版界面 | [UpdateLocker-v1.0.33.apk](https://github.com/Matchout/updatelocker/releases/download/v1.0.33/UpdateLocker-v1.0.33.apk) |

两个版本均使用包名 `com.example.updatelocker`，最低 Android 8.0，需支持 libxposed API 102 的框架。详见[版本记录和 APK 校验值](CHANGELOG.md)。

## 安装和使用

1. 下载上方稳定版 APK 并安装。同签名的 v1.0.33 可以直接覆盖升级到 v1.0.35。
2. 在 LSPosed 中启用模块，将需要管理的应用商店加入作用域。例如 Google Play 的包名为 `com.android.vending`。
3. 打开 UpdateLocker，等待框架连接，选择要保留当前版本的应用，点「保存」。首次启用或升级模块后，请重启作用域内的商店进程。
4. 取消勾选并保存即可移除规则。如果商店仍显示旧结果，重启商店后重新检查更新。

首页显示保存的规则数。日志中 `UL102` 的 `[CONFIG]` 表示商店进程已读取配置，`[HOOK]` 表示方法注册情况。实际屏蔽效果需在商店内确认。长期停更可能错过安全修复。

## 排查与回退

- 若首页一直等待连接，请检查模块是否启用、框架是否正常。作用域选择发起查询的商店，在模块内选择需要屏蔽更新的应用。
- 若商店仍提示更新，先确认规则数量和商店作用域，再重启商店并重新检查。反馈问题时请附上模块、商店、系统和框架版本，以及相关的 `UL102` 日志。请隐去无关个人信息。
- 如需回退到 v1.0.33，请先记录已选应用与作用域。系统可能拒绝覆盖降级，卸载重装可能导致配置丢失。重新启用后核对规则并重启商店。
- [v1.0.33 回退分支](https://github.com/Matchout/updatelocker/tree/rollback/ui-v1.0.33) 与 [旧界面回退分支](https://github.com/Matchout/updatelocker/tree/rollback/pre-ui-v31) 均保留。复现历史构建时请以相应 Release 标签为准。

## 从源码构建

使用 JDK 17、Android SDK Platform 37 和仓库内的 Gradle Wrapper。可在 Android Studio 中打开仓库根目录。命令行构建前请设置 `ANDROID_HOME`，或在本机 `local.properties` 配置 `sdk.dir`。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:assembleRelease
bash scripts/verify-module.sh
```

Windows 可用 `gradlew.bat` 运行相同任务。校验脚本需要 Bash、unzip 和 cmp。Debug 包生成在 `app/build/outputs/apk/debug/`，与正式版包名相同、签名不同，请使用单独的测试设备。Release 任务默认生成未签名 APK。

## 维护入口

| 要改什么 | 文件 |
| --- | --- |
| 模块入口、规则监听 | [MainModule.java](app/src/main/java/com/example/updatelocker/MainModule.java) |
| 商店版本查询 | [Hooks.java](app/src/main/java/com/example/updatelocker/Hooks.java) |
| 版本字段与兼容性 | [VersionFields.java](app/src/main/java/com/example/updatelocker/VersionFields.java) |
| 应用图标缓存和调度 | [AppIcons.java](app/src/main/java/com/example/updatelocker/AppIcons.java) |
| 框架连接和后台任务 | [App.java](app/src/main/java/com/example/updatelocker/App.java) |
| 首页和应用选择 | [MainActivity.java](app/src/main/java/com/example/updatelocker/MainActivity.java)、[AppsActivity.java](app/src/main/java/com/example/updatelocker/AppsActivity.java) |
| 配置键和名单格式 | [Constants.java](app/src/main/java/com/example/updatelocker/Constants.java)、[PackageRules.java](app/src/main/java/com/example/updatelocker/PackageRules.java) |
| 文案和布局 | [strings.xml](app/src/main/res/values/strings.xml)、[layout](app/src/main/res/layout) |
| 建议作用域、入口类及 API 版本 | [META-INF/xposed](app/src/main/resources/META-INF/xposed) |
| 构建插件和依赖 | [根构建脚本](build.gradle.kts)、[应用构建脚本](app/build.gradle.kts) |
| 规则回归测试 | [PackageRulesTest.java](app/src/test/java/com/example/updatelocker/PackageRulesTest.java) |
| 签名、验签及 APK 检查 | [scripts](scripts) |

## 发布及升级

- 向 main 推送或提交 PR 时，工作流运行单元测试、构建 Release、校验 Xposed 元数据，并用公开测试向量验证签名流程。测试包会被删除。
- 正式发布时，在 [Actions](https://github.com/Matchout/updatelocker/actions/workflows/main.yml) 对 main 运行 **Run workflow**。只需仓库 Secret `SIGNING_KEY`。首次配置使用至少 32 个高强度随机字符，单独备份，切勿提交到仓库。已有安装请保留原值。
- 版本号来自同一工作流的 `github.run_number`。发布新版本请新建运行，重跑旧任务会复用旧版本号。保留工作流路径和应用 ID。
- 不要随意修改 [签名脚本](scripts/signing_identity.py) 的派生参数、证书字段和签名方式。升级签名依赖时，先检查测试向量，再对比正式包证书。v1.0.33 和 v1.0.35 的证书 SHA-256 为 `e598bf8ab201271cf54966a3f585684bc84c9d46bc61c419ee3cb3a876b6f494`。
- 发布前在测试设备安装上一正式版，执行 `adb install -r app-release.apk`，检查版本升级和规则保留。修改 Hook 时还应在 LSPosed 环境检查勾选、取消勾选和重启后的表现。
