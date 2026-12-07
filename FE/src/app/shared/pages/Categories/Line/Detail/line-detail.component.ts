import { ChangeDetectorRef, Component } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { SharedModule } from '../../../../../share.module';
import { CommonModule } from '@angular/common';
import { BasePageComponent } from '../../../../base/base-page-component/base-page.component';
import { LineService } from '../Service/line.service';
import { Util } from '../../../../core/utils/utils-function';
import { AccountService } from '../../../../core/auth/account/account.service';
import { NavigationService } from '../../../../service/navigation.service';
import { FactoryService } from '../../Factory/Service/factory.service';
import _ from 'lodash';
import { Team } from '../../../../models/Catogories/team.model';
import { Line } from '../../../../models/Catogories/line.model';
import { TeamService } from '../../Team/Service/team.service';
import { DeviceService } from '../../../DeviceManager/Device/Service/device.service';
import { MACHINE_TYPE_OPTIONS } from '../../../../enums/machine-type.enum';

@Component({
  selector: 'app-line-detail',
  standalone: true,
  imports: [SharedModule, CommonModule],
  templateUrl: './line-detail.component.html',
  styleUrls: ['./line-detail.component.scss']
})
export class LineDetailComponent extends BasePageComponent<Line> {

  listTeams: any[] = [];
  listUsers: any[] = [];
  listDevices: any[] = [];
  listLineType: string[] = [
    'line_HoanChinh', 'line_KimLoai', 'line_LRLKDT',
    'line_Nhua', 'line_SMT', 'line_Son', 'line_THT',
  ];
  listMachineType: { label: string; value: string }[] = MACHINE_TYPE_OPTIONS;
  operationSetupRows: any[] = [];

  constructor(
    protected override apiService: LineService,
    private teamApi: TeamService,
    private deviceApi: DeviceService,
  ) {
    super(apiService);
  }

  override ngOnInit(): void {
    super.ngOnInit();
    if (this.isAddMode) {
      this.model.computingProductivity ??= 0;
      this.model.cycleTime ??= 0;
      this.model.employeeEnroll ??= 0;
      this.model.maxDailyOutput ??= 0;
      this.model.maxShiftOutput ??= 0;
      this.model.batchesPerDay ??= 0;
    } else {
      this.model.manager = _.split(this.model.manager, ',');
      if (this.model.operationSetup) {
        try {
          const parsed = JSON.parse(this.model.operationSetup);
          if (Array.isArray(parsed)) {
            this.operationSetupRows = parsed.map((item: any, idx: number) => ({
              type: this.normalizeMachineType(item.type),
              stageNum: (idx + 1).toString(),
              processMachineCode: item.processMachineCode || '',
              input: item.input === 1 || item.input === true,
              output: item.output === 1 || item.output === true,
            }));
          }
        } catch {
          this.operationSetupRows = [];
        }
      }
    }
    this.teamApi.getAll().subscribe((teams) => {
      this.listTeams = teams;
      this.cdr.detectChanges();
    });
    this.deviceApi.getAll().subscribe((devices) => {
      this.listDevices = (devices || [])
        .filter((d: any) => d.isMappingScada === true)
        .map((d: any) => ({
          ...d,
          displayLabel: d.code ? `${d.code} - ${d.name || ''}` : (d.name || ''),
        }));
      this.cdr.detectChanges();
    });
    this.apiService.getUsers().subscribe(users => {
      this.listUsers = _.map(users, user => {
        const firstName = user.firstName ?? '';
        const lastName = user.lastName ?? '';
        const fullName = [firstName, lastName].filter(Boolean).join(' ').trim();
        return {
          name: fullName ? `${user.username} - ${fullName}` : user.username,
          username: user.username,
        };
      })
      this.cdr.detectChanges();
    })
  }

  private normalizeMachineType(value: any): string {
    if (value === null || value === undefined) return '';
    const str = String(value).trim();
    return /^\d+$/.test(str) ? `Type ${str}` : str;
  }

  onDeviceSelect(row: any, event: any): void {
    const code = event?.value;
    const device = this.listDevices.find((d: any) => d.code === code);
    if (device?.machineType) {
      row.type = device.machineType;
    }
  }

  private syncStageNumbers(): void {
    this.operationSetupRows = this.operationSetupRows.map((row, idx) => ({
      ...row,
      stageNum: (idx + 1).toString(),
    }));
  }

  addOperationRow(): void {
    this.operationSetupRows = [
      ...this.operationSetupRows,
      {
        type: '',
        stageNum: (this.operationSetupRows.length + 1).toString(),
        processMachineCode: '',
        input: false,
        output: false,
      }
    ];
  }

  removeOperationRow(index: number): void {
    this.operationSetupRows = this.operationSetupRows.filter((_, i) => i !== index);
    this.syncStageNumbers();
  }

  moveOperationRowUp(index: number): void {
    if (index <= 0) return;
    const rows = [...this.operationSetupRows];
    [rows[index - 1], rows[index]] = [rows[index], rows[index - 1]];
    this.operationSetupRows = rows;
    this.syncStageNumbers();
  }

  moveOperationRowDown(index: number): void {
    if (index >= this.operationSetupRows.length - 1) return;
    const rows = [...this.operationSetupRows];
    [rows[index], rows[index + 1]] = [rows[index + 1], rows[index]];
    this.operationSetupRows = rows;
    this.syncStageNumbers();
  }

  private getNormalizedOperationSetup(): any[] {
    return this.operationSetupRows.map((row, idx) => ({
      type: row.type || '',
      stageNum: (idx + 1).toString(),
      processMachineCode: row.processMachineCode || '',
      input: row.input ? 1 : 0,
      output: row.output ? 1 : 0,
    }));
  }

  public override save(): void {
    if (this.model) {
      this.model.manager = Util.arrayToString(this.model.manager);
      const normalizedOp = this.getNormalizedOperationSetup();
      this.model.operationSetup = JSON.stringify(normalizedOp);
      this.model.stageArrange = normalizedOp
        .map(row => row.processMachineCode)
        .filter((s: string) => !!s && s.trim() !== '')
        .join(',');
      if (this.isAddMode) {
        this.model = Util.prepareModel(this.model);
        this.model = Util.simplifyMany(this.model, ['team']);
        this.apiService.create(this.model).subscribe({
          next: () => {
            Util.ConfirmMessage('Thêm mới thành công', 'success');
            this.navigationService.back()
          },
          error: Util.handleError
        })
      } else {
        this.apiService.update(this.model.id!, this.model).subscribe({
          next: () => {
            Util.ConfirmMessage('Cập nhật thành công', 'success');
            this.navigationService.back()
          },
          error: Util.handleError
        })
      }
    }
  }
}