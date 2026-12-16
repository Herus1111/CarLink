# Builds the whole app in three steps (multi-stage build).
# Only the last step ends up in the final image: a Java 21 runtime and one jar.

# --- Step 1: build the React frontend with Node ---
FROM node:22-alpine AS frontend
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY frontend/ ./
RUN npm run build

# --- Step 2: build the Kotlin backend with Gradle and JDK 21 ---
FROM gradle:8.14-jdk21 AS backend
WORKDIR /app
COPY backend/ ./
# The built frontend becomes static files inside the Spring Boot jar
COPY --from=frontend /app/dist/ src/main/resources/static/
RUN --mount=type=cache,target=/home/gradle/.gradle gradle bootJar --no-daemon

# --- Step 3: run the jar with only a Java 21 runtime ---
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=backend /app/build/libs/carlink.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
