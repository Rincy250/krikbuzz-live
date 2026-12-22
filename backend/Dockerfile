# Stage 1: build the jar with Maven
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
# Tests need a database, so they run on your laptop, not here
RUN mvn -q -B package -DskipTests

# Stage 2: a small image with only Java and the jar
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/krikbuzz-live-1.0.0.jar app.jar
# Fits Java into the free plan's 512 MB
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1"
EXPOSE 8080
CMD ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
