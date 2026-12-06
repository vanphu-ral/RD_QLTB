package io.rd.qltb.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.rd.qltb.config.ConstantStatusGlobal;
import io.rd.qltb.domain.Device;
import io.rd.qltb.domain.Line;
import io.rd.qltb.repos.DeviceRepository;
import io.rd.qltb.repos.LineRepository;
import io.rd.qltb.service.LineDeviceSyncService.OperationSetupItem;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class LineDeviceSyncServiceTest {

    private DeviceRepository deviceRepository;
    private LineRepository lineRepository;
    private ObjectMapper objectMapper;
    private ScadaSyncService scadaSyncService;
    private LineDeviceSyncService syncService;

    @BeforeEach
    void setUp() {
        deviceRepository = mock(DeviceRepository.class);
        lineRepository = mock(LineRepository.class);
        objectMapper = new ObjectMapper();
        scadaSyncService = mock(ScadaSyncService.class);
        syncService = new LineDeviceSyncService(deviceRepository, lineRepository, objectMapper, scadaSyncService);
    }

    @Test
    @DisplayName("Trigger A: Tạo/sửa Thiết bị gán Line -> append dòng mới ở cuối và cập nhật stageArrange")
    void syncFromDeviceChange_appendsNewRowWhenLineAssigned() throws Exception {
        Line line = buildLine(1L, "L1", "[{\"type\":\"Type 1\",\"stageNum\":\"1\",\"processMachineCode\":\"M-01\",\"input\":1,\"output\":0}]");
        Device device = buildDevice(10L, "M-02", "Type 5", line);

        syncService.syncFromDeviceChange(device, null);

        List<OperationSetupItem> rows = parseRows(line.getOperationSetup());
        assertEquals(2, rows.size());
        assertEquals("M-02", rows.get(1).getProcessMachineCode());
        assertEquals("Type 5", rows.get(1).getType());
        assertEquals("2", rows.get(1).getStageNum());
        assertEquals("M-01,M-02", line.getStageArrange());
        verify(lineRepository).save(line);
        verify(scadaSyncService).syncProductionLine(line);
    }

    @Test
    @DisplayName("Trigger A: Đã có dòng cùng processMachineCode -> không tạo trùng, điền type khi dòng trống")
    void syncFromDeviceChange_doesNotDuplicateAndFillsEmptyType() throws Exception {
        Line line = buildLine(1L, "L1", "[{\"type\":\"\",\"stageNum\":\"1\",\"processMachineCode\":\"M-01\",\"input\":0,\"output\":0}]");
        Device device = buildDevice(10L, "M-01", "Type 7", line);

        syncService.syncFromDeviceChange(device, line);

        List<OperationSetupItem> rows = parseRows(line.getOperationSetup());
        assertEquals(1, rows.size());
        assertEquals("Type 7", rows.get(0).getType());
        assertEquals("M-01", line.getStageArrange());
    }

    @Test
    @DisplayName("Trigger B: Chuyển Thiết bị sang Line khác -> xóa ở Line cũ, thêm ở Line mới")
    void syncFromDeviceChange_movesDeviceFromOldLineToNewLine() throws Exception {
        Line oldLine = buildLine(1L, "L1", "[{\"type\":\"Type 2\",\"stageNum\":\"1\",\"processMachineCode\":\"M-01\",\"input\":0,\"output\":0},{\"type\":\"Type 3\",\"stageNum\":\"2\",\"processMachineCode\":\"M-02\",\"input\":0,\"output\":0}]");
        Line newLine = buildLine(2L, "L2", "[]");
        Device device = buildDevice(10L, "M-01", "Type 2", newLine);

        syncService.syncFromDeviceChange(device, oldLine);

        List<OperationSetupItem> oldRows = parseRows(oldLine.getOperationSetup());
        assertEquals(1, oldRows.size());
        assertEquals("M-02", oldRows.get(0).getProcessMachineCode());
        assertEquals("1", oldRows.get(0).getStageNum());
        assertEquals("M-02", oldLine.getStageArrange());

        List<OperationSetupItem> newRows = parseRows(newLine.getOperationSetup());
        assertEquals(1, newRows.size());
        assertEquals("M-01", newRows.get(0).getProcessMachineCode());
        assertEquals("M-01", newLine.getStageArrange());
    }

    @Test
    @DisplayName("Trigger B: Bỏ Line (null) -> xóa dòng khỏi Line cũ")
    void syncFromDeviceChange_removesFromOldLineWhenCleared() throws Exception {
        Line oldLine = buildLine(1L, "L1", "[{\"type\":\"Type 2\",\"stageNum\":\"1\",\"processMachineCode\":\"M-01\",\"input\":0,\"output\":0}]");
        Device device = buildDevice(10L, "M-01", "Type 2", null);

        syncService.syncFromDeviceChange(device, oldLine);

        assertEquals("[]", oldLine.getOperationSetup());
        assertEquals("", oldLine.getStageArrange());
        verify(lineRepository).save(oldLine);
    }

    @Test
    @DisplayName("Case lỗi: Gán Thiết bị vào Line đã DELETED -> chặn với ResponseStatusException")
    void syncFromDeviceChange_throwsWhenTargetLineDeleted() {
        Line deletedLine = buildLine(9L, "L-DEL", "[]");
        deletedLine.setStatus(ConstantStatusGlobal.DELETED);
        Device device = buildDevice(10L, "M-01", "Type 1", deletedLine);

        assertThrows(ResponseStatusException.class, () -> syncService.syncFromDeviceChange(device, null));
    }

    @Test
    @DisplayName("Trigger C: Lưu Line gán Device.line và điền machineType khi trống (chuẩn hóa số -> Type N)")
    void syncFromLineSave_assignsLineAndFillsEmptyDeviceType() {
        Line line = buildLine(1L, "L1", "[{\"type\":\"9\",\"stageNum\":\"1\",\"processMachineCode\":\"M-01\",\"input\":true,\"output\":false}]");
        Device device = buildDevice(10L, "M-01", null, null);

        when(deviceRepository.findByCodeInAndStatusNot(anyCollection(), eq(ConstantStatusGlobal.DELETED)))
                .thenReturn(List.of(device));

        syncService.syncFromLineSave(line, null);

        assertEquals(line, device.getLine());
        assertEquals("Type 9", device.getMachineType());
        verify(deviceRepository).saveAll(any());
        verify(lineRepository).save(line);
    }

    @Test
    @DisplayName("Trigger C: Quy tắc Type chỉ điền khi trống - không ghi đè machineType đã có")
    void syncFromLineSave_preservesExistingDeviceTypeAndFillsEmptyRowType() throws Exception {
        Line line = buildLine(1L, "L1", "["
                + "{\"type\":\"Type 9\",\"stageNum\":\"1\",\"processMachineCode\":\"M-01\",\"input\":0,\"output\":0},"
                + "{\"type\":\"\",\"stageNum\":\"2\",\"processMachineCode\":\"M-02\",\"input\":0,\"output\":0}"
                + "]");
        Device dev1 = buildDevice(10L, "M-01", "Type 3", line);
        Device dev2 = buildDevice(11L, "M-02", "Type 4", null);

        when(deviceRepository.findByCodeInAndStatusNot(anyCollection(), eq(ConstantStatusGlobal.DELETED)))
                .thenReturn(List.of(dev1, dev2));

        syncService.syncFromLineSave(line, null);

        assertEquals("Type 3", dev1.getMachineType());
        List<OperationSetupItem> rows = parseRows(line.getOperationSetup());
        assertEquals("Type 4", rows.get(1).getType());
    }

    @Test
    @DisplayName("Trigger D: Xóa thiết bị khỏi cấu hình Line -> gỡ Device.line = null")
    void syncFromLineSave_unlinksRemovedDevice() {
        Line line = buildLine(1L, "L1", "[]");
        String previousJson = "[{\"type\":\"Type 1\",\"stageNum\":\"1\",\"processMachineCode\":\"M-01\",\"input\":0,\"output\":0}]";
        Device removed = buildDevice(10L, "M-01", "Type 1", line);

        when(deviceRepository.findByCodeInAndStatusNot(anyCollection(), eq(ConstantStatusGlobal.DELETED)))
                .thenReturn(List.of(removed));

        syncService.syncFromLineSave(line, previousJson);

        assertNull(removed.getLine());
        verify(deviceRepository).saveAll(any());
    }

    @Test
    @DisplayName("Case lỗi: JSON hỏng không crash, dedupe mã trùng và bỏ qua mã thiết bị không tồn tại")
    void syncFromLineSave_handlesMalformedJsonDedupeAndMissingCode() throws Exception {
        Line line = buildLine(1L, "L1", "["
                + "{\"type\":\"Type 1\",\"stageNum\":\"1\",\"processMachineCode\":\"UNKNOWN\",\"input\":0,\"output\":0},"
                + "{\"type\":\"Type 2\",\"stageNum\":\"2\",\"processMachineCode\":\"UNKNOWN\",\"input\":0,\"output\":0}"
                + "]");

        when(deviceRepository.findByCodeInAndStatusNot(anyCollection(), eq(ConstantStatusGlobal.DELETED)))
                .thenReturn(List.of());

        syncService.syncFromLineSave(line, "{bad-json");

        List<OperationSetupItem> rows = parseRows(line.getOperationSetup());
        assertEquals(1, rows.size());
        assertEquals("Type 1", rows.get(0).getType());
        assertTrue(line.getStageArrange().equals("UNKNOWN"));
        verify(lineRepository).save(line);
        verify(scadaSyncService).syncProductionLine(line);
    }

    private Line buildLine(Long id, String code, String operationSetup) {
        Line line = new Line();
        line.setId(id);
        line.setCode(code);
        line.setStatus(ConstantStatusGlobal.APPROVED);
        line.setOperationSetup(operationSetup);
        return line;
    }

    private Device buildDevice(Long id, String code, String machineType, Line line) {
        Device device = new Device();
        device.setId(id);
        device.setCode(code);
        device.setMachineType(machineType);
        device.setLine(line);
        device.setStatus(ConstantStatusGlobal.APPROVED);
        return device;
    }

    private List<OperationSetupItem> parseRows(String json) throws Exception {
        return objectMapper.readValue(json, new TypeReference<List<OperationSetupItem>>() {});
    }
}
