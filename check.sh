#!/bin/bash

echo "=== 1. Создание перевода ==="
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
echo $RESPONSE

OPERATION_ID=$(echo $RESPONSE | grep -o '"operationId":"[^"]*"' | cut -d'"' -f4)
echo "Operation ID: $OPERATION_ID"

echo -e "\n=== 2. Получение кода ==="
CODE=$(docker logs money-transfer 2>&1 | grep "code:" | tail -1 | sed -n 's/.*code: \([0-9]*\).*/\1/p')
echo "Confirmation code: $CODE"

echo -e "\n=== 3. Подтверждение перевода ==="
if [ -n "$CODE" ] && [ -n "$OPERATION_ID" ]; then
    curl -X POST http://localhost:8080/transfer/confirmOperation \
      -H "Content-Type: application/json" \
      -d "{
        \"operationId\": \"$OPERATION_ID\",
        \"code\": \"$CODE\"
      }"

    echo -e "\n\n=== 4. Логи транзакций ==="
    docker logs money-transfer | grep -E "PENDING|SUCCESS|FAILED" | tail -3
else
    echo "Error: Could not get operation ID or code"
fi


docker cp money-transfer:/app/logs/transactions.log ./transactions.log
cat transactions.log