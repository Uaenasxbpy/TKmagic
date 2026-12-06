# Postman 与 Newman 回归

在项目根目录运行以下命令。Collection 会发布带随机编码的医疗险和意外险产品，贯穿四端表单、试算、核保、绑卡、京东支付、重复回调与验签审计。所有资金流转均在独立 Mock 容器的演示账本内完成。

```sh
docker compose up -d --build --wait
python ci-regression-tests/run_newman.py
```

脚本使用官方 `postman/newman:6-alpine` 镜像并自动找到 Compose 网络。轮询请求等待真实回调和保单签发，达到次数上限后会让断言失败。退出码来自 Newman。运行结果位于 `reports/cli.txt` 和 `reports/index.html`。

在 Postman 桌面版中可导入本目录的 Collection 和 Environment，将 `baseUrl` 和 `mockUrl` 分别设为 `http://localhost:8080` 和 `http://localhost:8081`，在 Collection Runner 中将请求间隔设为 200 ms。故障模式在同一 Mock 实例上共享，回归脚本按顺序运行。
