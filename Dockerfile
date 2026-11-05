# Etapa 1: Compilación
FROM maven:3.9.9-eclipse-temurin-21-alpine AS build
WORKDIR /app

# Copiamos el pom.xml y el código fuente
COPY pom.xml .
COPY src ./src

# Compilamos el proyecto omitiendo los tests
RUN mvn clean package -DskipTests

# Etapa 2: Ejecución 
FROM eclipse-temurin:21-jre-alpine 
WORKDIR /app

# Copiamos solo el archivo jar compilado de la etapa anterior
COPY --from=build /app/target/*.jar app.jar

# Expone el puerto 8080
EXPOSE 8080

# Comando para ejecutar la aplicación optimizado para contenedores de 768MB
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=72.0", "-XX:+UseG1GC", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]

