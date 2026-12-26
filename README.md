# GuanlanInsight

[下载 1.4.5 APK](release/GuanlanInsight-1.4.5.apk)　·　Android 10 及以上　·　`com.etherealnymph.guanlan.next`

使用 Android WebView 访问[体悟集](https://etherealnymph.github.io/web-projects/insight-space/index.html)和[观澜主页](https://etherealnymph.github.io/web-projects/)。

GuanlanInsight opens Insight Space and the Guanlan portal in a native Android WebView. The floating switch can be dragged to either side.

在原生「显示设置」中点「检查更新」。若当前版本还没有该按钮，先下载安装上方的 APK 覆盖升级。手动检查时读取 [更新清单](release/update.json)，选下载后校验大小、SHA-256、包名、签名及版本号，再交给系统确认。也可以在更新页选本地 APK。首次安装更新可能需要在系统设置中允许此来源安装应用。请勿卸载旧版。更新不上传个人数据。

Updates are optional. Use **Check for updates** in settings to download or select a newer, same-signed APK. Confirm installation in Android to keep existing data.

沿用上一版的应用 ID 和签名，可覆盖升级。无 .next 后缀的早期版本仍为独立应用，数据和授权彼此独立。

<p>
  <img src="preview/day.webp" width="260" alt="日间界面">
  <img src="preview/night.webp" width="260" alt="夜间界面">
</p>

*Android 14 模拟器上的 1.4.2 界面。新版使用透明的蓝紫渐变书本图标。*

## 使用

- 点击悬浮入口在体悟集和观澜主页间切换。拖动后松手，按钮会吸附到屏幕边缘并记住位置。
- 顶栏可后退、刷新、打开地址栏或进入显示设置。支持访问站内子页面、通过系统选择器上传文件、使用系统下载管理器保存文件以及全屏播放。
- 新版有独立的 WebView 存储，已登录旧版的用户需重新登录。网页内容和可用性取决于站点及网络。
- 不向页面注入原生对象。站内入口使用 HTTPS，证书错误时终止加载。网页相机和麦克风权限请求默认拒绝。

## 1.4.5 的变化（2026-12-26）

增加手动更新、在本机选择 APK 和系统安装确认。检查版本不会自动下载或安装。

## 1.4.4 的变化（2026-12-26）

显示设置列出安装包版本号、该版更新日期和作者主页入口。版本信息来自已安装的应用，日期来自 `res/values/release.xml` 中的发布记录。自定义版本与记录不符时，日期显示为待确认。

## 1.4.3 的变化

- 桌面、启动页、工具栏和体悟集网页共用书本图形。应用会替换体悟集旧页面缓存的字标。
- 登录后，在首页或「我的」批量导出 Markdown。普通用户按阅读权限导出，超管还可在后台导出全站内容。文件保存到系统「下载」目录，同名文件自动编号。
- 仅向体悟集的 HTTPS 主页面提供批量导出通道。按块写入，全部写完后才显示文件，页面关闭时清理未完成的下载。无需存储权限。

## 1.4.2 的变化

网页提交可见内容后即可收起加载层。拖动悬浮入口时复用已有布局，仅更新位置。站内支持主题的页面在打开时与应用外观同步，网页自己的主题选择仍可使用。入口配置位于 `MainActivity.java` 的 `INSIGHT_URL`、`PORTAL_URL` 和 `ALLOWED_HOST`。

## 显示设置

主题可选跟随系统、日间和夜间。字号支持跟随系统、90%、115% 和 130%。默认窗口大小可选自适应或 360、480、720 dp 的内容宽度上限，小屏和分屏会按可用空间缩小。选择会保存在本机。

## 在 Windows 构建

需要 JDK 17、Android SDK Platform 34 和 Build-Tools 34.0.0。可在 Android Studio 打开项目，或使用 PowerShell 脚本。脚本使用 AAPT2、javac、R8、zipalign 和 apksigner，输出 `dist/GuanlanInsight-1.4.3.apk`。

```powershell
.\build-apk.ps1 -JdkPath $env:JAVA_HOME -SdkPath $env:ANDROID_HOME
```

签名密钥别名为 `guanlan`。可使用 `APK_KEYSTORE_PATH` 指定密钥库，口令从 `APK_KEYSTORE_PASSWORD` 读取。默认路径是 `%LOCALAPPDATA%\Guanlan\AndroidSigning\GuanlanInsight\next.p12`。脚本也能读取同目录中由当前 Windows 用户通过 DPAPI 保护的 `password.dpapi`。请在仓库外保管签名文件，后续更新须沿用同一私钥。


作者 [Etherealnymph](https://etherealnymph.github.io/web-projects/index.html)。在显示设置中轻点作者按钮即可打开主页。
