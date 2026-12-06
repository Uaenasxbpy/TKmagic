# MetaInsure · 从产品发布到支付出单

在管理台发布产品 JSON，填写动态表单完成试算，再提交投保单并选择模拟银行或京东支付。页面可跟踪核保、支付回调与保单签发。前端使用 React 19、TypeScript 和 Vite，后端使用 JDK 21、Spring Boot 3.4、MySQL 8 和 Redis 7。核保、保单和支付网关都在独立的本地仿真服务中运行。

## 四个模块怎样串成一笔订单

```mermaid
flowchart LR
    UI["React 管理台 / Nginx"] -->|同源 API| B["OmniBridge 四端表单 / 投保"]
    UI --> P["PayShield 支付 / 回调审计"]
    B --> F["FlexKernel 校验 / 算费 / 优惠"]
    F --> C["ConfigVault 当前产品版本"]
    B -->|核保、承保| M["独立 Mock · 8081"]
    P -->|银行 RSA2 / 京东 HMAC| M
    M -->|异步签名回调| P
    P -->|支付提交后通知| B
    P <--> R["Redis · 业务锁和延时查单"]
    C <--> R
    C --> DB[("MySQL · 配置 / 订单 / 流水 / 审计")]
    P --> DB
    B --> DB
```

| 演进 | 解决的问题 | 读码入口 |
| --- | --- | --- |
| 1 · ConfigVault | 发布、归档和回滚产品配置，多节点缓存失效与损坏快照回退 | [一期导读](docs/架构与代码导读.md) |
| 2 · FlexKernel | 同一产品版本驱动规则校验、动态费率和特品优惠 | [二期导读](docs/阶段2架构与代码导读.md) |
| 3A · OmniBridge | 四端字段和 DTO 归一，按订单创建时的配置快照调用核保和承保 | [三期导读](docs/阶段3架构与代码导读.md) |
| 3B · PayShield | 两种支付协议、四重幂等、丢失回调查单和全链路回归 | [自动化回归说明](ci-regression-tests/README.md) |

四个业务模块在同一 8080 进程内装配。Mock 单独提供 HTTP 服务和演示交易账本，CI 与人工操作都通过与实际部署相同的 HTTP 边界交互。

## 用 Docker 启动

从 `MetaInsure` 项目根目录执行以下命令。首次启动会构建前后端、运行 Java 单元测试、创建费率因子表并装入九条示例费率。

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
| Mock 服务健康检查 | http://localhost:8081/actuator/health |

MySQL 版本数据保存在 Compose 命名卷。MySQL、Redis 仅在容器网络开放。可在项目根目录的 `.env` 中通过 `WEB_PORT`、`API_PORT` 修改宿主机端口，通过 `INSURE_DB_PASSWORD`、`INSURE_DB_ROOT_PASSWORD` 为首次初始化指定密码。内置口令供本地演示。Nginx 会将前端的同源 API 请求转发给 Spring Boot。

本阶段的 Compose 项目名为 `metainsure-phase3`。从本地前一阶段切换时，可先运行 `docker compose -p metainsure down` 释放 3000 和 8080。各阶段使用独立命名卷，普通停止命令保留产品历史。

## 投保和支付 API

| 请求 | 业务结果 |
| --- | --- |
| `GET /api/v1/insure/products/{code}/form` | `X-Terminal` 可传 APP、H5、MINI_APP 或 WECHAT_OFFICIAL，返回可见字段、组件标识、授权提示和单位。 |
| `POST /api/v1/insure/orders` | 传试算参数及 userId、insuredName、idCard。服务端重新计算保费，核保通过返回 WAIT_PAY。 |
| `GET /api/v1/insure/orders/{orderNo}` | 查询核保流水、支付状态、订单状态与正式保单号。 |
| `POST /api/v1/pay/bank/bind` | 用演示 userId、bankCode、cardNo 申请协议号。业务库保存掩码及协议号。 |
| `POST /api/v1/pay/unified` | 传 bizOrderNo、channelCode，银行支付另需同用户的 agreementNo。支付金额取自已核保订单。 |
| `POST /api/v1/pay/callback/{channelCode}` | 先保存审计，再对原报文验签。重复的有效回调返回渠道成功应答。 |
| `GET /api/v1/pay/orders/{bizOrderNo}` | 返回支付流水、金额和各次回调的验签与处理结果。 |

两套演示 RSA 密钥分别用于商户请求和银行回执，京东协议采用 HMAC-SHA256 和整数分。演示凭据随 common 模块提供，仅用于本项目仿真。Mock 故障模式由 `POST /mock/admin/fault-mode` 设置，例如 `{"mode":"DROP_CALLBACK"}`。完成演练后恢复 NORMAL。

## 第一次发布

1. 在管理台打开标品百万医疗险，使用样例发布首个版本。特品综合意外险使用同一份配置契约，另外声明高危职业、未成年人保额和家庭折扣三个扩展。
2. 修改产品名称或费率后再次发布。服务端分配 v2，原来的 v1 自动归档。
3. 在版本历史中选择 v1 并确认回滚。生效版本恢复为 v1，v2 留在历史中，下一次发布分配 v3。

首发也可以直接使用仓库中的 JSON 文件。

```sh
curl -H "Content-Type: application/json" --data-binary @scripts/samples/prod_med_std_001.json http://localhost:8080/api/v1/products/configs/publish
curl -i http://localhost:8080/api/v1/products/PROD_MED_STD_001/active
```

## 在页面完成第一笔试算

先发布意外险样例，选择「保费试算」，填写 8 周岁、身故保额 200000 元、1 类职业、家庭人数 2。样例费率每 10 万元保额为 50 元，原始保费为 100.00 元，家庭折扣后为 90.00 元。将保额改为 500000 元会触发未成年人保额限制。改为 5 类职业会在算费前拒保。页面可以查看实际配置版本、执行轨迹与 traceId。

| 引擎接口 | 调用方式 |
| --- | --- |
| `GET /api/v1/insure/products/{productCode}/form?terminal=APP` | 读取生效配置，按字段已有的 terminals 属性准备表单，并返回选项、配置版本和扩展声明。 |
| `POST /api/v1/insure/quote` | 请求体携带 productCode 与投保信息，返回基础费率、原始和最终保费、命中规则、已执行钩子及优惠金额。 |

```json
{
  "productCode": "PROD_ACC_SPC_002",
  "terminal": "APP",
  "insuredAge": 8,
  "coverageAmount": 200000,
  "extFields": {"occupationClass": 1, "familyCount": 2}
}
```

通过一期发布接口修改校验边界或费率公式，下次试算就会使用新版本。基于一期旧 JSON 的已有产品可继续读取和回滚。若要对旧产品试算，需发布包含因子表编码、区间和受支持公式的新版本。两份可用样例位于 `scripts/samples/`。

## 配置中心接口与数据来源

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

缺少 productCode、uiFields 或 rateConfig.formula 等核心数据会被发布接口以 HTTP 400 拒绝。查询未发布的产品返回 404。配置损坏且当前节点从未取得有效配置时返回带 traceId 的 HTTP 503。试算中的字段校验、拒保、引擎配置或算费错误返回 HTTP 422，分别对应业务码 42201 至 42204。

## 工程结构与一致性

| 位置 | 职责 |
| --- | --- |
| `insure-common` | `ProductMetaConfig` 定义字段、校验器、费率、下游映射及扩展点。`TraceIdFilter`、`ApiResponse` 和 `BizException` 统一跟踪标识和响应。 |
| `product-config-center` | `ProductVersionService` 控制发布与回滚事务，`ProductConfigMapper` 读写版本记录。`ActiveConfigService` 负责分层读取和内存快照。`ConfigSanitizer` 执行核心校验并补全默认值。 |
| `insure-engine-kernel` | 通过公共模块的 ProductConfigProvider 读取已发布配置，执行模板流程、五种校验策略、动态费率和扩展。 |
| `frontend` | React 管理台通过同源 REST 接口完成发布、读取、回滚和保费试算，导入仓库内的产品样例。 |
| `docker/mysql/init.sql` | 主表保存产品版本及 LONGTEXT 配置，独立产品锁表保证同一产品首次并发发布也能顺序分配版本。 |
| `docker/mysql/02-rate-factors.sql` | 创建费率因子表，初始化医疗险三个年龄档、意外险六个职业档。已有数据库可单独执行此脚本补表，重复执行保留现有费率。 |
| `scripts` | 两个可直接发布的 JSON 样本和含缓存故障注入的端到端测试。 |

读路径为 Caffeine（最多 1000 项，写入后 10 分钟过期）、Redis（30 分钟加 0 至 5 分钟随机抖动）、MySQL。Redis 空值占位保留 60 秒。发布和回滚都在事务提交后由 `CacheInvalidation` 清理 Redis、广播 `product:config:evict` 并清理本地缓存。Redis 回填带临时令牌，避免修改前开始的读操作重新写回旧 Redis 值。

Redis Pub/Sub 异步通知其他节点。断连节点可能错过消息，本地缓存的 TTL 限制其陈旧时长。快照保存在进程内，重启后需重新读取一次有效配置。Redis 失效操作失败时，提交节点会在内存中登记重试。

## 运行验收

```sh
mvn clean test
docker compose up -d --build --wait
VERIFY_PRODUCT_SUFFIX=_P1 bash scripts/verify_phase1.sh
bash scripts/verify_phase2.sh
bash scripts/verify_phase3.sh
python ci-regression-tests/run_newman.py
docker compose logs --tail=100 product-config-center
```

接口脚本需要 Bash、curl 和 Python 3（仅使用标准库），Windows 可使用 Git Bash。它顺序断言两种产品首发、同一产品第二次读取命中 L1、缺少费率配置被拒绝、发布 v2 后立即可读、回滚至 v1、Redis 损坏后返回快照且日志带有同一 traceId。每组输出 PASS，任一断言失败会返回非零退出码。

如默认产品已有历史，脚本会使用带本次后缀的产品编码，保留已有版本。故障注入只改动本次测试的缓存键，退出时删除损坏值并广播失效。通过 `BASE_URL` 可改用其他后端地址。连接本地 Redis 做相同测试时，同时指定 `REDIS_CLI`、`REDIS_PORT` 和应用控制台日志文件 `APP_LOG`。

第一个脚本的可选 `VERIFY_PRODUCT_SUFFIX` 为一期回归使用独立编码，便于在新库中观察二期两个正式样例从 v1 热发布到 v2。二期脚本依次验证双产品发布、表单、社保差价、通用规则、两种拒保、家庭单优惠及热发布，共 7 组。已有产品历史时会自动使用新测试编码。

### 阶段 3 验收记录（2026-12-06 复验）

| 验证项 | 实测结果 |
| --- | --- |
| Maven 全量测试 | 68 项通过，覆盖前两阶段及四端裁剪、MapStruct 映射、RSA2/HMAC、锁与事务顺序和支付幂等。 |
| Compose 冷启动 | MySQL、Redis、主应用、Mock、前端五个容器通过健康检查。 |
| 三阶段接口回归 | 一期 6/6、二期 7/7、三期 6/6 通过。 |
| 并发与重复回调 | 同一订单 10 次并发支付只生成 1 条流水，5 次回调记录 1 条 SUCCESS、4 条 DUPLICATE，Mock 只签发 1 张保单。 |
| 签名与掉单 | 篡改签名的回调被拒绝并审计为 FAIL。丢弃回调后经主动查单签发，首次验收耗时 6.7 秒，本轮复验耗时 8.4 秒。 |
| Chrome 端到端 | 公众号京东支付、H5 银行绑卡支付均从试算页面完成投保并生成保单。页面显示验签通过及成功审计，390px 窄屏无横向溢出。 |
| Newman | 23 个 Collection 请求定义，本轮含轮询共执行 61 次请求，80 项断言全部通过。运行入口与报告位置见 [Newman 运行说明](ci-regression-tests/README.md)。 |

GitHub Actions 工作流在 push 和 pull request 时运行，通过仓库根目录启动 Compose，并调用 MetaInsure 的回归脚本。[ci-regression.yml](../.github/workflows/ci-regression.yml)

### 阶段 2 验收记录（2026-12-02）

| 验证项 | 实测结果 |
| --- | --- |
| Maven 全量测试 | 一期 12 项、引擎 33 项，共 45 项通过，失败与跳过均为 0。 |
| Docker 冷启动 | 新建数据库卷得到 3 条医疗险费率、6 条意外险费率。前端、后端、MySQL、Redis 均 healthy，Swagger 含 6 个接口。 |
| 两阶段 API 验收 | 一期 6 组、二期 7 组全部 PASS。医疗险 v1 的 220.00 元与 396.00 元符合社保系数，意外险家庭单从 100.00 元折至 90.00 元。 |
| 热发布与浏览器 | 医疗险 v2 将投保年龄上限改为 55 岁，30 岁、100 万元保额在 Chrome 实测有社保 275.00 元、无社保 495.00 元。意外险在浏览器中分别验证高危职业拒保、未成年人保额限制和家庭单折扣。 |
| 兼容及错误响应 | 一期旧 JSON 仍可发布、查询和下发表单。小数年龄被 HTTP 400 拒绝，未注册规则返回 42203 并可通过同一 traceId 找到告警。 |

当前正式示例为医疗险 v2、意外险 v1。重跑二期验收会使用新的测试产品编码，保留这两个产品的发布历史。

### 一期基线验收记录（2026-12-02）

| 验证环境 | 实测结果 |
| --- | --- |
| JDK 21、本机 Maven | 12 项测试全部通过，失败和跳过均为 0。 |
| Docker Compose | MySQL、Redis、后端和前端均通过健康检查。管理台和 Swagger 可访问。 |
| 完整接口脚本 | 6 组全部 PASS。重复运行使用独立编码，同样通过。Redis 损坏时响应携带 v1 快照，告警中能找到同一个 traceId。 |
| Chrome 访问 Docker 管理台 | 在独立测试产品上验证了缺少费率公式被拒绝、发布 v1/v2、回滚 v1、查看恢复后的 JSON 和再次刷新命中 L1。 |
| 双实例、同一 Redis 和 MySQL | 第一实例发布 v2、回滚 v1 后，已预热 L1 的第二实例均在下次读取取得对应版本。两实例针对同一新产品并发发布 12 次，历史版本连续为 1 至 12，只有 v12 生效。 |

## 本地开发

后端需要 JDK 21、Maven 3.9、MySQL 8 和 Redis 7。先在开发库依次执行 `docker/mysql/init.sql`、`docker/mysql/02-rate-factors.sql` 和 `docker/mysql/03-orders-payments.sql`。Mock 启动时初始化自己的两张仿真账本表，运行账户需要相应建表和读写权限。使用 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_PASSWORD` 和 `SPRING_DATA_REDIS_HOST`、`SPRING_DATA_REDIS_PORT` 指定连接。在两个终端分别启动 Mock 和主服务。

```sh
mvn clean package
java -jar insure-mock-downstream/target/insure-mock-downstream-1.0.0-SNAPSHOT.jar
# 另开终端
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
