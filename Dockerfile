
# Stage 1: Build PulseWatch using Java 21
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN mvn -B -DskipTests package

# Stage 2: Run PulseWatch using Java 21
FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build /app/target/pulsewatch-3.0.0.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
