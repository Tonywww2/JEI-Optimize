# 0.15.0 审查附件与复测

这些文件放在文档目录，不加入生产或测试源码集。[架构方案](../fi-architecture-0.15.0.md)和[性能评估](../cpu-stability-0.15.0.md)给出结论。以下均在仓库根目录执行。不要把个人存档用于压测。

> [当前检查](../../ARCHITECTURE.md)使用仓库根目录的 `./gradlew architectureCheck`。下方 `layers.txt`、依赖边和 ABI 表记录迁移前的快照。重放历史审查时使用对应版本的源码。两份 Java 存储探针的 import 已更新到[新位置](../fi-package-map.tsv)。

## 严格 FI 后的性能对照

[实测报告](../performance-p0-p2-0.15.0.md)说明对照版本、测量窗口和局限。可用 `java scripts/StartupProfileSummary.java before.jfr after.jfr` 汇总启动阶段。

- [fi-phases.csv](fi-phases.csv) 每行对应一个启动阶段。以 `case` 和 `variant` 区分环境和前后版本，同组各行的侧栏时间、进程 CPU 和帧统计共用同一窗口。
- [fi-queries.csv](fi-queries.csv) 保存每组第十轮的查询、结果数与有序栈摘要。空白查询表示清空搜索框。
- [fi-storage-recovered.txt](fi-storage-recovered.txt) 列出 ATM11 对照日志中报错、优化后可在 JEI 工作台类别查到的配方。

## Forge 和 ATM11 回退调查

[调查报告](../startup-regressions-0.15.0.md)区分历史录制与同一构建的开关对照。[启动数据](regression-startup.csv)的每一行对应一个客户端进程，前缀 `old-` 表示旧录制。注册、提取和收尾计时可能重叠。[搜索差分](regression-queries.csv)的匹配列用 1 表示相同，用 0 表示有差异。查询编号与 [fi-queries.csv](fi-queries.csv) 一致。

## 依赖和 ABI

- [layers.txt](layers.txt) 使用 FI ArchitectureCheck 的规则格式，以当前类名表达目标归属。使用 FI 模板时把检查器的包替换为 `com.tonywww.jeioptimize`，在临时目录编译。用 `--layers docs/audit-0.15.0/layers.txt --no-moves --references` 导出有向边，用 `--list` 预检 R1，并用空基线核对 R2。此表没有为 R3、R4 的项目化改造配置豁免。布局和版本检查仍需按主报告适配。
- 成品对照用 JDK 25 的 `jdeps --multi-release base -filter:none -verbose:class <jar>`。只保留两端均为 `com.tonywww.jeioptimize.` 前缀的边，在第一个 `$` 前截断内部类名，去自环、去重，分别按类名和完整包名计算强连通分量。
- [dependencies.csv](dependencies.csv) 中 `from → to` 表示静态引用，`shared` 和三个版本列的 1 表示该图里出现了该引用。模块来自原包名上的候选分层。R2 只标低于入口层的引用，R1 排除入口接线并检查方向和封闭层横向引用。模拟时将主文列出的四组边的终点逐步改成 ModInfo、PendingCallbacks、ResourceRevision、ElementAppender，后面三个在原 runtime、runtime、index 包内。另加发布类到 PendingCallbacks、Bootstrap 到 ResourceRevision、构建器到 ElementAppender 的三条边。每一步重新计算分量。没有解析反射和字符串拼接出来的引用。
- [jei-abi.csv](jei-abi.csv) 记录按加载器分组的 JAR 抽样。先跑相应节点的 `runTooltipAbiTest`，参数为 `"-PtooltipTest.jars=<绝对路径1>;<绝对路径2>"`。断言遇错即停，失败后逐包重跑。不要把不同目标的 JAR 混交给同一个任务。
- 另用 ASM 按指令出现顺序检查 `JeiStarter.start()V`。C 指 `PluginCaller.callOnPlugins(String,List,Consumer)V`，S 指加载常量 `Sending Runtime`，I 指 `Internal.setRuntime(IJeiRuntime)V`，R 指 `ICONST_1` 后写入 `JeiStarter.running:Z`。这是线性指令形状，不能证明所有控制流均可达，也不代表运行时其他 Mixin 不会改写。

## 三节点客户端

[逐轮记录](client.csv) 分为 Forge 先导组 pilot、Forge 正式组 cpu 和两个 NeoForge 组 neo121、neo26。先导组只用 JFR，正式组还启用 [StartupCpuSampler.java](StartupCpuSampler.java)。每个版本分别固定世界副本、选项和 JEI 配置。预置配置中的开关取值见[性能评估](../cpu-stability-0.15.0.md)。先确认客户端能进入世界并自动退出。

1. 使用 JDK 17，在临时输出目录编译采样器。它不注册字节码转换器，只读本次 JVM 的计数器。

```powershell
$out = 'build/jet-cpu-replay'
New-Item -ItemType Directory -Force "$out/classes" | Out-Null
javac -encoding UTF-8 -d "$out/classes" docs/audit-0.15.0/StartupCpuSampler.java
"Premain-Class: StartupCpuSampler" | Set-Content -Encoding ascii "$out/agent.mf"
jar cfm "$out/cpu.jar" "$out/agent.mf" -C "$out/classes" StartupCpuSampler.class
```

2. 通过临时 Gradle init 脚本只在 `1.20.1-forge:runClient` 的 JavaExec 上加以下 JVM 参数。配置独立运行目录，`-PcompatTest.benchmark=true` 自动打开背包并在 120 次查询后退出。指定 `-Pjei.runtime.1.20.1=15.74.0.228`，本地仅有 JAR 时可在临时脚本为这个坐标声明本地 Ivy 仓库。Loom 需要通过 `-PcompatTest.runtimeModJars.1.20.1=<路径>` 显式提供 JEI 内嵌的 MezzConfig 0.6.6。

```groovy
allprojects { p ->
    if (p.name == '1.20.1-forge') {
        p.tasks.withType(JavaExec).configureEach { t ->
            if (t.name == 'runClient') {
                t.jvmArgs("-javaagent:" + new File(rootDir, 'build/jet-cpu-replay/cpu.jar').absolutePath + "=cpu.csv",
                    "-XX:StartFlightRecording=name=JET,settings=profile,dumponexit=true,filename=recording.jfr",
                    "-Xms1G", "-Xmx4G", "-XX:FlightRecorderOptions=stackdepth=128")
            }
        }
    }
}
```

3. 示例命令假定 `run01` 中已有 `saves/case120`、`options.txt` 和目标配置，init 脚本、依赖和测试世界路径均按本机替换。JFR 与 cpu.csv 输出在独立运行目录。

```powershell
.\gradlew.bat --offline --no-daemon --max-workers=4 -I "$out/cpu.init.gradle" :1.20.1-forge:runClient `
  "--args=--quickPlaySingleplayer case120" "-Pjei.runtime.1.20.1=15.74.0.228" `
  "-PcompatTest.runDirectory.1.20.1=$out/run01" "-PcompatTest.benchmark=true" `
  "-PcompatTest.runtimeModJars.1.20.1=$out/mezz_config-1.20.1-forge-0.6.6.jar"
java scripts/AnalyzeTooltipJfr.java "$out/run01/recording.jfr"
```

4. 以 `latest.log` 中 `Starting JEI...` 为时间零点，对齐同一 JVM 的 JFR `jet.Benchmark` 事件。inventory 是日志的 `JET benchmark inventory opened`，side 与 world 分别取 `sidebar-drawn`、`world-ready`。wall 和 CPU 均以毫秒计。取每个端点最近的 cpu.csv 样本，对累计纳秒差除以一百万。skew 记录两端较大的时间偏差。process 包含渲染、启动、集成服、编译和 GC 等线程，不能再加上 render 和 start。start 采用最后一次有效读数，可能漏掉线程结束前不足一个采样间隔的 CPU。
5. maxTick 只统计从 world 到 side 之间结束的 tick。peakFrame 取与该区间有交集的完整帧间隔。两者都可能漏掉 world 之前的同步阻塞。`tickRender` 是最长 tick 两端采样的渲染线程 CPU 差，短于 150 ms 的 tick 留空。`tickSkew` 是两端最大时间偏差。query95 为 120 个查询耗时的最近秩 P95。queryMax 是其中最大值。另检查每个关键词恰好出现十次且命中数量稳定，按时间排序后比较整串数量。

NeoForge 组使用相同的 JVM 参数，把临时脚本中的节点替换为 `1.21.1-neoforge` 或 `26.1.2-neoforge`。用各节点自身默认 JEI 和加载器，无需 Forge 的覆盖参数。本次将两组 `checkworld` 分别复制到独立的运行目录，1.21.1 使用 6 / 5 的渲染和模拟距离，26.1.2 的 fancy 预设最终为 16 / 12。按运行后的选项和日志确认。不要混用两个节点的世界。

```powershell
.\gradlew.bat --offline --no-daemon --max-workers=4 -I "$out/cpu.init.gradle" :1.21.1-neoforge:runClient `
  "--args=--quickPlaySingleplayer checkworld" "-PcompatTest.runDirectory.1.21.1=$out/run121" "-PcompatTest.benchmark=true"
.\gradlew.bat --offline --no-daemon --max-workers=4 -I "$out/cpu.init.gradle" :26.1.2-neoforge:runClient `
  "-PcompatTest.world=checkworld" "-PcompatTest.runDirectory.26.1.2=$out/run26" "-PcompatTest.benchmark=true"
```

### 复核原始窗口

使用 JDK 25 在采集时区运行 [ClientSummary.java](ClientSummary.java)。传入组名及同一组按顺序排列的目录名。每个目录包含 `recording.jfr`、`logs/latest.log`、`config/justenoughthreads-client.toml` 和正式组的 `cpu.csv`。一个 JVM 一次登录。标准输出为 CSV，标准错误输出 12 个命中数。脚本根据同一组首轮校验每个位置的命中数量，未读取结果对象的内容。对照仓库已有分析器的查询 P95、最长 tick、最长帧及各窗口样本数。

```powershell
java docs/audit-0.15.0/ClientSummary.java cpu "$out/run01" "$out/run02" "$out/run03"
```

| 逐轮表其他字段 | 定义 |
|---|---|
| filter / finish / slow | 分批日志的 totalMs、flushMs 或 sealMs、slowestMs。无该阶段则留空。totalMs 含等待 |
| gcPause | 从 JEI 开始至侧栏，期间开始的 GC 事件 sumOfPauses 之和 |
| frameSamples / tickSamples | world 至 side 的帧间隔数和 tick 数，计算规则同仓库分析器 |
| firstIron / warmIron | 第一次非空查询 `iron` 耗时，及后九次同词查询耗时的中位数 |
| readyFrame95 / readyWall | 侧栏到 query-start 的帧间隔 P95 和窗口长度 |
| ready / complete 前缀的 Process、Render、Startup、Skew | 前者从侧栏到 query-start，后者从 JEI 开始到 complete。各自记录进程 CPU、渲染线程 CPU、启动线程 CPU 和两端最大采样偏差 |
| ironCpu / ironLuceneCpu | 首次 iron 对应渲染线程的有栈 ExecutionSample 事件数、其中含 LuceneSearchStorage.getSearchResults 的数量。单位是事件数 |
| ironAlloc / ironLuceneAlloc / ironLuceneLoaderAlloc | 相同窗口的有栈 ObjectAllocationSample 事件数、其中含相同 Lucene 方法的数量、同时含 ModuleClassLoader.findClass 的数量。未经权重折算，不能代表分配字节数 |

首次搜索窗口按查询事件提交时间减去记录的耗时估算，存在事件提交开销。每轮支持核对的是实际运行模式和结果数量。完整 JFR、开发世界、游戏及依赖 JAR 不随文档分发。

### 重载、旧版与失败用例

重复客户端步骤时每轮都用新副本。重载组额外提供 `-PcompatTest.reloadDuringIndex=true`，把分批预算改为 1 ms、进度粒度改为 100，增加触发窗口。必须同时看到 `JET benchmark reloading during indexing`、`index verified`、`missing=0` 和 120 次查询完成的标记。该测试由 [IndexReloadCheck](../../src/main/java/com/tonywww/jeioptimize/dev/client/IndexReloadCheck.java) 比较同一客户端内元素的对象身份，并在字段可用时核对缓存的键集合。不能证明跨进程排序、额外组件或所有插件回调均正确。

旧版组使用 Forge 的 `-Pjei.runtime.1.20.1=15.20.0.105`，不传较新版本的 MezzConfig 和重载参数。先用默认查询脚本，再额外指定 `"-PcompatTest.tooltipPrefix=#"`。对照 JEI 配置和实际命中数，核实启动版本、原生过滤回退、侧栏和提示搜索。这里的启动测试与对字节码运行 `TooltipAbiTest` 的断言分别计数。要重现断言验证，在独立副本里仅把 `TooltipAbiTest` 第 263 和 330 行的 .111 条件扩展到精确文件名 `jei-1.20.1-forge-15.20.0.105.jar`，用原测试类路径编译，并把临时输出目录放到类路径最前，再运行 21 个 Forge 样本。`jei-abi.csv` 始终记录仓库原始测试结果。

以下是独立 JVM 内的测试配方，仅用于重现审查结论。可使用 Forge 的 `runTooltipAbiTest` 类路径。每组在空的临时运行目录启动，避免读取日常客户端配置。

1. 对每个变体新建 `JeiOptMixinPlugin`。仅读取 JAR 中的 `JeiStarter` 和 `PluginCaller`，以 ASM 的 ClassNode 放入测试实例的 targetCache，分别保持原状或只改变一处。在 start 指令内将调用名 setRuntime 改为 installRuntime，或将常量 Sending Runtime 改为 Announcing Runtime，或把 PUTFIELD running 的目标名改为 started 且仍保留字段定义。对照删除调用者的 callOnPlugins 方法。先把异步能力置为 false，按主入口、回调、旧发布、新发布、插件调用者的顺序调用 shouldApplyMixin，再检查能力值。只检验选择逻辑，不加载或执行修改后的类。
2. 取 `JeiOptRuntimeState.currentGeneration()`，用同一值初始化新的 FilterBuildGate 和 StartupProgressState。连续两次以空元素列表、空的可见性回调和空追加回调调用 buildBudgetedAsync，把各自返回的 future 注册在屏障上。先取得 completion，再手动成功完成第二个 future，检查第一个的取消状态和组合完成状态。不要推进客户端 tick，结束时清队列。
3. 用启动执行器提交调用 awaitNextClientTick 的任务，在 finally 中通知退出。以队列长度等于 1 确认等待已经建立，在不推进 tick 的条件下只清队列并等 250 ms。再取消启动并等 1 秒。测试结束必须保证启动任务已退出。
4. 只提供旧名配置文件，把 general.enabled 与 syncOptimizations.batchGtceuRecipeRegistration 都写成 false。调用 EarlyMixinConfig.get 两次，分别传入这两个路径，默认值 true。在本 JVM 内把文件复制到新名后重读，再在新 JVM 里重读。该试验模拟配置迁移的文件操作，未调用加载器的全部配置生命周期。

## 隔离的存储实验

[StorageProbe.java](StorageProbe.java) 调用项目中的 `DirectSearchStorages.flush`。用同机 JDK 17、Forge 节点编译目录、JEI 15.74.0.228 完整 JAR 和 Log4j API 2.19.0。例中的 `$jei` 和 `$log4j` 分别是两个依赖的本地路径。先完成 Forge 编译。

```powershell
$cp = "$out/classes;versions/1.20.1-forge/build/classes/java/main;$jei;$log4j"
javac -encoding UTF-8 -proc:none -cp $cp -d "$out/classes" docs/audit-0.15.0/StorageProbe.java
java -Xms512m -Xmx1g -cp $cp StorageProbe 3944
java -Xms512m -Xmx1g -cp $cp StorageProbe 3944 prime
```

将 3944 换为 90000 重复。每种规模每组各六个新 JVM，奇数轮先 plain，偶数轮先 prime。每次都新建存储，计时区间只有 flush，不含 put、分配输入和查询。prime 先单独刷新仅有一条记录的存储，再测目标规模。`first` 和 `second` 之间执行查询验证。plain 另跑四次预热后按 1、4、4、1 的顺序重复两组。每个 JVM 内先取同类四次的中位数，再取六个 JVM 的中位数。[原始输出](storage.csv) 含各次写入墙钟、最大单次时间、线程与进程 CPU、线程分配和 JVM 新加载类数。不要用进程 CPU 代替主线程阻塞时长。

### 首次非空搜索

[QueryProbe.java](QueryProbe.java) 使用上述同一套类路径。先构造并刷新一个独立的 3,944 键存储，40 个键含 iron。plain 直接搜 iron 再重复一次。prime 先搜一次必定没有命中的 notfound，再进行同样两次查询。用实际返回的 ID 位图对照预期。每个 JVM 完成一个模式，六轮交错顺序相同。分配量单位为 KiB。线程 CPU 为零表示计数器在该短时间内没有可见增量。合计只到首次命中为止。详见[原始数据](queries.csv)。

```powershell
javac -encoding UTF-8 -proc:none -cp $cp -d "$out/classes" docs/audit-0.15.0/QueryProbe.java
java -Xms512m -Xmx1g -cp $cp QueryProbe plain
java -Xms512m -Xmx1g -cp $cp QueryProbe prime
```
