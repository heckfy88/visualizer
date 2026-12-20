package com.demo.integrationmap.server.api;

import com.demo.integrationmap.server.GraphService;
import com.demo.integrationmap.server.collect.DescriptorCollector;
import com.demo.integrationmap.server.collect.ServiceState;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The API the UI and scripts use. In offline mode POST /api/refresh re-reads the snapshot folder. */
@RestController
@RequestMapping("/api")
public class ApiController {

    private final GraphService graphs;
    private final DescriptorCollector collector;

    public ApiController(GraphService graphs, DescriptorCollector collector) {
        this.graphs = graphs;
        this.collector = collector;
    }

    @GetMapping("/graph")
    public GraphResponse graph() {
        return graphs.graph().response();
    }

    @GetMapping("/trace")
    public TraceResponse trace(@RequestParam String from) {
        try {
            return graphs.trace(from);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }

    @GetMapping(value = "/descriptors/{service}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> descriptor(@PathVariable String service) {
        ServiceState state = collector.state(service)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Сервиса " + service + " нет на карте"));
        if (state.rawJson() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, service + " ещё не прислал данные");
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(state.rawJson());
    }

    @PostMapping("/refresh")
    public StatusResponse refresh() {
        collector.pollAll();
        return status();
    }

    @GetMapping("/status")
    public StatusResponse status() {
        Stats stats = graphs.graph().response().stats();
        return new StatusResponse(stats.servicesConfigured(), stats.servicesUp(), stats.operations(), stats.links(),
                stats.issuesBySeverity(), stats.issuesByCode());
    }
}
