FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /workspace
COPY pom.xml ./
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn clean package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S healing && adduser -S healing -G healing
WORKDIR /app
RUN mkdir -p /var/lib/healing/photos && chown -R healing:healing /var/lib/healing
COPY --from=build /workspace/target/*.jar app.jar
USER healing
EXPOSE 8080
VOLUME ["/var/lib/healing/photos"]
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
