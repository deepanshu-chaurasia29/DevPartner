FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN mvn clean package -DskipTests

FROM eclipse-temurin:21-jre-noble

WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

ENV SERVER_ADDRESS=0.0.0.0

USER 10001:10001

EXPOSE 8090

ENTRYPOINT ["java", "-jar", "/app/app.jar"]