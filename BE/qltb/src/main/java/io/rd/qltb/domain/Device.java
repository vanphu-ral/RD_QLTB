package io.rd.qltb.domain;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;


@Entity
@Table(name = "Devices")
@Getter
@Setter
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class Device {

    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String code;

    @Column(nullable = false, length = 150,unique = true)
    private String name;

    @Column
    private Integer numMaterialUse;

    @Column(length = 100)
    private String serialNumber;

    @Column
    private String source;

    @Column
    private LocalDate installationDate;

    @Column
    private String maintenanceCycle;

    @Column
    private LocalDateTime dateManufacture;

    @Column
    private Integer maintenanceTime;

    @Column
    private Integer depreciationPeriod;

    @Column
    private Integer depreciationPercentage;

    @Column( length = 50)
    private String unit;

    @Column(precision = 12, scale = 2)
    private BigDecimal price;

    @Column
    private Integer status;

    @Column
    private Integer state;

    @Column(length = 100)
    private String qrCode;

    @Column(length = 100)
    private String qrCodeImg;

    @Column(columnDefinition = "tinyint", length = 1)
    private Boolean isMappingScada;

    @Column
    private Integer isImportant;

    @Column
    private LocalDateTime timeRecieve;

    @Column
    private String img;

    @Column
    private String userManager;

    @Column(length = 500, name = "\"description\"")
    private String description;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @Column
    private String createdBy;
    @Column
    private String modelCode;

    @Column(name = "machine_type", length = 20)
    private String machineType;

    @Column
    private String updatedBy;

    @Column
    private String supplier;

    @ManyToOne(fetch = FetchType.LAZY)
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    @JoinColumn(name = "group_id")
    private DeviceGroup group;

    @ManyToOne(fetch = FetchType.LAZY)
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    @JoinColumn(name = "line_id")
    private Line line;

    @ManyToOne(fetch = FetchType.LAZY)
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @OneToMany(mappedBy = "device")
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    private Set<DeviceParameterUse> deviceDeviceParameterUses = new HashSet<>();

    @OneToMany(mappedBy = "device")
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    private Set<DeviceRelocationHistory> deviceDeviceRelocationHistories = new HashSet<>();

    @OneToMany(mappedBy = "device")
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    private Set<DeviceSupplyUsage> deviceDeviceSupplyUsages = new HashSet<>();

    @OneToMany(mappedBy = "device")
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    private Set<PlanDetail> devicePlanDetails = new HashSet<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "team_id")
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    private Team team;

}
