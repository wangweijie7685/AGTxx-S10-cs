# 三阶段构建：前端 Vue3 编译 → Maven 编译后端 → JRE 运行
# 仓库不提交 node_modules / target / static 等构建产物，compose 一键从源码完整构建
FROM node:20-alpine AS frontend
WORKDIR /fe
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
# vite.config.js 的 outDir 指向 ../backend/src/main/resources/static（即 /backend/src/main/resources/static）
RUN npm run build

FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q -DskipTests dependency:go-offline || true
COPY src ./src
COPY --from=frontend /backend/src/main/resources/static ./src/main/resources/static
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd -m exam
COPY --from=build /build/target/agtxx-cs-1.0.0.jar /app/app.jar
USER exam
EXPOSE 8080 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
