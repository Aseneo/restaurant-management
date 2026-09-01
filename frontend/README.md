# 餐厅管理系统前端（第 2 天：基础数据接口联调）

Vue 3 + Vite + Element Plus 编写的餐厅后台管理前端。菜品管理页和收银点单页已接入真实后端 API；首页统计仍使用模拟数据。

## 技术栈

- Vue 3（`<script setup>` + JavaScript，不使用 TypeScript）
- Vite（`/api` 请求代理到 `http://localhost:8080` 后端）
- Element Plus + Element Plus Icons
- Vue Router
- 浏览器原生 `fetch`（不使用 Axios）

## 如何运行

```powershell
# 1. 安装依赖（首次）
npm install

# 2. 启动后端（需要 MySQL，见 backend/ 文档）

# 3. 启动前端开发服务器
npm run dev
```

启动后按终端提示打开本地地址（默认 `http://localhost:5173`）。

> 注意：修改 `vite.config.js` 的代理配置后必须重启 `npm run dev`，只刷新浏览器不生效。

## 如何构建

```powershell
npm run lint     # 静态检查（会自动修复部分格式问题，执行后需检查 git diff）
npm run build    # 构建产物输出到 dist/（已被 .gitignore 忽略）
```

## 当前页面

| 路由 | 页面 | 数据来源 |
|---|---|---|
| `/login` | 登录页 | 演示账号预填，点击登录直接进入首页，无真实校验 |
| `/dashboard` | 系统首页 | 仍为模拟数据（`src/mock/restaurantData.js`） |
| `/cashier` | 收银点单 | **真实接口**：并行读取分类/菜品/餐桌；购物车加减删除、模拟结账弹窗 |
| `/dishes` | 菜品管理 | **真实接口**：搜索、新增（POST）、编辑（PUT），保存后重新查询 |

访问根路径 `/` 会重定向到 `/login`。

## 接口说明（接口合同见 docs/前端第2天文档第 4 节，前端不得擅自修改）

| 方法 | 地址 | 用途 |
|---|---|---|
| GET | `/api/v1/categories` | 分类按钮、表单分类下拉框 |
| GET | `/api/v1/dishes?keyword=&categoryId=&status=` | 菜品列表与搜索 |
| POST | `/api/v1/dishes` | 新增菜品 |
| PUT | `/api/v1/dishes/{id}` | 编辑菜品 |
| GET | `/api/v1/tables` | 收银页餐桌区域 |

- 菜品字段：`id、categoryId、categoryName、name、salePrice、status、description`（价格字段为 `salePrice`，不是第 1 天 Mock 的 `price`）
- 餐桌字段：`id、tableNo、capacity、status`
- 状态枚举：`ON_SALE/OFF_SALE`（菜品）、`IDLE/DINING`（餐桌）
- 停售菜品不能加入购物车；就餐中餐桌不能被选择
- 后端不可用时页面显示“无法连接后端，请确认后端已启动”，不回退 Mock 数据

## 尚未实现

- 首页统计的真实接口（仍用模拟数据）
- 分类管理页、餐桌管理页、订单 API、真实结账
- 登录鉴权、报表图表、日结、订单持久化

## 代码结构

```text
src/
├── api/             # 请求工具 http.js + 基础数据接口 basicData.js
├── assets/          # 全局样式
├── components/      # 侧边栏等公共组件
├── layouts/         # 主布局（左侧菜单 + 顶栏）
├── mock/            # 模拟数据（仅首页统计仍在使用）
├── router/          # 路由
└── views/           # 四个页面
```
