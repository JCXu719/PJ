# campus-resource-platform

工程伦理 PJ 的校园资源服务平台，采用前后端分离和模块化单体后端。

## 当前骨架

- `frontend/`：Vue 3 + Element Plus + Vite 前端。
- `backend/`：Maven 多模块后端，包含 `common`、M1、M2、M3 和唯一启动模块 `app`。
- `database/`：Flyway 迁移和种子数据目录。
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