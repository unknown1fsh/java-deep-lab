# Deploy image (#37): frontend and backend in one jar, one origin, one dyno.
# Built by Heroku from heroku.yml and by CI (the "Deploy image" job); local development needs no Docker.
# Build context: the repository root.

# 1. Frontend: the Vite build that ends up as classpath:/static/ in the jar.
FROM node:24-alpine AS frontend
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
# The Vite manifest and the bundle report are build artifacts, not something to serve.
RUN npm run build && rm -rf dist/.vite dist/bundle-report.html

# 2. Backend: the Spring Boot jar with the frontend inside.
FROM eclipse-temurin:25-jdk AS backend
WORKDIR /workspace
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q -ntp dependency:go-offline
COPY backend/src src
COPY --from=frontend /frontend/dist src/main/resources/static
RUN ./mvnw -B -q -ntp -DskipTests package && cp target/java-deep-lab-backend-*.jar app.jar

# 3. Runtime: JRE only, unprivileged user.
FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 deeplab
WORKDIR /app
COPY --from=backend /workspace/app.jar app.jar
USER deeplab
# Sized for a 512 MB dyno with a fixed 256 MB heap: on Heroku a RAM percentage overshot the quota (R14), and the
# fixed heap measured 362 MB idle and 381 MB after the live smoke. The rest is metaspace, code cache and stacks.
# Serial GC has the smallest footprint on one or two cores; exit on OOM so the platform restarts a clean JVM.
ENV JAVA_TOOL_OPTIONS="-Xmx256m -XX:+UseSerialGC -Xss512k -XX:ReservedCodeCacheSize=48m -XX:MaxMetaspaceSize=160m -XX:+ExitOnOutOfMemoryError"
ENV SPRING_PROFILES_ACTIVE=public-demo
# Heroku sets PORT; application.yml reads it (8080 when unset).
EXPOSE 8080
CMD ["java", "-jar", "/app/app.jar"]
