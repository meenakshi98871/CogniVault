package com.cognivault;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CognivaultApplication {

	public static void main(String[] args) {
		SpringApplication.run(CognivaultApplication.class, args);
	}

}
