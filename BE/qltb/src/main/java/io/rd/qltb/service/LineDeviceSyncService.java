package io.rd.qltb.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.rd.qltb.config.ConstantStatusGlobal;
import io.rd.qltb.domain.Device;
import io.rd.qltb.domain.Line;
import io.rd.qltb.repos.DeviceRepository;
import io.rd.qltb.repos.LineRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Service đồng bộ 2 chiều giữa {@link Device} (line, machineType) và {@link Line} (operationSetup, stageArrange).
 */
@Service
@Slf4j
public class LineDeviceSyncService {

    private final DeviceRepository deviceRepository;
    private final LineRepository lineRepository;
    private final ObjectMapper objectMapper;
    private final ScadaSyncService scadaSyncService;

    public LineDeviceSyncService(
            final DeviceRepository deviceRepository,
            final LineRepository lineRepository,
            final ObjectMapper objectMapper,
            final ScadaSyncService scadaSyncService) {
        this.deviceRepository = deviceRepository;
        this.lineRepository = lineRepository;
        this.objectMapper = objectMapper;
        this.scadaSyncService = scadaSyncService;
    }

    /**
     * Đồng bộ từ phía Thiết bị sang Dây chuyền sau khi tạo/cập nhật Thiết bị.
     */
    public void syncFromDeviceChange(final Device savedDevice, final Line previousLine) {
        if (savedDevice == null || isBlank(savedDevice.getCode())) {
            return;
        }
        final Line newLine = savedDevice.getLine();
        if (newLine != null && Objects.equals(newLine.getStatus(), ConstantStatusGlobal.DELETED)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Không thể gán thiết bị vào dây chuyền đã bị xóa");
        }

        final String deviceCode = savedDevice.getCode().trim();
        final boolean lineChanged = previousLine != null
                && (newLine == null || !Objects.equals(previousLine.getId(), newLine.getId()));

        if (lineChanged) {
            final List<OperationSetupItem> prevRows = parseOperationSetup(previousLine.getOperationSetup());
            final boolean removed = prevRows.removeIf(
                    row -> deviceCode.equals(trimToEmpty(row.getProcessMachineCode())));
            if (removed) {
                recomputeAndSerialize(previousLine, prevRows);
                lineRepository.save(previousLine);
                scadaSyncService.syncProductionLine(previousLine);
            }
        }

        if (newLine != null) {
            final List<OperationSetupItem> newRows = parseOperationSetup(newLine.getOperationSetup());
            final String deviceType = normalizeType(savedDevice.getMachineType());
            OperationSetupItem existing = null;
            for (OperationSetupItem row : newRows) {
                if (deviceCode.equals(trimToEmpty(row.getProcessMachineCode()))) {
                    existing = row;
                    break;
                }
            }
            if (existing != null) {
                if (isBlank(existing.getType()) && !isBlank(deviceType)) {
                    existing.setType(deviceType);
                }
            } else {
                newRows.add(new OperationSetupItem(
                        deviceType,
                        String.valueOf(newRows.size() + 1),
                        deviceCode,
                        0,
                        0));
            }
            recomputeAndSerialize(newLine, newRows);
            lineRepository.save(newLine);
            scadaSyncService.syncProductionLine(newLine);
        }
    }

    /**
     * Đồng bộ từ phía Dây chuyền sang Thiết bị sau khi tạo/cập nhật Dây chuyền.
     */
    public void syncFromLineSave(final Line savedLine, final String previousOperationSetupJson) {
        if (savedLine == null) {
            return;
        }
        final List<OperationSetupItem> oldRows = parseOperationSetup(previousOperationSetupJson);
        final Set<String> oldCodes = extractCodes(oldRows);

        final List<OperationSetupItem> currentRows = parseOperationSetup(savedLine.getOperationSetup());
        final Set<String> newCodes = extractCodes(currentRows);

        final Set<String> allCodes = new LinkedHashSet<>(newCodes);
        allCodes.addAll(oldCodes);

        if (!allCodes.isEmpty()) {
            final Map<String, Device> deviceByCode = deviceRepository
                    .findByCodeInAndStatusNot(allCodes, ConstantStatusGlobal.DELETED)
                    .stream()
                    .filter(d -> !isBlank(d.getCode()))
                    .collect(Collectors.toMap(
                            d -> d.getCode().trim(),
                            d -> d,
                            (first, second) -> first,
                            LinkedHashMap::new));

            final List<Device> devicesToSave = new ArrayList<>();
            for (OperationSetupItem row : currentRows) {
                final String code = trimToEmpty(row.getProcessMachineCode());
                if (code.isEmpty()) {
                    continue;
                }
                final Device device = deviceByCode.get(code);
                if (device == null) {
                    log.warn("Không tìm thấy thiết bị với mã {} khi đồng bộ dây chuyền {}", code, savedLine.getCode());
                    continue;
                }
                boolean changed = false;
                if (device.getLine() == null || !Objects.equals(device.getLine().getId(), savedLine.getId())) {
                    device.setLine(savedLine);
                    changed = true;
                }
                final String rowType = normalizeType(row.getType());
                final String devType = normalizeType(device.getMachineType());
                if (devType.isEmpty() && !rowType.isEmpty()) {
                    device.setMachineType(rowType);
                    changed = true;
                } else if (rowType.isEmpty() && !devType.isEmpty()) {
                    row.setType(devType);
                }
                if (changed) {
                    devicesToSave.add(device);
                }
            }

            for (String oldCode : oldCodes) {
                if (newCodes.contains(oldCode)) {
                    continue;
                }
                final Device removedDevice = deviceByCode.get(oldCode);
                if (removedDevice != null
                        && removedDevice.getLine() != null
                        && Objects.equals(removedDevice.getLine().getId(), savedLine.getId())) {
                    removedDevice.setLine(null);
                    devicesToSave.add(removedDevice);
                }
            }

            if (!devicesToSave.isEmpty()) {
                deviceRepository.saveAll(devicesToSave);
            }
        }

        recomputeAndSerialize(savedLine, currentRows);
        lineRepository.save(savedLine);
        scadaSyncService.syncProductionLine(savedLine);
    }

    private List<OperationSetupItem> parseOperationSetup(final String json) {
        if (isBlank(json)) {
            return new ArrayList<>();
        }
        try {
            final List<OperationSetupItem> parsed = objectMapper.readValue(
                    json, new TypeReference<List<OperationSetupItem>>() {});
            if (parsed == null) {
                return new ArrayList<>();
            }
            // Dedupe theo processMachineCode (giữ dòng đầu tiên), vẫn giữ các dòng chưa chọn thiết bị
            final List<OperationSetupItem> result = new ArrayList<>();
            final Set<String> seenCodes = new LinkedHashSet<>();
            for (OperationSetupItem item : parsed) {
                if (item == null) {
                    continue;
                }
                final String code = trimToEmpty(item.getProcessMachineCode());
                if (!code.isEmpty() && !seenCodes.add(code)) {
                    continue;
                }
                item.setType(normalizeType(item.getType()));
                item.setProcessMachineCode(code);
                if (item.getInput() == null) {
                    item.setInput(0);
                }
                if (item.getOutput() == null) {
                    item.setOutput(0);
                }
                result.add(item);
            }
            return result;
        } catch (JsonProcessingException ex) {
            log.warn("JSON operationSetup không hợp lệ, coi như danh sách rỗng: {}", ex.getMessage());
            return new ArrayList<>();
        }
    }

    private void recomputeAndSerialize(final Line line, final List<OperationSetupItem> rows) {
        final List<String> arrangeCodes = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            final OperationSetupItem row = rows.get(i);
            row.setStageNum(String.valueOf(i + 1));
            row.setType(normalizeType(row.getType()));
            final String code = trimToEmpty(row.getProcessMachineCode());
            row.setProcessMachineCode(code);
            if (row.getInput() == null) {
                row.setInput(0);
            }
            if (row.getOutput() == null) {
                row.setOutput(0);
            }
            if (!code.isEmpty()) {
                arrangeCodes.add(code);
            }
        }
        line.setStageArrange(String.join(",", arrangeCodes));
        try {
            line.setOperationSetup(objectMapper.writeValueAsString(rows));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không thể serialize operationSetup cho dây chuyền " + line.getCode(), ex);
        }
    }

    private Set<String> extractCodes(final List<OperationSetupItem> rows) {
        final Set<String> codes = new LinkedHashSet<>();
        for (OperationSetupItem row : rows) {
            final String code = trimToEmpty(row.getProcessMachineCode());
            if (!code.isEmpty()) {
                codes.add(code);
            }
        }
        return codes;
    }

    static String normalizeType(final String value) {
        if (isBlank(value)) {
            return "";
        }
        final String trimmed = value.trim();
        if (trimmed.matches("^\\d+$")) {
            return "Type " + trimmed;
        }
        return trimmed;
    }

    private static boolean isBlank(final String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String trimToEmpty(final String value) {
        return value == null ? "" : value.trim();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class OperationSetupItem {

        private String type = "";
        private String stageNum = "";
        private String processMachineCode = "";
        private Integer input = 0;
        private Integer output = 0;

        @JsonSetter("input")
        public void setInputFromJson(final Object value) {
            this.input = parseBinaryFlag(value);
        }

        @JsonSetter("output")
        public void setOutputFromJson(final Object value) {
            this.output = parseBinaryFlag(value);
        }

        private static Integer parseBinaryFlag(final Object value) {
            if (value == null) {
                return 0;
            }
            if (value instanceof Boolean b) {
                return b ? 1 : 0;
            }
            if (value instanceof Number n) {
                return n.intValue() != 0 ? 1 : 0;
            }
            final String s = value.toString().trim();
            return ("1".equals(s) || "true".equalsIgnoreCase(s)) ? 1 : 0;
        }
    }
}
