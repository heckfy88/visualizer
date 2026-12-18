package com.demo.cards.account.service;

import com.demo.cards.account.audit.AuditEvent;
import com.demo.cards.account.audit.CardAuditPublisher;
import com.demo.cards.account.client.ProductCatalogClient;
import com.demo.cards.account.client.ProductModelDto;
import com.demo.cards.account.kafka.AccountEventsPublisher;
import com.demo.cards.account.kafka.AccountOpenedEvent;
import com.demo.cards.account.kafka.CardStatusChangedEvent;
import com.demo.cards.account.kafka.CardStatusPublisher;
import com.demo.cards.account.kafka.Decision;
import com.demo.cards.account.kafka.DecisionEvent;
import com.demo.cards.account.model.BlockCardRequest;
import com.demo.cards.account.model.BlockCardResponse;
import com.demo.cards.account.model.CardStatus;
import com.demo.cards.account.model.CardView;
import com.demo.cards.account.model.EmbossData;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class AccountService {

    record Card(String cardId, String accountId, String clientId, String pan, String productCode, String branchCode,
                CardStatus status, OffsetDateTime expires) {
        Card withStatus(CardStatus newStatus) {
            return new Card(cardId, accountId, clientId, pan, productCode, branchCode, newStatus, expires);
        }
    }

    private final Map<String, Card> cards = new ConcurrentHashMap<>();
    private final ProductCatalogClient productCatalog;
    private final AccountEventsPublisher accountEvents;
    private final CardStatusPublisher statusEvents;
    private final CardAuditPublisher audit;
    private final String auditRegion;

    public AccountService(ProductCatalogClient productCatalog, AccountEventsPublisher accountEvents,
                          CardStatusPublisher statusEvents, CardAuditPublisher audit,
                          @Value("${app.audit.region:msk}") String auditRegion) {
        this.productCatalog = productCatalog;
        this.accountEvents = accountEvents;
        this.statusEvents = statusEvents;
        this.audit = audit;
        this.auditRegion = auditRegion;
    }

    public void openAccount(DecisionEvent decision) {
        if (decision.decision() != Decision.APPROVED) {
            return;
        }
        ProductModelDto product = productCatalog.getProductModel(decision.productCode());
        int years = product.validityYears() == null ? 3 : product.validityYears();
        Card card = new Card(UUID.randomUUID().toString(), "ACC-" + ThreadLocalRandom.current().nextInt(100000, 999999),
                decision.clientId(), "4276" + String.format("%012d", ThreadLocalRandom.current().nextLong(1_000_000_000_000L)),
                decision.productCode(), decision.branchCode(), CardStatus.ACTIVE, OffsetDateTime.now().plusYears(years));
        cards.put(card.cardId(), card);
        accountEvents.accountOpened(new AccountOpenedEvent(card.accountId(), card.cardId(), decision.applicationId(),
                card.clientId(), card.productCode(), card.branchCode(), OffsetDateTime.now()));
        audit.publish(auditRegion, new AuditEvent(card.cardId(), "ACCOUNT_OPENED", "card-account-service", OffsetDateTime.now()));
    }

    public CardView view(String cardId) {
        Card card = load(cardId);
        return new CardView(card.cardId(), card.accountId(), card.pan().substring(0, 6) + "******" + card.pan().substring(12),
                card.status(), card.productCode(), card.expires().format(DateTimeFormatter.ofPattern("MM/yy")));
    }

    public EmbossData embossData(String cardId) {
        Card card = load(cardId);
        return new EmbossData(card.cardId(), card.pan(), "CARD HOLDER", card.expires().format(DateTimeFormatter.ofPattern("MM/yy")),
                card.productCode(), card.branchCode());
    }

    public BlockCardResponse block(String cardId, BlockCardRequest request) {
        Card card = load(cardId).withStatus(CardStatus.BLOCKED);
        cards.put(cardId, card);
        OffsetDateTime now = OffsetDateTime.now();
        statusEvents.statusChanged(new CardStatusChangedEvent(cardId, card.clientId(), CardStatus.BLOCKED, request.reason(), now));
        return new BlockCardResponse(cardId, CardStatus.BLOCKED, now);
    }

    private Card load(String cardId) {
        Card card = cards.get(cardId);
        if (card == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No card " + cardId);
        }
        return card;
    }
}
