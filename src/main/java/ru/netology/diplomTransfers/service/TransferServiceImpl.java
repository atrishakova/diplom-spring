package ru.netology.diplomTransfers.service;

import jakarta.annotation.PostConstruct;
import org.springframework.core.io.Resource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ru.netology.diplomTransfers.exception.TransferException;
import ru.netology.diplomTransfers.logger.TransactionLogger;
import ru.netology.diplomTransfers.model.ConfirmRequest;
import ru.netology.diplomTransfers.model.TransferRequest;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransferServiceImpl implements TransferService {
    private final TransactionLogger transactionLogger;

    // Хранилище балансов карт
    private final Map<String, Double> cardBalances = new ConcurrentHashMap<>();

    // Хранилище временных данных операций
    private final Map<String, TransferRequest> pendingOperations = new ConcurrentHashMap<>();
    private final Map<String, String> confirmationCodes = new ConcurrentHashMap<>();

    private static final double COMMISSION_RATE = 0.01;
    private static final double MIN_COMMISSION = 10.0;
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Value("classpath:cards.properties")
    private Resource cardsPropertiesFile;

    @PostConstruct
    public void init() {
        loadCardBalances();
        log.info("Loaded {} cards from properties file", cardBalances.size());
    }

    private void loadCardBalances() {
        try (InputStream input = cardsPropertiesFile.getInputStream()) {
            Properties props = new Properties();
            props.load(input);

            for (String key : props.stringPropertyNames()) {
                if (key.startsWith("card.")) {
                    String cardNumber = key.substring(5);
                    String balanceStr = props.getProperty(key);
                    try {
                        double balance = Double.parseDouble(balanceStr);
                        cardBalances.put(cardNumber, balance);
                        log.debug("Loaded card: {} with balance: {}", maskCard(cardNumber), balance);
                    } catch (NumberFormatException e) {
                        log.warn("Invalid balance format for card {}: {}", cardNumber, balanceStr);
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to load card balances: {}", e.getMessage());
        }
    }


    @Override
    public String createTransfer(TransferRequest request) {
        log.info("Processing transfer from {} to {}",
                maskCard(request.getCardFromNumber()),
                maskCard(request.getCardToNumber()));

        // 1. Валидация карты отправителя
        validateCardNumber(request.getCardFromNumber());

        // 2. Валидация карты получателя
        validateCardNumber(request.getCardToNumber());

        // 3. Проверка, что карты разные
        if (request.getCardFromNumber().equals(request.getCardToNumber())) {
            throw new TransferException("Cannot transfer to the same card", 400);
        }

        // 4. Валидация срока действия
        validateCardExpiry(request.getCardFromValidTill());

        // 5. Валидация CVV
        validateCardCVV(request.getCardFromCVV());

        // 6. Проверка суммы
        if (request.getAmount().getValue() <= 0) {
            throw new TransferException("Amount must be greater than 0", 400);
        }

        // 7. Проверка валюты
        String currency = request.getAmount().getCurrency();
        if ((!"RUR".equals(currency) && !"RUB".equals(currency))) {
            throw new TransferException("Unsupported currency. Only RUR and RUB are supported", 400);
        }

        // 8. Проверка баланса
        double amount = request.getAmount().getValue();
        double commission = Math.max(amount * COMMISSION_RATE, MIN_COMMISSION);
        double totalAmount = amount + commission;

        Double balance = cardBalances.get(request.getCardFromNumber());
        if (balance == null) {
            throw new TransferException("Card not found", 404);
        }
        if (balance < totalAmount) {
            throw new TransferException(String.format(
                    "Insufficient funds. Required: %.2f, Available: %.2f",
                    totalAmount, balance), 400);
        }

        // 9. Генерация ID операции и кода подтверждения
        String operationId = "op_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String confirmationCode = String.format("%04d", (int) (Math.random() * 10000));

        // 10. Сохранение операции
        pendingOperations.put(operationId, request);
        confirmationCodes.put(operationId, confirmationCode);

        // 11. Логирование
        logTransaction(request, amount, commission, "PENDING", operationId);

        // В реальном приложении здесь была бы отправка SMS/email
        log.info("Operation created: {} with code: {}", operationId, confirmationCode);

        return operationId;
    }

    @Override
    public String confirmOperation(ConfirmRequest request) {
        String operationId = request.getOperationId();
        String code = request.getCode();

        log.info("Confirming operation: {}", operationId);

        // 1. Проверка существования операции
        if (!pendingOperations.containsKey(operationId)) {
            throw new TransferException("Operation not found or already processed", 404);
        }

        // 2. Проверка кода подтверждения
        if (!confirmationCodes.containsKey(operationId)) {
            throw new TransferException("Confirmation code expired", 400);
        }

        String expectedCode = confirmationCodes.get(operationId);
        if (!expectedCode.equals(code)) {
            log.warn("Invalid confirmation code for operation {}. Expected: {}, Got: {}",
                    operationId, expectedCode, code);
            throw new TransferException("Invalid confirmation code", 400);
        }

        TransferRequest transferRequest = pendingOperations.get(operationId);

        try {
            // 3. Выполнение перевода
            executeTransfer(transferRequest);

            // 4. Очистка временных данных
            pendingOperations.remove(operationId);
            confirmationCodes.remove(operationId);

            log.info("Transfer confirmed successfully: {}", operationId);

            return operationId;
        } catch (Exception e) {
            double amount = transferRequest.getAmount().getValue();
            double commission = Math.max(amount * COMMISSION_RATE, MIN_COMMISSION);
            logTransaction(transferRequest, amount, commission, "FAILED: " + e.getMessage(), operationId);

            // Очищаем данные даже при ошибке
            pendingOperations.remove(operationId);
            confirmationCodes.remove(operationId);

            throw new TransferException("Transfer failed: " + e.getMessage(), 500);
        }
    }

    private void validateCardNumber(String cardNumber) {
        if (cardNumber == null || cardNumber.isEmpty()) {
            throw new TransferException("Card number is required", 400);
        }
        if (!cardNumber.matches("\\d{16}")) {
            throw new TransferException("Card number must be 16 digits", 400);
        }

        // Проверка, что карта существует в системе
        if (!cardBalances.containsKey(cardNumber)) {
            throw new TransferException("Card not found", 404);
        }
    }

    private void validateCardExpiry(String validTill) {
        if (validTill == null || validTill.isEmpty()) {
            throw new TransferException("Expiration date is required", 400);
        }

        if (!validTill.matches("\\d{2}/\\d{2}")) {
            throw new TransferException("Invalid date format. Use MM/YY", 400);
        }

        try {
            String[] parts = validTill.split("/");
            int month = Integer.parseInt(parts[0]);
            int year = Integer.parseInt(parts[1]) + 2000;

            if (month < 1 || month > 12) {
                throw new TransferException("Invalid month", 400);
            }

            YearMonth cardDate = YearMonth.of(year, month);
            YearMonth currentDate = YearMonth.now();

            if (cardDate.isBefore(currentDate)) {
                throw new TransferException("Card has expired", 400);
            }
        } catch (NumberFormatException e) {
            throw new TransferException("Invalid expiration date", 400);
        }
    }

    private void validateCardCVV(String cvv) {
        if (cvv == null || cvv.isEmpty()) {
            throw new TransferException("CVV is required", 400);
        }
        if (!cvv.matches("\\d{3}")) {
            throw new TransferException("CVV must be 3 digits", 400);
        }
    }

    private String maskCard(String cardNumber) {
        if (cardNumber == null || cardNumber.length() < 8) {
            return cardNumber;
        }
        return cardNumber.substring(0, 4) + "****" + cardNumber.substring(cardNumber.length() - 4);
    }

    private void executeTransfer(TransferRequest request) {
        double amount = request.getAmount().getValue();
        double commission = Math.max(amount * COMMISSION_RATE, MIN_COMMISSION);
        double totalAmount = amount + commission;

        String fromCard = request.getCardFromNumber();
        String toCard = request.getCardToNumber();

        // Получаем текущие балансы
        Double fromBalance = cardBalances.get(fromCard);
        Double toBalance = cardBalances.get(toCard);

        if (fromBalance == null || toBalance == null) {
            throw new TransferException("Card not found", 404);
        }

        // Повторная проверка баланса
        if (fromBalance < totalAmount) {
            throw new TransferException("Insufficient funds", 400);
        }

        // Обновление балансов
        double newFromBalance = fromBalance - totalAmount;
        double newToBalance = toBalance + amount;

        cardBalances.put(fromCard, newFromBalance);
        cardBalances.put(toCard, newToBalance);

        log.debug("Balances updated: {} -> {}, {} -> {}",
                maskCard(fromCard), newFromBalance,
                maskCard(toCard), newToBalance);

        // Логирование успешного перевода
        logTransaction(request, amount, commission, "SUCCESS",
                "TRANSFER_" + System.currentTimeMillis());
    }

    private void logTransaction(TransferRequest request, double amount,
                                double commission, String status, String operationId) {
        String logEntry = String.format(
                "%s | С карты: %s на карту: %s | Сумма: %.2f %s | Комиссия: %.2f %s | Статус: %s | ID: %s",
                LocalDateTime.now().format(DATE_FORMATTER),
                maskCard(request.getCardFromNumber()),
                maskCard(request.getCardToNumber()),
                amount,
                request.getAmount().getCurrency(),
                commission,
                request.getAmount().getCurrency(),
                status,
                operationId
        );

        transactionLogger.log(logEntry);
    }

    // Временный метод для тестов
    public String getConfirmationCode(String operationId) {
        return confirmationCodes.get(operationId);
    }
}
