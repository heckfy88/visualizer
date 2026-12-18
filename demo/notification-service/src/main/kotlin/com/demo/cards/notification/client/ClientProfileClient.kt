package com.demo.cards.notification.client

import com.demo.integrationmap.IntegrationInfo
import org.springframework.cloud.openfeign.FeignClient
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable

/** No url: resolved by name through Spring Cloud LoadBalancer and simple discovery. */
@FeignClient(name = "client-profile-service")
interface ClientProfileClient {

    @IntegrationInfo(description = "Reads how to reach the client")
    @GetMapping("/api/v1/clients/{clientId}/contacts")
    fun getContacts(@PathVariable("clientId") clientId: String): ClientContactsDto
}
