# syntax=docker/dockerfile:1.7
#
# One multi-stage build for everything:
#   ui        builds integration-map-ui (npm ci && npm run build)
#   build     one Maven reactor build; the UI goes into the server jar
#   services  the 10 demo service jars; SERVICE picks which one runs
#   map-server the integration map server, UI included
#
# Base images and registries are build args so they can point at a mirror.

ARG NODE_IMAGE=node:22-alpine
ARG MAVEN_IMAGE=maven:3.9-eclipse-temurin-21
ARG JRE_IMAGE=eclipse-temurin:21-jre

# ---------------------------------------------------------------------------------------------- ui
FROM ${NODE_IMAGE} AS ui
ARG NPM_REGISTRY=
WORKDIR /ui
COPY integration-map-ui/package.json integration-map-ui/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm \
    if [ -n "$NPM_REGISTRY" ]; then npm config set registry "$NPM_REGISTRY"; fi \
    && npm ci --no-audit --no-fund
COPY integration-map-ui/ ./
RUN npm run build

# ---------------------------------------------------------------------------------------------- build
FROM ${MAVEN_IMAGE} AS build
ARG MAVEN_MIRROR_URL=
WORKDIR /src
COPY pom.xml ./
COPY integration-map-core integration-map-core
COPY integration-map-spring-boot-starter integration-map-spring-boot-starter
COPY integration-map-server integration-map-server
COPY demo demo
COPY --from=ui /ui/dist/ integration-map-server/src/main/resources/static/
RUN --mount=type=cache,target=/root/.m2 \
    SETTINGS=""; \
    if [ -n "$MAVEN_MIRROR_URL" ]; then \
      printf '<settings><mirrors><mirror><id>mirror</id><mirrorOf>*</mirrorOf><url>%s</url></mirror></mirrors></settings>' \
        "$MAVEN_MIRROR_URL" > /tmp/settings.xml; \
      SETTINGS="-s /tmp/settings.xml"; \
    fi; \
    mvn -B --no-transfer-progress -DskipTests $SETTINGS package \
    && mkdir -p /out/services \
    && cp demo/*/target/*-service.jar /out/services/ \
    && cp integration-map-server/target/integration-map-server.jar /out/

# ---------------------------------------------------------------------------------------------- services
FROM ${JRE_IMAGE} AS services
RUN command -v curl >/dev/null 2>&1 || (apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*)
WORKDIR /app
COPY --from=build /out/services/ /app/
ENV SERVICE=application-service
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java -jar /app/${SERVICE}.jar"]

# ---------------------------------------------------------------------------------------------- map-server
FROM ${JRE_IMAGE} AS map-server
RUN command -v curl >/dev/null 2>&1 || (apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*)
WORKDIR /app
COPY --from=build /out/integration-map-server.jar /app/integration-map-server.jar
# map-config/application.yml is mounted at /app/config/application.yml (Spring Boot reads ./config/).
ENV INTEGRATION_MAP_DATA_DIR=/data
VOLUME /data
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/integration-map-server.jar"]
