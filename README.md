# TKmagic · MetaInsure

这个仓库保留两个可独立构建的子项目。它们共享仓库级启动入口和 CI，各自维护对应阶段的 Java 模块、前端与应用配置。

| 子项目 | 内容 |
| --- | --- |
| [insure-product-platform](insure-product-platform/README.md) | 一期配置中心，包含版本发布、回滚、缓存和快照降级。 |
| [MetaInsure](MetaInsure/README.md) | 完整项目，在一期基础上增加配置驱动试算、四端投保、模拟支付和签发。 |

## 在仓库根目录运行

```sh
# 运行完整项目的 Java 测试
mvn clean test

# 单独运行一期的 Java 测试
mvn -Pphase1 clean test

# 启动完整项目，管理台 3000、主 API 8080、Mock 网关 8081
docker compose up -d --build --wait

# 并行启动一期，使用独立容器、数据库卷和宿主机端口
docker compose --env-file phase1.env -f compose.phase1.yml up -d --build --wait
```

完整项目的管理台位于 http://localhost:3000，Swagger 位于 http://localhost:8080/swagger-ui/index.html。根目录的一期入口使用 3001 和 8090，便于同时运行。各子项目的原有启动命令也可在各自目录中使用。

根 `pom.xml` 通过 Maven profile 分别选择两套模块。两套工程有相同 Maven 坐标的历史版本，单次构建选择其中一套。根 Compose 文件引用各子项目的部署清单，服务级 Dockerfile、Spring Boot 配置和 SQL 位于实际使用它们的子项目。

[架构与代码导读](MetaInsure/docs/阶段3架构与代码导读.md) · [CI 工作流](.github/workflows/ci-regression.yml)
