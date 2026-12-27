package com.smarthis.module.doctor;

import com.smarthis.common.*;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/doctor")
public class DoctorController {
    private final DoctorService service;

    public DoctorController(DoctorService service) {
        this.service = service;
    }

    @PostMapping("/duty-status")
    @PreAuthorize("hasAnyRole('DOCTOR')")
    public Result<?> duty(@Valid @RequestBody DoctorService.Duty input) {
        return Result.ok(service.duty(input));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('DOCTOR')")
    public Result<?> summary() {
        return Result.ok(service.summary());
    }

    @GetMapping("/queue")
    @PreAuthorize("hasAnyRole('DOCTOR')")
    public Result<?> queue() {
        return Result.ok(service.queue());
    }

    @PostMapping("/registrations/{regId}/call")
    @PreAuthorize("hasAnyRole('DOCTOR')")
    public Result<?> call(@PathVariable long regId) {
        return Result.ok(service.call(regId));
    }

    @PostMapping("/records")
    @PreAuthorize("hasAnyRole('DOCTOR')")
    public Result<?> record(@Valid @RequestBody DoctorService.Note input) {
        return Result.ok(service.record(input));
    }

    @PostMapping("/prescriptions")
    @PreAuthorize("hasAnyRole('DOCTOR')")
    public Result<?> prescribe(@Valid @RequestBody DoctorService.Rx input) {
        var issued = service.prescribe(input);
        // 先提交拦截记录以便统计，阻断处方不生成账单。
        if ("BLOCK".equals(issued.audit().status()))
            throw new BusinessException(422, "处方被前置审方阻断", issued.audit().hits());
        return Result.ok(issued);
    }

    @PostMapping("/exam-orders")
    @PreAuthorize("hasAnyRole('DOCTOR')")
    public Result<?> order(@Valid @RequestBody DoctorService.Exam input) {
        return Result.ok(service.order(input));
    }

    @PostMapping("/registrations/{regId}/finish")
    @PreAuthorize("hasAnyRole('DOCTOR')")
    public Result<?> finish(@PathVariable long regId) {
        return Result.ok(service.finish(regId));
    }
}
