# Viola's Assistant · 0.7.27

## 本项目采用 AI 辅助开发（Vibe Coding）

**失序负责需求、设计和实机验收，ChatGPT 6.3 Astra 参与代码实现、测试和文档编写。**

**Built with AI using a vibe coding workflow.** Eleveslaine directs the project and tests it in game. ChatGPT 6.3 Astra contributes code, tests and documentation.

作者 / Author: 失序 / Eleveslaine + ChatGPT 6.3 Astra

[下载最新版 / Latest release](https://github.com/SlaineCat/Violas-Assistant/releases/latest) · [玩家功能表](FEATURES.md) · [English quick start](#english-quick-start)

![薇欧拉](icon.png)

## English quick start

Viola’s Assistant is a desktop helper for Mindustry 160.8 and MindustryX B518 (160.9). The mod uses Chinese with a Chinese game locale and English otherwise. No Android DEX is included.

- **Install:** Download `Violas-Assistant.jar` from Releases. In Mindustry, go to Mods → Import Mod → Import File, then restart. Keep one copy only. Alternatively, search for Viola’s Assistant in the Mod Browser once indexed.
- **Play → Sector Challenge:** Try a vanilla campaign sector as a separate custom game. Choose tech, difficulty, a core schematic, cargo and Serpulo imports. **Pause → Abandon** asks before deleting the active single-player challenge save and discarding unsaved progress. It does not delete campaign sectors, backups or snapshots.
- **New sectors:** Sector challenges keep the original world processor programs and links. If an older save already lost its code, start a new challenge or load an intact snapshot. Settings → Viola’s Assistant → Vanilla Fixes restores confirmed increases in starting HP for both sides on Erekir by default. This runs only when a campaign sector or challenge starts fresh.
- **Play → Load Snapshot** opens a separate copy. In a game, use **Pause → Viola · Quick Save/Load**. Only the host can roll back a multiplayer game, and the rollback affects everyone.
- **Combat:** In command mode, select units for pooled HP, damage in/out, 3-second DPS and recent losses. Gold marks show every unit below half health. Hover over a non-core enemy building for HP. Targeted cores have matching map markers and bottom bars, numbered only for multiple targets. White shows recent damage or healing. Point at an enemy core with units selected and press **Insert** to estimate a frontal assault and a low-loss alternative. Estimates assume straight paths for up to 180 seconds and omit pathfinding and cover. Fog does not hide locally available information. Solo or as host, one move can guide ground and naval units through successive bends. Enable both assists to prefer a safe route before a fork, even if it takes longer. Click inside a circle to push; direct attacks prefer firing from outside. If no safe detour is found, ground and naval units follow native orders and can take fire. Turn these assists off separately in Settings → Viola's Assistant → Combat. In **Multiplayer**, choose Off, Host commands only (default) or Everyone on my team. The host handles native teammate commands. Teammates can use movement assistance without installing Viola, including in mixed vanilla/X rooms. Local overlays require their own installation.
- **Turret ranges:** Outlines show nearby threats to your build, piloted unit or squad. Filter by current ammunition. Inactive turrets still count for build warnings and avoidance. For a manual view use apostrophe → Turrets. Select Squad, Ground, Air or All and filter by turret type. Fills default to 18% and are separate from projector fills. These filters do not suppress spawn or build warnings. Nearby build warnings share a label within 10 tiles of a group’s first plan. The label shows both turret and spawn risks when applicable.
- **Production:** F10 toggles panels. F2 mirrors the selected cluster below the pause banner without moving the original. Press it over empty ground to clear. Nearby link fading starts at 32 pixels per tile (adjustable from 8 to 96). Sector Challenge keeps recent preview textures and caches downscaled cards locally. Clusters spanning 48 tiles or more prefer the center of their bounds. Left-drag a panel to snap nearby edges (17.5 px by default), or push farther to overlap. Choose tile grid alignment to show a local grid while dragging. Panels round up to whole tiles by default. Single-player saves remember manual groups and dragged positions for completed buildings. Point at a building and press F9 to hide its panel and free the space; press again to restore its position. Manual positions survive regrouping while original buildings remain. Hold Alt to drag panels over a bridge or launcher. The grid fades out around rounded corners. Repair labels show percent of max health per second; circular sources add and overlapping square sources use the strongest. Adjust pulse opacity (36–80%) under Appearance and layout. Backslash opens resource flow; F10 also toggles panels there. Apostrophe favors repairs for defense, turrets for attacks and overdrive otherwise. Unavailable tabs stay hidden. Radar shows maximum reach with solid circles for built radars and dashed circles for plans. Automatic repair coverage closes when you deselect the repair block or switch to a different kind of block, even if repairs are still queued. Overdrive follows projector schematics and nearby work until construction moves away. Manual tabs take priority. Selecting an overdrive or repair projector opens its view by default. Pulsing colors forecast coverage even during construction or power loss. F3 switches unlocked optional materials unless used for schematic grouping or joining. Area fill is optional (50% opacity by default). Orange warnings mark dangerous placements. Rebind these in Controls.
- **“Courier Service” (solo or host, mild cheat, off by default):** Enable in settings. Link a friendly processor to projectors, check “Use Viola’s coordinated delivery” and save both in a schematic. Idle aircraft physically deliver phase fabric or silicon from cores. Selection alone does not interrupt deliveries. Actual orders take precedence. Use “Resume deliveries” for interrupted couriers and confirm any legacy aircraft carrying unverified goods. Only the host manages multiplayer dispatch. Teammates can edit ordinary processors. Placing a marked processor or changing its program or links is reserved for the host, even when dispatch is off. Allow multiplayer deliveries is checked by default and still requires the main courier switch. Local and host saves retain verified cargo, pending pickups, remaining stops, route assignments and transfer cooldowns. Existing shortages still require actual delivery. Busy single-core networks pair distant and nearby stops and send relief when a scheduled flight risks running late. Poly and Mega limits are 0–24 each (default 6), after keeping the reserve. Core reserves are 0–10,000 per item (default 2,000). During planning or inspection the HUD shows three-minute uptime, brief supply issues and Resume deliveries. Retiring couriers return surplus to cores and disperse. Couriers go around dense formations, yield to other aircraft and avoid known anti-air threats. With delivery enabled, eligible delivery-only programs on newly pasted processors are backed up and replaced. The library original stays unchanged. Review eligible legacy delivery programs before bulk migration. The inactive backup travels with the processor and schematic; editing the marker can destroy it. Uncheck and confirm to run the backup with current links. Turning dispatch off leaves cargo on units and keeps programs inactive. Saving with the main switch off, or with multiplayer delivery disabled while hosting, omits manifests from that save.
- **Fog and difficulty** — Toggle fog of war starts unbound. Bind it in Controls. In a campaign, toggling saves the change for the current planet. Only the host can toggle it in multiplayer. Viola preserves earlier exploration when you save with fog off. Unmodded clients may retain building markers. Applying difficulty during challenge setup updates the planet’s campaign settings. Once started, each challenge has its own settings.
- **Launch Pad Planner** — In a solo Serpulo campaign, open sector stats or the pause menu to lock routes and redirect exports. Link advanced pads to a processor to set a stock threshold. A sector with detected or recorded pads can be redirected before its first shipment. All pads there share one destination. Enabling control stops the processor program and stores a backup that travels with schematics. Editing the marker can erase it. Uncheck and confirm to restore the program with current links. Check dispatches and receipts in the logistics table.
- **Windows:** F12 saves a window screenshot to `D:\Pictures\Screenshots\mindustry` and copies it to the clipboard. Disable this feature before uninstalling to restore the original shortcut.
- **Build:** Install JDK 17 and PowerShell. Run `./build.ps1 -Game <directory>` with a legally obtained `vanilla.jar` (160.8) and optionally `desktop.jar` (X B518) in that directory. The build runs headless tests before producing the JAR. No game binaries are included.

## 许可 / License

本项目的代码、文档和图标采用 [GNU GPL 第 3 版](LICENSE)（仅第 3 版，`GPL-3.0-only`）。官方版本可通过 GitHub Releases 或游戏内模组浏览器免费下载。允许商用和收费分发，分发时须遵守 GPLv3 的要求，包括保留版权声明、提供许可文本，并在分发 JAR 时按协议提供对应源码。详见 [NOTICE](NOTICE)。

The code, documentation and icon are licensed under the [GNU GPL, version 3 only](LICENSE) (`GPL-3.0-only`). Official downloads are free on GitHub Releases and in the in-game Mod Browser. Commercial use and paid redistribution are permitted under GPLv3. Keep copyright notices, include the license and provide corresponding source as required when distributing a JAR. See [NOTICE](NOTICE).

许可自本次变更起生效。此前发布的版本（含 v0.7.27）保留各自随附的许可。

This change applies from this revision onward. Earlier releases through v0.7.27 retain their original license notices.

Mindustry 桌面客户端辅助模组。适配 Windows 原版 160.8 与 MindustryX B518（160.9），Java 17 字节码，无前置模组。桌面 JAR 未含 Android DEX。

## 安装

从 Releases 下载 `Violas-Assistant.jar`，在「模组 → 导入模组 → 导入文件」中选中它，重启游戏。更新时保留一个版本。不要把源码压缩包当作模组导入。

- 设置 → Viola's Assistant：常驻显示、实际与效率、平均时间（1～60 秒，默认 10 秒）、单机保存统计、截图、自动分组间距（0～20 格，默认 3）、圆角、填充、整体不透明度、标签大小、原生钻头/泵速度提示。
- 设置 → Viola's Assistant → 原版优化：四个开关默认开启。切换地图时清理旧物理世界残留的待加入碰撞体，不取消有效碰撞；暂停时用 WASD 移开镜头后，点击按钮、打开资源搜索或资料框、在输入框打字及关闭弹窗都不因自动跟随回中；继续游戏后移动单位恢复跟随。保留主动定位、观战及过场行为。另保留爆炸物混合器修复。在工业区 32M 建立基地即可满足区块条件，不必先占领；其他研究条件不变。悬停可见原版条件与修改理由：「失序认为这不符合地图的设计意图。」关闭即恢复原版条件，不撤销已有研究。
- **补回 E 星开局建筑血量**默认开。新开 E 星预设战役区块或区块挑战时，敌我双方按核实的新旧上限差额补血。例如强化流体路由器从 60 上调到 250，原本少 15 点的仍少 15 点。关闭后新局沿用地图原值。原地图文件、已有进度、读档、快速 SL 和废墟不变。
- 设置 → 控制 → Viola's Assistant：修改快捷键。MindustryX 或其他模组已占用同一键时请重新绑定。

| 默认键 | 操作（指向建筑占地，不是标签） |
|---|---|
| `\` | 打开 / 关闭资源流场（反斜杠键） |
| `;` | 电力模式指向电力节点或用电建筑筛选电网，指向同一建筑或空地取消 |
| F2 | 选定目标集群，顶部同步显示读数；在空处再按取消 |
| `'` | 打开 / 关闭范围效果。布防优先治疗，进攻优先炮塔，平时优先超速 |
| F3 | 优先切换手持蓝图的工厂分组。空手且已用 F2 选组时，指向另一组的建筑可加入目标组。范围视图下其余情况切换预估用料 |
| F4 | 拆成独立集群，不再自动加入 |
| F7 | 指向集群全部成员恢复自动分组；已拆出的单机需单独恢复 |
| F9 | 隐藏 / 恢复指向的集群，隐藏后仍能指向原建筑恢复 |
| F10 | 全局显示 / 隐藏，不影响截图，采样继续 |
| F12 | 截取当前游戏窗口完整画面（含 HUD）并复制到剪贴板 |
| Insert | 指挥模式选中部队后，指向敌方核心，预估攻核兵力 |
| 未绑定 | 行星视图：切换区块编号和名称（初始关闭，也可在模组设置中开启） |
| 未绑定 | 切换「临战射程、出生点与建造预警」（默认开） |
| 未绑定 | 切换战争迷雾。战役同步本星设置，其他地图随档保存，联机仅房主 |

## 简洁界面

「设置 → Viola's Assistant → Viola 使用更简洁的UI」默认开启。超速图例简称「小超、布超、大超」，灰字「指向建筑……」提示可悬停查看。设置、流场、集群操作等省略重复提示。关闭可恢复完整名称和说明；清理、回退等后果和确认始终保留。

## 开始游戏 → 区块挑战

在「开始游戏」直接点「区块挑战」，也可从「自定义游戏」进入。选择星球、地图，再点「开始挑战」。每次从原版默认地图开始，自动新建一个普通存档，后续从「载入游戏」继续。挑战无需解锁，不沿用战役基地或研究进度，也没有行星视图。正常的自定义地图入口不变。

挑战保留原图世界处理器的程序和连接。旧版挑战如果已经存下空程序，更新后请新开挑战，或从代码仍完整的快照恢复。用「载入快照」可先打开独立副本。

**单机放弃**：挑战暂停菜单最上方点「放弃」，确认后删除当前挑战存档，丢弃未保存进度并返回主页。另存的其他档、战役、快照和已有备份不受影响。联机不提供此操作。

- **找地图**：按编号或名称搜索。塞普罗的数字区块在战役主线下方折叠，搜索可直接找到；埃里克尔只列战役主线。按威胁、进攻/防守和资源组合筛选，多选表示必须同时有。卡片及开局右侧大图按原比例显示。战役主线和有设计图的数字区块直接用原版地图预览，其他区块按需生成。卡片长边上限 256，详情使用地图原始分辨率（长边上限 1024）。游戏数据目录 `viola-challenge-previews` 按版本、星球和编号保留 v2 原图。首次缩小到卡片时另存缩略图，重启后可直接读取，损坏时从原图重建。原图尺寸已适合卡片时不重复存储。重开列表复用最近 64 张卡片和 4 张大图的纹理，超大窗口按实际可见量临时扩容；详情始终取原图。首次生成未缓存的区块仍会有开销，缓存只影响预览。资源取自原版 160.8 初始地形，攻防按开局阶段分类。
- **排序**：战役主线默认由科技树起点广度优先排列，也可按编号。两星共用当前排序。塞普罗数字区块按显示的威胁档从高到低排列，同档按编号升序；也可独立按编号排序。两组都能切换升降序。数字区排序栏滚到顶部后替换战役主线排序栏，滚回即恢复。#27 作为彩蛋始终排在数字组末尾，特殊威胁不列入筛选。资源图标和筛选项均为物品在前、液体在后，各按数据库顺序排列。
- **难度**　开局页与本星战役共用难度设置。点「应用」会保存到本星战役，之后新建的挑战沿用。不同星球和已有挑战互不影响。休闲至毁灭共五档，双星均可切换迷雾、隐藏出生点、不可预测的 AI 波次、禁用暂停；塞普罗另有 RTS 进攻 AI。独立档无区块入侵，「重置丢失区块」仅战役适用。开局后可从暂停菜单「本局难度」调整并随档保存，波次间隔从下一波起调整。
- **本局科技**：默认「流程可达」，也可选「科技全开」。点科技数字，可按类别、名称逐项开关；开局后在暂停菜单点「本局科技 → 应用」，正常保存后随存档恢复。两星独立，建筑与单位遵循本关原有禁用规则。物品科技约束携带、外部接收和蓝图配置，调整科技不清空已有库存或拆除实体。
- **流程可达**：计算向目标区块发射前的科技，区分着陆、占领、研究前置与生产链。只要能生产一种材料就视为数量足够，不模拟运输、空间、电力或作战难度。从起始关推进可达关卡及支线，不借用目标区块本地资源或占领条件。独立档没有战役研究流程，因此推演结束后额外预开直接要求着陆目标区块的科技，不再用它们推导其他科技或物资。例如冰冻森林预开电弧，不因此解锁煤或石墨。起始关只有初始科技，局中需要新科技可手动开启。用这条路线与必经路线的差集估计哪些科技受顺序影响，标为 ◇ 并默认开启。它是理论上限，可能与某次战役进度不同。
- **核心和物资**：默认使用已开启的最高档单核心，也可选其他核心或本星单核心蓝图。核心、蓝图和物资偏好按星球记忆，重启保留。科技不足时临时降档或改用裸核，条件恢复后再用原选择。按原版核心尺寸加两侧余量，宽高均不超过 15 格。每种物资上限只看核心本体，默认建材各带 50%，也可选 0% 后逐项输入。沙、煤、硫化物、爆炸混合物等非建材可手动添加；锁定物资不能携带。
- **塞普罗外部输入**：开局前按物品设置每分钟输入上限，默认 0，重启保留，可全部清零。同种物品的接收台共享额度，不同物品独立计时。0.6.0 创建的旧档仍沿用当时的共享额度。启用接收台科技后，建台、选物品并供水，按原版整批落货，空闲不囤积多批。不会向真实战役区块发货或扣取资源。

## 战争迷雾

在「设置 → 控制 → Viola's Assistant」绑定「切换战争迷雾」。局内按一次切换，再按恢复。战役只同步当前星球，普通地图和已经开局的区块挑战只改当前存档。联机由房主切换，规则同步全员。

短暂关雾查看地图不会把全图记成已探索。用 Viola 保存和载入时，即使关雾期间退出，再开雾也会保留原先探索的地块和看见过的建筑。旧档已经丢失的探索记录无法补回。原本只有动态视野的自定义地图会恢复原有模式。联机时，未装 Viola 的队友也会收到开关状态，但其本机可能保留临时看过的建筑。

## 炮塔射程与建造预警

「设置 → Viola's Assistant → 战斗 → 临战射程、出生点与建造预警」默认开，独立于 F10。建造、亲自操控或指挥部队接近敌塔时，会按队伍色合并能命中相应目标的射程边线，提前约 20 格提示。空军不看纯对地塔，舰船按地面算，混编取并集。自动提醒不弹面板、不填色。退出指挥模式后仍跟随正在推进或交火的队伍，撤出时在警戒带内最多延续约 3 游戏秒。重新选兵立即切换。波次清场区仍单独合并，用较粗的波次队伍色边线；地图规则隐藏的刷点仍不显示。没有波次清场的敌方核心不算清场区。

手持建筑、拖线或放置蓝图时，以计划建筑为准，纯防空塔不会因地面建筑亮圈。缺弹、断电或停用的炮塔在自动边线和「范围效果 → 炮塔」中都不画圈，恢复火力后重新显示。正常装填或暂时没有目标仍显示。建造警告与指挥避炮会考虑暂时停火的炮塔。

指向敌方炮塔，Viola 的血条框会在血条正下方显示等宽的弹药条。物品炮塔按弹药量填充，图标后的「剩余发数/满载发数」按完整射击轮次计算。液体炮塔显示弹液图标、对应颜色和百分比，电炮显示供电百分比。移开鼠标隐藏，也可在「战斗 → 显示敌方建筑血条和炮塔弹药条」一起关闭。

放置、拖线、蓝图、待建队列及施工中，可能遭到炮击或波次清场的建筑会出现橙色 ⚠。以每组首个危险位置为中心，10 格内共用一条提示。两种风险同时出现时一起显示，远处另行提示。附近的自动生产面板可在顶部显示警告。没有合适面板、已手摆或隐藏时，在建筑附近独立显示。所有受威胁的占地仍保留，生产数据照常分组。只有能对建筑开火的炮塔触发炮击警告，和当前兵种、手动勾选的炮种无关。判定考虑射程、最小距离及目标大小，按建筑占地格判定波次清场。警告表示潜在危险，不保证敌方有弹药、供电或一定锁定该目标；不模拟弹道、遮挡和第三方自定义索敌逻辑。

- **大小太阳能板**遵循已有净间距和手动分组，两者按同一型号自动合并。共用「太阳能板」名称，含大板用大图标，功率仍逐台求和。
- **MindustryX 修改 → 隐藏左侧悬浮设置按钮**默认关。开启后收起 X 的齿轮，仍可用 X 的悬浮窗键（默认 Z）；关闭后遵循 X 原设置。原版不显示此分组。

## 范围效果

按单引号键 `'`，手持超速、雷达或治疗建筑时先看对应页，布置墙、炮塔和防御蓝图优先看建筑治疗。指向敌塔、指挥进攻或亲控作战单位接敌时优先看炮塔。没有明确意图时按「超速 → 雷达 → 建筑治疗 → 炮塔」选首个可用页。按实际建造栏隐藏不可用页，其余页顺序固定。再按一次或点 × 关闭。范围效果与资源流场互斥，开启期间暂时隐藏生产面板。数字在缩小视角时会省略，指向己方建筑仍可查看详情。视区内逐帧更新，全队摘要每 250 毫秒更新一次。白字和静态底色表示实测。有有效投影但倍率尚未超过 ×1 的建筑单列橙色「待脉冲」，数量为 0 时隐藏这一项。待脉冲统计的是受覆盖建筑，不是缺料的穹顶数。读档初次蓄能或高倍速时，旧加速到期和下一次脉冲之间可能有短暂间隔；请结合穹顶运行率和库存判断是否断供。249.9% 也归入穹顶档。

**炮塔页。** 手动分析全图的敌方炮塔，不要求进入战斗，也不受自动提醒开关影响。「随队」按选择的单位过滤，空选时显示全部；也可选「对地」「对空」「全部」。勾选或点「只看」可单独筛选某种弹药。炮塔页填充默认开，透明度 18%，可独立调至 0～100%。换图清除筛选。手动筛选不会改变移动避让或建造预警。

**炮塔类型。** 只列地图上实际存在的敌方炮塔，按核心数据库的固定顺序倒排，例如天谴、泰坦、撕裂。每行显示建筑图标、当前主弹药图标和名称。三座撕裂分别用铍、钨、碳化物时可分别勾选，换弹后列表、颜色与射程一起更新。混装按下一次可用弹药判断，冷却液和加速剂不拆行。空仓标灰显示「无弹」，停火时不画圈。手动范围按同队、同炮型和同弹药合并，保留最小射程盲区。自动边线仍按队伍合并。

选择超速投影、超速穹顶、修理器、修理投影或再生投影器时，默认自动打开对应视图。自动治疗页只在手持修理建筑时显示。取消选择或换成其他类型就收起，即使建造队列里还有修理器。自动超速页会延续到附近接电、接带、补投影。手动打开或切页则由你决定何时关闭。手动关闭后不会因仍拿着同一建筑而重开。可在模组设置关闭「选择超速或修复建筑时自动打开对应视图」。

- **什么时候算换了任务：** 拿起或提交以超速为主的蓝图也会打开超速页，例如「穹顶 + 微型处理器」。输送、电力节点、电池、卸载器和微型处理器不计主体。最近 8 个投影地点，在最大半径外再留 12 格；放下超速后，新提交的一批非拆除计划全部远离这些地点，自动页才收起。暂停、空手和移镜不会超时关闭。
- **雷达：** 实线是己方已建雷达的最大探测范围，虚线是手持、蓝图、队列和施工中的预计范围。即使刚通电也按最大半径画圈，不表示当前已揭开的迷雾。可填充范围，不叠加建筑色块或数字。
- **看这里将来能不能加速：** 手持、拖线、蓝图、队列中的有效规划和施工建筑都参与预估。预计能加速的建筑以对应颜色闪动；未建成且没有覆盖时闪红。超速器即使还在建、断电或停机，也按建成且供给充足估算。重叠取最强，不叠乘。白字和全队摘要仍按实测，不把预估写进产量历史。
- **切换用料：** 依据原版战役「生产」目标判断解锁，不依据沙盒的可使用列表。小修理器看硅，修理投影和小超速看相织布。未解锁时隐藏对应提示，解锁后默认按使用该材料预估。按 F3 或点面板按钮切换已解锁的选配材料，只画选定半径的一圈。按键跟随「加入集群」的实际绑定，换图恢复默认。超速穹顶的必需材料不参与开关。
- **超速、雷达和治疗填充：** 默认关闭，透明度默认 50%，可在范围面板调到 0～100%。圆形、方形各按自身范围填色，填充时保留边线。原版和 X 已识别的桌面绘制批次中，隐藏对应的重复预览圈；第三方替换绘制批次时保留原生绘制。

- **先找未加速建筑：** 亮红色是允许超速、没有加速且没有有效场的建筑。不可超速的建筑不填色。关闭简洁 UI 后，左对齐的 2×2 图例上排为未加速、超速投影（青色 ×1.5），下排为超速投影（相织布）（绿色 ×2.25）、超速穹顶（金色 ×2.5）。其余倍率按己方实际范围分档，包括模组与过渡倍率。静态底色按建筑当前 `timeScale()` 着色；预计效果高于当前倍率时改用闪动的预计色。白框提示余效或其他来源。
- **再查原因：** 投影器中心的菱形显示运行、停机、断电，相织布解锁后金点提示缺布。普通投影缺布仍能提供基础加速，穹顶缺必需材料会停机。指向设备可查效能、预计范围与实际脉冲，断电后旧加速可能短暂保留。
- **建筑治疗：** 「每秒恢复 %」显示建筑受损时每秒能恢复的生命上限百分比，满血也可看覆盖能力。白字按当前投影器效能、充能、超速和抑制状态折算；彩字和呼吸底色预估建成、供足且解除抑制后的效果。手持、蓝图、队列和施工中的修理源与目标都参与。圆形修理场相加，方形再生场只取最强，两类合并不截到 100%。例如两台基础修理投影都满效时为 5.28%/秒。数值是按游戏秒折算的能力，不是这秒实际涨血量。白框表示近期有治疗记录。再生投影器的相织布增强也随解锁及 F3 切换。
- **呼吸色：** 在「设置 → Viola's Assistant → 界面外观与排版」调节上下限，超速和修理共用，默认 36%～80%。设成相同数值即可常亮，不改变范围填充透明度。

## 战斗

在「设置 → Viola's Assistant → 战斗」分别切换。战斗读数不受生产统计 F10 控制。血量、战绩、目标、通行队列均不写入存档。战斗信息仍按无战争迷雾显示。查看这些信息不会切换迷雾规则。只读取本地已有实体和事件，无法补齐联机时未同步的信息。

**指挥部队。** 进入指挥模式并选兵，右下角单体信息框上方显示当前部队。总血量按生命值之和除以上限之和，不把护盾混入。每个低于 50% 的单位都有一条金色粗斜线，位置按整条血条计算；重合处合并，空间足够时显示数量。白色是最近损失或恢复的血量，换编队不把增减员当作治疗或伤害。

承伤、输出和阵亡按本场战斗累计，两行 DPS 按当前选中单位最近 3 游戏秒计算。靠近同一战线的增援可以接续记录，拆队、重选不中断。按已跟踪成员、约 80 格内的队伍中心和明确攻击的核心区分战线；混选只合计，邻近战场仍可能误合。连续 60 游戏秒无交战后清零，指挥模式中全灭保留结果 5 游戏秒。暂停不计时。生命减少按实际掉血计算，治疗不抵扣已受伤害。优先使用 X 的生命变化事件，原版命中事件及逐刻差值作补充，近似值标 `≈`。同刻受击又回血、无法归属的伤害或联机事件不全会漏计。

**敌方目标。** 指向非核心敌建查看生命值；己方指挥攻击或近期命中的敌核在屏幕底部上下排列。直接换令后，没有命中记录的旧目标消失；己方命中后可保留 5 游戏秒。核心被摧毁或易主时移除。只有同时显示多个目标时，才按颜色和编号对应地图上的脉冲环或分段环。底部血条可选战纹、紧凑或关闭；标记也可单独关闭。白条停留约 0.15 游戏秒，在约 0.6 秒内追上实际值，回血时从相反方向追上。

**预估攻核兵力。** 指挥模式选兵，指向敌核按 Insert（可改绑或解绑），只查看推演，不下令。沿当前兵种配比换算对地兵力，同时列出强攻最低量和低损建议。还有其他敌核或抽样受限时优先保留战力，低损目标为保留 85% 当前血量与护盾；仅余一核时优先显示强攻最低量，低损目标为 70%。不判断整张地图是否必定获胜。仅给射程内发电机、炮塔和直接供弹带的建议，不推算全图物流。

预估按 1 游戏秒步长、最多 180 秒比较正面强攻、稳步拆防、边缘游击。按每击护甲与穿甲、状态与规则倍率、武器射程、炮塔弹药、供电、超速和冷却等估算，计入沿线炮塔、游敌、附近工厂在产一批、核心修复及力墙。**只看直线交火，未模拟完整地形与寻路**，不保证命中、补给、溅射、碎片或模组特效准确。按现有信息试算，取最多 4096 个单位、12 类、24 座炮塔、32 个游敌和 8 家工厂，超出有抽样提示；兵力上限取 64 和当前参战数的 4 倍中较大者。

**移动辅助（默认开启）。** 单人跟随自己下达的移动和攻击命令，联机按房主选择的范围生效。保留碰撞、控制器和命令队列。只选中单位不干预。逻辑接管、直接操控、巡逻、冲撞或停止时让权。编辑器不引导。

- **射程避让：** 点圈内可强攻。两项辅助都开时，陆海单位向圈外移动，会在岔路之前从终点反查可走通的安全路线，优先走全程不进圈的路，哪怕更远。按该兵种能否被命中、单位半径和炮塔最小射程判断，暂时断电、缺弹也留余量。关闭通行辅助时仍保留近处绕行。空军仍在边缘减速绕行。直接点敌建，能在圈外开火就优先留在外面。**必经火力区可能受伤**，推挤、地形变化、搜索上限也可能影响结果。
- **陆海通行**　点一次空地，坦克可以提前转向，沿车头推进，借墙面滑过短弯。舰艇边走边转。混编时优先放行预计能更早通过的快车，慢车有安全空位时主动靠边，随后汇入。跟车随前车调速，小单位稍留间距。单车道里前车先走。想让大单位先走，单独选中它们下令即可。
- **闸门和岔路**　适合触发我方自动门的单位会提前规划穿门，在门前等感应开启。普通门和敌方闸门关闭时挡路。连续弯道前方拥堵时，单位会尝试走附近可见、能重新汇合的安全岔路。没有合适岔路时跟车等候。
- 通行辅助沿原有命令引导，接近终点恢复原生队形，保留碰撞、还击与后续命令。指定攻击、停驻、冲撞、巡逻、逻辑或玩家接管不会被当作普通移动。短直口可分列让行。局部分流仅选预计峰值火力和累计承伤都不更高的可见宽路，手动排队不主动分流。超过 256 格先由原生寻路接近。大地图、临时封路和终点拥堵仍可能影响通行。

## 联机

在「设置 → Viola's Assistant → 联机」调整自己开房时使用的设置。桌面房主运行算法，队友使用原版指令和同步。原版与 X 混合房间里，队友也可免装使用房主提供的移动辅助。加入别人的房间时，这一栏只读，显示本机开房偏好。产量、流场、炮塔范围、建造预警和战斗面板由各自安装的模组显示。

| 选项 | 开房时的效果 |
|---|---|
| 移动辅助 | 默认「仅房主指挥」。选「我方全体玩家」也辅助同队玩家新下达的指令。选「关闭」停止引导。通行、避炮分别沿用「战斗」中的开关。切换范围后请重新下令。 |
| 允许联机配送 | 默认勾选。还需房主开启「外卖平台」总开关。关掉任一开关即停止派单，货留在单位上，原程序仍停用。停运期间保存不写入货单。 |
| 仅房主管理 | 固定勾选。只有房主能用 Viola 配置、迁移、恢复和调度。同队玩家仍可建造、编辑普通处理器。已有配送标记的处理器只能由房主放置、改线或改写，停运时也一样。处理器中的备份会随地图同步。 |
| 快速 SL | 仅房主可操作。回退会让全员重载同一世界。 |

例如，房主下令让坦克通过窄口，同名队友随后改令。默认设置下，坦克按队友的新指令走，房主的引导停止。选「我方全体玩家」后，队友的新指令也会获得辅助。追加路点时，先按当前路段的下令者决定是否辅助，开始执行下一段时再切换。退出、换队或接管时解除原引导，重连后重新下令。

## “外卖平台”

**轻度作弊，默认关闭。** 单人或联机房主可用。地图须允许逻辑控制单位，编辑器不派单。配送消耗本队核心库存。同队玩家有建造计划时，幻型、巨像优先让给建造。

1. 在「设置 → Viola's Assistant → “外卖平台”」开启统筹运输，调整机型、保留量和配送目标。
2. 建一座超速穹顶和一个微型处理器。用原版方式连接穹顶，在处理器上勾选「使用 Viola 的统筹规划运输」。也可以先勾选再连接。无需编写程序。
3. 把两个建筑一起保存成蓝图。以后粘贴建好、处理器运行且连接有效就会参与全图调度。多个处理器连到同一建筑只算一处。设置里可查看接入数、配送中、待派、缺货和待恢复数。

| 目标 | 物资 |
|---|---|
| 超速穹顶 | 相织布、硅（分别运送） |
| 超速投影、修理投影、力墙投影 | 相织布 |
| 修理器 | 硅 |

**派单。** 约每 15 游戏刻检查一次，优先保障超速，再节省飞机。结合库存、消耗进度、时间倍率、返程、装卸和每批到达时间计算。允许同一客户同种物资多机接力；远程大超错峰取货，反复见底的客户提前补给。能赶上才考虑复用飞机和顺路合单。真实取送沿用原版逻辑距离、单位载量、90 刻冷却和建筑接收量。调度是估算，不保证运力不足、缺货、敌火或超长距离时不断供。航线会避开已知防空火力；绕路会延长配送时间。

**控制权。** 星辉（Flare）可用全部空闲机，苍穹（Zenith）需另行开启。幻型（Poly）、巨像（Mega）派单上限各为 0～24，默认 6。每种先扣除至少保留的数量（默认各 6 架），再按上限派单。例如共 24 架、保留 10 架、上限 24，最多派 14 架；玩家建造时暂停借用。只有空闲移动模式才接单，原版默认的重建或维修模式需你手动切到移动。选中、全选或进入指挥视图不会停止接单或配送。下达命令或直接控制时才让权；不会抢辅助、采矿、战斗、其他逻辑控制、已有货物或载荷的单位。T4、T5 不参与。

**保留库存。** 核心每种物资至少保留 0～10,000 件，默认 2,000，取货时再次核对。已有设置沿用原值。这个底线只限制平台取货，其他建造或物流仍会消耗库存。

**高负荷分线。** 单核心、较多穹顶且运力吃紧时，按载量和路程把相织布和硅分开排班。大载量机尝试连续服务三个邻近远站，星辉在长短途之间轮换。余货可留到下一次同种物资补货，减少空跑。新增空闲机不重新洗牌，缺少机组时优先补空位。预计固定班次赶不及、还有可用飞机时可单独补派。超出线路条件时沿用动态派单。手持建设、实际施工时仍保留辅助机；远处未执行的队列不会一直占用预留。

**恢复配送。** 中途指挥后，退出直接控制，在左下角运行率面板或“外卖平台”设置点「恢复配送」。有选中单位时只检查选中范围，未选单位时检查全图。单人取消移动、攻击及排队指令前会先确认。联机需先结束当前指令。原货优先返库，再按需接单。机型限制、移动模式和其他任务保护仍有效；不接收换过种类的货物。

**重进存档。** 平台开启时自动续单，不必先点「恢复配送」。旧版记录可以读取，但没有记下的后续站点只能重新安排；新版保存后，正常续跑沿用原班次。保存前已经见底的建筑仍须等飞机把货送到。判断读档是否引入停机，请在全部客户稳定运行时保存，再从重进的第一帧观察。货单恢复只读取有效外卖连接，不改处理器原码或发射台接入。

**查看运行率。** 手持投影器、处理器或相关蓝图，查看范围、进入指挥模式、悬停客户或标记处理器、配置处理器时，左下角按类型显示全图已接入的客户运行率。统计最近 180 游戏秒，按每座建筑实际接入时间加权；只有 20 秒就只算 20 秒，暂停不计时。启用且原生效能大于零算运行；缺可选强化材料但仍工作的小超不会算停机。关闭平台或换图清空历史。

**查断供。** 运行率下显示简短原因和「恢复配送」。健康时不列空原因；近期记录有单独前缀。设置中的平台区域保留当前情况与近 3 分钟记录。可区分核心没有可动用库存、没有可派空机、首批在途、到货晚于消耗、客户停用或无电等。最近一次已供货后耗尽会记录位置和距核心格数。远程航线按星辉速度估算；在途延迟不等于一定是距离造成。首批到达前和缺电等停机均按实测计入，不承诺任意地图永不断供。

**退役与避让。** 完成或取消任务后，已知配送余货返库，满仓先到外围等空位，避免核心焚毁物资。核心附近的空闲外卖员散到约 11～14 格外，有新单即可再次派出。旧档没有平台记录时，可点「恢复配送」检查空闲移动模式的硅、相织布携带者，以及坐标标记指向已接入处理器的候选。确认后才允许它们把已有货物送给客户或返库，不清除原标记。其他逻辑控制、采矿、重建或辅助中的单位不接管。

其他逻辑已经控制的飞机不归平台调度；玩家和原生逻辑之间的权限不变。飞行中预判友机交叉、让行，密集停驻或慢移的友机群按整体轮廓绕过。如果起点或目标在机群内，则允许进出该群，仍做单机让行。也对可见的防空炮塔及能对空的敌机或地面单位绕路，尽可能在射程外接近到可交货距离。没有安全路径时等候重试，已进危险区则优先撤离。战争迷雾、突发移动和密集弹幕仍有风险。

**停止与恢复。** 断开连接、停用处理器或关闭某一配送类别会取消对应站点，剩货尽量返库，满仓等空位。关总开关、玩家接管或换图后不会强行卸货，单人和房主的本地存档独立记录已核实的货单、空机取货、剩余各站与数量、返程余货、班次和装卸冷却，读档核对队伍、单位、位置、货种、数量、原标记以及当前连接，失配就不认领。物资只由原版存档保存。玩家中途接管的订单不自动恢复，关闭总开关或开房时关闭联机配送，再保存不写货单；队友加入时只接收原生世界数据，货单留在房主本机。关总开关不会恢复旧程序。

**迁移旧逻辑。** 单人或房主在“外卖平台”点「检查并迁移全图外卖逻辑…」，核对处理器和目标坐标、货物，再确认覆盖。支持固定或动态选货、按载量取货、轮换飞机、动态读取连接、返还余货等纯配送写法。仅对接入范围内的投影器生效。混合控制、实际联动分类器、非配送目标或无法确认的写法跳过。迁移会让旧程序交还当前运输单位，只有能核实来源的绑定标记才清理。进图不自动迁移已建处理器。迁移后按平台配方补货，例如大超会同时需要硅和相织布。

**粘贴蓝图。** 详情中只在相关蓝图上标注已使用或可替换。单人或房主启用配送且允许逻辑控制单位时，粘贴带有可识别纯配送逻辑的蓝图会自动停用并备份新放置副本的程序，保留相对连接，不修改库中原图。关闭平台后再粘贴可保留原程序。目标未随蓝图一起成功入队、连接不明或超出配置限制会跳过。

单台勾选非空处理器也会要求确认。原代码以停用备份随处理器和蓝图保存，**分享蓝图也会分享备份，手改或覆盖标记可能丢失备份**。取消勾选，核对来源和代码再恢复运行；保留当前连接，不回滚手动改动或执行进度。

## 蓝图与建造视野

- **每份蓝图独立成组：** 「粘贴蓝图时默认合并其中的工厂」默认关闭。持蓝图按 F3 可临时反转，确认一次或取消后回到默认。统一时保留各型号的独立生产列，不强并钻头、水泵，不改已有手动组。放下蓝图后指向该组按 F7 恢复自动分组。
- **连接桥和发射器：** 在「建造与连接时淡化遮挡」里设置「连接点附近淡化：每格最少像素」（默认 32，可调 8～96）。放大到每格达到该像素数，鼠标 3 格内有己方可指定终点的物品桥、液体桥、质量驱动器或载荷发射器时自动淡化。选中起点后，缩小或移远仍生效。自动连接的埃里克尔桥不触发。默认隐藏附近单位和生产框；连接时单位不透明度可独立调节。连接点优先接收点击，按住 Alt 可临时拖动挡在上面的统计框。
- **建造与连接时淡化遮挡：** 放置建筑或蓝图时，鼠标周围默认 8 格，中心淡出、边缘渐变，开始和结束约 0.16 秒。在同名设置分组调节半径、火焰、单位（含自己）、其他特效和子弹的不透明度。0% 隐藏，100% 正常。实体默认仅隐藏燃烧火焰，不隐藏烟雾和火球子弹。鼠标附近仅含已建成或施工中建筑的生产面板默认淡出。含手持、拖线、蓝图或排队待建虚影的面板保持可见，包括与实体混合的集群。建筑边框、填充和引线默认不隐藏，两项开关独立，橙色警告保留。B518 上降低单位不透明度会同步淡化悬停单位的射程圈，也会隐藏该单位的悬停逻辑连线。以实体中心计算，不改模拟；独立光照、延后绘制的特殊效果可能保留。若第三方替换了渲染批次或绘制组，会优先保留原画面。

## 快速 SL

**在局内回退**：按 Esc，在「创建联机游戏」下点「Viola · 快速 SL」。两种 UI 下悬停均显示「快速 Save/Load，在重大决策前可以回档。」战役打开「区块快照」，普通读档或自定义地图打开「存档快照」。点「保存快照」命名；点「回到此刻」并确认，先保留一份「回退前」快照。单机恢复后暂停。战役只回退当前区块；后续正常保存沿用当前槽位。新开的自定义局未保存时可以直接 SL，首次正式保存前的快照按地图名识别。编辑器不提供此入口。

**联机**：只有房主能保存和回退。房主确认后，游戏按原生换图流程向在线玩家重发世界。快照保存在房主本地。

**从主菜单打开副本**：开始游戏 → 载入快照，或从「载入游戏 → 快照…」进入。按区块或地图展开，点地图图标看小地图。点「载入」确认新存档名，默认如 `Serpulo · #226`、`Serpulo · 零号地区`。新档保留快照中的游戏时长、波次和地图内容，脱离战役关联，默认关闭自动保存。源文件保持只读。旧 X 编号战役档默认不列入快照。需要时开启「模组设置 → 快速 SL → 快照列表显示 X 编号战役档（只读）」。开关只影响列表，不删除文件。

**时间和清理**：首行显示名称、波次和游戏时长（小时:分钟）。第二行默认显示相对时间，超过两年显示日期。设置 → Viola's Assistant → 快速 SL 可切换具体时间，或点「快照清理…」按分类多选、清理回退前快照或全部清理。快照清理都要确认，只处理 `viola-snapshots` 下识别出的 Viola 快照。0.4.2 中名为「回退前」的旧快照按自动快照识别；新版使用独立标记。重要进度另作备份。

## 行星区块定位

在行星视图顶部中央「全区块：编号或名称」输入后按回车或点放大镜。搜索范围是当前行星，包括尚未解锁和没有基地的区块，不替换原版基地列表。输入纯数字按固定区块编号直接转正视角，例如 `175`；输入文字先显示候选，点击结果再定位。改名后仍可使用原编号或新名称。只调整镜头，不自动选中、解锁或发射。标注开关不限制搜索。开启标注后，密集区块可能只显示编号或让位，悬停可在搜索框下查看编号和完整名称。

## 发射台统筹规划

**集中支援。** 单人 S 星战役中，在接收区块的「统计」或进入该区块后打开暂停菜单，点「发射台统筹规划」。列表按源区块显示当前去向；先锁定要保留的线路，再确认「全星改向此区块」。原版每个源区块共用一个目标，包括未接管的台。当前区块检查现有发射台，离区后按记录的发射台判断，没有记录时才参考原版出口统计。**有台但尚未发货的基地也可能被改向。** 跳过无基地、目标自身、已锁定和已指向目标的区块。旧档没记录时，先进入源区块运行并正常保存退出。改向会覆盖原目标；要改回可用原版发射台手动重选，原渠道锁不随之转移。

**先补库，再支援。** 在发射区块建处理器，连接高级发射台，勾选「使用 Viola 的统筹规划发射」。在区块统计的产量下点「溢流门」，填 `90%` 或 `20000`。同区共用储备线，各物品分开判定。容量 21,300、储备 90% 时，19,169 先补库，19,170 即可发射，100% 满仓也能开启。只控制开关；保留原版提前进料、堵塞和整批发射，缓存补货可能导致库存短暂低于储备。门默认关，关闭恢复原开关。接管会停用并备份原程序，备份随蓝图分享，改写标记可能丢失备份。取消勾选并确认可按当前连接恢复程序。请与外卖分用不同的处理器。

**验证两端。** 接通货物、供电和石油，接收端选好物品、供水并疏通出料。多台同物品接收台共用进口计时，轮流等待不算堵塞。新目标没有接收记录时，源区允许未验证的台先试发；持续运力需要发射、完成飞行并补货。旧版记录可用，旧记录若低估超速运力，回源区跑几个完整周期再保存。

**首批续发。** 0.7.16 起，未验证的高级台正式保存时已装满 100 件、有进料连接、发电和足量现存石油，可在你进入接收区后按剩余进度和飞行时间送出这一批。储备不足、断水、出料堵塞仍需等待。只使用台内及相邻供液建筑可核实的油量，不假设油井无限供油。回源区时从对应台扣除已发货物、结清用油并清空该次进度，不再扣核心。源区「物流收支」单列首批状态，不把一次交付显示为持续速率。旧版保存未记首批详情，需先在新版中进入来源区正常保存。

**首批回执与补水。** 新版在原版接收台完成首批着陆后提示数量，接收区物流收支也能查来源。只有交接记录时显示「已交接收台」，不推断已经落地。首批不计作持续产能，故速率为 0 也可能收到这一批。正常冷却时允许补水；确实缺水或堵塞则暂停统筹供货，同物品接收台仍在、供货未改向时保留已经累计的未满一批进度。暂停期间不继续增长。

**物流收支。** 单人 S 星高级台在统计页及统筹页可查每分钟自产、余量、库存变化、输出、接收。原版产出保留。自产从原始统计扣除已记录进口；余量按同期核心收支与实发估算。库存变化是近期收支或离区预测，满仓不显示正增长。输出是发射端实发均值或离区供货速率，接收是着陆均值或离区估算。两者受批次、冷却和出料影响，不必相等。例：每分钟余量 1,645、可供接收 1,000，若分流能回核心，达到储备后约 645 留在本地。

**离区如何运行。** 只更新区块统计，不打开其他地图。按游戏时间推进受管物品库存，约半秒重算供需，跨过储备线及时切换，不重复叠加原版两分钟结算。不同来源共用接收能力，优先扣除非统筹流量。当前区块由原版接收台着陆；按实际计时进度核算源区支出，不另设运输仓。断水或出料持续堵塞会限流，恢复后自动续供。两端都离区时参考保存的接收状态及着陆记录；离区受袭、失守、未验证等情况停止相关支援。

**近似边界。** 不逐带模拟，不重复提取已装台缓存；按稳定速率估算，首次突发与在途时间可能不同。额外动用核心库存需识别到核心或相连仓库的卸载器路径；不确定的线路按共享产线处理。离区不把进口算成新增转发产能。仅剩电池、看不到相邻油路供油、拆改物流等可能需重新实发；间歇补给、复杂分流、超速变化或没有补库样本时可能低估。旧版混装台不提供逐项离区推算。

## 生产面板 · 0.7.5

找矿时，指向一台铅钻头按 F2。屏幕顶部、暂停提示下方会同步显示这个集群的生产表。镜头移远或缩放不影响副本的位置和字号，原框仍在地图上。F3 把远处的钻头加入选中组后，顶部读数随该组刷新；尚未加入该组的独立矿点不会自动算进去。空处按 F2 取消。副本不拦截鼠标、不参与避让或吸附；F9 隐藏选中组、F10 关闭生产框或打开范围效果时，副本随原框隐藏。

集群横向或纵向跨度达到 48 格时，统计框优先放在最外围建筑围成的矩形中心。分散的钻头之间有大片空地时，其他工厂的框也能就近摆放。

空手用鼠标左键拖动统计框。放置建筑、蓝图和指挥单位时，原有操作优先。设置 → Viola's Assistant：

- **只吸附其他框**（默认）：把煤炭框拖到合金框下面，靠近时可以同时贴合上下边、对齐左边或右边。边线最多向两端延伸 2 格。吸附距离默认 17.5 像素，可调 0～60，设为 0 关闭。继续往里拖就能重叠；远景下会缩短小框的吸附距离，留出重叠空间。
- **按格子对齐**：自动摆放和新拖动以地图格线为准，不挪动已有手摆框。灰白网格从框的矩形边界等距外扩，四角为圆弧，默认 8 格，可调 1～32 格。外缘渐隐，拖动时淡入，松手淡出。
- **统计框宽高取整到格子**（默认开）：先按内容和历史峰值测量，再向上取到刚好容纳内容的整格宽高。整张表居中，单栏表把横向余量分到列间，名称、数字和单位仍按各自的设置对齐。网格模式始终用整格尺寸，保证四条边都在格线上。

单机正常存档会记住已建成建筑的手动分组和拖动后的位置。手摆位置优先于跨区居中；F3 合入优先沿用 F2 目标的位置，新加入的已建成员也继承。部分拆除或调整预览不清除位置；关联实体全部消失后才释放。自动合并多个手摆框时优先最近一次摆放，分开后各自恢复；F4 拆单台时原组优先。F9 隐藏不占位、不吸附，再按一次回到原位。生产框引线在 6 格后逐渐淡出，10 格起隐藏；独立的建造预警不受影响。

设置 → Viola's Assistant → 界面外观与排版 下分别选择资源名称、预计与实际数字、独立 /s 列的左对齐、居中或右对齐。默认名称靠左、数字靠右、单位独立靠左；勾选「数字与 /s 作为整体对齐」则单位紧贴数字。图标、加减号、实际、运行率和百分数各有独立位置。电力使用原版橙色闪电图标，底栏第一组对齐首列，产电和用电同时存在时并排。

每个面板按列保留峰值宽度，数值回落不收缩；换地图、重建集群缓存、变更工厂分栏、字号、实际显示或单位合并时重新测量。名称识别地图内嵌 RGB/RGBA 标签，保留透明度，不影响相邻单元格。离屏回归见 `tests/PanelChecks.java`。

## 资源流场

按反斜杠键开关，默认电力、双层、实际。左侧 ± 折叠，× 关闭。点击“选择资源 / 搜索”按名称或内部 ID 查找物品、液体（含模组）。模式、颜色、平滑半径、暗化与填充等偏好独立保存。生产集群框沿用 F10 全局开关，开启或关闭流场都不会改变它。

- 青绿产出，橙红消耗，可点击两种颜色分别自定义。双层按较强方向填色、两套等高线分别绘制。单向模式仅画该方向；净值模式在两张平滑网格逐点相减后着色。汇总数字始终分别列出两方向。
- 实际沿用历史窗口；预计按当前供剂与满负荷，缺口为各台各方向 `max(预计−实际,0)`，并非物资库存或物流短缺诊断。预计和缺口可计入施工和个人规划。筛选单电网只统计已接入该图的实体建筑，不推测规划的电网归属。电力包括标准耗电炮塔、投影等，排除电池充放电；动态负载按可读取的功率值估算。物品与液体仅统计已适配的生产建筑，不计算输送途中流量。
- 每 400 ms 更新一次；建筑按占地均分，边缘归一化高斯平滑。半径 0 关闭平滑，大图按最长边 1024 个采样点封顶。图例为当前模式密度峰值的 4%、16%、36%、64%，不是区域总速率。鼠标附近按圆与建筑占地相交整台计数，列出原始产耗与耗量最高的三类建筑；最小查询半径 1 格。

## 集群与布局

采集设备按产出资源集合分组，工厂按建筑类型分组。使用建筑边缘的欧氏净距离并允许链式连接。单台也显示。贴合轮廓相连时合并，不相连时用最小生成树连接。有效悬浮预览、拖动、蓝图、本人建造队列、同阵营施工和成品参与预计值，拆除规划扣除原建筑。布局变化按绘制帧检测，不受平均窗口限制。

小型石墨压缩机与多重压缩机默认分开。指向小型按 F2、指向大型按 F3 后，它们在一个轮廓中横向分栏，各自显示输出、效率、分隔线、热量和输入。普通集群的自动面板优先放在正上方；碰撞时按世界坐标尝试上下左右及更远空位，带引线。镜头移动或缩放时随地图自然出入视野，不吸附屏幕边缘。密集区可用 F9 隐藏个别面板。电力合并在底部分隔线下，产电与耗电同一行分别显示，不抵消。同型号的不同配方依然按资源分行。采集类共用采集列。建议放下手持方块后操作，避免选中临时预览。

F3 固定目标组当前成员；新建筑可继续按 F3 添加。F2 单独选中不改变分组。单机保存时，分组和位置由独立数据块记录，不依赖「单机保存统计」。按队伍、建筑锚点和方块类型识别仍存在的成员。待建虚影、单独隐藏和 F2 选择不写入，多人不写入或同步。自动组有隐藏成员时整组隐藏。

## 读数约定

- `+` 输出，`-` 输入。物品、液体、电力每游戏秒；热量使用原版热量单位，不是每秒消耗量。工厂首行只显示一次该型号的效率。多重压缩机示例：每秒 +4 石墨，-6 煤，-6 水，耗电 108/s。
- 纯规划或施工时只显示预期。混合时预期包含未完工设备，实际与效率只看已完成设备。一台满负荷生产，旁边再规划一台，不会把效率降到 50%。工厂效率是同型号已建成成员各自工作比例的平均值；采集效率按同种资源已建成成员的平均实际总速率 ÷ 平均额定总速率计算。运行率限制为 0～100%，原始产量不截断。地形效能按原版地块倍率逐台相加（包含规划，不含超速和临时环境加成）；两台各 150% 即 300%，若仅一台建成且满负荷，运行率仍为 100%。
- 采集示例：`+ 铅 9.26 (29.64)/s`。括号为全供剂上限，不是增量。已接入或存有可选液体的单机按加速后计入预计，空管不算接入。已供剂才列可选输入，必要耗材始终列出。全供剂时只显示青蓝数字；含规划时基准值橙黄，全部建成时白色。相同数值不重复显示。
- 超速按最强覆盖而非叠乘，预计考虑规划投影和穹顶；已建按当前相位热度，规划不假定可选相位物品。实体采样不使用鼠标预览或拟建超速。
- 统计每游戏秒采样 5 次，暂停不计时。逐建筑循环缓冲保留最多 60 秒，窗口切换无需重新等待；新设备使用已有样本。生产速率以原版工作状态、生产进度和配方估算，不是物流出口逐件计数。普通泵接近满仓时可能偏高；随机分离按配方权重计算；未知燃料、尚未选配方的单位/载荷工厂不猜测具体资源。规划中的组装厂按基础配方，不模拟未来管网或尚未实体化的墙体遮挡。
- 默认用原版可跳过的自定义数据块保存单机各设备当前均值和样本时长，不保存完整曲线。读档后按该时长填入均值，再用新样本逐步替换；不是历史逐秒回放。关闭保存统计后下一次保存不再写入；多人不写入、不网络同步。历史数据不包括截图或键位。

## Windows 截图

F12 截取游戏窗口画面而不是地图全景或整个桌面。PNG 文件保存在 `D:\Pictures\Screenshots\mindustry`，目录不存在时创建。编码和图片复制在后台进行；游戏内置 Java 运行时没有 AWT，使用系统 Windows PowerShell 的 STA 线程向剪贴板写入图片。复制失败保留 PNG 并在游戏中提示。截图完成后再按下一次。

默认启用时解绑原生截图 F12。关闭本功能后恢复被替换的键位；卸载模组前建议先关闭功能。若已直接卸载，可在游戏控制中重新绑定原生截图。自定义截图不影响无冲突的其他原生键位。

## 兼容与开发

支持 Drill、BurstDrill、BeamDrill、WallCrafter、Pump、SolidPump、Fracker、培养机；GenericCrafter、AttributeCrafter、HeatCrafter、HeatProducer、Separator、发电机/反应堆、单位工厂、重构厂、组装厂、载荷构造和解构等。标准派生类按参数和类型适配，完全自定义的生产逻辑需提供对应 Provider。

`Flow.java` 定义数据接口。主线程调用 `Viola.register(Flow.Provider)`，后注册优先。`sample(Site,List<Line>)` 只读追加资源行，`Site.live == null` 表示未完工。自定义工厂应设 `site.factory=true`，提供 `work`（比例）、电力输入/输出、热量（正需求负产出）及实际值。`Line(resource,input,normal,accelerated,actual,supplied)` 数值用正数，input=true 表示输入。`Viola.snapshot()` 为借用视图，不要修改其成员。

`Projection` 合并规划，`Groups` 分组与分栏，`History` 采样及存档，`Rates` 和 `Factories` 分析建筑，`OverlayShape`、`PanelLayout`、`Overlay` 管理轮廓和布局，`Capture` 独立处理截图。

## 构建与回归

PowerShell 在项目目录运行 `./build.ps1`。需要 JDK 17+ 的 java、javac 和 jar，默认读取上级目录 `jre/vanilla.jar`，有 `jre/desktop.jar` 时也在其上运行测试。可使用 `./build.ps1 -Game 'D:\Mindustry\jre'`。无需联网。

`tests/FieldChecks.java`、`tests/Checks.java`、`FactoryChecks.java`、`HistoryChecks.java` 使用游戏内容加载器与模拟场景校验采集、配方、分组、投入产出、效率、存档编解码、键位与轮廓。可选的 `tests/Bench.java` 是计算微基准，不含世界扫描、视野绘制和显卡回读。无界面回归不替代游戏窗口、完整战役读档及剪贴板粘贴实测。
