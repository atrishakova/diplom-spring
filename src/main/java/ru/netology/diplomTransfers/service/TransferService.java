package ru.netology.diplomTransfers.service;

import ru.netology.diplomTransfers.model.ConfirmRequest;
import ru.netology.diplomTransfers.model.TransferRequest;

public interface TransferService {
    String createTransfer(TransferRequest request);
    String confirmOperation(ConfirmRequest request);
}
