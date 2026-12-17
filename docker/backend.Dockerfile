# Multi-stage build: JDK only in the build stage, JRE in the runtime stage.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q -DskipTests package && cp target/*.jar app.jar

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 deeplab
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER deeplab
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
