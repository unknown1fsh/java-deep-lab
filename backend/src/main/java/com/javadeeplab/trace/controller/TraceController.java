package com.javadeeplab.trace.controller;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceLinks;
import com.javadeeplab.trace.model.TraceSummary;
import com.javadeeplab.trace.service.TraceAccessPolicy;
import com.javadeeplab.trace.service.TraceStore;
import com.javadeeplab.trace.service.TraceStreamService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Live trace stream (SSE) and stored trace access for replay / export.
 * Registered only when {@code lab.trace.enabled=true} (off in the prod profile).
 */
@RestController
@ConditionalOnProperty(name = "lab.trace.enabled", havingValue = "true", matchIfMissing = true)
@RequestMapping("/api/v1/traces")
@Tag(name = "Learning Trace Engine", description = "Canlı execution trace akışı, replay ve export")
public class TraceController {

    private static final String SESSION_HEADER = "X-Lab-Session";

    private final TraceStreamService streamService;
    private final TraceStore store;
    private final TraceAccessPolicy access;
    private final TraceLinks links;

    public TraceController(
            TraceStreamService streamService,
            TraceStore store,
            TraceAccessPolicy access,
            @Value("${lab.trace.jaeger-url:}") String jaegerUrl) {
        this.streamService = streamService;
        this.store = store;
        this.access = access;
        String base = jaegerUrl.endsWith("/") ? jaegerUrl.substring(0, jaegerUrl.length() - 1) : jaegerUrl;
        this.links = new TraceLinks(base.isBlank() ? null : base + "/trace/{traceId}");
    }

    @Operation(
            summary = "Bir lab oturumunun trace event'lerini SSE ile canlı dinle",
            description = "session=all tüm kanalları dinler (Swagger istekleri 'anonymous' kanalına düşer). "
                    + "Tarayıcı reconnect'te Last-Event-ID gönderir; kaçırılan event'ler replay edilir.")
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @RequestParam String session, @RequestHeader(name = "Last-Event-ID", required = false) String lastEventId) {
        return streamService.subscribe(access.readableChannel(session), parseId(lastEventId));
    }

    @Operation(summary = "Son trace'lerin özetleri")
    @GetMapping
    public List<TraceSummary> list(
            @RequestParam(required = false) String session, @RequestParam(defaultValue = "50") int limit) {
        return store.summaries(access.listChannel(session), Math.clamp(limit, 1, 300));
    }

    @Operation(summary = "Bir trace'in tüm event'leri (replay)")
    @GetMapping("/{traceId}")
    public List<TraceEvent> events(
            @PathVariable String traceId,
            @RequestHeader(name = SESSION_HEADER, required = false) String sessionHeader,
            @RequestParam(name = "session", required = false) String sessionParam) {
        requireReadable(traceId, sessionHeader, sessionParam);
        return store.events(traceId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Operation(summary = "Trace'i JSON dosyası olarak indir")
    @GetMapping("/{traceId}/export")
    public ResponseEntity<Map<String, Object>> export(
            @PathVariable String traceId,
            @RequestHeader(name = SESSION_HEADER, required = false) String sessionHeader,
            @RequestParam(name = "session", required = false) String sessionParam) {
        requireReadable(traceId, sessionHeader, sessionParam);
        List<TraceEvent> events = access.forExport(
                store.events(traceId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        TraceSummary summary = access.forExport(store.summary(traceId).orElseThrow());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"trace-" + traceId + ".json\"")
                .body(Map.of("format", "java-deep-lab-trace/v1", "summary", summary, "events", events));
    }

    @Operation(summary = "Bir oturumun trace'lerini temizle")
    @DeleteMapping
    public Map<String, Integer> clear(@RequestParam String session) {
        return Map.of("removed", store.clear(access.readableChannel(session)));
    }

    @Operation(
            summary = "Trace'ten dış araçlara bağlantılar",
            description = "OpenTelemetry köprüsü (profil otel, TE-04) açıkken Jaeger'da aynı trace'in adresi; "
                    + "kapalıyken null.")
    @GetMapping("/links")
    public TraceLinks links() {
        return links;
    }

    @Operation(summary = "Trace engine durum bilgisi")
    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return Map.of(
                "storedTraces",
                store.size(),
                "activeSubscribers",
                streamService.activeSubscribers(),
                "droppedEvents",
                streamService.droppedEvents() + store.droppedByLimit() + store.droppedWithoutTrace());
    }

    /** The export link is a plain download, so the session may come as a query parameter instead of a header. */
    private void requireReadable(String traceId, String sessionHeader, String sessionParam) {
        if (!access.canRead(traceId, sessionHeader != null ? sessionHeader : sessionParam)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static Long parseId(String value) {
        try {
            return value == null ? null : Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
