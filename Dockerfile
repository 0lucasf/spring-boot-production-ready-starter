# Reproducibility: base images are pinned by digest (Dependabot proposes
# digest updates weekly; CI must pass before merging) and the Maven build
# uses a fixed project.build.outputTimestamp. The one deliberate exception
# is `apk upgrade` in the runtime stage: the pinned Alpine base lags
# security fixes (busybox/openssl/sqlite HIGHs in Trivy), so OS packages
# are upgraded at build time. That trades bit-for-bit reproducibility of
# the OS layer for not shipping known-vulnerable packages; the jar itself
# is reproducible and the Trivy job fails on HIGH/CRITICAL.
FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build
WORKDIR /app
# unzip: without it the Maven Wrapper downloads the .tar.gz and the
# distributionSha256Sum (computed over the .zip) does not validate.
RUN apt-get update && apt-get install -y --no-install-recommends unzip \
    && rm -rf /var/lib/apt/lists/*
COPY . .
RUN ./mvnw -B -DskipTests package
# Runtime Alpine: the Ubuntu 21-jre base had glibc/shadow/pebble HIGHs in
# Trivy; the jar does not depend on glibc.
FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
WORKDIR /app
RUN apk upgrade --no-cache
COPY --from=build /app/target/*.jar app.jar
USER nobody
EXPOSE 8080
# Readiness includes the database; a 404/500/503 must not count as healthy.
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
