package io.rd.qltb.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;


@Entity
@Table(name = "\"Lines\"")
@Getter
@Setter
public class Line {

    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String code;

    @Column(nullable = false, length = 200,unique = true)
    private String name;

    @Column(length = 500, name = "\"description\"")
    private String description;

    @Column
    private String manager;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @Column
    private String createdBy;

    @Column
    private String updatedBy;

    @Column
    private Integer status;

    @Column(name = "computing_productivity")
    private Integer computingProductivity;

    @Column(name = "cycle_time")
    private Double cycleTime;

    @Column(name = "employee_enroll")
    private Integer employeeEnroll;

    @Column(name = "max_daily_output")
    private Double maxDailyOutput;

    @Column(name = "max_shift_output")
    private Double maxShiftOutput;

    @Column(name = "batches_per_day")
    private Double batchesPerDay;

    @Column(name = "line_type")
    private String lineType;

    @Column(name = "stage_arrange")
    private String stageArrange;

    @Column(name = "operation_setup", columnDefinition = "TEXT")
    private String operationSetup;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "team_id")
    private Team team;

    @OneToMany(mappedBy = "line")
    private Set<Device> lineDevices = new HashSet<>();

}
