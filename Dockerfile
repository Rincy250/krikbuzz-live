# Stage 1: build the React app
FROM node:22-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# Stage 2: build the Spring Boot jar, with the React app inside it
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY backend/pom.xml .
RUN mvn -q -B dependency:go-offline
COPY backend/src src
# Spring Boot serves everything in static/, so the app and the API share one address
COPY --from=web /web/dist/ src/main/resources/static/
# Tests need a database, so they run on your laptop, not here
RUN mvn -q -B package -DskipTests

# Stage 3: a small image with only Java and the jar
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/krikbuzz-live-1.0.0.jar app.jar
# Fits Java into the free plan's 512 MB
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1"
EXPOSE 8080
CMD ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
