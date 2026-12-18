package com.demo.cards.account;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication
@EnableFeignClients
public class CardAccountApplication {

    public static void main(String[] args) {
        SpringApplication.run(CardAccountApplication.class, args);
    }
}
