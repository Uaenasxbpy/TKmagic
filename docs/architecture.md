# MetaInsure 架构与模块边界说明

## 1. 总体形态：模块化单体（Modular Monolith）

MetaInsure 采用**严格分界的模块化单体**架构，区分两类顶层工程目录：

- **`apps/`（可部署交付物）**：仅负责装配、配置、安全密钥注入、基础设施 Bean 托管与进程启动，不包含领域业务规则。
- **`modules/`（纯领域与共享内核库）**：无 `@SpringBootApplication`，无全局 `application.yml`，遵循单向无环依赖与清晰的六边形端口（Port/SPI）约束。

```mermaid
flowchart TB
    subgraph Apps["可部署应用 apps/"]
        Web["metainsure-web\nReact 19 + Vite + Nginx"]
        App["metainsure-app\n唯一主启动装配进程 :8080"]
        Mock["metainsure-mock\n独立下游仿真服务 :8081"]
    end

    subgraph Modules["领域模块 modules/"]
        Config["insure-product-config\n产品配置与二级缓存"]
        Engine["insure-pricing-engine\n动态表单 / 校验 / 算费 / 扩展"]
        Order["insure-order\n四端适配 / 投保单 / 下游 ACL"]
        Payment["insure-payment\n聚合支付 / 回调审计 / 补偿"]
        Common["insure-common\n共享内核与跨模块 Port SPI"]
    end

    Web -->|同源 REST /api/v1| App
    App --> Config & Engine & Order & Payment
    Config --> Common
    Engine --> Common
    Order --> Engine & Common
    Payment --> Common
    Mock --> Common
    Order -->|核保 / 承保 HTTP| Mock
    Payment -->|支付 / 查单 HTTP| Mock
    Mock -->|异步签名回调| Payment
```

## 2. 关键解耦约束

| 维度 | 生产级边界设计 |
| --- | --- |
| **启动装配隔离** | 只有 `apps/metainsure-app` 持有 `MetaInsureApplication`、`@EnableScheduling`、`WebExceptionHandler` 和全局线程池配置；`insure-product-config` 回归纯产品配置域。 |
| **跨模块数据边界** | 禁止任何模块直接跨表 SQL 读写：`insure-payment` 通过 `OrderPaymentPort` 锁定/推进主单状态（同事务原子提交或回滚），`insure-order` 通过 `PaymentQueryPort` 聚合查询 `payStatus`。 |
| **密钥与信任边界** | `insure-common` 仅提供无状态算法服务 `ChannelSignatureService`，不托管私钥。`metainsure-app` 仅装配商户私钥与渠道公钥（`forMerchant`）；`metainsure-mock` 仅装配渠道私钥与商户公钥（`forChannel`）。 |
| **数据库物理隔离** | 主业务库使用 `insure_platform`，仿真下游账本独占 `insure_mock` 数据库（由 `deploy/mysql/04-mock-database.sql` 初始化并授权）。 |
| **前端独立构建** | `apps/metainsure-web` 按 `api / types / assets / components / features / styles` 分层，内置样本 JSON，独立构建上下文，不越界依赖父目录脚本。 |

## 3. 演进至微服务路径

由于各领域模块已通过 `insure-common` 的 Port SPI（`ProductConfigProvider`、`OrderPaymentPort`、`PaymentQueryPort`、`DomainEventPublisher`）隔离：
- 若未来需要将支付域或配置中心拆分为独立进程，只需在目标 `apps/` 装配工程中将对应 Port 的本地适配器替换为 HTTP/RPC 或 Outbox+MQ 实现，各领域核心代码无需改动。

## 4. 历史演进参考

分阶段演进过程中的设计导读保留在 [docs/archive/](archive/) 目录：
- [一期：配置中心与多级缓存](archive/phase1-guide.md)
- [二期：配置驱动引擎与特品扩展](archive/phase2-guide.md)
- [三期：四端投保、聚合支付与仿真回归](archive/phase3-guide.md)
