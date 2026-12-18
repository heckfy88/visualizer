package com.demo.cards.embossing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableFeignClients
@EnableScheduling
public class EmbossingApplication {

    public static void main(String[] args) {
        SpringApplication.run(EmbossingApplication.class, args);
    }
}
