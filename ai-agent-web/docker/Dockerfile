# syntax=docker/dockerfile:1.7
#
# ai-agent-web 前端镜像
#
# 构建上下文是 ai-agent-web 目录：
#   docker build -f docker/Dockerfile -t ai-agent-web:latest .
#
# Vue CLI 4 / webpack 4 在 Node 17+ 需要 openssl-legacy-provider。

FROM node:20-bookworm AS builder

ARG NPM_REGISTRY=https://registry.npmmirror.com

WORKDIR /app

# Vue CLI 4 的 webpack 4 在 Node 20 下需要该参数
ENV NODE_OPTIONS=--openssl-legacy-provider

COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm,sharing=locked \
    npm config set registry "$NPM_REGISTRY" \
    && npm ci --legacy-peer-deps --no-audit --no-fund

COPY . .
RUN npm run build:prod

FROM nginx:1.27-alpine

COPY docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/dist /usr/share/nginx/html

EXPOSE 80

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1/ || exit 1
