FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/JavaTask1Library-1.0-SNAPSHOT.jar app.jar
ENV LANG=C.UTF-8
USER 10001:10001
ENTRYPOINT ["java", "-jar", "app.jar"]
