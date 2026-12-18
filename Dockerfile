FROM eclipse-temurin:8-jdk-jammy AS build

WORKDIR /workspace

COPY mvnw ./
COPY .mvn ./.mvn
COPY pom.xml ./

RUN chmod +x mvnw \
    && ./mvnw -B -q -DskipTests dependency:go-offline

COPY src ./src

RUN ./mvnw -B -q -DskipTests package

FROM eclipse-temurin:8-jre-jammy

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system coffee \
    && useradd --system --gid coffee --home-dir /app --shell /usr/sbin/nologin coffee \
    && mkdir -p /app/data \
    && chown -R coffee:coffee /app

WORKDIR /app

COPY --from=build /workspace/target/coffee-shop-backend-1.0.0.jar /app/app.jar

USER coffee

ENV JAVA_OPTS=""
ENV SERVER_PORT=8080

EXPOSE 8080

HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=6 \
    CMD curl -fsS "http://127.0.0.1:${SERVER_PORT}/actuator/health" || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
