FROM node:22-bookworm-slim AS frontend-build
WORKDIR /app/frontend

COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci

COPY frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-17 AS backend-build
WORKDIR /app/backend

COPY backend/backend/pom.xml ./
COPY backend/backend/src ./src
COPY --from=frontend-build /app/frontend/dist/frontend/browser/ ./src/main/resources/static/

RUN mvn -B -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app

COPY --from=backend-build /app/backend/target/backend-0.0.1-SNAPSHOT.jar ./app.jar

EXPOSE 10000
CMD ["sh", "-c", "exec java -jar app.jar --server.port=${PORT:-10000}"]