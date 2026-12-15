FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src src
RUN mvn -q package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75" \
    RADAR_HOME=/app/home
RUN mkdir -p /app/home && chown 10001:10001 /app/home
COPY --from=build /app/target/*.jar app.jar
COPY --chown=10001:10001 empresas-*.txt /app/home/
USER 10001
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
