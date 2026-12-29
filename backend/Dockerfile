FROM eclipse-temurin:21-jdk-jammy AS build

WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

RUN chmod +x mvnw

COPY src/ src/

RUN ./mvnw -B -DskipTests package


FROM eclipse-temurin:21-jre-jammy AS runtime

WORKDIR /app

RUN useradd --system --uid 10001 appuser

COPY --from=build /workspace/target/*.jar /app/app.jar

USER appuser

EXPOSE 10000

ENTRYPOINT ["sh", "-c", "exec java -XX:MaxRAMPercentage=60.0 -XX:InitialRAMPercentage=20.0 -XX:+UseSerialGC -Duser.timezone=Asia/Kolkata -jar /app/app.jar --server.port=${PORT:-10000}"]