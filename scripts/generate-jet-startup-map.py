"""Regenerate the offline JET review atlas. Run python scripts/generate-jet-startup-map.py."""
from pathlib import Path
from xml.etree import ElementTree
from html import escape
import csv
import json
import re

ROOT = Path(__file__).resolve().parents[1]
DOC = ROOT / 'docs'
SOURCES = ROOT / 'src/main/java/com/tonywww/jeioptimize'
CLASSES = {p.stem: p for p in SOURCES.rglob('*.java')}
W, H = 1560, 1096
# Ink, line and tint. Connections remain distinguishable on monochrome printouts.
COL = {
    's': ('#234fa2', '#98b4e4', '#eef4ff'),
    'c': ('#006856', '#86c7b7', '#e8f8f2'),
    'w': ('#6541a1', '#bfa5e4', '#f5f0fe'),
    'b': ('#a03821', '#eea895', '#fff1e9'),
    'x': ('#475f6d', '#b7c8d1', '#f0f4f6'),
    'q': ('#805100', '#d5b163', '#fff7dd'),
}
INK = '#102f3a'
MUTED = '#476270'
RULE = '#d8e2e4'
SEA = '#007666'
WHITE = '#ffffff'
PAPER = '#f9fbfb'
GRAPH = '#516b78'
views, nodes, pairs = [], {}, []
problems = []
boxes, routes = {}, []
parts, edges = [], []
names = ['启动与线程', '配方与反查', '搜索与失效', '发布与首帧', '跨包证据']
font = '"Microsoft YaHei UI","PingFang SC","Noto Sans CJK SC","Source Han Sans SC","Microsoft YaHei",Arial,sans-serif'
STYLE = 'text{font-family:' + font + ';font-variant-numeric:tabular-nums} .value{font-family:Arial,sans-serif;font-variant-numeric:tabular-nums}'

def n(x):
    return format(x, '.2f').rstrip('0').rstrip('.')

def span(t, size):
    return sum((1.03 if ord(c) > 255 else .34 if c in " .:|',ilI![]" else .84 if c in 'MW@&%' else .665 if c.isupper() else .59) for c in t)*size

def text(x, y, t, size=17, color=INK, weight=400, width=None, align='start', number=False):
    if width:
        size = min(size, size * width / max(1, span(t, size)))
        if size < 14.25:
            problems.append(('small type',round(size,1),t))
    used = span(t,size)
    left = x - (used if align=='end' else used/2 if align=='middle' else 0)
    if left < -1 or left+used>W+1 or y>H or y<size:
        problems.append(('canvas',t))
    style = ' class="value"' if number else ''
    parts.append(f'<text x="{x}" y="{y}" font-size="{n(size)}" font-weight="{weight}" fill="{color}" text-anchor="{align}"{style}>{escape(t)}</text>')

def rect(x,y,w,h,color=WHITE,line='none',radius=10,more=''):
    assert -1 <= x and x+w <= W+1 and 0 <= y and y+h<=H+1
    parts.append(f'<rect x="{n(x)}" y="{n(y)}" width="{n(w)}" height="{n(h)}" rx="{radius}" fill="{color}" stroke="{line}" {more}/>')

def line(x1,y1,x2,y2,color=RULE,weight=1,dotted=False):
    dash = ' stroke-dasharray="4 5"' if dotted else ''
    parts.append(f'<path d="M{x1} {y1}L{x2} {y2}" fill="none" stroke="{color}" stroke-width="{weight}"{dash}/>')

def pill(x,y,t,color='x',w=56):
    ink,border,tint = COL[color]
    rect(x,y,w,25, tint,border,5)
    text(x+w/2,y+18,t,15,ink,700,w-8,'middle')

def begin(title,desc,leg):
    parts.clear()
    edges.clear()
    boxes.clear()
    routes.clear()
    rect(0,0,W,H,PAPER,'none',0)
    rect(0,0,W,6,SEA,'none',0)
    rect(48,33,54,43,INK,'none',8)
    text(75,62,f'{len(views)+1:02d}',23,WHITE,700,40,'middle',True)
    text(119,65,title,33,INK,700,815)
    text(48,104,desc,18,MUTED,400,1464)
    right = W-46
    for k,t in reversed(leg):
        width = int(span(t,16))+30
        rect(right-width,45,13,13,COL[k][0],'none',3)
        text(right-width+21,58,t,16,COL[k][0],600,width-19)
        right -= width+17
    assert right>770
    line(48,124,W-48,124)
    line(48,1048,W-48,1048)
    text(48,1078,'JET   /   JUST ENOUGH THREADS     •     0.15.2 工作树     •     历史样本均早于本轮变更',16,MUTED,600,890)
    text(W-48,1078,f'{names[len(views)]}     /     {len(views)+1}  ·  05',17,INK,600,500,'end')
    parts.append('<!-- edges -->')

def finish():
    for a,b,path in routes:
        assert a in boxes and b in boxes
        for (x,y),(u,v) in zip(path,path[1:]):
            assert x==u or y==v
            for key,(l,t,w,h) in boxes.items():
                if max(l+1,min(x,u))<=min(l+w-1,max(x,u)) and max(t+1,min(y,v))<=min(t+h-1,max(y,v)):
                    problems.append(('edge intersects',a,b,key))
    views.append(''.join(parts).replace('<!-- edges -->',''.join(edges)))

def detail(idx,title,body,check,refs,related=''):
    assert idx not in nodes
    src = []
    for file in refs.split():
        p = CLASSES[file] if '.' not in file else DOC / file
        p = p.resolve()
        assert p.is_file(), p
        src.append([p.name,('../' + p.relative_to(ROOT).as_posix()) if not p.is_relative_to(DOC) else p.relative_to(DOC).as_posix()])
    nodes[idx] = dict(title=title,body=body,check=check,src=src,page=len(views),related=related.split())
    parts.append(f'<g id="{idx}" data-key="{idx}" class="node"><title>{escape(idx+"  "+title)}</title>')

def node(idx,x,y,k,title,label,body,check,refs,related='',w=302,h=82):
    labels=label.split('|')
    assert h>=82+22*(len(labels)-1)
    boxes[idx] = x,y,w,h
    color,border,tint = COL[k]
    detail(idx,title,body,check,refs,related)
    rect(x,y,w,h,tint,border,10,'class="surface" stroke-width="1.45"')
    rect(x+14,y+14,42,25,color,'none',5)
    text(x+35,y+32,idx,15.5,WHITE,700,36,'middle',True)
    text(x+68,y+33,title,20.5,INK,700,w-83)
    for i,t in enumerate(labels):
        text(x+15,y+62+i*22,t,16.8,MUTED,400,w-30)
    parts.append('</g>')

def via(a,b,port='rl',style='plain',turn=None):
    def point(item,side):
        x,y,w,h=boxes[item]
        return dict(l=(x,y+h/2),r=(x+w,y+h/2),t=(x+w/2,y),b=(x+w/2,y+h))[side]
    (x,y),(u,v) = point(a,port[0]),point(b,port[1])
    path=[(x,y)]
    if turn is not None:
        if port[0] in 'lr':
            path.extend([(turn,y),(turn,v)])
        else:
            path.extend([(x,turn),(u,turn)])
    elif x!=u and y!=v:
        path.append((u,y) if port[0] in 'lr' else (x,v))
    path.append((u,v))
    for prev,next_ in zip(path,path[1:]):
        assert prev!=next_, (a,b,path)
    routes.append((a,b,path))
    pairs.append([a,b,style])
    color, dashed = dict(plain=(GRAPH,''),opt=(COL['w'][0],'8 5'),back=(COL['x'][0],'4 5'),wait=(COL['b'][0],''))[style]
    d='M'+' L'.join(f'{n(xx)} {n(yy)}' for xx,yy in path)
    dash=f' stroke-dasharray="{dashed}"' if dashed else ''
    edges.append(f'<path data-a="{a}" data-b="{b}" class="link" d="{d}" stroke="{color}" fill="none" stroke-width="2.35" stroke-linejoin="round" marker-end="url(#head-{style})"{dash}/>')
    if style=='wait':
        px,py=path[-2]
        dx,dy=(1 if u>px else -1 if u<px else 0),(1 if v>py else -1 if v<py else 0)
        for off in (14,19):
            xx,yy=u-off*dx,v-off*dy
            edges.append(f'<path d="M{xx-6*dy} {yy-6*dx}l{12*dy} {12*dx}" stroke="{color}" stroke-width="2"/>')

def down(*keys,style='plain'):
    for a,b in zip(keys,keys[1:]):
        via(a,b,'bt',style)

def row(*keys,style='plain'):
    for a,b in zip(keys,keys[1:]):
        via(a,b,'rl',style)

def note(x,y,width,title,labels,color='x'):
    line(x,y,x+width,y,COL[color][1],1.5)
    text(x,y+28,title,19,COL[color][0],700,width)
    for i,s in enumerate(labels):
        text(x,y+56+i*24,s,16.7,MUTED,400,width)

def head(x,y,t,k,w):
    rect(x,y,6,20,COL[k][0],'none',2)
    text(x+15,y+17,t,17.5,COL[k][0],700,w-15)

def panel(x,y,w,h,k,tag,heading,lines):
    color,border,tint = COL[k]
    rect(x,y,w,h,tint,border,12)
    text(x+20,y+31,tag,16,color,700,w-40)
    text(x+20,y+66,heading,23,INK,700,w-40)
    for i,s in enumerate(lines):
        text(x+20,y+99+i*25,s,17,MUTED,400,w-40)

def band(y,tag,ttl,subtitle):
    pill(48,y,tag,'x',62)
    text(126,y+20,ttl,21,INK,700,495)
    text(1512,y+19,subtitle,16,MUTED,500,870,'end')

# 01  Sequence. The arrows are dependencies, not time to scale.
begin('JEI 如何从启动走到可用？','从 A0 开始读。向下为先后顺序，横向为交接。实线表示必经依赖，虚线表示条件支路，双短线标记必须等到结果的边界。', [('s','启动线程'),('c','客户端'),('w','工作线程'),('b','等待'),('x','原路径')])
a,b,c,d=48,438,828,1180
for x,k,t in [(a,'s','JEI 启动线程'),(b,'c','客户端线程'),(c,'w','后台任务或原路径'),(d,'q','读图时要问的问题')]:
    head(x,143,t,k,303)
y=[179+109*i for i in range(8)]
node('A0',b,y[0],'c','核验启动所有权','配置、字节码、线程、启动代次','Mixin 选择阶段检查 JEI 入口、回调和安装方法。启动驱动切换代次，复核客户端线程和已加载模组。仅在能够独占启动时安排异步任务。','是否同时加载了其他启动调度器？核对实际启用分支。','JeiOptMixinPlugin StartupMixinContracts JeiOptStartupDriver ClientPluginStages','P6')
node('A1',a,y[0],'s','重入一次 start','本代任务持有回调与安装动作','启动线程用本次代次重入 JEI。客户端继续执行游戏循环。任务失败时区分主动取消与真正的启动异常，并清理未提交数据。','使用 JEI 入口作为统一起点，另记从进世界到可用的总时长。','JeiOptStartupDriver JeiOptExecutors')
node('AX',c,y[0],'x','不接管启动','保留原流程或外部调度器','关闭异步启动、生命周期不完整、存在外部调度器或无法独占时不另开启动线程。独立算法仍受各自契约限制。','JEAsync 的实际组合仍待云端验证。','JeiOptMixinPlugin ClientPluginStages','P6')
node('A2',a,y[1],'s','配置与子类型','检查实际分派到的空默认方法','对 ALI 与 ProductiveTrees 的已知空回调，须同时核验 JEI 的转发代码、默认实现和插件继承关系。调用仍经计时、清理和异常处理。','省掉的线程切换是否只是把等待移到了下一次客户端操作？','PluginCallerMixin PluginStageContract ClientPluginStages')
node('A3',b,y[1],'c','有线程约束的回调','入队 → 执行完毕 → 启动线程恢复','其余需要客户端的调用逐项交接。原料注册、GUI 注册、字体和指定模组按阶段判断。客户端执行时必须保留插件上下文。','jet.ClientHandoff 分别记录 queuedNs、firstStartNs、lastEndNs、resumedNs。多片的 clientNs 为真正回调时间之和。','JeiMainThreadPluginPolicy PluginCallerMixin StartupProfile')
node('A4',a,y[2],'s','原料与额外原料','插件仍按 JEI 的实际顺序执行','额外原料阶段触发轻量预备工作。若该阶段没有进入，配方阶段还可触发。启动线程不等待推测结果。','第一份可证明稳定的输入何时出现？能否提前供给纯数据计算？','PluginCallerMixin OverlappedSearchText','S1')
node('A5',b,y[2],'c','预备静态文本','读取注册名、翻译和模组名称','只在客户端分片读取已知注册名与当前翻译，不提前调用动态提示或字体。大目录、堆余量与可用处理器决定是否扩展预建。','区分已准备条数、实际绑定数与因此省掉的工作。','OverlappedSearchText PreparedSearchText','S1 S2')
node('A6',c,y[2],'w','预建或预读','旧版名称树、可选排序位置','仅处理已冻结的字符串或整数。预备工作未完成、语言变化或搜索实现不匹配时按实时结果构建。','看任务是否在首次需要之前完成，同时检查争用。','OverlappedSearchText SearchOrderCache','S2 S3')
node('A7',a,y[3],'s','注册类别','匹配原始调用点和字体线程要求','当所有类别都需客户端、插件至少八个、JEI 迭代器可验证且当前没有 EMI 或 JEMI 时，可只提交一次。其他组合保持逐项策略。','ATM9 历史仅 4 / 160 个类别回调上客户端，不能强行把整段迁过去。','CategoryDispatchMixin ClientPluginStages','P2')
node('A8',b,y[3],'c','有序处理整段类别','每批到插件边界让出，整段唤醒一次','沿用原生调用器，按帧预算限制迭代器。前一插件完成后才进入下一插件，保留调用顺序与异常传播。','分开排队、批间空档和回调体。单个慢回调仍可能独占帧。','RuntimePluginSlice ClientPluginStages ClientFrameBudget','F1 F2')
node('A9',a,y[4],'s','生成并登记配方','默认串行，按原顺序写入反查表','先执行真实配方插件，再由 JEI 收集角色和反查数据。ALI 真实配方注册仍受客户端 tick 屏障保护。','比较生成、布局、UID、写表的独立耗时。','PluginCallerMixin ParallelRecipePlugins SharedRecipeIndex','R0 R6')
node('A10',c,y[4],'w','白名单并行收集','连续、可隔离、仅 addRecipes','只给满足配置与线程条件的连续插件组并行收集机会。启动线程负责回放登记，未知包装器、EMI 或 JEMI 继续走原调用器。','不应在已经产生副作用后重跑插件。','ParallelRecipePlugins','R1')
node('A11',a,y[5],'s','注册运行时','GUI 插件把过滤器构建交给客户端','GUI 注册作用域允许推迟过滤器建表，启动线程在既有屏障等待。缺少可识别的计时器时保留回调内部屏障。','检查等待是否覆盖真实工作，避免将相同时间重复相加。','JeiOptFilterBootstrap PluginCallerMixin','S4')
node('A12',b,y[5],'c','提取、建表与复核','分片处理可见性、提示、颜色、标签','动态调用与变更仍留在原线程。只在后端允许时交出纯数据工作。候选预热不属于必须等待的索引。','SDBF 历史提取窗口 19.92 秒，批内工作 7.71 秒。','AsyncIngredientFilterBuilder JeiOptFilterBootstrap','S5 S6 F4')
node('A13',c,y[5],'w','处理纯数据','有界写入或整数排序，结果需复核','支持的搜索实现可在后台消费冻结文本，初始空查询排序可使用整数键。第三方存储保持自身匹配和移除行为。','计算要与客户端重叠，不能把延迟转嫁给首搜。','TooltipIndexPipeline InitialIngredientOrder','S7 S8')
node('A14',a,y[6],'b','等待全部必要索引','安装完成才允许依赖方继续','新过滤器被跟踪到安装和刷新完成。Sending Runtime 及最终发布也复核就绪状态，不能直接去掉屏障。','看 await-index 与 extract 的区间交集，排队不等于 CPU 成本。','JeiOptFilterBuildGate JeiOptFilterBootstrap JeiStarterRuntimeCallbacksMixin','S9 S10')
node('A15',b,y[6],'c','安装过滤器','校验代次、连接、资源与语言','连接或代次失效时放弃旧结果。资源或语言变化时修复实时元素缓存，继续正确刷新。','检查取消后是否仍有旧结果被显示。','JeiOptFilterBootstrap JeiOptRuntimeState','S9 SX')
node('A16',a,y[7],'s','交付运行时','暂存回调与安装，等待客户端提交','按 JEI 版本捕获运行时安装和状态切换。在最后一个受支持的边界交由客户端提交，等待结束后释放本代预热与排序计划。','记录最后一批、安装、刷新与实际绘制之间的距离。','JeiOptRuntimePublication JeiStarterRuntimeCallbacksMixin','F6')
node('A17',b,y[7],'c','发布并开始交互','运行时回调 → 安装 → 刷新 → 绘制','侧栏必须可读且可交互。诊断模式在就绪后第一个可操作 tick 搜索 iron，随后按配置进行焦点查询。','是否将卡顿转移到了第一次搜索、反查或首开背包？','JeiOptRuntimePublication JeiOptBenchmark RecipeFocusCheck','F8 F9')
via('A0','A1','lr')
via('A0','AX',style='back')
down('A1','A2','A4','A7','A9','A11','A14','A16')
for i,j in [('A2','A3'),('A7','A8')]:
    via(i,j,style='wait')
for i,j in [('A4','A5'),('A5','A6'),('A9','A10'),('A12','A13')]:
    via(i,j,style='opt')
row('A11','A12')
down('A12','A15')
via('A15','A14','lr','wait')
via('A16','A17',style='wait')
for r,lines in [(1,['前三段只有 ALI 上客户端','外层合计 4.51 s']), (3,['旧版 96 次均在客户端','回调体合计 0.658 s']), (6,['等索引约 19.94 s','与提取窗口几乎完全重合']), (7,['43.84 s 只到非空侧栏','历史首搜另有 60 tick 预热'])]:
    note(c,y[r],300,'SDBF  ·  历史样本',lines,'x')
line(1154,143,1154,1026)
panel(d,179,332,193,'q','01   /   交接','等在了哪里？',['比较入队、实际开始、执行结束','和启动线程恢复四个时刻。','类别整体结束时刻是关键。'])
panel(d,394,332,194,'q','02   /   重叠','谁能先交付？',['提前产出静态数据只影响部分','工作。动态提示、世界与字体','仍要按实际调用时机读取。'])
panel(d,610,332,193,'q','03   /   反查','哪项计算在重复？',['配方数、槽位展开数、UID 数','和写表关联数不同。追踪每层','的放大倍数与分配量。'])
panel(d,825,332,199,'q','04   /   首帧','等待是否后移？',['首屏、即时搜索、R/U 是三个','独立终点。以最晚达到正确','且可操作状态的时间验收。'])
finish()

# 02  Registration
def blockset(rows,w=326,h=105):
    for s in rows.strip().splitlines():
        name,pos,color,title,lab,body,check,src,*related = s.split('~')
        x,y=pos.split(',')
        node(name,X[int(x)],int(y),color,title,lab,body,check,src,*related,w=w,h=h)

X=[48,427,806,1185]
tech=[('s','已接入'),('w','条件优化'),('x','保留原逻辑'),('b','必须校验'),('q','待证假设')]
begin('配方如何变成可查询的反向索引？','顺着箭头读，第二行从右向左。下方模块按实际能力选择，不能按整合包名切换。配方与搜索各自消费输入，二者没有横向调用。',tech)
band(149,'01','生成与提交','主线保留 JEI 真实分发。工作线程只处理明确许可的插件组。')
blockset("""
R0~0,196~s~插件提供配方~原生顺序、线程策略、可见性|保留自定义配方提供者~不同插件可能读取先前注册的结果。未证明独立时遵循原调用顺序。~分开生成耗时与登记耗时。~PluginCallerMixin ParallelRecipePlugins~A9
R1~1,196~w~可并行收集？~受信组可捕获 addRecipes|其他插件按原顺序运行~需同时满足白名单、连续分组、已知调用者和线程条件。EMI 或 JEMI 会过滤实际调用，应保留过滤器。~组内最慢任务是否抵消并发收益？~ParallelRecipePlugins~A10
R2~2,196~s~按原序登记~回放捕获的配方列表|不重复执行插件回调~并行只改变可独立计算的收集阶段。对外登记沿用原始顺序，保持对象身份和异常传播。~检查首个差异对象的提供者、批次和顺序。~ParallelRecipePlugins
R3~3,196~s~JEI 类别与布局~执行原始 setRecipe 语义|显示用 GUI 保留原行为~只优化已核验的供反查使用的构建器。自定义类、签名变化和动态查询仍由原提供者处理。~标准合成之外哪些类别真正耗时？~RecipeCollectionContract CraftingInputSlotsMixin
R4~3,394~w~合成网格按需创建~旧版复用同一输入构建器|现代版局限私有 3×3 网格~必须确认网格顺序、不可观察的背景调用和构建器类型。超出范围时调用原实现。~检查有序、无序、空槽和容器返回。~CraftingInputSlots CraftingInputSlotsMixin
R5~2,394~w~按角色单遍收集~只略过空占位，保留顺序与重复|焦点链接单独保持原计算~角色列表完成后才替换已知 flatMap。未知槽实现依旧保留。26.1 使用新的槽位接口。~核对输入、输出、催化剂、隐藏项及相同 UID 的不同对象。~RoleIngredients RoleIngredientCollectionMixin
R6~1,394~s~提取实际 UID~按版本区分精确、分组查询|不合并同 ID 的不同栈~版本适配层选择查询接口。仅在识别出单配方、单角色的临时去重表时，将首个字符串或按身份比较的键直接存在行中。遇到其他引用或自定义键，按原序恢复 fastutil 表。长期反查见 R7。~核对单键比例、展开成本及原始 UID 调用。旧版 15.20 保留原表，布尔桶复用默认关闭。~JeiIngredientUid RecipeIndexContract TemporaryRecipeUids TemporaryRecipeUidsMixin TemporaryRecipeUidContract
R7~0,394~w~共享反向索引~首条直接存储，第二条再扩容|按规模评估压缩成本~兼容版本可复用反查结构。压缩前评估成本，保留重复关联、对象引用与后续追加能力。~分别比较进程 CPU、分配、存活堆及首次读取。~SharedRecipeIndex SharedRecipeIndexMixin RecipeIndexCompaction
R8~0,535~b~焦点与反查校验~R / U、顺序、次数、实际对象|ATM9 铁锭 OUTPUT 待定位~ATM9 早期对照中铁锭 OUTPUT 数从 971 变为 960。数量变化不能直接归因于索引，先核对输入和注册 ID。~同一份注册输入下，首个分歧发生在哪里？~RecipeFocusCheck ResultDigest p012-results.md~P2 F9
""")
row('R0','R1','R2','R3')
down('R3','R4')
for i,j in [('R4','R5'),('R5','R6'),('R6','R7')]:
    via(i,j,'lr')
down('R7','R8',style='wait')
band(347,'02','反查路径  ·  从右向左','')
text(1290,366,'先验证 JEI 构建器和签名，再考虑减少分配。',16,MUTED,500,760,'end')
note(427,535,1084,'FI 边界  ·  箭头表示运行时的数据流',[
    '3b 装配选择契约与入口，3a 联动隔离各模组。2b 协调发布，2a 配方和搜索分别负责算法。','1a 管调度与取消，1b 管计时，0 层保存不可变输入及能力。源码依赖仍须满足 R1–R5。'],'x')
band(693,'03','生成阶段的四个局部切口','这些条件作用于 R0–R3 的不同提供者，各自独立。')
blockset("""
R9~0,740~w~砂轮  ·  SDBF~首遍记下稳定不可附魔项|后续只省去已证明的拒绝项~仅 Forge 已知生成器与可信默认构造路径可用。栈、能力、注入或回调有不确定性时继续逐次构造。~日志中的 skipped default stack constructions 是否显著大于零？~GrindstoneCandidateContract GrindstoneCandidatesMixin GrindstoneDefaults~R0 P1
R10~1,740~w~MineColonies~缩小稳定工具候选|动态等级和变体仍需复核~只有稳定工具及符合条件的列表可裁剪，候选命中仍遵循原规则。~职业工具扫描的主耗时来自筛选还是属性计算？~MineColoniesJeiToolScanCache PlainToolCandidate~R0 P2
R11~2,740~w~GTCEu 与 Create~顺序快照分批登记|普通烹饪排除索引按条件启用~GTCEu 保持批次顺序。Create 遇到已知物品替换缓存时停用排除优化，未知原料继续参与。~分开测 LDLib 取槽、部署、流体和烹饪逻辑。~GtceuRecipeRegistrationBatcher CreateRecipeExclusions~R0 P2
R12~3,740~x~动态提供者~保留 CC:Tweaked 全部查询|保留模组自定义布局和副作用~SophisticatedCore 等动态提供者可能在查询当下生成配方。静态注册表无法证明完整性。~能否分开静态和动态提供者并证明合并顺序？~pack-aware-startup.md sdbf-10s-design.md~R3 F7
""")
panel(48,891,1463,132,'q','待证假设  /  先拆开生成与登记','先数发生了多少次构造、取槽和 UID 计算，再判断应消除哪一层重复。',['历史 crafting 两次日志标记的间隔约为 SDBF 1.38 s、ATM9 4.67 s、ATM11 4.47 s。区间内还可能有其他工作，不能视作可省秒数。'])
finish()

# 03  Index
begin('哪些输入可以复用，哪些必须重算？','读第一行的提前准备，再沿第二行完成真实构建，最后按第三行校验与交付。预备结果不完整时不等它，必要索引完成前不能开放查询。',tech)
band(149,'01','注册期可提前做的工作','S2、S3 都是可选输出。共享候选的预热另见 F4。')
blockset("""
S1~0,192~s~入口与规模判断~额外原料阶段触发，配方期补触发|按代次去重，不等预处理~客户端分片读取注册名和翻译。索引模式、规模、CPU 及堆余量决定是否预建大字典。~不足 4096 项、少于 3 个可用处理器或堆余量不足 256 MiB 时缩小准备范围。~OverlappedSearchText PluginCallerMixin~A4
S2~1,192~w~静态名称与键~实际文本、语言必须匹配|旧版原生名称树可后台预建~只在验证过的旧版原生实现中预留名称。未绑定的占位项不会进入结果，晚到的结果不阻塞实时构建。~记录预留数、绑定数和真正命中数。~OverlappedSearchText PreparedSearchText~A6
S3~3,192~w~排序片段  ·  默认关闭~只存初始空查询的整数位置|8,192–262,144 项才考虑复用~用 -Djet.persistSearchFragments=true 显式开启。读取 .justenoughthreads/search-order.bin，验证格式、校验和、版本、语言、后端与排列。缺失、损坏或晚到时使用实时排序。~核算读取、验证、额外分配和写回的净成本。~SearchOrderCache SearchFragments SearchFragmentFile~S8
S4~0,383~s~GUI 实际选择存储~Legacy / Incremental / Factory|Direct 或原生回退~先看签名，再看实际存储、搜索前缀和低内存设置。只有正确的 GUI 注册作用域和线程可推迟构建。~区分 Forge 旧树、JECharacters 旧 FakeTree 与新工厂路径。~JeiOptMixinPlugin FilterMixinContracts JeiOptFilterBootstrap~A11
S5~1,383~s~读取当前真实条目~可见性、动态 Tooltip、标签、颜色|每项仍走原来的可观察调用~动态数据随世界、玩家、脚本和语言变化。文本折叠与分词只按真实输入安全命中，不能据相同物品 ID 跳过回调。~对照可见性、提示生成、写入与最长单项。~AsyncIngredientFilterBuilder TooltipUseProfile PreparedSearchText
S6~2,383~w~分片写入搜索结构~安全任务才可借限帧前余量|队列满时让出客户端~受支持的后台管线只处理冻结数据。Forge 15.74 配合 JECharacters 5.1.0 可用 jet.experimentalJecIndex 试验单后台线程顺序建树。客户端保留移除记录和元数据。提前读取、外部写入或失败会同步回放，默认关闭。~核对队列回压、回放时间、汉字、全拼、首字母、重复条目和动态移除。~AdaptiveIndexSchedule TooltipIndexPipeline AsyncIngredientFilterBuilder JecSearchBuild JecTreeWriter JecSearchStorageMixin~F2
S7~3,383~s~完成必要索引~原生缓冲收尾或 Direct 刷新|完整结果就绪后才能发布~对已核对的 JEI 29.43 原生实现，客户端移交写完的构建器，后台依次封存。客户端下一次处理结果时校验代次并按原序补写新增项。校验迟到、堆余量不足或输入较小，沿用原有分片收尾。下游看不到半成品。~对照 seal 与 seal-install 的线程、耗时和首搜时间。后台仍有运算和等待成本。~DeferredNativeSearchStorage NativeSealContract NativeSealBatch DirectSearchStorages JeiOptFilterBootstrap
S8~3,550~w~空查询排序核验~每 2,048 项检查当前键及页边界|异常页与新增项重排再合并~跨启动保存的排列只是提示。采用前再次核对本代对象身份、可见序列、比较器与稳定顺序。未完成时用 JEI 自身排序。~实际绘制前是否命中？首屏分配是否反而上升？~InitialIngredientOrder SearchFragments SearchOrderCache
S9~2,550~b~客户端安装与刷新~复核代次、连接、资源和语言|资源改变则修复元素缓存~核对当前客户端和连接。代次过期及断线拒绝旧结果。若资源或语言变动，安装过程会重建相关实时数据。~区分同一连接换维度和真正断线。~JeiOptFilterBootstrap ResourceRevision~A15
S10~1,550~b~过滤器就绪屏障~跟踪构建、收尾、安装的完成状态|后续读取只见已发布结果~启动线程在索引就绪前等待。检查新构建、完整发布和运行时安装，失败时正确唤醒等待者。~不可把等待时长和同时发生的提取时长相加。~JeiOptFilterBuildGate JeiOptStartupProgressState~A14 F6
S11~0,550~s~实时搜索与后续变更~保留隐藏、重加、重载与新增|首次真实搜索应无额外长任务~即时搜索的结果还须与当前配方和隐藏规则一致。搜索完成不代表运行时回调和首帧已经完成。~核对结果完整栈摘要、UID、数量与顺序。~JeiOptBenchmark ResultDigest~F9
SX~2,717~x~取消或可恢复失败~取消时丢弃未提交结果|受支持的失败可同步完整重建~原生或 Direct 构建遇到可恢复故障时，可在仍有效的本代内用原 JEI 同步重建一次。取消和过期不重试。~检查断线、重载、语言变动和晚到的工作线程结果。~JeiOptFilterBootstrap JeiOptRuntimeState~FX
""")
note(806,192,326,'排序片段与名称树相互独立',['排序位置来自上一次的文件。','初始排序只在可用时尝试 S8。'],'w')
via('S1','S2',style='opt')
via('S2','S5','bt','opt')
down('S1','S4')
row('S4','S5','S6','S7')
via('S7','S9','bt','wait',518)
via('S3','S8','rr','opt',1534)
via('S9','S10','lr','wait')
via('S10','S11','lr')
via('S9','SX','bt','back')
# Sorting is independent from the publication gate.
band(336,'02','','调度器只转移可隔离的纯数据工作。')
text(260,356,'实际索引构建',21,INK,700)
note(48,717,705,'为什么排序没有连到必经屏障？',['后台的整数排序与过滤器构建可以重叠。只有结果已经完成且复核通过，','才在实际空查询时使用。动态提示、配方对象和第三方索引都不写盘。'],'w')
note(1185,717,326,'S8 属于可选近路',['未命中时按当前 JEI 比较器排序。','顺序变化不能沿用旧对象。'],'w')
panel(48,881,1463,142,'q','待证假设  /  用真实输入做供给预算','历史提取的 7.71 秒工作里，有多少可以从客户端移走？',['若 4.0 s 才有首批输入，9.5 s 需构建完成，每秒仅能用 350 ms，则客户端总额约 1.93 s。部分成本仍在动态 Tooltip 与不可替换的插件中。'])
finish()

# 04  Publication
begin('发布阶段，为什么设了预算仍会卡？','上两行是调度和准备，两者只在实际消费者处相遇。下两行是提交路径。分帧只能在插件之间让出，已经进入的第三方回调仍可能独占一帧。',tech)
band(149,'01','共享一帧的时间','目标时长均为调度参考，无法抢占正在执行的回调。')
blockset("""
F0~0,192~s~最外层正常游戏帧~runTick 开始创建 frameId|多个补 tick 共用剩余额度~嵌套渲染与仅渲染路径不重复分配。帧边界不可识别时保留普通 tick 调度。~核对补 tick 和嵌套渲染是否重复消费。~ClientTickHookMixin ClientFrameBudget
F1~1,192~s~计算本帧剩余时间~按帧率估算周期，预留绘制 2.5 ms|扣除本帧已发生的工作~正常 tick 共用累计额度。类别和发布共用回调领取标志，每个外层正常帧最多领取一批。~将上一帧 queueNs 与相同 frameId 的整帧耗时关联。~JeiOptClientTickQueue ClientFrameBudget JeiOptBenchmark~A8
F2~2,192~b~可安全启动一批？~普通批目标 2 ms，原子段 4 ms|连续两次余量不足后允许推进~只能在安全边界启动最小工作，避免繁忙时永久阻塞。限帧额外调度不执行运行时提交。~查看 cappedTicks 和 callbackDeferrals，确认没有同帧重复发批。~ClientFrameBudget JeiOptClientTickQueue~F6
F3~3,192~x~本次让出~下个普通 tick 再检查|限帧前只处理许可的索引任务~共享预算已用尽时不再启动一批。失效的任务不再回队，未完成的任务留到后续调度。~高帧率和无可靠帧率上限分别验证。~JeiOptClientTickQueue~F0
F4~0,390~w~过滤器期预热候选~分片读已知类型条目，不等预热|保留原始身份、顺序与重复项~只在已知消费者和兼容的 JEI 视图上预热。目录限 4,096–250,000 行，所需堆余量至少 256 MiB。每片以 0.75 ms 为上限目标，每 32 项检查时限。~预热工作加两次复核是否低于重新解析全量物品栈？~ItemCandidates OrderedCandidateDirectory JeiOptFilterBootstrap~A12
F5~1,390~b~每个消费者重新绑定~当前序列逐对象核验，允许纯删除|增加、替换或重排须重建或回退~只有两种视图具有相同顺序且本次身份验证通过才可跨消费者共享。别名双向扩展，真实谓词完成最终判断。~同一 ID 的 NBT 与组件、重复行以及重加都要保留。~ItemCandidates OrderedCandidateDirectory PublicationCallbackContract
F5a~2,390~w~缩小匹配集合~Sendims 只选可能的附魔书|KubeJS 仍执行原隐藏和通知~Forge 处理已知单物品弱 NBT 和最多 1,024 个选项的普通数组。NeoForge 26.1 的 KubeJS 发布期间，简单正则可先用命名空间后缀及路径字面量排除必不匹配的项，其余仍执行原谓词。已展开的普通单键列表前两次沿用原扫描。~比较 indexed、candidates、scans、buildNs 与 removeAndNotifyNs。自定义规则及未知实现保留原逻辑。~SendimsRuntimeMixin KubeJsHideIndex KubeJsRemoveEntriesMixin ItemIdPattern RegexLookupMixin~F7 F8
F5b~3,390~x~原扫描保底~不明谓词、未知别名和动态项|保持脚本即时可见的副作用~NeoForge 不用当前管理器替换事件快照。未知的 Forge 正则与动态配方继续原遍历。~只有命中集合为完整超集才允许预筛。~KubeJsHideIndex ItemCandidates~R12
F6~0,572~b~等待并收取回调~过滤器已安装，本代与连接有效|提交前再次核验，领取一批~先等待过滤器及相关构建，保留 JEI 实际分发与第三方过滤。关闭分批时使用整段原有提交。~把等待和真正的插件工作分开记录。~JeiOptRuntimePublication JeiStarterRuntimeCallbacksMixin~A16 S10 F2
F7~1,572~s~有序执行运行时回调~只在插件之间暂停并保存进度|不同模组仍按真实顺序立即读写~调用原生迭代器。CC 的动态查询保持完整遍历，NuclearCraft 的同位素流体名称只在本次调用复用。26.1 的 KubeJS 增加物品完整扫描与配方移除计时，保留动态提供者。~比较 kubejs-item-scan 和 kubejs-remove-recipes，避免再对外层回调、监听与刷新重复计时。~RuntimePluginSlice IsotopeNames JeiOptRuntimePublication KubeJsRemoveRecipesProfileMixin~F5a
F8~2,572~b~最后一批连续提交~Forge 从 KubeJS 起不可暂停|安装、运行标记、合并刷新~Forge KubeJS 已暴露 runtime 且无卸载回调，故后续连同安装一起完成。其他版本按本身的发布及卸载能力处理。~单回调超额时应拆内部安全准备，不能擅自截断脚本。~JeiStarterRuntimeCallbacksMixin JeiOptRuntimePublication JeiOptUiRefreshBatch
F9~3,572~s~首帧与首次交互~首次非空侧栏 → iron → 焦点查询|对照完整栈、重复数、角色与顺序~启用即时基准后，取消历史 60 tick 查询预热。焦点查询衡量反查工作，不能替代完整 R/U 界面绘制验收。~检查首个背包、书签、拼音、搜索与首次 R/U 的整帧。~JeiOptBenchmark RecipeFocusCheck ResultDigest~A17 P1
FX~1,724~x~中断时按版本清理~只通知实际进入过的现代插件|旧版由原生停止流程负责~断线和代次变化取消未提交任务。现代 JEI 仅向进入实际回调的插件补发不可用通知，避免重复清理。~验证失效代次不会在重连后安装。~JeiStarterRuntimeCallbacksMixin JeiOptRuntimePublication JeiOptStartupDriver~SX
""")
row('F0','F1','F2')
via('F2','F3',style='back')
row('F4','F5')
via('F5','F5a',style='opt')
via('F5','F5b','tt','back',367)
row('F6','F7')
via('F7','F8',style='wait')
row('F8','F9')
via('F7','FX','bt','back')
band(323,'02','回调内部的候选准备','目录只减少查询范围。预热结果不可用时，不影响正常发布。')
band(525,'03','实际交付 · 每批检查 F2','遇到超额且尚未到不可中断段，就在下一个插件开始前让出。')
note(48,724,326,'不可混为一谈的三种耗时',['回调本身的 CPU 和墙钟时间','发布任务在客户端队列中的时间','相邻两个游戏帧起点之间的时间'],'x')
note(806,724,705,'观测依据  ·  同一 frameId 对齐，嵌套事件禁止相加',['jet.StartupPhase 跟踪 publication、runtime-callbacks、runtime-install 及刷新。','jet.Benchmark 记录 frame 与 queueNs。帧外差额需结合堆栈和监听器定位。'],'x')
text(48,881,'SDBF 历史最后一批所在帧  ·  215.62 ms',21,INK,700)
text(1510,881,'安装约 0.02 ms，刷新约 0.17 ms，均包含在发布范围内',17,MUTED,400,740,'end')
offset=48
for value,color in [(135.729,'b'),(10.687,'w'),(153.296-135.729-10.687,'s'),(62.324,'x')]:
    width=1463*value/215.62
    rect(offset,900,width-1,39,COL[color][0],'none',2)
    offset+=width
for x,k,t in [(48,'b','KubeJS  135.73 ms'),(427,'w','NuclearCraft  10.69 ms'),(806,'s','其他发布  6.88 ms'),(1185,'x','发布范围外  62.32 ms')]:
    head(x,956,t,k,325)
text(48,1023,'即使把这一帧的 153.30 ms 发布工作全部省掉，剩余时间仍超过 50 ms。首次绘制、监听和同期游戏工作需要继续分开定位。',18,COL['q'][0],600,1463)
finish()

# 05  Per-pack evidence. Re-read the archived samples so totals agree with the checked-in evidence.
def records(filename):
    with (DOC/'audit-java-phase1'/filename).open(encoding='utf-8-sig') as f:
        return list(csv.DictReader(f))
history = records('pack-dispatch.csv')
frames = records('pack-frames.csv')
begin('三个样本的瓶颈不在同一处','历史 0.15.2 早期 Java 开启组，起点为 JEI start，终点为首次非空侧栏。每包一次，未覆盖即时交互。以下仅用于定位问题，本轮没有新实机成绩。',[('s','回调体'),('x','外层差额'),('b','最长发布帧'),('q','目标假设')])
for x,t in [(49,'整合包 / 侧栏'),(385,'类别注册  ·  0–5.1 s'),(777,'配方注册  ·  0–47 s'),(1170,'最长发布帧  ·  0–1,050 ms')]:
    head(x,151,t,'x',342)
for i,(pack,loader,sidebar,comment,ask,related) in enumerate([
    ('SDBF','Forge 1.20.1  ·  JEI 15.74.0.228','43.84','重点看空回调、砂轮、动态 Tooltip，以及共享物品候选能否同时削减 SlashBlade 和 KubeJS 的工作。','四个阶段的交接差额能否真正换成首屏提前？','A2 R9 F4'),
    ('ATM9','Forge 1.20.1  ·  JEI 15.20.0.116','104.96','先对齐 iron 结果 2,251 → 2,252 与铁锭 OUTPUT 971 → 960。追踪 MineColonies、GTCEu 和 Create。','在完全相同的配方输入上，生成、取槽和反查写表哪一段主导？','R8 R10 R11'),
    ('ATM11','NeoForge 26.1.2  ·  JEI 29.43.0.106','40.41','KubeJS 后另有 199.71 ms 长帧，其中三批发布共 113.05 ms。还需拆原版配方和 Silent Gear。','正则候选、事件本身、移除通知和首次画面各占多少？','F2 F5a F8')
]):
    run=pack.lower()+'-after'
    y=191+i*150
    detail('P'+str(i+1),pack+'  ·  历史开启组',comment,ask,'audit-java-phase1/pack-dispatch.csv audit-java-phase1/pack-frames.csv pack-aware-startup.md java-phase1.md',related)
    rect(42,y,1476,139,WHITE,RULE,10,'class="surface"')
    text(62,y+36,pack,24,INK,700)
    text(340,y+36,sidebar+' s',23,INK,700,150,'end',True)
    text(62,y+71,loader,16,MUTED,400,289)
    for col,(stage,x,maximum) in enumerate([('Registering categories',386,5100), ('Registering recipes',778,47000)]):
        r=next(v for v in history if v['run']==run and v['phase']==stage)
        total=float(r['log_outer_ms'])
        body=float(r['jfr_body_ms'])
        text(x,y+34,f'{total/1000:.3f} s  /  {body/1000:.3f} s',21,INK,700,325)
        rect(x,y+45,320,11,'#e9eef1','none',3)
        rect(x,y+45,total/maximum*320,11,'#a4b4bf','none',3)
        rect(x,y+45,body/maximum*320,11,COL['s'][0],'none',3)
        caption= (f"客户端回调 {r['client_callbacks']} / {r['callbacks']}" if col==0 else f"外层差额 {float(r['outer_minus_bodies_ms']):,.1f} ms")
        text(x,y+81,caption,16.5,MUTED,400,325)
    peak=max((v for v in frames if v['run']==run), key=lambda v:float(v['frame_ms']))
    elapsed=float(peak['frame_ms'])
    match=re.search(r'kubejs[^ ]* ([\d.]+)',peak['callbacks_over_8ms'])
    text(1170,y+34,f'{elapsed:,.2f} ms',21,COL['b'][0],700,320)
    rect(1170,y+45,320,11,'#e9eef1','none',3)
    rect(1170,y+45,elapsed/1050*320,11,COL['b'][0],'none',3)
    text(1170,y+81,f'其中 KubeJS {float(match[1]):,.2f} ms',16.5,MUTED,400,320)
    text(62,y+119,comment,17.5,INK,500,1430)
    parts.append('</g>')
text(48,666,'注册两列均为外层 / 回调体合计，每列单独定标。差额含调度、排队与同时发生的工作，不能直接当作可省 CPU 时间。',16.8,MUTED,400,1463)
detail('P4','SDBF 的 10 秒预算','即使把历史四个阶段外层差额 8.74 秒全部消除，并让整个搜索窗口重叠，23.42 − 8.74 + 0.50 仍约为 15.18 秒。按此有利假设，还需从真实注册计算和其他串行工作中移出约 5.18 秒。','在 4.0 秒前，哪些提供者能交付无需重做原工作即可验证的输入？','sdbf-10s-design.md audit-java-phase1/sdbf-dispatch.csv audit-java-phase1/sdbf-publication.csv','P1 S1 R0')
rect(42,691,1476,175,COL['q'][2],COL['q'][1],10,'class="surface"')
text(62,723,'SDBF 的 10 秒预算  ·  目标推演',21,COL['q'][0],700)
text(1490,723,'23.42 − 8.74 + 0.50 ≈ 15.18 s，尚差约 5.18 s。下方为目标里程碑，间距不按时间比例。',17,COL['q'][0],500,840,'end')
line(82,761,1473,761,COL['q'][1],3)
for x,title,sub in [(82,'0 s · JEI 进入启动','同时记录总进世界耗时'),(496,'4.0 s · 稳定片段','开始持续交付可校验数据'),(883,'9.5 s · 必要工作就绪','配方、目录、搜索、拼音与可见性'),(1273,'约 10 s · 可用','回调、首帧、即时查询')]:
    parts.append(f'<circle cx="{x}" cy="761" r="7" fill="#805100"/>')
    text(x-14,803,title,18.5,INK,700,250)
    text(x-14,835,sub,16.5,MUTED,400,328)
parts.append('</g>')
for x,key,t,lines,src,rel in [
    (48,'P5','SF 与轻量环境',['1.21.1 需区分旧 JEC 与新工厂。','轻量包看首个 Lucene 刷新，低内存时减负。'],'pack-aware-startup.md jei-derived-data-design.md','S4'),
    (549,'P6','Mystic’s  ·  只在云端',['Forge 1.20.1 · JEI 15.74.0.234。无实测时间。','隔离 JEAsync 与 JET，区分正式版和测试版。'],'nextgen-targets.md pack-aware-startup.md','A0 AX'),
    (1050,'P7','需要稳定数据声明的设想',['静态隐藏清单和配方分组需要作者明确加入。','当前没有通用脚本或动态 Tooltip 重放。'],'sdbf-10s-design.md pack-aware-startup.md','S3 S5')
]:
    detail(key,t,''.join(lines),'先确认输入依赖、实际后端、语言与启动所有者。',src,rel)
    rect(x,887,462,140,WHITE,RULE,10,'class="surface"')
    text(x+17,925,t,20,INK,700,427)
    for i,s in enumerate(lines):
        text(x+17,962+i*27,s,17,MUTED,400,427)
    parts.append('</g>')
finish()


assert len(names)==len(views)
for key,data in nodes.items():
    assert all(other in nodes for other in data['related']), key
assert not problems,problems
defs='<defs><style>'+STYLE+'</style>'
for key,color in [('plain',GRAPH),('opt',COL['w'][0]),('back',COL['x'][0]),('wait',COL['b'][0])]:
    defs+=f'<marker id="head-{key}" viewBox="0 0 10 10" refX="9.4" refY="5" markerWidth="5" markerHeight="5" orient="auto-start-reverse"><path d="M0 0L10 5L0 10Z" fill="{color}"/></marker>'
defs+='</defs>'
prefix='<svg xmlns="http://www.w3.org/2000/svg"'
groups=''.join(f'<g id="sheet-{i+1}" transform="translate(0,{H*i})">{view}</g>' for i,view in enumerate(views))
svg=f'{prefix} width="{W}" height="{H*len(views)}" viewBox="0 0 {W} {H*len(views)}"><title>JET · 启动、配方、搜索、发布与跨包证据</title>{defs}{groups}</svg>'
ElementTree.fromstring(svg)
(DOC/'jet-startup-map.svg').write_text(svg,encoding='utf-8')
print(f'{len(views)} views, {len(nodes)} nodes, {len(pairs)} dependencies')


sheets = ''.join(
    f'<section class="sheet{" chosen" if i==0 else ""}" aria-label="{names[i]}">'
    f'{prefix} role="group" aria-label="{names[i]}" viewBox="0 0 {W} {H}">'
    + (defs+v).replace('head-',f'head-{i}-') + '</svg></section>'
    for i,v in enumerate(views)
)
html = r"""<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>JET · JEI 启动流程与性能证据</title>
<style>
:root{font-family:__FONT__;color:#133440;background:#e7eeef;--green:#006856;--rule:#d3dfe3}
*{box-sizing:border-box}body{margin:0;height:100vh;height:100dvh;display:flex;flex-direction:column}
button,select{font:inherit;font-size:14px;cursor:pointer;color:inherit;border:1px solid #c8d6dc;border-radius:6px;background:#fff;height:34px;padding:0 12px}
button:hover,select:hover{border-color:#71b3a4;background:#ecf9f6}
button:focus-visible,select:focus-visible,a:focus-visible{outline:3px solid #37ad91;outline-offset:2px}
header,nav,.bar,.bar>div,footer,.cap{display:flex;align-items:center}header{gap:24px;background:#102f3a;padding:10px 22px;color:#f4fffc}
h1{font-weight:650;font-size:17px;white-space:nowrap;margin:0}h1 b{font:bold 19px Arial;letter-spacing:.06em;color:#7de8cd;margin-right:12px}
nav{overflow:auto;gap:3px;flex:1;scrollbar-width:thin}nav button{background:none;color:#cfdfdf;border:none;white-space:nowrap;font-size:14px;padding:0 13px}
nav button span{font:600 12px Arial;margin-right:8px;opacity:.82}nav button:hover{background:#254954}
nav button[aria-current=true]{background:#b9f1e3;color:#123c36;font-weight:700}
.bar{justify-content:space-between;background:white;padding:7px 20px;border-bottom:1px solid var(--rule);gap:12px;flex-wrap:wrap}
.bar>div{gap:7px}.bar span{font-size:13px;color:#496572}
#jump{max-width:255px}#ratio{min-width:44px;text-align:center;font:600 13px Arial}.bar a{font-size:13px;white-space:nowrap}
a{color:var(--green);text-decoration-thickness:1px;text-underline-offset:3px}
main{display:flex;min-height:0;flex:1;position:relative}#viewport{flex:1;min-width:0;min-height:0;overflow:auto;overscroll-behavior:contain;scrollbar-gutter:stable;cursor:grab}
#viewport.drag{cursor:grabbing}#stage{margin:auto;padding:14px;min-width:100%}
.sheet{display:none;box-shadow:0 2px 12px #13334018;background:white}.sheet.chosen{display:block}
svg{display:block;width:100%;height:auto;user-select:none}.node{cursor:pointer;outline:none;transition:opacity .13s}
.node:hover .surface,.node:focus-visible .surface,.node.picked .surface{stroke:#00755d;stroke-width:3.6}
.node.near .surface{stroke-width:2.5}.node.faded{opacity:.42}.link.faded{opacity:.23}.link.near{stroke-width:3.2}
aside{background:#fff;border-left:1px solid var(--rule);width:334px;padding:20px;overflow:auto;scrollbar-width:thin}
.cap{justify-content:space-between}.cap span{color:#195e54;font-size:13px;font-weight:700;letter-spacing:.06em}
#close{font-size:20px;padding:0 10px;border:none}h2{font-size:21px;line-height:1.4;margin:11px 0 8px}
aside h3{margin:18px 0 8px;font-size:13px;color:#47707c}aside p{font-size:14px;line-height:1.85;margin:0}
#question{background:#fff7dd;border-left:3px solid #c18b2a;padding:10px 12px;color:#654301}
#refs a{display:block;overflow-wrap:anywhere;line-height:1.6;margin:5px 0;font:13px/1.6 Consolas,monospace}
#route button{display:block;width:100%;text-align:left;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;margin:5px 0;font-size:13px}
footer{background:#f9fbfb;padding:7px 20px;font-size:12px;color:#526b76;justify-content:space-between;gap:12px;border-top:1px solid var(--rule)}
#status{font-size:13px;text-align:right}
@media(max-width:1190px){header{display:block;padding:7px 12px}h1{margin:2px 0 7px}.hint{display:none}.bar{padding:7px 12px}}
@media(max-width:980px){main{flex-direction:column}aside{width:100%;max-height:43vh;border-left:0;border-top:1px solid var(--rule);padding:12px 20px}#stage{padding:7px}footer{padding:6px 12px}.bar{gap:7px}#jump{max-width:205px}}
@media(max-width:620px){.extra,footer{display:none}nav button{padding:0 9px}.bar>div{gap:5px}.bar button{padding:0 8px}.bar select{width:49vw}.bar{padding:6px 10px}}
@page{size:A3 landscape;margin:7mm}
@media print{header,.bar,footer,aside{display:none!important}html,body,main,#viewport,#stage,.sheet{height:auto!important;display:block!important;background:white;width:100%!important;overflow:visible!important;min-width:0!important;margin:0!important;padding:0!important;box-shadow:none!important;scrollbar-gutter:auto!important}
.sheet{break-inside:avoid;break-after:page}.sheet:last-child{break-after:auto}.node,.link{opacity:1!important}svg{height:275mm;width:100%;print-color-adjust:exact}}
</style></head>
<body>
<header><h1><b>JET</b>JEI 启动路径图</h1><nav id="tabs" aria-label="流程视图"></nav></header>
<div class="bar"><div><select id="jump" aria-label="定位节点"><option value="">定位节点或整合包</option></select><span class="hint">点选节点查看依赖、源码和验证问题</span></div>
<div><button id="minus" aria-label="缩小">−</button><span id="ratio"></span><button id="plus" aria-label="放大">＋</button>
<button id="fit">适宽</button><button id="reset" class="extra">取消高亮</button><a class="extra" href="jet-startup-map.svg">矢量长图</a></div></div>
<main>
<div id="viewport" tabindex="0" aria-label="可缩放的流程图">
<div id="stage">__SHEETS__</div></div>
<aside id="drawer" hidden aria-label="节点详情">
<div class="cap"><span id="refid"></span><button id="close" aria-label="关闭节点详情">×</button></div>
<h2 id="title"></h2><p id="description"></p>
<h3>值得验证</h3><p id="question"></p>
<h3 id="routeTitle">沿路径继续</h3><div id="route"></div>
<h3>源码与依据</h3><div id="refs"></div></aside>
</main>
<footer><span>拖动空白处平移 · Ctrl + 滚轮缩放 · Esc 取消选择 · 打印可导出全部视图</span><span id="status" role="status"></span></footer>
<script>
'use strict';
const names=__NAMES__, data=__DATA__, pairs=__PAIRS__;
const get=id=>document.getElementById(id), sheets=Array.from(document.querySelectorAll('.sheet'));
const viewport=get('viewport'),stage=get('stage'),jump=get('jump'),drawer=get('drawer');
let page=0, key='', fit=true, zoom=1;
const baseWidth=()=>Math.max(866,viewport.clientWidth);
function resize(){
  const newWidth=fit?baseWidth():Math.max(viewport.clientWidth,Math.round(zoom*1560));
  stage.style.width=newWidth+'px';
  get('ratio').textContent=Math.round(newWidth/1560*100)+'%';
}
function scale(by,x=viewport.clientWidth/2,y=viewport.clientHeight/2){
  const oldWidth=stage.clientWidth;
  fit=false;
  zoom=Math.min(3.5,Math.max(viewport.clientWidth/1560,oldWidth/1560*by));
  resize();
  const r=stage.clientWidth/oldWidth;
  viewport.scrollLeft=(viewport.scrollLeft+x)*r-x;
  viewport.scrollTop=(viewport.scrollTop+y)*r-y;
}
function show(index,id='',save=true){
  const changed=page!==index;
  page=index;key=id;
  const current=data[id];
  drawer.hidden=!current;
  jump.value=id;
  sheets.forEach((s,i)=>s.classList.toggle('chosen',i===index));
  Array.from(get('tabs').children).forEach((b,i)=>b.setAttribute('aria-current',String(i===index)));
  let adjacent=new Map();
  if(current){
    for(const [from,to,kind] of pairs){
      if(from===id)adjacent.set(to, kind==='back'?'回退 →':kind==='opt'?'可选 →':'下游 →');
      if(to===id)adjacent.set(from,'上游 ←');
    }
    current.related.forEach(other=>{if(!adjacent.has(other))adjacent.set(other,'关联 ↗')});
    get('refid').textContent=id+'   /   '+names[index];
    get('title').textContent=current.title;
    get('description').textContent=current.body;
    get('question').textContent=current.check;
    get('refs').replaceChildren();
    for(const [label,path] of current.src){
      const el=document.createElement('a');
      el.href=path;el.textContent=label;el.target='_blank';el.rel='noopener';
      get('refs').append(el);
    }
    get('route').replaceChildren();
    get('routeTitle').hidden=!adjacent.size;
    for(const [next,label] of adjacent){
      const b=document.createElement('button');
      b.textContent=label+'  '+next+' · '+data[next].title;
      b.onclick=()=>show(data[next].page,next);
      get('route').append(b);
    }
    drawer.scrollTop=0;
  }
  const sheet=sheets[index];
  for(const node of sheet.querySelectorAll('.node')){
    const k=node.dataset.key;
    node.classList.toggle('picked',id===k);
    node.classList.toggle('near',adjacent.has(k));
    node.classList.toggle('faded',!!current&&k!==id&&!adjacent.has(k));
    node.setAttribute('aria-pressed',String(k===id));
  }
  for(const edge of sheet.querySelectorAll('.link')){
    const hit=edge.dataset.a===id||edge.dataset.b===id;
    edge.classList.toggle('near',hit);edge.classList.toggle('faded',!!current&&!hit);
  }
  if(changed){fit=true;viewport.scrollTo(0,0)}
  resize();
  if(current){
    const r=get(id).getBoundingClientRect(),v=viewport.getBoundingClientRect();
    if(r.left<v.left||r.right>v.right||r.top<v.top||r.bottom>v.bottom){
      viewport.scrollBy(r.left-v.left+(r.width-v.width)/2,r.top-v.top+(r.height-v.height)/2);
    }
  }
  get('status').textContent=current?id+' · '+current.title:'视图 '+(index+1)+' / '+names.length+'   ·   '+names[index];
  if(save){
    const hash='#'+(id||('sheet-'+(index+1)));
    if(location.hash!==hash){
      try{history.pushState(null,'',hash)}catch{location.hash=hash}
    }
  }
}
names.forEach((name,i)=>{
  const b=document.createElement('button'),num=document.createElement('span');
  num.textContent=('0'+(i+1));b.append(num,name);b.onclick=()=>show(i);
  get('tabs').append(b);
  const g=document.createElement('optgroup');g.label=name;
  for(const [id,node] of Object.entries(data)){
    if(node.page!==i)continue;
    const option=document.createElement('option');option.value=id;option.textContent=id+' · '+node.title;g.append(option);
    const el=get(id);el.setAttribute('role','button');el.setAttribute('tabindex','0');
    el.setAttribute('aria-label',option.textContent);
    el.addEventListener('click',()=>show(i,key===id?'':id));
    el.addEventListener('keydown',e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();show(i,key===id?'':id)}});
  }
  jump.append(g);
});
jump.onchange=()=>show(data[jump.value]?.page??page,jump.value);
get('reset').onclick=get('close').onclick=()=>show(page);
get('plus').onclick=()=>scale(1.24);
get('minus').onclick=()=>scale(1/1.24);
get('fit').onclick=()=>{fit=true;resize();viewport.scrollLeft=0};
window.addEventListener('resize',resize);
window.addEventListener('keydown',e=>{if(e.key==='Escape')show(page)});
let drag;
viewport.addEventListener('pointerdown',e=>{
  if(e.target.closest('.node')||e.pointerType!=='mouse'||e.button!==0)return;
  drag=[e.clientX,e.clientY,viewport.scrollLeft,viewport.scrollTop];
  viewport.setPointerCapture(e.pointerId);viewport.classList.add('drag');
});
viewport.addEventListener('pointermove',e=>{
  if(!drag)return;
  viewport.scrollLeft=drag[2]+drag[0]-e.clientX;
  viewport.scrollTop=drag[3]+drag[1]-e.clientY;
});
viewport.addEventListener('lostpointercapture',()=>{drag=null;viewport.classList.remove('drag')});
viewport.addEventListener('wheel',e=>{
  if(!e.ctrlKey&&!e.metaKey)return;
  e.preventDefault();const r=viewport.getBoundingClientRect();
  scale(e.deltaY<0?1.16:1/1.16,e.clientX-r.left,e.clientY-r.top);
},{passive:false});
function fromHash(){
  const id=location.hash.slice(1);
  if(Object.prototype.hasOwnProperty.call(data,id)){
    if(key!==id)show(data[id].page,id,false);
  }else{
    const m=id.match(/^sheet-([1-5])$/),i=m?Number(m[1])-1:0;
    if(i!==page||key||!get('status').textContent)show(i,'',false);
  }
}
window.addEventListener('hashchange',fromHash);
window.addEventListener('popstate',fromHash);
fromHash();
</script>
</body></html>
"""
for tag,content in [('FONT',font),('SHEETS',sheets),('NAMES',json.dumps(names,ensure_ascii=False)),
                    ('DATA',json.dumps(nodes,ensure_ascii=False)),('PAIRS',json.dumps(pairs))]:
    html=html.replace('__'+tag+'__',content)
ids=re.findall(r'\bid="([^"]+)"',html)
assert len(ids)==len(set(ids))
assert all(node in ids for node in nodes)
assert not re.search(r'__[A-Z]+__',html)
(DOC/'jet-startup-map.html').write_text(html, encoding='utf-8')

