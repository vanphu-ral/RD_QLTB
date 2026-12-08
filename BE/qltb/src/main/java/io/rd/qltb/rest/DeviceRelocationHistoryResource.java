package io.rd.qltb.rest;

import io.rd.qltb.model.DeviceRelocationHistoryDTO;
import io.rd.qltb.model.DeviceRelocationHistoryViewDTO;
import io.rd.qltb.repos.PlanDetailRepository;
import io.rd.qltb.service.DeviceRelocationHistoryService;
import io.rd.qltb.service.PlanService;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


@RestController
@RequestMapping(value = "/api/deviceRelocationHistories", produces = MediaType.APPLICATION_JSON_VALUE)
public class DeviceRelocationHistoryResource {

    private final DeviceRelocationHistoryService deviceRelocationHistoryService;
    private final PlanService planService;

    public DeviceRelocationHistoryResource(
            final DeviceRelocationHistoryService deviceRelocationHistoryService,
            final PlanService planService) {
        this.deviceRelocationHistoryService = deviceRelocationHistoryService;
        this.planService = planService;
    }

    @GetMapping
    public ResponseEntity<List<DeviceRelocationHistoryDTO>> getAllDeviceRelocationHistories() {
        return ResponseEntity.ok(deviceRelocationHistoryService.findAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<DeviceRelocationHistoryDTO> getDeviceRelocationHistory(
            @PathVariable(name = "id") final Long id) {
        return ResponseEntity.ok(deviceRelocationHistoryService.get(id));
    }

    @PostMapping
    @ApiResponse(responseCode = "201")
    public ResponseEntity<Long> createDeviceRelocationHistory(
            @RequestBody @Valid final DeviceRelocationHistoryDTO deviceRelocationHistoryDTO) {
        final Long createdId = deviceRelocationHistoryService.create(deviceRelocationHistoryDTO);
        return new ResponseEntity<>(createdId, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Long> updateDeviceRelocationHistory(
            @PathVariable(name = "id") final Long id,
            @RequestBody @Valid final DeviceRelocationHistoryDTO deviceRelocationHistoryDTO) {
        deviceRelocationHistoryService.update(id, deviceRelocationHistoryDTO);
        return ResponseEntity.ok(id);
    }

    @DeleteMapping("/{id}")
    @ApiResponse(responseCode = "204")
    public ResponseEntity<Void> deleteDeviceRelocationHistory(
            @PathVariable(name = "id") final Long id) {
        deviceRelocationHistoryService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/device/{deviceId}")
    public ResponseEntity<List<DeviceRelocationHistoryViewDTO>> getAllByDeviceId(
            @PathVariable(name = "deviceId") final Long deviceId) {
        return ResponseEntity.ok(deviceRelocationHistoryService.findAllByDeviceId(deviceId));
    }

    // === NEW: Preview API for MoveDeviceDialog ===
    @GetMapping("/preview-plans/{deviceId}")
    public ResponseEntity<PreviewPlansResponse> previewPlans(@PathVariable Long deviceId) {
        // Get current device to check branch/team
        // Note: We need to inject DeviceRepository or get from PlanDetail
        // For now, use PlanDetailRepository queries that already filter by deviceId
        
        // We need access to planDetailRepository - inject it or add method to PlanService
        // For simplicity, add a method to PlanService to get preview data
        // But here we'll call planDetailRepository directly - need to inject it
        // Actually, let's add a method to PlanService for this
        return ResponseEntity.ok(planService.getRelocationPreview(deviceId));
    }

    // DTOs for Preview API
    public static class PreviewPlansResponse {
        private boolean hasAffectedPlans;
        private List<PlanSummary> plans;

        public PreviewPlansResponse() {}

        public boolean isHasAffectedPlans() { return hasAffectedPlans; }
        public void setHasAffectedPlans(boolean hasAffectedPlans) { this.hasAffectedPlans = hasAffectedPlans; }
        public List<PlanSummary> getPlans() { return plans; }
        public void setPlans(List<PlanSummary> plans) { this.plans = plans; }
    }

    public static class PlanSummary {
        private Long planId;
        private String planCode;
        private String planName;
        private String planType;
        private int affectedDeviceCount;
        private long estimatedAffectedRecords;

        public PlanSummary() {}

        public Long getPlanId() { return planId; }
        public void setPlanId(Long planId) { this.planId = planId; }
        public String getPlanCode() { return planCode; }
        public void setPlanCode(String planCode) { this.planCode = planCode; }
        public String getPlanName() { return planName; }
        public void setPlanName(String planName) { this.planName = planName; }
        public String getPlanType() { return planType; }
        public void setPlanType(String planType) { this.planType = planType; }
        public int getAffectedDeviceCount() { return affectedDeviceCount; }
        public void setAffectedDeviceCount(int affectedDeviceCount) { this.affectedDeviceCount = affectedDeviceCount; }
        public long getEstimatedAffectedRecords() { return estimatedAffectedRecords; }
        public void setEstimatedAffectedRecords(long estimatedAffectedRecords) { this.estimatedAffectedRecords = estimatedAffectedRecords; }
    }

}
