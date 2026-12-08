export class DeviceRelocationHistory {
    id?: number;
    oldFactoryId?: number;
    newFactoryId?: number;
    oldBranchId?: number;
    newBranchId?: number;
    oldTeamId?: number;
    newTeamId?: number;
    oldLineId?: number;
    newLineId?: number;
    reason?: string;
    movedAt?: Date;
    movedBy?: string;
    createdAt?: Date;
    updatedAt?: Date;
    createdBy?: string;
    updatedBy?: string;

    device?: any
}

// Preview API response for MoveDeviceDialog
export interface PlanSummary {
    planId: number;
    planCode: string;
    planName: string;
    planType: string;
    affectedDeviceCount: number;
    estimatedAffectedRecords: number;
}

export interface PreviewPlansResponse {
    hasAffectedPlans: boolean;
    plans: PlanSummary[];
}