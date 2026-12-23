/**
 * P6-4 门户绩效办结窗适配层（模块级单例，仿 useMeDialogs/useHrDialogs）。
 *
 * 职责：
 * 1. 收口九个绩效弹窗的开窗状态与定位键，me_workbench 组件树根统一挂载、两张卡共用，不各挂一份；
 * 2. 把门户小驼峰 DTO 还原成后台弹窗吃的大写列行结构（ConfirmRow/EtaskRow），弹窗内部仍自取详情；
 * 3. 共评/环评分流复用后台 029 页同尺 isSharedEtask；
 * 4. 切视图脏检查：门户"切视图不切路由"，评价窗的 onBeforeRouteLeave 不触发，
 *    由 me_workbench 注册 isDirty 检查器，切换入口先过 guardSwitch；
 * 5. changedTick：任一弹窗办结后 +1，待办卡/我的绩效卡 watch 后重查 E1/E2。
 */
import { reactive } from 'vue';
import { ElMessageBox } from 'element-plus';
import type { ConfirmRow } from '@/views/back_console/perf/perfconfirm/utils/perfconfirm';
import type { EtaskRow } from '@/views/back_console/perf/perfetask/utils/perfetask';
import type {
  HandlerTaskRow, ReceiptRow,
} from '@/views/back_console/perf/perfappeal/utils/perfappeal';
import { isSharedEtask } from '@/views/back_console/perf/perfetask/utils/perfshared';
import type { MyPerfCycle, PortalPerfConfirmItem, PortalPerfEtaskItem } from '../../types/portal';

interface SchemeSlot { visible: boolean; row: ConfirmRow | null }
interface EtaskSlot { visible: boolean; row: EtaskRow | null }
interface CheckinSlot { visible: boolean; row: ConfirmRow | null }
interface ResultSlot { visible: boolean; cycleId: string; cycleName: string | null }
interface AppealSlot { visible: boolean; row: ConfirmRow | null }
/** 申诉受理/处理待办直达窗：保留原列表行，窗口内部再按 appealId 拉详情 */
interface AppealReceiptSlot {
  visible: boolean;
  row: ReceiptRow | null;
  /** 有分派权开分派窗；只有受理查看权时开只读跟踪窗 */
  mode: 'assign' | 'track';
}
interface AppealTaskSlot { visible: boolean; row: HandlerTaskRow | null }
/** P6-8：点评面谈窗内部按登录身份自判办理/只读，slot 只锚定记录 ID */
interface InterviewSlot { visible: boolean; id: string }

interface PerfDialogsState {
  scheme: SchemeSlot;
  score: EtaskSlot;
  shared: EtaskSlot;
  checkin: CheckinSlot;
  result: ResultSlot;
  appeal: AppealSlot;
  appealReceipt: AppealReceiptSlot;
  appealTask: AppealTaskSlot;
  interview: InterviewSlot;
  /** 办结刷新信号：弹窗 @changed 后自增，卡片 watch 重查 */
  changedTick: number;
}

const state = reactive<PerfDialogsState>({
  scheme: { visible: false, row: null },
  score: { visible: false, row: null },
  shared: { visible: false, row: null },
  checkin: { visible: false, row: null },
  result: { visible: false, cycleId: '', cycleName: null },
  appeal: { visible: false, row: null },
  appealReceipt: { visible: false, row: null, mode: 'assign' },
  appealTask: { visible: false, row: null },
  interview: { visible: false, id: '' },
  changedTick: 0,
});

/** 脏检查器由 me_workbench 注册（两个评价窗的 isDirty）；停用时清空避免引用游离 */
const dirtyCheckers: Array<() => boolean> = [];

/** 门户 DTO → ConfirmRow 大写列结构（弹窗只按 ID 自取详情，这里给足按钮显隐/标题字段） */
function toConfirmRow(src: PortalPerfConfirmItem | MyPerfCycle): ConfirmRow {
  return {
    ID: src.sheetId,
    CYCLEID: src.cycleId,
    CYCLENAME: src.cycleName ?? null,
    OBJKEY: src.objKey,
    OBJNAME: src.objName ?? null,
    MGRKEY: src.mgrKey ?? 'NONE',
    SSTATE: src.sstate,
    SELFCONFIRM: src.selfConfirm,
    MGRCONFIRM: src.mgrConfirm,
    CSTATE: src.cstate ?? null,
    BEGINDATE: src.beginDate ?? null,
    ENDDATE: src.endDate ?? null,
    CONFIRMDEADLINE: src.confirmDeadline ?? null,
  } as ConfirmRow;
}

/** 门户 DTO → EtaskRow 大写列结构（评分窗按 ID 自取 ticket/scheme） */
function toEtaskRow(src: PortalPerfEtaskItem): EtaskRow {
  return {
    ID: src.etaskId,
    CYCLEID: src.cycleId,
    SHEETID: src.sheetId,
    GROUPID: src.groupId ?? undefined,
    UNITID: src.unitId,
    RATERKEY: src.raterKey,
    TSTATE: src.tstate,
    CTIME: '',
    CYCLENAME: src.cycleName ?? null,
    OBJNAME: src.objName ?? null,
    GROUPNAME: src.groupName ?? null,
    UNITNAME: src.unitName ?? null,
    GROUPTYPE: src.groupType ?? null,
    FILLMODE: src.fillMode,
  } as EtaskRow;
}

export function usePerfDialogs() {
  /**
   * 注册草稿脏检查器，返回反注册句柄：v-if 真卸载的宿主（移动工作台）用句柄只摘自己的检查器，
   * 不能调 clearDirtyCheckers——那会连 keep-alive 缓存中 PC 工作台注册的检查器一起清掉，
   * 而缓存重激活不重跑 onMounted，PC 脏检查会永久失效。
   */
  const registerDirtyChecker = (fn: () => boolean): (() => void) => {
    dirtyCheckers.push(fn);
    return () => {
      const i = dirtyCheckers.indexOf(fn);
      if (i >= 0) dirtyCheckers.splice(i, 1);
    };
  };

  /**
   * 组件卸载时清空检查器（keep-alive 的 onDeactivated 不能调：缓存重激活不重跑 onMounted，
   * 清空后脏检查会永久失效）。防 v-if 反复销毁重建造成闭包累积与旧实例引用泄漏。
   */
  const clearDirtyCheckers = () => {
    dirtyCheckers.length = 0;
  };

  const openScheme = (item: PortalPerfConfirmItem | MyPerfCycle) => {
    state.scheme = { visible: true, row: toConfirmRow(item) };
  };

  /** 待评价入口：共评组走共填窗，其余走环评评分窗（与 perfetask_page.openScore 同尺） */
  const openEtask = (item: PortalPerfEtaskItem) => {
    const row = toEtaskRow(item);
    if (isSharedEtask(row)) {
      state.shared = { visible: true, row };
    } else {
      state.score = { visible: true, row };
    }
  };

  const openCheckin = (cycle: MyPerfCycle) => {
    state.checkin = { visible: true, row: toConfirmRow(cycle) };
  };

  const openResult = (cycle: MyPerfCycle) => {
    state.result = { visible: true, cycleId: cycle.cycleId, cycleName: cycle.cycleName ?? null };
  };

  const openAppeal = (cycle: MyPerfCycle) => {
    state.appeal = { visible: true, row: toConfirmRow(cycle) };
  };

  const openAppealReceipt = (row: ReceiptRow, mode: 'assign' | 'track' = 'assign') => {
    state.appealReceipt = { visible: true, row, mode };
  };

  const openAppealTask = (row: HandlerTaskRow) => {
    state.appealTask = { visible: true, row };
  };

  const openInterview = (id: string) => {
    state.interview = { visible: true, id };
  };

  /** 关闭全部在途弹窗（keep-alive 停用/切视图确认放弃后调用，清 teleport 游离内容） */
  const closeAll = () => {
    state.scheme.visible = false;
    state.score.visible = false;
    state.shared.visible = false;
    state.checkin.visible = false;
    state.result.visible = false;
    state.appeal.visible = false;
    state.appealReceipt.visible = false;
    state.appealTask.visible = false;
    state.interview.visible = false;
  };

  const isAnyOpen = () =>
    state.scheme.visible || state.score.visible || state.shared.visible || state.checkin.visible
    || state.result.visible || state.appeal.visible || state.appealReceipt.visible
    || state.appealTask.visible || state.interview.visible;

  /**
   * 切视图前脏检查：评价窗有未保存草稿时弹确认，取消则返回 false（宿主放弃切换）；
   * 确认或无草稿时关窗并放行。路由菜单跳走仍由弹窗自身 onBeforeRouteLeave 兜底。
   */
  const guardSwitch = async (): Promise<boolean> => {
    const dirty = dirtyCheckers.some((fn) => {
      try {
        return fn();
      } catch {
        return false;
      }
    });
    if (dirty) {
      try {
        await ElMessageBox.confirm('有未保存的修改，切换视图后将丢失。确认切换？', '离开确认', {
          type: 'warning',
          confirmButtonText: '放弃修改并切换',
          cancelButtonText: '继续填写',
        });
      } catch {
        return false;
      }
    }
    //无论是否有草稿，切换前统一关窗并复位 singleton 状态，防工作台 v-if 重建后弹窗凭残留 visible 自开
    closeAll();
    return true;
  };

  /** 弹窗办结成功：驱动 E1/E2 卡片重查 */
  const notifyChanged = () => {
    state.changedTick += 1;
  };

  return {
    state,
    registerDirtyChecker,
    clearDirtyCheckers,
    openScheme,
    openEtask,
    openCheckin,
    openResult,
    openAppeal,
    openAppealReceipt,
    openAppealTask,
    openInterview,
    closeAll,
    isAnyOpen,
    guardSwitch,
    notifyChanged,
  };
}
