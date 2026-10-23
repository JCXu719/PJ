package com.campus.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.campus")
public class CampusResourceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampusResourceApplication.class, args);
    }
}
