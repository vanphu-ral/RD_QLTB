package io.rd.qltb.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.rd.qltb.config.ConstantStatusGlobal;
import io.rd.qltb.domain.Device;
import io.rd.qltb.domain.Line;
import io.rd.qltb.repos.DeviceRepository;
import io.rd.qltb.repos.LineRepository;
import io.rd.qltb.service.ScadaSyncService.ScadaAssetRequest;
import io.rd.qltb.service.ScadaSyncService.ScadaProductionLineRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

class ScadaSyncServiceTest {

    private static final String SCADA_URL = "http://192.168.68.86:9091/scada/publicApis/asset";
    private static final String LINE_URL = "http://192.168.68.86:9091/scada/publicApis/production-line";

    private DeviceRepository deviceRepository;
    private LineRepository lineRepository;
    private RestTemplate restTemplate;
    private ScadaSyncService scadaSyncService;

    @BeforeEach
    void setUp() {
        deviceRepository = mock(DeviceRepository.class);
        lineRepository = mock(LineRepository.class);
        restTemplate = mock(RestTemplate.class);
        scadaSyncService = new ScadaSyncService(deviceRepository, lineRepository, restTemplate, SCADA_URL, LINE_URL);
    }

    @Test
    @DisplayName("Không tích isMappingScada (false/null) -> không gọi API SCADA")
    void syncNewDevice_skipsWhenNotMappedToScada() {
        Device d1 = new Device();
        d1.setCode("DEV-000001");
        d1.setIsMappingScada(false);

        Device d2 = new Device();
        d2.setCode("DEV-000002");
        d2.setIsMappingScada(null);

        scadaSyncService.syncNewDevice(d1);
        scadaSyncService.syncNewDevice(d2);

        verifyNoInteractions(restTemplate);
        verify(deviceRepository, never()).save(any());
    }

    @Test
    @DisplayName("Có tích isMappingScada -> gọi POST đúng payload, giữ nguyên description")
    @SuppressWarnings("unchecked")
    void syncNewDevice_postsExpectedPayloadWhenMapped() {
        Device device = new Device();
        device.setCode("KHACHIEUTEST-000001");
        device.setName("Máy kiểm tra - KHACHIEUTEST-000001");
        device.setIsMappingScada(true);
        device.setDescription("Mô tả gốc");

        when(restTemplate.postForEntity(eq(SCADA_URL), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("OK"));

        scadaSyncService.syncNewDevice(device);

        ArgumentCaptor<HttpEntity<ScadaAssetRequest>> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(eq(SCADA_URL), captor.capture(), eq(String.class));

        ScadaAssetRequest body = captor.getValue().getBody();
        assertEquals("KHACHIEUTEST-000001", body.getName());
        assertEquals("stage", body.getType());
        assertEquals("Máy kiểm tra - KHACHIEUTEST-000001", body.getLabel());
        assertEquals("", body.getDescription());
        assertNull(captor.getValue().getHeaders().getFirst("Authorization"));
        assertEquals("Mô tả gốc", device.getDescription());
        verify(deviceRepository, never()).save(any());
    }

    @Test
    @DisplayName("SCADA lỗi kết nối -> không throw, ghi chú lỗi vào description và lưu device")
    @SuppressWarnings("unchecked")
    void syncNewDevice_notesErrorInDescriptionWhenScadaFails() {
        Device device = new Device();
        device.setCode("DEV-000003");
        device.setName("Máy hàn");
        device.setIsMappingScada(true);
        device.setDescription(null);

        when(restTemplate.postForEntity(eq(SCADA_URL), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new ResourceAccessException("Connection refused"));

        scadaSyncService.syncNewDevice(device);

        assertTrue(device.getDescription().contains("Chưa đồng bộ được với SCADA do lỗi kết nối"));
        assertTrue(device.getDescription().contains("Connection refused"));
        assertTrue(device.getDescription().length() <= ScadaSyncService.DESCRIPTION_MAX_LENGTH);
        verify(deviceRepository).save(device);
    }

    @Test
    @DisplayName("Description quá dài khi nối lỗi SCADA -> cắt gọn không vượt quá 500 ký tự")
    void appendScadaErrorNote_truncatesToMaxLength() {
        String longDesc = "A".repeat(480);
        String result = ScadaSyncService.appendScadaErrorNote(longDesc, "Timeout after 5000ms");

        assertEquals(ScadaSyncService.DESCRIPTION_MAX_LENGTH, result.length());
        assertTrue(result.endsWith("..."));
    }

    @Test
    @DisplayName("Lưu Dây chuyền -> POST đúng payload sang SCADA/RD_Report")
    @SuppressWarnings("unchecked")
    void syncProductionLine_postsExpectedPayload() {
        Line line = new Line();
        line.setCode("LINE-SMT-01");
        line.setName("Dây chuyền SMT 01");
        line.setDescription("Ghi chú");
        line.setComputingProductivity(1200);
        line.setCycleTime(12.5);
        line.setEmployeeEnroll(8);
        line.setMaxDailyOutput(20000.0);
        line.setMaxShiftOutput(10000.0);
        line.setBatchesPerDay(4.0);
        line.setLineType("line_SMT");
        line.setStageArrange("M-01");
        line.setOperationSetup("[{\"type\":\"Type 5\",\"stageNum\":\"1\",\"processMachineCode\":\"M-01\",\"input\":1,\"output\":0}]");
        line.setStatus(ConstantStatusGlobal.APPROVED);

        when(restTemplate.postForEntity(eq(LINE_URL), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("OK"));

        scadaSyncService.syncProductionLine(line);

        ArgumentCaptor<HttpEntity<ScadaProductionLineRequest>> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(eq(LINE_URL), captor.capture(), eq(String.class));

        ScadaProductionLineRequest body = captor.getValue().getBody();
        assertEquals("LINE-SMT-01", body.getCode());
        assertEquals("Dây chuyền SMT 01", body.getName());
        assertEquals("line_SMT", body.getLineType());
        assertEquals("M-01", body.getStageArrange());
        assertEquals(1200, body.getComputingProductivity());
        verify(lineRepository, never()).save(any());
    }

    @Test
    @DisplayName("Đẩy Dây chuyền lỗi kết nối -> không throw, ghi chú lỗi vào Line.description và lưu lại")
    @SuppressWarnings("unchecked")
    void syncProductionLine_notesErrorInDescriptionWhenFailed() {
        Line line = new Line();
        line.setCode("LINE-ERR");
        line.setName("Dây chuyền lỗi");
        line.setStatus(ConstantStatusGlobal.APPROVED);

        when(restTemplate.postForEntity(eq(LINE_URL), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new ResourceAccessException("Connection timed out"));

        scadaSyncService.syncProductionLine(line);

        assertTrue(line.getDescription().contains("Chưa đồng bộ được với SCADA do lỗi kết nối"));
        assertTrue(line.getDescription().contains("Connection timed out"));
        assertTrue(line.getDescription().length() <= ScadaSyncService.DESCRIPTION_MAX_LENGTH);
        verify(lineRepository).save(line);
    }
}
