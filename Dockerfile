FROM eclipse-temurin:21-alpine

WORKDIR /app

# Копируем только собранный JAR файл
COPY target/diplomTransfers-1.0.0.jar app.jar

# Создаем директорию для логов
RUN mkdir -p /app/logs

EXPOSE 8080

CMD ["java", "-jar", "app.jar"]