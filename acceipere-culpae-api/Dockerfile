# Production image for the API: Java 21, built from source, runs as a non-root user.
#   docker build -t accipere-api acceipere-culpae-api
# Configuration comes only from environment variables (see README "Run"); no secrets in the image.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline -DbuildVersion=prod
COPY src ./src
RUN mvn -q -B -DskipTests -DbuildVersion=prod package && cp target/acceipere-culpae-api-prod.jar /app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home api
COPY --from=build /app.jar /app/app.jar
USER api
EXPOSE 8080
# bash /dev/tcp: the JRE image has no curl or wget.
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=6 \
  CMD bash -c "exec 3<>/dev/tcp/127.0.0.1/8080 && printf 'GET /actuator/health HTTP/1.0\r\n\r\n' >&3 && grep -q UP <&3"
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
