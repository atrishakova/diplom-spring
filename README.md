# Transfer Service

## 📋 Содержание

- [Описание](#описание)
- [Технологии](#технологии)
- [Требования](#требования)
- [Установка и запуск](#установка-и-запуск)
- [API Endpoints](#api-endpoints)
- [Примеры запросов](#примеры-запросов)
- [Логирование](#логирование)
- [Тестирование](#тестирование)

## Описание

Сервис предоставляет REST-интерфейс для перевода денег с одной банковской карты на другую. Все операции логируются в файл с указанием даты, времени, карт, суммы, комиссии и результата операции.

### Функциональность

- ✅ Создание перевода между картами
- ✅ Подтверждение операции с кодом (2FA)
- ✅ Расчет комиссии (1%, минимум 10 RUB)
- ✅ Валидация данных карт (номер, срок, CVV)
- ✅ Логирование всех операций
- ✅ Docker контейнеризация

## Технологии

- **Java 21**
- **Spring Boot 3.3.5**
- **Maven**
- **Lombok**
- **Docker / Docker Compose**

## Требования

- Java 21+
- Maven 3.6+
- Docker (опционально)

## Установка и запуск

### 1. Сборка проекта

```bash
# Клонирование репозитория
git clone https://github.com/atrishakova/diplom-spring.git
cd diplomTransfers

# Сборка с Maven
mvn clean package -DskipTests
```

### 2. Запуск через Docker
```bash
# Сборка Docker образа
docker build -t diplomtransfers .

# Запуск контейнера
docker run -d --name money-transfer -p 8080:8080 diplomtransfers

# Проверка логов
docker logs money-transfer
```
### 3. Запуск через Docker Compose
```bash
# Сборка Docker образа
docker build -t diplomtransfers .

# Запуск контейнера
docker run -d --name money-transfer -p 8080:8080 diplomtransfers

# Проверка логов
docker logs money-transfer
```

### 4. Локальный запуск без Docker
```bash
mvn spring-boot:run
```

## API Endpoints

### POST /transfer/transfer

Создание перевода с карты на карту.

#### Запрос:
```json
{
  "cardFromNumber": "1234567891234567",
  "cardFromValidTill": "12/27",
  "cardFromCVV": "000",
  "cardToNumber": "1111222233334444",
  "amount": {
    "value": 50000,
    "currency": "RUR"
  }
}
```

#### Ответ:
```json
{
  "operationId": "op_abc123def456"
}
```

### POST /transfer/confirmOperation

Подтверждение операции с кодом.

#### Запрос:
```json
{
  "operationId": "op_abc123def456",
  "code": "0904"
}
```

#### Ответ:
```json
{
  "operationId": "op_abc123def456"
}
```

## Примеры запросов

### Создание перевода (cURL)
```bash
curl -X POST http://localhost:8080/transfer/transfer \
  -H "Content-Type: application/json" \
  -d '{
    "cardFromNumber": "1234567891234567",
    "cardToNumber": "1111222233334444",
    "cardFromCVV": "000",
    "cardFromValidTill": "12/27",
    "amount": {
      "currency": "RUR",
      "value": 50000
    }
  }'
```

### Подтверждение перевода (cURL)
```bash
curl -X POST http://localhost:8080/transfer/confirmOperation \
  -H "Content-Type": application/json" \
  -d '{
    "operationId": "op_abc123def456",
    "code": "0904"
  }'
```

## Логирование
Все операции записываются в файл logs/transactions.log в формате:
```text
2026-07-25 18:56:02 | С карты: 1234****4567 на карту: 1111****4444 | Сумма: 50000.00 RUR | Комиссия: 500.00 RUR | Статус: PENDING | ID: op_3791385f2852
2026-07-25 18:56:56 | С карты: 1234****4567 на карту: 1111****4444 | Сумма: 50000.00 RUR | Комиссия: 500.00 RUR | Статус: SUCCESS | ID: TRANSFER_1785005816842
```

### Просмотр логов
```bash
# В контейнере
docker exec money-transfer cat /app/logs/transactions.log

# Копировать на хост
docker cp money-transfer:/app/logs/transactions.log ./transactions.log

# Локально
cat logs/transactions.log
```

## Тестирование
### Карты для тестирования
| Номер карты | CVV | Срок | Баланс |
|-------------|-----|------|--------|
| `1234567891234567` | `000` | `12/27` | 100,000.00 ₽ |
| `1234567812345678` | `000` | `12/27` | 50,000.00 ₽  |
| `1111222233334444` | `000` | `12/27` | 150,000.00 ₽ |
| `5555666677778888` | `000` | `12/27` | 75,000.00 ₽  |

### Получение кода подтверждения
Код подтверждения генерируется автоматически и выводится в логи:
```bash
docker logs money-transfer | grep "code:" | tail -1
```

### Решение проблем
| Ошибка | Решение                                                                   |
|-------------|---------------------------------------------------------------------------|
| `Insufficient funds` | `Уменьшите сумму перевода или проверьте баланс карты в cards.properties.` |
| `Card not found` | `Проверить, что номер карты добавлен в файл cards.properties.`            |
| `Invalid confirmation code` | `Используется некорректный код подтверждения.`                            |

