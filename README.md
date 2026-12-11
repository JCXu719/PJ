# 使用说明

## 0. 前置环境

- JDK 17
- Maven 3.9+
- Node.js 22
- Docker Desktop（依赖 WSL2）


## 1. 启动数据库

```bash
# 启动 MySQL
docker compose -f deploy/docker-compose.yml up -d mysql

# 建表 + 种子数据
docker compose -f deploy/docker-compose.yml run --rm flyway 
```

| 项 | 值 |
| --- | --- |
| 地址 | `localhost:3306` |
| 数据库 | `campus_resource` |
| 账号 | `campus` |
| 密码 | `campus_dev_password` |

修改过 `database/migration/` 或 `seed/` 后，重新执行 flyway 命令即可。

## 2. 启动后端

```bash
mvn -f backend/pom.xml verify
java -jar backend/app/target/app-0.1.0-SNAPSHOT.jar
```

配置可用环境变量覆盖：`DB_URL`、`DB_USERNAME`、`DB_PASSWORD`、`SERVER_PORT`、`JWT_SECRET`（生产必须覆盖）、`JWT_EXPIRES_IN`（默认 7200 秒）。

## 3. 启动前端
按`package-lock.json`清理并重装依赖
```bash
cd frontend
npm ci
```
如未开发好后端，仅看前端效果而不接入后端，输入如下命令运行前端
```bash
# 默认 mock，自动以学生身份登录，http://localhost:5173，不接入后端，仅供演示
npm run dev                        
```

如开发好后端接口，希望接入后端，可输入如下命令运行前端
```bash
# MAC/Linux/Git Bash
VITE_USE_MOCK=false npm run dev    # 联调真实后端（/api 代理到 8080）

# Windows PowerShell
$env:VITE_USE_MOCK="false"; npm run dev
```

## 4. 演示账号

演示账号的密码均为 `Demo@123`，登录页可直接点击身份卡片进入：

- `student01` 学生
- `teacher01` 教师
- `approver01` 院系审批员
- `classroom01` 教室管理员
- `ops01` 运营管理员
- `worker01` 维修人员
- `admin01` 超级管理员

公共层RBAC的功能也已开发完成，可接入后端并注册用户
