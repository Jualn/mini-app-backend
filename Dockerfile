# Local deployment verification; production retains its immutable release packaging.
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN groupadd -r spring && useradd -r -g spring spring && \
    mkdir -p /app/uploads /app/logs && chown -R spring:spring /app
COPY --chown=spring:spring target/app.jar /app/app.jar
USER spring:spring
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
