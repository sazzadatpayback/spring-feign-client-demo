package com.lynas.feign_demo;

import org.springframework.boot.SpringApplication;

public class TestFeignDemoApplication {

	public static void main(String[] args) {
		SpringApplication.from(FeignDemoApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
