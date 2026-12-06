package io.rd.qltb.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import io.rd.qltb.config.GlobalConfig;
import io.rd.qltb.domain.Device;
import io.rd.qltb.model.DeviceDTO;
import io.rd.qltb.repos.BranchRepository;
import io.rd.qltb.repos.DeviceGroupRepository;
import io.rd.qltb.repos.DeviceRepository;
import io.rd.qltb.repos.LineRepository;
import io.rd.qltb.repos.PlanResultDetailRepository;
import io.rd.qltb.repos.PlanResultRepository;
import io.rd.qltb.repos.TeamRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

class DeviceServiceMappingTest {

    private DeviceService deviceService;

    @BeforeEach
    void setUp() {
        deviceService = new DeviceService(
                mock(EntityManager.class),
                mock(DeviceRepository.class),
                mock(DeviceGroupRepository.class),
                mock(DeviceGroupService.class),
                mock(LineRepository.class),
                mock(BranchRepository.class),
                mock(TeamRepository.class),
                mock(ApplicationEventPublisher.class),
                mock(GlobalConfig.class),
                mock(PlanResultDetailRepository.class),
                mock(PlanResultRepository.class),
                mock(LineDeviceSyncService.class),
                mock(ScadaSyncService.class));
    }

    @Test
    @DisplayName("mapToDTO sao chép đúng modelCode và machineType")
    void mapToDTO_copiesModelCodeAndMachineType() {
        Device device = new Device();
        device.setModelCode("MODEL-001");
        device.setMachineType("Type 5");

        DeviceDTO dto = deviceService.mapToDTO(device, new DeviceDTO());

        assertEquals("MODEL-001", dto.getModelCode());
        assertEquals("Type 5", dto.getMachineType());
    }

    @Test
    @DisplayName("mapToEntity sao chép đúng modelCode và machineType")
    void mapToEntity_copiesModelCodeAndMachineType() {
        DeviceDTO dto = new DeviceDTO();
        dto.setModelCode("MODEL-002");
        dto.setMachineType("Type 18");

        Device device = new Device();
        ReflectionTestUtils.invokeMethod(deviceService, "mapToEntity", dto, device);

        assertEquals("MODEL-002", device.getModelCode());
        assertEquals("Type 18", device.getMachineType());
    }
}
