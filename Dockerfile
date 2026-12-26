FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build
WORKDIR /app
# unzip: sem ele o Maven Wrapper baixa o .tar.gz e o distributionSha256Sum
# (calculado sobre o .zip) nao valida. Com unzip, baixa o .zip e valida.
RUN apt-get update && apt-get install -y --no-install-recommends unzip     && rm -rf /var/lib/apt/lists/*
COPY . .
RUN ./mvnw -B -DskipTests package
# Runtime Alpine: a base Ubuntu do 21-jre tinha HIGHs de glibc/shadow e do
# pebble (Go) no Trivy; o jar nao depende de glibc.
FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
WORKDIR /app
# Patches de seguranca do Alpine (busybox/openssl/sqlite HIGH no Trivy)
RUN apk upgrade --no-cache
COPY --from=build /app/target/*.jar app.jar
USER nobody
ENTRYPOINT ["java", "-jar", "app.jar"]
