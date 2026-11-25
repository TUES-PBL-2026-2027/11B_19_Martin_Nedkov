# Stage 1: Build Spring Boot executable JAR with Maven Wrapper
# Build context is the repository root (so both backend/ and db/init/ are accessible).
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

COPY backend/mvnw backend/pom.xml ./
COPY backend/.mvn .mvn
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY backend/src src
RUN ./mvnw -B -DskipTests package

# Stage 2: Minimal Java 21 JRE runtime
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app

COPY --from=builder /app/target/*.jar app.jar
COPY db/init /app/db/init
USER app

EXPOSE 8085
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70.0", "-XX:+UseSerialGC", "-jar", "/app/app.jar"]
