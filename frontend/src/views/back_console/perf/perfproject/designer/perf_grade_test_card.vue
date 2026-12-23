<template>
  <!--等次测试卡（F4/F6b）：长在等次规则窗内。选启用测试套→运算→逐人档位；
      运算始终用窗内当前草稿树作 gradeOverride（未保存也能边改边测，不改已保存配置）。
      F6b：分段名额台账条+行展开看定档时间线（静态步骤条）。-->
  <Farm_dialog_section class="gtc-section">
    <template #title>
      <span>等次测试卡</span>
      <el-tag size="small" type="success" effect="plain" round class="gtc-tag">测试</el-tag>
      <el-tooltip placement="top" effect="light">
        <template #content>
          <div style="max-width: 320px; line-height: 1.6;">
            用「测试」抽屉里录入的测试数据，把当前编辑的分档规则真机算一遍（草稿直接试算，无需保存）；
            已保存配置的定档在测试抽屉选中根组后点「运算（含定档）」。
          </div>
        </template>
        <el-icon class="fds-title-info"><InfoFilled /></el-icon>
      </el-tooltip>
    </template>
    <div class="gtc-bar">
      <el-button type="success" plain :loading="computing" @click="runGrade(false)">
        ▶ 运算定档
      </el-button>
      <el-button plain icon="EditPen" type="primary"
        :title="selectedKey ? `给「${selectedKey}」录评价票/引用分/事件记录` : '弹窗选一名被评人录入'"
        @click="openDataEntry()">录入数据</el-button>
      <span v-if="theSet" class="gtc-set">测试套：{{ theSet.setName }}（{{ persons.length }} 人）</span>
      <span v-else class="gtc-set gtc-set--empty">尚无测试套，运算时自动建「默认」套</span>
      <span v-if="result" class="gtc-stats">
        入档 {{ enteredCount }} 人 · 不入档 {{ notEnteredCount }} 人 ·
        未参评 {{ inactiveCount }} 人
        <span class="gtc-stats-hint">（点行首箭头看每人定档过程）</span>
      </span>
    </div>

    <el-alert v-for="(w, i) in topWarnings" :key="i" :title="w.message" :closable="false"
      type="warning" show-icon class="gtc-warn" />

    <!--F6b 分段台账：每段 R0/入档人数+排序名额占用（纯分数线方案只有人数行）-->
    <div v-if="segRows.length" class="gtc-segs">
      <div v-for="seg in segRows" :key="seg.key" class="gtc-seg">
        <div class="gtc-seg-head">
          <span class="gtc-seg-name" :title="seg.name">{{ seg.name }}</span>
          <span class="gtc-seg-stat">
            参评 {{ seg.rosterSize }} 人 · 入档 {{ seg.entered }} 人
            <template v-if="hasRankedSlot(seg)"> · 名额{{ roundingLabel }}</template>
          </span>
        </div>
        <!--R43 档位分布：档字典逐档等宽格——徽标/人数/口径三行对齐；
            排序名额档带名额与溢出/0/未取满标，兜底档标承接，直定档只显人数，未引用档显提示-->
        <div class="gg-grid">
          <div v-for="g in result?.grades ?? []" :key="g.key" class="gg-cell"
            :class="{ 'is-zero': gradeCount(seg, g.key) === 0 }" :title="gradeTip(seg, g.key)">
            <div class="gg-head">
              <el-tag :color="gradeColor(g.key)" effect="dark" disable-transitions size="small">
                {{ gradeLabel(g.key) }}
              </el-tag>
            </div>
            <div class="gg-count"><b>{{ gradeCount(seg, g.key) }}</b><i>人</i></div>
            <div v-if="rankRow(seg, g.key)" class="gg-meta"
              :class="{
                'gg-meta--primary': rankRow(seg, g.key)!.tiedOverflow,
                'gg-meta--warn': rankRow(seg, g.key)!.quota === 0,
                'gg-meta--info': !rankRow(seg, g.key)!.tiedOverflow
                  && rankRow(seg, g.key)!.quota !== 0
                  && rankRow(seg, g.key)!.actual < (rankRow(seg, g.key)!.quota ?? 0),
              }">
              <span v-if="rankRow(seg, g.key)!.tiedOverflow">同分溢出 · </span>
              <span v-else-if="rankRow(seg, g.key)!.quota === 0">名额为 0 · </span>
              <span v-else-if="rankRow(seg, g.key)!.actual < (rankRow(seg, g.key)!.quota ?? 0)">未取满 · </span>
              名额 <b>{{ rankRow(seg, g.key)!.quota }}</b>
              <span v-if="rankRow(seg, g.key)!.quotaBase" class="gg-base">
                （{{ rankRow(seg, g.key)!.quotaBase === 'pool' ? '按池' : '按全段' }}）
              </span>
            </div>
            <div v-else-if="restRow(seg, g.key)" class="gg-meta">兜底承接 · 不限名额</div>
            <div v-else-if="!(result?.usedGradeKeys ?? []).includes(g.key)" class="gg-meta gg-meta--warn">规则未引用</div>
            <div v-else class="gg-meta gg-meta--blank">&nbsp;</div>
          </div>
        </div>
        <!--嵌套规则名额（未直挂档叶）：路径形式保留审计信息-->
        <div v-if="nestedRows(seg).length" class="gg-nested">
          <span v-for="(q, qi) in nestedRows(seg)" :key="'n' + qi" :title="quotaTip(q)">
            嵌套名额 实际 {{ q.actual }}/名额 {{ q.quota ?? '不限' }}
          </span>
        </div>
      </div>
    </div>

    <el-table v-if="result" :data="rowsSorted" size="small" border class="gtc-table"
      :row-class-name="rowClass" highlight-current-row @current-change="onRowSelect">
      <el-table-column type="expand">
        <template #default="{ row }">
          <div class="gtc-expand">
            <Perf_grade_timeline v-if="row.timeline && row.timeline.length"
              :steps="row.timeline" :grades="result?.grades" />
            <div v-else-if="row.notEntered" class="gtc-expand-path">
              树未承接路径：{{ (row.notEnteredPath || []).join(' → ') }}
            </div>
            <div v-else class="gtc-expand-empty">该人员未进定档（未出分/免考/离职不在 R0 内）</div>
          </div>
        </template>
      </el-table-column>
      <el-table-column prop="objkey" label="被评人" min-width="110" />
      <el-table-column label="总分" width="118" align="right">
        <template #default="{ row }">
          <span>{{ row.totalScore ?? '—' }}</span>
          <el-tooltip v-if="row.coefApplied != null && row.coefApplied !== 1" placement="top" effect="light">
            <template #content>
              <div>总分已自动乘系数 ×{{ row.coefApplied }}（仅作用总分一次）；</div>
              <div>自定义公式模式不自动乘，需在公式中显式引用 {sheet.coef}。</div>
            </template>
            <span class="gtc-coef-tag">×{{ row.coefApplied }}</span>
          </el-tooltip>
        </template>
      </el-table-column>
      <el-table-column label="分段" width="90">
        <template #default="{ row }">{{ segmentLabel(row.segmentKey) }}</template>
      </el-table-column>
      <el-table-column label="名次" width="84" align="center">
        <template #default="{ row }">
          <span v-if="row.rankNo != null"
            :title="`分段：${segmentLabel(row.segmentKey)}`">
            {{ row.rankNo }}<i class="gtc-rank-of">/{{ row.rosterSize }}</i>
          </span>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column label="最终等次" min-width="120">
        <template #default="{ row }">
          <el-tag v-if="row.finalGrade" :color="gradeColor(row.finalGrade)"
            class="gtc-grade" effect="dark" disable-transitions>
            {{ gradeLabel(row.finalGrade) }}
          </el-tag>
          <el-tooltip v-else-if="row.notEntered" :content="(row.notEnteredPath || []).join(' → ')"
            placement="top">
            <el-tag type="info" effect="plain">不入档</el-tag>
          </el-tooltip>
          <span v-else-if="row.finalGrade === null" class="gtc-none">—</span>
        </template>
      </el-table-column>
      <el-table-column label="无事件档" width="92" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.gradeByScoreOnly && row.gradeByScoreOnly !== row.finalGrade"
            size="small" type="warning" effect="plain"
            title="假设处分/获奖等事件从未发生，按分数会得到的等次">
            {{ gradeLabel(row.gradeByScoreOnly) }}
          </el-tag>
          <span v-else class="gtc-none">—</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" min-width="150">
        <template #default="{ row }">
          <span v-if="row.resigned" class="gtc-state gtc-state--gray">已离职</span>
          <span v-else-if="isExempt(row.exempttype)" class="gtc-state gtc-state--gray">
            免考核（{{ exemptFallbackName(row.exempttype) }}）
          </span>
          <span v-else-if="!row.computable" class="gtc-state gtc-state--warn">
            未出分：{{ pendingText(row.pendingReason) }}
          </span>
          <span v-else-if="row.notEntered" class="gtc-state gtc-state--warn">
            树未承接（{{ lastPath(row.notEnteredPath) }}）
          </span>
          <span v-else-if="row.warnings?.length" class="gtc-state gtc-state--warn"
            :title="row.warnings.map((w: WarningRow) => w.message).join('；')">
            {{ row.warnings[0].message }}
          </span>
          <span v-else class="gtc-state gtc-state--ok">参评入档</span>
        </template>
      </el-table-column>
    </el-table>
    <div v-else class="gtc-empty">
      被评人与测试数据在右侧「测试」抽屉维护；表中点选一行后可直接「录入数据」，然后点运算看每人落到哪个档。
    </div>

    <!--录入数据复用测试抽屉的统一组件（根组批量体=子树叶组 tab 一站式，事件记录页同窗携带）-->
    <Perf_test_entry_win ref="entryWinRef" @saved="onTestDataChanged" />
  </Farm_dialog_section>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//等次测试卡（F4 §2.3/§11）：trygrade 端点的窗内绿卡。
//草稿树直传 gradeOverride：改几下树点一下运算立即看档位变化，不触库。
import { computed, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { InfoFilled } from '@element-plus/icons-vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { TryGradePerson, TryGradeResult, GradeQuotaRow, GradeSegmentView } from '../utils/perfproject';
import type { GroupNode, UnitNode, GitemNode } from '../utils/perfproject';
import { buildBatchEntryTabs } from '../utils/perfTestEntry';
import { fetchTdataPersons, type TdataPerson, type TdataEvent } from '../utils/perfTdata';
import Perf_test_entry_win from './perf_test_entry_win.vue';
import Perf_grade_timeline from './perf_grade_timeline.vue';
import { pendingText } from '../../components/perfScoreTree';
import { exemptFallbackName } from '../../perfcycle/utils/perfcycle';

interface TdataSet { id: string; setName: string; }
interface WarningRow { code: string; message: string; }

const props = defineProps<{
  projectId: string;
  /**取窗内当前草稿信封 JSON（gradeOverride）；空=用项目已保存配置*/
  overrideEnvelope?: () => string | null;
  /**数据录入所需方案结构（与测试抽屉同源 props）*/
  groups: GroupNode[];
  units: UnitNode[];
  gitems: GitemNode[];
  refLinesMap: Record<string, { prokey: string; name: string; instaggr: string }[]>;
}>();

const theSet = ref<TdataSet | null>(null);
const computing = ref(false);
const result = ref<TryGradeResult | null>(null);
/**表格当前选中人（数据录入目标）*/
const selectedKey = ref('');
const entryWinRef = ref<InstanceType<typeof Perf_test_entry_win>>();

const onRowSelect = (row: TryGradePerson | null): void => {
  selectedKey.value = row?.objkey || '';
};

const persons = computed(() => result.value?.persons ?? []);
const enteredCount = computed(() => persons.value.filter((p) => !!p.finalGrade).length);
const notEnteredCount = computed(() => persons.value.filter((p) => p.notEntered).length);
const inactiveCount = computed(() => persons.value.filter((p) =>
  p.resigned || isExempt(p.exempttype) || !p.computable).length);
const topWarnings = computed<WarningRow[]>(() => result.value?.warnings ?? []);

const gradeColor = (key: string): string =>
  result.value?.grades.find((g) => g.key === key)?.color || '#909399';
const gradeLabel = (key: string): string => {
  const g = result.value?.grades.find((x) => x.key === key);
  return g ? `${g.key} ${g.name}` : key;
};
const isExempt = (t: string | null): boolean => !!t && t !== '0';
const lastPath = (path: string[] | null): string =>
  path && path.length ? path[path.length - 1] : '未承接';
/**F6b 段台账行（引擎实际跑出的段；段名后端已解析机构/岗位中文）*/
const segRows = computed(() => result.value?.segments ?? []);
/**R43 取整口径中文（台账标注）*/
const roundingLabel = computed(() => {
  switch (result.value?.quotaRounding) {
    case 'CEILING': return '向上取整（不足 1 按 1）';
    case 'FLOOR': return '向下取整（不超比例）';
    default: return '四舍五入';
  }
});

const segmentLabel = (key: string | null): string => {
  if (!key) { return '—'; }
  const seg = result.value?.segments?.find((s) => s.key === key);
  return seg?.name ?? (key === 'ALL' ? '全体' : key);
};

/**该档在本段的实际入档人数（逐人 finalGrade 聚合）*/
const gradeCount = (seg: GradeSegmentView, gradeKey: string): number =>
  persons.value.filter((p) => p.segmentKey === seg.key && p.finalGrade === gradeKey).length;
/**该档在本段的排序名额账（ratio/last；直定档与未引用档返回 undefined）*/
const rankRow = (seg: GradeSegmentView, gradeKey: string): GradeQuotaRow | undefined =>
  seg.quotaRows.find((q) => q.gradeKey === gradeKey && q.slotType !== 'rest');
const restRow = (seg: GradeSegmentView, gradeKey: string): GradeQuotaRow | undefined =>
  seg.quotaRows.find((q) => q.gradeKey === gradeKey && q.slotType === 'rest');
const nestedRows = (seg: GradeSegmentView): GradeQuotaRow[] =>
  seg.quotaRows.filter((q) => !q.gradeKey);
const hasRankedSlot = (seg: GradeSegmentView): boolean =>
  seg.quotaRows.some((q) => q.slotType !== 'rest');

/**档徽标悬停：路径+名额/实际/溢出/未取满/兜底的完整解释*/
const gradeTip = (seg: GradeSegmentView, gradeKey: string): string => {
  const q = rankRow(seg, gradeKey) || restRow(seg, gradeKey);
  if (!q) {
    return (result.value?.usedGradeKeys ?? []).includes(gradeKey)
      ? `${gradeLabel(gradeKey)}：分数/条件直定档（不经排序名额），本段实际 ${gradeCount(seg, gradeKey)} 人`
      : `${gradeLabel(gradeKey)}：等级定义中存在但分档规则未引用，永远不会产生该档`;
  }
  if (q.slotType === 'rest') {
    return `${q.nodePath}：兜底承接剩余人员（不限名额），本段实际承接 ${q.actual} 人`;
  }
  if (q.quota === 0) {
    return `${q.nodePath}：本段参评 ${seg.rosterSize} 人，比例名额${roundingLabel.value}后为 0，`
      + '无人能进入此档（人流入后续名额；需要至少 1 个名额可在「分组计算」改向上取整）';
  }
  const tail = q.tiedOverflow
    ? '（与边界同分者一并保留，宁超不斩/宁严勿漏）'
    : q.actual < (q.quota ?? 0) ? '（合格人数不足，名额作废不凑档）' : '';
  return `${q.nodePath}：实际 ${q.actual}/名额 ${q.quota}${tail}`;
};

/**嵌套名额台账悬停说明*/
const quotaTip = (q: GradeQuotaRow): string =>
  `${q.nodePath}：实际 ${q.actual}/名额 ${q.quota ?? '不限（兜底）'}`;
/**行序：分段→名次（R0 在前），未参评沉底*/
const rowsSorted = computed<TryGradePerson[]>(() => {
  const arr = [...persons.value];
  arr.sort((a, b) => {
    if ((a.rankNo == null) !== (b.rankNo == null)) { return a.rankNo == null ? 1 : -1; }
    if (a.segmentKey !== b.segmentKey) { return (a.segmentKey || '').localeCompare(b.segmentKey || ''); }
    if (a.rankNo != null && b.rankNo != null && a.rankNo !== b.rankNo) { return a.rankNo - b.rankNo; }
    return a.objkey.localeCompare(b.objkey);
  });
  return arr;
});
const rowClass = ({ row }: { row: TryGradePerson }): string =>
  row.notEntered ? 'gtc-row--notentered' : '';

const ensureSet = async (): Promise<TdataSet | null> => {
  if (theSet.value) { return theSet.value; }
  try {
    const resp = await farm2Request.submit(`api/perftdata/list?projectId=${props.projectId}`,
      RequestTypeEnum.get, undefined) as { data?: TdataSet[] };
    let s: TdataSet | null = (resp.data || [])[0] ?? null;
    if (!s) {
      const created = await farm2Request.submit('api/perftdata', RequestTypeEnum.post, undefined,
        { projectId: props.projectId, setName: '默认' }) as { data?: TdataSet };
      s = created.data ?? null;
      if (s) {
        await farm2Request.submit(`api/perftdata/${s.id}/active`, RequestTypeEnum.put, undefined);
      }
    }
    theSet.value = s;
    return s;
  } catch (msg) {
    notice.byError((msg as Error).message);
    return null;
  }
};

const runGrade = async (force: boolean): Promise<void> => {
  const s = theSet.value || await ensureSet();
  if (!s) { return; }
  computing.value = true;
  try {
    const override = props.overrideEnvelope ? props.overrideEnvelope() : null;
    const resp = await farm2Request.submit(`api/perfproject/${props.projectId}/trygrade`,
      RequestTypeEnum.post, undefined,
      { tdataId: s.id, gradeOverride: override, force }) as { data?: TryGradeResult };
    result.value = resp.data || null;
  } catch (msg) {
    result.value = null;
    const message = (msg as Error).message || '';
    //R17 完整性预检：给强制运算逃生门（缺值者 pending、不进 R0 分母）
    if (message.includes('测试数据不完整')) {
      try {
        await ElMessageBox.confirm(message, '测试数据不完整', {
          type: 'warning', confirmButtonText: '强制运算（预演缺值场景）', cancelButtonText: '去补数',
          distinguishCancelAndClose: true,
        });
        await runGrade(true);
        return;
      } catch (cancel) {
        if (cancel instanceof Error) { notice.byError(cancel.message); }
        return;
      }
    }
    notice.byError(message);
  } finally {
    computing.value = false;
  }
};

/*--------------------------------- 录入数据（复用测试抽屉的统一组件）---------------------------------*/

const rootGroup = computed<GroupNode | undefined>(() =>
  props.groups.find((g) => g.parentid === 'NONE' || !g.parentid));

/**
 * 锁定操作目标人（「录入数据」选人共用）：表格选中行优先；
 * 未选中则拉花名册——0 人报错引导、1 人直选、多人弹框手选。返回 null=已提示或用户取消。
 */
const pickPerson = async (s: TdataSet): Promise<{ objkey: string; persons: TdataPerson[] } | null> => {
  const all = await fetchTdataPersons(s.id);
  let objkey = selectedKey.value;
  if (!objkey) {
    const names = all.map((p) => String(p.objkey || ''));
    if (names.length === 0) {
      notice.byError('还没有被评人——请到右侧「测试」抽屉添加（＋添加被评人）');
      return null;
    }
    if (names.length === 1) { objkey = names[0]; }
    else {
      try {
        const { value } = await ElMessageBox.prompt(
          `为哪名被评人录入？（${names.slice(0, 20).join('、')}${names.length > 20 ? '…' : ''}）`,
          '选择被评人', { inputPlaceholder: '输入姓名（与花名册完全一致）', confirmButtonText: '录入' });
        objkey = (value || '').trim();
        if (!objkey || !names.includes(objkey)) { notice.byError('花名册中没有这个人'); return null; }
      } catch {
        return null;
      }
    }
  }
  return { objkey, persons: all };
};

/**
 * 录入数据=根组批量体（R38 一站式：子树环评/共评/引用叶组各一页 tab，末尾固定事件记录页），
 * 与测试抽屉选中根组后的「数据录入」是同一扇窗、同一后端、同一套页签拼装（utils/perfTestEntry）。
 * 被评人花名册（添加/机构/岗位/等次参数）统一在测试抽屉维护，本卡不重复入口。
 */
const openDataEntry = async (): Promise<void> => {
  const s = theSet.value || await ensureSet();
  if (!s) { return; }
  const root = rootGroup.value;
  if (!root) { notice.byError('项目缺少根组（总分）'); return; }
  const picked = await pickPerson(s);
  if (!picked) { return; }
  const person = picked.persons.find((p) => p.objkey === picked.objkey);
  const events = Array.isArray(person?.events) ? (person!.events as TdataEvent[]) : [];
  //页签拼装与测试抽屉共用 utils/perfTestEntry：环评/共评/引用三类叶组+事件记录页自动各出一页
  const list = await buildBatchEntryTabs(root, s.id, picked.objkey,
    { groups: props.groups, units: props.units, gitems: props.gitems, refLinesMap: props.refLinesMap },
    events);
  if (list.length === 0) {
    notice.byError('根组子树内还没有环评组/共评组/引用组，先搭建分组');
    return;
  }
  entryWinRef.value?.openBatchWin(root.name, picked.objkey, list);
};

/**人档案/录入窗保存后：清旧结果，等下次运算*/
const onTestDataChanged = (): void => {
  result.value = null;
  selectedKey.value = '';
};
</script>
<style scoped>
.gtc-section { margin-top: 12px; }
.gtc-tag { margin-left: 6px; }
.gtc-coef-tag {
  margin-left: 6px;
  padding: 1px 7px;
  font-size: 12px;
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border-radius: 10px;
  cursor: help;
}
.gtc-title-hint {
  margin-left: 10px;
  font-size: 12px;
  font-weight: normal;
  color: var(--el-text-color-secondary);
}
.fds-title-info {
  margin-left: 6px;
  font-size: 15px;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.fds-title-info:hover { color: var(--el-color-primary); }
.gtc-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}
.gtc-set { font-size: 12px; color: var(--el-text-color-regular); }
.gtc-set--empty { color: var(--el-text-color-placeholder); }
.gtc-stats { margin-left: auto; font-size: 12px; color: var(--el-text-color-secondary); }
.gtc-stats-hint { color: var(--el-text-color-placeholder); }
.gtc-warn { margin-bottom: 6px; }
/*F6b 分段台账条*/
.gtc-segs { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 8px; }
.gtc-seg {
  flex: 1 1 320px;
  min-width: 280px;
  max-width: 860px;
  padding: 8px 10px;
  background: var(--el-fill-color-blank);
  border: 1px solid var(--el-border-color-light);
  border-radius: 6px;
}
.gtc-seg-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}
.gtc-seg-name {
  overflow: hidden;
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.gtc-seg-stat { flex: none; font-size: 12px; color: var(--el-text-color-secondary); white-space: nowrap; }
/*R43 档位分布：等宽统计格子（徽标/人数/口径三行对齐）*/
.gg-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(128px, 1fr));
  gap: 8px;
  margin-top: 8px;
}
.gg-cell {
  padding: 7px 10px 6px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
}
.gg-cell.is-zero { opacity: 0.72; }
.gg-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
}
.gg-count {
  margin: 5px 0 2px;
  font-size: 20px;
  line-height: 1.1;
  color: var(--el-text-color-primary);
}
.gg-count b { font-weight: 600; }
.gg-count i {
  margin-left: 3px;
  font-size: 12px;
  font-style: normal;
  color: var(--el-text-color-secondary);
}
.is-zero .gg-count { color: var(--el-text-color-placeholder); }
.gg-meta {
  font-size: 11px;
  line-height: 1.4;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.gg-meta b { font-weight: 600; color: var(--el-text-color-regular); }
.gg-base { color: var(--el-text-color-placeholder); }
.gg-meta--warn { color: var(--el-color-warning); }
.gg-meta--primary { color: var(--el-color-primary); }
.gg-meta--info { color: var(--el-text-color-secondary); }
.gg-meta--blank { visibility: hidden; }
.gg-nested {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  margin-top: 6px;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
}
.gtc-expand { max-width: 760px; padding: 6px 14px 10px; }
.gtc-expand-path { font-size: 12px; color: var(--el-color-warning); }
.gtc-expand-empty { font-size: 12px; color: var(--el-text-color-placeholder); }
.gtc-table { width: 100%; }
.gtc-grade { border: none; }
.gtc-rank-of { font-style: normal; font-size: 11px; color: var(--el-text-color-placeholder); margin-left: 1px; }
.gtc-none { color: var(--el-text-color-placeholder); }
.gtc-state { font-size: 12px; }
.gtc-state--ok { color: var(--el-color-success); }
.gtc-state--warn { color: var(--el-color-warning); }
.gtc-state--gray { color: var(--el-text-color-secondary); }
.gtc-empty {
  padding: 16px;
  text-align: center;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  background: #fafafa;
  border-radius: 6px;
}
:deep(.gtc-row--notentered) { background: var(--el-color-info-light-9); }
</style>
<style>
/*白卡默认 padding-bottom:2px（靠卡间距）；等次卡是弹窗末卡，表格贴底，补足下内边距 20px。
  teleport 无关但作用组件根类，按 F5 纪律放非 scoped 块+唯一类限定*/
.gtc-section.farm-dialog-section {
  padding-bottom: 20px;
}
</style>
