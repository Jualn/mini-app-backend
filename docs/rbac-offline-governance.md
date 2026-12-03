# ROOT 生命周期与历史证据

当前授权模型见 [授权基础](rbac-foundation.md)。本文件只定义离线 ROOT 工具的保护与证据职责；不存在 LEGACY 在线来源或普通人员的离线角色授予入口。

## 正式操作

RbacRootOperations 仅支持 BOOTSTRAP、TRANSFER、RECOVERY。BOOTSTRAP 仅允许从未有 ROOT 历史的数据库；TRANSFER/RECOVERY 保留原始历史，更新唯一 ROOT 与 Authority 版本，并使依赖旧 ROOT 的任命/委派按原规则失效。工具不会重设人员业务范围，也不会把历史测试任命自动恢复。

使用明确的数据库、实例 UUID、独立受控 DB 身份和相同发布 JAR。凭据仅通过 RBAC_ROOT_DB_USER/PASSWORD 提供，不进入计划、日志或版本库。Inspect 绑定环境身份、当前版本、原/新账号和审批证据；DryRun 校验精确计划；Execute 必须传入批准的文件 SHA-256。计划首次提交期限、幂等重放、事务锁和收据由工具统一保证。

Linux 使用 `tools/invoke-root-operations.sh`；Windows 使用 `tools/invoke-root-operations.ps1`。参数与操作见 [runbook](operations/runbook.md)。不用旧初始化、来源切换、双签或本地目录发布工具。

## 历史证据

原始审批、原始请求/结果、目录迁移前快照、撤销与到期记录均作为审计事实保留。历史解析器可以验证旧证据格式，但不能成为正式授权来源，也不能产生当前 Permission 候选。当前 ROOT 的原始授予见证由专门验证器核对；Duty/委派依赖完整原始批准和范围。

数据库与应用必须按 V102 维护窗口协调升级，失败保持停写。不能在新结构上启动旧 JAR，也不能仅靠恢复旧应用回滚结构变更。真实环境盘点与恢复点属于 Operations，测试库只证明迁移机制。
