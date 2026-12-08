import { ChangeDetectorRef, Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DynamicDialogConfig, DynamicDialogRef } from 'primeng/dynamicdialog';
import { SharedModule } from '../../../../../../share.module';
import { Util } from '../../../../../core/utils/utils-function';
import { ConfirmationService, MessageService } from 'primeng/api';
import { SupplyService } from '../../../Supply/Service/supply.service';
import { SupplyDetailService } from '../../../Supply/Service/supply-detail.service';
import { DeviceSupplyUseService } from '../../Service/device-supply-use.service';
import _ from 'lodash';
import { BranchService } from '../../../../Categories/Branch/Service/branch.service';
import { LineService } from '../../../../Categories/Line/Service/line.service';
import { TeamService } from '../../../../Categories/Team/Service/team.service';
import { DeviceRelocationHistory } from '../../../../../models/DeviceManager/device-relocation-history.model';
import { PreviewPlansResponse } from '../../../../../models/DeviceManager/device-relocation-history.model';
import { DeviceRelocationHistoryService } from '../../Service/device-relocation-histories.service';
import { DeviceService } from '../../Service/device.service';


@Component({
    selector: 'app-move-device-dialog',
    imports: [SharedModule, FormsModule],
    templateUrl: './move-device.dialog.html',
    styleUrls: ['./move-device.dialog.scss'],
})
export class MoveDeviceDialog {

    data: any;
    model: DeviceRelocationHistory = new DeviceRelocationHistory();

    listBranches: any[] = [];
    listLines: any[] = [];
    listTeams: any[] = [];

    // Flag to track if user has already confirmed the warning
    private hasConfirmed = false;

    constructor(
        public ref: DynamicDialogRef,
        public config: DynamicDialogConfig,
        private branchService: BranchService,
        private lineService: LineService,
        private teamService: TeamService,
        private deviceService: DeviceService,
        private deviceRelocationHistoryService: DeviceRelocationHistoryService,
        private cdr: ChangeDetectorRef,
        private confirmationService: ConfirmationService,
        private messageService: MessageService
    ) {
        this.data = config.data;
    }

    ngOnInit() {
        this.deviceService.getById(this.data.id).subscribe(device => {
            this.data = device;
            this.cdr.detectChanges();
        });
        this.branchService.getAll().subscribe(branches => {
            this.listBranches = branches;
            this.cdr.detectChanges();
        });
        this.lineService.getAll().subscribe(lines => {
            this.listLines = lines;
            this.cdr.detectChanges();
        });
        this.teamService.getAll().subscribe(teams => {
            this.listTeams = teams;
            this.cdr.detectChanges();
        });
    }

    

    close() {
        this.ref.close();
    }

    async submit() {
        // Check if Branch or Team is changing (Line change only doesn't trigger plan closure)
        const branchChanged = this.model.newBranchId !== this.data.branch?.id;
        const teamChanged = this.model.newTeamId !== this.data.team?.id;
        const isBranchOrTeamChanged = branchChanged || teamChanged;

        // If Branch/Team changed and user hasn't confirmed yet, show preview
        if (isBranchOrTeamChanged && !this.hasConfirmed) {
            try {
                const preview = await this.deviceRelocationHistoryService
                    .previewPlans(this.data.id)
                    .toPromise();

                if (preview?.hasAffectedPlans && preview.plans?.length > 0) {
                    // Build confirmation message
                    const planList = preview.plans
                        .map(p => `• ${p.planCode} (${p.planType}) - ~${p.estimatedAffectedRecords} bản ghi sẽ bị chốt`)
                        .join('\n');

                    const message = 
                        `Thiết bị đang thuộc các kế hoạch kiểm tra/bảo dưỡng sau. Khi điều chuyển sang ngành/tổ khác, các lịch từ hôm nay trở đi sẽ bị chốt (trạng thái = NGHỈ - 15):\n\n` +
                        `${planList}\n\n` +
                        `Bạn có chắc chắn muốn tiếp tục điều chuyển?`;

                    // Use ConfirmationService with Promise wrapper
                    const confirmed = await this.showConfirmation(message);
                    if (!confirmed) {
                        return; // User cancelled
                    }
                    // User confirmed, set flag to skip preview on re-submit
                    this.hasConfirmed = true;
                }
            } catch (error) {
                console.error('Error previewing plans:', error);
                this.messageService.add({ 
                    severity: 'error', 
                    summary: 'Lỗi', 
                    detail: 'Không thể kiểm tra kế hoạch bị ảnh hưởng. Vui lòng thử lại.',
                    life: 3000 
                });
                return;
            }
        }

        // Proceed with original submit logic
        this.model.device = { id: this.data.id };
        this.model.oldBranchId = this.data.branch.id;
        this.model.oldLineId = this.data.line.id;
        this.model.oldTeamId = this.data.team.id;
        this.model.movedAt = new Date();
        this.model.movedBy = Util.getUserNameLogin();
        this.data.branch = { id: this.model.newBranchId };
        this.data.line = { id: this.model.newLineId };
        this.data.team = { id: this.model.newTeamId };

        this.deviceService.update(this.data.id, this.data).subscribe(() => {
            this.deviceRelocationHistoryService.create(this.model).subscribe(() => { 
                this.ref.close(true);
            });
        });
    }

    private showConfirmation(message: string): Promise<boolean> {
        return new Promise((resolve) => {
            this.confirmationService.confirm({
                message: message,
                header: 'Xác nhận điều chuyển thiết bị',
                icon: 'pi pi-exclamation-triangle',
                rejectButtonProps: {
                    label: 'Hủy',
                    severity: 'secondary',
                    outlined: true
                },
                acceptButtonProps: {
                    label: 'Xác nhận',
                    severity: 'success'
                },
                accept: () => {
                    resolve(true);
                },
                reject: () => {
                    resolve(false);
                }
            });
        });
    }
}