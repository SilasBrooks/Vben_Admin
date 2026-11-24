## MODIFIED Requirements

### Requirement: 前端嵌入配置页面

前端 SHALL 在「AI 平台」目录下提供嵌入模型配置页面（`/system/embedding`）：列表（名称/模型/接口地址/脱敏 Key/维度/启停/激活状态）+ 新增/编辑弹窗（Key 密码框，编辑时提示"留空则不修改"）+ 连通测试 + 激活（二次确认）+ 删除（激活中禁用），操作按钮以 System:Emb:Add/Edit/Delete/Activate 权限码控制。

#### Scenario: 无权限按钮隐藏
- **WHEN** 无 System:Emb:Activate 权限的账号进入该页面
- **THEN** 不渲染激活按钮
