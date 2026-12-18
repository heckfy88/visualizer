package com.demo.cards.application.web;

import com.demo.cards.application.api.CardApplicationDetails;
import com.demo.cards.application.service.ApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints other services call. */
@RestController
public class ApplicationInternalController {

    private final ApplicationService applications;

    public ApplicationInternalController(ApplicationService applications) {
        this.applications = applications;
    }

    @Operation(summary = "Read a full application for enrichment")
    @GetMapping("/api/v1/card-applications/{applicationId}")
    public CardApplicationDetails details(@PathVariable String applicationId) {
        return applications.details(applicationId);
    }
}
