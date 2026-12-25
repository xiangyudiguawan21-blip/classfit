# Stage 1: Build Spring Boot 3.2.0 executable JAR (requires ./backend from branch zrf)
FROM maven:3.9.9-eclipse-temurin-17 AS builder
WORKDIR /build

COPY docker/maven-settings.xml /root/.m2/settings.xml
COPY backend/pom.xml ./pom.xml
COPY backend/classfit-common/pom.xml ./classfit-common/pom.xml
COPY backend/classfit-pojo/pom.xml ./classfit-pojo/pom.xml
COPY backend/classfit-server/pom.xml ./classfit-server/pom.xml
RUN mvn -B -q dependency:go-offline || true

COPY backend/classfit-common ./classfit-common
COPY backend/classfit-pojo ./classfit-pojo
COPY backend/classfit-server ./classfit-server
RUN mvn -B -DskipTests clean package

# Stage 2: Lightweight JRE 17 runtime
FROM eclipse-temurin:17-jre
WORKDIR /app
ENV TZ=Asia/Shanghai
RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone \
    && mkdir -p /app/uploads

COPY --from=builder /build/classfit-server/target/classfit-server-*.jar /app/app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-Xms256m", "-Xmx512m", "-jar", "/app/app.jar"]
