# Builds any of the applications: docker build --build-arg MODULE=read-service .
FROM maven:3.9-amazoncorretto-21 AS build
WORKDIR /app
COPY . .
# The cache mount keeps downloaded dependencies between builds.
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests

FROM eclipse-temurin:21-jre-alpine
ARG MODULE
RUN adduser -D app
USER app
COPY --from=build /app/${MODULE}/target/${MODULE}.jar /app.jar
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app.jar"]
