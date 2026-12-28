-- 两套 schema 各自迁移（Flyway 只建表灌种子，不建库），容器首次启动时创建
CREATE DATABASE IF NOT EXISTS cs_vuln  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE DATABASE IF NOT EXISTS cs_fixed DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
