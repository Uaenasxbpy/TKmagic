# 保险产品工厂配置中心 · Phase 1

在管理台中选择医疗险或意外险样例，编辑 JSON 并发布，即可查看生效配置、读取来源和历史版本。前端使用 React 19、TypeScript 和 Vite，后端使用 JDK 21、Spring Boot 3.4、MyBatis-Plus、MySQL 8、Caffeine 和 Redis 7。

第一次读代码建议先看[前后端架构与逐文件导读](docs/架构与代码导读.md)。文档从界面上的「确认发布」开始，经过 HTTP、数据库事务和缓存失效，再跟踪下一次查询如何把生效版本显示在浏览器里。

## 用 Docker 启动

从包含 `docker-compose.yml` 的项目根目录执行以下命令。首次启动会构建前后端、运行 Java 单元测试并初始化数据库。

```sh
docker compose up -d --build --wait
docker compose ps
```

| 入口 | 默认地址 |
| --- | --- |
| 产品配置管理台 | http://localhost:3000 |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| 服务健康检查 | http://localhost:8080/actuator/health |

MySQL 版本数据保存在 Compose 命名卷。MySQL、Redis 仅在容器网络开放。可在项目根目录的 `.env` 中通过 `WEB_PORT`、`API_PORT` 修改宿主机端口，通过 `INSURE_DB_PASSWORD`、`INSURE_DB_ROOT_PASSWORD` 为首次初始化指定密码。内置口令供本地演示。Nginx 会将前端的同源 API 请求转发给 Spring Boot。

## 第一次发布

1. 在管理台打开标品百万医疗险，使用样例发布首个版本。特品综合意外险使用同一份配置契约，另外携带两个预留扩展点。
2. 修改产品名称或费率后再次发布。服务端分配 v2，原来的 v1 自动归档。
3. 在版本历史中选择 v1 并确认回滚。生效版本恢复为 v1，v2 留在历史中，下一次发布分配 v3。

首发也可以直接使用仓库中的 JSON 文件。

```sh
curl -H "Content-Type: application/json" --data-binary @scripts/samples/prod_med_std_001.json http://localhost:8080/api/v1/products/configs/publish
curl -i http://localhost:8080/api/v1/products/PROD_MED_STD_001/active
```

## 接口与数据来源

以下路径均相对于 `/api/v1/products`。四个接口都返回 `{code, message, traceId, data}`，成功业务码为 `0`。可以用请求头 `X-Trace-Id` 指定日志关联标识，响应头也会携带该值。

| 方法与路径 | 行为 |
| --- | --- |
| `POST /configs/publish` | 请求体为产品配置本身。校验 JSON 和核心字段，忽略客户端版本号，返回新版本元数据。 |
| `GET /{productCode}/active` | 返回 `data.productCode`、`version`、`source` 和解析后的 `config`。 |
| `GET /{productCode}/versions` | 返回按版本倒序排列的元数据和状态，空产品返回空列表。 |
| `POST /{productCode}/rollback/{targetVersion}` | 校验历史内容后重新激活指定版本，返回该版本元数据。 |

| 生效接口返回的 source | 含义 |
| --- | --- |
| `DB` | 从 MySQL 加载成功，填入缓存。 |
| `L2_REDIS` | 从 Redis 加载成功，并填入本机缓存。 |
| `L1_CAFFEINE` | 直接命中本机缓存。 |
| `FALLBACK_DEFAULT` | 本次解析时为缺失的 terminals 补全 APP、H5、MINI，或为 defaultRate 补全 0。 |
| `FALLBACK_SNAPSHOT` | 本次数据损坏或数据库读取失败，使用当前节点保存的最后有效配置。 |

缺少 productCode、uiFields 或 rateConfig.formula 等核心数据会被发布接口以 HTTP 400 拒绝。查询未发布的产品返回 404。配置损坏且当前节点从未取得有效配置时返回带 traceId 的 HTTP 503。默认值是配置读取契约的一部分，费率表达式和扩展点留待后续阶段执行。

## 工程结构与一致性

| 位置 | 职责 |
| --- | --- |
| `insure-common` | `ProductMetaConfig` 定义字段、校验器、费率、下游映射及扩展点。`TraceIdFilter`、`ApiResponse` 和 `BizException` 统一跟踪标识和响应。 |
| `product-config-center` | `ProductVersionService` 控制发布与回滚事务，`ProductConfigMapper` 读写版本记录。`ActiveConfigService` 负责分层读取和内存快照。`ConfigSanitizer` 执行核心校验并补全默认值。 |
| `frontend` | React 配置管理台，通过同一套 REST 接口完成发布、读取与回滚，导入仓库内的产品样例。 |
| `docker/mysql/init.sql` | 主表保存产品版本及 LONGTEXT 配置，独立产品锁表保证同一产品首次并发发布也能顺序分配版本。 |
| `scripts` | 两个可直接发布的 JSON 样本和含缓存故障注入的端到端测试。 |

读路径为 Caffeine（最多 1000 项，写入后 10 分钟过期）、Redis（30 分钟加 0 至 5 分钟随机抖动）、MySQL。Redis 空值占位保留 60 秒。发布和回滚都在事务提交后由 `CacheInvalidation` 清理 Redis、广播 `product:config:evict` 并清理本地缓存。Redis 回填带临时令牌，避免修改前开始的读操作重新写回旧 Redis 值。

Redis Pub/Sub 异步通知其他节点。断连节点可能错过消息，本地缓存的 TTL 限制其陈旧时长。快照保存在进程内，重启后需重新读取一次有效配置。Redis 失效操作失败时，提交节点会在内存中登记重试。

## 运行验收

```sh
mvn clean test
docker compose up -d --build --wait
bash scripts/verify_phase1.sh
docker compose logs --tail=100 product-config-center
```

接口脚本需要 Bash、curl 和 Python 3（仅使用标准库），Windows 可使用 Git Bash。它顺序断言两种产品首发、同一产品第二次读取命中 L1、缺少费率配置被拒绝、发布 v2 后立即可读、回滚至 v1、Redis 损坏后返回快照且日志带有同一 traceId。每组输出 PASS，任一断言失败会返回非零退出码。

如默认产品已有历史，脚本会使用带本次后缀的产品编码，保留已有版本。故障注入只改动本次测试的缓存键，退出时删除损坏值并广播失效。通过 `BASE_URL` 可改用其他后端地址。连接本地 Redis 做相同测试时，同时指定 `REDIS_CLI`、`REDIS_PORT` 和应用控制台日志文件 `APP_LOG`。

### 本次验收记录（2026-12-02）

| 验证环境 | 实测结果 |
| --- | --- |
| JDK 21、本机 Maven | 12 项测试全部通过，失败和跳过均为 0。 |
| Docker Compose | MySQL、Redis、后端和前端均通过健康检查。管理台和 Swagger 可访问。 |
| 完整接口脚本 | 6 组全部 PASS。重复运行使用独立编码，同样通过。Redis 损坏时响应携带 v1 快照，告警中能找到同一个 traceId。 |
| Chrome 访问 Docker 管理台 | 在独立测试产品上验证了缺少费率公式被拒绝、发布 v1/v2、回滚 v1、查看恢复后的 JSON 和再次刷新命中 L1。 |
| 双实例、同一 Redis 和 MySQL | 第一实例发布 v2、回滚 v1 后，已预热 L1 的第二实例均在下次读取取得对应版本。两实例针对同一新产品并发发布 12 次，历史版本连续为 1 至 12，只有 v12 生效。 |

## 本地开发

后端需要 JDK 21、Maven 3.9、MySQL 8 和 Redis 7。先在开发库执行 `docker/mysql/init.sql`，向应用账户授予该库的读写权限。使用 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_PASSWORD` 和 `SPRING_DATA_REDIS_HOST`、`SPRING_DATA_REDIS_PORT` 指定连接。

```sh
mvn clean package
java -jar product-config-center/target/product-config-center-1.0.0-SNAPSHOT.jar
```

前端使用 Node.js 24。另开终端执行以下命令，访问 http://localhost:5173 。如后端地址不同，设置 `API_PROXY_TARGET` 后再启动 Vite。

```sh
cd frontend
npm ci
npm run dev
# 构建生产静态文件到 dist/
npm run build
```

## 常用 Docker 命令

```sh
docker compose ps
docker compose logs -f product-config-center
docker compose exec redis redis-cli TTL product:config:active:PROD_MED_STD_001
docker compose restart product-config-center
docker compose down
```

`docker compose down` 会停止并移除本项目容器，MySQL 数据卷保留，下一次启动可继续使用原有产品版本。
