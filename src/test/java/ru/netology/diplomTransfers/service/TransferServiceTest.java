package ru.netology.diplomTransfers.service;

import org.springframework.core.io.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import ru.netology.diplomTransfers.exception.TransferException;
import ru.netology.diplomTransfers.logger.TransactionLogger;
import ru.netology.diplomTransfers.model.Amount;
import ru.netology.diplomTransfers.model.ConfirmRequest;
import ru.netology.diplomTransfers.model.TransferRequest;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {
    @Mock
    private TransactionLogger transactionLogger;

    @Mock
    private Resource cardsPropertiesFile;

    @InjectMocks
    private TransferServiceImpl transferService;

    private TransferRequest validRequest;

    @BeforeEach
    void setUp() throws Exception {
        // Создаем тестовые данные для properties файла
        String testProperties =
                "card.1234567891234567=100000.0\n" +
                        "card.1234567812345678=50000.0\n";

        InputStream inputStream = new ByteArrayInputStream(testProperties.getBytes());
        when(cardsPropertiesFile.getInputStream()).thenReturn(inputStream);

        // Внедряем mock Resource в сервис
        ReflectionTestUtils.setField(transferService, "cardsPropertiesFile", cardsPropertiesFile);

        // Инициализируем сервис (загружаем балансы)
        transferService.init();

        // Создаем валидный запрос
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
    void confirmOperation_Success() {
        String operationId = transferService.createTransfer(validRequest);
        assertNotNull(operationId);

        String confirmationCode = transferService.getConfirmationCode(operationId);
        assertNotNull(confirmationCode);

        ConfirmRequest confirmRequest = new ConfirmRequest(operationId, confirmationCode);
        String result = transferService.confirmOperation(confirmRequest);

        assertNotNull(result);
        assertEquals(operationId, result);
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
}