package com.demo.cards.application.web;

import com.demo.cards.application.api.ApplicationCreatedResponse;
import com.demo.cards.application.api.ApplicationStatusView;
import com.demo.cards.application.api.CardApplicationRequest;
import com.demo.cards.application.service.ApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints the web and mobile apps call. */
@RestController
@RequestMapping("/ui/api/v1/card-applications")
public class ApplicationUiController {

    private final ApplicationService applications;

    public ApplicationUiController(ApplicationService applications) {
        this.applications = applications;
    }

    @Operation(summary = "Submit a card application")
    @PostMapping
    public ResponseEntity<ApplicationCreatedResponse> submit(@Valid @RequestBody CardApplicationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(applications.submit(request));
    }

    @Operation(summary = "Show the client the status of their application")
    @GetMapping("/{applicationId}")
    public ApplicationStatusView status(@PathVariable String applicationId) {
        return applications.status(applicationId);
    }
}
