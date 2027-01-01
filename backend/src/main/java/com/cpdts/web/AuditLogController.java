package com.cpdts.web;

import com.cpdts.service.AuditLogService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/companies/{companyId}/audit-log")
public class AuditLogController {
    private final AuditLogService service;
    public AuditLogController(AuditLogService service) { this.service=service; }
    @GetMapping public AuditLogService.Page list(@PathVariable long companyId,
        @RequestParam(required=false) Integer page,@RequestParam(required=false) Integer size,
        @RequestParam(required=false) String action) {
        return service.list(companyId,page,size,action);
    }
}
