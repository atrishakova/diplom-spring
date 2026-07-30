package ru.netology.diplomTransfers.logger;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;

@Component
@Slf4j
public class TransactionLogger {
    @Value("${transfer.log.path:logs/transactions.log}")
    private String logFilePath;

    public TransactionLogger() {
    }

    @jakarta.annotation.PostConstruct
    public void init() {
        try {
            File logFile = new File(logFilePath);
            File parentDir = logFile.getParentFile();
            if (parentDir != null && !parentDir.exists()) {
                parentDir.mkdirs();
            }
            if (!logFile.exists()) {
                logFile.createNewFile();
            }
            log.info("Log file initialized at: {}", logFilePath);
        } catch (IOException e) {
            log.error("Failed to create log directory: {}", e.getMessage());
        }
    }

    public void log(String message) {
        try (PrintWriter writer = new PrintWriter(new FileWriter(logFilePath, true))) {
            writer.println(message);
            writer.flush();
        } catch (IOException e) {
            log.error("Failed to write to log file: {}", e.getMessage());
        }
    }
}