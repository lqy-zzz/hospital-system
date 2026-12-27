package com.smarthis.module.audit;

import com.smarthis.common.*;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {
    private final AuditService audit;

    public AuditController(AuditService audit) {
        this.audit = audit;
    }

    @PostMapping("/prescription")
    @PreAuthorize("hasAnyRole('DOCTOR','PHARMACIST','ADMIN')")
    public Result<?> check(@Valid @RequestBody AuditService.Request request) {
        return Result.ok(audit.check(request.patientId(), request.items()));
    }
}
