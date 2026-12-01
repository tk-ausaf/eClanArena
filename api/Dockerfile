# syntax=docker/dockerfile:1
# Stage 1: build with Maven. Every artifact resolves through the internal registry (.mvn/settings.xml).
#   docker build --build-arg MAVEN_REGISTRY_URL=<internal maven registry URL> ./api
FROM maven:3.9.9-eclipse-temurin-21 AS build
ARG MAVEN_REGISTRY_URL
ENV MAVEN_REGISTRY_URL=${MAVEN_REGISTRY_URL}
WORKDIR /src
COPY .mvn .mvn
COPY pom.xml .
# Registry credentials, if needed, come from a BuildKit secret and are never stored in a layer.
RUN --mount=type=secret,id=maven_user,required=false \
    --mount=type=secret,id=maven_password,required=false \
    --mount=type=cache,target=/root/.m2/repository \
    if [ -z "$MAVEN_REGISTRY_URL" ]; then echo "MAVEN_REGISTRY_URL build arg is required" >&2; exit 1; fi && \
    export MAVEN_REGISTRY_USER="$(cat /run/secrets/maven_user 2>/dev/null)" \
           MAVEN_REGISTRY_PASSWORD="$(cat /run/secrets/maven_password 2>/dev/null)" && \
    mvn -B -q dependency:go-offline
COPY src src
RUN --mount=type=secret,id=maven_user,required=false \
    --mount=type=secret,id=maven_password,required=false \
    --mount=type=cache,target=/root/.m2/repository \
    export MAVEN_REGISTRY_USER="$(cat /run/secrets/maven_user 2>/dev/null)" \
           MAVEN_REGISTRY_PASSWORD="$(cat /run/secrets/maven_password 2>/dev/null)" && \
    mvn -B -q -DskipTests package

# Stage 2: Java 21 JRE
FROM eclipse-temurin:21.0.5_11-jre-jammy
RUN groupadd --system app && useradd --system --gid app --home /app app
WORKDIR /app
COPY --from=build /src/target/app.jar app.jar
USER app
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Djava.awt.headless=true"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
