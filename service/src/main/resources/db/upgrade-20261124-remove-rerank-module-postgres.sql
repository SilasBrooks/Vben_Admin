-- ============================================================
-- 存量库升级：移除精排（Rerank）模块（2026-11-24）
-- 内容：删「精排配置」菜单与 System:Rerank:* 权限码/角色授权；
--       DROP sys_rerank_config 表；
--       AI 平台目录下剩余 4 菜单（模型配置/Embedding/知识库/AI 技能）order 重排 1~4
-- 幂等：可重复执行（IF EXISTS / NOT EXISTS 保护）；
--       新库由 schema-postgres.sql + DatabaseSeeder 覆盖，无需本脚本
-- 历史：sys_rerank_config 与精排菜单由 upgrade-20261012-rerank-citation-postgres.sql
--       创建、upgrade-20261119-remove-kb-eval-ai-catalog-postgres.sql 重挂至 AI 平台，
--       本脚本整体撤销
-- ============================================================

-- 1. 删角色-菜单授权（精排 C 菜单 + System:Rerank:* 按钮权限）
DELETE FROM sys_role_menu rm
WHERE rm.menu_id IN (
  SELECT m.id FROM sys_menu m
  WHERE m.menu_name = 'SystemRerank'
     OR (m.menu_type = 'F' AND m.perm LIKE 'System:Rerank:%'));

-- 2. 删 F 按钮权限码（System:Rerank:*）
DELETE FROM sys_menu m
WHERE m.menu_type = 'F' AND m.perm LIKE 'System:Rerank:%';

-- 3. 删精排 C 菜单
DELETE FROM sys_menu m
WHERE m.menu_name = 'SystemRerank';

-- 4. 删精排配置表
DROP TABLE IF EXISTS sys_rerank_config;

-- 5. AI 平台剩余 4 菜单 order 重排 1~4（对齐 DatabaseSeeder）
UPDATE sys_menu m
SET order_num = v.seq
FROM (VALUES ('SystemLlm', 1), ('SystemEmb', 2), ('SystemKb', 3),
             ('SystemSkill', 4)) AS v(name, seq)
WHERE m.menu_name = v.name;
