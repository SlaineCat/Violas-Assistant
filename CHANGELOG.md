# 版本记录

## 0.7.27 · 战斗辅助、行星物流与房主联机 / Combat, planetary logistics and multiplayer hosting

- 自 0.7.11 以来，新增部队战绩、攻核预估、窄口通行和避炮、塞普罗发射台统筹、房主移动辅助和配送。下方 0.7.12～0.7.26 的改动均包含在本次更新中。
- Since 0.7.11, this release adds squad statistics, assault estimates, bottleneck guidance, turret avoidance, Serpulo launch planning and host-managed assistance and deliveries. It includes the changes listed below for 0.7.12–0.7.26.

- 弹药条并入敌塔血条框，液体炮塔增加弹液图标。修复炮塔类型名称和色标透明的问题。按核心数据库逆序列出实际敌塔，按当前主弹药分色、筛选并同步射程。冷却剂不拆行。
- Enemy turret ammo appears directly below health, with an icon for liquid ammunition. Fixed invisible turret labels and swatches. Range filters list enemy turrets in reverse database order and track their current ammunition, ignoring coolant changes.

## 0.7.26 · 战争迷雾、挑战难度与敌方炮塔 / Fog of war, challenge settings and turret ranges

- 新增战争迷雾快捷键，默认未绑定。关雾保存保留探索记录，联机仅房主切换。创建挑战与本星战役共用难度，开局后独立保存。
- 范围效果按布防和进攻选页，隐藏不可用项。建造、亲控和指挥会显示能攻击当前目标的敌塔边线。停火塔隐藏射程，仍参与预警和避让。悬停敌塔可看剩余发数、供电或弹液比例。
- Bind a key to toggle fog of war. Exploration survives saves with fog off. Only the host can toggle fog in multiplayer. Applying difficulty at challenge setup also updates the planet’s campaign settings. Existing saves stay independent.
- Coverage opens to the relevant tab and hides unavailable options. Building, piloting and commanding show nearby turrets that can fire at the target. Inactive turrets still count for warnings and avoidance. Hover over an enemy turret to check volleys, power or liquid.

## 0.7.25 · 房主移动辅助与外卖平台 / Multiplayer assistance and deliveries

- 「联机」里可关闭移动辅助、仅辅助房主（默认）或辅助本队所有玩家。按实际下令人判断归属。追加指令按路段区分下令人。队友改令、换队、接管或离开时交还控制。
- 房主统一管理配送，沿用原生处理器配置和货物传输。允许联机配送默认勾选，统筹运输总开关仍默认关。配送开启时房主本地存档保留货单，队友加入时无需同步货单。即使停运，本队带配送标记的处理器也只允许房主放置、改程序和改线。
- Hosts can turn movement assistance off, assist their own orders (default) or assist every teammate. Actual command ownership determines who receives guidance.
- Hosts manage dispatch through native processor and inventory updates. Multiplayer deliveries require the main courier switch, off by default. Host saves retain manifests only while dispatch is enabled. Only the host can place or edit marked processors for this team, even when deliveries are off.

## 0.7.24 · 让行、岔路和防爆闸门 / Yielding, local detours and blast doors

- 混编队按速度、转向和车身长度估算通行先后。慢车有安全空位时靠边，跟车随前车调速。坦克提前转向并沿车头贴墙过弯。
- 连续弯道遇堵时可走附近能汇合的安全岔路。可感应开启的己方自动门参与寻路，实际开关和碰撞由游戏处理。
- Faster arrivals get priority. Slower units can pull aside and rejoin. Tanks start turning earlier and can follow walls through tight bends.
- Congested units can take a nearby safe fork. Eligible units plan through friendly automatic doors and wait for them to open.

## 0.7.23 · 窄弯转向与快车优先 / Steering and passage priority

- 通行与射程避让共用转向控制。履带坦克先对正，舰艇沿舰首推进过弯。小单位跟车稍留间距。
- 混编队在入口有空间时优先放行可先通过的快车。已进入单车道的单位继续前进。急弯会增加重型单位的通过时间。
- Tanks line up before advancing and ships turn under power. Smaller units leave a little extra space. Faster arrivals get priority where there is room to yield. Tight turns can take longer for heavy units.

## 0.7.22 · E 星开局、建造预警与世界处理器 / Erekir starts, build warnings and world processors

- 原版优化新增默认开启的 E 星开局补血。新开战役区块和区块挑战按已核实的新旧上限差额补回双方建筑血量，保留原图和已有存档。
- 炮塔与出生点建造预警按 10 格合并。两种风险一起显示，保留各处危险占地，移动整张蓝图时可复用轮廓。
- 修复区块挑战读取地图时清空世界处理器代码的问题。已存为空的程序需要完好快照或新挑战。
- New campaign sectors and challenges on Erekir restore verified HP increases for both sides by default. Nearby build warnings share a label within 10 tiles. Sector challenges preserve world processor programs. Previously erased programs require an intact snapshot or a fresh challenge.

## 0.7.21 · 连续窄弯与安全岔路 / Switchbacks and safe forks

- 陆军和海军单次移动可沿连续弯道自动分段，按地形碰撞范围对齐，前方腾位再跟进。不会修改碰撞、拆墙、停火或清空后续命令。
- 两项移动辅助都开启时，选岔路前先查到终点的全程安全路径，不因近路更短就钻进炮塔射程。确实无安全通道时仍允许穿越火力区。
- One ground or naval move can follow successive bends. Units align to their tile hitboxes and yield to the front without altering collisions, weapons or queued orders. With both assists on, check for a safe route before the fork, not just at the turret boundary.

## 0.7.20 · 必经通道和临战射程 / Crossings and combat ranges

- 陆军、海军先找可通行的安全绕路，未找到时交回原版推进，不再沿射程边缘挤向死路。穿过必经火力区仍会受伤。
- 临战只画附近能威胁部队的敌塔边线。范围效果新增炮塔页，可随队、按空地或炮种筛选，独立分色填充。保留建造和出生点预警。
- 战斗信息和范围不再被战争迷雾隐藏。只显示一个核心时，血条与地图标记均不编号。
- Ground and naval units use passable detours and fall back to native orders when no safe route is found. They can take fire at unavoidable crossings. Automatic outlines follow nearby threats; Coverage → Turrets adds target and type filters with separate fills. Build and spawn warnings remain independent. Fog no longer hides local combat information. Single core targets have no number.

## 0.7.19 · 战斗辅助 / Combat assistance

- 指挥部队显示合计血量、半血以下金线、跨编队战绩与双向 DPS。可见敌建悬停血条、底部多核心血条和带编号的地图标记，白条提示刚刚受伤或恢复。
- 选兵指向敌核按 Insert 比较强攻、拆防和游击的兵力预估。单人指挥新增窄口通行、低风险分流和射程避让，均可在「战斗」中关闭。原有炮塔射程与建造预警不变。
- Squad health, low-health ticks, damage rates and battle losses, enemy hover HP and stacked core bars with matching markers. Use Insert on a visible enemy core to compare assault estimates. Single-player steering can queue at short bottlenecks and avoid turrets. Disable each assist separately in Combat.

## 0.7.18 · 取消选择即收起自动治疗页 / Deselecting repair blocks

- 放下小修理器、修理投影或再生投影器后，自动打开的「范围效果 · 治疗」立即收起，不必再选其他建筑。仍可手动打开治疗页查看覆盖。超速页不变。
- Automatic repair coverage closes as soon as you deselect a Mender, Mend Projector or Regen Projector. Manual views and overdrive behavior are unchanged.

## 0.7.17 · 首批回执与补水 / Landing confirmation and refill pauses

- 接收端在首批真实着陆后显示数量与回执。修正接收台正常补水引发的误停；缺水或拥堵时暂停已有未满进度，不重复计入供货。
- Show first-batch receipts at the destination after a confirmed landing. Allow refilling during cooldown and preserve partial progress while a managed receiver is dry or blocked.

## 0.7.16 · 首批续发与接收台轮换 / First shipments and shared landing pads

- 未验证的高级发射台可在离区后送出已满载的一批，按剩余进度、储备、供能及原版接收条件结算。多台轮流接收同一种物品时，不再把等待轮次误算为堵塞。
- A fully loaded advanced pad can finish one initial shipment while away. Returning to the source settles its cargo and oil once. Sharing an import timer across pads no longer causes spurious throttling.

## 0.7.15 · 行星物流收支 / Planetary logistics

- 单人 S 星高级台达到储备线即可支援，保留提前进料；按真实发射、补货、超速和接收能力协调多地供货。离区随游戏时间补库、限流与续运，不加载其他地图。
- 区块统计和统筹页新增物流收支，区分自产、余量、库存变化、输出、接收，保留原版统计。
- Serpulo reserves open at equality. Verified advanced pads share receiving capacity and respond to water shortages or blocked outputs. Away sectors follow game time without loading other maps. A separate logistics table distinguishes local production, surplus, stock changes, dispatch and receipts.

## 0.7.14 · 重进存档继续配送 / Resume courier orders

- 保存空机取货任务、多站顺序、各站货量、班次和剩余装卸冷却。读档按原生单位、实际货物和有效连接续单；暂停时立即再次保存也保留尚未恢复的货单。兼容旧版记录。
- Single-player saves now retain pending pickups, remaining stops and quantities, route slots and cooldowns. Reloading verifies units, cargo and live links before resuming. Older records remain readable.

## 0.7.13 · 发射台统筹规划 / Launch Pad Planner

- 单人 S 星可从区块统计或暂停菜单集中改向，锁定指定渠道。高级发射台可由连接的处理器按核心库存数量或比例控制；离区以实际发射和补货估算，接收沿用原版。
- Lock routes before redirecting Serpulo exports from sector stats or the pause menu. Sectors with recorded pads may be redirected before shipping. In single player, linked processors can gate advanced launch pads by core stock or percentage. Taking control stops the program. Its backup travels with schematics. Editing the marker can erase it. Uncheck and confirm to restore with current links.

## 0.7.12 · 外卖保留量和机群避让 / Courier reserves and traffic

- 幻型和巨像各可派 0～24 架，默认 6，优先留足保留数。核心每种物资保留上限改为 10,000，默认 2,000。
- 运输机按群绕过密集友机。固定航线优先延续原机组，有空位再补缺，临期可另派救援机。
- Poly and Mega dispatch limits now range from 0 to 24 (default 6) after reserves. Core stock reserves go up to 10,000 per item (default 2,000). Couriers avoid dense formations, keep established routes and cover delayed deliveries.

## 0.7.11 · 外卖平台、范围规划与面板布局 / Courier Service, coverage and panel layout

- 自 0.7.0 以来：新增可拖动、吸附并记住位置的生产面板、F2 顶部读数、雷达与治疗预估、智能超速视图，以及默认关闭的单人“外卖平台”。下方 0.7.1～0.7.10 为本次合入的开发阶段记录。
- Since 0.7.0: draggable panels with saved layouts, an F2 selection HUD, radar and repair previews, contextual overdrive coverage and an optional single-player Courier Service. The development entries below are included in this release.

- 修复读档后飞机有货却不再派送、核心满仓余货滞留、未施工的队列一直占用辅助机预留。单机记录可核验的在途航段，旧档可确认恢复空闲带货机或旧处理器坐标标记候选。
- 单核心高负荷大超网络增加大载量机多站配送和星辉长短途轮换。运行率仍按实际工作时间计算。
- Single-player saves retain verified courier manifests. Reuse surplus cargo, recover eligible legacy carriers with confirmation and balance long and short routes on busy dome networks.

## 0.7.10 · 外卖接入、退役与避险（本地测试） / Courier integration and routing (local test)

- 运行率下增加简要诊断和「恢复配送」。退役时返货并避开核心，途中让行并尝试绕过已知的对空威胁。
- 扩展纯运输程序识别。旧处理器仍手动批量迁移；开启平台后，自动替换新粘贴副本中的可识别配送程序，蓝图详情按需标记。
- Quick diagnostics and resume on the uptime HUD. Couriers return surplus, clear the core and avoid traffic and visible anti-air threats. Eligible delivery-only programs are backed up and replaced on paste without changing library originals.

## 0.7.9 · 外卖保供、恢复配送与运行率（本地测试） / Courier reliability (local test)

- 选中不再停止配送，明确下令或直接控制才让权。设置新增「恢复配送」。布局与侦测只显示近 3 分钟分类运行率，异常记录另见平台设置。
- 先保障超速再省飞机，允许多机错峰接力同一物资，反复见底时提前派单。按游戏时间逐刻验证，而非只检查消耗时点。
- Selection no longer interrupts deliveries. Resume interrupted couriers from settings. Track uptime by type over the recorded portion of the last three game minutes. Staggered deliveries prioritize keeping overdrive online.

## 0.7.8 · 超速建造意图与“外卖平台”（本地测试） / Overdrive intent and courier service (local test)

- 超速自动识别主体蓝图，跟随附近供电、运输和补投影，远处另开工程时收起。手动打开和切页优先。
- 增加默认关闭的单人单位配送：处理器配置可存蓝图，支持五类投影器、真实核心取货、顺路多站、空闲单位限额与玩家让权。旧逻辑需识别、预览、确认才批量迁移，可逐台恢复备份。
- Automatic coverage follows overdrive construction until work moves away. Manual choices win. Optional single-player couriers deliver real core stock to linked projectors. Review eligible programs before replacing them; backups travel with schematics.

## 0.7.7 · 范围效果随建造栏切换（本地测试） / Contextual coverage (local test)

- 单引号重新打开时优先超速，其次雷达、治疗。雷达显示已建和规划的最大探测范围。切换普通建筑后收起自动打开的治疗页，超速保持不变。
- Reopening coverage prioritizes overdrive, radar, then repair. Radar shows maximum reach for built and planned sources. Switching to an ordinary block dismisses automatic repair coverage only.

## 0.7.6 · 恢复指定悬停提示（本地测试） / Restored tooltips (local test)

- 简洁与完整 UI 下，悬停「原版优化」的爆炸物混合器开关，均显示原版要求、失序的修改理由和着陆条件。恢复暂停菜单「Viola · 快速 SL」的悬停提示。研究、保存与回退逻辑不变。
- Both compact and full UI now retain the Blast Mixer explanation and the Quick Save/Load tooltip. Research and save behavior are unchanged.

## 0.7.5 · 选中集群与区块预览（本地测试） / Selected cluster and previews (local test)

- F2 选中后，屏幕上方同步显示该组读数，避开暂停提示。副本不参与地图避让、不拦截点击，空处按 F2 取消。
- 连接点附近自动淡化的缩放门槛改为每格 32 像素，可在 8～96 之间调整。已经选中连接起点时不受限制。
- 区块挑战复用近期卡片和详情纹理，按需保存缩略图，减少重新打开时的原图读取、缩放和上传。不改变开局地图或存档。
- F2 mirrors the selected cluster below the pause strip. Nearby link fading starts at 32 pixels per tile by default. Sector Challenge reuses recent textures and caches downscaled cards on disk.

## 0.7.4 · 固定面板与治疗估算（本地测试） / Pinned panels and repair estimates (local test)

- 手摆位置不再因 F3 合入、部分拆除、F9 或新规划而重置。长引线淡出；拖动网格按圆角矩形等距外扩，向外渐隐。
- 「界面外观与排版」集中显示视觉设置。超速与修理预估共用可调呼吸不透明度，默认 36%～80%。
- 放大后靠近可选终点的桥、质量驱动器、载荷发射器，或进入连接配置时，淡化附近遮挡。Alt 可临时拖动挡住连接点的框。
- 修理显示受损时每秒可恢复的生命上限百分比，施工与规划也能预估。圆形相加，方形取强，不封顶。
- Manual positions survive joins, partial removal and F9. Rounded grid edges fade out. Linkable bridges and launchers get a clear view. Repair projections show percent per second. Both coverage views share adjustable pulse opacity.

## 0.7.3 · 范围规划（本地测试） / Coverage planning (local test)

- 选择超速、穹顶或修复器自动打开对应视图，默认开。按战役生产解锁预估可选材料，F3 切换，单圈显示，可填充范围并调整透明度。
- 施工、规划及未生效的加速用闪动底色预估，断电或未建成的投影器也参与。实测仍单独计算。
- 资源流场取消「集群框」，统一由 F10 控制。拖动网格按框四边向外延伸，灰白线宽翻倍。
- Selecting overdrive or repair blocks opens coverage. Preview unfinished and unpowered fields, toggle unlocked boosters with F3, and adjust area fill. F10 also controls panels in resource flow. Drag guides extend from the panel edges.

## 0.7.2 · 面板排布和存档（本地测试） / Panel layout and saves (local test)

- 单人存档恢复已建成建筑的手动分组、拆分和拖后位置。预览、隐藏和临时选择不保存。
- 默认吸附距离 17.5 像素，支持相邻同边对齐。可切换按地图格线对齐，拖动时局部网格淡入淡出。整格宽高默认开启，按列保留峰值、整表居中。
- Single-player saves remember manual groups and panel locations. Snap nearby edges or use the tile grid, with whole-tile sizing and a fading drag guide.

## 0.7.1 · 生产统计框（本地测试） / Production panels (local test)

- 跨度达到 48 格的集群优先居中。自动避让只看建筑实际占地和显示中的面板，F9 隐藏后其余自动框重新就近排列。
- 鼠标左键拖动统计框，靠近另一框时贴边，继续往里拖可重叠。位置不写入存档。
- Wide clusters now prefer the center. Hidden panels no longer occupy space. Drag panels to snap edges or push farther to overlap.

## 0.7.0 · 双语桌面版 / Bilingual desktop release

- 中英文菜单、设置、按键、生产、流场、覆盖和快照。青蓝色主菜单入口，筛选标题居中，统一「战役主线」。
- 预设区块直接用原版地图预览，卡片提升至 256 像素，详情和卡片共用缓存。修复重叠射程极短弧线的缺口和尖刺。
- 单机区块挑战可从暂停菜单放弃，二次确认后删除当前挑战存档并回到主页。
- Chinese and English UI, clearer cached sector previews, corrected turret range outlines and a confirmed Abandon action for standalone single-player challenge saves.

## 0.6.2 · 独立入口与分组吸顶

- 「开始游戏」中增加「区块挑战」「载入快照」两个独立入口，保留自定义游戏与载入页原有入口。
- 数字区块排序栏与命名关卡对齐，触顶替换、滚回恢复。按威胁排序时按可见档位分组，同档按编号排列；修复同档编号回跳。
- 流程可达预开直接要求着陆目标区块的科技，不借用本地资源或提前占领。移除挑战难度中不可用的重置选项和倒计时说明。

## 0.6.1 · 区块目录与开局设置

- 小地图等比显示、按需缓存。命名关按科技树广度优先或编号排序，数字区按威胁或编号独立排序。#27 固定末尾。筛选标题对齐，资源按数据库顺序显示。
- 开局左侧配置、右侧大图。难度默认跟随本星战役，可局内调整。科技推演止于向目标发射之前。记忆核心蓝图、物资和逐物品输入上限，科技不足时临时降档。
- 删减直观操作提示。快照列表默认隐藏 X 编号战役档，可在快速 SL 设置中恢复显示，不删除原档。

## 0.6.0 · 独立区块挑战与简洁 UI

- 自定义游戏增加「区块挑战」：双星小地图、编号和名称搜索、威胁/资源/攻防筛选；S 星数字区折叠，E 星只列命名关卡。隔离生成原版初始世界，新建普通存档。
- 按本星科技树、关卡前置和生产链推演流程可达科技，标注顺序可选项。支持全开、逐项开关、按档保存、单核心蓝图、半仓/空仓与逐项配货、S 星接收台共享外部输入上限。
- 默认开启简洁 UI，支持恢复完整提示。手持、拖线、蓝图和队列虚影所在的生产集群不再随鼠标淡出；已建或施工中的纯实体集群仍遵循原开关。

## 0.5.1 · 超速预览与图例

- 预计能提升的建筑整块按预计倍率色呼吸，取代呼吸边框。取消规划后恢复实测底色。
- 超速图例改为左对齐的 2×2 表格：未加速、超速投影、超速投影（相织布）、超速穹顶。待脉冲为零时隐藏该项。

## 0.5.0 · 快速 SL 与预览配色

- 暂停菜单「创建联机游戏」下新增等宽的「Viola · 快速 SL」。战役、普通存档和自定义游戏可保存快照并回退；联机由房主发起，使用原生世界重载。
- 快照列表按区块或地图分类，显示波次、游戏时长和相对/具体时间。支持多选删除；设置里可集中清理自动快照或全部快照，操作前二次确认。
- 「载入游戏 → 快照…」按需查看小地图，从只读源创建独立存档后载入，取代「另存测试档」。
- 预览框按预计倍率配色并循环渐变，虚线与预计值同步配色。资源流场标题显示当前按键，缩短界面提示。

## 0.4.2 · 实时超速预览与单区块快照

- 范围效果在视区内逐帧更新。有效场等待脉冲显示橙色，249.9% 归入穹顶档；紫框和紫字预览放置超速器后的提升。
- 建造时默认隐藏附近生产数据，边框和连接线默认保留，可分别切换。X B518 的悬停单位射程虚线跟随单位透明度。
- 单机战役暂停菜单新增「Viola · 区块快照」。读取同区块的 X 编号档、创建快照、另存独立测试档，回退前自动留一份快照。

## 0.4.1 · 射程与建造预警

- 默认常显各队炮塔射程并集，敌方波次清场区单独合并。手持、连线、蓝图、队列和在建项目有风险时显示橙色警告。设置可关，切换键默认未绑定。
- 视角保持由资料窗口扩展至资源搜索等界面操作；暂停时移开的视角在继续游戏后保留至主动移动单位。
- 大小太阳能板按同一型号自动合组并共用名称，有大板时用大板图标。
- MindustryX 新增隐藏左侧悬浮齿轮选项，默认不隐藏，保留原快捷键。

## 0.4.0 · 范围效果与建造辅助

- 单引号键切换范围效果。超速模式显示未加速建筑、实际倍率、投影器供电及相织布状态；建筑治疗模式支持圆形和埃里克尔方形范围。
- 蓝图中的工厂可按每次粘贴独立成组，默认关闭，预览时按 F3 临时切换。F7 恢复自动分组。
- 新增「建造时淡化遮挡」。默认仅淡出鼠标 8 格内燃烧火焰；单位、其他特效、子弹默认正常显示，可单独调节。
- Viola 的 Windows F12 截图保存到 `D:\Pictures\Screenshots\mindustry`，保留原有前缀和剪贴板操作。

## 0.3.5 · 行星定位与原版优化

- 行星视图增加全区块搜索：编号直达，文字选取后定位，支持重命名及未解锁区块。编号和名称显示默认关闭，切换键默认未绑定。
- 「原版Bug修复」改名「原版优化」，新增暂停时查看资料保持视角、切换地图时清理残留碰撞体两个独立开关，默认开启。
- 新增[玩家功能表](FEATURES.md)，按现象列出功能来源、默认开关、恢复方式及影响范围。

## 0.3.4 · 原版Bug修复

- 默认将爆炸物混合器的区块条件从「占领工业区 32M」改为「着陆区块：工业区 32M」。悬停查看原因，取消勾选即可恢复原版条件。

## 0.3.3 · 头像 A

- 使用薇欧拉面部特写 A（256×256 PNG）替换 B。保留署名、内部 ID、设置与玩法逻辑。
- 新增本地维护规范和项目索引；源码包从 Git 标签导出。

## 0.3.2 · 首个 Git 基线

- 确认旧版源码包与本地工程一致后建立标签。旧版美术与署名以当时版本为准。
- 0.3.1 及之前版本未独立导入 Git，不用当前代码推造历史版本。
