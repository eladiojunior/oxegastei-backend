# Compilação: não exige Java nem Maven no servidor.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src/main src/main
RUN mvn -B -ntp package -Dmaven.test.skip=true

# Execução: somente o Java e a aplicação.
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
COPY --from=build /build/target/quarkus-app/ ./
USER app

# O fuso é necessário: parte das datas é gravada com o horário local da JVM.
ENV JAVA_TOOL_OPTIONS="-Duser.timezone=America/Sao_Paulo -XX:MaxRAMPercentage=70"

EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/q/health/live || exit 1

# A chave privada do JWT não faz parte da imagem; monte-a em /app/secrets/privateKey.pem.
ENTRYPOINT ["java", "-jar", "quarkus-run.jar"]
