# stage 1: build the jar with Maven
FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /app
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q clean package

# stage 2: run it, Java only. Arguments go straight to the load tester.
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=builder /app/target/load-tester.jar load-tester.jar
ENTRYPOINT ["java", "-jar", "/app/load-tester.jar"]
