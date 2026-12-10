import { Component } from '@angular/core';
import { SharedModule } from '../../../../../share.module';
import { FormsModule } from '@angular/forms';
import { ConfirmationService, MessageService } from 'primeng/api';
import { BasePageComponent } from '../../../../base/base-page-component/base-page.component';
import { PlanDetailService } from '../Service/plan-detail.service';
import { SignatureService } from '../../../SystemManager/Signature/Service/signature.service';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { BaseApprovalComponent } from "../../../../base/base-approval-component/base-approval.component";
import { catchError, of } from 'rxjs';
import { Util } from '../../../../core/utils/utils-function';

// Danh sách các Ca kiểm tra mặc định
const DEFAULT_SESSIONS = Util.listInspectionSession();;

// Định nghĩa mới: Kết quả cho một Ca kiểm tra cụ thể trong một ngày
interface DailySessionResult {
  session: string; // Tên Ca kiểm tra (Đầu ca, Giữa ca,...)
  results: { value: string, time: string, createdBy?: string, createdAt?: string }[]; // Mảng kết quả (O, A, X, //) cho ca này vào ngày này
}

// Định nghĩa mới: Kết quả cho tất cả các Ca kiểm tra trong một ngày
interface DayResults {
  day: number;
  sessionResults: DailySessionResult[]; // Mảng kết quả của 5 ca mặc định
  daySignatures?: string[];
}

// Định nghĩa lại Interface cho chi tiết công việc duy nhất
interface UniqueDetail {
  tt: number; // Số thứ tự
  criticalName: string;
  criticalCode: string;
  frequency: string;
  shiftRequired: string; // Ca yêu cầu
  performer: string; // Người thực hiện
  dailyResults: DayResults[]; // Thay đổi: Mảng kết quả cho 31 ngày (chứa các ca)
  activeSessions: string[]; // Các ca kiểm tra có dữ liệu hoặc là ca bắt buộc
  isFirstShift?: boolean; // Đánh dấu ca đầu tiên của tiêu chí để gộp cell
  criteriaRowspan?: number; // Tổng số dòng (phiên) của tất cả các ca thuộc tiêu chí này
}

// Định nghĩa lại Interface cho nhóm công việc
interface GroupedCritical {
  criticalGroup: string;
  details: UniqueDetail[];
  rowspan: number; // Rowspan = Số chi tiết * Số ca (details.length * 5)
}



@Component({
  selector: 'view-evaluate',
  standalone: true,
  imports: [SharedModule, FormsModule, BaseApprovalComponent],
  providers: [ConfirmationService, MessageService],
  templateUrl: './view-evaluate.page.html',
  styleUrls: ['./view-evaluate.page.scss'],
})
export class ViewEvaluatePage extends BasePageComponent<any> {

  public groupedDetails: GroupedCritical[] = [];
  public planInfo: any = {}; // Có thể dùng model.planDetail.createdAt để tính ngày tháng
  public signature: any = {};
  public activeDays: Set<number> = new Set();

  listUserApproval: any[] = [];
  listUserApprReport: any[] = [];
  listUserStatusAppr: any[] = [];
  listUsers: any[] = [];
  userMap: Record<string, string> = {};
  Math = Math;

  sampleReport: any = {};

  weeklySignatures: { [key: number]: { image: string | null, signed: boolean } } = {};

  // Dùng để lặp qua 5 ca kiểm tra trong HTML
  public readonly DEFAULT_SESSIONS = DEFAULT_SESSIONS;

  get seriousErrors(): any[] {
    return (this.model?.errorReport || []).filter((x: any) => x.severity === 0);
  }

  get normalErrors(): any[] {
    return (this.model?.errorReport || []).filter((x: any) => x.severity !== 0);
  }

  calculateDowntime(start?: string | Date, end?: string | Date, isRepaired?: boolean): string {
    if (!start || !end) {
      return isRepaired === false ? 'Đang xử lý' : '--';
    }

    const startTime = new Date(start).getTime();
    const endTime = new Date(end).getTime();
    if (isNaN(startTime) || isNaN(endTime)) return '--';

    const diffMinutes = Math.floor((endTime - startTime) / (1000 * 60));
    if (diffMinutes <= 0) return '--';

    const hours = diffMinutes / 60.0;
    if (hours === Math.floor(hours)) {
      return hours + ' h';
    }
    const formatted = hours.toFixed(3).replace(/\.?0+$/, '');
    return formatted + ' h';
  }

  constructor(
    protected override apiService: PlanDetailService,
    private signatureService: SignatureService,
    private sanitizer: DomSanitizer
  ) {
    super(apiService);
  }

  override ngOnInit(): void {
    super.ngOnInit();
    console.log(this.isApprovalMode);
    
    this.sampleReport = JSON.parse(this.model.planDetail.detail);
    this.planInfo = this.model.planDetail;
    this.loadApprovals();

    const details = this.model.planResultDetail || [];
    const uniqueUsernames = [...new Set(details.map((item: any) => item.createdBy).filter(Boolean))] as string[];
    if (uniqueUsernames.length > 0) {
      this.signatureService.getByListUsernames(uniqueUsernames).subscribe({
        next: (signatures: any[]) => {
          // Lưu map chữ ký để tra cứu nhanh: { 'username': 'imageLink' }
          this.signature = signatures.reduce((acc, s) => {
            acc[s.username] = s.imageLink;
            return acc;
          }, {});
          this.groupPlanDetails();
        },
        error: (err) => {
          console.error('Lỗi lấy danh sách chữ ký người thực hiện:', err);
          this.groupPlanDetails();
        }
      });
    } else {
      this.groupPlanDetails();
    }

    this.approvalService.getUsers().subscribe(users => {
      this.listUsers = users;
      this.userMap = users.reduce((acc, u) => {
        const fullName = [u.firstName, u.lastName].filter(Boolean).join(' ').trim();
        acc[u.username] = fullName || u.username;
        return acc;
      }, {} as Record<string, string>);
      this.cdr.detectChanges();
    });
  }

  loadApprovals(): void {
    const weeklyApprovals = this.model.weeklyApprovals;
    const approvals$ = Array.isArray(weeklyApprovals)
      ? of(weeklyApprovals)
      : this.approvalService.findApprovalsByEntityIdAndEntityType(this.model.planDetail.id, 'plan_details');
    approvals$.subscribe((data: any[]) => {
        // 1. Reset dữ liệu cũ
        this.weeklySignatures = {};

        // Chỉ hiển thị chữ ký cho các tuần đã được phê duyệt (status === 3)
        const approvedItems = (data || []).filter(item => item.status === 3);

        if (approvedItems.length > 0) {
          const mapWeeklySignatures = (signatures: any[]) => {
            approvedItems.forEach(item => {
              if (!item.createdAt) return;

              const createdDate = new Date(item.createdAt);
              const day = createdDate.getDate(); // Lấy ngày trong tháng (1-31)
              let week = 0;

              // Chia tuần dựa trên colspan của bảng (7 ngày/tuần)
              if (day <= 7) week = 1;
              else if (day <= 14) week = 2;
              else if (day <= 21) week = 3;
              else if (day <= 28) week = 4;
              else week = 5;

              const signerUsername = item.updatedBy || item.username;
              const sig = signatures.find(s => s.username === signerUsername)
                || signatures.find(s => s.username === item.username);
              const imageLink = sig ? sig.imageLink : null;

              this.weeklySignatures[week] = {
                image: imageLink,
                signed: true
              };
            });
            this.cdr.detectChanges();
          };

          // 2. Lấy danh sách username duy nhất
          const usernames = [...new Set(
            approvedItems
              .flatMap(x => [x.updatedBy, x.username])
              .filter((u): u is string => Boolean(u) && !String(u).includes(','))
          )];

          if (usernames.length > 0) {
            // 3. Gọi API lấy chữ ký
            this.signatureService.getByListUsernames(usernames).pipe(
              catchError(err => {
                console.error('Lỗi lấy danh sách chữ ký plan_details:', err);
                return of([]); // Trả về mảng rỗng để vẫn chạy logic hiển thị text "Đã ký"
              })
            ).subscribe((signatures: any[]) => mapWeeklySignatures(signatures));
          } else {
            mapWeeklySignatures([]);
          }
        }
      });
    this.approvalService
      .findApprovalsByEntityIdAndEntityType(this.model.planDetail.plan.id, 'plans')
      .subscribe((data) => {
        this.listUserStatusAppr = data;
        const usernames = data.map(x => x.userApproval?.username);
        this.signatureService.getByListUsernames(usernames).pipe(
          catchError(err => {
            console.error('Lỗi lấy danh sách chữ ký:', err);
            return of([]); // Trả về mảng rỗng nếu lỗi
          })
        ).subscribe(signatures => {
          this.listUserApproval = Object.values(
            data.reduce((acc: any, item: any) => {
              const groupId = item.group?.groupApprovalName?.id;
              acc[groupId] ??= {
                groupApprovalName: item.group.groupApprovalName,
                items: [],
                userApprovals: []
              };
              acc[groupId].items.push(item);
              acc[groupId].userApprovals.push(item.userApproval);
              return acc;
            }, {})
          ).map((group: any) => ({
            ...group,
            userApprovals: group.userApprovals.map((u: any) => ({
              ...u,
              imageLink: signatures.find((s: any) => s.username === u.username)?.imageLink || null
            }))
          }));
          this.listUserApproval = this.listUserApproval.map(g => ({
            groupName: g.groupApprovalName.name,
            signatures: g.userApprovals.map((u: any) => u.imageLink)
          }));
          this.cdr.detectChanges();
        });
        this.cdr.detectChanges();
      });

    // Logic load listUserApprReport (giữ nguyên)
    this.approvalService
      .findApprovalsByEntityIdAndEntityType(this.sampleReport.id, 'sample_reports')
      .subscribe((data) => {
        const usernames = data.map(x => x.userApproval?.username);
        this.signatureService.getByListUsernames(usernames).pipe(
          catchError(err => {
            console.error('Lỗi lấy danh sách chữ ký:', err);
            return of([]); // Trả về mảng rỗng nếu lỗi
          })
        ).subscribe(signatures => {
          this.listUserApprReport = Object.values(
            data.reduce((acc: any, item: any) => {
              const groupId = item.group?.groupApprovalName?.id;
              acc[groupId] ??= {
                groupApprovalName: item.group.groupApprovalName,
                items: [],
                userApprovals: []
              };
              acc[groupId].items.push(item);
              acc[groupId].userApprovals.push(item.userApproval);
              return acc;
            }, {})
          ).map((group: any) => ({
            ...group,
            userApprovals: group.userApprovals.map((u: any) => ({
              ...u,
              imageLink: signatures.find((s: any) => s.username === u.username)?.imageLink || null
            }))
          }));
          this.listUserApprReport = this.listUserApprReport.map(g => ({
            groupName: g.groupApprovalName.name,
            signatures: g.userApprovals.map((u: any) => u.imageLink)
          }));
          this.cdr.detectChanges();
        });
        this.cdr.detectChanges();
      });
  }

  groupPlanDetails(): void {
    // 1. Kiểm tra nguồn dữ liệu chính
    const results = this.model.planResultDetail || [];
    const uniqueGroups = new Map<string, Map<string, any[]>>();
    this.activeDays.clear();

    if (results.length > 0) {
      // --- TRƯỜNG HỢP CÓ DỮ LIỆU KIỂM TRA (GIỮ NGUYÊN LOGIC CŨ) ---
      results.forEach((item: any) => {
        const groupName = (item.criticalGroup || '').replace(/"/g, '');
        const criticalName = item.criticalName || '';
        const shift = item.examinationTimeRequired || item.examinationTime || '';
        const key = `${criticalName}|${shift}`; // Tách theo tiêu chí và Ca

        if (!uniqueGroups.has(groupName)) uniqueGroups.set(groupName, new Map<string, any[]>());
        const nameMap = uniqueGroups.get(groupName)!;
        if (!nameMap.has(key)) nameMap.set(key, []);
        nameMap.get(key)?.push(item);
      });
    } else {
      // --- TRƯỜNG HỢP CHƯA CÓ DỮ LIỆU (LẤY TỪ SAMPLE REPORT) ---
      const mappings = this.sampleReport?.sampleReportKeyMappings || [];
      mappings.forEach((mapping: any) => {
        const criteria = mapping.criterial;
        const groupName = criteria?.criterialGroup?.name || 'Khác';
        const criticalName = criteria?.name || '';
        const frequency = mapping?.frequency || 'Ngày';
        const performer = mapping?.performer || null;

        // Tách các ca từ template mapping
        const times = mapping.examinationTime 
            ? mapping.examinationTime.split(',').map((t: string) => t.trim()).filter((t: string) => t !== "") 
            : [null];

        if (!uniqueGroups.has(groupName)) {
          uniqueGroups.set(groupName, new Map<string, any[]>());
        }
        const nameMap = uniqueGroups.get(groupName)!;

        times.forEach((time: string | null) => {
            const shift = time || '';
            const key = `${criticalName}|${shift}`;
            if (!nameMap.has(key)) {
                nameMap.set(key, [{
                    criticalGroup: groupName,
                    criticalName: criticalName,
                    criticalCode: criteria?.code,
                    frequency: frequency || '',
                    examinationTimeRequired: shift,
                    performer: performer,
                    isPlaceholder: true
                }]);
            }
        });
      });
    }

    // 2. Chuyển Map thành mảng GroupedCritical (Phần này giữ nguyên cấu trúc nhưng tinh chỉnh xử lý items)
    let runningTT = 1;
    this.groupedDetails = Array.from(uniqueGroups.entries()).map(([groupName, nameMap]) => {

      const tempDetails: UniqueDetail[] = Array.from(nameMap.entries()).map(([key, items]) => {

        const dailyResults: DayResults[] = Array.from({ length: 31 }, (_, i) => ({
          day: i + 1,
          sessionResults: DEFAULT_SESSIONS.map(session => ({
            session: session,
            results: []
          }))
        }));
        const usersByDay = new Map<number, Set<string>>();
        if (!items[0]?.isPlaceholder) {
          items.forEach((res: any) => {
            const dateTest = res.planResult?.dateTest;
            const resultValue = this.mapResultToIcon(res.result);
            const inspectionSession = res.inspectionSession || res.frequency;
            const examinationTime = res.examinationTime;
            const status = res.status;

            if (dateTest && this.model.planDetail?.createdAt) {
              const testDate = new Date(dateTest);
              const planDate = new Date(this.model.planDetail.createdAt);

              if (testDate.getMonth() === planDate.getMonth() && testDate.getFullYear() === planDate.getFullYear()) {
                const day = testDate.getDate();
                this.activeDays.add(day);
                if (!usersByDay.has(day)) usersByDay.set(day, new Set());
                if (res.createdBy) usersByDay.get(day)?.add(res.createdBy);
                const dayResult = dailyResults[day - 1];
                if (dayResult) {
                  const sessionResult = dayResult.sessionResults.find(s =>
                    s.session.toLowerCase() === (inspectionSession || '').toLowerCase().trim()
                  );
                  if (sessionResult) {
                    if (status === 0) {
                      sessionResult.results.push({ value: 'EMPTY', time: examinationTime || '', createdBy: res.createdBy || '', createdAt: res.createdAt });
                    } else if (resultValue && resultValue !== '//') {
                      sessionResult.results.push({ value: resultValue, time: examinationTime || '', createdBy: res.createdBy || '', createdAt: res.createdAt });
                    }
                  }
                }
              }
            }
          });
        }

        dailyResults.forEach(dr => {
          const dayUsers = usersByDay.get(dr.day);
          if (dayUsers) {
            dr.daySignatures = Array.from(dayUsers)
              .map(uname => this.signature[uname]) // Lấy link ảnh từ map signature đã lưu ở ngOnInit
              .filter(Boolean);
          }
        });

        const latestResult = items[0] || {};
        const shift = latestResult.examinationTimeRequired || latestResult.examinationTime || '';


        const requiredSession = (latestResult.frequency || '').toLowerCase().trim();
        let activeSessions = DEFAULT_SESSIONS.filter(session => {
          const sessLower = session.toLowerCase();
          // Match exactly or handle Hàng tuần / Hằng tuần typo
          if (sessLower === requiredSession || (sessLower === 'hằng tuần' && requiredSession === 'hàng tuần')) return true;
          
          const hasData = dailyResults.some(dayResult => {
            const sResult = dayResult.sessionResults.find(s => s.session === session);
            return sResult && sResult.results.length > 0;
          });
          return hasData;
        });

        if (activeSessions.length === 0) {
          // Nếu không khớp cái nào trong DEFAULT_SESSIONS và không có dữ liệu, lấy ca đầu tiên làm mặc định
          activeSessions = [latestResult.frequency || DEFAULT_SESSIONS[0]];
        }

        return {
          tt: 0, // Sẽ gán lại ở bước sau
          criticalName: latestResult.criticalName,
          criticalCode: latestResult.criticalCode || '',
          frequency: latestResult.frequency || '',
          shiftRequired: shift,
          performer: latestResult.performer || '',
          dailyResults: dailyResults,
          activeSessions: activeSessions,
        } as UniqueDetail;
      });

      // Bước gộp cell: Tính toán isFirstShift và criteriaRowspan cho các ca cùng tiêu chí
      for (let i = 0; i < tempDetails.length; i++) {
        const current = tempDetails[i];
        if (i === 0 || tempDetails[i - 1].criticalName !== current.criticalName) {
          current.isFirstShift = true;
          current.tt = runningTT++;
          let totalRS = 0;
          let j = i;
          while (j < tempDetails.length && tempDetails[j].criticalName === current.criticalName) {
            totalRS += tempDetails[j].activeSessions.length;
            j++;
          }
          current.criteriaRowspan = totalRS;
        } else {
          current.isFirstShift = false;
          current.tt = tempDetails[i - 1].tt;
        }
      }

      const rowspan = tempDetails.reduce((sum, detail) => sum + detail.activeSessions.length, 0);

      return {
        criticalGroup: groupName,
        details: tempDetails,
        rowspan: rowspan,
      } as GroupedCritical;
    });

    this.cdr.detectChanges();
  }

  getWeekOfMonth(dateStr: string): number {
    const date = new Date(dateStr);
    const day = date.getDate(); // 1 → 31

    if (day <= 7) return 1;
    if (day <= 14) return 2;
    if (day <= 21) return 3;
    if (day <= 28) return 4;
    return 5;
  }

  /**
 * Kiểm tra xem có bất kỳ chi tiết công việc nào có kết quả khác '//' trong ngày cụ thể.
 * @param day Số ngày trong tháng (1-31)
 * @returns HTML icon (chữ ký) nếu có kết quả và có ảnh, hoặc chữ "Đã ký" nếu có kết quả nhưng không có ảnh.
 */
  hasResultForDay(day: number): SafeHtml | '' {
    if (!this.groupedDetails || this.groupedDetails.length === 0) return '';

    // Tập hợp tất cả imageLink của những người có kết quả trong ngày này
    const allSignaturesInDay = new Set<string>();
    let hasAnyResult = false;

    this.groupedDetails.forEach(group => {
      group.details.forEach(detail => {
        const dayResult = detail.dailyResults.find(d => d.day === day);
        if (dayResult) {
          // Kiểm tra xem có kết quả không
          const hasValue = dayResult.sessionResults.some(s => s.results.some(r => r.value && r.value !== '//'));
          if (hasValue) {
            hasAnyResult = true;
            // Nếu có chữ ký thì add vào set
            dayResult.daySignatures?.forEach(img => allSignaturesInDay.add(img));
          }
        }
      });
    });

    if (!hasAnyResult) return '';

    if (allSignaturesInDay.size > 0) {
      const imagesHtml = Array.from(allSignaturesInDay)
        .map(img => `<div style="height: 156px; width: 100%; position: relative;"><img src="${img}" alt="" style="width: 156px; max-width: none; height: auto; position: absolute; left: 50%; top: 50%; transform: translate(-50%, -50%) rotate(90deg);"></div>`)
        .join('');
      return this.sanitizer.bypassSecurityTrustHtml(`<div style="display: flex; flex-direction: column; align-items: center;">${imagesHtml}</div>`);
    } else {
      return this.sanitizer.bypassSecurityTrustHtml(`<span style="font-size: 10px; font-weight: bold;">Đã ký</span>`);
    }
  }

  /**
   * Hàm trả về giá trị cho cột ngày (Dùng để hiển thị icon/ký tự)
   * Đã được cập nhật để nhận thêm tham số session.
   */
  getDailyResult(detail: UniqueDetail, day: number, session: string): string {
    const dayResult = detail.dailyResults.find(d => d.day === day);
    
    // Nếu ngày này hoàn toàn không có dữ liệu ở bất kỳ tiêu chí nào -> Hiện //
    if (!this.activeDays.has(day)) return '//';

    const sessionResult = dayResult?.sessionResults.find(s => s.session === session);
    const results = sessionResult ? sessionResult.results : [];

    if (!results || results.length === 0) {
      // Nếu ngày này có dữ liệu ở tiêu chí khác hoặc ca khác -> Để trắng
      return '';
    }

    const baseUrl = window.location.origin;

    const icons = results.map((res: any) => {
      if (res.value === 'EMPTY') return ''; // Hiển thị rỗng nếu status == 0
      const timeKey = (res.time || '').toLowerCase().replace(/\s/g, '');
      const creatorName = this.userMap[res.createdBy] || res.createdBy || 'N/A';
      const formattedDate = res.createdAt ? new Date(res.createdAt).toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric' }) : '';
      const tooltipText = `Người thực hiện: ${creatorName} - Thời gian thực hiện: ${formattedDate}`;
      if (timeKey === 'ca1' || timeKey === 'ca2') {
        let statusSlug = '';
        if (res.value === 'O') statusSlug = 'oke';
        else if (res.value === 'A') statusSlug = 'edit';
        else if (res.value === 'X') statusSlug = 'error';

        if (statusSlug) {
          return `<img src="${baseUrl}/assets/icon/${timeKey}-${statusSlug}.svg" class="icon-img" style="width:16px; height:16px; cursor: pointer;" title="${tooltipText}" />`;
        }
      }
      switch (res.value) {
        case 'O':
          return `<i class="far fa-circle" title="${tooltipText}" style="cursor:pointer;"></i>`;
        case 'A':
          return `<i class="fa-solid fa-circle-play fa-rotate-270" title="${tooltipText}" style="cursor:pointer;"></i>`;
        case 'X':
          return `<i class="fas fa-times" title="${tooltipText}" style="cursor:pointer;"></i>`;
        default:
          return '';
      }
    });

    return icons.join(' ').trim();
  }

  // Hàm mapResultToIcon và các hàm khác giữ nguyên...
  mapResultToIcon(result: string | null | undefined): string {
    if (!result) return '//';
    const value = String(result).toUpperCase();
    if (value === 'OK') {
      return 'O';
    } else if (value.includes('ADJUST') || value.includes('ĐIỀU CHỈNH') || value.includes('ĐÃ ĐIỀU CHỈNH')) {
      return 'A';
    } else if (value.includes('ERROR') || value.includes('BẤT THƯỜNG') || value.includes('CÓ BẤT THƯỜNG')) {
      return 'X';
    }
    return '//';
  }

  getDaysArray(): number[] {
    if (this.planInfo.planMonth && this.planInfo.planYear) {
      const numDays = new Date(this.planInfo.planYear, this.planInfo.planMonth, 0).getDate();
      return Array.from({ length: numDays }, (_, i) => i + 1);
    }
    return Array.from({ length: 31 }, (_, i) => i + 1);
  }

  /**
   * Kiểm tra ngày phát sinh sự cố (Dựa trên timeReported)
   */
  getErrorReportStatusForDay(day: number): SafeHtml | string {
    if (!this.model.errorReport || !Array.isArray(this.model.errorReport)) {
      return '';
    }

    const planDate = new Date(this.model.planDetail.createdAt);
    const month = planDate.getMonth();
    const year = planDate.getFullYear();

    const reported = this.model.errorReport.find((err: any) => {
      if (!err.timeReported) return false;
      const errorDate = new Date(err.timeReported);
      return errorDate.getDate() === day &&
        errorDate.getMonth() === month &&
        errorDate.getFullYear() === year;
    });

    if (reported) {
      return this.sanitizer.bypassSecurityTrustHtml(
        '<i class="fa-solid fa-circle-exclamation" style="color: #ffc107;" title="Phát sinh sự cố"></i>'
      );
    }
    return '';
  }

  /**
   * Kiểm tra ngày đã xử lý xong sự cố (Dựa trên timeRepaired)
   */
  getRepairLogStatusForDay(day: number): SafeHtml | string {
    if (!this.model.errorReport || !Array.isArray(this.model.errorReport)) {
      return '';
    }

    const planDate = new Date(this.model.planDetail.createdAt);
    const month = planDate.getMonth();
    const year = planDate.getFullYear();

    const repaired = this.model.errorReport.find((err: any) => {
      if (!err.timeRepaired || !err.isRepaired) return false;
      const repairDate = new Date(err.timeRepaired);
      return repairDate.getDate() === day &&
        repairDate.getMonth() === month &&
        repairDate.getFullYear() === year;
    });

    if (repaired) {
      return this.sanitizer.bypassSecurityTrustHtml(
        '<i class="fa-solid fa-wrench" style="color: #28a745;" title="Đã xử lý xong"></i>'
      );
    }
    return '';
  }

  printDiv() {
    const printContents = document.getElementById('print-section')?.innerHTML;
    if (!printContents) return;

    const popupWin = window.open('', '_blank', 'width=1200,height=800');

    // 1. Lấy tất cả link CSS (bao gồm FontAwesome, PrimeIcons, Bootstrap...)
    const styles = Array.from(document.querySelectorAll('link[rel="stylesheet"], style'))
      .map(s => s.outerHTML)
      .join('');

    popupWin!.document.open();
    popupWin!.document.write(`
    <html>
      <head>
        <title>In báo cáo</title>
        <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.4.2/css/all.min.css">
        ${styles} 
        <style>
          /* Đảm bảo icon và màu sắc hiển thị khi in */
          * {
            -webkit-print-color-adjust: exact !important;
            print-color-adjust: exact !important;
          }
          th, td { border: 1px solid black !important; }
          table { border-collapse: collapse !important; width: 100% !important; margin-bottom: 8px !important; }
          img {
            max-width: 100%;
            -webkit-print-color-adjust: exact; /* Ép trình duyệt in màu/ảnh nền */
          }
          .icon-img {
            width: 20px !important; /* Đảm bảo icon không bị quá to hoặc mất kích thước */
            height: auto;
            display: block;
            margin: 0 auto;
          }

          @media print {
            @page { size: A3 landscape; margin: 5mm; }
            .no-print { display: none; }
          }
        </style>
      </head>
      <body>
        ${printContents}
        <script>
          async function prepareAndPrint() {
            // Chờ ảnh load
            const imgs = Array.from(document.images);
            await Promise.all(imgs.map(img => {
              if (img.complete) return Promise.resolve();
              return new Promise(resolve => { img.onload = resolve; img.onerror = resolve; });
            }));

            // Chờ Font load (FontAwesome)
            if (document.fonts) {
              await document.fonts.ready;
            }

            setTimeout(() => {
              window.print();
              window.close();
            }, 1000); // Tăng delay lên 1s để chắc chắn font icon đã render
          }
          prepareAndPrint();
        </script>
      </body>
    </html>
  `);
    popupWin!.document.close();
  }

  public override save(): void {
    throw new Error('Method not implemented.');
  }
}
