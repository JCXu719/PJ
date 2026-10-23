FROM maven:3.9.9-eclipse-temurin-17 AS build

WORKDIR /workspace
COPY backend ./backend
RUN mvn -f backend/pom.xml -pl app -am package -DskipTests

FROM eclipse-temurin:17-jre

WORKDIR /app
COPY --from=build /workspace/backend/app/target/app-0.1.0-SNAPSHOT.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
