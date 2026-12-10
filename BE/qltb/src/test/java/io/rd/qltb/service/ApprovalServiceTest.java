package io.rd.qltb.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.rd.qltb.domain.Approval;
import io.rd.qltb.domain.ApprovalGroupUser;
import io.rd.qltb.model.ApprovalDTO;
import io.rd.qltb.model.ApprovalResponseDTO;
import io.rd.qltb.repos.ApprovalGroupRepository;
import io.rd.qltb.repos.ApprovalGroupUserRepository;
import io.rd.qltb.repos.ApprovalRepository;
import io.rd.qltb.repos.ApprovalRoundRepository;
import io.rd.qltb.repos.ApprovalWorkflowRepository;
import io.rd.qltb.repos.GroupApprovalNameRepository;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;

class ApprovalServiceTest {

    private JdbcTemplate jdbcTemplate;
    private ApprovalRepository approvalRepository;
    private ApprovalGroupUserRepository approvalGroupUserRepository;
    private ApprovalService approvalService;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        approvalRepository = mock(ApprovalRepository.class);
        approvalGroupUserRepository = mock(ApprovalGroupUserRepository.class);
        approvalService = new ApprovalService(
                jdbcTemplate,
                approvalRepository,
                mock(ApprovalWorkflowRepository.class),
                approvalGroupUserRepository,
                mock(ApprovalRoundRepository.class),
                mock(ApprovalGroupRepository.class),
                mock(GroupApprovalNameRepository.class));
    }

    @Test
    @DisplayName("getAllFromTableByUserName không lỗi khi user chưa thuộc nhóm duyệt nào")
    void getAllFromTableByUserName_withoutApprovalGroup_queriesByUsername() {
        when(approvalGroupUserRepository.findAllByUsername("totruong"))
                .thenReturn(Collections.emptyList());
        when(approvalRepository.findApprovalsByUsername("totruong"))
                .thenReturn(Collections.emptyList());

        List<ApprovalResponseDTO> result = approvalService.getAllFromTableByUserName("totruong");

        assertTrue(result.isEmpty());
        verify(approvalRepository).findApprovalsByUsername("totruong");
        verify(approvalRepository, never()).findApprovalsByUserIds(any(), anyString());
    }

    @Test
    @DisplayName("getAllFromTableByUserName gọi findApprovalsByUserIds khi user có nhóm duyệt")
    void getAllFromTableByUserName_withApprovalGroup_queriesByUserIdsAndUsername() {
        ApprovalGroupUser groupUser = new ApprovalGroupUser();
        groupUser.setId(10L);
        when(approvalGroupUserRepository.findAllByUsername("topho"))
                .thenReturn(List.of(groupUser));
        when(approvalRepository.findApprovalsByUserIds(List.of(10L), "topho"))
                .thenReturn(Collections.emptyList());

        List<ApprovalResponseDTO> result = approvalService.getAllFromTableByUserName("topho");

        assertTrue(result.isEmpty());
        verify(approvalRepository).findApprovalsByUserIds(List.of(10L), "topho");
    }

    @Test
    @DisplayName("update cho plan_details lưu người thực tế đã duyệt và save trước khi đếm duyệt")
    void update_planDetailsApproved_recordsActualSignerAndSavesBeforeCounting() {
        Approval existing = new Approval();
        existing.setId(100L);
        existing.setEntityType("plan_details");
        existing.setEntityId(55L);
        existing.setUsername("totruong,topho");
        existing.setStatus(1);
        existing.setCreatedAt(LocalDateTime.now());
        existing.setUpdatedAt(LocalDateTime.now());

        when(approvalRepository.findById(100L)).thenReturn(Optional.of(existing));
        when(approvalRepository.getNumberOfApproveEntity(55L, "plan_details")).thenReturn(1);

        ApprovalDTO dto = new ApprovalDTO();
        dto.setEntityType("plan_details");
        dto.setEntityId(55L);
        dto.setUsername("totruong,topho");
        dto.setStatus(3);
        dto.setCreatedAt(existing.getCreatedAt());
        dto.setUpdatedAt(existing.getUpdatedAt());

        approvalService.update(100L, dto, "topho");

        assertEquals("topho", existing.getUsername());
        assertEquals("topho", existing.getUpdatedBy());
        assertEquals(3, existing.getStatus());

        InOrder inOrder = Mockito.inOrder(approvalRepository, jdbcTemplate);
        inOrder.verify(approvalRepository).save(existing);
        inOrder.verify(approvalRepository).getNumberOfApproveEntity(55L, "plan_details");
        inOrder.verify(jdbcTemplate).update(
                "UPDATE plan_details SET status = ? WHERE id = ? AND (status IS NULL OR status NOT IN (?, ?))",
                3, 55L, 4, 5);
    }
}
