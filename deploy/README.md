# Deploy

本地编排包含 MySQL、Flyway、后端和前端 Nginx 四个服务。

## Start

```bash
docker compose -f deploy/docker-compose.yml --env-file deploy/.env.example up --build
```

前端默认访问地址为 `http://localhost:8081`，后端默认访问地址为 `http://localhost:8080`。

当前部署文件只提供本地环境骨架。测试和生产环境的服务器、凭据和发布目标仍需通过部署 ADR 确认。
