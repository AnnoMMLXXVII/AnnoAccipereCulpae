package com.anno.accipere.culpae;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EnableJpaRepositories(basePackages = "com.anno.accipere.culpae.expenses")
public class TakeTheBlameApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(TakeTheBlameApiApplication.class, args);
	}

}
