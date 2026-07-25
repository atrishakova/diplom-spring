package ru.netology.diplomTransfers;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class DiplomTransfersApplication {

	public static void main(String[] args) {
		SpringApplication.run(DiplomTransfersApplication.class, args);
	}

}
