# One image: the backend serves the built frontend, so the UI and API share an origin.
FROM node:22-alpine AS ui
WORKDIR /ui
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /src
COPY backend/pom.xml .
COPY backend/src src
COPY --from=ui /ui/dist src/main/resources/static
RUN mvn -B -ntp package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/target/model-eval-1.0.0.jar /app/service.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/service.jar"]
