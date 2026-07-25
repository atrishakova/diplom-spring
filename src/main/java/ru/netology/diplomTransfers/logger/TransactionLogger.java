package ru.netology.diplomTransfers.logger;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;

@Component
@Slf4j
public class TransactionLogger {
    private static final String LOG_FILE = "logs/transactions.log";

    public TransactionLogger() {
        File logDir = new File("logs");
        if (!logDir.exists()) {
            logDir.mkdirs();
        }
    }

    public void log(String message) {
        try (PrintWriter writer = new PrintWriter(new FileWriter(LOG_FILE, true))) {
            writer.println(message);
            writer.flush();
        } catch (IOException e) {
            log.error("Failed to write to log file: {}", e.getMessage());
        }
    }
}