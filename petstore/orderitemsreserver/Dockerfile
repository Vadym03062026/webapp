# Stage 1 — build the function app package
FROM maven:3.9.9-eclipse-temurin-21-alpine AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -q
COPY src ./src
RUN mvn clean package -Dmaven.test.skip=true -q

# Stage 2 — Azure Functions Java 21 runtime
FROM mcr.microsoft.com/azure-functions/java:4-java21

ENV AzureWebJobsScriptRoot=/home/site/wwwroot \
    AzureFunctionsJobHost__Logging__Console__IsEnabled=true

# azure-functions-maven-plugin outputs a ready-to-run staging folder
# at target/azure-functions/<functionAppName>/ — copy its *contents*
COPY --from=build /app/target/azure-functions/petstore-order-items-reserver/. /home/site/wwwroot
