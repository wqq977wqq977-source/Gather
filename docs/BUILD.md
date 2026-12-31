# Gather 构建与验证

最低 Android 8.0 / API 26，compile / target API 35。包名 `com.qianwang.privatewealth` 保留以支持原试用版升级。

## Android Studio / Gradle

CI 使用 JDK 17，本机也验证了 JDK 21。共享 SDK 需安装 Platform 35 和 Build Tools 35.0.0。在 macOS 上可将 SDK 的绝对路径写到本机 `local.properties` 的 `sdk.dir`，并使用默认的 `~/.gradle` 缓存。

```bash
./gradlew :app:assembleDebug
```

Wrapper 固定为 Gradle 8.11.1，AGP 8.9.2。首次构建需要下载依赖。Gradle 仅在已有本地签名文件时配置 release 签名，未签名的 APK 无法直接安装。

## 本地离线构建器

这是维护者已实际使用的构建路径。可用 `ANDROID_TOOLS_HOME` 指定工具目录，默认读取 `.local/toolchain`。本机该路径是指向 `~/Library/Android/toolchains/gather-35` 的兼容链接。里面的 `platform` 和 `build-tools/android-15` 分别链接共享 SDK 的 `platforms/android-35` 和 `build-tools/35.0.0`，另保留 ECJ 和 JRE 17。请勿递归清理链接目标。

```text
toolchain/
  ecj.jar
  platform/android.jar
  jdk-17.0.20.1+1-jre/Contents/Home/bin/{java,keytool}
  build-tools/android-15/{aapt,zipalign,lib/d8.jar,lib/apksigner.jar}
```

`android.jar` 使用 API 35。JRE 路径不同时，设置 `GUILONG_JAVA_HOME` 指向含 `bin/java` 与 `bin/keytool` 的目录；保留旧环境变量名以兼容原有本地配置。

```bash
export ANDROID_TOOLS_HOME="$PWD/.local/toolchain"
export GUILONG_JAVA_HOME="$ANDROID_TOOLS_HOME/jdk-17.0.21+9-jre/Contents/Home"
./scripts/build.sh --check-tools
./scripts/build.sh --release
```

发行输出：`app/build/outputs/apk/release/Gather-0.9.12-release.apk`，同目录 JSON 记录版本、字节数及 SHA-256。release APK 禁用调试，沿用 `.local/signing/` 的私有签名身份。首次构建会生成本机身份；维护者原密钥不包含在仓库，其他人构建的签名自然不同。保管好密钥和密码文件，不要提交它们。

不传 `--release` 则生成 debug 变体，便于 `run-as` 设备测试。离线工具不下载或修改全局 SDK/JDK。

## 领域检查

标准 Gradle 入口（JDK 17 和 Android SDK 35）：

```bash
./gradlew :app:domainCheck
# 只测跨日补记和历史报价
./gradlew :app:historyRecoveryCheck
```

该入口使用合成数据，在 JVM 执行领域、桑基图及行情／备份检查。新增的 `ledgerStorageCheck` 使用独立临时目录、测试专用的 Context／AtomicFile 替身与固定版本的 JSON 库，实际执行收入入账、每日来源、旧版迁移、备份往返及写入失败回滚路径；这些测试依赖不会进入 APK。JVM 检查不替代 Android 实际存储与界面验证。GitHub Actions 对推送和 PR 运行此检查及 debug 构建。

离线工具链也可运行：

```bash
python3 scripts/test_assets_v6.py
# 使用指定模拟器的真实存储检查跨日补记和行情回补
python3 scripts/test_assets_v6.py --serial emulator-5580 --adb "${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb" --adb-port 5041
python3 scripts/test_domain.py
python3 scripts/test_sankey.py
./scripts/test-quotes.sh
```

所有测试均支持通过 `GUILONG_JAVA_HOME` 指定 JRE。测试使用合成数据，默认仅在 JVM 运行；两个 Python 领域脚本支持显式 `--serial` 在独立 Android 临时目录检查真实存储，不触碰应用账本。`scripts/test-quotes.sh --live` 会额外请求真实外部行情。

## Android 后台、界面与备份回归

配置离线工具及已启动的专用模拟器后：

```bash
python3 scripts/test_backup_android.py --serial emulator-5580
python3 scripts/test_backup_android.py --serial emulator-5580 --suite background
python3 scripts/test_backup_android.py --serial emulator-5580 --suite reopen
python3 scripts/test_backup_android.py --serial emulator-5580 --suite calendar
python3 scripts/test_backup_android.py --serial emulator-5580 --suite calendarrefresh
python3 scripts/test_backup_android.py --serial emulator-5580 --suite screenrefresh
python3 scripts/test_backup_android.py --serial emulator-5580 --suite settings
python3 scripts/test_backup_android.py --serial emulator-5580 --suite distribution
python3 scripts/test_backup_android.py --serial emulator-5580 --suite refinement
python3 scripts/test_backup_android.py --serial emulator-5580 --suite themes --captures .local/theme-check
```

可通过 `--adb` / `--adb-port` 指定 ADB。入口只接受模拟器序列号，运行时安装独立的 `com.qianwang.privatewealth.selftest.*qa` 测试包，结束后卸载测试包。默认检查异步备份、恢复确认、失败回滚以及备份期间页面重建。`background` 检查离线任务注册、取消、失败重试、并发写入及回到前台的日历刷新。所有用例只使用合成账本。

`themes` 检查七套总览、设置切换、原手帐偏好、账本隔离、金额隐藏、分布图与日期联动、资产分区选择、每日柱图的间隔与持平处理、导航定制、表单以及重新启动后的偏好。可选的 `--captures` 会从合成测试包导出截图，省略时仅跑交互断言。建议在专用模拟器上分别验证浅色、深色和大字号。

`reopen` 使用单独的测试清单，去掉互联网权限、所有后台服务和广播接收器。账本仅含周五收盘价和周一清仓两条记录。分别通过首次启动和同一进程恢复前台触发补记，检查周末持仓数量、原始报价日期、持仓市值、周一清仓归属和实际落盘结果。用例不调用手动刷新，也不会更改设备日期或网络设置。

以上用例能验证任务代码与页面行为。验证系统自然调度时应另用专用模拟器，在后台跨过调度窗口，结合 `dumpsys jobscheduler`、`dumpsys alarm` 和「每日自动记录」核对。手动触发任务或调整系统时间无法单独证明自然调度。不要让个人账本参与校时实验。

## 日常开发与临时测试设备

日常开发使用已配置的共用设备 `Android-15-Dev`，可通过 `emulator -avd Android-15-Dev` 启动。以下脚本只用于隔离测试，每次启动都会创建空白设备，正常退出后自动删除临时磁盘。需要保留的测试结果请先导出。

模拟器脚本和备份回归脚本依次读取 `GUILONG_ANDROID_SDK`、`ANDROID_HOME`、`ANDROID_SDK_ROOT`，默认使用 `~/Library/Android/sdk`。SDK 中须含 platform-tools、emulator 及 API 35 ARM64 Google APIs 镜像，然后运行：

```bash
./scripts/start-emulator.sh -no-window
./scripts/adb.sh wait-for-device
./scripts/adb.sh shell getprop sys.boot_completed
```

启动完成返回 `1` 后可以安装 APK。专用 AVD 名称保留 `Guilong`，设备 `emulator-5580`、ADB 端口 5041；可通过 `GUILONG_EMULATOR_PORT` / `GUILONG_ADB_PORT` 覆盖。ADB 身份仍保存在项目的 `.local/` 中。结束测试时执行 `./scripts/adb.sh emu kill`，等待启动脚本退出。

## GitHub 正式签名发行（v0.9.12）

正式发行需要**原版签名**，否则不能覆盖安装并保留现有账本。仓库不会保存私钥；发布工作流 `.github/workflows/release.yml` 必须配置以下 **Actions repository secrets**（不是提交代码或在 Issue 中粘贴）：

- `GATHER_SIGNING_P12_BASE64`：原构建环境 `.local/signing/guilong-debug.p12` 的 Base64 文本。macOS／Linux 可在**原构建机**运行 `base64 < .local/signing/guilong-debug.p12 | tr -d '\\n'` 获取。
- `GATHER_SIGNING_PASSWORD`：原构建环境 `.local/signing/password.txt` 的原始内容，不要上传密码文件或把密码发到聊天里。

添加路径：仓库 **Settings → Secrets and variables → Actions → New repository secret**。此后在 **Actions → Publish signed Gather APK → Run workflow** 手动启动，或由主分支相关变更自动触发。缺少原密钥时工作流报错并停止，不会发布不兼容的 APK。

工作流在 JDK 17 / Android SDK 35 下按发布档位验证：小版本仅构建与 APK 校验，大版本额外执行领域检查。正式发布前将下载已发布的 v0.7.1 APK，核对 SHA-256 和新旧 APK 的签名证书，并校验包名、版本号、APK 结构。全部通过后才生成 v0.9.12 GitHub Release，附 APK、SHA256SUMS.txt 与构建元数据。**若原密钥已丢失，不可自行生成替代签名后称其可原位升级。** 升级前请先在旧版本导出加密备份。

## 发布检查档位

每次发布按用户明确说明设置 `.github/release-policy.json`：小版本为 `{"validation":"smoke"}`，仅构建、检查 APK 和原签名兼容，并回下载正式包做安装启动检查；大版本为 `{"validation":"full"}`，额外执行领域／存储回归及与改动相关的 Android 验证。小版本不默认执行完整领域或界面回归。
