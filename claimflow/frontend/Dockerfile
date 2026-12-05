# syntax=docker/dockerfile:1.7
# Build context is the repository root. The API client in src/app/api/generated is generated from
# contract/openapi.yaml (npm run generate:api) and committed, so this image needs no Java.
FROM node:24-alpine AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npx ng build --configuration production

FROM nginx:1.27-alpine
COPY frontend/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html
EXPOSE 80
