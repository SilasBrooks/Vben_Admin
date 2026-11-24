## MODIFIED Requirements

### Requirement: 前端技能管理页面

前端 SHALL 在「AI 平台」目录下提供 AI 技能页面（`/system/skill`）：列表（名称/title/描述摘要/启停/内置标记/时间）+ 新增/编辑弹窗（name/title/description 用表单 schema，content 用多行文本编辑并显示字数）+ 启停开关 + 删除（二次确认，内置技能删除按钮禁用），操作按钮以 System:Skill:Add/Edit/Delete 权限码控制。页面 SHALL 另提供：工具栏「上传技能包」入口（System:Skill:Edit 权限，选择 .zip 文件上传，成功后列表刷新且新技能默认停用）；行操作「文件」弹窗（System:Skill:List 权限），展示该技能包内文件清单（路径/大小）并支持单文件下载与原包下载，无包技能该按钮禁用。

#### Scenario: 正文编辑字数提示
- **WHEN** 编辑技能正文输入超过 8000 字符
- **THEN** 表单校验拦截并提示上限，不提交

#### Scenario: 无权限按钮隐藏
- **WHEN** 无 System:Skill:Delete 权限的账号进入该页面
- **THEN** 不渲染删除按钮

#### Scenario: 上传技能包成功
- **WHEN** 管理员选择合法的技能包 zip 上传
- **THEN** 提示创建成功，列表出现新技能（默认停用、带包标记），无需手工填写表单

#### Scenario: 无包技能文件入口禁用
- **WHEN** 查看手工创建（无包）技能的行操作
- **THEN**「文件」按钮禁用，不可打开文件清单弹窗
