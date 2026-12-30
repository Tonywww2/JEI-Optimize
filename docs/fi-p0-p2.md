# FI P0–P2 实施与验证记录

2026-12-30 · Just Enough Threads 0.15.0 · [分期计划](fi-architecture-0.15.0.md) · [稳定性评估](cpu-stability-0.15.0.md) · [CR-9](tasks/parallel-tasks.md#7-change-log-cr)

> 本文记录首期的逻辑解环和稳定性修复。之后的 [CR-10 严格 FI 迁包](fi-strict.md) 已更新实际包名、加载器入口和检查范围。当前目录及 R1–R5 规则见[架构说明](../ARCHITECTURE.md)。

首期在三个 Stonecutter 节点共用的源码树中建立逻辑分层，保留当时的加载器入口、Mixin 包名、插件 UID 和配置文件名。以下数字均为首期结果。

## P0 基线

审查基点为 `b60df73`。保留重构前的[类依赖图](audit-0.15.0/dependencies.csv)、[JEI 启动 ABI 记录](audit-0.15.0/jei-abi.csv)和[配置及资源清单](audit-0.15.0/config-and-resources.json)。本次核对了 63 个配置键、默认值、取值范围，以及各版本成品中的加载器 TOML、Mixin JSON、语言文件和存在的 `pack.mcmeta`，内容均未变化。自动生成的 refmap 不参与哈希比较。

## P1 解环与 P2 职责划分

| 范围 | 实现及约束 |
|---|---|
| 入口 | [ModInfo](../src/main/java/com/tonywww/jeioptimize/core/ModInfo.java) 持有 ID、文件名和原日志类别。`JeiOptimize.MOD_ID` 和 `LOGGER` 继续对外提供。早期配置仅用可内联的常量。 |
| 资源与索引 | [ResourceRevision](../src/main/java/com/tonywww/jeioptimize/core/runtime/ResourceRevision.java) 成为唯一修订号来源。原 Bootstrap 读写方法保留委托。索引构建器和诊断共用 [ElementAppender](../src/main/java/com/tonywww/jeioptimize/core/index/client/ElementAppender.java)，原嵌套接口保留为子接口。 |
| 启动 | [启动驱动](../src/main/java/com/tonywww/jeioptimize/platform/jei/client/JeiOptStartupDriver.java) 管理世代、单线程启动、错误处理与退出。[诊断模块](../src/main/java/com/tonywww/jeioptimize/core/diagnostics/client/JeiOptStartupDiagnostics.java) 管理启动日志、注册统计与计时。 |
| 能力 | [启动契约](../src/main/java/com/tonywww/jeioptimize/platform/jei/selection/StartupMixinContracts.java) 一次判定生命周期、插件路由和发布变体。选择顺序不影响结果。注入后检查实际调用，发现缺失时关闭异步。可独立工作的同步生命周期和插件包装保留。 |
| 发布 | [启动执行器](../src/main/java/com/tonywww/jeioptimize/core/runtime/client/JeiOptExecutors.java) 在任务结束时释放该任务的回调与安装动作。[发布协调器](../src/main/java/com/tonywww/jeioptimize/core/publication/client/JeiOptRuntimePublication.java) 在索引完成后让客户端串行执行回调、安装 runtime、更新现代版运行标志、刷新网格。 |

### 结构验收

每条边表示去重的外层类引用，内部类折叠到所有者。重构前四张图各有两个类级环，分别含 7 个和 2 个类。下表为最终结果。

| 检查对象 | 类间边 | 类级环 | FI 模块环 | R1 逆向或封闭层横向依赖 | R2 低层引用入口 | Mixin 通用项 + 客户端项 |
|---|---:|---:|---:|---:|---:|---:|
| 共享源码 | 392 | 0 | 0 | 0 | 0 | — |
| Forge 1.20.1 成品 | 383 | 0 | 0 | 0 | 0 | 63 + 24 |
| NeoForge 1.21.1 成品 | 379 | 0 | 0 | 0 | 0 | 63 + 24 |
| NeoForge 26.1.2 成品 | 377 | 0 | 0 | 0 | 0 | 60 + 22 |

[架构检查](../src/test/java/com/tonywww/jeioptimize/TooltipArchitectureTest.java) 随各节点 `runTooltipAbiTest` 扫描编译目录，检查类与模块循环、层级方向和入口依赖。表中另用 FI 共享源码扫描和 JDK 25 `jdeps --multi-release base -filter:none -verbose:class` 复核最终成品。扫描阶段和工具不同，边数可以不同。以上结论针对 FI 模块与类，物理包仍有相互引用。反射、运行时行为和 R3–R5 不在这项自动检查内。

## P0 稳定性修复

- **首次升级**　早期选择先读 `justenoughthreads-client.toml`，仅在确认文件不存在时读取 `jei_optimize-client.toml`。加载器负责稍后的复制。早期未选中的 Mixin 需重启才能启用。启动快照中的配置按世代读取，GTCEu 在准备批次时再检查运行期开关。
- **异步回退**　验证 `start/stop` 签名、`Sending Runtime` 对应的回调、唯一的 `Internal.setRuntime` 及现代版随后的 `running=true`。缺失、重复或次序不符时保留 JEI 同步启动。`.105` 和 `.111` 的单参数搜索写入接口保留原生过滤器。
- **多个过滤器**　[构建器](../src/main/java/com/tonywww/jeioptimize/core/index/client/AsyncIngredientFilterBuilder.java) 单独跟踪各个构建，同一搜索对象拒绝第二个活动写入者。进度累计，全部安装成功才释放该批的等待者。后来的插件可以打开新的发布屏障。
- **取消与重入**　[客户端队列](../src/main/java/com/tonywww/jeioptimize/core/runtime/client/JeiOptClientTickQueue.java) 记录世代、清空次数与所属 future。清空时在锁外取消，终止的任务和过期的 compact 不会重新入队。旧启动请求不能替换新启动。清理步骤独立收集异常，检测到新世代后停止操作。
- **安装期间重载**　[过滤器发布](../src/main/java/com/tonywww/jeioptimize/core/publication/client/JeiOptFilterBootstrap.java) 在客户端捕获连接、语言和资源修订，安装后按需重建，再刷新。每个可能重入的步骤之后都检查世代和连接。Legacy 和 Modern 在 GUI 注册之外的启动线程分支也走同一路径，只有启动线程可以等待。

## 基础验证

`verifyAllVersions` 通过，三个节点分别执行 17、17、16 个独立 Java 测试入口。`TooltipArchitectureTest`、`TooltipStartupAbiTest`、`TooltipRecipeCatalystAbiTest` 和 `TooltipReturnCallbackAbiTest` 由 `TooltipAbiTest` 调用。故障用例包含旧配置首次读取、新旧并存、不可读文件、启动 ABI 变化、两个独立构建、清队列唤醒、重入清理和安装时重载。

| 节点 | 本次抽查的真实 JEI 包 | 判定结果 |
|---|---|---|
| Forge 1.20.1 | 15.20.0.105、15.20.0.111 | 旧式发布。搜索使用原生实现，跳过缺少 `isActive` 的网格注入 |
| Forge 1.20.1 | 15.20.0.120、15.74.0.228 | 分别为旧式发布与 Legacy 过滤、现代发布与 Direct 过滤 |
| NeoForge 1.21.1 | 19.27.0.340 | 旧式发布与 Legacy 过滤 |
| NeoForge 26.1.2 | 29.43.0.107 | 现代发布与 Factory 过滤 |

一次 Forge 1.20.1 + JEI 15.74.0.228 隔离存档冒烟通过。实际启用异步启动，2,644 条原料完成分批写入并刷新 7 个存储，`fallback=false`。日志确认客户端回调、安装、侧栏绘出、内置 120 次查询完成和正常退出。收尾加固过期启动拒绝、状态字段改名判定及客户端游标后，重新打包三节点并复查 ABI、执行器与构建屏障。未再次进游戏，未做 NeoForge 实机、全量 44 包或性能压测。

### 复查命令

根目录使用项目支持的 JDK 和 Gradle Wrapper。单看架构和启动选择可运行 `.\gradlew.bat :1.20.1-forge:runTooltipAbiTest`。三节点构建与检查使用 `.\gradlew.bat verifyAllVersions`。传入额外样本时，每个版本使用独立的绝对路径列表，未提供时兼容原来的 `-PtooltipTest.jars`。

```powershell
.\gradlew.bat verifyAllVersions `
  "-PtooltipTest.jars.1.20.1=$forgeJars" `
  "-PtooltipTest.jars.1.21.1=$neo121Jars" `
  "-PtooltipTest.jars.26.1.2=$neo26Jars"
```

上面的三个变量分别是各节点的 JAR 绝对路径字符串，多个路径用分号分隔。负例会主动模拟缺失调用，产生同步回退警告。
