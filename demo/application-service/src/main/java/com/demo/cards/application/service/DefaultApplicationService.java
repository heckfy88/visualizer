package com.demo.cards.application.service;

import com.demo.cards.application.api.ApplicationCreatedResponse;
import com.demo.cards.application.api.ApplicationStatusView;
import com.demo.cards.application.api.CardApplicationDetails;
import com.demo.cards.application.api.CardApplicationRequest;
import com.demo.cards.application.client.ProductCatalogClient;
import com.demo.cards.application.client.ProductModelDto;
import com.demo.cards.application.client.ReferenceDataClient;
import com.demo.cards.application.kafka.ApplicationEventPublisher;
import com.demo.cards.application.kafka.ApplicationSubmittedEvent;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DefaultApplicationService implements ApplicationService {

    private final ProductCatalogClient productCatalog;
    private final ReferenceDataClient referenceData;
    private final ApplicationEventPublisher events;
    private final ApplicationStore store;

    public DefaultApplicationService(ProductCatalogClient productCatalog, ReferenceDataClient referenceData,
                                     ApplicationEventPublisher events, ApplicationStore store) {
        this.productCatalog = productCatalog;
        this.referenceData = referenceData;
        this.events = events;
        this.store = store;
    }

    @Override
    public ApplicationCreatedResponse submit(CardApplicationRequest request) {
        ProductModelDto product = productCatalog.getProductModel(request.productCode());
        if (product.creditLimitMax() != null && request.requestedLimit() > product.creditLimitMax()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Requested limit is above the product maximum of " + product.creditLimitMax());
        }
        referenceData.getBranch(request.branchCode());
        ApplicationStore.StoredApplication app = store.create(request);
        events.publishSubmitted(new ApplicationSubmittedEvent(app.id(), request.passportNumber(),
                request.productCode(), request.requestedLimit(), request.currency(), request.branchCode(),
                request.channel(), app.submittedAt()));
        return new ApplicationCreatedResponse(app.id(), app.status(), app.submittedAt());
    }

    @Override
    public ApplicationStatusView status(String applicationId) {
        ApplicationStore.StoredApplication app = load(applicationId);
        ApplicationStatusView view = new ApplicationStatusView();
        view.setApplicationId(app.id());
        view.setStatus(app.status());
        view.setProductCode(app.request().productCode());
        view.setApprovedLimit(app.approvedLimit());
        view.setUpdatedAt(app.updatedAt());
        return view;
    }

    @Override
    public CardApplicationDetails details(String applicationId) {
        ApplicationStore.StoredApplication app = load(applicationId);
        CardApplicationRequest r = app.request();
        return new CardApplicationDetails(app.id(), r.passportNumber(), r.productCode(), r.requestedLimit(),
                r.currency(), r.branchCode(), r.channel(), app.status(), app.submittedAt());
    }

    private ApplicationStore.StoredApplication load(String applicationId) {
        return store.find(applicationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No application " + applicationId));
    }
}
