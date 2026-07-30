package ru.netology.diplomTransfers.service;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import ru.netology.diplomTransfers.exception.TransferException;
import ru.netology.diplomTransfers.logger.TransactionLogger;
import ru.netology.diplomTransfers.model.ConfirmRequest;
import ru.netology.diplomTransfers.model.TransferRequest;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransferServiceImpl implements TransferService {
    private final TransactionLogger transactionLogger;

    private final Map<String, BigDecimal> cardBalances = new ConcurrentHashMap<>();
    private final Map<String, TransferRequest> pendingOperations = new ConcurrentHashMap<>();
    private final Map<String, String> confirmationCodes = new ConcurrentHashMap<>();
    private final Map<String, LocalDateTime> operationTimestamps = new ConcurrentHashMap<>();

    @Value("${transfer.commission.rate:0.01}")
    private double commissionRate;

    @Value("${transfer.commission.min:10.0}")
    private double minCommission;

    @Value("${transfer.log.date-format:yyyy-MM-dd HH:mm:ss}")
    private String dateFormat;

    @Value("${transfer.currency.supported:RUR,RUB}")
    private String supportedCurrencies;

    @Value("${transfer.confirmation-code.expiration-minutes:5}")
    private int codeExpirationMinutes;

    @Value("classpath:cards.properties")
    private Resource cardsPropertiesFile;

    private DateTimeFormatter dateFormatter;

    @PostConstruct
    public void init() {
        dateFormatter = DateTimeFormatter.ofPattern(dateFormat);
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
                        BigDecimal balance = new BigDecimal(balanceStr);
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

        // Валидация
        validateCard(request);

        // Проверка баланса и расчет комиссии
        BigDecimal amount = new BigDecimal(request.getAmount().getValue());
        BigDecimal commission = calculateCommission(amount);
        BigDecimal totalAmount = amount.add(commission);

        String fromCard = request.getCardFromNumber();

        // Получение баланса с блокировкой
        BigDecimal balance;
        synchronized (cardBalances) {
            balance = cardBalances.get(fromCard);
            if (balance == null) {
                throw new TransferException("Card not found", 404);
            }
            if (balance.compareTo(totalAmount) < 0) {
                throw new TransferException(String.format(
                        "Insufficient funds. Required: %s, Available: %s",
                        totalAmount, balance), 400);
            }
        }

        // Генерация ID операции и кода подтверждения
        String operationId = "op_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String confirmationCode = String.format("%04d", (int) (Math.random() * 10000));

        // Сохранение операции
        pendingOperations.put(operationId, request);
        confirmationCodes.put(operationId, confirmationCode);
        operationTimestamps.put(operationId, LocalDateTime.now());

        // Логирование
        logTransaction(request, amount.doubleValue(), commission.doubleValue(), "PENDING", operationId);
//        log.info("Operation created: {} with code: {}", operationId, confirmationCode);

        return operationId;
    }

    @Override
    public String confirmOperation(ConfirmRequest request) {
        String operationId = request.getOperationId();
        String code = request.getCode();

        log.info("Confirming operation: {}", operationId);

        // Проверка существования операции
        if (!pendingOperations.containsKey(operationId)) {
            throw new TransferException("Operation not found or already processed", 404);
        }

        // Проверка срока действия кода
        LocalDateTime createdAt = operationTimestamps.get(operationId);
        if (createdAt == null ||
                createdAt.plusMinutes(codeExpirationMinutes).isBefore(LocalDateTime.now())) {
            pendingOperations.remove(operationId);
            confirmationCodes.remove(operationId);
            operationTimestamps.remove(operationId);
            throw new TransferException("Confirmation code expired", 400);
        }

        // Проверка кода подтверждения
        String expectedCode = confirmationCodes.get(operationId);
        if (!expectedCode.equals(code)) {
            log.warn("Invalid confirmation code for operation {}", operationId);
            throw new TransferException("Invalid confirmation code", 400);
        }

        TransferRequest transferRequest = pendingOperations.get(operationId);

        try {
            // Выполнение перевода
            executeTransfer(transferRequest);

            pendingOperations.remove(operationId);
            confirmationCodes.remove(operationId);
            operationTimestamps.remove(operationId);

            log.info("Transfer confirmed successfully: {}", operationId);

            return operationId;
        } catch (Exception e) {
            BigDecimal amount = new BigDecimal(transferRequest.getAmount().getValue());
            BigDecimal commission = calculateCommission(amount);
            logTransaction(transferRequest, amount.doubleValue(), commission.doubleValue(),
                    "FAILED: " + e.getMessage(), operationId);

            pendingOperations.remove(operationId);
            confirmationCodes.remove(operationId);
            operationTimestamps.remove(operationId);

            throw new TransferException("Transfer failed: " + e.getMessage(), 500);
        }
    }

    private void validateCard(TransferRequest request) {
        String fromCard = request.getCardFromNumber();
        String toCard = request.getCardToNumber();
        String validTill = request.getCardFromValidTill();
        String cvv = request.getCardFromCVV();

        // Валидация номеров карт
        validateCardNumber(fromCard);
        validateCardNumber(toCard);

        // Проверка, что карты разные
        if (fromCard.equals(toCard)) {
            throw new TransferException("Cannot transfer to the same card", 400);
        }

        // Проверка, что карта существует
        if (!cardBalances.containsKey(fromCard) || !cardBalances.containsKey(toCard)) {
            throw new TransferException("Card not found", 404);
        }

        // Валидация срока действия
        validateCardExpiry(validTill);

        // Валидация CVV
        validateCardCVV(cvv);

        // Проверка суммы
        if (request.getAmount().getValue() <= 0) {
            throw new TransferException("Amount must be greater than 0", 400);
        }

        // Проверка валюты
        String currency = request.getAmount().getCurrency();
        if (currency == null || !supportedCurrencies.contains(currency)) {
            throw new TransferException("Unsupported currency. Supported: " + supportedCurrencies, 400);
        }
    }

    private void validateCardNumber(String cardNumber) {
        if (cardNumber == null || cardNumber.isEmpty()) {
            throw new TransferException("Card number is required", 400);
        }
        if (!cardNumber.matches("\\d{16}")) {
            throw new TransferException("Card number must be 16 digits", 400);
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

    private BigDecimal calculateCommission(BigDecimal amount) {
        BigDecimal commission = amount.multiply(new BigDecimal(commissionRate));
        BigDecimal minCommissionAmount = new BigDecimal(minCommission);
        return commission.max(minCommissionAmount);
    }

    private synchronized void executeTransfer(TransferRequest request) {
        BigDecimal amount = new BigDecimal(request.getAmount().getValue());
        BigDecimal commission = calculateCommission(amount);
        BigDecimal totalAmount = amount.add(commission);

        String fromCard = request.getCardFromNumber();
        String toCard = request.getCardToNumber();

        // Блокировка для атомарного обновления двух балансов
        synchronized (cardBalances) {
            BigDecimal fromBalance = cardBalances.get(fromCard);
            BigDecimal toBalance = cardBalances.get(toCard);

            if (fromBalance == null || toBalance == null) {
                throw new TransferException("Card not found", 404);
            }

            if (fromBalance.compareTo(totalAmount) < 0) {
                throw new TransferException("Insufficient funds", 400);
            }

            // Обновление балансов
            cardBalances.put(fromCard, fromBalance.subtract(totalAmount));
            cardBalances.put(toCard, toBalance.add(amount));
        }

        // Логирование успешного перевода с исходным operationId
        logTransaction(request, amount.doubleValue(), commission.doubleValue(),
                "SUCCESS", "TRANSFER_" + System.currentTimeMillis());
    }

    private void logTransaction(TransferRequest request, double amount,
                                double commission, String status, String operationId) {
        String logEntry = String.format(
                "%s | С карты: %s на карту: %s | Сумма: %.2f %s | Комиссия: %.2f %s | Статус: %s | ID: %s",
                LocalDateTime.now().format(dateFormatter),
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

    private String maskCard(String cardNumber) {
        if (cardNumber == null || cardNumber.length() < 8) {
            return cardNumber;
        }
        return cardNumber.substring(0, 4) + "****" + cardNumber.substring(cardNumber.length() - 4);
    }
}
