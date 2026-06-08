FROM node:22-alpine AS builder
WORKDIR /app
COPY admin-web/package*.json ./
RUN npm install
COPY admin-web .
RUN npm run build

FROM nginx:1.27-alpine
COPY --from=builder /app/dist /usr/share/nginx/html/admin
