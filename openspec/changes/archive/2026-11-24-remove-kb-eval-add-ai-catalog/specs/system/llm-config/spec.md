## MODIFIED Requirements

### Requirement: 前端模型配置页面

前端 SHALL 在「AI 平台」目录下提供模型配置页面：列表（名称/模型/接口地址/脱敏 Key/状态/激活状态/创建时间）+ 新增/编辑弹窗（Key 用密码输入框，编辑时提示"留空则不修改"）+ 连通测试 + 激活（二次确认）+ 删除（激活中禁用），操作按钮分别以 `System:Llm:Add/Edit/Delete/Activate` 权限码控制。

#### Scenario: 无权限按钮隐藏
- **WHEN** 无 System:Llm:Activate 权限的账号进入模型配置页
- **THEN** 不渲染激活按钮

#### Scenario: 激活需确认
- **WHEN** 用户点击激活某配置
- **THEN** 出现二次确认弹框，确认后列表中该配置标记激活、其余配置自动解除
