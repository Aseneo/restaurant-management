# 后端第 1 天下午：从零创建 Spring Boot 与数据库清单

这份清单面向“只学过一点 Java”的同学。下午的唯一目标是：**让后端项目能启动、能连接 MySQL，并在浏览器中返回一条测试 JSON。**

今天不要做订单、结账、日结、登录或前端联调。那些功能都建立在“项目能启动、数据库能连接”之上。

## 0. 今天下午最后应看到什么

完成后，你应能在浏览器访问：

```text
http://localhost:8080/api/health
```

并看到：

```json
{
  "code": 200,
  "message": "后端服务运行正常",
  "data": "restaurant-management"
}
```

同时 MySQL 中应存在一个名为 `restaurant_management` 的数据库。

## 1. 下午任务总览

按顺序做，不要跳步。每做完一个小项先验证成功再继续。


| 顺序 | 任务                            | 预计时间 | 做完后如何判断成功                         |
| ---- | ------------------------------- | -------: | ------------------------------------------ |
| 1    | 检查开发环境                    |  20 分钟 | `java -version`、`mvn -v` 均有输出         |
| 2    | 创建 Git 项目目录               |  10 分钟 | 出现`restaurant-management/backend` 目录   |
| 3    | 使用 Spring Initializr 创建项目 |  20 分钟 | IDE 能打开 Maven 项目且无红色报错          |
| 4    | 创建 MySQL 数据库和演示账号     |  20 分钟 | 能在数据库工具里看到数据库和表/数据        |
| 5    | 配置`application.yml`           |  20 分钟 | Spring Boot 启动日志不再提示数据库连接失败 |
| 6    | 编写健康检查接口                |  20 分钟 | 浏览器能访问`/api/health`                  |
| 7    | 提交第一个 Git 版本             |  10 分钟 | Git 记录中有“初始化后端工程”提交         |

## 2. 第一步：检查本机环境

### 2.1 需要安装的软件


| 软件                                | 建议                                      | 用途                 |
| ----------------------------------- | ----------------------------------------- | -------------------- |
| JDK                                 | JDK 25                                    | 编译、运行 Java 后端 |
| IntelliJ IDEA Community             | 推荐                                      | 编写和运行 Java      |
| MySQL Server                        | 8.x                                       | 保存餐厅业务数据     |
| MySQL Workbench、Navicat 或 DBeaver | 任意一个                                  | 图形化查看数据库     |
| Git                                 | 推荐                                      | 两人协作和回退版本   |
| Maven                               | 若 IDEA / 项目自带 Maven Wrapper 可不单装 | 下载依赖、运行项目   |

推荐使用 JDK 17。Spring Boot 3.x 至少需要 Java 17，Maven 需要 3.6.3 及以上；不要混用 Java 8 和 Spring Boot 3。官方兼容说明见 [Spring Boot System Requirements](https://docs.spring.io/spring-boot/3.4/system-requirements.html)。

### 2.2 用 PowerShell 检查

打开 PowerShell，依次输入：

```powershell
java -version
mvn -v
git --version
```

正常情况下会看到版本号。常见问题：

- `java` 不是命令：JDK 没装好或没有配置 `JAVA_HOME` / `Path`。
- `mvn` 不是命令：先不用慌，Spring Initializr 会生成 `mvnw.cmd`，后面可用它运行项目。
- Java 版本低于 17：请先安装 JDK 17，之后重新打开 IDEA 和 PowerShell。

> 不要安装 JRE 代替 JDK。写程序需要的是 JDK。

## 3. 第二步：建立项目目录和 Git 仓库

在你们当前作业文件夹下创建如下结构。目录名尽量使用英文、不要带空格：

```text
软件工程设计实践大作业/
├── restaurant-management/
│   ├── backend/       # 后端 Spring Boot 工程
│   ├── frontend/      # 前端工程，前端同学后续创建
│   ├── docs/          # 后续放需求、ER 图、接口与测试文档
│   └── sql/           # 后续放建表、初始化数据脚本
└── docs/              # 当前已写好的项目规划文档
```

建议由后端同学执行：

```powershell
cd "C:\Users\26445\Documents\软件工程设计实践大作业"
mkdir restaurant-management
cd restaurant-management
git init
mkdir backend, frontend, docs, sql
```

如果 `git init` 提示没有 Git，不影响你先写代码；但在第一次联调前应补上 Git。

## 4. 第三步：创建 Spring Boot 后端工程

### 4.1 最简单的方法：Spring Initializr 网站

打开 [Spring Initializr](https://start.spring.io/)，按下面选项填写：


| 页面项目    | 填写内容                                            |
| ----------- | --------------------------------------------------- |
| Project     | Maven                                               |
| Language    | Java                                                |
| Spring Boot | 选当前稳定的 3.x 版本，不选`SNAPSHOT` 或 `M` / `RC` |
| Group       | `com.example`                                       |
| Artifact    | `restaurant-backend`                                |
| Name        | `restaurant-backend`                                |
| Packaging   | Jar                                                 |
| Java        | 25                                                  |

在 **Dependencies** 中只添加这四项：

1. **Spring Web**：提供 HTTP 接口。
2. **Spring Data JPA**：后面用它访问数据库。
3. **MySQL Driver**：连接 MySQL。
4. **Validation**：后面校验参数。

今天先不要添加 Spring Security、Redis、WebSocket、Lombok、Swagger、消息队列等依赖。它们会让初学阶段的报错更难理解。

点击 **Generate** 下载 ZIP，解压后将其中内容放入：

```text
restaurant-management/backend/
```

### 4.2 用 IntelliJ IDEA 打开

1. 打开 IDEA，选择 **Open**。
2. 选择 `restaurant-management/backend` 中的 `pom.xml`。
3. 看到提示时选择 **Open as Project** 或 **Load Maven Changes**。
4. 等待右下角 Maven 下载依赖完成。
5. 找到类似 `RestaurantBackendApplication.java` 的启动类，点击类左侧绿色三角形运行。

启动成功的标志通常是日志出现类似：

```text
Started RestaurantBackendApplication in ... seconds
```

如果端口 8080 被占用，后面会在 `application.yml` 改成 8081；不要靠同时启动多个项目来碰运气。

## 5. 第四步：创建 MySQL 数据库

### 5.1 在数据库工具中执行 SQL

连接 MySQL 后，执行：

```sql
CREATE DATABASE restaurant_management
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

-- 执行前把 change_me_before_running 换成你自己设置的本机开发密码
CREATE USER 'restaurant_app'@'localhost' IDENTIFIED BY 'change_me_before_running';
GRANT ALL PRIVILEGES ON restaurant_management.* TO 'restaurant_app'@'localhost';
FLUSH PRIVILEGES;
```

这会创建：

- 数据库：`restaurant_management`
- 开发账号：`restaurant_app`
- 开发密码：由你在执行 SQL 前自行设置，不要发到群里或提交到 Git

这是**本机开发用账号**。每个人可以使用不同密码；只需保证自己电脑上的 MySQL 密码与 `application-local.yml` 一致。不要把密码发到群里或上传到仓库。

若 MySQL 不允许创建用户，先只执行第一条 `CREATE DATABASE`，在配置文件中临时使用你自己的 MySQL 账号；把问题记下来再一起解决。

### 5.2 先准备一个 SQL 文件

在 `restaurant-management/sql/` 下创建 `01-create-database.sql`，把上面的 SQL 保存进去。以后换电脑时，只要执行这个文件即可。

## 6. 第五步：配置 Spring Boot 连接数据库

在后端工程中找到：

```text
src/main/resources/application.properties
```

把它改名为 `application.yml`。这个文件可以提交到 Git，只放公共配置：

```yaml
server:
  port: 8080

spring:
  application:
    name: restaurant-backend
  config:
    import: optional:classpath:application-local.yml
  jpa:
    hibernate:
      ddl-auto: update
    show-sql: true
    properties:
      hibernate:
        format_sql: true
```

然后在同一目录创建 `application-local.yml`，填写你自己电脑上的数据库信息：

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/restaurant_management?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai
    username: restaurant_app
    password: 这里填写你刚才自行设置的密码
    driver-class-name: com.mysql.cj.jdbc.Driver
```

仓库中已经提供 `application-local.example.yml`。组员第一次运行时，可以把它复制为 `application-local.yml`，再填写自己的 MySQL 账号和密码。

配置含义：


| 配置                    | 人话解释                                    |
| ----------------------- | ------------------------------------------- |
| `server.port`           | 后端访问端口，浏览器用`localhost:8080` 访问 |
| `spring.config.import`  | 启动时尝试读取不提交的本机数据库配置文件    |
| `datasource.url`        | 数据库地址和数据库名                        |
| `username` / `password` | Java 连接数据库所用账号                     |
| `ddl-auto: update`      | 实体类改变后，JPA 在开发阶段尝试更新表结构  |
| `show-sql: true`        | 控制台显示执行的 SQL，便于学习和排错        |

### 6.1 必做安全处理

在 `restaurant-management/.gitignore` 中加入：

```gitignore
# 本机数据库密码配置，不提交
backend/src/main/resources/application-local.yml

# IDE 与编译产物
.idea/
**/target/
```

执行下面命令确认本机配置确实被忽略：

```powershell
git check-ignore -v backend/src/main/resources/application-local.yml
```

看到 `.gitignore` 规则和文件路径即为成功。不要使用 `git add -f` 强制添加该文件。

## 7. 第六步：写第一个健康检查接口

### 7.1 为什么先写它

健康检查接口不依赖业务表。它成功说明：项目能启动、Spring Web 生效、浏览器能访问后端。它失败时，问题范围很小，容易排查。

### 7.2 创建包和文件

在 `src/main/java/com/example/restaurantbackend/` 下新建包：

```text
controller
```

然后新建 `HealthController.java`。**注意：包名必须和启动类所在包一致或是它的子包。**

若你的启动类包名是：

```java
package com.example.restaurant_backend;
```

则文件内容直接复制为：

```java
package com.example.restaurant_backend.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class HealthController {

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "code", 200,
                "message", "后端服务运行正常",
                "data", "restaurant-management"
        );
    }
}
```

代码只需要理解四点：


| 代码                      | 意思                                        |
| ------------------------- | ------------------------------------------- |
| `@RestController`         | 这是一个接收浏览器请求、返回 JSON 的类      |
| `@RequestMapping("/api")` | 这个类下接口都以`/api` 开头                 |
| `@GetMapping("/health")`  | 浏览器 GET 请求`/api/health` 时调用下面方法 |
| `Map.of(...)`             | 直接构造 JSON 形式的数据                    |

### 7.3 运行和验证

重新运行启动类，再在浏览器打开：

```text
http://localhost:8080/api/health
```

看到第 0 节的 JSON，说明今天最小后端服务已成功。

## 8. 第七步：创建第一个实体类（只做菜品分类）

健康检查成功后，如果还有时间，只创建一个最简单实体：`DishCategory`。不要今天把 9 张表一次性全部写完。

创建 `entity/DishCategory.java`：

```java
package com.example.restaurant_backend.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "dish_category")
public class DishCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private Integer sortNo;
    private Boolean enabled;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Integer getSortNo() {
        return sortNo;
    }

    public void setSortNo(Integer sortNo) {
        this.sortNo = sortNo;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }
}
```

重新启动后，在数据库中刷新表列表。如果出现 `dish_category` 表，说明 JPA、MySQL 和实体映射三者都已经打通。

> 这里使用 `jakarta.persistence.*`，是 Spring Boot 3 的写法；不要照着旧教程写 `javax.persistence.*`，两者不能混用。

## 9. 可能遇到的错误与处理方式


| 现象                                  | 常见原因                                       | 先做什么                                                 |
| ------------------------------------- | ---------------------------------------------- | -------------------------------------------------------- |
| `java` 不是命令                       | JDK 未安装或环境变量未配置                     | 安装 JDK 17，重启终端和 IDEA                             |
| Maven 下载很久或失败                  | 网络/镜像问题                                  | 截图报错，不要删除`pom.xml`；确认 Maven 下载是否仍在进行 |
| `Access denied for user`              | 数据库账号、密码或授权错误                     | 在数据库工具中用同一账号尝试连接                         |
| `Unknown database`                    | 数据库没创建或名称写错                         | 执行`CREATE DATABASE restaurant_management`              |
| `Communications link failure`         | MySQL 服务未启动、端口不是 3306                | 打开 Windows 服务检查 MySQL；确认端口                    |
| 浏览器 404                            | Controller 包路径不在启动类的子包，或 URL 写错 | 检查`package` 和 `/api/health`                           |
| 启动时报端口占用                      | 8080 被其他程序占用                            | 结束占用程序，或改`server.port: 8081`                    |
| `Table 'dish_category' doesn't exist` | 没重启项目、实体没被扫描                       | 检查实体包是否在启动类的子包，重启后刷新数据库           |

遇到错误时，请按这个顺序发给我：**完整报错截图或文本 + 你刚做的步骤 + 相关文件内容**。不要只说“跑不起来”。

## 10. 今天结束前的提交清单

- [X]  JDK 17、IDEA、MySQL 可以正常打开。
- [X]  `restaurant-management` Git 项目目录已建立。
- [ ]  Spring Boot 项目已在 `backend/` 下启动成功。
- [ ]  `restaurant_management` 数据库已创建。
- [ ]  `application.yml` 能连接 MySQL。
- [ ]  浏览器可访问 `GET /api/health`。
- [ ]  若有时间，`dish_category` 表已由实体自动创建。
- [ ]  `git status` 检查无密码文件后，完成首次提交：`初始化后端工程与健康检查接口`。

## 11. 今天绝对不要做的事

1. 不要复制网上一大套用户、权限、订单、支付代码。
2. 不要一次创建全部 9 个实体类和所有 Controller。
3. 不要把真实支付密钥、数据库密码提交到 Git 仓库。
4. 不要为了少写 Getter/Setter 就急着引入 Lombok；先把基础 Java 类写明白。
5. 不要跳过“浏览器访问健康检查接口”这一步。

## 12. 完成后的下一步

当你完成本清单的第 10 节后，下一项不是直接写订单，而是：

1. 创建 `DishCategoryRepository`。
2. 创建菜品分类的新增、查询接口。
3. 用 Postman 或 Apifox 测试接口。
4. 让前端同学调用“菜品分类列表”接口，完成第一次真实联调。

这会是第 2 天最适合初学者的第一个完整小模块。
