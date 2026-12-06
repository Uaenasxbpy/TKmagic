FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src

COPY pom.xml ./
COPY modules/insure-common/pom.xml modules/insure-common/
COPY modules/insure-product-config/pom.xml modules/insure-product-config/
COPY modules/insure-pricing-engine/pom.xml modules/insure-pricing-engine/
COPY modules/insure-order/pom.xml modules/insure-order/
COPY modules/insure-payment/pom.xml modules/insure-payment/
COPY apps/metainsure-app/pom.xml apps/metainsure-app/
COPY apps/metainsure-mock/pom.xml apps/metainsure-mock/

COPY modules/insure-common/src modules/insure-common/src
COPY modules/insure-product-config/src modules/insure-product-config/src
COPY modules/insure-pricing-engine/src modules/insure-pricing-engine/src
COPY modules/insure-order/src modules/insure-order/src
COPY modules/insure-payment/src modules/insure-payment/src
COPY apps/metainsure-app/src apps/metainsure-app/src
COPY apps/metainsure-mock/src apps/metainsure-mock/src

RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp verify

FROM eclipse-temurin:21-jre-alpine AS runtime
ENV TZ=Asia/Shanghai \
    JAVA_TOOL_OPTIONS="-Duser.timezone=Asia/Shanghai -XX:InitialRAMPercentage=15 -XX:MaxRAMPercentage=70"
WORKDIR /app
USER 10001:10001
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime AS mock
COPY --from=build /src/apps/metainsure-mock/target/metainsure-mock-*.jar app.jar
EXPOSE 8081

FROM runtime AS app
COPY --from=build /src/apps/metainsure-app/target/metainsure-app-*.jar app.jar
EXPOSE 8080
