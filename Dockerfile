# ---------- 1) 빌드 ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
RUN mvn -B -q -DskipTests package

# ---------- 2) 실행 (최소 권한) ----------
FROM eclipse-temurin:17-jre
RUN useradd --system --uid 10001 --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY --from=build /src/target/main_fulfillment.war /app/app.war
USER 10001
EXPOSE 8000
# 무료 VM 메모리에 맞춰 힙 상한을 환경변수(JAVA_OPTS)로 조절. OOM 시 컨테이너를 종료해 재시작되도록 함.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
ENTRYPOINT ["java", "-jar", "/app/app.war"]
