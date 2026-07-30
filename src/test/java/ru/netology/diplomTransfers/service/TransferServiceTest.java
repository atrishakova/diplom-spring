package ru.netology.diplomTransfers.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.test.util.ReflectionTestUtils;
import ru.netology.diplomTransfers.exception.TransferException;
import ru.netology.diplomTransfers.logger.TransactionLogger;
import ru.netology.diplomTransfers.model.Amount;
import ru.netology.diplomTransfers.model.ConfirmRequest;
import ru.netology.diplomTransfers.model.TransferRequest;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    @Mock
    private TransactionLogger transactionLogger;

    @InjectMocks
    private TransferServiceImpl transferService;

    private TransferRequest validRequest;

    @BeforeEach
    void setUp() throws Exception {
        ReflectionTestUtils.setField(transferService, "commissionRate", 0.01);
        ReflectionTestUtils.setField(transferService, "minCommission", 10.0);
        ReflectionTestUtils.setField(transferService, "dateFormat", "yyyy-MM-dd HH:mm:ss");
        ReflectionTestUtils.setField(transferService, "supportedCurrencies", "RUR,RUB");
        ReflectionTestUtils.setField(transferService, "codeExpirationMinutes", 5);

        String testProperties =
                "card.1234567891234567=100000.0\n" +
                        "card.1234567812345678=50000.0\n" +
                        "card.1111222233334444=150000.0\n" +
                        "card.5555666677778888=75000.0\n";

        Resource resource = new ByteArrayResource(testProperties.getBytes());
        ReflectionTestUtils.setField(transferService, "cardsPropertiesFile", resource);

        transferService.init();

        validRequest = new TransferRequest();
        validRequest.setCardFromNumber("1234567891234567");
        validRequest.setCardFromValidTill("12/27");
        validRequest.setCardFromCVV("000");
        validRequest.setCardToNumber("1234567812345678");
        validRequest.setAmount(new Amount(6900, "RUR"));
    }

    @Test
    void createTransfer_Success() {
        String operationId = transferService.createTransfer(validRequest);
        assertNotNull(operationId);
        assertTrue(operationId.startsWith("op_"));
        verify(transactionLogger, times(1)).log(anyString());
    }

    @Test
    void createTransfer_InvalidCardNumber() {
        validRequest.setCardFromNumber("123456789123456");
        assertThrows(TransferException.class,
                () -> transferService.createTransfer(validRequest));
    }

    @Test
    void createTransfer_InvalidCVV() {
        validRequest.setCardFromCVV("00");
        assertThrows(TransferException.class,
                () -> transferService.createTransfer(validRequest));
    }

    @Test
    void createTransfer_ExpiredCard() {
        validRequest.setCardFromValidTill("12/20");
        assertThrows(TransferException.class,
                () -> transferService.createTransfer(validRequest));
    }

    @Test
    void createTransfer_SameCard() {
        validRequest.setCardToNumber("1234567891234567");
        assertThrows(TransferException.class,
                () -> transferService.createTransfer(validRequest));
    }

    @Test
    void createTransfer_CardNotFound() {
        validRequest.setCardFromNumber("9999999999999999");
        assertThrows(TransferException.class,
                () -> transferService.createTransfer(validRequest));
    }

    @Test
    void createTransfer_InsufficientFunds() {
        validRequest.setAmount(new Amount(200000, "RUR"));
        assertThrows(TransferException.class,
                () -> transferService.createTransfer(validRequest));
    }

    @Test
    void createTransfer_InvalidCurrency() {
        validRequest.setAmount(new Amount(1000, "USD"));
        assertThrows(TransferException.class,
                () -> transferService.createTransfer(validRequest));
    }

    @Test
    void createTransfer_ZeroAmount() {
        validRequest.setAmount(new Amount(0, "RUR"));
        assertThrows(TransferException.class,
                () -> transferService.createTransfer(validRequest));
    }

    @Test
    void createTransfer_NegativeAmount() {
        validRequest.setAmount(new Amount(-100, "RUR"));
        assertThrows(TransferException.class,
                () -> transferService.createTransfer(validRequest));
    }

    @Test
    void confirmOperation_Success() throws Exception {
        String operationId = transferService.createTransfer(validRequest);
        assertNotNull(operationId);

        String confirmationCode = getConfirmationCode(operationId);
        assertNotNull(confirmationCode);

        ConfirmRequest confirmRequest = new ConfirmRequest(operationId, confirmationCode);
        String result = transferService.confirmOperation(confirmRequest);

        assertNotNull(result);
        assertEquals(operationId, result);
        verify(transactionLogger, atLeast(1)).log(anyString());
    }

    @Test
    void confirmOperation_InvalidCode() {
        String operationId = transferService.createTransfer(validRequest);
        ConfirmRequest confirmRequest = new ConfirmRequest(operationId, "9999");

        assertThrows(TransferException.class,
                () -> transferService.confirmOperation(confirmRequest));
    }

    @Test
    void confirmOperation_NotFound() {
        ConfirmRequest confirmRequest = new ConfirmRequest("op_notfound", "0000");
        assertThrows(TransferException.class,
                () -> transferService.confirmOperation(confirmRequest));
    }

    @Test
    void confirmOperation_EmptyCode() {
        String operationId = transferService.createTransfer(validRequest);
        ConfirmRequest confirmRequest = new ConfirmRequest(operationId, "");

        assertThrows(TransferException.class,
                () -> transferService.confirmOperation(confirmRequest));
    }

    @Test
    void confirmOperation_NullCode() {
        String operationId = transferService.createTransfer(validRequest);
        ConfirmRequest confirmRequest = new ConfirmRequest(operationId, null);

        assertThrows(TransferException.class,
                () -> transferService.confirmOperation(confirmRequest));
    }

    @Test
    void confirmOperation_ExpiredCode() throws Exception {
        String operationId = transferService.createTransfer(validRequest);
        assertNotNull(operationId);

        setOperationTimestamp(operationId, LocalDateTime.now().minusMinutes(6));

        ConfirmRequest confirmRequest = new ConfirmRequest(operationId, "0000");
        assertThrows(TransferException.class,
                () -> transferService.confirmOperation(confirmRequest));
    }

    @Test
    void confirmOperation_AlreadyConfirmed() {
        String operationId = transferService.createTransfer(validRequest);
        String confirmationCode = getConfirmationCode(operationId);

        ConfirmRequest confirmRequest = new ConfirmRequest(operationId, confirmationCode);
        transferService.confirmOperation(confirmRequest);

        assertThrows(TransferException.class,
                () -> transferService.confirmOperation(confirmRequest));
    }

    @Test
    void testCommissionCalculation() throws Exception {
        validRequest.setAmount(new Amount(500, "RUR"));
        String operationId = transferService.createTransfer(validRequest);

        String confirmationCode = getConfirmationCode(operationId);
        ConfirmRequest confirmRequest = new ConfirmRequest(operationId, confirmationCode);
        transferService.confirmOperation(confirmRequest);

        BigDecimal fromBalance = getCardBalance("1234567891234567");
        BigDecimal expected = new BigDecimal("99490");
        assertEquals(0, expected.compareTo(fromBalance),
                "Expected: " + expected + ", Actual: " + fromBalance);
    }

    @Test
    void testLargeAmountCommission() throws Exception {
        validRequest.setAmount(new Amount(10000, "RUR"));
        String operationId = transferService.createTransfer(validRequest);

        String confirmationCode = getConfirmationCode(operationId);
        ConfirmRequest confirmRequest = new ConfirmRequest(operationId, confirmationCode);
        transferService.confirmOperation(confirmRequest);

        BigDecimal fromBalance = getCardBalance("1234567891234567");
        BigDecimal expected = new BigDecimal("89900");

        BigDecimal tolerance = new BigDecimal("0.01");
        BigDecimal difference = fromBalance.subtract(expected).abs();
        assertTrue(difference.compareTo(tolerance) <= 0,
                "Expected: " + expected + ", Actual: " + fromBalance + ", Diff: " + difference);
    }

    @Test
    void testConcurrentTransfers() throws Exception {
        int threadCount = 10;
        Thread[] threads = new Thread[threadCount];
        Exception[] exceptions = new Exception[threadCount];

        for (int i = 0; i < threadCount; i++) {
            final int index = i;
            threads[i] = new Thread(() -> {
                try {
                    TransferRequest request = new TransferRequest();
                    request.setCardFromNumber("1234567891234567");
                    request.setCardFromValidTill("12/27");
                    request.setCardFromCVV("000");
                    request.setCardToNumber("1234567812345678");
                    request.setAmount(new Amount(100, "RUR"));

                    String opId = transferService.createTransfer(request);
                    String code = getConfirmationCode(opId);
                    transferService.confirmOperation(new ConfirmRequest(opId, code));
                } catch (Exception e) {
                    exceptions[index] = e;
                }
            });
            threads[i].start();
        }

        for (Thread thread : threads) {
            thread.join();
        }

        for (Exception e : exceptions) {
            assertNull(e, "Concurrent operation failed: " + (e != null ? e.getMessage() : ""));
        }

        BigDecimal finalBalance = getCardBalance("1234567891234567");

        BigDecimal expected = new BigDecimal("98900");
        assertEquals(0, expected.compareTo(finalBalance),
                "Expected: " + expected + ", Actual: " + finalBalance);
    }

    @SuppressWarnings("unchecked")
    private String getConfirmationCode(String operationId) {
        try {
            Field field = transferService.getClass().getDeclaredField("confirmationCodes");
            field.setAccessible(true);
            Map<String, String> codes = (Map<String, String>) field.get(transferService);
            return codes.get(operationId);
        } catch (Exception e) {
            fail("Could not get confirmation code: " + e.getMessage());
            return null;
        }
    }

    private void setOperationTimestamp(String operationId, LocalDateTime timestamp) {
        try {
            Field field = transferService.getClass().getDeclaredField("operationTimestamps");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, LocalDateTime> timestamps = (Map<String, LocalDateTime>) field.get(transferService);
            timestamps.put(operationId, timestamp);
        } catch (Exception e) {
            fail("Could not set timestamp: " + e.getMessage());
        }
    }

    private BigDecimal getCardBalance(String cardNumber) {
        try {
            Field field = transferService.getClass().getDeclaredField("cardBalances");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, BigDecimal> balances = (Map<String, BigDecimal>) field.get(transferService);
            return balances.get(cardNumber);
        } catch (Exception e) {
            fail("Could not get card balance: " + e.getMessage());
            return BigDecimal.ZERO;
        }
    }
}