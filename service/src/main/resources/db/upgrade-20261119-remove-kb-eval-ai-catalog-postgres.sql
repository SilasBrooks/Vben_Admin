-- ============================================================
-- 存量库升级：移除检索评测 + 新建 AI 平台一级目录（2026-11-19）
-- 内容：删 kb_eval 三表与「检索评测」菜单/权限码/角色授权；
--       新建「AI 平台」目录并重挂 5 个 AI 菜单（模型配置/Embedding/知识库/AI 技能/精排）
-- 幂等：可重复执行（IF EXISTS / NOT EXISTS 保护）；
--       新库由 schema-postgres.sql + DatabaseSeeder 覆盖，无需本脚本
-- 注意：重挂按 menu_name 强制定位，若管理员手工挪过这 5 个菜单会被覆盖
-- ============================================================

-- 1. 删角色-菜单授权（评测 C 菜单 + Kb:Eval:* 按钮权限）
DELETE FROM sys_role_menu rm
WHERE rm.menu_id IN (
  SELECT m.id FROM sys_menu m
  WHERE m.menu_name = 'SystemKbEval'
     OR (m.menu_type = 'F' AND m.perm LIKE 'Kb:Eval:%'));

-- 2. 删 F 按钮权限码（Kb:Eval:*）
DELETE FROM sys_menu m
WHERE m.menu_type = 'F' AND m.perm LIKE 'Kb:Eval:%';

-- 3. 删评测 C 菜单
DELETE FROM sys_menu m
WHERE m.menu_name = 'SystemKbEval';

-- 4. 删 kb_eval 三表（FK 依赖序：run → case → set）
DROP TABLE IF EXISTS sys_kb_eval_run;
DROP TABLE IF EXISTS sys_kb_eval_case;
DROP TABLE IF EXISTS sys_kb_eval_set;

-- 5. 新建「AI 平台」一级目录（幂等）
INSERT INTO sys_menu (parent_id, menu_name, menu_type, title, icon, order_num,
                      path, redirect, authority, visible, keep_alive, affix_tab, status)
SELECT 0, 'AiPlatform', 'M', 'page.ai.title', 'ant-design:cluster-outlined', 9200,
       '/ai', '/system/llm', 'super,admin', 0, 0, 0, 0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_name = 'AiPlatform');

-- 6. 重挂 5 个 AI 菜单到 AI 平台目录，order 重排 1~5
--    （F 型按钮权限挂在各自 leaf 下，随 leaf 自动跟随，无需单独迁移）
UPDATE sys_menu m
SET parent_id = (SELECT c.id FROM sys_menu c WHERE c.menu_name = 'AiPlatform'),
    order_num = v.seq
FROM (VALUES ('SystemLlm', 1), ('SystemEmb', 2), ('SystemKb', 3),
             ('SystemSkill', 4), ('SystemRerank', 5)) AS v(name, seq)
WHERE m.menu_name = v.name;

-- 7. 授权 AI 平台目录给 super / admin
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, c.id
FROM sys_role r
CROSS JOIN sys_menu c
WHERE r.role_key IN ('super', 'admin')
  AND c.menu_name = 'AiPlatform'
  AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm
                  WHERE rm.role_id = r.id AND rm.menu_id = c.id);
