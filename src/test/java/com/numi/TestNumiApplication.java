package com.numi;

import org.springframework.boot.SpringApplication;

public class TestNumiApplication {

	public static void main(String[] args) {
		SpringApplication.from(NumiApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
