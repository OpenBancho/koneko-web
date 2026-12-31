# syntax=docker/dockerfile:1.7

FROM eclipse-temurin:25-jdk AS build

WORKDIR /app

# Copy Gradle wrapper and build files first for better layer caching
COPY gradlew gradlew.bat ./
COPY gradle/ gradle/
COPY libs/ libs/
COPY build.gradle.kts ./
COPY settings.gradle* ./

RUN chmod +x gradlew

# Warm the Gradle cache
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon dependencies || true

# Copy sources
COPY src/ src/

# Build shaded JAR
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon shadowJar

FROM eclipse-temurin:25-jre

WORKDIR /app

RUN apt-get update && \
    DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
        netcat-openbsd \
    && rm -rf /var/lib/apt/lists/*

RUN mkdir -p logs plugins data .config

COPY --from=build /app/build/libs/koneko-web-shaded.jar ./koneko-web.jar

RUN groupadd --gid 10001 app && useradd --uid 10001 --gid app --home-dir /tmp --no-create-home --shell /usr/sbin/nologin app
COPY --chmod=755 docker-entrypoint.sh /docker-entrypoint.sh

ENV JAVA_OPTS=""
ENV JAVA_XMS=512m
ENV JAVA_XMX=2g

ENTRYPOINT ["/docker-entrypoint.sh"]
