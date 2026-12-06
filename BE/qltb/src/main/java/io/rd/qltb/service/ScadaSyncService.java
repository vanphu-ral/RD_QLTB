package io.rd.qltb.service;

import io.rd.qltb.config.ConstantStatusGlobal;
import io.rd.qltb.domain.Device;
import io.rd.qltb.domain.Line;
import io.rd.qltb.repos.DeviceRepository;
import io.rd.qltb.repos.LineRepository;
import java.util.Objects;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

/**
 * Service đẩy thông tin Thiết bị mới và Dây chuyền sang SCADA / RD_Report.
 */
@Service
@Slf4j
public class ScadaSyncService {

    static final int DESCRIPTION_MAX_LENGTH = 500;
    private static final int TIMEOUT_MS = 5000;
    private static final String SCADA_ERROR_PREFIX = "Chưa đồng bộ được với SCADA do lỗi kết nối";

    private final DeviceRepository deviceRepository;
    private final LineRepository lineRepository;
    private final RestTemplate restTemplate;
    private final String scadaAssetUrl;
    private final String scadaProductionLineUrl;

    @Autowired
    public ScadaSyncService(
            final DeviceRepository deviceRepository,
            final LineRepository lineRepository,
            @Value("${scada.asset.url:http://192.168.68.86:9091/scada/publicApis/asset}") final String scadaAssetUrl,
            @Value("${scada.production-line.url:http://192.168.68.86:9091/scada/publicApis/production-line}") final String scadaProductionLineUrl) {
        this(deviceRepository, lineRepository, createDefaultRestTemplate(), scadaAssetUrl, scadaProductionLineUrl);
    }

    ScadaSyncService(
            final DeviceRepository deviceRepository,
            final LineRepository lineRepository,
            final RestTemplate restTemplate,
            final String scadaAssetUrl,
            final String scadaProductionLineUrl) {
        this.deviceRepository = deviceRepository;
        this.lineRepository = lineRepository;
        this.restTemplate = restTemplate;
        this.scadaAssetUrl = scadaAssetUrl;
        this.scadaProductionLineUrl = scadaProductionLineUrl;
    }

    private static RestTemplate createDefaultRestTemplate() {
        final SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(TIMEOUT_MS);
        factory.setReadTimeout(TIMEOUT_MS);
        return new RestTemplate(factory);
    }

    /**
     * Đẩy thiết bị mới tạo sang SCADA. Lỗi kết nối không làm rollback thiết bị,
     * mà ghi chú trực tiếp vào {@code Device.description}.
     */
    public void syncNewDevice(final Device device) {
        if (device == null || !Boolean.TRUE.equals(device.getIsMappingScada())) {
            return;
        }
        final ScadaAssetRequest payload = new ScadaAssetRequest(
                device.getCode(),
                "stage",
                device.getName(),
                "");
        try {
            postJson(scadaAssetUrl, payload);
            log.info("Đã đồng bộ thiết bị {} sang SCADA thành công", device.getCode());
        } catch (Exception ex) {
            log.warn("Không thể đồng bộ thiết bị {} sang SCADA: {}", device.getCode(), ex.getMessage());
            device.setDescription(appendScadaErrorNote(device.getDescription(), ex.getMessage()));
            deviceRepository.save(device);
        }
    }

    /**
     * Đẩy thông tin dây chuyền sang SCADA/RD_Report (upsert theo {@code code}).
     * Lỗi kết nối không làm rollback dây chuyền, mà ghi chú trực tiếp vào {@code Line.description}.
     */
    public void syncProductionLine(final Line line) {
        if (line == null
                || line.getCode() == null
                || line.getCode().isBlank()
                || Objects.equals(line.getStatus(), ConstantStatusGlobal.DELETED)) {
            return;
        }
        final ScadaProductionLineRequest payload = new ScadaProductionLineRequest(
                line.getCode(),
                line.getName(),
                line.getDescription(),
                line.getComputingProductivity(),
                line.getCycleTime(),
                line.getEmployeeEnroll(),
                line.getMaxDailyOutput(),
                line.getMaxShiftOutput(),
                line.getBatchesPerDay(),
                line.getLineType(),
                line.getStageArrange(),
                line.getOperationSetup());
        try {
            postJson(scadaProductionLineUrl, payload);
            log.info("Đã đồng bộ dây chuyền {} sang SCADA thành công", line.getCode());
        } catch (Exception ex) {
            log.warn("Không thể đồng bộ dây chuyền {} sang SCADA: {}", line.getCode(), ex.getMessage());
            line.setDescription(appendScadaErrorNote(line.getDescription(), ex.getMessage()));
            lineRepository.save(line);
        }
    }

    private void postJson(final String url, final Object payload) {
        final HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        final HttpEntity<Object> request = new HttpEntity<>(payload, headers);
        restTemplate.postForEntity(url, request, String.class);
    }

    static String appendScadaErrorNote(final String currentDescription, final String errorMessage) {
        final String reason = (errorMessage == null || errorMessage.isBlank())
                ? "không xác định"
                : errorMessage.trim();
        final String note = SCADA_ERROR_PREFIX + " (" + reason + ")";
        final String combined;
        if (currentDescription == null || currentDescription.isBlank()) {
            combined = note;
        } else {
            combined = currentDescription.trim() + "\n" + note;
        }
        if (combined.length() <= DESCRIPTION_MAX_LENGTH) {
            return combined;
        }
        return combined.substring(0, DESCRIPTION_MAX_LENGTH - 3) + "...";
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ScadaAssetRequest {
        private String name;
        private String type;
        private String label;
        private String description;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ScadaProductionLineRequest {
        private String code;
        private String name;
        private String description;
        private Integer computingProductivity;
        private Double cycleTime;
        private Integer employeeEnroll;
        private Double maxDailyOutput;
        private Double maxShiftOutput;
        private Double batchesPerDay;
        private String lineType;
        private String stageArrange;
        private String operationSetup;
    }
}
