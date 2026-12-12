FROM maven:3.9-eclipse-temurin-25 AS dependencies
WORKDIR /build
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies -DincludeScope=runtime -DoutputDirectory=/opt/app/lib

FROM dependencies AS build
COPY src/main src/main
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp compile

FROM eclipse-temurin:25-jre-noble
WORKDIR /opt/app
COPY --from=build /opt/app/lib lib
COPY --from=build /build/target/classes classes
USER 10001:10001
EXPOSE 8090
ENTRYPOINT ["java","-Djava.awt.headless=true","-Duser.timezone=Asia/Ho_Chi_Minh","-XX:MaxRAMPercentage=70","-cp","classes:lib/*","com.bluemoon.web.WebApp"]
