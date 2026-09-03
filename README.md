# 餐厅菜品销售与账目信息管理系统

面向单店餐厅的软件工程课程设计项目。系统采用前后端分离架构，实现真实登录与角色权限、顾客点餐、收银结账、菜品和桌台维护、订单与收入追溯、日结以及多维经营分析。微信和支付宝仅模拟记录支付方式，不接入真实资金渠道。

项目的分工、设计取舍和每日成果记录见[餐厅菜品销售账目信息管理系统分工与实施方案](餐厅菜品销售账目信息管理系统分工与实施方案.md)。

## 已实现功能

### 收银员与顾客点餐

- 按桌台、分类和菜名浏览菜单，展示菜品实拍图、近期销量和热销推荐。
- 选择空闲桌台、添加菜品并一次性提交订单；已提交订单可继续加菜。
- 待支付订单看板、数量增减、删除明细、作废订单和模拟结账。
- 支持无优惠、固定金额优惠，以及现金、微信模拟、支付宝模拟三种支付方式。
- 订单金额、优惠、实收、支付记录和收入账目均由后端计算并持久化。

### 管理员后台

- 菜品查询、新增、编辑、上下架和删除；历史订单保留菜名与价格快照。
- 桌台查询、新增、编辑、启停及占用状态控制。
- 订单历史、订单详情、支付记录和收入账目查询。
- 每日日结、日结历史、月度汇总、每日营收趋势、品类销售、全量菜品销售、支付方式构成和热销排行。
- 账号创建、编辑、启停、重置密码和管理员自我保护。

### 登录与权限

- Spring Security 服务端会话、Cookie、CSRF 防护和 BCrypt 密码哈希。
- `ADMIN` 可使用全部功能；`CASHIER` 仅可使用首页、点餐收银和订单查询。
- 前端菜单与路由守卫提供交互限制，后端再次强制鉴权。
- 停用账号、重置密码或本人修改密码后，相关会话失效。

## 技术架构

```text
浏览器（Vue 3 + Vite + Element Plus + ECharts）
                  │ /api、Cookie、CSRF
                  ▼
Spring Boot 4.1.1（Controller → Service → Repository）
                  │ JPA / Hibernate
                  ▼
                MySQL
```

- 后端：Java 25、Spring Boot 4.1.1、Spring MVC、Spring Data JPA、Spring Security、Maven Wrapper。
- 前端：Vue 3、Vite 8、Element Plus、ECharts、Vue Router、原生 `fetch`。
- 数据库：MySQL 8.x，字符集 `utf8mb4`。

## 环境要求

- Windows 10/11（当前开发环境）；Linux/macOS 可使用对应的 `mvnw` 和终端命令。
- JDK 25，且 `java -version`、`JAVA_HOME` 指向该版本。
- MySQL 8.x，并保证本机 `3306` 端口可用。
- Node.js `^22.18.0` 或 `>=24.12.0`，npm 随 Node.js 安装。
- Git；IDEA 和 VS Code 为可选开发工具。

## 首次部署

### 1. 获取源码

```powershell
git clone https://gitee.com/Aseneo/restaurant-management.git
cd restaurant-management
```

网络允许时也可从 GitHub 获取：

```powershell
git clone https://github.com/Aseneo/restaurant-management.git
cd restaurant-management
```

### 2. 初始化 MySQL

使用 MySQL 客户端打开 `sql/01-create-database.sql`。先将脚本中的 `change_me_before_running` 改成仅供本机使用的密码，再执行脚本。

复制配置模板：

```powershell
Copy-Item backend\src\main\resources\application-local.example.yml backend\src\main\resources\application-local.yml
```

编辑新生成的 `application-local.yml`，填写 MySQL 用户名和密码。该文件已被 `.gitignore` 忽略，禁止提交真实密码。

### 3. 启动后端

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

看到 Spring Boot 启动成功后，访问 `http://localhost:8080/api/health`。正常响应表示后端和数据库已经就绪。

### 4. 启动前端

另开一个 PowerShell 窗口，在项目根目录执行：

```powershell
cd frontend
npm ci
npm run dev
```

打开 `http://localhost:5173`。开发服务器会把 `/api` 请求代理到 `http://localhost:8080`。

首次启动且数据库中没有账号时，后端创建初始管理员：

```text
用户名：admin
密码：demo123456
```

首次登录后请立即修改密码。演示数据会自动初始化；初始化器是幂等的，重复启动不会反复插入同一批数据。

## 基本使用方法

1. 管理员登录后，先在“菜品管理”和“桌台管理”检查菜单、图片路径、价格、上下架状态及可用桌台。
2. 在“收银台 → 顾客点餐”选择空闲桌台和菜品，确认购物车后提交订单。提交后桌台进入就餐状态，订单进入待支付状态。
3. 顾客需要加菜时，在“收银结账”选择对应订单并继续加菜；顾客离店时选择优惠和模拟支付方式完成结账。
4. 结账成功后订单变为已支付，系统生成支付记录与收入账目，并释放桌台。
5. 在“订单记录”和“经营管理”核对订单、账目及统计。日结应在当日营业结束后执行；当天日结完成后不要再录入当日结账业务。
6. “账号管理”可创建收银员。收银员只看到被授权的业务页面，管理接口也会由后端拒绝越权访问。

## 构建、测试与生产部署

后端自动测试：

```powershell
cd backend
.\mvnw.cmd test
```

当前后端共 76 项自动化测试，覆盖订单、结账、日结、报表、桌台并发、认证与权限等核心规则。

前端无自动改写检查及生产构建：

```powershell
cd frontend
npx oxlint .
npx eslint . --no-cache
npm run build
```

后端生产包：

```powershell
cd backend
.\mvnw.cmd clean package
java -jar target\restaurant-backend-0.0.1-SNAPSHOT.jar
```

生产环境应通过外部配置或环境变量提供数据库凭据，不要把 `application-local.yml` 放进镜像或仓库。前端执行 `npm run build` 后，将 `frontend/dist/` 部署到 Nginx、Caddy 等静态服务器，并把同域 `/api/` 反向代理到后端 `127.0.0.1:8080`。不要用 Vite 开发服务器或 `npm run preview` 代替正式 Web 服务器。

一个最小 Nginx 路由示意如下，实际部署时需补充域名与 HTTPS：

```nginx
location / {
    try_files $uri $uri/ /index.html;
}

location /api/ {
    proxy_pass http://127.0.0.1:8080;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-Proto $scheme;
}
```

由于系统使用会话 Cookie 和 CSRF，正式环境应让前后端保持同源、启用 HTTPS，并配置安全 Cookie、访问日志、数据库备份和进程守护。

## 项目结构

```text
restaurant-management/
├── backend/                 # Spring Boot 后端、业务测试和配置模板
├── frontend/                # Vue 前端及本地菜品图片
├── docs/                    # 系统用例图、流程图和早期设计资料
├── sql/                     # 首次建库脚本
├── README.md                # 最终部署、启动与使用入口
└── 餐厅菜品销售账目信息管理系统分工与实施方案.md
```

## 主要接口分组

- `/api/v1/auth/**`：登录、当前用户、退出、CSRF 和本人改密。
- `/api/v1/users/**`：管理员账号管理。
- `/api/v1/categories`、`/dishes/**`、`/tables/**`：基础数据与桌台管理。
- `/api/v1/menu/highlights`：点餐页近期热销推荐。
- `/api/v1/orders/**`：提交订单、恢复订单、加菜、修改明细、作废、结账和历史查询。
- `/api/v1/account-entries`、`/settlements/**`：收入账目与日结。
- `/api/v1/reports/**`：每日、月度、品类、菜品和支付方式统计。

接口统一返回：

```json
{
  "code": 200,
  "message": "success",
  "data": {}
}
```

## 当前交付边界

本版本适合作为可运行、可演示、数据可追溯的软件工程课程作业，也可作为单店试点原型。它尚不等同于可直接承担真实营业资金责任的商用系统：不含真实聚合支付、退款、打印与后厨出单、库存成本、会员营销、多门店、数据库迁移工具、备份恢复、监控告警和完整端到端自动化测试。这些内容应在真实部署前补齐。

菜品图片存放在 `frontend/public/dishes/`，演示图片及许可证记录见 `frontend/public/dishes/SOURCES.md`。实际餐厅部署时可用同名实拍 WebP 覆盖，或在菜品管理中填写新的站内图片路径；请继续确保素材授权清晰。
