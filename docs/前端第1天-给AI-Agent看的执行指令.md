# 餐厅菜品销售与账目信息管理系统

## 前端第 1 天 AI Agent 执行指令

## 1. 你的角色与任务边界

你是本项目的前端实现 Agent。当前项目为两人小组课程设计，前端使用 Vue 3 + Vite + Element Plus，后端使用 Java Spring Boot，但**第 1 天不接真实后端**。

你的第 1 天目标是：在工作区的 `restaurant-management/frontend` 创建一个可运行、可打包的静态前端原型，供零基础前端同学在浏览器中点验。

**禁止事项：**

1. 不创建或修改后端 Java、数据库、MySQL 配置和支付实现。
2. 不接真实微信/支付宝；所有支付相关展示均使用“模拟支付”。
3. 不读取或修改 `餐厅菜品销售项目分析文档(AGENT别看，这是给人看的).docx`。
4. 不使用远程 CDN 作为生产依赖；不复制大段未知来源代码。
5. 不实现超出第 1 天范围的登录鉴权、Pinia、图表、订单结账、日结或支付 API。
6. 不删除、覆盖或重置工作区中已有的用户文件。

### 1.1 Git/Gitee 协作约束（开始编码前必须执行）

本项目采用以下协作约定：

```text
日常主仓库：Gitee
Gitee 远程名：origin
稳定分支：master
前端工作分支：frontend-dev
GitHub：仅由后端负责人阶段性备份，远程名通常为 github
前端允许修改：frontend/**
前端默认只读：backend/**、sql/**、docs/**
```

仓库已预先提交 `frontend/.gitkeep`，它只用于让 Git 保留前端目录。前端工程尚未初始化时，你可以删除且只能删除这个占位文件，然后把 Vue 工程创建在 `frontend/`。严禁在仓库根目录创建 `src/`、`package.json`、`node_modules/`、`vite.config.*` 或任何前端页面。

在任何写入前，必须先运行并向用户摘要报告：

```powershell
git rev-parse --show-toplevel
git status --short
git branch --show-current
git remote -v
```

按以下规则处理检查结果：

1. 若当前目录不是 Git 仓库，先判断用户是否正在使用应急 ZIP。可以继续完成 `frontend`，但不得假装能够提交或推送；最终明确说明“当前无 Git 历史，需要由仓库负责人导入”。
2. 若工作区已有未提交修改，不执行切换分支、合并、重置、清理或覆盖操作。先列出相关文件，区分用户已有修改与本任务修改，再继续不冲突的工作；有覆盖风险时停止并请求用户处理。
3. 若当前位于 `master`，且工作区干净、用户已明确要求执行前端第 1 天任务，则检查 `frontend-dev` 是否存在：不存在时创建，存在时切换。不得在 `master` 直接开发。
4. 若 `origin` 不存在或不指向约定的 Gitee 仓库，只报告问题并给出设置命令；不得猜测仓库网址。
5. 不读取、输出、复制或暂存 `backend/src/main/resources/application-local.yml`、`.env`、账号密码、个人收款码或支付密钥。

工作区干净且远程可用时，开始写代码前同步一次：

```powershell
git switch frontend-dev
git pull
git fetch origin
git merge origin/master
```

若出现网络错误，报告完整错误，可以继续进行不依赖远程的本地前端工作，但最终注明“尚未同步/推送”。若出现 `CONFLICT`，立即停止合并相关操作，列出冲突文件并请求用户或后端负责人决定；禁止使用 `git reset --hard`、`git checkout --theirs`、`git checkout --ours` 或“全部接受”来粗暴处理。

编码过程中必须遵守：

1. 只修改 `frontend/**`；允许删除初始化占位文件 `frontend/.gitkeep`，并在 `frontend/README.md` 写运行说明。
2. `backend/**`、`sql/**` 和仓库根配置默认只读。发现后端问题时记录并通知后端成员，不越权修复。
3. 不执行 `git add .`，不暂存无关文件。
4. 不执行 `git push --force`、`git reset --hard`、`git clean -fd`、删除分支或重写公共历史。
5. 不把 `node_modules`、`dist`、日志、截图缓存或编辑器目录加入 Git。

完成后先运行构建和检查：

```powershell
cd frontend
npm run build
cd ..
git status --short
git diff -- frontend
```

除非用户明确要求 Agent 代为提交和推送，否则只向用户给出下面的建议命令，不自行执行：

```powershell
git add frontend
git diff --cached --stat
git commit -m "feat: 初始化前端工程和收银原型"
git push
```

若用户明确授权 Agent 提交，提交前仍必须确认暂存区只包含 `frontend/**`；推送目标只能是 `origin/frontend-dev`，不得直接推送或合并到 `master`。最终报告必须包含当前分支、提交短哈希、推送是否成功和 `npm run build` 结果。

若使用通讯工具传递 ZIP，则只交付 `frontend`、运行截图和改动说明。不得把 ZIP 解压后覆盖整个已有仓库，也不得在无 `.git` 的目录声称已完成 Git 提交。

## 2. 必须先阅读的项目上下文

开始前读取并遵守：

1. `餐厅菜品销售账目信息管理系统分工与实施方案.md`
2. `docs/后端第1天上午-数据模型与状态设计.md`
3. `docs/前端第1天-给人看的零基础任务清单.md`

从这些文档中采用以下固定约定：

```text
前端目录：restaurant-management/frontend
前端技术：Vue 3 + Vite + Element Plus + JavaScript
后端预留地址：http://localhost:8080
后端 API 前缀：/api
餐桌状态：IDLE、DINING
订单状态：OPEN、PAID、VOIDED
金额显示：人民币、两位小数
第 1 天数据来源：本地 Mock 数据
```

## 3. 执行前的沟通与检查

在任何写入前，先向用户简要报告：

1. 你将创建/修改的目录和文件；
2. 你计划运行的命令；
3. 你不会修改的范围（后端、数据库、真实支付）；
4. 你需要的环境：Node.js `^20.19.0` 或 `>=22.12.0`、npm。

正常情况下仓库根目录 `restaurant-management` 和预留的 `frontend` 已经存在。若找不到仓库根目录，停止并请用户重新克隆正确仓库，不得在当前未知目录另建同名项目。

检查 `frontend` 时按下面规则处理：

1. 若其中只有 `.gitkeep`，使用补丁删除这个准确文件，再执行首次 Vue 初始化。
2. 若存在 `package.json`，说明前端工程已经初始化；读取现有结构并继续开发，不得再次运行脚手架覆盖它。
3. 若存在其他文件但没有 `package.json`，先列出文件并询问用户，不得直接清空目录。

若 Node/npm 不可用，停止在环境检查阶段，说明具体命令输出并请求用户先安装；不要尝试以下载脚本、系统级安装或替代包管理器绕过问题。

## 4. 初始化要求

新建项目时使用官方 Vue 脚手架：

```powershell
Remove-Item -LiteralPath "frontend\.gitkeep" -ErrorAction SilentlyContinue
npm create vue@latest frontend
```

脚手架选项必须为：

| 选项 | 值 |
|---|---|
| TypeScript | No |
| JSX | No |
| Vue Router | Yes |
| Pinia | No |
| Vitest | No |
| E2E Testing | No |
| ESLint | Yes |
| Prettier | Yes |

安装依赖：

```powershell
npm install
npm install element-plus @element-plus/icons-vue
```

在项目根目录添加/更新 `.gitignore`，确保至少忽略：

```gitignore
node_modules/
dist/
.env
.env.*
```

## 5. 第 1 天必须交付的页面和交互

页面使用中文，视觉风格为简洁的餐厅后台系统。所有数据放在 `src/mock/` 下；不要把大型模拟数组直接塞入 Vue 页面。

### 5.1 路由

至少提供以下路由：

| 路由 | 页面名称 | 目的 |
|---|---|---|
| `/login` | 登录页 | 模拟进入系统 |
| `/dashboard` | 系统首页 | 展示模拟经营概况 |
| `/cashier` | 收银点单 | 演示餐桌、菜品、购物车和金额变化 |
| `/dishes` | 菜品管理 | 演示基础数据维护页面 |
| `/` | 重定向 | 重定向到 `/login` |

不需要路由守卫；登录按钮仅将页面跳转至 `/dashboard`。

### 5.2 系统布局

登录后页面使用 Element Plus 容器布局：

- 左侧固定菜单：首页、收银点单、菜品管理。
- 顶部显示“餐厅菜品销售与账目信息管理系统”和“演示管理员”。
- 主内容区域显示路由页面。
- 当前菜单项需高亮。

### 5.3 Mock 数据

在 `src/mock/` 创建可复用的本地数据，至少包括：

- 3 个菜品分类：热菜、主食、饮品；
- 至少 6 道菜，字段含 `id`、`name`、`category`、`price`、`status`；
- 3 张餐桌，字段含 `id`、`tableNo`、`capacity`、`status`；
- 首页统计：今日订单数、今日营业额、就餐中餐桌数。

菜品示例：宫保鸡丁、鱼香肉丝、番茄炒蛋、扬州炒饭、米饭、可乐。

### 5.4 收银点单页（最重要）

必须包含：

1. 餐桌选择区域；`IDLE` 与 `DINING` 状态在视觉上有区别。
2. 菜品分类筛选按钮/标签；能筛选菜品。
3. 菜品卡片，展示名称、价格和“加入”按钮。
4. 右侧购物车/订单明细，展示菜名、单价、数量、单项小计。
5. 每个订单明细能加一、减一；数量减到 0 时移除。
6. 显示菜品数量总计和原价合计，金额必须用两位小数。
7. “模拟结账”按钮可以弹出确认提示，但不创建支付数据、不跳真实支付页。

金额计算只服务于 Mock 展示，使用 JavaScript 数字计算后统一 `toFixed(2)` 显示。后续接后端时，最终金额以后端返回为准。

### 5.5 菜品管理页

必须包含：

1. 关键词输入框，按菜名即时搜索。
2. 菜品表格：名称、分类、售价、状态、操作。
3. 新增菜品按钮与编辑按钮；可以弹出 Element Plus Dialog。
4. 弹窗保存只更新页面中的本地模拟数据，不发 HTTP 请求。

### 5.6 首页

必须包含：

- 3 张统计卡片：今日订单、今日营业额、就餐中餐桌。
- 一个“今日待办”区域，说明第 1 天使用模拟数据。
- 不使用 ECharts；不做报表和日结页面。

## 6. 推荐文件结构

可以按下面组织；允许小幅调整，但不得把所有代码写在一个 `App.vue` 中。

```text
frontend/
├── src/
│   ├── assets/
│   ├── components/
│   │   └── AppSidebar.vue
│   ├── layouts/
│   │   └── MainLayout.vue
│   ├── mock/
│   │   └── restaurantData.js
│   ├── router/
│   │   └── index.js
│   ├── views/
│   │   ├── LoginView.vue
│   │   ├── DashboardView.vue
│   │   ├── CashierView.vue
│   │   └── DishManagementView.vue
│   ├── App.vue
│   └── main.js
├── .gitignore
├── package.json
└── README.md
```

`README.md` 至少写明：如何安装依赖、如何启动、如何构建、目前使用 Mock 数据、后端接口尚未接入。

## 7. 代码质量与安全约束

1. 使用 Vue 3 `<script setup>` + JavaScript；不引入 TypeScript。
2. 不产生明显的控制台报错或警告。
3. 不把账号密码、支付密钥、真实个人收款码写入代码。
4. 使用语义清晰的中文文本和英文变量名；不使用无意义变量名如 `a`、`data1`。
5. 每个页面保持单一职责；公共布局与 Mock 数据必须复用。
6. UI 可简洁，但按钮、输入框、表格和弹窗必须可读、可点，不允许文字溢出或按钮遮挡。
7. 不需要安装 ECharts、Axios、Pinia、Tailwind、UI 模板库或任何与第 1 天任务无关的依赖。

## 8. 运行、验证与交付

完成后执行：

```powershell
npm run build
```

若构建失败，先修复失败原因；不要把“构建失败”留给零基础用户处理。

如具备本地浏览器检查能力，还应启动：

```powershell
npm run dev
```

并检查：

1. `/login` 可打开并进入 `/dashboard`。
2. 菜单跳转四个路由无白屏。
3. 收银页能筛选菜品、加减菜、删除菜品，金额变化正确。
4. 菜品管理页能搜索并在本地新增/编辑。
5. `npm run build` 成功。

最终向用户输出：

- 修改/新增的文件清单；
- 启动命令与本地访问地址；
- 已验证的功能；
- 未做事项：后端联调、真实登录、真实支付、日结和报表；
- 若有任何阻塞，给出完整错误和最小下一步。
