FROM gradle:8.7-jdk17 AS build
WORKDIR /workspace
COPY build.gradle.kts gradle.properties settings.gradle.kts ./
COPY src ./src
RUN gradle installDist --no-daemon

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/build/install/server /app/server
EXPOSE 8080
ENV PORT=8080
CMD ["/app/server/bin/server"]
