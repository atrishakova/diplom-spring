package ru.netology.diplomTransfers;

import org.springframework.boot.SpringApplication;

public class TestDiplomTransfersApplication {

	public static void main(String[] args) {
		SpringApplication.from(DiplomTransfersApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
