# 餐厅菜品销售与账目信息管理系统前端

Vue 3 + Vite + Element Plus + ECharts 实现的最终课程交付版前端。所有业务页面均接入真实后端接口，不使用 Mock 回退。

完整环境配置、数据库初始化和部署方式见项目根目录的 `README.md`。

## 环境与启动

- Node.js：`^22.18.0` 或 `>=24.12.0`
- 后端：默认运行在 `http://localhost:8080`

```powershell
npm ci
npm run dev
```

打开 `http://localhost:5173`。Vite 会将 `/api` 代理到本机后端；修改 `vite.config.js` 后必须重启开发服务器。

## 页面与权限

| 路由 | 功能 | ADMIN | CASHIER |
|---|---|:---:|:---:|
| `/dashboard` | 角色相关首页统计 | 是 | 是 |
| `/cashier` | 顾客点餐、待支付看板、继续加菜与结账 | 是 | 是 |
| `/orders` | 订单历史与完整详情 | 是 | 是 |
| `/dishes` | 菜品新增、编辑、上下架和删除 | 是 | 否 |
| `/tables` | 桌台新增、编辑和启停 | 是 | 否 |
| `/business` | 账目、日结及经营报表 | 是 | 否 |
| `/users` | 账号创建、编辑、启停和重置密码 | 是 | 否 |

前端隐藏无权菜单并通过路由守卫拦截，但真正的权限边界由后端 Spring Security 强制执行。

## 请求与会话

- 使用浏览器原生 `fetch`，请求模块位于 `src/api/`。
- 所有请求携带会话 Cookie；写请求自动携带后端签发的 CSRF 请求头。
- CSRF Token 只保存在内存中，不写入 `localStorage`。
- 页面刷新后通过 `/api/v1/auth/me` 恢复会话；401 返回登录页，403 显示无权限提示。
- 订单、金额、排行与日结结果只展示后端返回值，前端不承担业务金额计算。

## 图片素材

菜品图片位于 `public/dishes/`，页面通过 `src/utils/dishImage.js` 映射。当前图片统一为 960×720 WebP，并提供加载失败占位状态。

- 素材作者、来源、许可证和处理方式见 `public/dishes/SOURCES.md`。
- 实际部署可用餐厅实拍图同名覆盖现有文件，或让菜品的 `imageUrl` 指向新的站内路径。
- 不建议在运行时直接引用第三方图片链接，以免遇到失效、防盗链、速度和授权问题。

## 检查与构建

```powershell
npx oxlint .
npx eslint . --no-cache
npm run build
```

生产构建输出到 `dist/`。应将该目录部署到 Nginx、Caddy 等静态服务器，并把同域 `/api/` 反向代理至后端；不要用 `npm run dev` 或 `npm run preview` 作为正式生产服务。

`npm run lint` 会自动修复部分内容，正式验收时优先使用上方两条无自动改写命令。

## 代码结构

```text
src/
├── api/             # HTTP、认证、基础数据、订单、报表等接口封装
├── assets/          # 全局样式
├── components/      # 公共组件和图表组件
├── layouts/         # 登录后的主布局
├── router/          # 路由与角色守卫
├── stores/          # 登录会话状态
├── utils/           # 金额格式和菜品图片映射
└── views/           # 首页、点餐收银及各管理页面
```
