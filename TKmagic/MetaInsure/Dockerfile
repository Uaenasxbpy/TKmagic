FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml ./
COPY insure-common/pom.xml insure-common/
COPY insure-engine-kernel/pom.xml insure-engine-kernel/
COPY insure-adaptor-bridge/pom.xml insure-adaptor-bridge/
COPY insure-payment-hub/pom.xml insure-payment-hub/
COPY insure-mock-downstream/pom.xml insure-mock-downstream/
COPY product-config-center/pom.xml product-config-center/
COPY insure-common/src insure-common/src
COPY insure-engine-kernel/src insure-engine-kernel/src
COPY insure-adaptor-bridge/src insure-adaptor-bridge/src
COPY insure-payment-hub/src insure-payment-hub/src
COPY insure-mock-downstream/src insure-mock-downstream/src
COPY product-config-center/src product-config-center/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp verify

FROM eclipse-temurin:21-jre-alpine AS runtime
ENV TZ=Asia/Shanghai \
    JAVA_TOOL_OPTIONS="-Duser.timezone=Asia/Shanghai -XX:InitialRAMPercentage=15 -XX:MaxRAMPercentage=70"
WORKDIR /app
USER 10001:10001
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime AS mock
COPY --from=build /src/insure-mock-downstream/target/insure-mock-downstream-*.jar app.jar
EXPOSE 8081

FROM runtime AS app
COPY --from=build /src/product-config-center/target/product-config-center-*.jar app.jar
EXPOSE 8080
