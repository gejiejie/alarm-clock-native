# 精准闹钟 AlarmClock

秒级精度的 Android 原生闹钟应用（Kotlin + Jetpack Compose）。

当前版本：**v1.14（release 版，可安装）**

> **直接下载**：[AlarmClock-v1.14.apk](https://github.com/gejiejie/alarm-clock-native/releases/download/v1.14/AlarmClock-v1.14.apk) · 1.2 MB · 安卓 8.0（API 26）以上
> 全部版本见 [Releases](https://github.com/gejiejie/alarm-clock-native/releases)

构建状态：`BUILD SUCCESSFUL`，APK **1.2 MB**（R8 压缩 + 资源裁剪，debug 包约 16 MB）

---

## 一、快速开始

### 安装到手机

1. 从本仓库的 **Releases** 页面下载最新版 APK（例如 `AlarmClock-v1.14.apk`）
2. 把 APK 传到手机（微信文件传输 / 数据线 / 网盘都行）
3. 手机上点开安装，允许「安装未知来源应用」
4. 打开 App 后**按提示开启三项权限**（见下节），否则闹钟可能不响或延迟

### 重新构建 APK

双击项目根目录的 `build-apk.bat`，或用命令行：

```bash
./gradlew assembleRelease
```

产物在：

```
app/build/outputs/apk/release/app-release.apk
```

> release 包用 debug 签名（`signingConfig = debug`）+ R8 代码压缩 + 资源裁剪，
> 所以能直接装、体积只有 debug 包的十几分之一。想保留调试符号就改回 `assembleDebug`。

构建环境要求：

- JDK 17（设置 `JAVA_HOME`）
- Android SDK（设置 `ANDROID_HOME` / `ANDROID_SDK_ROOT`，minSdk 26 / targetSdk 34）
- Gradle 8.7（可直接用仓库自带的 `gradlew` 包装器，无需本机另装）

本机 SDK 路径写在 `local.properties` 中（**不要提交**），格式见 `local.properties.example`：

```
sdk.dir=/path/to/your/Android/Sdk
```

---

## 二、必须开启的权限（关键）

| 权限 | 在哪开 | 不开的后果 |
|---|---|---|
| **精确闹钟** | 设置 → 应用 → 精准闹钟 → 闹钟和提醒（或 App 内「去开启」按钮） | 系统会延迟到 5~15 分钟后才响 |
| **通知** | 首次打开 App 时弹窗允许 | 响了但看不到通知，也没法点「延时/关闭」 |
| **电池优化** | 设置 → 电池 → 忽略电池优化 → 勾选精准闹钟 | 后台被清理，闹钟不响 |
| **悬浮窗**（可选） | 设置页打开「悬浮计时小窗」开关时自动跳系统授权页 | 只是想跨应用看倒计时才需要，不影响闹钟 |

国产 ROM（小米/华为/OPPO/vivo）还要额外设置：

- 自启动白名单
- 后台弹出界面
- 锁屏显示
- 关闭「省电模式」对该应用的限制

---

## 三、功能

- **首页实时时钟**：闹钟页中间显示当前时间到秒（秒数用强调色），下面跟日期与星期
- **时间输入方式（v1.4 全面替换）**：所有设置时间的地方都是**数字本身就是控件**——
  - **点**某一段数字（时/分/秒）→ 变输入框并全选，敲数字直接顶替，两位自动收工
  - **上下滑**或者**鼠标滚轮**扫过数字 → 每格 ±1，59 回到 0 循环
  - 不再有「点击修改时:分」按钮、不再有秒的滑块、不再有上下箭头步进器
- **闹钟**：秒级设置（时/分/秒，直接在数字上改）、仅一次/每天/工作日/周末/自定义星期、延时（0/5/10/15/30 分钟）、铃声三选一、震动开关、下次响铃时间预览
- **响铃**：前台服务循环播放系统闹钟铃声 + 震动 + 唤醒锁 + 高优先级全屏通知 + 锁屏点亮响铃页
- **延时/关闭**：通知按钮和响铃页按钮都能操作
- **开机恢复**：重启、改系统时间、应用升级后自动重建全部闹钟
- **倒计时**：
  - **两种模式**：`按时长`（选常用时长，可 ±1 分钟、暂停/重置）和 `到时间点`（倒着数到某个时刻，**精确到秒**，过了点自动算到明天）
  - **环中间的数字可直接改**：待机时点「05:00」里的 05 直接敲新分钟，或上下滑微调；改完常用时长的高亮会跟着同步
  - **常用时长固定几档**：1 / 3 / 5 / 10 / 15 / 25 / 30 分钟，一键选中；任意时长直接在环上改数字
    （v1.14 去掉了「＋自定义 / 长按删除 / 导出导入 JSON」，那几个功能已经被环上直接改数字取代）
  - **切 tab/退后台不丢计时**：计时状态放在应用级单例 `TimerEngine`，不是 Composable 局部状态（v1.1 的切页停走问题已修）
  - 环形进度 + 秒针刻度，剩余 ≤60 秒转黄、≤10 秒转红（按比例判断，1 分钟计时不会整程发黄）
  - 结束：铃声 + 震动 + 通知栏提醒（应用在后台也能看到）
- **悬浮计时小窗**（设置页开关）：离开 App 后屏幕边缘浮一个 66dp 半透明圆，显示剩余时间与进度环；可拖动、位置记住；点一下回到 App；没有计时在跑时当小挂钟显示当前时刻。用前台服务托管，顺带让倒计时不易被系统回收；App 自己在前台时自动收起，不挡按钮
- **设置**：默认延时、震动开关、悬浮小窗开关、权限状态检测、清除所有闹钟

---

## 四、代码结构

```
app/src/main/java/com/example/alarmclock/
├── AlarmApplication.kt          应用入口，持有 Repository / Settings（替代 DI 框架）
├── data/
│   ├── Alarm.kt                 实体 + 重复规则 + 下次触发时间计算
│   ├── AlarmDao.kt              Room DAO
│   ├── AlarmDatabase.kt         数据库单例
│   ├── AlarmConverters.kt       枚举 ↔ 字符串
│   ├── AlarmRepository.kt       所有写操作顺带重排 AlarmManager
│   └── SettingsPreferences.kt   DataStore 偏好（默认延时、震动、悬浮窗开关）
├── model/RepeatType.kt          RepeatType / AlarmSound / 位掩码工具
├── receiver/
│   ├── AlarmReceiver.kt         FIRE / SNOOZE / DISMISS 三种广播
│   └── BootReceiver.kt          开机、改时间、升级后重建调度
├── service/
│   ├── AlarmService.kt          前台响铃服务
│   └── FloatingTimerService.kt  悬浮计时小窗前台服务（窗口增删、通知）
├── ui/
│   ├── MainActivity.kt          Scaffold + 底部导航 + NavHost
│   ├── RingingActivity.kt       锁屏响铃全屏页
│   ├── FloatingTimerView.kt     悬浮窗自绘（半透明圆 + 进度环 + 拖动）
│   ├── theme/Theme.kt           深色主题（青绿 #00D4AA）
│   ├── theme/AppIcons.kt        手写的 5 个矢量图标（替代 material-icons-extended）
│   └── screens/                 闹钟列表 / 新建编辑 / 倒计时 / 设置
└── util/
    ├── AlarmScheduler.kt        setExactAndAllowWhileIdle + 权限降级
    ├── TimerEngine.kt           倒计时状态机（应用级单例，跨 tab 存活）
    └── FinishNotifier.kt        倒计时结束提醒（铃声/震动/通知）
```

技术栈：Kotlin 1.9.22 / AGP 8.3.2 / Gradle 8.7 / Compose BOM 2024.04.01 / Material 3 /
Room 2.6.1 (KSP) / DataStore 1.0.0 / Navigation Compose 2.7.7 / JDK 17 /
minSdk 26 / targetSdk 34

---

## 五、与旧交接文档的差异（重要）

旧文档（HANDOVER.md）描述的代码已不可得，本版是按文档设计从零重建的，同时做了几处工程决策：

| 项目 | 旧方案 | 本版 | 原因 |
|---|---|---|---|
| 依赖注入 | Hilt | **手动单例（Application 持有）** | Hilt 需额外注解处理器，首次编译失败风险高；闹钟应用只有 1 个 Repository |
| 时间库 | kotlinx-datetime | **java.time** | minSdk 26 可直接用 java.time，API 更熟悉、无额外依赖 |
| 铃声资源 | 5 个 .ogg | **系统铃声（RingtoneManager）** | 旧文档列为阻断项；系统铃声零体积、零版权风险 |
| 底部导航 | 缺失 | **已实现 3 个 tab（闹钟/倒计时/设置）** | 旧文档功能缺失第 15 项 |
| 全屏响铃页 | 缺失 | **已实现 RingingActivity** | 旧文档功能缺失第 19 项，锁屏操作需要 |
| 计时结束提醒 | 只有 TODO | **铃声 + 震动 + 通知栏 + Toast** | 旧文档功能缺失第 16 项 |
| 清除数据 | 空实现 | **确认弹窗 + clearAll** | 旧文档功能缺失第 17 项 |

已修复的旧文档阻断项：AndroidManifest 缺失、ActivityModule 伪代码、HiltEntryPoint 错误、
缺失资源、RepeatType 缺 R import、Compose M3 API 误用、collectAsStateWithLifecycle 依赖、
SettingsPreferences 挂起函数误用、MainActivity 的 lazy navController、Repository 缺方法、插件版本。

---

## 六、尚未验证的部分

编译通过 ≠ 真机功能正常。以下需要在真机上确认：

- [ ] 锁屏状态下闹钟是否点亮屏幕并响铃
- [ ] 杀后台（从最近任务划掉）后是否仍能响
- [ ] 重启手机后闹钟是否恢复
- [ ] 国产 ROM 上的自启动/后台限制影响
- [ ] 倒计时结束的铃声在静音模式下是否可闻
- [ ] 悬浮小窗在各家 ROM 的「后台弹出界面」限制下的表现（小米/OPPO 可能需要额外白名单）
- [ ] 悬浮小窗在横屏应用、全屏视频上的显示位置

如有问题，欢迎提 Issue。

---

## 七、版权与使用范围

本仓库**未附开源许可证**，版权归作者所有：

- **APK**：可以自由下载、安装、在自己设备上使用，也可以把安装包转给朋友。
- **源码**：仅供浏览、学习、参考。未经作者许可，不得重新分发源码，也不得把本项目改头换面发布。

如果你希望别人能自由修改、再发布这个项目，需要在仓库里补一份 [MIT](https://choosealicense.com/licenses/mit/) 或 [Apache-2.0](https://choosealicense.com/licenses/apache-2.0/) 许可证。
