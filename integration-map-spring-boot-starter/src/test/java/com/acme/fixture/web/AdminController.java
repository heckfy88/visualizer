package com.acme.fixture.web;

import com.acme.fixture.service.Deep;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminController {

    private final Deep deep;

    public AdminController(Deep deep) {
        this.deep = deep;
    }

    @IntegrationInfo(technical = true, description = "Evict caches")
    @PostMapping("/internal/admin/evict")
    public void evict() {
    }

    @PostMapping("/internal/deep")
    public void deep() {
        deep.d01();
    }
}
