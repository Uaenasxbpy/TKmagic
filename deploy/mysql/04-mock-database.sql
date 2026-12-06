-- 为仿真下游服务创建物理隔离的独立数据库，避免与主业务库 insure_platform 混库。
CREATE DATABASE IF NOT EXISTS insure_mock CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
GRANT ALL PRIVILEGES ON insure_mock.* TO 'insure_app'@'%';
FLUSH PRIVILEGES;
