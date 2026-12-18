package com.demo.cards.clientprofile.web;

import com.demo.cards.clientprofile.model.ClientContacts;
import com.demo.cards.clientprofile.model.ClientProfile;
import com.demo.cards.clientprofile.model.ClientSearchRequest;
import com.demo.cards.clientprofile.model.ClientUpdateRequest;
import com.demo.cards.clientprofile.service.ClientDirectory;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clients")
public class ClientController {

    private final ClientDirectory directory;

    public ClientController(ClientDirectory directory) {
        this.directory = directory;
    }

    @Operation(summary = "Find a client by passport")
    @PostMapping("/search")
    public ClientProfile search(@Valid @RequestBody ClientSearchRequest request) {
        return directory.findByPassport(request.passportNumber());
    }

    @GetMapping("/{clientId}")
    public ClientProfile get(@PathVariable String clientId) {
        return directory.get(clientId);
    }

    @Operation(summary = "Read how to reach a client")
    @GetMapping("/{clientId}/contacts")
    public ClientContacts contacts(@PathVariable String clientId) {
        return directory.contacts(clientId);
    }

    @Operation(summary = "Update a client's contacts")
    @PutMapping("/{clientId}")
    public ClientProfile update(@PathVariable String clientId, @Valid @RequestBody ClientUpdateRequest request) {
        return directory.update(clientId, request);
    }
}
