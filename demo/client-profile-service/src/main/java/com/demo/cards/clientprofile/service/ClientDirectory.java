package com.demo.cards.clientprofile.service;

import com.demo.cards.clientprofile.kafka.ClientProfileUpdatedEvent;
import com.demo.cards.clientprofile.kafka.ProfileEventsPublisher;
import com.demo.cards.clientprofile.model.ClientContacts;
import com.demo.cards.clientprofile.model.ClientProfile;
import com.demo.cards.clientprofile.model.ClientUpdateRequest;
import com.demo.cards.clientprofile.model.ContactChannel;
import com.demo.cards.clientprofile.model.Segment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory clients. */
@Service
public class ClientDirectory {

    private final Map<String, ClientProfile> clients = new ConcurrentHashMap<>();
    private final Map<String, ContactChannel> preferredChannels = new ConcurrentHashMap<>();
    private final ProfileEventsPublisher events;

    public ClientDirectory(ProfileEventsPublisher events) {
        this.events = events;
        clients.put("C-100245", new ClientProfile("C-100245", "Ivanov Ivan Ivanovich", LocalDate.of(1987, 4, 12),
                "4510 123456", "+79161234567", "ivan@example.com", Segment.MASS));
    }

    public ClientProfile findByPassport(String passportNumber) {
        return clients.values().stream().filter(c -> c.passportNumber().equals(passportNumber)).findFirst()
                .orElseGet(() -> {
                    String id = "C-" + Math.abs(passportNumber.hashCode() % 1_000_000);
                    ClientProfile created = new ClientProfile(id, "New Client", LocalDate.of(1990, 1, 1),
                            passportNumber, null, null, Segment.MASS);
                    clients.put(id, created);
                    return created;
                });
    }

    public ClientProfile get(String clientId) {
        ClientProfile client = clients.get(clientId);
        if (client == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No client " + clientId);
        }
        return client;
    }

    public ClientContacts contacts(String clientId) {
        ClientProfile client = get(clientId);
        return new ClientContacts(client.clientId(), client.phone(), client.email(),
                preferredChannels.getOrDefault(clientId, ContactChannel.SMS));
    }

    public ClientProfile update(String clientId, ClientUpdateRequest request) {
        ClientProfile current = get(clientId);
        List<String> changed = new ArrayList<>();
        String phone = current.phone();
        String email = current.email();
        if (request.phone() != null && !request.phone().equals(phone)) {
            phone = request.phone();
            changed.add("phone");
        }
        if (request.email() != null && !request.email().equals(email)) {
            email = request.email();
            changed.add("email");
        }
        if (request.preferredChannel() != null) {
            preferredChannels.put(clientId, request.preferredChannel());
            changed.add("preferredChannel");
        }
        ClientProfile updated = new ClientProfile(current.clientId(), current.fullName(), current.birthDate(),
                current.passportNumber(), phone, email, current.segment());
        clients.put(clientId, updated);
        events.profileUpdated(new ClientProfileUpdatedEvent(clientId, changed, OffsetDateTime.now()));
        return updated;
    }
}
