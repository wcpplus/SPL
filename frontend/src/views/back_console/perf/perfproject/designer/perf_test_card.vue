<template>
  <!--测试抽屉内容（P3-F6a R14~R22）：抽屉顶端有标题（宿主 design_win），本组件平铺不套卡片壳。
      工具条（建人/运算/参数值/覆盖）+偏差黄条+**被评人卡片**（一人一卡：编辑人员/添加测试数据/
      删除人员/得分明细全在卡上）。被评人项目共享；选中哪个组就测哪个组。-->
  <div class="tdc">
    <!--工具条-->
    <div class="tdc-toolbar">
      <el-button type="success" plain size="small" @click="openPersonForm()">＋ 添加被评人</el-button>
      <!--根组定档项目：一次运算=算分①~⑧+定档⑨同时出（trygrade）；其余组走 trycalc-->
      <el-button type="success" size="small" :loading="computing" @click="runCalc(false)">
        ▶ 运算{{ isGradeHost ? '（含定档）' : '' }}
      </el-button>
      <el-button v-if="paramDefs.length > 0" link size="small" @click="openParamsWin()">引用参数值</el-button>
      <span v-if="gradeStats" class="tdc-cov tdc-cov-grade">{{ gradeStats }}</span>
      <span v-if="group.grouptype === '1'" class="tdc-cov">叶子覆盖
        <b :class="{ 'tdc-cov-lack': leafWithData < leafTotal }">{{ leafWithData }}</b>/{{ leafTotal }}
        <el-tooltip placement="top" effect="light"
          content="子树内评价组/引用组中已有数据的组数；缺数据的组运算前整体拦截（可强制运算预演缺值）">
          <i class="tdc-q">?</i>
        </el-tooltip>
      </span>
    </div>

    <!--偏差告警黄条（结构漂移治理：管理员改方案后旧测试数据失效由此显式暴露）-->
    <el-alert v-if="driftWarnings.length > 0" type="warning" :closable="false" class="tdc-drift">
      <template #title>
        测试数据与当前方案存在 {{ driftWarnings.length }} 处偏差
        <el-button link type="warning" size="small" @click="driftOpen = !driftOpen">
          {{ driftOpen ? '收起明细' : '看明细' }}
        </el-button>
      </template>
      <div v-if="driftOpen" class="tdc-drift-list">
        <div v-for="(w, i) in driftWarnings" :key="i">· {{ w.message }}</div>
      </div>
    </el-alert>

    <!--被评人卡片（一人一卡：编辑/加数据/删除/得分）-->
    <div v-if="persons.length > 0" class="tdc-persons">
      <div v-for="p in persons" :key="p.objkey" class="tdc-card"
        :class="{ 'is-empty': group.grouptype !== '1' && !personHasData(p.objkey) }">
        <div class="tdc-card-head">
          <div class="tdc-id">
            <span class="tdc-name">{{ p.objkey }}</span>
            <!--数据有无醒目徽标：有=实心绿（张数/引用）；无=灰描边；聚合组不显示-->
            <span v-if="group.grouptype === '2'" class="tdc-badge"
              :class="ticketsOf(p.objkey).length > 0 ? 'is-on' : 'is-off'">
              {{ ticketsOf(p.objkey).length > 0 ? `已录 ${ticketsOf(p.objkey).length} 样本` : '未录数据' }}
            </span>
            <span v-else-if="group.grouptype === '3'" class="tdc-badge"
              :class="refPersons.includes(p.objkey) ? 'is-on' : 'is-off'">
              {{ refPersons.includes(p.objkey) ? '已录引用分' : '未录数据' }}
            </span>
            <span v-else-if="group.grouptype === '4'" class="tdc-badge"
              :class="sharedTicketOf(p.objkey) ? 'is-on' : 'is-off'">
              {{ sharedTicketOf(p.objkey) ? '已录共评票' : '未录数据' }}
            </span>
          </div>
          <span class="tdc-ops">
            <el-button type="success" plain size="small"
              @click="addDataFor(p.objkey)">数据录入</el-button>
            <el-button type="primary" plain size="small" @click="openPersonForm(p)">编辑</el-button>
            <el-button type="danger" plain size="small" @click="deletePerson(p.objkey)">删除</el-button>
          </span>
        </div>
        <div v-if="attrsOf(p)" class="tdc-attrs-line">{{ attrsOf(p) }}</div>

        <!--本组数据（评价组=样本签点选修改；引用组=引用分摘要；聚合组=去分组卡提示）。添加走右上角按钮-->
        <div v-if="group.grouptype === '2' && ticketsOf(p.objkey).length > 0" class="tdc-data">
          <span class="tdc-data-label">测试样本</span>
          <span v-for="(t, i) in ticketsOf(p.objkey)" :key="i" class="tdc-ticket"
            title="点击修改这个样本" @click="editTicket(p.objkey, t)">
            {{ unitName(t.unitId) }}{{ t.raterKey === 'NONE' ? '·系统采集'
              : t.raterKey ? '·' + t.raterKey : '·匿名' }}</span>
        </div>
        <div v-else-if="group.grouptype === '4' && sharedTicketOf(p.objkey)" class="tdc-data">
          <span class="tdc-data-label">共评票</span>
          <span class="tdc-ticket" title="点击修改这张共评合成票" @click="editSharedTicket(p.objkey)">
            合成票 · {{ sharedFilledCount(p.objkey) }} 个已填值
          </span>
        </div>
        <div v-else-if="group.grouptype === '3' && refPersons.includes(p.objkey)" class="tdc-data">
          <span class="tdc-data-label">引用分</span>
          <span class="tdc-data-none">{{ refSummaryOf(p.objkey) }}</span>
        </div>
        <div v-if="group.grouptype === '1'" class="tdc-data tdc-data-agg">
          聚合组无直接数据——「数据录入」按页录子树各评价组/引用组（R38 一站式 tab）
        </div>
        <div v-else-if="!personHasData(p.objkey)" class="tdc-data tdc-data-empty">
          暂无测试数据，点右上角「数据录入」
        </div>

        <!--得分（上次运算；未运算提示）-->
        <div v-if="resultOf(p.objkey)" class="tdc-score">
          <span class="tdc-score-num" :class="{ 'is-pending': targetScoreOf(p.objkey) == null }">
            {{ targetScoreOf(p.objkey) != null ? targetScoreOf(p.objkey) : '未出分' }}</span>
          <!--R46：根组自动乘系数显影（子组/单元分数不含系数，仅总分乘一次）-->
          <el-tooltip v-if="isGradeHost && resultOf(p.objkey)?.coefApplied != null
              && resultOf(p.objkey)!.coefApplied !== 1" placement="top" effect="light">
            <template #content>
              <div>总分已自动乘系数 ×{{ resultOf(p.objkey)!.coefApplied }}（仅作用总分一次，子组分数不含系数）；</div>
              <div>自定义公式模式不自动乘，需在公式中显式引用 {sheet.coef}。</div>
            </template>
            <span class="tdc-coef-tag">×系数 {{ resultOf(p.objkey)!.coefApplied }}</span>
          </el-tooltip>
          <span v-if="pendingTextOf(p.objkey)" class="tdc-score-pending">{{ pendingTextOf(p.objkey) }}</span>
          <!--F4 定档结果（融入根组算分卡：档位靠右，与总分同行；不入档灰签悬停看路径）-->
          <span v-if="isGradeHost && gradeOf(p.objkey)" class="tdc-grade-block">
            <el-tag v-if="gradeOf(p.objkey)!.finalGrade" :color="gradeColor(gradeOf(p.objkey)!.finalGrade!)"
              effect="dark" disable-transitions size="small" class="tdc-grade-tag">
              {{ gradeLabel(gradeOf(p.objkey)!.finalGrade!) }}
            </el-tag>
            <el-tooltip v-else-if="gradeOf(p.objkey)!.notEntered"
              :content="(gradeOf(p.objkey)!.notEnteredPath || []).join(' → ')" placement="top">
              <el-tag type="info" effect="plain" size="small">不入档</el-tag>
            </el-tooltip>
            <span v-if="gradeOf(p.objkey)!.rankNo != null" class="tdc-grade-rank"
              :title="segmentNameOf(gradeOf(p.objkey)!.segmentKey)">
              名次 {{ gradeOf(p.objkey)!.rankNo }}/{{ gradeOf(p.objkey)!.rosterSize }}
            </span>
            <el-tag v-if="gradeOf(p.objkey)!.gradeByScoreOnly
              && gradeOf(p.objkey)!.gradeByScoreOnly !== gradeOf(p.objkey)!.finalGrade"
              size="small" type="warning" effect="plain" class="tdc-grade-event"
              title="假设处分/获奖等事件从未发生，按分数会得到的等次">
              无事件档 {{ gradeLabel(gradeOf(p.objkey)!.gradeByScoreOnly!) }}
            </el-tag>
          </span>
          <!--权重缺失等配置诊断：折叠态直接可见，不用展开明细-->
          <span v-for="(w, wi) in configWarningsOf(p.objkey)" :key="'w' + wi"
            class="tdc-score-hint">{{ w.message }}</span>
          <el-collapse class="tdc-drill">
            <el-collapse-item :name="p.objkey">
              <template #title>
                <span class="tdc-drill-toggle">得分明细</span>
              </template>
              <div class="tdc-drill-body">
                <!--得分树+定稿账本+留痕弹窗：公共组件（校准预览/结果依据/R2 本人依据同源）-->
                <Perf_score_drill_tree :output="resultOf(p.objkey)!" :structure="treeStructure" />
                <!--否决/加减分账本已随得分树并入公共组件；本卡独有的上游规则指引、
                    配置告警与异常样本丢弃另列-->
                <div v-if="(resultOf(p.objkey)!.warnings || []).length > 0
                  || (resultOf(p.objkey)!.droppedTickets || []).length > 0
                  || upstreamGroups(p.objkey).length > 0" class="tdc-sec tdc-sec-warn">
                  <!--作用到上级组（如总分）的规则：本卡分数不受影响，指引到祖先组卡-->
                  <div v-for="(u, ui) in upstreamGroups(p.objkey)" :key="'up' + ui"
                    class="tdc-warn-line tdc-upstream">
                    ⇧ 有规则作用于上级组「{{ grpNameOf(u.grpkey) }}」，本组分数不变；
                    选中「{{ grpNameOf(u.grpkey) }}」运算可查看定稿结果
                  </div>
                  <div v-for="(w, wi) in resultOf(p.objkey)!.warnings" :key="'w' + wi" class="tdc-warn-line">{{ w.message }}</div>
                  <div v-for="(d, di) in resultOf(p.objkey)!.droppedTickets" :key="'d' + di" class="tdc-warn-line">
                    {{ unitName(d.unitId) }}：{{ (d.reason || '').replace('残票', '异常样本') }}（已丢弃）</div>
                </div>
                <!--F6b 定档时间线（仅根组定档宿主；逐人步骤=为什么是这个档）-->
                <div v-if="isGradeHost && gradeOf(p.objkey)?.timeline?.length" class="tdc-sec">
                  <div class="tdc-sec-title">定档过程</div>
                  <Perf_grade_timeline :steps="gradeOf(p.objkey)!.timeline" :grades="gradeDefs" />
                </div>
              </div>
            </el-collapse-item>
          </el-collapse>
        </div>
        <div v-else class="tdc-score tdc-score-empty">未运算</div>
      </div>
    </div>
    <div v-else class="tdc-empty">
      还没有被评人。点「＋ 添加被评人」创建（任意标签名，全项目共享），然后在其卡片上添加测试数据
    </div>

    <!--录入窗（R38 统一壳：评价组=样本卡体/引用组=引用分体；聚合组=子树一组一页 tab 一站式）；人=完整表单-->
    <Perf_test_entry_win ref="entryWinRef" @saved="onDataSaved" />
    <PerftdataPersonFormWin ref="personFormRef" @saved="onDataSaved" />
    <PerftdataParamsWin ref="paramsWinRef" @saved="onParamsSaved" />
  </div>
</template>
<script setup lang="ts">
//--------------------------------------------------------------------------------------------------
//测试抽屉内容（P3-F6a 详设 §2.3/R14~R22）：工具条+偏差黄条+被评人卡片（编辑/加数据/删除/得分）。
//存储=隐含单套"默认"（ensureSet 兜底自动建；UI 无套概念，R21）。
import { ref, computed, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { GroupNode, UnitNode, GitemNode, TryGradeResult,
  GradeSegmentView, GradeTimelineStep, CalcTrace } from '../utils/perfproject';
import { buildBatchEntryTabs, buildRefViews } from '../utils/perfTestEntry';
import type { SchemeData } from '../utils/perfTestEntry';
import type { TdataEvent } from '../utils/perfTdata';
import Perf_test_entry_win from './perf_test_entry_win.vue';
import Perf_grade_timeline from './perf_grade_timeline.vue';
import PerftdataPersonFormWin from './perftdata_person_form_win.vue';
import PerftdataParamsWin from './perftdata_params_win.vue';
import Perf_score_drill_tree from '../../components/perf_score_drill_tree.vue';
import { pendingText, structureFromDesign } from '../../components/perfScoreTree';

type TdataSet = { id: string; setname: string };
type PersonRow = {
  objkey: string; orgid?: string; postid?: string; coef?: number | null;
  exempttype?: string; resigned?: boolean;
  /**人档案事件（录入窗事件记录页回显源；/persons 接口原样返回）*/
  events?: TdataEvent[];
};
type Ticket = { objkey: string; unitId: string; raterKey?: string; items?: unknown[] };
type WarningRow = { code: string; message: string };
type PersonResult = {
  objkey: string; computable: boolean; pendingReason: string | null;
  totalScore: number | null;
  /**R46：根组非公式聚合自动乘入总分的系数（null=未自动乘：公式模式或系数=1）*/
  coefApplied?: number | null;
  /*F4 定档段（仅根组 trygrade 响应带）*/
  exempttype?: string | null; resigned?: boolean;
  segmentKey?: string | null; rankNo?: number | null; rosterSize?: number | null;
  finalGrade?: string | null; gradeByScoreOnly?: string | null;
  notEntered?: boolean; notEnteredPath?: string[] | null;
  /**F6b 定档时间线（逐人）*/
  timeline?: GradeTimelineStep[] | null;
  groupTotals: Record<string, { raw: number | null; score: number | null; maxscore: number | null;
    plusDelta?: number | null; minusDelta?: number | null; settoMarked?: boolean; vetoMark?: boolean }>;
  /**R47：逐节点算分留痕（实例化公式/处理步骤/钳制取整），点分数弹窗消费*/
  traces?: CalcTrace[];
  unitScores: Record<string, { score: number | null; voterCount: number; pendingReason: string | null }>;
  ticketScores: Array<{ unitId: string; score: number; seq?: number; raterKey?: string }>;
  itemScores: Array<{ gitemId: string; indkey: string; dynId?: string; unitId: string;
    groupId?: string; score: number | null; seq?: number }>;
  /**⑦VETO 命中显影（F3/R43）：triggerDesc=人话触发描述；reviewOnly=纯打标转人工；
     op/actionValue=实际执行动作（setto 目标分；add 带符号增量；组 pending 或 review 为 null）*/
  vetoFlags: Array<{ gitemId: string; scopeGrpkey: string | null; triggerDesc: string;
    reviewOnly: boolean; vetoMark: boolean; op?: 'setto' | 'add' | null;
    actionValue?: number | null; actionValueRaw?: number | null }>;
  /**R43 作用到祖先组（如根组总分）的命中规则：本卡分数不变，提示去上级组卡查看定稿*/
  upstreamVetoFlags?: Array<{ scopeGrpkey: string }>;
  warnings: WarningRow[];
  droppedTickets: Array<{ unitId: string; reason: string }>;
};

const props = defineProps<{
  projectId: string;
  group: GroupNode;
  groups: GroupNode[];
  units: UnitNode[];
  gitems: GitemNode[];
  /**引用行按组解析（R38：聚合组 tab 模式要全子树引用组各行；宿主 design_win 解析项目名）*/
  refLinesMap: Record<string, { prokey: string; name: string; instaggr: string }[]>;
  paramDefs: { key: string; name: string; instaggr: string; missingpolicy: string }[];
  /**项目定档标志（'1'=不定档，不显示运算定档；宿主 project.nograde）*/
  nograde?: string;
}>();

/*--------------------------------- F4 定档（融入根组算分卡：一次运算①~⑨全出）---------------------------------*/

/**定档宿主=根组（总分 g001）且项目定档：定档是全树叶子→根总分后的第⑨步，只属于项目级*/
const isGradeHost = computed(() => props.group.grouptype === '1'
  && (props.group.parentid === 'NONE' || !props.group.parentid)
  && props.nograde !== '1');
/**本次响应档字典（档徽标颜色/名；trygrade 响应带）*/
const gradeDefs = ref<TryGradeResult['grades']>([]);
/**F6b 段视图（trygrade 响应带；名次悬停显示分段中文名）*/
const gradeSegments = ref<GradeSegmentView[]>([]);
const segmentNameOf = (key?: string | null): string => {
  if (!key) { return ''; }
  const seg = gradeSegments.value.find((s) => s.key === key);
  return `分段：${seg?.name ?? (key === 'ALL' ? '全体' : key)}`;
};
const gradeOf = (objkey: string): PersonResult | undefined =>
  resultPersons.value.find((p) => p.objkey === objkey);
const gradeColor = (key: string): string =>
  gradeDefs.value.find((g) => g.key === key)?.color || '#909399';
const gradeLabel = (key: string): string => {
  const g = gradeDefs.value.find((x) => x.key === key);
  return g ? `${g.key} ${g.name}` : key;
};
/**工具行统计：入档/不入档（未参评人数在各人卡显影）*/
const gradeStats = computed<string | null>(() => {
  if (!isGradeHost.value || resultPersons.value.length === 0
    || resultPersons.value.every((p) => p.finalGrade === undefined)) {
    return null;
  }
  const ps = resultPersons.value;
  const entered = ps.filter((p) => !!p.finalGrade).length;
  const notEntered = ps.filter((p) => p.notEntered).length;
  return notEntered > 0 ? `定档：入档 ${entered} · 不入档 ${notEntered}` : `定档：入档 ${entered} 人`;
});

/**隐含单套（R21：首个数据动作 ensureSet 自动建"默认"并启用）*/
const theSet = ref<TdataSet | null>(null);
const persons = ref<PersonRow[]>([]);
const groupData = ref<Record<string, unknown>>({});
const driftWarnings = ref<WarningRow[]>([]);
const driftOpen = ref(false);
const computing = ref(false);
const resultPersons = ref<PersonResult[]>([]);
const entryWinRef = ref<InstanceType<typeof Perf_test_entry_win>>();
const personFormRef = ref<InstanceType<typeof PerftdataPersonFormWin>>();
const paramsWinRef = ref<InstanceType<typeof PerftdataParamsWin>>();

const unitName = (id: string) => props.units.find((u) => u.id === id)?.name || id;
const grpNameOf = (grpkey: string) => props.groups.find((g) => g.grpkey === grpkey)?.name || grpkey;
const resultOf = (objkey: string): PersonResult | undefined =>
  resultPersons.value.find((p) => p.objkey === objkey);
const targetScoreOf = (objkey: string): number | null => {
  const r = resultOf(objkey);
  if (!r) { return null; }
  return r.groupTotals[props.group.grpkey]?.score ?? r.totalScore;
};
const pendingTextOf = (objkey: string): string => {
  const r = resultOf(objkey);
  if (!r || !r.pendingReason) { return ''; }
  const name = pendingText(r.pendingReason);
  //TOTAL_NULL 本身说的就是总分，不再追加后缀（R24 诚实归因）
  return r.pendingReason === 'TOTAL_NULL' ? name : `${name}（影响总分）`;
};
/**配置类诊断（权重未配等）：折叠态置顶提示*/
const configWarningsOf = (objkey: string): WarningRow[] =>
  (resultOf(objkey)?.warnings || []).filter((w) => w.code === 'WEIGHT_MISSING');

/*---------------- 上游规则指引（否决/加减分账本已随得分树收敛进公共组件）----------------*/

/**作用到祖先组的规则按作用组去重（指引行；分数在祖先组卡看）*/
const upstreamGroups = (objkey: string): Array<{ grpkey: string }> => {
  const keys = new Set<string>();
  for (const f of resultOf(objkey)?.upstreamVetoFlags || []) {
    if (f.scopeGrpkey) { keys.add(f.scopeGrpkey); }
  }
  return [...keys].map((grpkey) => ({ grpkey }));
};

/**得分树归一化结构（props 方案快照 → 公共组件入参，组件内不感知设计器页面类型）*/
const treeStructure = computed(() => structureFromDesign(props.groups, props.units, props.gitems));

/**人卡属性摘要（仅显示已填项；机构/岗位显名）*/
const dicts = ref<{ orgs: Map<string, string>; posts: Map<string, string> }>({
  orgs: new Map(), posts: new Map(),
});
const attrsOf = (p: PersonRow): string => {
  const parts: string[] = [];
  if (p.orgid) { parts.push(dicts.value.orgs.get(p.orgid) || '机构'); }
  if (p.postid) { parts.push(dicts.value.posts.get(p.postid) || '岗位'); }
  if (p.coef != null && p.coef !== 1) { parts.push(`系数 ${p.coef}`); }
  if (p.exempttype) { parts.push('免考核'); }
  if (p.resigned) { parts.push('离职'); }
  return parts.join(' · ');
};

/**子树叶子覆盖（聚合组）*/
const subtreeIds = computed<Set<string>>(() => {
  const ids = new Set<string>();
  const self = props.groups.find((g) => g.id === props.group.id);
  if (!self) { return ids; }
  const prefix = self.treecode || self.id;
  ids.add(self.id);
  for (const g of props.groups) {
    const tc = g.treecode || g.id;
    if (tc !== prefix && tc.startsWith(prefix)) { ids.add(g.id); }
  }
  return ids;
});
const dataGroupIds = ref<Set<string>>(new Set());
const leafGroupsOf = () => props.groups.filter((g) => subtreeIds.value.has(g.id)
  && (g.grouptype === '2' || g.grouptype === '3' || g.grouptype === '4'));
const leafTotal = computed(() => leafGroupsOf().length);
const leafWithData = computed(() => leafGroupsOf().filter((g) => dataGroupIds.value.has(g.id)).length);

/**本组数据视图*/
const groupTickets = computed<Ticket[]>(() => (groupData.value.tickets as Ticket[]) || []);
/**F7-S2 共评组合成票（每人每组一张，服务端钉死 unitId=NONE/raterKey=SHARED）*/
const sharedTickets = computed<Ticket[]>(() => (groupData.value.sharedTickets as Ticket[]) || []);
const refScoresMap = computed<Record<string, Record<string, number[]>>>(
  () => (groupData.value.refScores as Record<string, Record<string, number[]>>) || {});
const refPersons = computed<string[]>(() => Object.keys(refScoresMap.value));
const ticketsOf = (objkey: string): Ticket[] => groupTickets.value.filter((t) => t.objkey === objkey);
/**本人现有事件（人档案 events；喂录入窗「事件记录」页，无则空数组）*/
const eventsOf = (objkey: string): TdataEvent[] => {
  const p = persons.value.find((x) => x.objkey === objkey);
  return Array.isArray(p?.events) ? (p!.events as TdataEvent[]) : [];
};
const sharedTicketOf = (objkey: string): Ticket | undefined =>
  sharedTickets.value.find((t) => t.objkey === objkey);
/**共评票内非空值计数（摘要徽标用）*/
const sharedFilledCount = (objkey: string): number => {
  const t = sharedTicketOf(objkey);
  if (!t?.items) { return 0; }
  let n = 0;
  for (const it of t.items as Array<{ rows?: Array<{ values?: Record<string, unknown> }> }>) {
    for (const r of it.rows || []) {
      n += Object.values(r.values || {}).filter((v) => v !== null && v !== '' && v !== undefined).length;
    }
  }
  return n;
};
/**该人在本组是否已有数据（评价组=有样本；引用组=有引用分；共评组=有合成票；聚合组恒 true 不显示徽标）*/
const personHasData = (objkey: string): boolean => {
  if (props.group.grouptype === '3') { return refPersons.value.includes(objkey); }
  if (props.group.grouptype === '4') { return !!sharedTicketOf(objkey); }
  return ticketsOf(objkey).length > 0;
};
const refSummaryOf = (objkey: string): string => {
  const lines = refScoresMap.value[objkey];
  if (!lines) { return '还没有引用分'; }
  return (props.refLinesMap[props.group.id] || []).map((l) => {
    const arr = lines[l.prokey];
    const label = l.name || l.prokey;
    return arr && arr.length > 0 ? `${label} ${arr.join('/')}` : `${label}（实例缺失）`;
  }).join('；') || '（无引用行）';
};

/*--------------------------------- 装载 ---------------------------------*/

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
    theSet.value = s || null;
    return theSet.value;
  } catch (msg) {
    notice.byError((msg as Error).message);
    return null;
  }
};

/**装载触发单一入口（loadSeq 防重入竞态）；机构/岗位字典随人拉一次*/
const loadSeq = ref(0);
const dictSeq = ref(0);
const runLoad = async () => {
  const seq = ++loadSeq.value;
  //R43 护栏：切项目瞬间选中组可能仍是上一项目的（设计器清选中前），组项目不一致不发请求
  if (props.group.projectid && props.group.projectid !== props.projectId) { return; }
  const s = await ensureSet();
  if (!s || seq !== loadSeq.value) { return; }
  if (props.group.projectid && props.group.projectid !== props.projectId) { return; }
  resultPersons.value = [];
  driftWarnings.value = [];
  try {
    const [personsResp, summaryResp] = await Promise.all([
      farm2Request.submit(`api/perftdata/${s.id}/persons`, RequestTypeEnum.get, undefined) as
        { data?: { persons?: PersonRow[] } },
      farm2Request.submit(`api/perftdata/${s.id}/summary`, RequestTypeEnum.get, undefined) as
        { data?: { personCount: number; groupIds: string[] } },
    ]);
    if (seq !== loadSeq.value) { return; }
    persons.value = personsResp.data?.persons || [];
    dataGroupIds.value = new Set(summaryResp.data?.groupIds || []);
    if (props.group.grouptype !== '1') {
      const gd = await farm2Request.submit(`api/perftdata/${s.id}/groupdata/${props.group.id}`,
        RequestTypeEnum.get, undefined) as { data?: Record<string, unknown> };
      if (seq !== loadSeq.value) { return; }
      groupData.value = gd.data || {};
    } else {
      groupData.value = {};
    }
    if (dictSeq.value === 0) { loadDicts(); }
  } catch (msg) {
    //切组/切项目后旧请求晚失败不弹窗（seq 已被新加载顶掉）
    if (seq === loadSeq.value) { notice.byError((msg as Error).message); }
  }
};
const loadDicts = async () => {
  dictSeq.value++;
  try {
    const orgs = await farm2Request.search('api/localorg/query',
      { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }] });
    dicts.value.orgs = new Map(((orgs.data || []) as Array<{ ID: string; NAME: string }>)
      .map((o) => [o.ID, o.NAME] as [string, string]));
  } catch { dicts.value.orgs = new Map(); }
  try {
    const posts = await farm2Request.search('api/hrposition/query',
      { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }] });
    dicts.value.posts = new Map(((posts.data || []) as Array<{ ID: string; NAME: string }>)
      .map((p) => [p.ID, p.NAME] as [string, string]));
  } catch { dicts.value.posts = new Map(); }
};
//R43 修切项目串扰：必须在 runLoad 之前清旧项目测试套（原两 watch 按注册序执行，
//加载先跑时 theSet 还是旧项目的套→拿旧套 ID 请求新组 groupdata，后端报"分组不属于该项目"）
watch(() => [props.projectId, props.group.id] as const, (cur, old) => {
  if (!old || cur[0] !== old[0]) {
    theSet.value = null;
    dictSeq.value = 0;
  }
  gradeDefs.value = [];
  gradeSegments.value = [];
  runLoad();
}, { immediate: true });

/*--------------------------------- 被评人 ---------------------------------*/

/**添加/修改被评人（完整表单；R22）*/
const openPersonForm = (person?: PersonRow) => {
  if (!theSet.value) { notice.byError('测试数据未就绪，请稍候再试'); return; }
  personFormRef.value?.openWin(
    theSet.value.id,
    person as Record<string, unknown> | undefined);
};

/**删除被评人（级联清其全部样本与引用分）*/
const deletePerson = async (objkey: string) => {
  if (!theSet.value) { return; }
  try {
    await ElMessageBox.confirm(
      `删除被评人「${objkey}」将连带清除其全部测试样本与引用分（全项目）。确认删除？`,
      '删除被评人', { type: 'warning', confirmButtonText: '删除' });
    const cur = await farm2Request.submit(`api/perftdata/${theSet.value.id}/persons`,
      RequestTypeEnum.get, undefined) as { data?: { persons?: PersonRow[] } };
    const rest = (cur.data?.persons || []).filter((p) => p.objkey !== objkey);
    await farm2Request.submit(`api/perftdata/${theSet.value.id}/persons`,
      RequestTypeEnum.put, undefined, { personsJson: JSON.stringify({ persons: rest }) });
    notice.bySuccess(`已删除「${objkey}」及其测试数据`);
    runLoad();
  } catch (msg) {
    if (msg instanceof Error) { notice.byError(msg.message); }
  }
};

/**人卡「数据录入」（评价组=样本卡；引用组=引用分；聚合组/根组=子树一组一页 tab 一站式（R38））*/
const addDataFor = (objkey: string) => {
  if (!theSet.value) { return; }
  if (props.group.grouptype === '2') {
    openEvalWindow(objkey, 'new');
  } else if (props.group.grouptype === '4') {
    openSharedWindow(objkey);
  } else if (props.group.grouptype === '3') {
    const myRefLines = props.refLinesMap[props.group.id] || [];
    if (myRefLines.length === 0) { notice.byError('本引用组还没有引用项目行，先在上方配置'); return; }
    entryWinRef.value?.openRefWin(props.group.name, myRefLines,
      { tdataId: theSet.value.id, groupId: props.group.id },
      { objkey, lines: refScoresMap.value[objkey] || {} },
      eventsOf(objkey));
  } else {
    openBatchWindow(objkey);
  }
};
/**样本签点击=修改该样本（窗口载入指定样本）*/
const editTicket = (objkey: string, t: Ticket) => {
  if (props.group.grouptype !== '2') { return; }
  openEvalWindow(objkey, `${t.unitId}|${t.raterKey || ''}`);
};
/**F7-S2 共评票签点击=修改本人合成票*/
const editSharedTicket = (objkey: string) => {
  if (props.group.grouptype !== '4') { return; }
  openSharedWindow(objkey);
};
/**共评录入开窗：一被评人一组合成票，体内部整体覆盖本人票*/
const openSharedWindow = (objkey: string) => {
  const s = theSet.value;
  if (!s) { return; }
  const myGitems = props.gitems.filter((g) => g.groupid === props.group.id);
  if (myGitems.length === 0) { notice.byError('本共评组还没有挂接指标，先在上方配置'); return; }
  const myUnits = props.units.filter((u) => u.groupid === props.group.id);
  entryWinRef.value?.openSharedWin(props.group.name, myGitems, myUnits,
    { tdataId: s.id, groupId: props.group.id },
    { person: objkey, sharedTickets: sharedTickets.value as unknown[] },
    eventsOf(objkey));
};
const openEvalWindow = (objkey: string, focus: 'new' | string) => {
  const s = theSet.value;
  if (!s) { return; }
  const myUnits = props.units.filter((u) => u.groupid === props.group.id);
  if (myUnits.length === 0) { notice.byError('本评价组还没有评价人单元，先在上方配置'); return; }
  const myGitems = props.gitems.filter((g) => g.groupid === props.group.id);
  if (myGitems.length === 0) { notice.byError('本评价组还没有挂接指标，先在上方配置'); return; }
  //P4-F0：票内汇总按单元配置，试算以引擎/DB 为准；此处标签取首个单元口径
  entryWinRef.value?.openTestWin(props.group.name, myGitems, myUnits[0]?.itemagg || 'weighted_sum',
    myUnits,
    { tdataId: s.id, groupId: props.group.id },
    {
      person: objkey, tickets: ticketsOf(objkey) as unknown[], focus,
      //7 型 skip 模拟：组级跳过标记随票回传给录入体
      skippedUnitIds: (groupData.value.skippedUnitIds as string[]) || [],
    },
    buildRefViews(props.group, schemeData()),
    eventsOf(objkey));
};

/**方案结构快照（录入页签拼装统一入参；拼装逻辑与等次测试卡共用 utils/perfTestEntry）*/
const schemeData = (): SchemeData => ({
  groups: props.groups, units: props.units, gitems: props.gitems, refLinesMap: props.refLinesMap,
});

/**聚合组/根组一站式录入（R38/F7-S2）：子树环评/共评/引用叶组各一页，页签拼装两卡共用*/
const openBatchWindow = async (objkey: string) => {
  const s = theSet.value;
  if (!s) { return; }
  const list = await buildBatchEntryTabs(props.group, s.id, objkey,
    schemeData(), eventsOf(objkey));
  if (list.length === 0) {
    notice.byError('该组子树内还没有环评组/共评组/引用组，先搭建子组');
    return;
  }
  entryWinRef.value?.openBatchWin(props.group.name, objkey, list);
};

const openParamsWin = () => {
  if (theSet.value) { paramsWinRef.value?.openWin(theSet.value.id, props.paramDefs); }
};

/**保存回调：刷新（清旧结果防陈旧；定档结果同源数据，一并清）*/
const onDataSaved = () => { runLoad(); gradeDefs.value = []; gradeSegments.value = []; };
const onParamsSaved = () => { resultPersons.value = []; gradeDefs.value = []; gradeSegments.value = []; };

/*--------------------------------- 运算（trycalc）---------------------------------*/

const runCalc = async (force: boolean) => {
  const s = theSet.value || await ensureSet();
  if (!s) { return; }
  if (persons.value.length === 0) {
    notice.byError('还没有被评人；先点「＋ 添加被评人」创建');
    return;
  }
  if (!force && leafTotal.value === 0 && props.group.grouptype === '1') {
    notice.byError('该组下还没有环评组/共评组/引用组，先搭建子组');
    return;
  }
  computing.value = true;
  try {
    //根组定档宿主：trygrade 一次返回整树分数明细（同 trycalc 根组）+定档段
    const url = isGradeHost.value
      ? `api/perfproject/${props.projectId}/trygrade`
      : `api/perfproject/${props.projectId}/trycalc`;
    const body = isGradeHost.value
      ? { tdataId: s.id, force }
      : { tdataId: s.id, groupId: props.group.id, force };
    const resp = await farm2Request.submit(url, RequestTypeEnum.post, undefined, body) as {
      data?: { persons?: PersonResult[]; driftWarnings?: WarningRow[]; warnings?: WarningRow[];
        grades?: TryGradeResult['grades']; segments?: TryGradeResult['segments'] };
    };
    const data = resp.data || {};
    resultPersons.value = data.persons || [];
    gradeDefs.value = isGradeHost.value ? (data.grades || []) : [];
    gradeSegments.value = isGradeHost.value ? (data.segments || []) : [];
    driftWarnings.value = data.driftWarnings || [];
    driftOpen.value = driftWarnings.value.length > 0 && driftWarnings.value.length <= 5;
    const noticeMsg = (data.warnings || []).map((w) => w.message).join('；');
    if (noticeMsg) { notice.byError(noticeMsg); }
  } catch (msg) {
    //失败即清旧结果（R24）：请求失败时界面不再残留上一次的分数/提示，避免"出了分却挂着旧pending"的误导
    resultPersons.value = [];
    gradeDefs.value = []; gradeSegments.value = [];
    driftWarnings.value = [];
    driftOpen.value = false;
    const message = (msg as Error).message || '';
    //R17 完整性预检拦截：给「强制运算（预演缺值场景）」逃生门
    if (message.includes('测试数据不完整')) {
      try {
        await ElMessageBox.confirm(message, '测试数据不完整', {
          type: 'warning', confirmButtonText: '强制运算（预演缺值场景）', cancelButtonText: '去补数',
          distinguishCancelAndClose: true,
        });
        await runCalc(true);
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
</script>
<style scoped>
/*抽屉内平铺（无卡片外壳，R22）；被评人=白卡*/
.tdc { display: flex; flex-direction: column; gap: 8px; }
.tdc-toolbar { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.tdc-cov { font-size: 12px; color: var(--el-text-color-secondary); margin-left: auto; }
.tdc-cov-lack { color: var(--el-color-warning); }
.tdc-q {
  font-style: normal;
  font-size: 11px;
  color: var(--el-text-color-secondary);
  border: 1px solid var(--el-border-color);
  border-radius: 999px;
  padding: 0 4px;
  cursor: help;
  margin-left: 2px;
}
.tdc-drift { margin: 0; }
.tdc-drift-list { font-size: 12px; line-height: 1.8; }
.tdc-persons { display: flex; flex-direction: column; gap: 10px; }
.tdc-card {
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-left: 3px solid var(--el-color-success);
  border-radius: 10px;
  padding: 10px 12px 8px;
}
/*未录数据：左侧条转灰、整卡弱化*/
.tdc-card.is-empty { border-left-color: var(--el-border-color); background: #fafafa; }
.tdc-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.tdc-id { display: flex; align-items: center; gap: 8px; min-width: 0; }
.tdc-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--el-color-success-dark-2);
}
.tdc-card.is-empty .tdc-name { color: var(--el-text-color-primary); }
/*数据有无醒目徽标*/
.tdc-badge {
  flex: none;
  font-size: 11px;
  font-weight: 600;
  border-radius: 999px;
  padding: 1px 9px;
  line-height: 18px;
}
.tdc-badge.is-on {
  color: #fff;
  background: var(--el-color-success);
}
.tdc-badge.is-off {
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color);
  border: 1px dashed var(--el-border-color);
}
.tdc-attrs-line {
  margin-top: 3px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tdc-ops { flex: none; display: inline-flex; gap: 6px; }
.tdc-data {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--el-border-color-lighter);
}
.tdc-data-label { flex: none; font-size: 12px; color: var(--el-text-color-secondary); }
.tdc-data-none { font-size: 12px; color: var(--el-text-color-placeholder); }
.tdc-data-agg { font-size: 12px; color: var(--el-text-color-placeholder); }
.tdc-data-empty { font-size: 12px; color: var(--el-text-color-placeholder); border-top-color: transparent; }
.tdc-ticket {
  font-size: 12px;
  color: var(--el-color-success-dark-2);
  background: var(--el-color-success-light-9);
  border: 1px solid var(--el-color-success-light-7);
  border-radius: 999px;
  padding: 1px 10px;
  cursor: pointer;
}
.tdc-ticket:hover { box-shadow: 0 0 0 2px var(--el-color-success-light-6); }
/*得分区（人卡内）*/
.tdc-score {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
  flex-wrap: wrap;
}
.tdc-score-empty { font-size: 12px; color: var(--el-text-color-placeholder); }
.tdc-score-num {
  font-size: 20px;
  font-weight: 700;
  color: var(--el-color-success-dark-2);
}
.tdc-score-num.is-pending { font-size: 13px; color: var(--el-color-warning); }
.tdc-coef-tag {
  margin-left: 6px;
  padding: 1px 8px;
  font-size: 12px;
  font-weight: 500;
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border-radius: 10px;
  cursor: help;
}
.tdc-score-pending { font-size: 12px; color: var(--el-color-warning); }
.tdc-score-hint {
  flex-basis: 100%;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-color-warning);
}
/*F4 定档块（融入分数行：靠右；窄屏随 flex-wrap 下行）*/
.tdc-grade-block {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex: none;
}
.tdc-grade-tag { border: none; font-weight: 600; }
.tdc-grade-rank { font-size: 12px; color: var(--el-text-color-secondary); }
.tdc-grade-event { flex: none; }
.tdc-cov-grade { color: var(--el-color-success-dark-2); }
.tdc-drill { flex-basis: 100%; border-top: none; border-bottom: none; }
.tdc-drill :deep(.el-collapse-item__header) {
  height: 28px;
  line-height: 28px;
  background: transparent;
  border-bottom: none;
  /*R33：分隔线放"得分明细"字上方（=分数区与明细区的分界）；修订=加深（lighter 太淡）*/
  border-top: 1px dashed #bbb;
}
.tdc-drill :deep(.el-collapse-item__wrap) { border-bottom: none; }
.tdc-drill-toggle { font-size: 12px; color: var(--el-text-color-secondary); }
.tdc-drill-body { display: flex; flex-direction: column; gap: 8px; padding-bottom: 6px; }
.tdc-sec-title { font-size: 12px; font-weight: 600; color: var(--el-text-color-secondary); margin-bottom: 2px; }
/*得分树与定稿账本样式已随公共组件 perf_score_drill_tree 收敛（pdt- 前缀）*/
.tdc-sec-warn .tdc-warn-line { font-size: 12px; color: var(--el-color-warning); line-height: 1.8; }
.tdc-upstream { color: var(--el-text-color-secondary); font-size: 12px; }
.tdc-empty {
  margin-top: 30px;
  text-align: center;
  font-size: 13px;
  color: var(--el-text-color-placeholder);
  line-height: 1.8;
}
</style>
