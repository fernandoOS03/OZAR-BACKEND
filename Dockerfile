# Etapa 1: Compilación
FROM maven:3.9.9-eclipse-temurin-21-alpine AS build
WORKDIR /app

# Capa de dependencias cacheada para acelerar compilaciones (M-21)
COPY pom.xml .
RUN mvn -B dependency:go-offline

# Código fuente y compilación del artefacto
COPY src ./src
RUN mvn -B package -DskipTests

# Etapa 2: Ejecución
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Crear usuario y grupo sin privilegios para ejecución segura (M-21)
RUN addgroup -S app && adduser -S app -G app

# Copiamos solo el archivo jar compilado asignando propiedad al usuario app
COPY --from=build --chown=app:app /app/target/*.jar app.jar

# Configuración de puerto y variables por defecto alineadas con docker-compose (M-21)
ENV SERVER_PORT=8081
EXPOSE 8081

# Healthcheck nativo del contenedor
HEALTHCHECK --interval=30s --timeout=10s --retries=3 --start-period=60s \
  CMD wget -qO- http://localhost:${SERVER_PORT:-8081}/api/v1/health || exit 1

# Ejecutar como usuario sin privilegios root
USER app

# ENTRYPOINT que evalúa JAVA_OPTS en tiempo de ejecución y ejecuta java como PID 1 (M-21)
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -XX:MaxRAMPercentage=72.0 -XX:+ExitOnOutOfMemoryError -jar app.jar"]
