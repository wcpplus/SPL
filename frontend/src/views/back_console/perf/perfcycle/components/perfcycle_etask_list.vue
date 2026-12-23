<template>
  <!--D-52：评价任务列表核心件——评价任务 tab（全量无预设）与进度看板钻取窗（组/单元锁定+状态预设）共用-->
  <div class="et-list" :class="{ 'is-fill': fillHeight }">
    <div class="et-ops">
      <div class="et-ops-side">
        <!--钻取锁定范围：组/单元不可改，以只读 tag 明示当前格子-->
        <el-tag v-if="locked" size="small" effect="plain" disable-transitions>
          {{ lockedGroupName }} / {{ lockedUnitName }}
        </el-tag>
        <el-button v-if="namesFailed" link type="warning" size="small" @click="loadSheetNames()">
          重试加载被评人姓名
        </el-button>
      </div>
      <div class="et-ops-query">
        <el-input v-model="objKeyword" placeholder="被评人姓名/登录名" clearable class="et-search"
          @keyup.enter="reload()" @clear="reload()" />
        <el-input v-model="raterKeyword" placeholder="评价人姓名/登录名" clearable class="et-search"
          @keyup.enter="reload()" @clear="reload()" />
        <!--锁定模式下组/单元由预设固定，不提供改选（语义就是"这个格子"）-->
        <el-select v-if="!locked" v-model="groupFilter" placeholder="评价组" clearable class="et-filter"
          @change="onGroupChange">
          <el-option v-for="g in groupOptions" :key="g.id" :label="g.name" :value="g.id" />
        </el-select>
        <el-select v-if="!locked" v-model="unitFilter" placeholder="评分单元" clearable class="et-filter"
          @change="reload()">
          <el-option v-for="u in unitOptions" :key="u.id" :label="u.name" :value="u.id" />
        </el-select>
        <el-select v-model="stateFilter" placeholder="状态" clearable class="et-filter et-filter-sm"
          @change="onStateFilterChange">
          <el-option v-for="(v, k) in ETASK_STATE_DICT" :key="k" :label="v.label" :value="k" />
        </el-select>
        <el-button icon="Search" type="info" plain @click="reload()">查询</el-button>
      </div>
    </div>
    <div :class="['et-table-wrap', { 'is-fill': props.fillHeight }]">
    <el-table v-loading="loading" :data="rows" stripe class="et-table"
      :height="props.fillHeight ? '100%' : undefined"
      :max-height="props.fillHeight ? undefined : 'max(180px, calc(74vh - 290px))'">
      <el-table-column label="被评人" min-width="110" fixed="left" show-overflow-tooltip>
        <template #default="{ row }">{{ objNameOf(row) }}</template>
      </el-table-column>
      <el-table-column label="评价组" min-width="120" show-overflow-tooltip>
        <template #default="{ row }">{{ groupNames[row.GROUPID ?? ''] ?? row.GROUPID }}</template>
      </el-table-column>
      <!--独立窄列放组类型，避免组名长短不齐时标签忽前忽后-->
      <el-table-column label="组类型" width="84" align="center">
        <template #default="{ row }">
          <el-tag v-if="groupTypeKind(row) === 'shared'" size="small" effect="plain"
            class="group-type-tag group-type-tag--shared">共评</el-tag>
          <el-tag v-else-if="groupTypeKind(row) === 'eval'" size="small" effect="plain"
            class="group-type-tag group-type-tag--eval">环评</el-tag>
          <span v-else class="group-type-empty">—</span>
        </template>
      </el-table-column>
      <el-table-column label="评分单元" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ unitNames[row.UNITID] ?? row.UNITID }}</span>
          <el-tag v-if="row.ANONYMOUS === '1'" size="small" effect="plain" type="info">匿名</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="评价人" min-width="110" show-overflow-tooltip>
        <template #default="{ row }">
          <!--NONE 占位无真人评价人，身份由状态列「跳过」标签表达，此处只显破折号-->
          <span v-if="row.RATERKEY === 'NONE'" class="et-none">—</span>
          <span v-else>{{ raterText(row) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="140" align="center">
        <template #default="{ row }">
          <el-tag size="small" effect="plain" :type="ETASK_STATE_DICT[row.TSTATE]?.type ?? 'info'">
            {{ ETASK_STATE_DICT[row.TSTATE]?.label ?? row.TSTATE }}
          </el-tag>
          <el-tag v-if="row.FORCEFLAG === '1'" size="small" effect="plain" type="warning">已放行</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="备注" min-width="200">
        <template #default="{ row }">
          <!--F3-4 NOTE 三语义分流：人工关闭原因（灰标签）/重开说明（黄标签）/退票原因（红标签）；
              跳过占位走台账灰色原因；无备注显破折号-->
          <el-tooltip v-if="row.NOTE && row.TSTATE === '4' && row.CLOSESOURCE === '2'"
            :content="row.NOTE" placement="top" :show-after="200">
            <!--tooltip 唯一子节点挂稳定 span（EP OnlyChild 纪律），截断交给 CSS-->
            <span class="et-note">
              <el-tag type="info" size="small" effect="light">关闭原因</el-tag>
              <span class="et-note-text et-note-text--muted">{{ row.NOTE }}</span>
            </span>
          </el-tooltip>
          <el-tooltip v-else-if="row.NOTE && row.REOPENFLAG === '1'" :content="row.NOTE"
            placement="top" :show-after="200">
            <span class="et-note">
              <el-tag type="warning" size="small" effect="light">重开说明</el-tag>
              <span class="et-note-text et-note-text--muted">{{ row.NOTE }}</span>
            </span>
          </el-tooltip>
          <el-tooltip v-else-if="row.NOTE && row.TSTATE === '2'" :content="row.NOTE" placement="top"
            :show-after="200">
            <span class="et-note">
              <el-tag type="danger" size="small" effect="light">已退回</el-tag>
              <span class="et-note-text">{{ row.NOTE }}</span>
            </span>
          </el-tooltip>
          <el-tooltip v-else-if="row.TSTATE === '3'" :content="exemptTextOf(row)" placement="top"
            :show-after="200" :disabled="!row.EXEMPTREASON">
            <!--状态列已有「跳过」标签，备注只留灰色原因文本，避免同词标签重复-->
            <span class="et-note">
              <span class="et-note-text et-note-text--skip">{{ exemptTextOf(row) }}</span>
            </span>
          </el-tooltip>
          <span v-else class="et-none">—</span>
        </template>
      </el-table-column>
      <el-table-column label="时间" width="170">
        <template #default="{ row }">{{ rowTimeOf(row) }}</template>
      </el-table-column>
      <el-table-column width="120" align="center" fixed="right">
        <!--按钮说明统一收在列头一处，行内不挂 tooltip，避免滑过每行弹框干扰操作-->
        <template #header>
          <span class="et-op-head">
            操作
            <el-tooltip placement="top" effect="light">
              <template #content>
                <div class="et-op-tip">
                  <div>查看：只读查看票内评分内容（共评任务打开共填只读窗）</div>
                  <div>指定评价人/评价改派：编辑本单元评价人名单；移除某人会清理其未交草稿，新人持空白票</div>
                  <div>任务改派：整张票连同已填评分、动态行整体转交，内容原样保留</div>
                  <div>退回/重开：开窗期退回已交票；窗口关闭后用重开（带特许交票资格）</div>
                  <div>关闭：人工关闭待评票并清草稿，自动通道不会恢复，仅手动重开可救</div>
                  <div>强制放行：旁路填写顺序护栏，提交成功后自动失效</div>
                  <div>共评单人指派：只过户共评任务责任人，共填当前值与动态行原样不动</div>
                  <div>共评重开：窗口已关时须填晚于今天的新截止日，同事务解冻共评内容；共评组不支持退回/强制放行/任务改派/集合名单编辑</div>
                </div>
              </template>
              <el-icon class="et-op-head-icon"><InfoFilled /></el-icon>
            </el-tooltip>
          </span>
        </template>
        <template #default="{ row }">
          <!--flex 容器保两入口同基线、列内居中（el-dropdown 根是 div，裸排会与 el-button 高低错位）-->
          <div class="et-op-cell">
            <!--F3-4 管理员只读查看（093）：真人票任何态可看票内容，NONE 占位无票不显示；评分窗强制只读-->
            <el-button v-if="canView(row)" link type="info" @click="onView(row)">查看</el-button>
            <!--D-65：查看以外动作全部收进「更多」下拉（三组横线分隔），操作列只留两个入口防拥挤；
                弹层 teleport 到 body，样式走非 scoped 的 popper-class et-more-menu-->
            <el-dropdown v-if="rowActions(row).length" trigger="click" popper-class="et-more-menu"
              @command="(cmd: string) => onRowCommand(cmd, row)">
              <el-button link type="primary">
                更多<el-icon class="el-icon--right"><arrow-down /></el-icon>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item v-for="act in rowActions(row)" :key="act.key" :command="act.key"
                    :divided="act.divided" :class="act.danger ? 'et-danger' : (act.warning ? 'et-warning' : '')">
                    {{ act.label }}
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <span v-if="!hasAnyOp(row)" class="et-none">—</span>
          </div>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="暂无符合条件的评价任务" :image-size="80" />
      </template>
    </el-table>
    </div>
    <div class="et-pager">
      <el-pagination layout="total, prev, pager, next" :total="result.totalSize"
        v-model:current-page="page" :page-size="result.pageSize" @current-change="load()" />
    </div>
    <!--D-50 指定/改派小窗：同单元任意票行打开内容一致（编辑整个单元的评价人集合）-->
    <PerfcycleEtaskAssignWin v-model="assignWinOpen" :anchor-id="assignRow?.ID ?? ''"
      :obj-name="assignRow ? objNameOf(assignRow) : ''"
      :unit-name="assignRow ? (unitNames[assignRow.UNITID] ?? assignRow.UNITID) : ''"
      @saved="afterWrite()" />
    <!--F3-4 任务改派单人小窗：任务+票+动态行整体过户，不录原因-->
    <PerfcycleEtaskReassignWin v-model="reassignWinOpen" :row="reassignRow"
      :obj-name="reassignRow ? objNameOf(reassignRow) : ''"
      :unit-name="reassignRow ? (unitNames[reassignRow.UNITID] ?? reassignRow.UNITID) : ''"
      @saved="afterWrite(true)" />
    <!--F3-4 管理员只读查看：复用员工评分窗，admin 模式走 093 旁路端点、强制只读无写控件-->
    <PerfetaskScoreWin ref="scoreWinRef" v-model="scoreWinOpen" />
    <!--F7-S3 刀7 共评管理员只读窗（admin-view 端点，组件内强制只读）-->
    <PerfetaskSharedScoreWin ref="sharedScoreWinRef" v-model="sharedScoreWinOpen" />
    <!--F7-S3 刀7 共评单人指派（086，仅 4 型；只过户责任人）-->
    <PerfcycleEtaskSharedAssignWin v-model="sharedAssignWinOpen" :row="sharedAssignRow"
      :obj-name="sharedAssignRow ? objNameOf(sharedAssignRow) : ''"
      :group-name="sharedAssignRow ? (groupNames[sharedAssignRow.GROUPID ?? ''] ?? sharedAssignRow.GROUPID) : ''"
      :unit-name="sharedAssignRow ? (unitNames[sharedAssignRow.UNITID] ?? sharedAssignRow.UNITID) : ''"
      @saved="afterWrite(true)" />
    <!--F7-S3 刀7 共评重开（已关窗必填新截止日，仍开窗日期可选：留空不动窗口/给值顺带改期）；挂账1 传当前截止日供单元级副作用明示-->
    <PerfcycleEtaskSharedReopenWin v-model="sharedReopenWinOpen" :row="sharedReopenRow"
      :window-closed="sharedReopenRow ? !unitOpen(sharedReopenRow) : true"
      :current-win-end="sharedReopenRow ? winEndOf(sharedReopenRow) : null"
      :obj-name="sharedReopenRow ? objNameOf(sharedReopenRow) : ''"
      :unit-name="sharedReopenRow ? (unitNames[sharedReopenRow.UNITID] ?? sharedReopenRow.UNITID) : ''"
      @saved="afterWrite(true)" />
  </div>
</template>

<script setup lang="ts">
/**
 * 评价任务列表核心件（D-52 抽自 perfcycle_etask_tab）。
 * 数据源 POST /api/perfetask/query（093 点码，门控在宿主）；
 * /query 不做名字富化（契约明文），组/单元名用详情窗冻结映射，被评人名按 SHEETID 自拉考核表简表映射。
 * 两种挂载：①tab 全量模式（无预设，activate 懒加载）；②钻取窗锁定模式（presetGroupId/UnitId 固定，
 * presetTstate 单态或 presetTstates 多态合集；autoLoad 挂载即查）。
 * 写动作：退回（089）、强制放行（091）、指定改派（086），写后本表重载并 emit changed 让宿主刷看板。
 */
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { usePermission } from '@/hook/usePermission';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import {
  ETASK_API,
  ETASK_STATE_DICT,
  anonymousRaterLabel,
  rowTimeOf,
  type EtaskIdBody,
  type EtaskQueryBody,
  type EtaskRow,
  type ManualCloseBody,
  type ReopenBody,
  type TicketReturnBody,
} from '../../perfetask/utils/perfetask';
import type { DetailWindowRow, SheetRow } from '../utils/perfcycle';
import { groupTypeKind, isSharedEtask } from '../../perfetask/utils/perfshared';
import PerfcycleEtaskAssignWin from './perfcycle_etask_assign_win.vue';
import PerfcycleEtaskReassignWin from './perfcycle_etask_reassign_win.vue';
import PerfcycleEtaskSharedAssignWin from './perfcycle_etask_shared_assign_win.vue';
import PerfcycleEtaskSharedReopenWin from './perfcycle_etask_shared_reopen_win.vue';
import PerfetaskScoreWin from '../../perfetask/components/perfetask_score_win.vue';
import PerfetaskSharedScoreWin from '../../perfetask/components/perfetask_shared_score_win.vue';

const props = defineProps<{
  cycleId: string;
  /** 周期名：管理面 /query 不富化 CYCLENAME，查看窗标题区靠它覆盖裸 ID */
  cycleName?: string;
  /** 详情窗冻结的组名映射（键缺失退化为显示 ID） */
  groupNames: Record<string, string>;
  /** 详情窗冻结的单元名映射 */
  unitNames: Record<string, string>;
  /** 窗口行：组→单元联级选项与开窗态判定的唯一数据源 */
  windows: DetailWindowRow[];
  /** D-52 钻取锁定评价组（传值即锁定，不渲染组下拉） */
  presetGroupId?: string;
  /** D-52 钻取锁定评分单元 */
  presetUnitId?: string;
  /** D-52 单态预设：开窗即选中状态下拉，仍可改选/清空 */
  presetTstate?: string;
  /** D-52 多态合集预设（应评 1/2/4）；下拉选具体态后走单值，清空恢复合集 */
  presetTstates?: string[];
  /** F3-4 D-61 待再关闭钻取：传 '1' 即固定 REOPENFLAG=1 过滤 */
  presetReopenFlag?: string;
  /** 钻取窗场景挂载即自动装载；tab 场景不传，由父壳 activate 懒加载 */
  autoLoad?: boolean;
  /** R2c 布局规范：tab 内嵌时填满父容器、表头固定仅表体内滚；钻取窗不传保持视口 max-height */
  fillHeight?: boolean;
}>();
const emit = defineEmits<{
  (e: 'changed'): void;
  /**N1：状态下拉口径变化（含清空），钻取窗标题随实际查询口径联动 */
  (e: 'state-change', state: string): void;
}>();

const { hasPerm } = usePermission();
/** 089 管理员退回；后端注解是真防线，按钮显隐只是体验层 */
const canReturn = computed(() => hasPerm('perfEtask.return'));
/** 091 护栏强制放行 */
const canForce = computed(() => hasPerm('perfEtask.forcePrereq'));
/** 086 失败台账处置（D-50 指定/改派复用同点码，不新种权限） */
const canHandle = computed(() => hasPerm('perfEtask.handle'));
/** F3-4 090 任务纠错三件套（统一重开/任务改派/人工关闭；后端注解是真防线） */
const canCorrect = computed(() => hasPerm('perfEtask.correct'));
/** F3-4 管理员只读查看（093，与列表/钻取宿主同点码；评分窗走 admin 旁路端点强制只读） */
const canQuery = computed(() => hasPerm('perfEtask.query'));
/** D-50 小窗状态 */
const assignWinOpen = ref(false);
const assignRow = ref<EtaskRow | null>(null);
/** F3-4 任务改派单人小窗状态 */
const reassignWinOpen = ref(false);
const reassignRow = ref<EtaskRow | null>(null);
/** F7-S3 刀7 共评三小窗状态：管理员只读共填窗/单人指派/共评重开 */
const sharedScoreWinRef = ref<InstanceType<typeof PerfetaskSharedScoreWin>>();
const sharedScoreWinOpen = ref(false);
const sharedAssignWinOpen = ref(false);
const sharedAssignRow = ref<EtaskRow | null>(null);
const sharedReopenWinOpen = ref(false);
const sharedReopenRow = ref<EtaskRow | null>(null);

const result: DataResult = reactive(QueryUtils.getDefaultResult());
const loading = ref(false);
const page = ref(1);
//页大小不写死：分页器绑 result.pageSize、请求体不带 pageSize，
//统一由系统参数 farm2.config.system.list.pagesize（出厂 20）控制（单表维护规范 §分页）
/** D-45 人名关键字（服务端模糊；评价人关键字不匹配匿名票） */
const objKeyword = ref('');
const raterKeyword = ref('');
const groupFilter = ref('');
const unitFilter = ref('');
/** 初值取单态预设；多态合集不下拉预选（一个下拉表达不了 IN 合集），靠 buildBody 兜底 */
const stateFilter = ref(props.presetTstate ?? '');
/** 懒加载：tab 父壳首次切入调 activate()，autoLoad 场景 onMounted 自调；切走保留过滤/分页状态 */
const loaded = ref(false);
/** SHEETID → 被评人姓名（/query 不富化，本页自拉一次考核表简表，零 N+1） */
const sheetNameMap = ref<Record<string, string>>({});
/** 简表拉取失败：工具栏给重试入口，避免本次开窗全程被评人列退化为 ID */
const namesFailed = ref(false);

const rows = computed<EtaskRow[]>(() => (result.data ?? []) as EtaskRow[]);

/** D-52 钻取锁定态：组/单元双预设齐备即锁 */
const locked = computed(() => !!props.presetGroupId && !!props.presetUnitId);
const lockedGroupName = computed(() => props.groupNames[props.presetGroupId ?? ''] ?? props.presetGroupId ?? '');
const lockedUnitName = computed(() => props.unitNames[props.presetUnitId ?? ''] ?? props.presetUnitId ?? '');

/** 评价组选项：窗口行去重（评价组只通过单元窗口物化，无窗口的组本周期无任务可查） */
const groupOptions = computed(() => {
  const seen = new Map<string, string>();
  for (const w of props.windows) {
    if (!seen.has(w.groupId)) {
      seen.set(w.groupId, w.groupName || props.groupNames[w.groupId] || w.groupId);
    }
  }
  return [...seen].map(([id, name]) => ({ id, name }));
});

/** 评分单元选项：选了评价组则联级限缩到本组窗口单元 */
const unitOptions = computed(() => {
  const source = groupFilter.value
    ? props.windows.filter((w) => w.groupId === groupFilter.value)
    : props.windows;
  const seen = new Map<string, string>();
  for (const w of source) {
    if (!seen.has(w.unitId)) {
      seen.set(w.unitId, w.unitName || props.unitNames[w.unitId] || w.unitId);
    }
  }
  return [...seen].map(([id, name]) => ({ id, name }));
});

/** 组切换：已选单元不在新组范围内则清空，再回第一页重查 */
function onGroupChange() {
  if (unitFilter.value && !unitOptions.value.some((u) => u.id === unitFilter.value)) {
    unitFilter.value = '';
  }
  reload();
}

function buildBody(): EtaskQueryBody {
  //比较符沿用仓内 DataQuery 范式写 '='（契约 DBRule.compara）
  const rules: NonNullable<EtaskQueryBody['rules']> = [
    { key: 'CYCLEID', value: props.cycleId, compara: '=' },
  ];
  if (locked.value) {
    //钻取锁定：组/单元恒带，页面无改选入口
    rules.push({ key: 'GROUPID', value: props.presetGroupId ?? '', compara: '=' });
    rules.push({ key: 'UNITID', value: props.presetUnitId ?? '', compara: '=' });
  } else {
    if (groupFilter.value) {
      rules.push({ key: 'GROUPID', value: groupFilter.value, compara: '=' });
    }
    if (unitFilter.value) {
      rules.push({ key: 'UNITID', value: unitFilter.value, compara: '=' });
    }
  }
  const body: EtaskQueryBody = {
    rules,
    page: page.value,
    objKeyword: objKeyword.value.trim() || undefined,
    raterKeyword: raterKeyword.value.trim() || undefined,
  };
  if (stateFilter.value) {
    //下拉显式选态：单值规则（此时多态合集暂不发送，两入口互斥）
    rules.push({ key: 'TSTATE', value: stateFilter.value, compara: '=' });
  } else if (props.presetTstates?.length) {
    //下拉清空：恢复应评多态合集口径
    body.tstates = [...props.presetTstates];
  }
  if (props.presetReopenFlag) {
    //F3-4 D-61 待再关闭钻取：服务端按 '0'/'1' 白名单参数化
    body.reopenFlag = props.presetReopenFlag;
  }
  return body;
}

/**reset 使本组件全部在途请求失效；资源序号另防同周期筛选/翻页乱序覆盖。 */
let lifecycleGeneration = 0;
let listRequestSeq = 0;
let namesRequestSeq = 0;
function isCurrentRequest(generation: number, requestCycleId: string): boolean {
  return generation === lifecycleGeneration && requestCycleId === props.cycleId;
}

function load() {
  const generation = lifecycleGeneration;
  const requestCycleId = props.cycleId;
  const requestSeq = ++listRequestSeq;
  loading.value = true;
  farm2Request.search(ETASK_API.query, buildBody() as unknown as DataQuery)
    .then((remote: DataResult) => {
      if (requestSeq === listRequestSeq && isCurrentRequest(generation, requestCycleId)) {
        Object.assign(result, remote);
      }
    })
    .catch((msg: Error) => {
      if (requestSeq === listRequestSeq && isCurrentRequest(generation, requestCycleId)) {
        notice.byError(msg.message);
      }
    })
    .finally(() => {
      if (requestSeq === listRequestSeq && isCurrentRequest(generation, requestCycleId)) {
        loading.value = false;
      }
    });
}

function reload() {
  page.value = 1;
  load();
}

/** 状态下拉改选/清空：通知宿主口径变化（钻取窗标题联动）后重查 */
function onStateFilterChange() {
  emit('state-change', stateFilter.value);
  reload();
}

/**
 * M1（D-52 单审）：已加载过才重载——钻取窗内写操作后，宿主借此刷新并存的评价任务 tab，
 * 防陈旧行（如已退回仍显已交）诱导必败写操作；未激活过的 tab 不提前发请求，懒加载语义不变。
 */
function reloadIfLoaded() {
  if (loaded.value) {
    load();
  }
}

/** 被评人简表（与 360 页签 loadRaterSheetOptions 同源范式，pagesize=500 一次取足） */
function loadSheetNames() {
  const generation = lifecycleGeneration;
  const requestCycleId = props.cycleId;
  const requestSeq = ++namesRequestSeq;
  namesFailed.value = false;
  farm2Request.search('api/perfsheet/query', {
    cycleid: requestCycleId, page: 1, pagesize: 500,
  } as unknown as DataQuery)
    .then((remote: DataResult) => {
      if (requestSeq !== namesRequestSeq || !isCurrentRequest(generation, requestCycleId)) { return; }
      const sheetRows = (remote.data ?? []) as SheetRow[];
      sheetNameMap.value = Object.fromEntries(
        sheetRows.map((r) => [r.ID, r.OBJNAME || r.OBJKEY || r.ID]),
      );
    })
    .catch((msg: Error) => {
      if (requestSeq === namesRequestSeq && isCurrentRequest(generation, requestCycleId)) {
        namesFailed.value = true;
        notice.byError(msg.message);
      }
    });
}

/** 父壳 onTabChange 首次切入调用；autoLoad 场景 onMounted 自调 */
function activate() {
  if (loaded.value) {
    return;
  }
  loaded.value = true;
  reload();
  loadSheetNames();
}

onMounted(() => {
  if (props.autoLoad) {
    activate();
  }
});

/**
 * 父壳 openWin 复用同一组件实例（外壳未开 destroy-on-close），必须显式复位：
 * 否则 loaded 闸门使重开/跨周期看到上一周期任务行，甚至对陈旧行误发写动作（审查 M1）。
 * 钻取窗每次开窗走全新实例（v-if），复位仍把状态归位到预设而非裸空。
 */
function reset() {
  lifecycleGeneration++;
  listRequestSeq++;
  namesRequestSeq++;
  loading.value = false;
  loaded.value = false;
  page.value = 1;
  objKeyword.value = '';
  raterKeyword.value = '';
  groupFilter.value = '';
  unitFilter.value = '';
  stateFilter.value = props.presetTstate ?? '';
  namesFailed.value = false;
  sheetNameMap.value = {};
  Object.assign(result, QueryUtils.getDefaultResult());
}

function objNameOf(row: EtaskRow): string {
  return sheetNameMap.value[row.SHEETID] ?? row.SHEETID;
}

/** 跳过原因：台账富化值优先，缺失时兜底人话文案（后端置 null 的防御场景） */
function exemptTextOf(row: EtaskRow): string {
  return row.EXEMPTREASON || '无评价人，系统跳过';
}

/**
 * 评价人展示名（D-43 匿名口径单点收口）：匿名真人票显稳定编号的"匿名评价人 #N"，
 * 不泄漏真名/登录名；NONE 系统票由模板先行分流不进本函数；实名显姓名兜底登录名。
 */
function raterText(row: EtaskRow): string {
  if (row.ANONYMOUS === '1') {
    return anonymousRaterLabel(row.ID);
  }
  return row.RATERNAME || row.RATERKEY;
}

/** 该行所属评价人单元是否开窗中（退回的窗口态闸门；与父窗 unitWindowOpen 同口径） */
function unitOpen(row: EtaskRow): boolean {
  return props.windows.some((w) => w.unitId === row.UNITID && w.wstate === '2');
}

/** 该行所属单元窗口当前截止日（挂账1：重开弹窗明示旧期限与单元级影响）；无窗口行返 null */
function winEndOf(row: EtaskRow): string | null {
  return props.windows.find((w) => w.unitId === row.UNITID)?.winend ?? null;
}

/** 操作列是否有任一可显按钮（无权限/跳过/关闭态/护栏不阻塞显占位破折号；D-44 放行按钮看 PREREQBLOCKED） */
function hasAction(row: EtaskRow): boolean {
  //F7-S3 刀7：共评组四禁（退回/强制放行）无此动作，先短路避免显必败按钮（后端同尺硬拒）
  if (isSharedEtask(row)) {
    return false;
  }
  //退回仅开窗中渲染：关窗已交票的场景由「重开」承担，本函数不再为其占位
  return (canReturn.value && row.TSTATE === '2' && unitOpen(row))
    || (canForce.value && row.TSTATE === '1' && row.PREREQBLOCKED === '1');
}

/**
 * D-50 指定/改派显隐（D-65 起入口收进「更多」下拉，显隐口径恢复 D-50 原样）：
 * 086 权限+单元开窗中（D-47 纪律，不展示可点必报错的按钮）。
 * NONE 跳过票（TSTATE=3）显「指定评价人」补真人；真人待评票（TSTATE=1）显「评价改派」做单元名单集合编辑；
 * 已交/已关/待开一律不显（已交先退回、已关走纠错、待开无票可锚）。
 */
function canAssign(row: EtaskRow): boolean {
  //F7-S3 刀7：共评组不走集合名单编辑（四禁之一），改走 canSharedAssign 单人过户
  if (!canHandle.value || !unitOpen(row) || isSharedEtask(row)) {
    return false;
  }
  return row.RATERKEY === 'NONE' || row.TSTATE === '1';
}

/**
 * F7-S3 刀7 共评单人指派（086 复用）：仅共评待评真人票且窗口开放中。
 * 契约：已交/已关须先重开、窗口已关后端硬拒；只过户责任人两列，不迁共评值/动态行。
 */
function canSharedAssign(row: EtaskRow): boolean {
  return isSharedEtask(row) && canHandle.value && unitOpen(row)
    && row.TSTATE === '1' && row.RATERKEY !== 'NONE';
}

/*--------------------------------- D-65 操作列「更多」下拉 ---------------------------------*/

/** 下拉菜单项：divided=该项上方画分组横线；danger/warning 控制文字色（非 scoped 样式生效） */
interface RowAction {
  key: string;
  label: string;
  divided?: boolean;
  danger?: boolean;
  warning?: boolean;
}

/**
 * 按行组装「更多」菜单，三组顺序固定、组间横线只在本组有项且前面已有菜单项时出现：
 * ①改派类：评价改派/指定评价人（086）、任务改派（090）
 * ②流程处置：退回（089）、强制放行（091）
 * ③纠错：重开、人工关闭（090）
 */
function rowActions(row: EtaskRow): RowAction[] {
  const shared = isSharedEtask(row);
  const group1: RowAction[] = [];
  if (canAssign(row)) {
    group1.push({ key: 'assign', label: row.RATERKEY === 'NONE' ? '指定评价人' : '评价改派' });
  }
  if (canSharedAssign(row)) {
    group1.push({ key: 'sharedAssign', label: '共评单人指派' });
  }
  if (canReassign(row)) {
    group1.push({ key: 'reassign', label: '任务改派' });
  }
  const group2: RowAction[] = [];
  //F7-S3 刀7：退回/强制放行为环评专属，共评行不渲染（后端 rejectSharedTask 同尺硬拒）
  if (!shared && canReturn.value && row.TSTATE === '2' && unitOpen(row)) {
    group2.push({ key: 'return', label: '退回', danger: true });
  }
  if (!shared && canForce.value && row.TSTATE === '1' && row.PREREQBLOCKED === '1') {
    group2.push({ key: 'force', label: '强制放行', warning: true });
  }
  const group3: RowAction[] = [];
  if (canReopen(row)) {
    group3.push({ key: 'reopen', label: '重开', warning: true });
  }
  if (canManualClose(row)) {
    group3.push({ key: 'close', label: '关闭', danger: true });
  }
  if (group2.length && group1.length) {
    group2[0].divided = true;
  }
  if (group3.length && (group1.length || group2.length)) {
    group3[0].divided = true;
  }
  return [...group1, ...group2, ...group3];
}

/** 下拉命令派发：处理函数与原平铺按钮完全相同，仅触发方式改为 command */
function onRowCommand(cmd: string, row: EtaskRow): void {
  switch (cmd) {
    case 'assign':
      onAssign(row);
      break;
    case 'sharedAssign':
      onSharedAssign(row);
      break;
    case 'reassign':
      onReassign(row);
      break;
    case 'return':
      onReturn(row);
      break;
    case 'force':
      onForce(row);
      break;
    case 'reopen':
      onReopen(row);
      break;
    case 'close':
      onManualClose(row);
      break;
    default:
      break;
  }
}

function onAssign(row: EtaskRow) {
  assignRow.value = row;
  assignWinOpen.value = true;
}

/** F7-S3 刀7 共评单人指派小窗 */
function onSharedAssign(row: EtaskRow) {
  sharedAssignRow.value = row;
  sharedAssignWinOpen.value = true;
}

/*--------------------------------- F3-4 任务纠错三件套 ---------------------------------*/

/**
 * 任务改派显隐（090）：NONE 占位不显；真人票待评(1)/已交(2)/已关(4) 任意窗口态均可改派。
 * 2026-11-10 拍板放开：开窗期待评票与「评价改派」（086 名单集合编辑、删票重建）并排显隐——
 * 前者单票带草稿过户不丢内容，后者管整单元名单；两按钮定名区分，列头 info 图标有说明。
 */
function canReassign(row: EtaskRow): boolean {
  //F7-S3 刀7：共评组任务改派四禁之一，责任人过户只走共评单人指派
  if (!canCorrect.value || row.RATERKEY === 'NONE' || isSharedEtask(row)) {
    return false;
  }
  return row.TSTATE === '1' || row.TSTATE === '2' || row.TSTATE === '4';
}

/**
 * 统一重开显隐（090）：环评=已关闭(4) 任意来源可救（人工关错可救 CLOSESOURCE=2）、已交仅关窗后走此通道；
 * 共评无退回/撤回通道，2/4 态均可重开（开窗不带新截止日，关窗在共评重开小窗必填未来日）。
 */
function canReopen(row: EtaskRow): boolean {
  if (!canCorrect.value) {
    return false;
  }
  if (isSharedEtask(row)) {
    return row.TSTATE === '4' || row.TSTATE === '2';
  }
  if (row.TSTATE === '4') {
    return true;
  }
  return row.TSTATE === '2' && !unitOpen(row);
}

/** 人工关闭显隐（090）：仅待评真人票（含关窗期重开票），NONE 占位走跳过语义 */
function canManualClose(row: EtaskRow): boolean {
  return canCorrect.value && row.RATERKEY !== 'NONE' && row.TSTATE === '1';
}

/** 操作列是否存在任一可点按钮（无权限/跳过/无格可操作时显破折号占位） */
function hasAnyOp(row: EtaskRow): boolean {
  return canView(row) || canAssign(row) || canSharedAssign(row) || canReassign(row) || canReopen(row)
    || canManualClose(row) || (row.RATERKEY !== 'NONE' && hasAction(row));
}

/** 只读查看：093 权限+真人票（NONE 占位无票内容可看），任何任务态都允许 */
function canView(row: EtaskRow): boolean {
  return canQuery.value && row.RATERKEY !== 'NONE';
}

/** 评分窗（管理员只读模式：走 admin 旁路端点，组件内强制只读） */
const scoreWinRef = ref<InstanceType<typeof PerfetaskScoreWin>>();
const scoreWinOpen = ref(false);
function onView(row: EtaskRow) {
  //管理面行无名称富化：组名取详情窗映射、周期名取 prop，显式传入避免查看窗露裸 ID
  const groupName = props.groupNames[row.GROUPID ?? ''] ?? row.GROUPID ?? '';
  //F7-S3 刀7：共评行分流到共填只读窗（admin-view），环评行仍走老评分窗（admin/ticket）
  if (isSharedEtask(row)) {
    sharedScoreWinRef.value?.openWin(row, true, objNameOf(row), groupName, props.cycleName ?? '');
    return;
  }
  scoreWinRef.value?.openWin(row, true, groupName);
}

function onReassign(row: EtaskRow) {
  reassignRow.value = row;
  reassignWinOpen.value = true;
}

function onReopen(row: EtaskRow) {
  //F7-S3 刀7：共评重开走专用小窗（已关窗必填晚于今天的新截止日，仍开窗日期可选，留空不动窗口）
  if (isSharedEtask(row)) {
    sharedReopenRow.value = row;
    sharedReopenWinOpen.value = true;
    return;
  }
  ElMessageBox.prompt(
    `确认重开评价人「${raterText(row)}」评价「${objNameOf(row)}」的任务？
     重开后任务转回待评价；窗口已关时该任务凭特许标记仍可交票。可填写重开说明（可选，≤512 字，留空清空原有备注）：`,
    '统一重开', {
      inputType: 'textarea',
      inputPlaceholder: '例如：请补充关键事例后重新评分',
      inputValidator: (v: string) => (v ?? '').trim().length <= 512 || '不能超过 512 字',
    })
    .then(({ value }) => doReopen(row, value))
    .catch(() => { /*取消*/ });
}

function doReopen(row: EtaskRow, raw: string | null) {
  const reason = (raw ?? '').trim();
  const body: ReopenBody = { id: row.ID, reason: reason || null };
  farm2Request.submit(ETASK_API.reopen, RequestTypeEnum.post, loading, body)
    .then(() => {
      notice.bySuccess('已重开，任务转回待评价（记入审计）');
      afterWrite(true);
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

function onManualClose(row: EtaskRow) {
  //F7-S3 刀7：共评人工关闭只翻任务态 1→4，共填当前值/动态行保留（无环评草稿可清）
  const shared = isSharedEtask(row);
  const effectText = shared
    ? ''
    : '关闭后草稿内容将清理，如需救回可「重开」。';
  ElMessageBox.confirm(
    `确认人工关闭评价人「${raterText(row)}」评价「${objNameOf(row)}」的待评任务？${effectText}`,
    '关闭', { type: 'warning', confirmButtonText: '继续关闭' })
    .then(() => promptManualCloseReason(row))
    .catch(() => { /*取消*/ });
}

function promptManualCloseReason(row: EtaskRow) {
  ElMessageBox.prompt('可填写关闭原因（可选，≤512 字，留空清空原有备注）：', '人工关闭', {
    inputType: 'textarea',
    inputPlaceholder: '例如：该评价人本期无需填写',
    inputValidator: (v: string) => (v ?? '').trim().length <= 512 || '不能超过 512 字',
  })
    .then(({ value }) => doManualClose(row, value))
    .catch(() => { /*取消*/ });
}

function doManualClose(row: EtaskRow, raw: string | null) {
  const reason = (raw ?? '').trim();
  const body: ManualCloseBody = { id: row.ID, reason: reason || null };
  farm2Request.submit(ETASK_API.close, RequestTypeEnum.post, loading, body)
    .then(() => {
      notice.bySuccess('已人工关闭（记入审计）');
      afterWrite(true);
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

function onReturn(row: EtaskRow) {
  ElMessageBox.prompt(
    `退回后评价人「${raterText(row)}」的该任务转回待评价，已填内容保留并在其列表挂退回原因。
     请填写退回原因（必填，≤512 字）：`,
    '管理员退回', {
      inputType: 'textarea',
      inputPlaceholder: '例如：请补充关键事例后重新评分',
      inputValidator: (v: string) => {
        const text = (v ?? '').trim();
        if (!text) {
          return '退回原因不能为空';
        }
        return text.length <= 512 || '不能超过 512 字';
      },
    })
    .then(({ value }) => doReturn(row, value.trim()))
    .catch(() => { /*取消*/ });
}

function doReturn(row: EtaskRow, reason: string) {
  const body: TicketReturnBody = { id: row.ID, reason };
  farm2Request.submit(ETASK_API.return, RequestTypeEnum.post, loading, body)
    .then(() => {
      notice.bySuccess('已退回，任务转回待评价（记入审计）');
      afterWrite(true);
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

function onForce(row: EtaskRow) {
  ElMessageBox.confirm(
    `确认对评价人「${raterText(row)}」评价「${objNameOf(row)}」的任务强制放行？`,
    '护栏强制放行', { type: 'warning', confirmButtonText: '确认放行' })
    .then(() => doForce(row))
    .catch(() => { /*取消*/ });
}

function doForce(row: EtaskRow) {
  const body: EtaskIdBody = { id: row.ID };
  farm2Request.submit(ETASK_API.forcePrereq, RequestTypeEnum.post, loading, body)
    .then(() => {
      notice.bySuccess('已强制放行，评价人提交时将旁路前置护栏');
      afterWrite();
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

/**
 * 写后刷新：本表重载 + 通知父窗刷详情（进度看板计数）与宿主周期列表。
 * tstateChanged=true（退回 2→1）且带状态过滤时，末页唯一行会离开结果集，
 * 先退一页防空闪与 EP 钳制补发的重复请求（同 029 页 onScoreChanged 范式，审查 L1）。
 */
function afterWrite(tstateChanged = false) {
  if (tstateChanged && stateFilter.value && page.value > 1 && rows.value.length === 1) {
    page.value--;
  }
  load();
  emit('changed');
}

/** 总数供父壳标题展示（expose 的 computed 经实例代理自动解包） */
const totalSize = computed(() => result.totalSize);

defineExpose({ activate, reset, reloadIfLoaded, totalSize });
</script>

<style scoped>
/* 视觉值对齐 perfcycle_detail_win 的 pd-* 同名件（父窗样式 scoped 不可跨组件复用，本组件自持 et- 前缀） */
/*fill 模式（tab 内嵌）才撑满父高；钻取窗保持自然流+视口 max-height*/
.et-list.is-fill {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.et-table-wrap.is-fill {
  flex: 1;
  min-height: 0;
  min-width: 0;
}
.et-ops {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
  flex: 0 0 auto;
}

.et-ops-side {
  display: flex;
  align-items: center;
  gap: 8px;
}

.et-ops-query {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-left: auto;
}

.et-search {
  width: 170px;
}

/*D-65 操作列入口容器：查看+更多下拉同基线垂直居中、间距统一，规避 el-dropdown(div) 与 el-button 基线错位*/
.et-op-cell {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.et-filter {
  width: 150px;
}

.et-filter-sm {
  width: 120px;
}

.et-table {
  width: 100%;
}

/*操作列头：说明集中在 info 图标一处，行内按钮零 tooltip*/
.et-op-head {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  justify-content: center;
}

.et-op-head-icon {
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 14px;
}

/*列头说明弹层：每条一行，行距拉开便于阅读*/
.et-op-tip div {
  line-height: 1.7;
}

.et-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}

.et-none {
  color: var(--el-text-color-placeholder);
}

/*组类型列标签：环评=系统蓝、共评=青色，同尺寸描边风格，与 029 列表同尺*/
.group-type-tag--eval {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
}

.group-type-tag--shared {
  color: var(--el-color-cyan-600, #08979c);
  border-color: var(--el-color-cyan-500, #13c2c2);
  background: var(--el-color-cyan-50, #e6fffb);
}

.group-type-empty {
  color: var(--el-text-color-placeholder);
}

/*退回原因单元格：危险标签+截断文本横排，全文走 tooltip（同 029 员工页样式） */
.et-note {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  vertical-align: middle;
}

.et-note-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-color-danger);
}

/*跳过原因：系统生成，用次级灰与人工退回的红字区分语义*/
.et-note-text--skip {
  color: var(--el-text-color-secondary);
}

/*F3-4 关闭原因/重开说明：机器标记已由标签色表达，文本统一次级灰，避免满屏红字误读为退票*/
.et-note-text--muted {
  color: var(--el-text-color-secondary);
}
</style>

<!--D-65 下拉弹层 teleport 到 body，scoped 样式选不中，用非 scoped 块+唯一 popper-class 限定防全局污染-->
<style>
.et-more-menu .el-dropdown-menu__item {
  font-size: 13px;
}

.et-more-menu .el-dropdown-menu__item.et-danger {
  color: var(--el-color-danger);
}

.et-more-menu .el-dropdown-menu__item.et-warning {
  color: var(--el-color-warning);
}
</style>
