# 餐厅菜品销售与账目信息管理系统

这是两人小组的软件工程课程设计项目：一人负责 Java Spring Boot 后端，一人借助 AI Agent 完成 Vue 前端。

## 前端同学从这里开始

请严格按顺序阅读：

1. [前端第 1 天：给人看的零基础任务清单](docs/前端第1天-给人看的零基础任务清单.md)
2. [前端第 1 天：给 AI Agent 的执行指令](docs/前端第1天-给AI-Agent看的执行指令.md)
3. [两人分工与实施方案](餐厅菜品销售账目信息管理系统分工与实施方案.md)

第一份文档包含从 Gitee 克隆、创建 `frontend-dev` 分支、让 Agent 开发、自己验收、提交和推送的傻瓜式步骤。不要跳过第 0 节。

## 当前目录

```text
restaurant-management/
├── backend/    Java Spring Boot 后端；前端成员不要修改
├── frontend/   已用 .gitkeep 预留；第 1 天由 Agent 在此创建 Vue 工程
├── docs/       任务清单、设计说明和系统图
├── sql/        数据库初始化脚本；前端成员不要修改
└── README.md   当前入口说明
```

## 当前进度

- 后端工程能够启动并连接 MySQL。
- 浏览器访问 `http://localhost:8080/api/health` 可返回健康检查 JSON。
- 已创建菜品分类实体。
- 前端第 1 天目标是先使用 Mock 数据完成静态页面，不等待后端业务接口。

## 协作规则

- Gitee 是日常主仓库，GitHub 只作可选备份，ZIP 只作应急传递。
- 稳定分支是 `master`，前端工作分支是 `frontend-dev`。
- 前端只提交 `frontend/**`；不要修改或提交本机数据库密码。
- Agent 初始化 Vue 前只能删除 `frontend/.gitkeep`；不得在仓库根目录或 `backend` 中生成前端文件。
- 禁止提交 `node_modules`、`dist`、`target`、`.idea`、`.env` 和 `application-local.yml`。
- 遇到 Git 冲突时停止操作并发送完整报错，不执行强制推送或硬重置。
