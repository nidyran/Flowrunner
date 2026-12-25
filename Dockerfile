FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# Tests run in GitHub Actions; OpenRewrite would only edit files of this throwaway stage
RUN sh ./mvnw -B -q package -DskipTests -Drewrite.skip=true && cp target/flowrunner-*.jar app.jar

FROM eclipse-temurin:25-jre
RUN useradd --system --create-home flowrunner && mkdir /data && chown flowrunner /data
USER flowrunner
WORKDIR /app
COPY --from=build /build/app.jar app.jar
# Inside a container, the port is only reachable once it is published
ENV FLOWRUNNER_ADDRESS=0.0.0.0 FLOWRUNNER_STORAGE_DIRECTORY=/data
VOLUME /data
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
