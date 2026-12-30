# 代码维护导航

本文从“要改什么”定位源码。类和方法旁的中文注释描述当前实现的职责、调用顺序和边界；逻辑修复记录见 [2026-09-13 审查及修复报告](REVIEW_AND_FIXES_2026-09-13.md)，此前记录见 [2026-09-06 审查报告](CODE_REVIEW_2026-09-06.md) 和 [修复记录](FIXES_2026-09-06.md)。2026-09-14 的注释整理进一步补齐了状态含义、测试场景和构建配置说明，保留 `2070181` 已有逻辑与外观。修改行为时应同步更新相邻注释及相关测试，避免注释继续描述旧行为。函数注释使用 `@param` 说明入参、`@return` 说明结果或副作用，函数内部注释解释关键顺序、失败处理和边界。

## 1. 从这些入口阅读

| 入口 | 职责与后续调用 |
| --- | --- |
| [App](../app/src/main/java/lins/applications/mychinesecalender/App.kt) | 进程初始化 → 基础日志 → 日期广播 → 已有组件调度恢复；后台启动进程也会经过这里 |
| [MainActivity](../app/src/main/java/lins/applications/mychinesecalender/MainActivity.kt) | 装配页面与 ViewModel，STARTED 时检查日期并尝试组件同步 |
| [MainViewModel](../app/src/main/java/lins/applications/mychinesecalender/MainViewModel.kt) | 选择今天、管理加载/订阅、取消旧日期请求，独立维护诗词状态 |
| [MainContent](../app/src/main/java/lins/applications/mychinesecalender/ui/content/MainContent.kt) | 页面状态订阅、照片选择器与纯展示组件，业务请求通过回调进入 ViewModel |
| [WidgetAppearanceActivity](../app/src/main/java/lins/applications/mychinesecalender/WidgetAppearanceActivity.kt) | 首页「文案与背景」的入口，读取已保存外观，确认后持久化并更新所有组件 |
| [MyAppWidgetReceiver](../Appwidget/src/main/java/lins/applications/appwidget/MyAppWidgetReceiver.kt) | 桌面组件添加、更新、删除生命周期，协调后台任务并保留 Glance 父类处理 |
| [MyAppWidget](../Appwidget/src/main/java/lins/applications/appwidget/MyAppWidget.kt) | 订阅日期、仓库和头像版本，组合实际尺寸的组件内容 |

依赖方向是 `app → Appwidget / Module_Poem / Module_Base`，两个功能库再依赖 `Module_Base`。基础库不反向依赖页面或小组件；新增共享逻辑应通过接口或参数注入使用者需要的能力。

## 2. 日期、缓存与失败状态

主页和小组件的数据来源不同，分别是完整黄历与 HKO 轻量农历，由 [CalendarRepositories](../Appwidget/src/main/java/lins/applications/appwidget/data/CalendarRepositories.kt) 装配成两份共享的 [DailyRepository](../Module_Base/src/main/java/lins/libs/module_base/data/DailyRepository.kt)。它们共用加载流程，但各有互斥锁与状态表。

普通加载先精确读取指定日磁盘缓存，再选择有效的同日内存结果；没有内存结果才采用磁盘值。这样上次写盘失败时，较旧的磁盘值不会覆盖已展示的新数据。有有效数据就按需补写或重试清理；没有时才联网、校验、写库并发布状态。仓库仍支持供 App 页面使用的强制刷新，失败时保留原先有效的同日数据；小组件的点击和后台入口统一采用普通加载，不强制联网。

维护这条链路时保留以下约定：

- “今天”由 [CalendarDates](../Module_Base/src/main/java/lins/libs/module_base/time/CalendarDates.kt) 使用设备当前时区计算。下一天从当地日历日的起点计算，不是固定增加 24 小时。
- `DateLoadResult.date` 是请求身份。不要以响应完成时间重新标注日期，也不要用最后一条记录兜底今天。
- `data` 与 `error` 可以同时存在，表示刷新失败但已有同日数据。`cacheError` 表示缓存操作失败，有效网络数据仍可展示。取消异常继续传播，不作为普通错误提示。
- `observe` 只订阅，不主动联网。没有内存状态时，首值等待真实缓存查询，不预先发出空值；已有内存状态时直接发出，避免慢磁盘阻塞已知内容。内存加载状态优先于数据库观察值，因此新业务写入应经过仓库，不绕过仓库直接写 DAO。重复状态会被过滤，其他日期更新不触发本日的无效通知。
- 每个仓库使用固定的 32 个日期分组锁。同日加载串行，普通并发请求在前一次成功后复用缓存；相邻日期可独立加载，明日预取不会占用今天的锁。不同日期哈希碰撞只会排队，不会产生并发写入同日的风险；状态表通过原子更新合并。多个 `force` 请求并不会自动合并。页面和组件点击入口还各有重复操作保护。
- 写库和清理共同构成可重试的持久化步骤。全部完成后才移除进程内的待处理标记；失败或取消后，下次普通加载可继续补写/清理，不必再请求网络。已取得有效新数据后在持久化阶段取消，会保留新数据并继续向上传播取消异常。
- 缓存清理发生在写入或补写路径，保留当前日期前 7 天到后 2 天的闭区间，不是独立定时清理。改变预取范围时同步调整清理窗口。待处理标记不跨进程保存，应用重启后的数据恢复依赖实际磁盘缓存及后续加载。

完整黄历要求公历字段能解析且等于请求日、农历非空，宜忌可缺省。HKO 没有可对照的公历字段，日期身份来自请求参数，只能检查农历核心字段完整。新增接口字段或更换数据源时，检查 [模型校验](../Module_Base/src/main/java/lins/libs/module_base/model/CHNDate.kt)、[统一 JSON 配置](../Module_Base/src/main/java/lins/libs/module_base/network/NetworkJson.kt) 和两个网络适配器，不能把“JSON 解析成功”当成业务成功。

## 3. 小组件从触发到显示

[WidgetScheduler](../Appwidget/src/main/java/lins/applications/appwidget/helper/WidgetScheduler.kt) 统一安排三类任务：30 分钟周期兜底、下一本地午夜的非精确闹钟，以及合并密集事件的即时任务。只有存在实际桌面实例才维持调度，最后一个实例删除后取消。

即时任务按本地日期和触发来源使用 `KEEP` 去重。手动点击与自动刷新分别排队，后台退避期间仍可点击重试。Worker 在执行前检查桌面实例和目标日期，过期任务直接结束。周期任务沿用已有名称，升级时会清理旧版固定名称的即时任务，删除最后一个实例时按公共标签取消新版即时任务。

Glance 点击只等待 WorkManager 确认入队。由 [SyncDateWorker](../Appwidget/src/main/java/lins/applications/appwidget/worker/SyncDateWorker.kt) 调用 [WidgetDataSyncHelper](../Appwidget/src/main/java/lins/applications/appwidget/helper/WidgetDataSyncHelper.kt) 加载当天数据。命中缓存时更新全部组件一次。需要联网时，仓库通过 `onFetchStarted` 先请求更新展示，网络结束后再更新结果。请求期间跨日会补查新日期。自动任务成功后尽力预取明天，手动任务完成当天刷新即结束。

Glance 新会话读取当天缓存、头像和已保存外观作为首帧。在 `provideContent` 中持续收集这些数据，活跃会话可以立即收到外观变更。换日时由 `flatMapLatest` 切换日期订阅。

[WidgetInstances](../Appwidget/src/main/java/lins/applications/appwidget/helper/WidgetInstances.kt) 按接收器分别查询系统实例，用对应的 Glance 类更新。One UI 8.5 保留 `MyAppWidgetReceiver` 和 `MyAppWidget` 的身份，One UI 9 使用 `OneUi9AppWidgetReceiver` 和 `OneUi9AppWidget`。两版共用调度。任一接收器收到 `onDisabled` 时，都会检查两个入口是否还有实例，全部移除后才取消任务。

`WidgetUpdateResult` 汇总两个入口的更新请求。每个实例更新失败或每个入口枚举失败各计一次，其他实例继续更新。系统省电、强行停止和桌面宿主仍可能延迟实际绘制。

真实桌面和编辑页预览共用 [WidgetContent](../Appwidget/src/main/java/lins/applications/appwidget/MyAppWidget.kt)。添加时手选入口，预览切换仅保存在页面状态。两行胶囊按 `WidgetLayout` 选用外侧留白，One UI 8.5 左右各 12dp、上下各 8dp，One UI 9 左右各 9dp、上下各 5.25dp。空态沿用对应入口的两行布局和头像。宽度小于 100dp 且有日期时共用原单行布局。[IDE 预览](../Appwidget/src/debug/java/lins/applications/appwidget/WidgetPreviews.kt) 独立位于 `src/debug`。

两行文字、背景模式和渐变两端的 ARGB 色值由 [WidgetAppearanceStore](../Appwidget/src/main/java/lins/applications/appwidget/appearance/WidgetAppearanceStore.kt) 在一个 DataStore 事务中提交，所有桌面实例共享。默认背景有日夜资源。自定义渐变始终从存储的两个整数绘制，零也是有效色值。「使用当前系统配色」只在点击时读取当前系统主色与辅助色，写入编辑草稿。应用主题偏好单独保存。

升级旧版 `SYSTEM` 设置时，已有完整色对就保留两端原值（含透明度）。缺少完整色对时，首次迁移取当时的系统色并保存为自定义渐变。后续启动、换壁纸和切换日夜均复用已保存的色值。

[设置页](../app/src/main/java/lins/applications/mychinesecalender/ui/content/WidgetAppearanceEditor.kt) 保存可恢复的编辑草稿。预览仅在页内生成禁用点击动作的 RemoteViews，确认按钮负责提交。添加新外观字段时应同时覆盖默认、草稿、持久化与桌面渲染。

两版正式入口的大尺寸都复用 `MediumWidgetLayout`，`MaxWidgetLayout` 仅供独立预览。One UI 8.5 沿用原字号公式，扣除 `TEXT_LINE_SPACING` 的 4dp 预算，两行之间没有 `Spacer`。One UI 9 的 `OneUi9DateLines` 让两行分别在等高区域内居中。按 3×1 参考尺寸和 0.8 倍字体缩放，字号约 25.4sp，行中心距约 30.5dp。字体放大时，两行可占胶囊高度的 90%。外侧留白与头像尺寸独立计算。

One UI 9 的[自定义背景](../Appwidget/src/main/java/lins/applications/appwidget/WidgetBackground.kt)只生成纵向渐变色带，圆角由宿主按实际大小裁剪。One UI 8.5 保留位图中的圆角。用软件 Canvas 测试 9 版时需单独检查宿主的裁剪轮廓，实际边缘可用硬件加速窗口的 PixelCopy 验证。

## 4. 头像与诗词

选图后由 [WidgetImageManager](../app/src/main/java/lins/applications/mychinesecalender/util/WidgetImageManager.kt) 立即取请求序号。ImageDecoder 在 IO 调度器上解码，按编码方向和头像尺寸缩放并裁出中央方形。缩放画布同时受像素预算和长边上限约束。圆形 PNG 由 [LatestImageWriter](../Appwidget/src/main/java/lins/applications/appwidget/helper/LatestImageWriter.kt) 提交，随后通知组件更新。组件读取时限制最长边为 256 像素，较小的已有头像使用原尺寸。

请求序号必须在启动后台工作前取得，代表用户真实选择顺序。编码互斥限制内存峰值，短临界区保护序号检查与最终替换。过时请求不能提交；最新请求失败保留原目标文件，不自动回退到已经淘汰的旧请求。输入位图与圆形结果由保存流程释放，正在被 Glance 使用的位图不能提前回收。这是进程内写入协调，不是后台持久任务或跨进程锁。

诗词由 [PoemRepository](../Module_Poem/src/main/java/lins/libs/module_poem/repository/PoemRepository.kt) 独立处理。首次读取 [PoemTokenStore](../Module_Poem/src/main/java/lins/libs/module_poem/repository/PoemTokenStore.kt) 后优先复用内存 Token；读盘失败仍可申请新 Token，写盘失败保留内存值并在下次复用时重试保存。DataStore 文件名与键名保持原有值，兼容已有安装。

携带 Token 的诗句请求收到 HTTP 400 且 `errCode=2002` 时，仓库清除已拒绝的 Token，最多重试一次。新用户配额耗尽（400/2003）、限流（403）及未知错误都保留已有 Token。匿名请求取得有效诗句和非空 Token 时会保存该凭证，后续请求复用。同一实例的请求通过互斥锁协调，取消异常继续传播。[今日诗词接口约定](https://www.jinrishici.com/doc/)

## 5. 修改需求对应哪些文件与测试

| 修改需求 | 重点文件 | 需要保持的验证 |
| --- | --- | --- |
| 更换黄历/HKO 接口或字段 | `ChineseCalenderRepository`、`HkoRepository`、模型、`NetworkJson` | `RemoteRepositoryTest`、`CalendarValidationTest`：请求参数、额外字段、错误状态、错日与残缺响应 |
| 修改缓存优先级、保留范围 | `DailyRepository`、`CalendarRepositories`、两个 DAO | `DailyRepositoryTest`：同日与跨日并发、离线、跨日、写盘/清理失败恢复、取消与订阅首值 |
| 修改诗词认证与存储 | `PoemRepository`、`PoemTokenStore`、`PoemResponse` | `PoemRepositoryTest`：磁盘故障、认证重试上限、并发复用、无效正文与取消 |
| 修改 HTTP 日志 | `KtorClient`、`NetworkLogging` | `NetworkLoggingTest`：真实日志输出隐藏认证头与响应体，Release 不输出 HTTP 日志 |
| 修改前台加载或手动刷新 | `MainActivity`、`MainViewModel`、`MainContent` | `MainViewModelTest` 覆盖读缓存期间的强刷合并、在途联网请求复用、跨日取消与错误保留 |
| 修改日期或后台时机 | `CalendarDates`、`WidgetScheduler`、`DateChangeReceiver`、`SyncDateWorker`、Manifest | `CalendarDatesTest`、`WidgetSyncTest`。设备上另行验证午夜、时区、重启、Doze 和删除最后一个组件 |
| 修改图片处理；用户明确要求时修改布局 | `WidgetContent`、原有 Small/Medium/Max 布局、`ImageGeometry`、`WidgetImageManager`、`LatestImageWriter` | `WidgetBehaviorTest`、`AvatarGeometryTest`、`LatestImageWriterTest`。运行 `:app:connectedDebugAndroidTest` 验证全景图、EXIF 方向和旧头像 |
| 修改桌面添加入口或版本布局 | 两个接收器、`WidgetLayout`、`WidgetInstances`、Manifest 和两份 Provider XML | `WidgetInstancesTest` 验证两版同时和单独存在时的刷新，`WidgetProviderTest` 检查入口，`WidgetRenderingTest` 检查实际边距与头像，`WidgetAppearanceEditorTest` 检查预览切换 |
| 修改数据库结构 | `AppDataBase`、Entity、DAO、schemas | `DatabaseMigrationTest` 在设备上实际运行，验证 v2/v3 升级与重复数据保留策略 |
| 修改主题 | `ui/theme`、页面语义配色、GlanceTheme | 页面与组件分别验证日/夜模式、大字体；二者主题入口不同 |
| 修改发布或工具链 | 根/模块构建脚本、版本目录、ProGuard、CI | Debug/Release 均构建，核对反射入口及已有任务的持久化类名 |

Room 结构升级必须增加版本号并追加迁移，现有安装通过 `2→3→4` 升级。不要只修改导出的 JSON，也不要随意修改 `chn_calendar.db` 文件名。Glance/WorkManager 类名、唯一任务名、头像文件名和 DataStore 名称/键名同样影响已有安装，重命名需要单独考虑兼容路径。

## 6. 日常验证与排查

完整项目检查：

```sh
./gradlew :app:assembleDebug :app:assembleRelease testDebugUnitTest lintDebug :Module_Base:assembleDebugAndroidTest
```

连接 Android 12+ 设备/模拟器后，实际执行数据库升级测试：

```sh
./gradlew :Module_Base:connectedDebugAndroidTest
```

本地 JVM 测试通过可注入日期、虚拟协程时间、内存缓存与 MockEngine 重现边界。`DatabaseMigrationTest` 在 Android 上创建并升级测试专属的 v2/v3 数据库，验证完成后清理文件。修改基础模块、依赖版本目录或迁移工作流的 PR 在 Android 14 模拟器上执行该测试。桌面实际绘制仍由目标 One UI 宿主验收。

排查时先区分故障阶段：没有数据看接口/日期校验；有数据但 `cacheError` 看数据库与磁盘；仓库数据正确但组件不变化看订阅、更新请求和宿主；重启后头像/Token/任务丢失看持久化身份是否被改名。业务日志经 `Logger` 输出，日志初始化见 `MyApplication`。共享客户端的 HTTP 日志由 [NetworkLogging](../Module_Base/src/main/java/lins/libs/module_base/network/NetworkLogging.kt) 配置：Debug 使用 HEADERS、不打印请求和响应正文，并隐藏 `X-User-Token`、`Authorization`、`Cookie`、`Set-Cookie`；Release 使用 NONE。业务异常日志是另外一条路径，新增日志仍应避免直接输出 Token、个人数据或完整响应。

只修改注释时，可以先对照去除注释后的源码并编译；修改行为时再选择上表对应测试，避免把“编译通过”当成业务行为已经验证。

## 7. 如何阅读状态与测试

主页加载沿 `MainActivity → MainViewModel → CalendarRepositories.almanac → DailyRepository` 执行。小组件点击由 `RefreshAction` 入队，随后走 `SyncDateWorker → WidgetDataSyncHelper → CalendarRepositories.lunar`，`MyAppWidget` 独立订阅展示。网络适配器执行单次请求，DAO 负责持久化，缓存优先级和失败恢复由仓库协调。

| 状态或字段 | 含义 | 维护时避免的误读 |
| --- | --- | --- |
| `DateLoadResult.date` | 请求所属的公历日期 | 不能改成请求完成时重新计算的今天 |
| `DateLoadResult.data` | 该日期可展示的有效数据，可为空 | 非空不代表本次刷新或写盘成功 |
| `loading / error / cacheError` | 分别表示正在加载、网络/校验失败、缓存故障 | 不能合并成一个布尔值后丢失错误阶段 |
| `MainViewModel.selectedDate` | 页面目前选中并订阅的日期 | 不是最近一次网络返回的日期 |
| `WidgetImages.revision` | 进程内的头像失效通知序号 | 不是图片是否存在的依据，也不跨进程保存 |
| `PoemRepository.tokenRead` | 本实例已读取过缓存或主动使 Token 失效 | true 不保证磁盘读取成功或已有有效 Token |
| `PoemRepository.tokenDirty` | 内存 Token 的保存或删除尚未完成 | 待保存值可为 null，表示需要删除旧凭证 |
| `WidgetSyncResult.succeeded` | 今日数据、缓存操作与更新请求均无失败 | 不代表桌面宿主已经完成绘制 |

测试函数的 KDoc 说明触发条件与预期结果；内部注释只补充不直观的时序和故障注入点。`src/test` 是 JVM 用例，`src/androidTest` 需要 Android 环境，`src/debug` 中的预览用于观察样例布局，三者用途不同。

- `StandardTestDispatcher` 与 `testScheduler` 让仓库、页面和断言共享虚拟时间。`advanceTimeBy` 推进时钟，紧随其后的 `runCurrent` 执行该时刻到期的任务；不要改成真实等待来重现竞争。
- `CompletableDeferred` 是测试中的时序握手：先确认旧图片编码或明日预取已经开始，再发起会产生竞争的新操作。它使测试验证指定顺序，而不是碰运气触发线程交错。
- `DailyRepositoryTest.Cache` 用独立开关模拟读、写、清理和取消。`prunes` 统计清理尝试次数，`writes` 统计成功进入写入的次数，断言计数时需区分。
- `MainViewModelTest.Cache.prune` 故意不执行清理，页面用例只验证状态传递；保留范围由仓库测试覆盖。`ViewModelStore.clear()` 与恢复 Main 调度器用于隔离用例。
- HTTP 用例的 `MockEngine` 校验真实请求参数和认证头，再返回预设响应；不会验证线上服务可用性。客户端由创建它的测试关闭，日志用例还等待内部协程结束后再断言完整输出。
- `ExampleUnitTest` 与 `ExampleInstrumentedTest` 保留为基础环境用例，分别验证本地断言与目标 Context 包名；不要将它们计作日历、数据库或桌面行为的覆盖证据。

## 8. 构建、资源与注释的维护位置

| 文件或目录 | 负责的内容 | 阅读提示 |
| --- | --- | --- |
| [settings.gradle.kts](../settings.gradle.kts) | 模块组成、插件仓库、依赖仓库 | 插件解析与普通依赖下载分别配置 |
| [根构建脚本](../build.gradle.kts) / [版本目录](../gradle/libs.versions.toml) | 插件别名与统一版本 | 声明库别名不等于已经引入，实际使用由各模块依赖决定 |
| 各模块 `build.gradle.kts` | 编译配置、依赖范围、测试与压缩 | Java 编译目标和运行 Gradle 的 JDK 是两项配置；预览依赖保持 Debug 范围 |
| [gradle.properties](../gradle.properties) | 构建进程、AndroidX 与资源类设置 | 构建 JVM 的网络属性不等于应用内 Ktor 配置 |
| [app Manifest](../app/src/main/AndroidManifest.xml) | 权限、Application、页面与接收器 | 三个库 Manifest 当前没有独立注册项 |
| [应用 R8 规则](../app/proguard-rules.pro) | 最终 APK 压缩时保留框架入口 | 库的 `consumer-rules.pro` 随 AAR 传递；库自身的 `proguard-rules.pro` 作用范围不同 |
| [构建 CI](../.github/workflows/android.yml) 和 [迁移 CI](../.github/workflows/room-migrations.yml) | Debug/Release、JVM 测试、Lint 和设备迁移 | 迁移工作流在 API 34 上执行 `:Module_Base:connectedDebugAndroidTest` |
| [One UI 8.5](../Appwidget/src/main/res/xml/my_app_widget_info.xml) / [One UI 9](../Appwidget/src/main/res/xml/one_ui_9_app_widget_info.xml) | 宿主尺寸、缩放和添加列表预览 | 两个入口各用一份静态预览，实际桌面按对应的 Kotlin 参数绘制 |
| [小组件渐变](../Appwidget/src/main/res/drawable/widget_gradient_background.xml) / `values`、`values-night` | 背景绘制与日夜色值 | 页面主题与 Glance 使用不同入口，不能只看页面色板判断组件颜色 |
| [备份规则](../app/src/main/res/xml/backup_rules.xml) / [数据提取规则](../app/src/main/res/xml/data_extraction_rules.xml) | 应用备份及设备迁移范围 | 与数据库文件名、头像路径和 Token 存储身份一起检查 |

新增注释按以下约定维护：类说明职责、数据来源和生命周期；函数首句说明动作，`@param` 标明单位、空值和约束，`@return` 标明实际返回值或异步结果去向；关键步骤解释执行顺序、所有权和失败处理。无参数函数不添加虚构的入参说明，简单表达式不逐行重复语法，历史调整经过放在提交记录或修复报告中。

自动生成的 Room schema、编译产物、Gradle Wrapper 和二进制图片保持原样；JSON schema 不支持注释，其迁移意图应写在 `AppDataBase` 与迁移测试旁。本次资源文件逐字节保留，资源职责在本导航中补充，避免为增加说明而重写图标或布局文件。
