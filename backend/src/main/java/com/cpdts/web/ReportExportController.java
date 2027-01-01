package com.cpdts.web;

import java.time.LocalDate;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.cpdts.service.ReportExportService;

@RestController
@RequestMapping("/api/v1/companies/{companyId}/reports/exports")
public class ReportExportController {
    private final ReportExportService service;
    public ReportExportController(ReportExportService service) { this.service = service; }

    /** POST: exports are sensitive, audited actions and require CSRF protection. */
    @PostMapping("/csv")
    public ResponseEntity<byte[]> csv(@PathVariable long companyId, @RequestBody ExportRequest request) {
        if (request == null || request.kind() == null) throw new IllegalArgumentException("Report kind is required");
        byte[] bytes = service.csv(companyId,request.kind(),request.q(),request.customerId(),
                Boolean.TRUE.equals(request.overdueOnly()),request.status(),request.method(),request.from(),request.to());
        return ResponseEntity.ok().contentType(new MediaType("text","csv",java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"cpdts-report.csv\"")
                .header(HttpHeaders.CACHE_CONTROL,"no-store").body(bytes);
    }

    public record ExportRequest(String kind, String q, Long customerId, Boolean overdueOnly,
            String status, String method, LocalDate from, LocalDate to) { }
}
