#!/bin/bash

echo "========================================="
echo "    ТЕСТИРОВАНИЕ СЕРВИСА ПЕРЕВОДОВ"
echo "========================================="

# Проверка контейнера
if ! docker ps | grep -q money-transfer; then
    echo "❌ Контейнер money-transfer не запущен!"
    exit 1
fi

echo -e "\n=== 1. Создание перевода (50 RUB) ==="
RESPONSE=$(curl -s -X POST http://localhost:8080/transfer/transfer \
  -H "Content-Type: application/json" \
  -d '{
    "cardFromNumber": "1234567891234567",
    "cardToNumber": "1111222233334444",
    "cardFromCVV": "000",
    "cardFromValidTill": "12/27",
    "amount": {
      "currency": "RUR",
      "value": 50
    }
  }')

echo "Ответ: $RESPONSE"

OPERATION_ID=$(echo "$RESPONSE" | grep -o '"operationId":"[^"]*"' | cut -d'"' -f4)
echo "✅ Operation ID: $OPERATION_ID"

echo -e "\n=== 2. Получение кода ==="
echo "Смотрим логи:"
docker logs money-transfer | grep "code:" | tail -3

echo ""
read -p "Введите код подтверждения из логов (4 цифры): " CODE

if [ -z "$CODE" ]; then
    echo "❌ Код не введен!"
    exit 1
fi

echo -e "\n=== 3. Подтверждение ==="
CONFIRM_RESPONSE=$(curl -s -X POST http://localhost:8080/transfer/confirmOperation \
  -H "Content-Type: application/json" \
  -d "{
    \"operationId\": \"$OPERATION_ID\",
    \"code\": \"$CODE\"
  }")

echo "Ответ: $CONFIRM_RESPONSE"

if echo "$CONFIRM_RESPONSE" | grep -q "operationId"; then
    echo "✅ Успешно!"
else
    echo "❌ Ошибка!"
fi

echo -e "\n=== 4. Логи ==="
docker logs money-transfer | grep -E "С карты|PENDING|SUCCESS" | tail -3

echo -e "\n========================================="
echo "    ГОТОВО!"
echo "========================================="