## 当前骨架

- `frontend/`：Vue 3 + Element Plus + Vite 前端。
- `backend/`：Maven 多模块后端，包含 `common`、M1、M2、M3 和唯一启动模块 `app`。
- `database/`：Flyway 迁移和种子数据目录；`migration/V1__init_schema.sql` 为全库初始化脚本（D 公共层、M1、M2、M3 共 29 张表），`seed/R__init_sys_role.sql` 预置 7 个系统角色。
- `deploy/`：Docker Compose、Dockerfile 和 Nginx 配置。
- `docs/`：需求、ADR 和 OpenAPI 文档。
- `tests/`：集成测试和 E2E 测试占位目录。


## 环境要求

- JDK 17
- Maven 3.9+
- Node.js 20+
- Docker Engine + Docker Compose

## 常用命令

```bash
# 前端依赖和开发服务器
cd frontend
npm install
npm run dev -- --open /campus-resource-demo.html

# 后端构建和测试
mvn -f backend/pom.xml verify

```