FROM maven:3.9.6-eclipse-temurin-21 AS build

WORKDIR /src

COPY . .

RUN mvn --batch-mode --no-transfer-progress -pl initializr-service-sample -am -DskipTests package

FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build /src/initializr-service-sample/target/initializr-service-sample-0.22.0-SNAPSHOT.jar jarfile

EXPOSE 8080

ENTRYPOINT ["java","-jar","jarfile"]
