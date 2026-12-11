FROM node:22-alpine AS build

WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend ./
# 防止生产镜像误打包 mock 演示数据
RUN npm run build \
    && if grep -rq "WO-20261211-003" dist; then echo "构建产物仍包含 mock 演示数据" >&2; exit 1; fi

FROM nginx:1.27-alpine

COPY deploy/nginx/default.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80
