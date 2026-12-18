package com.acme.fixture.client;

import com.acme.fixture.model.ItemDto;
import com.acme.fixture.model.ItemQuery;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@IntegrationInfo(description = "Catalog of items")
@FeignClient(name = "catalog", url = "${fixture.catalog.url}", path = "/api/v2/")
public interface CatalogClient {

    @IntegrationInfo(description = "Reads one item")
    @GetMapping("/items/{sku}")
    ResponseEntity<ItemDto> item(@PathVariable("sku") String sku);

    @PostMapping("/items/search")
    List<ItemDto> search(ItemQuery query);

    @GetMapping("/items")
    List<ItemDto> find(@RequestParam("q") String q);

    @GetMapping("/items/paged")
    List<ItemDto> find(@RequestParam("q") String q, @RequestParam(name = "page", required = false) int page);
}
