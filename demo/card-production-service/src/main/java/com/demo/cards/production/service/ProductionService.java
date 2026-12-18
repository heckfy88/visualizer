package com.demo.cards.production.service;

import com.demo.cards.production.client.DeliveryAddressDto;
import com.demo.cards.production.client.EmbossBatchDto;
import com.demo.cards.production.client.EmbossingClient;
import com.demo.cards.production.client.PlasticOrderRequest;
import com.demo.cards.production.client.PlasticOrderResponse;
import com.demo.cards.production.client.PlasticOrderStatus;
import com.demo.cards.production.client.PlasticVendorClient;
import com.demo.cards.production.client.ReferenceDataClient;
import com.demo.cards.production.client.VendorOrderStatus;
import com.demo.cards.production.kafka.EmbossFileReadyEvent;
import com.demo.cards.production.kafka.ProductionStatus;
import com.demo.cards.production.kafka.ProductionStatusChangedEvent;
import com.demo.cards.production.kafka.ProductionStatusPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ProductionService {

    private static final Logger log = LoggerFactory.getLogger(ProductionService.class);

    record OpenOrder(String orderId, String batchId, int cardCount, VendorOrderStatus lastStatus) {
    }

    private final EmbossingClient embossing;
    private final ReferenceDataClient referenceData;
    private final PlasticVendorClient vendor;
    private final ProductionStatusPublisher publisher;
    private final Map<String, OpenOrder> openOrders = new ConcurrentHashMap<>();

    public ProductionService(EmbossingClient embossing, ReferenceDataClient referenceData, PlasticVendorClient vendor,
                             ProductionStatusPublisher publisher) {
        this.embossing = embossing;
        this.referenceData = referenceData;
        this.vendor = vendor;
        this.publisher = publisher;
    }

    public void startProduction(EmbossFileReadyEvent event) {
        EmbossBatchDto batch = embossing.getBatch(event.batchId());
        try {
            DeliveryAddressDto address = referenceData.getDeliveryAddress(event.branchCode());
            log.info("Cards of batch {} go to {}", batch.batchId(), address.addressLine());
        } catch (RuntimeException e) {
            log.warn("No delivery address for branch {}: {}", event.branchCode(), e.getMessage());
        }
        try {
            PlasticOrderResponse order = vendor.placeOrder(new PlasticOrderRequest(batch.batchId(), batch.cardCount(),
                    event.plasticDesignCode(), event.branchCode()));
            openOrders.put(order.orderId(), new OpenOrder(order.orderId(), batch.batchId(), batch.cardCount(), VendorOrderStatus.ACCEPTED));
        } catch (RuntimeException e) {
            log.warn("Plastic vendor unavailable for batch {}: {}", batch.batchId(), e.getMessage());
        }
    }

    public void pollOpenOrders() {
        for (OpenOrder order : openOrders.values()) {
            PlasticOrderStatus status = vendor.getOrderStatus(order.orderId());
            if (status.status() == order.lastStatus()) {
                continue;
            }
            openOrders.put(order.orderId(), new OpenOrder(order.orderId(), order.batchId(), order.cardCount(), status.status()));
            publisher.statusChanged(new ProductionStatusChangedEvent(order.orderId(), order.batchId(),
                    ProductionStatus.valueOf(status.status().name()), order.cardCount(), OffsetDateTime.now()));
            if (status.status() == VendorOrderStatus.DELIVERED || status.status() == VendorOrderStatus.REJECTED) {
                openOrders.remove(order.orderId());
            }
        }
    }
}
