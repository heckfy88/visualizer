package com.acme.fixture.web;

import com.acme.fixture.model.ReturnRequest;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** Mappings declared on a shared API interface. */
public interface ReturnsApi {

    @Operation(summary = "Register a return")
    @PostMapping("/api/returns/{orderId}")
    String register(@PathVariable("orderId") String orderId, @RequestBody ReturnRequest request);
}
