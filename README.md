# 餐厅菜品销售与账目信息管理系统

两人小组的软件工程课程设计项目：后端使用 Java、Spring Boot、Spring Data JPA 和 MySQL，前端使用 Vue 3、Vite 与 Element Plus。系统面向单店餐厅，目标是完成菜品维护、开台点菜、模拟结账、账目日结和经营报表的内部业务闭环。

共享的分工、进度和后续目标统一记录在[餐厅菜品销售账目信息管理系统分工与实施方案](餐厅菜品销售账目信息管理系统分工与实施方案.md)。

## 当前进度

截至 2026-09-01，第一天工程初始化和第二天基础数据联调已经完成，`master` 包含最新前后端成果。

已经实现：

- Spring Boot 后端能够连接 MySQL，并提供统一 JSON 响应和全局异常处理。
- 菜品分类、菜品、餐桌实体及 Repository、Service、Controller 分层结构。
- 3 个分类、7 道菜品、3 张餐桌的幂等演示数据。
- 菜品分类查询、菜品查询/筛选/新增/编辑和餐桌查询接口。
- Vue 登录页、首页、菜品管理页和收银点单页。
- 菜品管理页和收银页读取真实后端数据，不再使用菜品/餐桌 Mock 兜底。
- 加载状态、接口失败提示、保存重复提交保护、停售菜品和就餐中餐桌限制。
- 前后端联合验收、后端测试、前端静态检查和生产构建均已通过。

仍未实现：

- 登录页目前是演示登录，首页统计仍使用 Mock 数据。
- 收银购物车尚未保存为真实订单，刷新页面后不会恢复。
- 模拟结账目前只有前端确认弹窗，尚未生成支付记录和收入账目。
- 真实开台/结账状态流转、订单查询、日结和经营报表。
- 真实微信/支付宝支付不属于本期范围，只记录模拟支付方式。

## 已联通接口

后端默认地址：`http://localhost:8080`。

| 方法 | 地址 | 用途 |
|---|---|---|
| `GET` | `/api/health` | 后端健康检查 |
| `GET` | `/api/v1/categories` | 查询启用的菜品分类 |
| `GET` | `/api/v1/dishes?keyword=&categoryId=&status=` | 查询和筛选菜品 |
| `POST` | `/api/v1/dishes` | 新增菜品 |
| `PUT` | `/api/v1/dishes/{id}` | 编辑菜品 |
| `GET` | `/api/v1/tables` | 查询餐桌和状态 |

成功响应统一为：

```json
{
  "code": 200,
  "message": "success",
  "data": {}
}
```

菜品状态为 `ON_SALE` / `OFF_SALE`，餐桌状态为 `IDLE` / `DINING`，金额字段统一使用 `salePrice`。

## 本地运行

### 1. 环境要求

- Java 25
- MySQL
- Node.js 24.15 或更高版本（也可使用满足前端 `package.json` 要求的 Node 22）
- Git

### 2. 初始化数据库

首次运行时执行：

```text
sql/01-create-database.sql
```

执行前先按脚本注释设置本机数据库账号密码。密码不得提交到 Git。

### 3. 配置并启动后端

复制配置模板：

```text
backend/src/main/resources/application-local.example.yml
```

将副本命名为 `application-local.yml`，填写本机 MySQL 用户名和密码。该文件已经被忽略，禁止提交。

可以在 IDEA 运行 `RestaurantBackendApplication`，也可以使用终端：

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

启动后访问：

```text
http://localhost:8080/api/health
```

### 4. 启动前端

保持后端运行，另开终端：

```powershell
cd frontend
npm ci
npm run dev
```

按终端提示打开前端，默认地址为：

```text
http://localhost:5173
```

前端通过 Vite 将 `/api` 请求代理到本机 `http://localhost:8080`，因此前后端联调时需要在同一台电脑运行，或另外配置可访问的后端地址。

## 检查和构建

后端：

```powershell
cd backend
.\mvnw.cmd test
```

前端：

```powershell
cd frontend
npm run lint
npm run build
```

`npm run lint` 会自动修复部分格式问题，执行后需要检查 `git diff`。

## 项目结构

```text
restaurant-management/
├── backend/                 # Spring Boot 后端
├── frontend/                # Vue 前端
├── docs/                    # 已有设计资料和系统图
├── sql/                     # 数据库初始化脚本
├── README.md                # 运行入口和当前状态
└── 餐厅菜品销售账目信息管理系统分工与实施方案.md
```

## 分支与协作

- `master`：已验收、可运行的共享版本；第二天前后端成果已经合并。
- `backend-day2`：第二天后端成果分支，最新代码已进入 `master`。
- `frontend-dev`：前端开发分支，第二天成果已进入 `master`。
- Gitee 作为日常主仓库，GitHub 保持同步备份。
- 后端成员默认只修改 `backend/**`，前端成员默认只修改 `frontend/**`。
- 除本 README 和共享实施方案外，从第三天起双方详细日程、编程规范和 Agent 指令只保存在各自电脑，不再提交到共享仓库。
- 跨端问题以纯文本交给用户转发，不允许 Agent 越界修改另一端代码。
- 禁止提交 `node_modules`、`dist`、`target`、`.idea`、`.env`、数据库密码和 `application-local.yml`。
- 遇到冲突时停止并检查差异，不使用强制推送或 `git reset --hard`。

## 下一阶段

第三天优先完成真实业务闭环：

```text
选择空闲餐桌
→ 创建 OPEN 订单并占用餐桌
→ 添加、修改、删除订单明细
→ 后端计算订单金额
→ 选择模拟支付方式结账
→ 订单改为 PAID，生成支付记录和收入账目
→ 餐桌恢复 IDLE
```

第三天结束前应能在前端完成一次真实开台、点菜、改数量和模拟结账，并在刷新页面后从 MySQL 恢复订单和餐桌状态。
