# Authorization V1 授权基础

正式语义由固定 Contracts 版本的 `api/catalogs/rbac-v1.json`、`duty-templates-v1.json` 及 `docs/coordination/authorization-v1-release.md` 管理。Backend 的 `tools/contracts.lock.json` 固定修订与输入摘要，`node tools/validate-authorization-v1.mjs` 校验资源投影。Permission、Role 和 Duty 的精确条目以该固定目录为准，不另维护数量。旧整数积分与已退役的服务时长报表任命保留历史证据，统一积分和学习任务增量职责按正式目录独立授予。

## 源码职责与内部边界

- `service/access` 持有当前权限读取、业务事务的锁后复核、授权事实查询以及界面能力快照；`service/duty` 按职责来源读取可执行任命，`service/catalog` 持有正式目录。
- `service/governance` 内，`UnifiedAuthorizationQueries` 持有选项、候选人、有效职责和委派查询，并在原 REQUIRES_NEW / REPEATABLE_READ 快照内绑定游标。候选读取不授权正式写入；`UnifiedAuthorizationService` 负责预览、提交与委派。锁定、最终复核和 `UnifiedCommandReceipts` 的回执写入不拆成独立事务。委派、预览、命令和游标的存储投影归 `mapper`，Admin 审计只接收所需委派事实，不依赖授权持久化行。
- 游标签名归 `service/cursor`，证据解析归 `service/evidence`。离线 ROOT 命令、专用数据访问及证据归 `service/root`，不注册应用 Bean；离线 Mapper 由工具会话显式装配，不进入应用 Mapper 扫描。启动检查仍由 `bootstrap` 管理，HTTP 表示由 `web` 管理。

## 单次请求中的授权读取

- WebMvcConfig 在入口核实身份。AdminRequestAccess 只在本次管理端请求中向上下文和同一身份的候选检查传递结果。不得跨请求、异步分发、登录域或操作者复用，不把候选结果当作业务许可。
- Service 按当前操作者、业务域、动作和目标做最终判断。列表先批量定位目标，用同一读事务的权限和范围逐条核对。用户本人回避、记录状态、组织归属等条件仍逐条计算。业务层不重复调用 Controller 的 Sa 候选检查。
- 写入在取得锁后重新核实身份和授权，提交前重新检查到期与撤销。请求入口的身份和列表投影都不能替代这些检查。新增接口同时核对拒绝、过期、只读和跨组织场景。

## 当前管理员的界面授权

界面配置查询独立于职责预览、提交与任命写用例。签名分页游标由授权模块自行生成进程内密钥，不依赖管理员登录实现；游标不提供授权。

`getMyAdminCapabilities` 在请求头 `X-Admin-Context: duties` 下由 `DutyCapabilityQueries` 在同一读事务计算当前能力、完整有效职责码和本人受委派历史标志，使用所有来源中最早的刷新边界。省略偏好保持旧响应。UI 可复用到截止时间，业务读写必须使用当前服务端授权，不能要求调用方先查职责。新业务的对象动作随业务结果批量提供，人员或组织选项按用途分页，避免逐行查询或客户端自行拼装授权。跨端规则见 Contracts API Guidelines。

在 R4 业务目录过渡期间，用 `node tools/pin-contracts.mjs <基础提交完整 SHA> --admin-context <授权契约完整 SHA>` 固定输入。仅叠加锁文件列出的三份授权文件。升级到已包含这些定义的统一版本后，去掉扩展参数重新固定并核对生成物。

## 四类事实与职责

- 能力定义：Permission、Role、Duty、namespace、允许范围及委派限制。Contracts 决定，正常版本迁移安装；不维护环境独立的业务发布状态。
- 人员授权：真实 ROOT Assignment、Duty Assignment、业务目标、Scope、有效期和撤销事实。各环境独立管理。
- 授权执行：RbacAuthorizationReader、CurrentAuthorization、各业务 owner 的授权策略及资源约束统一在 Backend 裁决。客户端能力投影只控制展示，不能代替服务端判定。
- 授权治理：Authority 版本、事务快照、并发与幂等保护、变更审计、ROOT 生命周期和原始证据。

Permission/Role 的 `assignmentPolicy` 表达 ROOT_ONLY 或 DUTY；Duty 的 `delegationPolicy` 表达有边界的委派。无 lifecycle/readiness/grantable 开发进度。运行依赖故障由相应业务返回正式失败，不通过手工权限发布解决。

## 当前裁决

ROOT 必须有当前有效、无限期的真实 AUTHORIZATION 任命及原始授予证据。所有者能力来自正式 Permission×namespace 集合，每项携带同一个 ROOT Assignment 见证；不存在通配符或旧角色推断。普通人员必须有合法 Duty、完整选择与原始授权证据；同一操作要求的权限不能任意拼接独立见证。委派权限受 ROOT 来源、目标、接收人、期限和 ceiling 限制。撤销、到期、账号限制和 ROOT 交接实时影响读取。

CurrentAuthorization 只使用 ASSIGNMENT 事实。ARTICLE 使用独立 ArticleAuthorization；content/review/comment 不借用 ARTICLE namespace。图片审核不再通过历史环境开关跳过；外部服务不可用时按业务契约拒绝。学习视频保持当前 MP4 基础检查，不要求 ffprobe，也不声称已做完整解码验证。各业务继续检查组织范围、当前成员/导师资格、内容安全、禁止自审和业务状态。独立 Person scope 的历史 read/revoke 保留，旧 scope 不再授予业务执行能力。Person、政治身份、成员和导师资格与账号管理资格分离。

账号目录的管理资格为 canUseAdmin、managementKinds(ROOT/DUTY/DELEGATION)、dutyCodes。NONE 代表无当前有效管理资格，不以是否曾有授权行判断。所有查询使用同一事务快照、时刻与版本；SQL 候选仅是预筛选，最终事实由 Reader 验证。

## 持久化与 V102

V102 保留真实用户、ROOT、Authority、Assignment、Scope、有效历史审计和授权版本。删除 user_profile.role、Authority.source、目录进度列、Assignment 的过渡来源/范围列及失效索引约束；ROOT 单例由实际 ROOT 条件约束保护。

迁移前先在每个明确目标运行只读 `db/validation/authorization_v1_preflight.sql`，分类真实任命和委派。已撤销/过期仅保留历史；目录阻塞的合法任命必须有可验证的原始审批和范围；未知依据不激活。V102 在破坏性 DDL 前阻断无法安全证明的活动授权。测试/无效/退役任命由运维按实际依据处置，禁止全表放开。不能把模拟开发/生产目录测试当作真实环境盘点。

迁移保存目录变更前证据；无历史引用的退役定义删除，有历史引用的定义不能执行或重新授予。已执行 Flyway SQL 不修改。MySQL DDL 可能部分提交，失败后保持停写，核对阶段并前向修复或完整恢复，不能盲目 repair。

## 初始化、恢复与历史证据

空库完成全部迁移后，允许在从未有 ROOT 历史时启动以建立第一个正常账号；此时无管理能力。使用正式 ROOT 工具 BOOTSTRAP 建立第一位所有者。已有 ROOT 历史而缺失合法当前 ROOT 时，启动失败并走受审阅的 RECOVERY，不重新初始化。

RbacRootOperations 支持 BOOTSTRAP、TRANSFER、RECOVERY，要求实例身份、现状版本、审批文件、有效计划和精确摘要。RbacHistoricalEvidence 只解析/验证必要历史审计，不接入普通授权执行；RootGrantEvidence 验证当前 ROOT 的不可变原始授予见证。旧在线来源切换、独立普通角色授予及双签过渡工具退役。

## 正常工程流程

一项业务变更同时完成固定 Contracts 的定义与边界、Backend 策略和消费者、必要增量迁移、自动验证与部署验收。先修改能力语义再更新投影，不能把当前实现复制为契约权威。新增权限必须包含准确 namespace、范围、Duty/ROOT 投影及正反实际授权测试；退役必须查消费者与历史引用。

CI 校验固定 Contracts 和目录一致性，执行正常 Maven verify，真实 MySQL 验证空库、V101 开发/生产目录差异收敛、原始审批保护及真实 ROOT/Duty 执行，要求专项报告存在且无 skip。环境相关其他专项必须按各自独占资源前提执行，未执行不能称为通过。

Operations 负责制品与迁移顺序、备份、停写、跨代回退保护、旧会话失效和发布验收。Admin Web 与 Mini 固定同一目标修订并消费正式权限；取消运营标识和旧 scalar role，不通过 Duty 推导公开认证。正常部署后无本地测试发布命令、独立权限发布或额外业务开关。
