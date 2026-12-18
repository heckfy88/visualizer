package com.acme.ghost;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Its url placeholder has no value. OpenFeign itself rejects such a url at startup, so the fixture registers
 * this interface as a plain proxy bean (outside the Feign-scanned packages) to exercise UNRESOLVED_URL.
 */
@FeignClient(name = "ghost", url = "${fixture.ghost.url}")
public interface GhostClient {

    @DeleteMapping("/things/{id}")
    void delete(@PathVariable("id") String id);
}
