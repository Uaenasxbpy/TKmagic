# Newman 全链路回归测试

在仓库根目录启动 `docker compose up -d --build --wait` 后执行：

```sh
python tests/regression/run_newman.py
```

脚本会自动加入 Compose 网络并调用 `http://metainsure-app:8080` 与 `http://metainsure-mock:8081`，执行全部 Postman 集合断言，在 `tests/regression/reports/` 生成 `cli.txt` 与可离线打开的 `index.html`。
