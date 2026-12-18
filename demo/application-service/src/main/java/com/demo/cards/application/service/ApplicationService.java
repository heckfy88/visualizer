package com.demo.cards.application.service;

import com.demo.cards.application.api.ApplicationCreatedResponse;
import com.demo.cards.application.api.ApplicationStatusView;
import com.demo.cards.application.api.CardApplicationDetails;
import com.demo.cards.application.api.CardApplicationRequest;

public interface ApplicationService {

    ApplicationCreatedResponse submit(CardApplicationRequest request);

    ApplicationStatusView status(String applicationId);

    CardApplicationDetails details(String applicationId);
}
