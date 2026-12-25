# Stage 1: Build Vue 3 + Vite admin-web static assets
FROM node:20-alpine AS builder
WORKDIR /web

COPY admin-web/package*.json ./
RUN npm config set registry https://registry.npmmirror.com && npm ci

COPY admin-web/ ./
RUN npm run build

# Stage 2: Serve SPA with Nginx + reverse proxy to backend:8080
FROM nginx:1.27-alpine
COPY docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /web/dist /usr/share/nginx/html

EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
