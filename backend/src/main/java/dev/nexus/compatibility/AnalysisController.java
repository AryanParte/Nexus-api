package dev.nexus.compatibility;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1")
public class AnalysisController {
    private final AnalysisService service;
    public AnalysisController(AnalysisService service) { this.service = service; }
    public record Input(@NotNull UUID baselineRevisionId, @NotNull UUID candidateRevisionId) {}

    @PostMapping("/analyses")
    public ResponseEntity<JsonNode> create(@Valid @RequestBody Input input) {
        JsonNode report = service.analyze(input.baselineRevisionId(), input.candidateRevisionId());
        return ResponseEntity.created(java.net.URI.create("/api/v1/analyses/" + report.path("id").asText())).body(report);
    }
    @GetMapping("/analyses/{id}")
    public JsonNode get(@PathVariable UUID id) { return service.get(id); }

    @GetMapping("/analyses/{id}/report")
    public ResponseEntity<JsonNode> download(@PathVariable UUID id) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=nexus-analysis-" + id + ".json").body(service.get(id));
    }
    @GetMapping(value="/analyses/{id}/raw", produces="application/json")
    public ResponseEntity<String> raw(@PathVariable UUID id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).header("Content-Disposition", "attachment; filename=oasdiff-" + id + ".json").body(service.raw(id));
    }
    @GetMapping("/revisions/{baselineId}/analyses")
    public List<Map<String,Object>> list(@PathVariable UUID baselineId,
            @RequestParam(defaultValue="50") int limit, @RequestParam(defaultValue="0") int offset) {
        return service.list(baselineId, limit, offset);
    }
}
