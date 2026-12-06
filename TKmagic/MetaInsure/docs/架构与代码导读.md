# 前后端架构与代码导读

如果手边已打开 `ProductVersionService.java`，可以从 `publish()` 开始读。它回答“点下确认发布，哪些数据必须一起改变”。接着看 `CacheInvalidation.onCommit()` 和 `ActiveConfigService.active()`，就能连起从保存 v2 到界面显示 v2 的全过程。

## 一张图看清各层

```mermaid
flowchart LR
    UI["浏览器 · React 管理台"] -->|同源 HTTP| Proxy["Nginx 或 Vite 开发代理"]
    Proxy --> Filter["TraceIdFilter"]
    Filter --> API["ProductConfigController"]
    API -->|发布、回滚、历史| Write["ProductVersionService"]
    API -->|查询生效配置| Read["ActiveConfigService"]
    Write --> Mapper["ProductConfigMapper"]
    Mapper --> DB[("MySQL 产品版本")]
    Write -->|事务提交后| Evict["CacheInvalidation"]
    Evict --> Redis[("Redis L2 / 失效频道")]
    Redis -.广播产品编码.-> Sub["各节点 RedisSubscription"]
    Sub -->|清除本节点缓存| L1["Caffeine L1"]
    Read --> L1
    Read --> Redis
    Read --> Mapper
    Read -->|正常解析时更新，损坏时读取| Snapshot["本节点最后有效快照"]
```

MySQL 保存版本历史和发布状态，可以用它重建两级缓存。每个 Java 实例拥有自己的一级缓存（L1）和快照，所有实例共享 Redis 二级缓存（L2）。L1 命中时，一次请求只需进入当前 Java 进程。某个实例发布新配置以后，会通过 Redis 的失效频道通知其他实例丢弃旧的 L1。下文的“回填”指一次查询从数据库取到值后，将它写回缓存，供下次请求直接读取。

## 从点击「确认发布」到看到 v2

假设医疗险的 v1 正在生效，你准备把产品名称改为“百万医疗险升级版”。

1. **前端提交草稿。** `Dialogs.tsx` 把编辑中的 JSON 留在弹窗状态里。点击确认后，弹窗检查 JSON 能否解析，`data.ts` 将原始 JSON 作为 `POST /api/v1/products/configs/publish` 的请求体发送。编辑时还可以取消，只有提交成功才会产生新版本。
2. **后端判断能否发布。** `TraceIdFilter` 取得或生成本次 traceId。Spring MVC 用 Jackson 把请求体转为 `ProductMetaConfig`。`ConfigSanitizer.validate()` 再检查产品编码、界面字段和费率公式。语法或核心字段有误时，前端得到 HTTP 400、原因和 traceId。
3. **在一个事务里切换版本。** `ProductVersionService.publish()` 先让 Mapper 锁定该产品，再取历史最大版本号。已有 v1 时，将 v1 状态改为 ARCHIVED 并插入 PUBLISHED 的 v2。两次数据库写入一起提交，任何一步失败都会回滚。锁放在独立表里，使两个用户同时首发同一新产品时也有同一行可锁。
4. **提交成功后清缓存。** 业务服务发出 `ProductConfigChanged`。监听器绑定在事务提交后，此时读库才能看到 v2。它清 Redis、广播产品编码并清本机 L1。其他节点收到消息也清 L1。正在读取旧版本的请求持有旧的回填令牌，Redis 会拒绝它覆盖新的缓存状态。
5. **前端重新读取结果。** `App.tsx` 收到成功响应后重新查询 `active` 和 `versions`。`Panels.tsx` 用返回的配置与版本数组渲染页面。发布后的首个读请求通常从 DB 取得 v2，接下来同一节点可以从 L1 取得 v2。

回滚走相同的事务和缓存失效流程。选择 v1 时，服务先验证历史 JSON，再归档当前版本、重新激活原来的 v1。此时版本表仍有 v1 和 v2，下一次发布分配 v3。前端版本页直接使用服务端返回的状态显示当前版本。

## 读配置时为什么既有缓存又有快照

以 `GET /api/v1/products/PROD_MED_STD_001/active` 为例，入口是 `ActiveConfigService.active()`。先查 Caffeine，未命中才查 Redis，再未命中才用 Mapper 查 MySQL。拿到 JSON 后先解析、检查产品编码和版本，再由 `ConfigSanitizer.prepare()` 补齐可选字段。成功后更新本地快照和 L1。返回体的 `data.source` 可以验证实际经过了哪条路径。

| 实际情况 | 代码如何处理 | 界面或调用方看到什么 |
| --- | --- | --- |
| 正常发布后读到合法 JSON | 保存最近一次有效配置，后续读可以走缓存 | `DB`、`L2_REDIS` 或 `L1_CAFFEINE` |
| 只缺可选的 terminals 或 defaultRate | 用统一默认值补齐，保存补齐后的有效配置 | 首次补齐时为 `FALLBACK_DEFAULT` |
| Redis 或数据库的 JSON 损坏，节点此前读过该产品 | 保留快照跨越 L1 失效，记录带 traceId 的降级告警 | HTTP 200，`FALLBACK_SNAPSHOT`，可从 version 知道所用快照版本 |
| JSON 损坏，当前节点从未读到合法配置 | 统一包装配置不可用错误 | HTTP 503，业务码 50301 和 traceId |
| 数据库确认没有生效记录 | 向 Redis 写入 60 秒的空占位，挡住短时间反复查询 | HTTP 404。首次发布后会清掉占位 |

快照可能来自上一个生效版本，所以必须同时返回来源和版本。它保存在进程内，重启后需要重新积累。返回快照时避免把它当作正常数据重新写进 L1，以便修复原始配置后下一次查询就有机会恢复。

## 按文件找代码

### 浏览器和代理

| 文件 | 负责的问题及实现思路 |
| --- | --- |
| [index.html](../frontend/index.html) | 提供挂载节点和页面标题，浏览器从这里加载前端入口。 |
| [src/main.tsx](../frontend/src/main.tsx) | 把 React 应用挂到页面，并载入全局样式。 |
| [src/App.tsx](../frontend/src/App.tsx) | 管理当前产品、页面、加载状态和弹窗。切换产品时取消旧请求，发布或回滚成功后重读服务端数据。 |
| [src/data.ts](../frontend/src/data.ts) | 集中定义配置和版本类型、调用四个 HTTP 接口、提取错误与 traceId。产品目录从两个样例和浏览器保存的产品编码组合而成。 |
| [src/Dialogs.tsx](../frontend/src/Dialogs.tsx) | 管理按编码打开产品、编辑并发布 JSON、二次确认回滚这三种交互，提交中阻止重复操作。 |
| [src/Panels.tsx](../frontend/src/Panels.tsx) | 把同一份配置拆成界面字段、校验规则、下游映射、扩展点和费率等视图，还负责版本表和 JSON 原文展示。 |
| [src/styles.css](../frontend/src/styles.css) | 定义导航、表格、状态提示和弹窗的视觉样式，通过媒体查询切换窄屏布局。 |
| [vite.config.ts](../frontend/vite.config.ts) | 本地开发时把 API 和 Swagger 请求转发到 Java 服务，并允许前端直接导入共享 JSON 样例。 |
| [nginx.conf](../frontend/nginx.conf) | 容器启动后提供构建好的静态文件，并把同源 API 和文档请求转给后端。 |
| [tsconfig.json](../frontend/tsconfig.json) | 为 TypeScript 类型检查配置 JSX、模块解析及 JSON 导入。 |
| [package.json](../frontend/package.json) | 声明前端依赖、开发和生产构建命令。同目录的 package-lock.json 固定实际安装版本。 |
| [Dockerfile](../frontend/Dockerfile) | 用 Node 构建静态产物，然后复制进 Nginx 镜像。 |

前端在尚未发布时会标明“样本预览”，仍可打开 JSON 体验首次发布。通过“按编码打开产品”能访问四个接口管理的其他产品。可用返回的 traceId 从界面上的失败请求找到后端日志。

### 前后端共用的配置契约与响应

浏览器传递的是 JSON。Java 端把同一结构映射到下面的类型，两个模块由根 [pom.xml](../pom.xml) 统一管理依赖版本和 JDK 版本。[公共模块 POM](../insure-common/pom.xml) 将契约和响应打成可复用的普通 JAR。[配置中心 POM](../product-config-center/pom.xml) 引入公共模块、Web、数据库和缓存依赖，并生成可启动的 Spring Boot JAR。

| 文件 | 负责的问题及实现思路 |
| --- | --- |
| [ProductMetaConfig.java](../insure-common/src/main/java/com/insure/platform/common/ProductMetaConfig.java) | 描述整个配置文档及嵌套类型。withVersion 复制一份写入服务端版本号的配置。未知 JSON 字段可兼容读取。 |
| [ApiResponse.java](../insure-common/src/main/java/com/insure/platform/common/ApiResponse.java) | 统一成功和失败响应的 code、message、traceId、data，前端可以用一套逻辑解析四个接口。 |
| [ErrorCode.java](../insure-common/src/main/java/com/insure/platform/common/ErrorCode.java) | 定义业务码和 HTTP 状态的对应关系，使发布校验失败、产品不存在、快照不可用可以区分。 |
| [BizException.java](../insure-common/src/main/java/com/insure/platform/common/BizException.java) | 在业务层携带已知错误及其说明，交给 HTTP 层统一生成响应。 |
| [TraceIdFilter.java](../insure-common/src/main/java/com/insure/platform/common/TraceIdFilter.java) | 在一次请求开始时把 traceId 放入日志上下文及响应头，请求结束后恢复现场，避免线程复用时串号。 |

### Java 服务入口与 API

以下文件位于 `product-config-center` 模块，点击文件名可以直接打开源码。

| 文件 | 负责的问题及实现思路 |
| --- | --- |
| [ProductConfigApplication.java](../product-config-center/src/main/java/com/insure/platform/config/ProductConfigApplication.java) | 启动 Spring Boot 并扫描业务模块和公共模块，使过滤器、服务等共同生效。 |
| [api/ProductConfigController.java](../product-config-center/src/main/java/com/insure/platform/config/api/ProductConfigController.java) | 把发布、读取、历史和回滚 URL 委托给对应服务，再包装成功结果。 |
| [api/ApiExceptionHandler.java](../product-config-center/src/main/java/com/insure/platform/config/api/ApiExceptionHandler.java) | 集中处理无法解析的 JSON、参数错误、业务异常及数据库故障，向客户端返回统一格式。 |
| [api/VersionInfo.java](../product-config-center/src/main/java/com/insure/platform/config/api/VersionInfo.java) | 描述历史或写入结果中的单个版本，仅传编码、名称、版本、状态和时间等元数据。 |
| [api/ActiveConfig.java](../product-config-center/src/main/java/com/insure/platform/config/api/ActiveConfig.java) | 将当前产品编码、版本、读取来源与解析后的 config 一起返回给运行时调用方。 |
| [api/ConfigSource.java](../product-config-center/src/main/java/com/insure/platform/config/api/ConfigSource.java) | 约束来源字段的五个合法值，让缓存命中和降级路径可直接观测。 |

### 事务、持久化与缓存

| 文件 | 负责的问题及实现思路 |
| --- | --- |
| [service/ProductVersionService.java](../product-config-center/src/main/java/com/insure/platform/config/service/ProductVersionService.java) | 决定何时校验、加锁、分配版本、切换发布状态和通知缓存，是读写事务的主要阅读入口。 |
| [service/ConfigSanitizer.java](../product-config-center/src/main/java/com/insure/platform/config/service/ConfigSanitizer.java) | 将必须拦截的核心字段错误和允许在读取时补齐的字段写在同一处，供发布、回滚与查询复用。 |
| [persistence/ProductConfigRow.java](../product-config-center/src/main/java/com/insure/platform/config/persistence/ProductConfigRow.java) | 把数据库中的一行映射为对象。保留 configJson 原文使系统能识别和测试历史数据损坏。 |
| [persistence/ProductConfigMapper.java](../product-config-center/src/main/java/com/insure/platform/config/persistence/ProductConfigMapper.java) | 封装按产品加锁、求最大版本、查生效行、归档、激活和列历史的 SQL。 |
| [service/ActiveConfigService.java](../product-config-center/src/main/java/com/insure/platform/config/service/ActiveConfigService.java) | 组织 L1、Redis、数据库的读取次序。用分组锁协调同节点缓存回填和失效，维护每种产品的最后有效快照。 |
| [cache/RedisConfigCache.java](../product-config-center/src/main/java/com/insure/platform/config/cache/RedisConfigCache.java) | 管理 Redis 键、随机 TTL 和空占位。Lua 脚本把回填令牌校验与写入放在同一次 Redis 操作中。 |
| [cache/ProductConfigChanged.java](../product-config-center/src/main/java/com/insure/platform/config/cache/ProductConfigChanged.java) | 用只含产品编码的事件告诉监听器哪一项数据已变化，让版本服务无需了解缓存细节。 |
| [cache/CacheInvalidation.java](../product-config-center/src/main/java/com/insure/platform/config/cache/CacheInvalidation.java) | 事务提交后删除 Redis 缓存并广播，同时清理本机 L1。Redis 临时不可用时登记重试。 |
| [cache/RedisSubscription.java](../product-config-center/src/main/java/com/insure/platform/config/cache/RedisSubscription.java) | 注册消息监听容器。每台实例接收同一频道的产品编码并清掉自己的 L1。 |

### 配置、样例与验收

| 文件 | 负责的问题及实现思路 |
| --- | --- |
| [application.yml](../product-config-center/src/main/resources/application.yml) | 配置通用数据源、Redis 超时、日志 traceId、MyBatis 映射和健康检查。 |
| [application-docker.yml](../product-config-center/src/main/resources/application-docker.yml) | 在 docker profile 中使用 Compose 服务名定位 MySQL 和 Redis。 |
| [Dockerfile](../Dockerfile) · [docker-compose.yml](../docker-compose.yml) | 后端镜像分阶段编译和运行。Compose 连接四个服务，依据健康检查启动依赖，并持久化 MySQL 数据。 |
| [init.sql](../docker/mysql/init.sql) | 创建历史版本表、按产品写入的锁表和相关索引。 |
| [医疗险样例](../scripts/samples/prod_med_std_001.json) · [意外险样例](../scripts/samples/prod_acc_spc_002.json) | 两份 JSON 由前端预览和接口验收共享，可对照字段、费率和扩展点的实际结构。 |
| [service/ProductConfigServiceTest.java](../product-config-center/src/test/java/com/insure/platform/config/service/ProductConfigServiceTest.java) | 用模拟的数据库和 Redis 在真实业务逻辑上测试版本切换、缓存命中、快照回退和字段默认值。 |
| [api/ProductConfigHttpTest.java](../product-config-center/src/test/java/com/insure/platform/config/api/ProductConfigHttpTest.java) | 让错误 JSON 经过 MVC 和过滤器，检查 HTTP 400、统一响应和自动生成的 traceId。 |
| [verify_phase1.sh](../scripts/verify_phase1.sh) | 访问实际服务，连续发布、读、回滚，再向 Redis 写入损坏值，同时检查 HTTP 响应和降级日志。 |

若要边读边运行，可按 [README 的启动与验收步骤](../README.md) 打开管理台，然后在 `ProductVersionService.publish()`、`CacheInvalidation.onCommit()`、`ActiveConfigService.active()` 放三个断点，观察一次发布触发的调用顺序。
