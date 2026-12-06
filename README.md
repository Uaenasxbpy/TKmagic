# MetaInsure · 配置驱动保险产品工厂与交易平台

MetaInsure 是一个基于 **JDK 21 + Spring Boot 3.4 + MySQL 8 + Redis 7 + React 19** 构建的配置驱动保险平台，覆盖**产品配置版本发布 → 动态表单与保费试算 → 四端投保与核保 → 聚合支付与异步出单**完整闭环。

## 目录结构

```text
.
├── pom.xml                        # 根父 POM（统一版本 BOM、编译与单测插件配置）
├── compose.yaml                   # 一键容器编排（MySQL / Redis / 主服务 / Mock / 前端）
├── apps/
│   ├── metainsure-app/            # 主业务启动与装配入口（:8080）
│   ├── metainsure-mock/           # 独立下游仿真服务：核保、承保、银行/京东网关（:8081）
│   └── metainsure-web/            # React 19 + TypeScript + Vite 产品管理与交易演练台（:3000）
├── modules/
│   ├── insure-common/             # 共享内核：异常、响应、TraceId、领域模型、跨模块 Port SPI、签名工具
│   ├── insure-product-config/     # 产品配置中心（版本管理、Caffeine+Redis 二级缓存、快照降级）
│   ├── insure-pricing-engine/     # 规则校验、费率因子 + Aviator 算费、@ProductExt 扩展路由
│   ├── insure-order/              # 四端适配（MapStruct）、投保单聚合状态机、核保/承保 ACL
│   └── insure-payment/            # 银行绑卡 RSA2 / 京东 HMAC、分布式锁、回调审计、延时与扫表补单
├── deploy/
│   ├── docker/                    # 后端多阶段构建 Dockerfile
│   └── mysql/                     # 初始化建表脚本（主业务库 insure_platform 与仿真库 insure_mock）
├── tests/
│   ├── e2e/                       # 三阶段端到端验收脚本与产品配置样本
│   └── regression/                # Newman / Postman 回归集合与报告生成脚本
└── docs/
    ├── architecture.md            # 模块边界、依赖图与微服务演进说明
    └── archive/                   # 历史阶段导读归档
```

## 快速启动（Docker Compose）

```sh
# 冷启动全栈服务（MySQL / Redis / metainsure-mock / metainsure-app / metainsure-web）
docker compose up -d --build --wait
docker compose ps
```

| 服务入口 | 默认地址 |
| --- | --- |
| 管理与交易演练台 | http://localhost:3000 |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| 主服务健康检查 | http://localhost:8080/actuator/health |
| 仿真下游健康检查 | http://localhost:8081/actuator/health |

可通过 `.env` 自定义 `WEB_PORT`、`API_PORT`、`MOCK_PORT`、`INSURE_DB_PASSWORD`、`INSURE_DB_ROOT_PASSWORD`。

## 本地开发与构建

```sh
# 1. 后端全量构建与单元测试
mvn clean test
mvn clean package

# 2. 启动仿真下游（需先在 MySQL 创建 insure_mock 库）
java -jar apps/metainsure-mock/target/metainsure-mock-1.0.0-SNAPSHOT.jar

# 3. 启动主服务（需先执行 deploy/mysql/01..03 初始化 insure_platform 库）
java -jar apps/metainsure-app/target/metainsure-app-1.0.0-SNAPSHOT.jar

# 4. 启动前端开发服务器（http://localhost:5173）
cd apps/metainsure-web
npm ci
npm run dev
```

## 端到端与回归验证

启动 `docker compose up -d --build --wait` 后运行：

```sh
VERIFY_PRODUCT_SUFFIX=_P1 bash tests/e2e/verify_phase1.sh
bash tests/e2e/verify_phase2.sh
bash tests/e2e/verify_phase3.sh
python tests/regression/run_newman.py
```

详细架构边界与模块职责说明见 [docs/architecture.md](docs/architecture.md)，CI 流水线见 [.github/workflows/ci-regression.yml](.github/workflows/ci-regression.yml)。
