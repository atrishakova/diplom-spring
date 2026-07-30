package ru.netology.diplomTransfers.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.netology.diplomTransfers.model.ConfirmRequest;
import ru.netology.diplomTransfers.model.OperationResponse;
import ru.netology.diplomTransfers.model.TransferRequest;
import ru.netology.diplomTransfers.service.TransferService;

@RestController
@RequestMapping("/transfer")
@RequiredArgsConstructor
@Slf4j
public class TransferController {
    private final TransferService transferService;

    @PostMapping("/transfer")
    public ResponseEntity<?> transfer(@RequestBody TransferRequest request) {
        log.info("Received transfer request: from {} to {}, amount: {} {}",
                maskCard(request.getCardFromNumber()),
                maskCard(request.getCardToNumber()),
                request.getAmount().getValue(),
                request.getAmount().getCurrency());

        String operationId = transferService.createTransfer(request);
        return ResponseEntity.ok(new OperationResponse(operationId));
    }

    @PostMapping("/confirmOperation")
    public ResponseEntity<?> confirmOperation(@RequestBody ConfirmRequest request) {
        log.info("Received confirm request for operation: {}", request.getOperationId());
        String operationId = transferService.confirmOperation(request);
        return ResponseEntity.ok(new OperationResponse(operationId));
    }

    private String maskCard(String cardNumber) {
        if (cardNumber == null || cardNumber.length() < 8) {
            return cardNumber;
        }
        return cardNumber.substring(0, 4) + "****" + cardNumber.substring(cardNumber.length() - 4);
    }
}