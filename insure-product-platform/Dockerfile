FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml ./
COPY insure-common/pom.xml insure-common/
COPY product-config-center/pom.xml product-config-center/
COPY insure-common/src insure-common/src
COPY product-config-center/src product-config-center/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -pl product-config-center -am verify

FROM eclipse-temurin:21-jre-alpine
ENV TZ=Asia/Shanghai \
    JAVA_TOOL_OPTIONS="-Duser.timezone=Asia/Shanghai -XX:InitialRAMPercentage=15 -XX:MaxRAMPercentage=70"
WORKDIR /app
COPY --from=build /src/product-config-center/target/product-config-center-*.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
