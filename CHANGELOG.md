# 版本记录

两个版本均于 2026-12-25 构建，2026-12-31 补发至 GitHub Releases。附件由对应 Actions 产物中的 `app-release.apk` 改名而来，未重新编译或签名。下列 SHA-256 对应 APK 本身。

## [v1.0.35](https://github.com/Matchout/updatelocker/releases/tag/v1.0.35) · 稳定版

- 合并包管理器方法扫描，减少已处理对象的重复复制和重复配置解析。保留原 Hook 覆盖范围及 PackageInfo 的 Parcel 深复制。
- 合并相同应用的图标请求，跳过已回收列表行的待加载任务。
- 已通过真机验收。与 v1.0.33 相比，签名证书、界面资源、作用域和权限一致。未测量真机耗时或功耗改善幅度。

[构建 #35](https://github.com/Matchout/updatelocker/actions/runs/51697660934) · [源码 d5ac4ac9](https://github.com/Matchout/updatelocker/commit/d5ac4ac99d08e9c7493d2318e9478f4f0722c945) · versionCode 35

`UpdateLocker-v1.0.35.apk` · 694,749 字节

`6e9e642795d5cb1f89f514c8d0ba465c17e78a15d37b2598c554384a72705802`

## [v1.0.33](https://github.com/Matchout/updatelocker/releases/tag/v1.0.33) · 长期回退版

- 新增自适应和单色图标、明暗主题、动态取色及简体中文界面。
- 首页显示框架连接状态和已保存规则数。应用列表支持搜索、筛选和图标显示。
- 已通过初步 UI 验收。作为性能优化前的回退版本保留，降级前请参阅 [README](README.md#排查与回退)。

[构建 #33](https://github.com/Matchout/updatelocker/actions/runs/51690353324) · [源码 96b7adf2](https://github.com/Matchout/updatelocker/commit/96b7adf2aaf3156031ddf89262061b812c6698b8) · versionCode 33

`UpdateLocker-v1.0.33.apk` · 694,749 字节

`e9d819619b285f7439f51f9813c4656499f19ac5a11e2895a58e79fdf083b89f`
