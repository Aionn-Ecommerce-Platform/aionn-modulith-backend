package com.aionn.ordering.adapter.rest.controller;

import com.aionn.ordering.application.service.CompensationDeadLetterService;
import com.aionn.platform.web.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/admin/ordering/compensation/dead-letters")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
@Tag(name = "Ordering - Compensation Admin", description = "Inspect and requeue ordering compensation dead-letter tasks")
public class AdminCompensationDeadLetterController {

    private final CompensationDeadLetterService deadLetterService;

    @GetMapping
    @Operation(summary = "List compensation dead-letter tasks")
    public ResponseEntity<ApiResponse<CompensationDeadLetterService.DeadLetterPage>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ResponseEntity.ok(ApiResponse.success(
                deadLetterService.list(page, size), "Compensation dead-letter tasks retrieved"));
    }

    @PostMapping("/{taskId}/requeue")
    @Operation(summary = "Requeue a compensation dead-letter task")
    public ResponseEntity<ApiResponse<Void>> requeue(@PathVariable String taskId) {
        deadLetterService.requeue(taskId);
        return ResponseEntity.ok(ApiResponse.success("Compensation dead-letter task requeued"));
    }
}
