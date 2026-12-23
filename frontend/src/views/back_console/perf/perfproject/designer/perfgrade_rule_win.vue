<template>
  <!--等次规则窗（R34 三窗分立；P3-F5 换代；R41 验收重构 v2=用户模型）：
      档字典（档无分数线）+ 分档树（规则三分：分数归类/排序归类/条件归类——children=分支；
      分支挂 定档 或 嵌套规则，无限递归）+ 两向导 + 等次测试卡（F4：草稿树 gradeOverride 真机试算）。
      本地编辑+保存（全量 PUT 垫底）；TS 自检硬错拦保存+软提醒；后端 normalize v2=保存闸。
      R42：小样本概念移除（人数少上会=条件分支 {roster_size}<=N 挂待定档）。-->
  <Farm_section_dialog v-model="isOpen" title="等次规则" width="960px" :saving="savingFlag"
    :before-close="requestClose" @save="onSave">
    <Farm_dialog_section title="定档方式">
      <el-form label-width="auto" @submit.prevent>
        <el-form-item label="不定档">
          <el-switch v-model="nogradeBool"
            active-text="本项目不定档（无等次与结果规则，分数照算，如 OKR/发展型）" />
        </el-form-item>
        <el-form-item v-if="nograde === '1'">
          <div class="grade-disabled">不定档项目不配置等次，结果规则窗口不可用。</div>
        </el-form-item>
      </el-form>
    </Farm_dialog_section>

    <template v-if="nograde === '0'">
      <Farm_dialog_section>
        <template #title>
          <span class="fds-title-text">等级定义</span>
          <el-tooltip placement="top" effect="light">
            <template #content>
              <div class="score-tip">行序=位次（最高档在最上）；档本身不设分数线。</div>
              <div class="score-tip">分数线/排序名额/条件都配在下方「分档规则」；档清单全项目共用一份。</div>
            </template>
            <el-icon class="fds-title-info"><InfoFilled /></el-icon>
          </el-tooltip>
        </template>
        <el-form label-width="auto" @submit.prevent>
          <el-form-item required :error="gradesError">
            <div class="grade-box">
              <el-table :data="grades" border class="grade-table">
                <el-table-column label="位次" width="64" align="center">
                  <template #default="scope">
                    <el-button link :disabled="scope.$index === 0" title="上移"
                      @click="moveGrade(scope.$index, -1)">↑</el-button>
                    <el-button link :disabled="scope.$index === grades.length - 1" title="下移"
                      @click="moveGrade(scope.$index, 1)">↓</el-button>
                  </template>
                </el-table-column>
                <el-table-column label="等次 key" width="110">
                  <template #default="scope">
                    <el-input v-model="scope.row.key" maxlength="16" placeholder="如 A" />
                  </template>
                </el-table-column>
                <el-table-column label="名称" min-width="110">
                  <template #default="scope">
                    <el-input v-model="scope.row.name" maxlength="256" placeholder="如 优秀" />
                  </template>
                </el-table-column>
                <el-table-column label="颜色" width="74" align="center">
                  <template #default="scope">
                    <el-color-picker v-model="scope.row.color" color-format="hex" clearable />
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="64" align="center">
                  <template #default="scope">
                    <el-button link type="danger" @click="removeGrade(scope.$index)">删</el-button>
                  </template>
                </el-table-column>
              </el-table>
              <div class="grade-add">
                <el-button type="primary" plain icon="Plus" @click="addGrade">添加等次</el-button>
              </div>
            </div>
          </el-form-item>
        </el-form>
      </Farm_dialog_section>

      <Farm_dialog_section class="gtree-section">
        <template #title>
          <span class="fds-title-text">分档规则</span>
          <el-tooltip placement="top" effect="light">
            <template #content>
              <div class="score-tip">树序即优先级；树上只挂三种分支：分数区间/排序名额/条件筛选（同层只能同一种）。</div>
              <div class="score-tip">分支里挂"定档"或再嵌套一组规则，可无限下探；区间留口/条件不满足的人不入档。</div>
            </template>
            <el-icon class="fds-title-info"><InfoFilled /></el-icon>
          </el-tooltip>
        </template>
        <!--设计快照加载失败：变量树/人话翻译均依赖它，显式提示重开，避免红标签误导-->
        <el-alert v-if="designLoadFailed" type="warning" show-icon :closable="false"
          title="项目设计快照加载失败：变量树与公式人话翻译暂不可用，已配公式的回显可能显示为失效引用，请关闭窗口后重新打开"
          class="gtree-load-alert" />
        <!--工具行：添加规则（含向导）贴右-->
        <div class="wiz-bar">
          <el-dropdown size="small" trigger="click" popper-class="gadd-menu"
            @command="(cmd: string) => onRootAddCommand(cmd)">
            <el-button size="small" type="primary">添加规则 ▾</el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="wizard:1">⭐ 向导：按分数线定档</el-dropdown-item>
                <el-dropdown-item command="wizard:2">⭐ 向导：分数线+比例名额</el-dropdown-item>
                <template v-if="!tree.length">
                  <el-dropdown-item divided command="score" class="m-split">手工·分数区间</el-dropdown-item>
                  <el-dropdown-item command="rank" class="m-rank">手工·排序名额</el-dropdown-item>
                  <el-dropdown-item command="condition" class="m-cond">手工·条件筛选</el-dropdown-item>
                </template>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>

        <!--向导一：按分数线定档（P2 语义等价）-->
        <div v-if="wizard === 1" class="wiz">
          <div class="wiz-title">按分数线定档——各档填下限（含），自动生成全域衔接的分数区间树</div>
          <div v-for="(r, i) in wizLines" :key="i" class="wiz-line">
            <span class="wiz-grade">{{ r.key }} {{ r.name }}</span>
            <el-input-number v-model="r.min" size="small" :precision="2" :controls="false"
              :placeholder="i === wizLines.length - 1 ? '最低档可空=0 端' : '必填'"
              class="score-input" />
            <span class="wiz-tip">分及以上</span>
          </div>
          <div class="wiz-ops">
            <el-button size="small" type="primary" @click="applyWizard1">生成树（覆盖现有树）</el-button>
            <el-button size="small" @click="wizard = 0">取消</el-button>
          </div>
        </div>

        <!--向导二：分数线+比例池（10 号式）-->
        <div v-if="wizard === 2" class="wiz">
          <div class="wiz-title">分数线劈池 + 池内比例/末位——如：&lt;60 直定档，≥60 组内比例名额分配</div>
          <div class="wiz-line">
            <span class="wiz-label">达标线</span>
            <el-input-number v-model="wiz2.line" size="small" :precision="2" :controls="false"
              class="score-input" placeholder="如 60" />
            <span class="wiz-label">线下直定档</span>
            <el-select v-model="wiz2.below" size="small" class="wiz-select">
              <el-option v-for="g in grades" :key="g.key" :label="`${g.key} ${g.name}`" :value="g.key" />
            </el-select>
          </div>
          <div class="wiz-line wiz-line--head">
            <span class="wiz-label">组内比例名额（高档在前，按序取人）</span>
            <el-button link type="primary" size="small" @click="wiz2Slots.push({ gradeKey: '', pct: 10 })">＋比例名额</el-button>
          </div>
          <div v-for="(s, i) in wiz2Slots" :key="i" class="wiz-line">
            <el-select v-model="s.gradeKey" size="small" class="wiz-select" placeholder="选等次">
              <el-option v-for="g in grades" :key="g.key" :label="`${g.key} ${g.name}`" :value="g.key" />
            </el-select>
            <el-input-number v-model="s.pct" size="small" :min="0.01" :max="100" :precision="2"
              controls-position="right" class="score-input" />
            <span class="wiz-tip">% 上限</span>
            <el-button link type="danger" size="small" @click="wiz2Slots.splice(i, 1)">删</el-button>
          </div>
          <div class="wiz-line">
            <span class="wiz-label">兜底档（承接组内剩余）</span>
            <el-select v-model="wiz2.rest" size="small" class="wiz-select">
              <el-option v-for="g in grades" :key="g.key" :label="`${g.key} ${g.name}`" :value="g.key" />
            </el-select>
          </div>
          <div class="wiz-ops">
            <el-button size="small" type="primary" @click="applyWizard2">生成树（覆盖现有树）</el-button>
            <el-button size="small" @click="wizard = 0">取消</el-button>
          </div>
        </div>

        <!--树本体（el-tree：层级/缩进/展开收起原生；节点槽=行卡件）-->
        <div v-if="tree.length" class="gtree">
          <el-tree :key="treeReloadKey" :data="treeView" node-key="key" default-expand-all
            :expand-on-click-node="false" :props="{ children: 'children', label: 'key' }">
            <template #default="{ data }">
              <Perf_grade_tree_node :unit="data" :grades="grades" :dict="translateDict"
                :first="data.first" :last="data.last"
                @set-content="onSetContent"
                @clear-content="onClearContent"
                @add-sibling="onAddSibling"
                @open-editor="onOpenEditor"
                @move="(d: number) => onMove(data, d)" @remove="onRemove(data)" />
            </template>
          </el-tree>
        </div>
        <div v-else class="gtree-empty">
          还没有分档规则——点右上角「添加规则」：可走⭐向导一键生成，或手工选第一种分支（分数区间/排序名额/条件筛选）
        </div>

      </Farm_dialog_section>

      <!--分组计算：分布范围决定 R0 如何分段，段内独立排名/名额；按机构时显式选段机构-->
      <Farm_dialog_section class="seg-section">
        <template #title>
          <span class="fds-title-text">分组计算</span>
          <el-tooltip placement="top" effect="light">
            <template #content>
              <div class="score-tip">决定比例名额/排位/末位在哪个"圈子"内统计：分组内独立排名、互不挤占。</div>
              <div class="score-tip">全体=一个池；按机构=勾选的每个机构一个池（含其下级科室，人自动上卷）；
                按岗位=同岗位一个池；机构×岗位=机构池内再按岗位细分。</div>
              <div class="score-tip">人数过少的分组需要"上会"时，用条件归类首分支 {roster_size}&lt;=N 挂待定档表达。</div>
            </template>
            <el-icon class="fds-title-info"><InfoFilled /></el-icon>
          </el-tooltip>
        </template>
        <el-form label-width="auto" class="seg-form" @submit.prevent>
          <el-form-item>
            <template #label>
              <span class="seg-label">分布范围
                <el-tooltip placement="top" effect="light">
                  <template #content>
                    <div class="score-tip">全体：全体人员一个池，组内统一排名/比例。</div>
                    <div class="score-tip">按机构：勾选的每个机构=一个独立池（含其下级科室，互不挤占）。</div>
                    <div class="score-tip">按岗位：按被评人档案的岗位分段，同岗位一个池。</div>
                    <div class="score-tip">机构×岗位：机构池内再按岗位细分，各自独立。</div>
                  </template>
                  <el-icon class="fld-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </span>
            </template>
            <el-select v-model="distScope" class="seg-select">
              <el-option v-for="o in DIST_SCOPE_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
            </el-select>
          </el-form-item>

          <!--名额取整（R43 真机拍板）：仅排序组比例名额生效；四舍五入默认/向上不足1按1/向下严格不超-->
          <el-form-item>
            <template #label>
              <span class="seg-label">名额取整
                <el-tooltip placement="top" effect="light">
                  <template #content>
                    <div class="score-tip">比例名额 = 比例 × 圈子人数，算出小数时怎么取整（只影响排序组的比例名额）。</div>
                    <div class="score-tip">四舍五入：0.5 及以上进 1（默认，如 15 人×10%=2）。</div>
                    <div class="score-tip">向上取整：不足 1 按 1（如 1 人×10% 也给 1 个名额；小团队比例会被放大）。</div>
                    <div class="score-tip">向下取整：小数舍掉，严格不超过比例（"优秀比例掌握在 15% 以内"口径）。</div>
                    <div class="score-tip">同分并列仍按"宁超不斩"保留，不受取整方式影响。</div>
                  </template>
                  <el-icon class="fld-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </span>
            </template>
            <el-select v-model="quotaRounding" class="seg-select">
              <el-option v-for="o in QUOTA_ROUNDING_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
            </el-select>
          </el-form-item>

          <!--按机构/机构×岗位：显式多选段机构（互不为祖先，段成员=机构子树所有人）-->
          <el-form-item v-if="distScope === '2' || distScope === '4'">
            <template #label>
              <span class="seg-label">分段机构
                <el-tooltip placement="top" effect="light">
                  <template #content>
                    <div class="score-tip">勾选的每个机构=一个独立分段（同机构子树所有人进同一段，含下级科室）。</div>
                    <div class="score-tip">机构之间不能有包含关系；「加入其直接下级」=按各区县局分段的快捷方式。</div>
                    <div class="score-tip">人的机构不在任何勾选机构子树内时，运算会报错列名单。</div>
                  </template>
                  <el-icon class="fld-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </span>
            </template>
            <Perf_segment_org_picker v-model="segmentOrgs" />
          </el-form-item>

        </el-form>
      </Farm_dialog_section>

      <!--校验提示：独立于分档树白卡之外（真机反馈：放卡内显乱），白底便签+左色条-->
      <div v-if="treeError || treeWarnings.length" class="gtree-notes">
        <div v-if="treeError" class="gtree-err">⛔ {{ treeError }}</div>
        <div v-for="(w, i) in treeWarnings" :key="i" class="gtree-warn">⚠ {{ w }}</div>
      </div>

      <!--F4 等次测试卡：草稿树直接 gradeOverride，未保存即可边改边测-->
      <Perf_grade_test_card :project-id="projectId" :override-envelope="buildDraftEnvelope"
        :groups="designCtx.groups" :units="designCtx.units" :gitems="designCtx.gitems"
        :ref-lines-map="designCtx.refLinesMap" />

      <!--公式编辑器弹窗（单例）：行卡回显条点击进入，保存写回对应 branch 的 expr/qualExpr-->
      <Perf_formula_editor_dialog ref="editorRef" v-model:open="editorOpen"
        title="公式编辑器" scope="ENTER" :tree="enterVarTree" :dict="translateDict"
        @save="onEditorSave" />
    </template>
  </Farm_section_dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//等次规则窗 v2（R41 验收重构·用户模型）：规则三分+分支递归+定档叶。
//保存=全量 PUT（垫底+本域覆盖），后端 PerfGradeUtils v2=保存闸；TS 自检同口径拦保存，软提醒即时。
//旧信封（v1 split 形态 / P2 分数线）读入自动转 v2。
import { computed, ref, watch } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Perf_grade_tree_node from './perf_grade_tree_node.vue';
import Perf_grade_test_card from './perf_grade_test_card.vue';
import Perf_segment_org_picker, { type SegmentOrg } from './perf_segment_org_picker.vue';
import Perf_formula_editor_dialog from './perf_formula_editor_dialog.vue';
import { DIST_SCOPE_OPTIONS, EMPTY_GRADE_ENVELOPE } from '../utils/perfproject';
import type { GradeTreeUnit as TreeUnit, GradeKind as Kind } from './grade-tree-types';
import type { DraftGradeNode, GradeBranch, GradeEnvelope, GradeItem, GradeTreeNode, GroupNode, UnitNode, GitemNode, ProjectDetail } from '../utils/perfproject';
import { collectParamKeys, validateFormula } from '../utils/perfformula';
import { buildEnterVarTree, type EnterVarNode } from '../utils/perf_enter_vartree';
import type { TranslateDict } from '../utils/perf_formula_translate';
import { loadKeyeventTypes, type KeyeventTypeOption } from '../../perfprocess/utils/perfprocess';

const emit = defineEmits<{ (e: 'saved'): void }>();

const isOpen = ref(false);
const savingFlag = ref(false);
const gradesError = ref('');
const treeError = ref('');

const projectId = ref('');
/**方案结构（等次测试卡数据录入需要：叶组/单元/挂接/引用行），开窗时随 /design 拉取*/
const designCtx = ref<{
  groups: GroupNode[]; units: UnitNode[]; gitems: GitemNode[];
  refLinesMap: Record<string, { prokey: string; name: string; instaggr: string }[]>;
}>({ groups: [], units: [], gitems: [], refLinesMap: {} });

/**当前方案根组 grpkey（ENTER 插入树根组置顶与函数示例用，不能写死 g001）；未加载时回落 g001*/
const rootGrpkey = computed(() =>
  designCtx.value.groups.find((g) => g.parentid === 'NONE')?.grpkey ?? 'g001');

/**ENTER 语境插入树（条件/资格共用，开窗随 /design 快照造一次）*/
const enterVarTree = ref<EnterVarNode[]>([]);
/**事件字典选项留存一份给翻译词典用（loadKeyeventTypes 模块级缓存，只发一次请求）*/
const eventTypeOptions = ref<KeyeventTypeOption[]>([]);
/** design 快照加载失败标记：失败时变量树/人话翻译都会失真，显式提示而非让红标签背锅 */
const designLoadFailed = ref(false);

/**人话翻译词典：组名/事件名/指标值名/外部参数，供行卡回显条与编辑器弹窗共用*/
const translateDict = computed<TranslateDict>(() => {
  const groupNames = new Map(designCtx.value.groups.map((g) => [g.grpkey, g.name]));
  const eventNames = new Map(eventTypeOptions.value.map((t) => [t.code, t.name]));
  const indicators = new Map<string, { name: string; values: Map<string, string> }>();
  for (const gi of designCtx.value.gitems) {
    const entry = indicators.get(gi.indkey) ?? { name: gi.indname, values: new Map<string, string>() };
    for (const v of (gi.values || [])) { entry.values.set(v.valuekey, v.name); }
    indicators.set(gi.indkey, entry);
  }
  const paramKeys = collectParamKeys(designCtx.value.groups.map((g) => g.paramjson));
  return { groupNames, eventNames, indicators, paramKeys };
});

/*---------------- 公式编辑器弹窗（单例，条件/资格两入口共用） ----------------*/
const editorRef = ref();
const editorOpen = ref(false);
/**当前编辑目标（保存时写回 branch 的哪个字段）*/
const editorTarget = ref<{ branch: GradeBranch; field: 'expr' | 'qualExpr' } | null>(null);
const onOpenEditor = (branch: GradeBranch, field: 'expr' | 'qualExpr', title: string) => {
  editorTarget.value = { branch, field };
  editorRef.value?.openWin(branch[field] ?? '', title);
};
const onEditorSave = (text: string) => {
  const t = editorTarget.value;
  if (!t) { return; }
  //空串归一 undefined：与资格开关收起口径一致；条件空值由保存闸"缺少条件表达式"拦
  t.branch[t.field] = text || undefined;
  editorTarget.value = null;
};

/**拉方案设计快照（与设计器同源 /design）：测试卡装配 + ENTER 插入树/翻译词典构造*/
const loadDesignContext = (pid: string): void => {
  designLoadFailed.value = false;
  farm2Request.submit('api/perfproject/' + pid + '/design', RequestTypeEnum.get, undefined)
    .then(async (resp: DataResponse) => {
      const d = resp.data as {
        groups?: GroupNode[]; units?: UnitNode[]; gitems?: GitemNode[];
        refs?: Array<{ groupId: string; prokey: string; name?: string; instaggr: string }>;
      };
      const groups = d.groups || [];
      const gitems = d.gitems || [];
      const refLinesMap: Record<string, { prokey: string; name: string; instaggr: string }[]> = {};
      for (const r of (d.refs || [])) {
        (refLinesMap[r.groupId] ||= []).push({
          prokey: r.prokey, name: r.name || r.prokey, instaggr: r.instaggr,
        });
      }
      designCtx.value = { groups, units: d.units || [], gitems, refLinesMap };
      //事件字典（模块级缓存+内置兜底，不会抛）与外部参数 key 汇总后造 ENTER 插入树
      const eventTypes = await loadKeyeventTypes();
      eventTypeOptions.value = eventTypes;
      const paramKeys = collectParamKeys(groups.map((g) => g.paramjson));
      enterVarTree.value = buildEnterVarTree({
        groups, gitems, eventTypes, paramKeys, rootGrpkey: rootGrpkey.value,
      });
    })
    .catch(() => { designLoadFailed.value = true; });
};
const nograde = ref('0');
const grades = ref<GradeItem[]>([]);
const distScope = ref('1');
/**R43 比例名额取整模式（默认四舍五入）*/
type QuotaRounding = 'HALF_UP' | 'CEILING' | 'FLOOR';
const quotaRounding = ref<QuotaRounding>('HALF_UP');
const QUOTA_ROUNDING_OPTIONS: { value: QuotaRounding; label: string }[] = [
  { value: 'HALF_UP', label: '四舍五入' },
  { value: 'CEILING', label: '向上取整（不足 1 按 1）' },
  { value: 'FLOOR', label: '向下取整（严格不超比例）' },
];
/**分档树源数据（v2：规则三分+分支；根层数组）*/
const tree = ref<DraftGradeNode[]>([]);
/**R42 分段机构（distScope=2/4 必填、互不为祖先；段成员=机构子树全部人）*/
const segmentOrgs = ref<SegmentOrg[]>([]);
/**开窗时的项目详情缓存（保存时垫底组全量 PUT，防清掉其他页域字段）*/
let detailCache: ProjectDetail | null = null;
/**开窗快照（脏检查）*/
let snapshot = '';

const EMPTY_CTX = { childGroups: [], units: [], gitems: [], paramKeys: new Set<string>() };

const nogradeBool = computed({
  get: () => nograde.value === '1',
  set: (val: boolean) => { nograde.value = val ? '1' : '0'; },
});

//默认等次（同原预置）：最高档在最上（A→D 阅读习惯）
const PRESET_GRADES: GradeItem[] = [
  { key: 'A', name: '优秀', color: '#67c23a', sort: 1 },
  { key: 'B', name: '良好', color: '#409eff', sort: 2 },
  { key: 'C', name: '合格', color: '#e6a23c', sort: 3 },
  { key: 'D', name: '待改进', color: '#909399', sort: 4 },
];
/**不定档→定档且清单为空：预置 A~D 四档兜底*/
watch(nograde, (nv, ov) => {
  if (ov === '1' && nv === '0' && grades.value.length === 0) {
    grades.value = PRESET_GRADES.map((g) => ({ ...g }));
  }
});

/*---------------- 档字典 ----------------*/
const addGrade = () => {
  grades.value.push({ key: '', name: '', color: '#4379c6', sort: grades.value.length + 1 });
};
const removeGrade = (i: number) => { grades.value.splice(i, 1); };
const moveGrade = (index: number, delta: number) => {
  const j = index + delta;
  const arr = grades.value;
  const tmp = arr[index];
  arr[index] = arr[j];
  arr[j] = tmp;
};
const validateGrades = (): string => {
  const list = grades.value;
  if (list.length < 2) { return '至少配置 2 个等次'; }
  const keyRe = /^[A-Z][A-Z0-9_]{0,15}$/;
  const seen = new Set<string>();
  for (let i = 0; i < list.length; i++) {
    const g = list[i];
    if (!g.key || !keyRe.test(g.key)) { return `第 ${i + 1} 行等次 key 须大写字母开头（1~16位）: ${g.key || '(空)'}`; }
    if (seen.has(g.key)) { return `等次 key 重复: ${g.key}`; }
    seen.add(g.key);
    if (!g.name.trim()) { return `等次 ${g.key} 的名称不能为空`; }
  }
  if (!distScope.value) { return '请选择分布范围'; }
  return '';
};

/*---------------- el-tree 视图 v4（去容器层：单元=分支行；组=同类型分支列表，根=tree[0]）----------------*/
const treeView = ref<TreeUnit[]>([]);
const treeReloadKey = ref(0);
const rebuildView = () => {
  const buildRows = (owner: DraftGradeNode, prefix: string): TreeUnit[] =>
    (owner.children || []).map((b, i, arr) => ({
      key: `${prefix}${i}`,
      branch: b,
      kind: owner.type as Kind,
      owner,
      first: i === 0,
      last: i === arr.length - 1,
      children: b.node && b.node.type && b.node.type !== 'leaf'
        ? buildRows(b.node, `${prefix}${i}-`) : [],
    }));
  treeView.value = tree.value.length && tree.value[0].type ? buildRows(tree.value[0], '') : [];
  treeReloadKey.value++;
};

/*---------------- 结构操作（源树唯一事实）----------------*/
const addRootRule = (type: Kind) => {
  //根只保留一个组（首条定型；后续同层添加走每行的＋同层）
  tree.value = [{ type, children: [newBranch(type)] }];
  rebuildView();
};
/**根「添加规则」菜单：向导（随时可用，生成覆盖现有树）或空树时手工定型*/
const onRootAddCommand = (cmd: string) => {
  if (cmd === 'wizard:1') { toggleWizard(1); }
  else if (cmd === 'wizard:2') { toggleWizard(2); }
  else { addRootRule(cmd as Kind); }
};
const newBranch = (ruleType: Kind): GradeBranch => {
  if (ruleType === 'score') { return { range: [null, null], node: null }; }
  if (ruleType === 'rank') { return { slot: { type: 'ratio', maxRatio: 0.1 }, node: null }; }
  return { expr: '', node: null };
};
/**定型新嵌套组（自带一条默认分支，省一步）；定档叶 gradeKey 空（校验拦）*/
const newRule = (type: 'leaf' | Kind): GradeTreeNode => {
  if (type === 'leaf') { return { type: 'leaf', gradeKey: '' }; }
  return { type, children: [newBranch(type)] };
};
const onAddSibling = (u: TreeUnit) => {
  (u.owner.children ||= []).push(newBranch(u.kind));
  rebuildView();
};
const onSetContent = (b: GradeBranch, type: 'leaf' | Kind) => {
  b.node = newRule(type);
  rebuildView();
};
const onClearContent = (b: GradeBranch) => {
  b.node = null;
  rebuildView();
};
const onMove = (u: TreeUnit, delta: number) => {
  const arr = u.owner.children || [];
  const i = arr.indexOf(u.branch);
  const j = i + delta;
  if (i >= 0 && j >= 0 && j < arr.length) {
    const t = arr[i];
    arr[i] = arr[j];
    arr[j] = t;
    rebuildView();
  }
};
/**从源树找到挂着 target 空壳组的父分支，摘掉挂接点（等同对该分支清空内容）。
 * 场景：嵌套组最后一条子分支被删，组变空壳，父行须自动回到"未挂等次"，否则残留"已挂·xxx"标签*/
const detachEmptyOwner = (target: DraftGradeNode): void => {
  const walk = (n: DraftGradeNode): boolean => {
    for (const b of (n.children || [])) {
      if (b.node === target) { b.node = null; return true; }
      if (b.node && b.node.type && b.node.type !== 'leaf' && walk(b.node)) { return true; }
    }
    return false;
  };
  for (const n of tree.value) { if (walk(n)) { break; } }
};
const onRemove = (u: TreeUnit) => {
  const arr = u.owner.children || [];
  const i = arr.indexOf(u.branch);
  if (i >= 0) { arr.splice(i, 1); }
  //根组分支删光=空树（回到「添加规则」三选态）
  if (u.owner === tree.value[0] && !(tree.value[0].children || []).length) {
    tree.value = [];
  } else if (u.owner !== tree.value[0] && !(u.owner.children || []).length) {
    //嵌套组分支删光=空壳组：自动摘掉挂接点，父分支回到"未挂等次"（其自身区间/名额/条件配置保留）
    detachEmptyOwner(u.owner);
  }
  rebuildView();
};

/*---------------- TS 自检（同层同类型硬约束+组递归；硬=同后端保存闸口径）----------------*/
const validateTree = (): string => {
  if (!tree.value.length || !tree.value[0].type) {
    return '分档规则不能为空——用向导生成或选第一种分支';
  }
  //R42：按机构/机构×岗位分布必须显式选分段机构（互斥由选择器即时拦，保存闸兜底）
  if ((distScope.value === '2' || distScope.value === '4') && segmentOrgs.value.length === 0) {
    return '按机构/机构×岗位分布时，请在「分段机构」区勾选至少一个机构';
  }
  const keys = new Set(grades.value.map((g) => g.key));
  return checkGroup(tree.value[0], keys, '根', 1);
};
const typeName = (t?: string): string => t === 'score' ? '分数区间'
  : t === 'rank' ? '排序名额' : t === 'condition' ? '条件筛选' : '定档';
/**校验一个组（同类型分支列表）并递归其分支内容*/
const checkGroup = (group: DraftGradeNode, keys: Set<string>, path: string, depth: number): string => {
  if (depth > 64) { return `分档规则嵌套过深（超过 64 层）:${path}`; }
  const gt = group.type;
  if (!gt) { return `空组 ${path}——请先添加分支`; }
  const branches = group.children || [];
  if (!branches.length) { return `${typeName(gt)}组 ${path} 至少要有一个分支`; }
  let prevHi: number | null = null;
  let seenLast = false;
  let restIdx = -1;
  for (let i = 0; i < branches.length; i++) {
    const b = branches[i];
    const here = `${path}分支${i + 1}`;
    if (gt === 'score') {
      const [lo, hi] = b.range || [null, null];
      if (lo == null && hi == null) { return `分数区间 ${here} 不能两端都空`; }
      if (lo != null && hi != null && lo >= hi) { return `分数区间 ${here} 下限须小于上限（左闭右开）`; }
      if (prevHi != null && lo != null && lo < prevHi) {
        return `分数区间 ${here} 与前一区间重叠或顺序颠倒（区间须按分值从低到高排列）`;
      }
      if (hi != null) { prevHi = hi; }
    } else if (gt === 'rank') {
      if (restIdx >= 0) { return `兜底名额之后的分支 ${here} 不合法——兜底必须排最后`; }
      const t = b.slot?.type;
      if (!t || !['ratio', 'last', 'rest'].includes(t)) {
        return `排序名额 ${here} 缺少名额类型（比例/末位/兜底）`;
      }
      if (t === 'ratio') {
        const r = b.slot?.maxRatio;
        if (r == null || r <= 0 || r > 1) { return `比例名额 ${here} 的比例须在 (0,1]（0.01%~100%）`; }
      }
      if (t === 'last') {
        if (seenLast) { return `排序组内末位名额至多一个:${here}`; }
        if (!(b.slot?.n != null && b.slot.n >= 1)) { return `末位名额 ${here} 的名额数须为 ≥1 整数`; }
        seenLast = true;
      }
      if (t === 'rest') { restIdx = i; }
      if (b.qualExpr) {
        const e = validateFormula(b.qualExpr, 'ENTER', EMPTY_CTX);
        if (e) { return `${here} 名额资格表达式不合法：${e}`; }
      }
    } else {
      if (!b.expr || !b.expr.trim()) { return `条件筛选 ${here} 缺少条件表达式`; }
      const e = validateFormula(b.expr, 'ENTER', EMPTY_CTX);
      if (e) { return `${here} 条件表达式不合法：${e}`; }
    }
    //分支内容：未挂/定档/嵌套组
    if (!b.node) { return `分支 ${here} 还没挂内容（定档或嵌套一组）`; }
    if (b.node.type === 'leaf') {
      if (!b.node.gradeKey || !keys.has(b.node.gradeKey)) {
        return `定档节点 ${here} 未选有效等次（先在上方「等级定义」配置）`;
      }
    } else {
      const err = checkGroup(b.node, keys, here, depth + 1);
      if (err) { return err; }
    }
  }
  if (gt === 'rank' && restIdx >= 0 && restIdx !== branches.length - 1) {
    return '兜底名额（rest）必须排在最后一位';
  }
  return '';
};

/**软提醒（不拦保存）：留口/未使用档/排序无兜底/条件无兜底*/
const treeWarnings = computed<string[]>(() => {
  if (nograde.value === '1' || !tree.value.length || !tree.value[0].type) { return []; }
  const out: string[] = [];
  const used = new Set<string>();
  let hasGap = false;
  const rankNoRest: string[] = [];
  const condNoFallback: string[] = [];
  const walk = (group: DraftGradeNode, path: string) => {
    const gt = group.type;
    if (!gt) { return; }
    const branches = group.children || [];
    if (gt === 'score') {
      let prevHi: number | null = null;
      branches.forEach((b) => {
        const lo = b.range?.[0] ?? null;
        if (prevHi != null && lo != null && lo > prevHi) { hasGap = true; }
        const hi = b.range?.[1] ?? null;
        if (hi != null) { prevHi = hi; }
      });
    }
    if (gt === 'rank' && !branches.some((b) => b.slot?.type === 'rest')) {
      rankNoRest.push(path);
    }
    if (gt === 'condition') {
      const lastExpr = (branches[branches.length - 1]?.expr || '').replace(/\s/g, '');
      if (lastExpr !== 'true') { condNoFallback.push(path); }
    }
    branches.forEach((b, i) => {
      const here = `${path}分支${i + 1}`;
      if (b.node?.type === 'leaf' && b.node.gradeKey) { used.add(b.node.gradeKey); }
      if (b.node && b.node.type && b.node.type !== 'leaf') { walk(b.node, here); }
    });
  };
  walk(tree.value[0], '根');
  if (hasGap) { out.push('存在分数线留口——落口的人将不入档，建议配兜底区间或兜底名额'); }
  const unused = grades.value.filter((g) => g.key && !used.has(g.key));
  if (unused.length) {
    out.push(`等次 ${unused.map((g) => g.key).join('、')} 已定义但分档规则未引用（配了不生效，请检查是否遗漏）`);
  }
  if (rankNoRest.length) { out.push(`排序名额组 ${rankNoRest.join('、')} 没有兜底名额——比例/末位取不满时剩余人将不入档`); }
  if (condNoFallback.length) { out.push(`条件筛选组 ${condNoFallback.join('、')} 建议末位加恒真（true）兜底分支，否则都不满足者不入档`); }
  return out.slice(0, 6);
});

/*---------------- 向导 ----------------*/
const wizard = ref(0);
const toggleWizard = (n: number) => { wizard.value = wizard.value === n ? 0 : n; };
const wizLines = ref<{ key: string; name: string; min: number | null }[]>([]);
watch(wizard, (n) => {
  if (n === 1) {
    wizLines.value = grades.value.map((g) => ({ key: g.key, name: g.name, min: null }));
  }
  if (n === 2) {
    wiz2.value.line = 60;
    wiz2.value.below = grades.value[grades.value.length - 1]?.key || '';
    wiz2.value.rest = grades.value[grades.value.length - 2]?.key || grades.value[0]?.key || '';
    wiz2Slots.value = [{ gradeKey: grades.value[0]?.key || '', pct: 10 }];
  }
});
const applyWizard1 = () => {
  //分支按分值低→高：lo=本档下限（最低档可空=0 端）；hi=更高一档下限（最高档 null=+∞）
  const n = wizLines.value.length;
  const branches: GradeBranch[] = [];
  for (let i = n - 1; i >= 0; i--) {
    const lo = wizLines.value[i].min ?? null;
    const hi = i === 0 ? null : (wizLines.value[i - 1].min ?? null);
    branches.push({ range: [lo, hi], node: { type: 'leaf', gradeKey: wizLines.value[i].key } });
  }
  tree.value = [{ type: 'score', children: branches }];
  wizard.value = 0;
  rebuildView();
};
const wiz2 = ref<{ line: number | null; below: string; rest: string }>(
  { line: 60, below: '', rest: '' });
const wiz2Slots = ref<{ gradeKey: string; pct: number }[]>([]);
const applyWizard2 = () => {
  const slots: GradeBranch[] = wiz2Slots.value
    .filter((s) => s.gradeKey)
    .map((s) => ({ slot: { type: 'ratio' as const, maxRatio: Math.round(s.pct) / 100 },
      node: { type: 'leaf' as const, gradeKey: s.gradeKey } }));
  if (wiz2.value.rest) {
    slots.push({ slot: { type: 'rest' }, node: { type: 'leaf', gradeKey: wiz2.value.rest } });
  }
  tree.value = [{
    type: 'score',
    children: [
      { range: [null, wiz2.value.line], node: { type: 'leaf', gradeKey: wiz2.value.below } },
      { range: [wiz2.value.line, null], node: { type: 'rank', children: slots } },
    ],
  }];
  wizard.value = 0;
  rebuildView();
};

/*---------------- 旧形读入转换（v1 split 形态 / P2 分数线 → v2）----------------*/
type V1Node = {
  type?: string; mode?: string; gradeKey?: string;
  range?: [number | null, number | null]; expr?: string;
  slot?: { type?: string; maxRatio?: number; n?: number };
  qualExpr?: string; children?: V1Node[];
};
/**v1→v2 递归转换：split(score/condition)/rank + 附件长在子节点 → 规则+分支+内容 */
const convertV1 = (v1: V1Node): GradeTreeNode | null => {
  if (v1.type === 'leaf') {
    return { type: 'leaf', gradeKey: v1.gradeKey || '' };
  }
  if (v1.type === 'rank') {
    const branches: GradeBranch[] = (v1.children || []).map((c: V1Node) => ({
      slot: (c.slot || { type: 'ratio', maxRatio: 0.1 }) as GradeBranch['slot'],
      qualExpr: c.qualExpr,
      node: convertV1(c),
    }));
    return { type: 'rank', children: branches };
  }
  if (v1.type === 'split') {
    const rt = v1.mode === 'condition' ? 'condition' : 'score';
    const branches: GradeBranch[] = (v1.children || []).map((c: V1Node) => ({
      ...(rt === 'score' ? { range: c.range || [null, null] } : { expr: c.expr || '' }),
      node: convertV1(c),
    }));
    return { type: rt, children: branches };
  }
  return null;
};

/*---------------- 开窗/保存 ----------------*/
const openWin = (pid: string) => {
  projectId.value = pid;
  gradesError.value = '';
  treeError.value = '';
  wizard.value = 0;
  farm2Request.submit('api/perfproject/' + pid, RequestTypeEnum.get, undefined)
    .then((resp: DataResponse) => {
      const d = resp.data as ProjectDetail;
      detailCache = d;
      loadDesignContext(pid);
      nograde.value = d.nograde || '0';
      grades.value = [];
      distScope.value = '1';
      quotaRounding.value = 'HALF_UP';
      tree.value = [];
      segmentOrgs.value = [];
      if (d.gradejson && nograde.value === '0') {
        const env = JSON.parse(d.gradejson) as GradeEnvelope & {
          grades?: Array<GradeItem & { minScore?: number | null }>;
        };
        const envGrades = (env.grades || []) as Array<GradeItem & { minScore?: number | null }>;
        grades.value = envGrades.map((g) => ({
          key: g.key, name: g.name, color: g.color ?? null, sort: g.sort,
        }));
        distScope.value = env.distScope || '1';
        quotaRounding.value = env.rounding?.quota === 'CEILING' || env.rounding?.quota === 'FLOOR'
          ? env.rounding.quota : 'HALF_UP';
        segmentOrgs.value = ((env as { segmentOrgs?: SegmentOrg[] }).segmentOrgs || [])
          .map((s) => ({ ...s }));
        const rawTree = ((env as { gradeTree?: unknown }).gradeTree || []) as unknown as V1Node[];
        if (rawTree.length) {
          const isV1 = rawTree.some((n) => n.type === 'split');
          tree.value = isV1
            ? rawTree.map(convertV1).filter((x): x is GradeTreeNode => !!x)
            : rawTree as unknown as DraftGradeNode[];
        } else if (envGrades.some((g) => g.minScore != null)) {
          //P2 分数线信封：各档下限 → 等价分数归类树
          const n = envGrades.length;
          const branches: GradeBranch[] = [];
          for (let i = n - 1; i >= 0; i--) {
            const lo = envGrades[i].minScore ?? null;
            const hi = i === 0 ? null : (envGrades[i - 1].minScore ?? null);
            branches.push({ range: [lo, hi], node: { type: 'leaf', gradeKey: envGrades[i].key } });
          }
          tree.value = [{ type: 'score', children: branches }];
        }
      }
      rebuildView();
      snapshot = snapshotOf();
      isOpen.value = true;
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

const snapshotOf = () => JSON.stringify({
  nograde: nograde.value, grades: grades.value, distScope: distScope.value,
  quotaRounding: quotaRounding.value,
  tree: tree.value, segmentOrgs: segmentOrgs.value,
});
const isDirty = () => snapshotOf() !== snapshot;

/**关闭前脏检查（X/ESC/遮罩同路径）*/
const requestClose = (done: () => void) => {
  if (!isDirty()) { done(); return; }
  ElMessageBox.confirm('等次规则有未保存的修改，关闭将丢弃这些修改。', '有未保存的修改',
    { type: 'warning', confirmButtonText: '直接关闭', cancelButtonText: '继续编辑' })
    .then(() => done())
    .catch(() => undefined);
};

const onSave = () => {
  gradesError.value = '';
  treeError.value = '';
  if (nograde.value === '0') {
    const gradeMsg = validateGrades();
    if (gradeMsg) {
      gradesError.value = gradeMsg;
      notice.byError(gradeMsg);
      return;
    }
    const treeMsg = validateTree();
    if (treeMsg) {
      treeError.value = treeMsg;
      notice.byError(treeMsg);
      return;
    }
  }
  if (!detailCache) { return; }
  let gradejson: string;
  if (nograde.value === '1') {
    gradejson = JSON.stringify(EMPTY_GRADE_ENVELOPE());
  } else {
    gradejson = JSON.stringify(buildEnvelopeObject());
  }
  //全量 PUT：详情缓存垫底，仅覆盖等次域字段（后端 normalize v2=保存闸）
  const d = detailCache;
  const payload = {
    name: d.name,
    prokey: d.prokey,
    categoryid: d.categoryid || 'NONE',
    postscope: d.postscope,
    cycletype: d.cycletype,
    cycleanchor: d.cycletype === '5' ? null : d.cycleanchor,
    nograde: nograde.value,
    needconfirm: d.needconfirm,
    //F1b 透传二级开关，防全量 PUT 把仅本人模式静默冲回双签（后端归一兜底）
    needmgrconfirm: d.needmgrconfirm ?? '1',
    confirmdays: d.confirmdays ?? null,
    //F5：本窗不编辑催办，故意不带 windowRemindDays，后端 decide(null)=保留 WARNJSON 现值防冲
    gradejson,
    publishdays: d.publishdays,
    appealdays: d.appealdays,
    note: d.note ?? null,
  };
  farm2Request.submit('api/perfproject/' + d.id, RequestTypeEnum.put, savingFlag, payload)
    .then(() => {
      notice.bySuccess('等次规则已保存');
      snapshot = snapshotOf();
      isOpen.value = false;
      emit('saved');
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

/**当前草稿信封（保存与等次测试卡 gradeOverride 同源；sort 以档字典表格序重排）*/
const buildEnvelopeObject = (): GradeEnvelope => ({
  grades: grades.value.map((g, i) => ({
    key: g.key, name: g.name.trim(), color: g.color || null, sort: i + 1,
  })),
  distScope: distScope.value,
  gradeTree: tree.value as unknown as GradeTreeNode[],
  rounding: { quota: quotaRounding.value },
  segmentOrgs: segmentOrgs.value.map((s) => ({ ...s })),
});

/**等次测试卡：草稿树 gradeOverride（未保存也能真机试算）*/
const buildDraftEnvelope = (): string | null => JSON.stringify(buildEnvelopeObject());

defineExpose({ openWin });
</script>
<style scoped>
.grade-disabled {
  width: 100%;
  padding: 24px;
  text-align: center;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  border-radius: 4px;
}
.grade-box { width: 100%; }
.grade-table { width: 100%; }
.grade-add {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 8px;
}
.field-tip {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
  margin-left: 8px;
}
.score-head { display: inline-flex; align-items: center; gap: 3px; }
.score-head-icon {
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 14px;
}
.score-tip { line-height: 1.6; }
/*分组计算卡内表单内容列*/
.seg-form { width: 100%; }
/*label-width=auto 三项标签统一宽度（4 字+图标不换行），控件列对齐*/
.seg-form :deep(.el-form-item__label) {
  white-space: nowrap;
}
.seg-label {
  display: inline-flex;
  align-items: center;
  white-space: nowrap;
}
.seg-select { width: 300px; }
.seg-form :deep(.el-form-item) { margin-bottom: 14px; }
.seg-form :deep(.seg-last) { margin-bottom: 0; }
/*标签内联信息图标（inline-flex 内居中，绝不换行）*/
.fld-info {
  margin-left: 4px;
  font-size: 14px;
  color: var(--el-text-color-secondary);
  cursor: help;
  flex: none;
}
.fld-info:hover { color: var(--el-color-primary); }
/*---------------- 分档树区 ----------------*/
.wiz-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 10px;
}
/*添加规则贴右边框（说明已收进卡标题 ⓘ）；右补 10px 与行卡内加钮列对齐*/
.wiz-bar { justify-content: flex-end; }
.wiz-bar > .el-dropdown { margin-left: auto; margin-right: 10px; }
.wiz {
  background: var(--el-color-primary-light-9);
  border: 1px dashed var(--el-color-primary-light-5);
  border-radius: 8px;
  padding: 10px 12px;
  margin-bottom: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.wiz-title { font-size: 13px; font-weight: 600; color: var(--el-color-primary); }
.wiz-line { display: flex; align-items: center; flex-wrap: wrap; gap: 6px 10px; }
.wiz-line--head { margin-top: 2px; }
.wiz-grade { width: 110px; font-size: 13px; color: var(--el-text-color-regular); }
.wiz-label { font-size: 13px; color: var(--el-text-color-regular); flex: none; }
.wiz-select { width: 150px; }
.wiz-tip { font-size: 12px; color: var(--el-text-color-secondary); }
.wiz-ops { display: flex; gap: 8px; }
.score-input { width: 120px; }
.gtree {
  max-height: 48vh;
  overflow-y: auto;
  padding: 2px;
}
/*EP el-tree 节点行固定 26px 会把行卡裁半（真机实踩）：高度放开；
  focus/current/hover 灰底全撤（类型底色唯一表意）*/
.gtree :deep(.el-tree-node__content) {
  height: auto;
  min-height: 40px;
  margin-bottom: 4px;
}
.gtree :deep(.el-tree-node:focus > .el-tree-node__content),
.gtree :deep(.el-tree-node.is-current > .el-tree-node__content),
.gtree :deep(.el-tree-node__content:hover) {
  background-color: transparent;
}
.gtree :deep(.el-tree-node__expand-icon) {
  align-self: flex-start;
  margin-top: 10px;
}
.gtree-empty {
  font-size: 13px;
  color: var(--el-text-color-placeholder);
  text-align: center;
  padding: 18px 0;
  border: 1px dashed var(--el-border-color);
  border-radius: 8px;
}
/*校验提示（卡外便签区）*/
.gtree-notes {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: -2px 0 14px;
}
.gtree-err {
  font-size: 13px;
  color: var(--el-color-danger);
  background: #fff;
  border-left: 3px solid var(--el-color-danger);
  border-radius: 6px;
  padding: 7px 12px;
}
.gtree-warn {
  font-size: 12px;
  color: var(--el-color-warning-dark-2, var(--el-color-warning));
  background: #fff;
  border-left: 3px solid var(--el-color-warning);
  border-radius: 6px;
  padding: 6px 12px;
}
.ss-num { width: 90px; margin: 0 6px; }
.ss-select { width: 190px; margin-left: 6px; }
</style>
<!--三方/teleport 样式：分区卡下内边距 +10px（farm_dialog_section 默认 2px 贴边显挤；
scoped :deep 对组件根类覆写不稳，非 scoped+唯一类限定，与 teleport 弹层同纪律）；
加节点菜单类型色-->
<style>
.gtree-section.farm-dialog-section { padding-bottom: 12px; }
/*分组计算卡底部留白（白卡默认 padding-bottom:2px 贴边）*/
.seg-section.farm-dialog-section { padding-bottom: 20px; }
/*卡标题信息图标（说明文字收进 tooltip）*/
.fds-title-info {
  margin-left: 6px;
  font-size: 15px;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.fds-title-info:hover { color: var(--el-color-primary); }
.gadd-menu .el-dropdown-menu__item.m-split { color: var(--el-color-primary); }
.gadd-menu .el-dropdown-menu__item.m-rank { color: var(--el-color-success); }
.gadd-menu .el-dropdown-menu__item.m-cond { color: var(--el-color-warning); }
.gadd-menu .el-dropdown-menu__item.m-leaf { color: var(--el-color-info); }
</style>
