# 餐厅管理系统前端（第 1 天静态原型）

Vue 3 + Vite + Element Plus 编写的餐厅后台管理前端。**当前全部使用本地模拟数据（Mock），后端接口尚未接入。**

## 技术栈

- Vue 3（`<script setup>` + JavaScript，不使用 TypeScript）
- Vite
- Element Plus + Element Plus Icons
- Vue Router

## 如何运行

```powershell
# 1. 安装依赖（首次）
npm install

# 2. 启动开发服务器
npm run dev
```

启动后按终端提示打开本地地址（默认 `http://localhost:5173`）。

## 如何构建

```powershell
npm run build
```

构建产物输出到 `dist/`（已被 .gitignore 忽略）。

## 当前页面

| 路由 | 页面 | 说明 |
|---|---|---|
| `/login` | 登录页 | 演示账号已预填，点击登录直接进入首页，无真实校验 |
| `/dashboard` | 系统首页 | 今日订单数、今日营业额、就餐中餐桌（模拟数据） |
| `/cashier` | 收银点单 | 选餐桌、按分类筛选菜品、加减菜、模拟结账弹窗 |
| `/dishes` | 菜品管理 | 按菜名搜索、新增/编辑菜品（仅更新本地模拟数据） |

访问根路径 `/` 会重定向到 `/login`。

## 数据说明

所有模拟数据位于 `src/mock/restaurantData.js`：

- 3 个菜品分类：热菜、主食、饮品
- 7 道菜（含 1 道停售菜用于演示状态）
- 3 张餐桌（含 1 张就餐中餐桌）
- 首页统计数字

## 尚未实现

- 后端接口联调（预留后端地址 `http://localhost:8080`，API 前缀 `/api`）
- 真实登录鉴权、真实支付（结账仅为模拟弹窗）
- 报表图表、日结、订单持久化

## 代码结构

```text
src/
├── assets/          # 全局样式
├── components/      # 侧边栏等公共组件
├── layouts/         # 主布局（左侧菜单 + 顶栏）
├── mock/            # 本地模拟数据
├── router/          # 路由
└── views/           # 四个页面
```
