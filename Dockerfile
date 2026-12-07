# syntax=docker/dockerfile:1

# Create a stage for resolving and downloading build dependencies.
ARG VERSION="development-SNAPSHOT"
ARG RELEASE="dev"
FROM azul-zulu:21 AS deps
WORKDIR /build

# Copy the mvnw wrapper with executable permissions.
COPY --chmod=0755 mvnw mvnw
COPY .mvn/ .mvn/

# Download dependencies as a separate step to take advantage of Docker's caching.
# Leverage a cache mount to /root/.m2 so that subsequent builds don't have to
# re-download packages.
RUN --mount=type=bind,source=pom.xml,target=pom.xml \
    --mount=type=cache,target=/root/.m2 ./mvnw dependency:go-offline -DskipTests

# Create a stage for building the application based on the stage with downloaded dependencies.
FROM deps AS package
ARG VERSION
ARG RELEASE

WORKDIR /build

COPY ./.git .git/
COPY ./src src/
RUN --mount=type=bind,source=pom.xml,target=pom.xml \
    --mount=type=cache,target=/root/.m2 \
    ./mvnw package -DskipTests -Dbuild.number=${VERSION} -Dbuild.source=${RELEASE} && \
    mv target/mymoney-${VERSION}-${RELEASE}.jar target/app.jar && \
    echo "Creating a ${RELEASE} release as version ${VERSION}"

# Compile the container health probe. It is separate from the package stage so
# application source changes don't invalidate it.
FROM deps AS healthcheck
WORKDIR /build
COPY docker/HealthCheck.java .
RUN javac --release 21 -d /build/healthcheck HealthCheck.java

# if dev is passed as RELEASE argument then just extract
FROM package AS extract-dev
WORKDIR /build

# unpack the uber jar into it's components
RUN java -Djarmode=tools -jar target/app.jar extract --layers --destination target/extracted

# if prod is passed as RELEASE argument then extract and generate release.properties file
FROM package AS extract-prod
ARG VERSION
WORKDIR /build

# unpack the uber jar into it's components and set release properties
RUN mkdir -p BOOT-INF/classes && echo "release.version=${VERSION}" > ./BOOT-INF/classes/release.properties && \
    jar uf target/app.jar BOOT-INF/classes/release.properties && \
    java -Djarmode=tools -jar target/app.jar extract --layers --destination target/extracted

#Choose prod or dev layer
FROM extract-${RELEASE} AS pre-final

# Create the runtime image using a minimal base image
# and copy only necessary files from the builder image
FROM azul-zulu:21-jre-headless AS final

# UID/GID of the unprivileged user the application runs as.
# Override at build time to match the owner of your ledger files on the host.
ARG APP_UID=10001
ARG APP_GID=10001

# Create a system user with no login shell or home directory, plus the /data
# directory that holds the ledger files. The application saves by writing
# <file>.tmp next to the target and renaming it, so the user needs write access
# to the directory itself, not only the files in it.
RUN set -eux; \
    if command -v groupadd >/dev/null 2>&1; then \
        groupadd --system --gid "${APP_GID}" mymoney; \
        useradd --system --uid "${APP_UID}" --gid mymoney --no-create-home \
            --home-dir /nonexistent --shell /usr/sbin/nologin mymoney; \
    else \
        addgroup -S -g "${APP_GID}" mymoney; \
        adduser -S -D -H -u "${APP_UID}" -G mymoney -h /nonexistent -s /sbin/nologin mymoney; \
    fi; \
    mkdir -p /data; \
    chown mymoney:mymoney /data; \
    chmod 0750 /data

WORKDIR /application

# Application files stay owned by root, so the runtime user can read but not modify them.
COPY --from=pre-final build/target/extracted/application/ ./
COPY --from=pre-final build/target/extracted/dependencies/ ./
COPY --from=pre-final build/target/extracted/spring-boot-loader/ ./
COPY --from=pre-final build/target/extracted/snapshot-dependencies/ ./
COPY --from=healthcheck /build/healthcheck/ /application/healthcheck/

# Ledger, schedules and commodities files live here. Mount a host directory or a
# named volume, e.g. -v "$PWD/ledgers:/data" or -v mymoney-data:/data
VOLUME ["/data"]

# Relative file arguments (e.g. --ledger=myledger.ledger) resolve inside the volume.
WORKDIR /data

USER ${APP_UID}:${APP_GID}

EXPOSE 8081

# Probes the Spring Boot actuator health endpoint, which returns 503 when any
# health indicator is DOWN. If you change server.port or
# server.servlet.context-path, override HEALTHCHECK_URL to match.
# The probe JVM is kept small and quick to start so it doesn't compete with the app.
ENV HEALTHCHECK_URL="http://localhost:8081/mymoney/actuator/health"
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD ["java", "-Xmx16m", "-Xss512k", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Xshare:auto", \
         "-cp", "/application/healthcheck", "HealthCheck"]

ENTRYPOINT [ "java", "-jar", "/application/app.jar" ]
