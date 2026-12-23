<template>
  <el-drawer v-model="drawerWin" class="farm2-query-form" title="员工管理高级查询" :append-to-body="true"
    :with-header="false" size="420px" style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="title">条件查询</div>
    <el-form :model="form" label-width="100px">
      <el-form-item label="任职状态：">
        <!--与页头快捷状态下拉同源（页面唯一持有 HR_STATUS，查询时经事件回传）-->
        <el-select v-model="form.statuses" multiple collapseTags collapse-tags-tooltip
          placeholder="默认未入职+试用+正式" style="width: 100%;">
          <el-option v-for="op in STATUS_OPTIONS" :key="op.value" :label="op.label" :value="op.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="岗位：">
        <el-input v-model="form.positionName" readonly placeholder="点击选择岗位">
          <template #append>
            <el-button @click="openPositionChoose">选择</el-button>
          </template>
        </el-input>
      </el-form-item>
      <el-form-item label="岗位序列：">
        <el-select v-model="form.seriesId" clearable filterable placeholder="全部序列" style="width: 100%;">
          <el-option v-for="row in seriesOptions" :key="row.ID" :label="row.NAME" :value="row.ID" />
        </el-select>
      </el-form-item>
      <el-form-item label="职级：">
        <el-select v-model="form.levelId" clearable filterable placeholder="全部职级" style="width: 100%;">
          <el-option v-for="row in levelOptions" :key="row.ID" :label="row.NAME" :value="row.ID" />
        </el-select>
      </el-form-item>
      <el-form-item label="职务：">
        <el-select v-model="form.dutyId" clearable filterable placeholder="全部职务" style="width: 100%;">
          <el-option v-for="row in dutyOptions" :key="row.ID" :label="row.NAME" :value="row.ID" />
        </el-select>
      </el-form-item>
      <el-form-item label="入职日期：">
        <el-date-picker v-model="form.entryRange" type="daterange" value-format="YYYYMMDD"
          range-separator="至" start-placeholder="开始" end-placeholder="结束" style="width: 100%;" />
      </el-form-item>
      <!--档案动态条件（v0.14.1）：按发布模板字段类型生成对应控件，提交翻译为 PF_ 规则-->
      <el-form-item v-for="meta in pfMeta" :key="meta.fieldkey" :label="meta.name + '：'">
        <!--文本/多行/身份证：模糊-->
        <el-input v-if="meta.fieldtype === '1' || meta.fieldtype === '2' || meta.fieldtype === '17'"
          v-model="pfForm[meta.fieldkey].text" :placeholder="'按' + meta.name + '模糊查询'" clearable
          style="width: 100%;" />
        <!--字典/内置选项/性别学历籍贯内禀选项：多选（值类，任一命中）-->
        <el-select v-else-if="meta.fieldtype === '5' || meta.fieldtype === '6'
          || meta.fieldtype === '11' || meta.fieldtype === '12'
          || meta.fieldtype === '18' || meta.fieldtype === '19' || meta.fieldtype === '21'"
          v-model="pfForm[meta.fieldkey].values" multiple collapseTags collapse-tags-tooltip clearable
          filterable :placeholder="'全部' + meta.name" style="width: 100%;">
          <el-option v-for="op in pfOptionsOf(meta)" :key="op.value" :label="op.label" :value="op.value" />
        </el-select>
        <!--机构：org_choose 单选（值=机构 ID）-->
        <template v-else-if="meta.fieldtype === '15'">
          <el-input :model-value="pfForm[meta.fieldkey].orgName" readonly placeholder="点击选择机构"
            @click="pfOrgChoose[meta.fieldkey]?.openWin(true, pfForm[meta.fieldkey].values?.[0])">
            <template #append>
              <el-button @click="pfOrgChoose[meta.fieldkey]?.openWin(true, pfForm[meta.fieldkey].values?.[0])">选择</el-button>
            </template>
          </el-input>
          <Org_choose :choosehandle="(d: { id: string; name: string }) => onPfOrgChoose(meta, d)"
            :ref="(el: unknown) => setPfOrgRef(meta.fieldkey, el)" />
        </template>
        <!--日期区间（yyyyMMdd 拆 FROM/TO）-->
        <el-date-picker v-else-if="meta.fieldtype === '4' || meta.fieldtype === '20'" v-model="pfRange[meta.fieldkey]"
          type="daterange" value-format="YYYYMMDD" range-separator="至" start-placeholder="开始" end-placeholder="结束"
          style="width: 100%;" />
        <!--数字区间（字符串直传，后端 EAV 字符串比较）-->
        <div v-else-if="meta.fieldtype === '3'" class="pf-num-range">
          <el-input v-model="pfForm[meta.fieldkey].from" type="number" placeholder="最小值" />
          <span class="pf-num-sep">至</span>
          <el-input v-model="pfForm[meta.fieldkey].to" type="number" placeholder="最大值" />
        </div>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="onQuery">查询</el-button>
        <el-button type="info" @click="onClear">清除</el-button>
      </el-form-item>
    </el-form>
    <!--岗位选择（组件自带独立事件总线与机构树，单选点行即选）-->
    <Hrposition_choose_win :single="true" :choosehandle="onChoosePosition" ref="positionChooseRef" />
  </el-drawer>
</template>
<script setup lang="ts">
import { inject, onMounted, reactive, ref } from 'vue';
import type { Emitter, EventType } from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResult } from '@/types/commons/DataResult';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import Org_choose from '@/components/datas/org_choose.vue';
import { STATUS_OPTIONS, type ProfileFieldMeta, type PfFilterValue } from '../utils/roster';

const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
/**页面当前筛选状态（唯一持有者），抽屉打开时据此回填；pfMeta 为档案字段元数据（动态条件渲染用） */
const props = defineProps<{
  pageState: {
    statuses: string[];
    positionId: string;
    positionName: string;
    seriesId: string;
    levelId: string;
    dutyId: string;
    entryFrom: string;
    entryTo: string;
    pf: Record<string, PfFilterValue>;
  };
  pfMeta: ProfileFieldMeta[];
}>();
/**查询/清除经 emit 把完整状态（含岗位名与档案动态条件）回传页面，由页面统一持有并重查 */
const emit = defineEmits<{
  (e: 'query', state: FilterState): void;
  (e: 'clear'): void;
}>();

interface FilterState {
  statuses: string[];
  positionId: string; positionName: string;
  seriesId: string; levelId: string; dutyId: string;
  entryFrom: string; entryTo: string;
  pf: Record<string, PfFilterValue>;
}
const drawerWin = ref(false);
const positionChooseRef = ref();

//维度下拉（小表全量）
const seriesOptions = ref<{ ID: string; NAME: string }[]>([]);
const levelOptions = ref<{ ID: string; NAME: string }[]>([]);
const dutyOptions = ref<{ ID: string; NAME: string }[]>([]);

const form = reactive({
  statuses: ['0', '1', '2'] as string[],
  positionId: '',
  positionName: '',
  seriesId: '',
  levelId: '',
  dutyId: '',
  entryRange: null as string[] | null,
});

//------------- 档案动态条件（v0.14.1）-------------
/** fieldkey → 条件值（与页面 pf 状态同构，提交时原样回传） */
const pfForm = reactive<Record<string, PfFilterValue>>({});
/** 日期字段的区间临时态（daterange 数组，提交拆 FROM/TO） */
const pfRange = reactive<Record<string, [string, string] | null>>({});
/** 机构字段选择器实例（fieldkey → org_choose ref） */
const pfOrgChoose = reactive<Record<string, { openWin: (show: boolean, id?: string) => void }>>({});
const setPfOrgRef = (fieldkey: string, el: unknown) => {
  if (el) pfOrgChoose[fieldkey] = el as { openWin: (show: boolean, id?: string) => void };
};

/** 值类字段下拉选项（字典→keyid/name；内置选项→value/label） */
const pfOptionsOf = (meta: ProfileFieldMeta): { label: string; value: string }[] => {
  if (meta.dicItems?.length) return meta.dicItems.map(d => ({ label: d.name, value: d.keyid }));
  return (meta.options || []).map(o => ({ label: o.label, value: o.value }));
};

/** 机构字段选择回调：values 单元素（机构 ID）+ orgName 回显 */
const onPfOrgChoose = (meta: ProfileFieldMeta, data: { id: string; name: string }) => {
  pfForm[meta.fieldkey] = { ...pfForm[meta.fieldkey], values: data.id ? [data.id] : [], orgName: data.name };
};

/** 按元数据初始化动态条件控件模型（元数据变化/打开抽屉时重建，保留已有值） */
const ensurePfForm = () => {
  for (const meta of props.pfMeta) {
    if (!pfForm[meta.fieldkey]) {
      pfForm[meta.fieldkey] = {};
    }
    if ((meta.fieldtype === '4' || meta.fieldtype === '20') && !pfRange[meta.fieldkey]) {
      pfRange[meta.fieldkey] = null;
    }
  }
};

const loadDimensions = () => {
  const loading = ref(false);
  farm2Request.search('api/hrseries/query', { page: 1, pageSize: 500 }, loading)
    .then((result: DataResult) => { seriesOptions.value = result.data as { ID: string; NAME: string }[]; })
    .catch(() => { });
  farm2Request.search('api/hrlevel/query', { page: 1, pageSize: 500 }, loading)
    .then((result: DataResult) => { levelOptions.value = result.data as { ID: string; NAME: string }[]; })
    .catch(() => { });
  farm2Request.search('api/hrduty/query', { page: 1, pageSize: 500 }, loading)
    .then((result: DataResult) => { dutyOptions.value = result.data as { ID: string; NAME: string }[]; })
    .catch(() => { });
};

/** 打开时从页面当前筛选状态回填（页面是 HR_STATUS/各维度的唯一持有者）；维度下拉首次打开时才加载 */
let dimensionsLoaded = false;
const syncFromPage = () => {
  if (!dimensionsLoaded) {
    loadDimensions();
    dimensionsLoaded = true;
  }
  drawerWin.value = true;
  form.statuses = props.pageState.statuses.length ? [...props.pageState.statuses] : ['0', '1', '2'];
  form.positionId = props.pageState.positionId || '';
  form.positionName = props.pageState.positionName || '';
  form.seriesId = props.pageState.seriesId || '';
  form.levelId = props.pageState.levelId || '';
  form.dutyId = props.pageState.dutyId || '';
  form.entryRange = (props.pageState.entryFrom || props.pageState.entryTo)
    ? [props.pageState.entryFrom, props.pageState.entryTo]
    : null;
  //档案动态条件回填（页面持有的 pf 状态深拷贝；日期字段还原 daterange）
  ensurePfForm();
  for (const meta of props.pfMeta) {
    const value = props.pageState.pf?.[meta.fieldkey];
    pfForm[meta.fieldkey] = value ? { ...value } : {};
    if (meta.fieldtype === '4' || meta.fieldtype === '20') {
      pfRange[meta.fieldkey] = value?.from || value?.to ? [value?.from || '', value?.to || ''] : null;
    }
  }
};

/** 岗位选择回调（单选模式回调仍为数组，取首元素） */
const onChoosePosition = (rows: { ID: string; NAME: string }[]) => {
  form.positionId = rows[0]?.ID || '';
  form.positionName = rows[0]?.NAME || '';
};

/** 组装完整筛选状态回传页面（空值即清空该维度；日期 daterange 拆回 FROM/TO） */
const buildState = (): FilterState => ({
  //空选交回页面兜底为缺省 0,1,2
  statuses: form.statuses,
  positionId: form.positionId,
  positionName: form.positionName,
  seriesId: form.seriesId,
  levelId: form.levelId,
  dutyId: form.dutyId,
  entryFrom: form.entryRange && form.entryRange.length === 2 ? form.entryRange[0] : '',
  entryTo: form.entryRange && form.entryRange.length === 2 ? form.entryRange[1] : '',
  pf: buildPfState(),
});

/** 档案动态条件回传模型（日期字段从 daterange 临时态拆 FROM/TO） */
const buildPfState = (): Record<string, PfFilterValue> => {
  const pf: Record<string, PfFilterValue> = {};
  for (const meta of props.pfMeta) {
    const value = pfForm[meta.fieldkey] || {};
    if (meta.fieldtype === '4' || meta.fieldtype === '20') {
      const range = pfRange[meta.fieldkey];
      if (range && (range[0] || range[1])) {
        pf[meta.fieldkey] = { from: range[0] || '', to: range[1] || '' };
      }
    } else if (value.text?.trim() || value.values?.length || value.from || value.to) {
      pf[meta.fieldkey] = {
        text: value.text?.trim() || undefined,
        values: value.values?.length ? [...value.values] : undefined,
        orgName: value.orgName,
        from: value.from || undefined,
        to: value.to || undefined,
      };
    }
  }
  return pf;
};

const onQuery = () => {
  //查询后保持抽屉打开，便于连续微调条件（关闭走右上角）
  emit('query', buildState());
};

const onClear = () => {
  //清除条件后同样保持打开，直接呈现已重置的表单供再次选择
  resetForm();
  emit('clear');
};

const resetForm = () => {
  form.statuses = ['0', '1', '2'];
  form.positionId = '';
  form.positionName = '';
  form.seriesId = '';
  form.levelId = '';
  form.dutyId = '';
  form.entryRange = null;
  //档案动态条件一并清空（含日期区间临时态）
  for (const key of Object.keys(pfForm)) {
    pfForm[key] = {};
  }
  for (const key of Object.keys(pfRange)) {
    pfRange[key] = null;
  }
};

//岗位选择抽屉的显隐由本组件控制（openWin(true) 触发其内部查询）
const openPositionChoose = () => positionChooseRef.value?.openWin(true);
defineExpose({ openPositionChoose });

onMounted(() => {
  //打开高级查询（Data_querys 发 true）：从 pageState prop 回填并懒加载维度下拉
  eventBus.on(PageEvent.query_form_open, syncFromPage);
  //查询框上的清除按钮：同步重置抽屉表单（重查由页面统一处理）
  eventBus.on(PageEvent.query_form_clear, resetForm);
});
</script>
<style scoped>
/*档案数字字段区间：两端输入并排*/
.pf-num-range {
  display: flex;
  align-items: center;
  width: 100%;
}
.pf-num-sep {
  margin: 0 4px;
  color: #909399;
}
</style>
