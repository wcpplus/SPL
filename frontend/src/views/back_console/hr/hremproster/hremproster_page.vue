<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" width="320px">
          <!--机构树（点节点过滤右侧员工管理；USERTOTAL=含下级累计人数）-->
          <Data_tree :isShowCtrl="false" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
            :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/localorg/tree" countField="USERTOTAL"
            :expandDepth="2">
          </Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <!--普通查询条件（姓名|登录名；右侧圆钮打开高级查询抽屉）-->
            <Data_querys placeholder="姓名|登录名" :isShowQueryPlus="true">
            </Data_querys>
            <!--任职状态快捷多选（缺省未入职+试用+正式；清空自动回缺省）-->
            <el-select v-model="statuses" multiple collapseTags collapse-tags-tooltip class="status-select"
              placeholder="任职状态" @change="onStatusChange">
              <el-option v-for="op in STATUS_OPTIONS" :key="op.value" :label="op.label" :value="op.value" />
            </el-select>
            <div class="farm2-data-buttons-operators">
              <!--人事变动：勾选人员后办理（动作表单走 emp_action_hosts，与用户管理同源）-->
              <el-dropdown
                v-if="hasPerm('hrEmpLifecycle.onboard') || hasPerm('hrEmpPosition.assign') || hasPerm('hrEmpPosition.transfer') || hasPerm('hrEmpLifecycle.regularize') || hasPerm('hrEmpLifecycle.leave')"
                style="margin-right: 20px;">
                <el-button type="primary" plain>
                  变动 <el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item v-if="hasPerm('hrEmpLifecycle.onboard')"
                      @click="onboardClick">入职</el-dropdown-item>
                    <el-dropdown-item v-if="hasPerm('hrEmpLifecycle.regularize')"
                      @click="regularizeClick">转正</el-dropdown-item>
                    <el-dropdown-item v-if="hasPerm('hrEmpPosition.assign') || hasPerm('hrEmpPosition.transfer')"
                      @click="assignTransferClick">定岗/调岗</el-dropdown-item>
                    <el-dropdown-item v-if="hasPerm('hrEmpLifecycle.leave')"
                      @click="leaveClick">离职/退休</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-dropdown
                v-if="hasPerm('hrEmpRoster.import') || hasPerm('hrEmpRoster.export') || hasPerm('hrEmpLifecycle.onboard') || hasPerm('hrEmpPosition.assign') || hasPerm('hrEmpPosition.transfer') || hasPerm('hrEmpLifecycle.regularize') || hasPerm('hrEmpLifecycle.leave')"
                style="margin-right: 20px;">
                <el-button type="primary" plain>
                  导入导出 <el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item v-if="hasPerm('hrEmpRoster.import')" @click="importClick">导入</el-dropdown-item>
                    <el-dropdown-item v-if="hasPerm('hrEmpRoster.export')" @click="exportClick">导出</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <!--列设置（v0.14.1）：固定列 + 档案字段分组显隐，localStorage 持久化-->
              <Data_column_setting :groups="columnGroups" storage-key="hr.roster.columns"
                :config-version="columnConfigVersion" :default-hidden="['TYPE']" v-model:checked="visibleColumns" />
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table ref="tableRef" v-loading="loadingFlag" :data="dataResult.data" style="width: 100%"
                :stripe="true" :highlight-current-row="true" class="table" @selection-change="handleSelectionChange"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="48" />
                <!--姓名：点击打开员工详情（含推举办理动作）-->
                <el-table-column fixed="left" sortable="custom" prop="NAME" label="姓名" min-width="120px">
                  <template #default="scope">
                    <el-link type="primary" underline="never" @click="userDetailClick(scope.row)">
                      {{ scope.row.NAME }}
                    </el-link>
                  </template>
                </el-table-column>
                <!--任职状态（STATUSINFERRED=true 显示正式推定）；富化列不挂排序（非 SQL 列）-->
                <el-table-column v-if="colVisible('STATUS')" label="任职状态" min-width="100">
                  <template #default="scope">
                    <el-tag v-if="scope.row.STATUSCODE && !isInferred(scope.row)"
                      :type="lifeTagType(scope.row.STATUSCODE)" size="small">
                      {{ dic.formatLIFECYCLE(scope.row.STATUSCODE) }}
                    </el-tag>
                    <el-tag v-else-if="isInferred(scope.row)" type="success" size="small" effect="plain">
                      正式(推定)
                    </el-tag>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column v-if="colVisible('POSITION')" label="岗位名称" min-width="160" show-overflow-tooltip
                  prop="POSITIONNAME" />
                <el-table-column v-if="colVisible('SERIES')" label="序列" min-width="100" show-overflow-tooltip>
                  <template #default="scope">
                    <span v-if="scope.row.SERIESNAME">{{ scope.row.SERIESNAME }}</span>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column v-if="colVisible('LEVEL')" label="职级" min-width="100" show-overflow-tooltip>
                  <template #default="scope">
                    <span v-if="scope.row.LEVELNAME">{{ scope.row.LEVELNAME }}</span>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column v-if="colVisible('DUTY')" label="职务" min-width="100" show-overflow-tooltip>
                  <template #default="scope">
                    <span v-if="scope.row.DUTYNAME">{{ scope.row.DUTYNAME }}</span>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column v-if="colVisible('ORGNAME')" sortable="custom" prop="ORGNAME" label="组织机构"
                  min-width="140" show-overflow-tooltip />
                <el-table-column v-if="colVisible('ENTRYDATE')" label="入职日期" min-width="110" prop="ENTRYDATE"
                  :formatter="dic.formatEntryDate" />
                <el-table-column v-if="colVisible('LOGINNAME')" sortable="custom" prop="LOGINNAME" label="登录名"
                  min-width="120" />
                <el-table-column v-if="colVisible('TYPE')" sortable="custom" prop="TYPE" :formatter="dic.formatTYPE"
                  label="权限类型" min-width="100" />
                <el-table-column v-if="colVisible('STATE')" sortable="custom" prop="STATE" :formatter="dic.formatSTATE"
                  label="可用状态" min-width="120" />
                <!--档案动态列（v0.14.1）：fieldkey 原值为行键，后端已翻字典/选项/机构名；不挂排序-->
                <el-table-column v-for="meta in selectedPfColumns" :key="meta.fieldkey" :label="meta.name"
                  :min-width="110" show-overflow-tooltip>
                  <template #default="scope">{{ renderPfCell(meta, scope.row) }}</template>
                </el-table-column>
                <!--操作：行内人事变动（按状态裁剪）+ 更新档案，免勾选直接对该人办理-->
                <el-table-column fixed="right" label="操作" width="80">
                  <template #default="scope">
                    <el-dropdown v-if="actionsForRow(scope.row).length > 0" trigger="click"
                      @command="(cmd: string) => rowAction(cmd, scope.row)">
                      <el-button link type="primary" size="small">
                        操作<el-icon class="el-icon--right"><arrow-down /></el-icon>
                      </el-button>
                      <template #dropdown>
                        <el-dropdown-menu>
                          <el-dropdown-item v-for="(a, idx) in actionsForRow(scope.row)" :key="a.cmd" :command="a.cmd"
                            :divided="a.divided === true && idx > 0">{{
                              a.label }}</el-dropdown-item>
                        </el-dropdown-menu>
                      </template>
                    </el-dropdown>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-main>
          <el-footer>
            <!--分页框-->
            <Data_page :remoteData="dataResult" />
          </el-footer>
        </el-container>
      </el-container>
    </el-main>
  </el-container>
  <!--高级筛选抽屉（查询/清除经 emit 回传完整状态，含岗位名称与档案动态条件回填）-->
  <Hremproster_form_query :page-state="filterState" :pf-meta="pfMetaFields" @query="onAdvQuery" @clear="onAdvClear" />
  <!--人事变动动作宿主（工具栏变动/详情窗推举共用；批量定岗与离职在本页均有工具栏入口）-->
  <Emp_action_hosts ref="actionHostsRef" :event-bus="eventBus" @changed="onActionsChanged" />
  <!--员工详情（姓名列点击）-->
  <User_detail_win ref="detailWinRef" />
  <!--员工档案编辑-->
  <Profile_edit_win ref="profileEditWinRef" />
  <!--合同维护弹窗（行操作"合同维护"，D9；面板内增删改不刷新本页列表）-->
  <Hrcontract_emp_win ref="contractWinRef" />
  <!--联系方式维护弹窗（行操作"联系方式"，v0.17.0；面板内增删改不刷新本页列表）-->
  <Contacts_emp_win ref="contactsWinRef" />
  <!--Excel 导入向导（模板下载/预检/确认/回执）-->
  <Emp_import_wizard ref="importWizardRef" @success="onImportSuccess" />
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import Data_column_setting, { type ColumnGroup } from '@/components/datas/data_column_setting.vue';
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
const rosterRoute = useRoute();//v0.18.0 F3 深链：URL 预选读取
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { provideEventBus } from '@/hook/useEventBus';
import { usePermission } from '@/hook/usePermission';
import tableUtils from '@/hook/farmTableUtils';
import farmConfig from '@/hook/farmConfig';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataRule } from '@/types/commons/DataRule';
import type { DataResult } from '@/types/commons/DataResult';
import Hremproster_form_query from './components/hremproster_form_query.vue';
import Emp_action_hosts from '@/views/back_console/hr/hremployment/components/emp_action_hosts.vue';
import User_detail_win from '@/views/system/localuser/components/user_detail_win.vue';
import Profile_edit_win from '@/views/system/empprofile/components/profile_edit_win.vue';
import Emp_import_wizard from './components/emp_import_wizard.vue';
import Hrcontract_emp_win from '../hrcontract/components/hrcontract_emp_win.vue';
import Contacts_emp_win from '@/views/system/localcontacts/components/contacts_emp_win.vue';
import dic from './utils/dictinarys';
import { STATUS_OPTIONS, type RosterRow, type ProfileFieldMeta, type PfFilterValue } from './utils/roster';
import { loadProfileFields } from './utils/rosterProfileFields';

/** 高级筛选回传状态（与抽屉 emit 载荷一致） */
interface AdvFilterState {
  statuses: string[];
  positionId: string; positionName: string;
  seriesId: string; levelId: string; dutyId: string;
  entryFrom: string; entryTo: string;
  /** 档案动态条件（fieldkey → 条件值；提交时翻译成 PF_ 规则） */
  pf: Record<string, PfFilterValue>;
}
//---------------------------------------------------------
const eventBus = provideEventBus();//事件总线（创建+provide+卸载自动清理）
const { hasPerm } = usePermission();
const tableRef = ref();//表格实例（列显隐变化后 doLayout 防 fixed 错位）
const detailWinRef = ref();//员工详情
const profileEditWinRef = ref();//档案编辑
const actionHostsRef = ref();//人事变动动作宿主
const multipleSelection = ref<RosterRow[]>([]);//勾选行（工具栏变动用）
const handleSelectionChange = (selection: RosterRow[]) => {
  multipleSelection.value = selection;
};
//pageSize 取系统参数「列表默认每页条数」（非法/未加载回退 10）
const dataResult: DataResult = reactive({ totalSize: 0, totalPage: 0, page: 1, pageSize: farmConfig.getDefaultPageSize() });//查询结果
//首查不带 pageSize，由 farm2Request.search 出口统一补系统默认值；切档/翻页事件会写回显式值
const dataQuery: DataQuery & { profileFields?: string[] } = reactive({ page: 1 });//查询参数（含动态档案列）
const loadingFlag = ref(true);//加载遮罩

//页面是各筛选条件的唯一持有者；每次查询由这些状态重建规则，避免事件载荷整体替换 rules 丢失条件
const keyword = ref('');//姓名|登录名
const orgId = ref('');//机构树选中（NONE/空=全部）
const statuses = ref<string[]>(['0', '1', '2']);//任职状态多选，缺省未入职+试用+正式
//高级筛选（岗位名仅用于抽屉回填显示）
const adv = reactive({
  positionId: '', positionName: '', seriesId: '', levelId: '', dutyId: '',
  entryFrom: '', entryTo: '',
  /** 档案动态条件（fieldkey → 条件值） */
  pf: {} as Record<string, PfFilterValue>,
});
//抽屉回填用状态（computed 保证打开时取到最新值）
const filterState = computed<AdvFilterState>(() => ({
  statuses: statuses.value,
  positionId: adv.positionId, positionName: adv.positionName,
  seriesId: adv.seriesId, levelId: adv.levelId, dutyId: adv.dutyId,
  entryFrom: adv.entryFrom, entryTo: adv.entryTo,
  pf: adv.pf,
}));

//------------- 档案动态字段 + 列设置（v0.14.1）-------------
/** 可成列/可筛的档案字段元数据（发布模板；加载失败静默降级为无动态列） */
const pfMetaFields = ref<ProfileFieldMeta[]>([]);
const pfMetaBykey = computed<Map<string, ProfileFieldMeta>>(() =>
  new Map(pfMetaFields.value.map(f => [f.fieldkey, f])));

//------------- 列设置（T8：data_column_setting 持久化显隐）-------------
/** 固定列结构版本：列清单有增删时 +1（×1000 偏移，与档案模板版本合成） */
const FIXED_COLUMNS_VERSION = 1;
/** 列设置版本 = 固定列结构×1000 + 档案模板版本（模板升级重置偏好：字段清单已变） */
const pfTemplateVersion = ref('0');
const columnConfigVersion = computed(() =>
  FIXED_COLUMNS_VERSION * 1000 + (Number(pfTemplateVersion.value) || 0));
/** 列设置分组：固定列（姓名/操作锁定不可隐藏）+ 档案字段组（元数据驱动） */
const columnGroups = computed<ColumnGroup[]>(() => {
  const groups: ColumnGroup[] = [{
    title: '固定列',
    columns: [
      { key: 'STATUS', label: '任职状态' },
      { key: 'POSITION', label: '岗位名称' },
      { key: 'SERIES', label: '序列' },
      { key: 'LEVEL', label: '职级' },
      { key: 'DUTY', label: '职务' },
      { key: 'ORGNAME', label: '组织机构' },
      { key: 'ENTRYDATE', label: '入职日期' },
      { key: 'LOGINNAME', label: '登录名' },
      { key: 'TYPE', label: '权限类型' },
      { key: 'STATE', label: '可用状态' },
    ],
  }];
  if (pfMetaFields.value.length) {
    groups.push({
      title: '档案字段',
      columns: pfMetaFields.value.map(f => ({ key: `PF_${f.fieldkey}`, label: f.name })),
    });
  }
  return groups;
});
/** 列设置组件回传的可见列 key 集合 */
const visibleColumns = ref<string[]>([]);
const colVisible = (key: string) => visibleColumns.value.includes(key);
/** 已勾选的动态列 fieldkey（档案列以 PF_<fieldkey> 参与列设置） */
const selectedProfileFields = computed(() =>
  visibleColumns.value
    .filter(k => k.startsWith('PF_'))
    .map(k => k.slice(3)));
/** 勾选中的动态列元数据（按元数据顺序渲染） */
const selectedPfColumns = computed<ProfileFieldMeta[]>(() =>
  pfMetaFields.value.filter(f => selectedProfileFields.value.includes(f.fieldkey)));

/** 列显隐变化：档案列选择变化需重查（profileFields 参数），固定列纯前端展示；重排防 fixed 错位 */
watch(visibleColumns, (keys, oldKeys) => {
  nextTick(() => tableRef.value?.doLayout());
  const pfChanged = keys.filter(k => k.startsWith('PF_')).join()
    !== (oldKeys || []).filter(k => k.startsWith('PF_')).join();
  if (pfChanged) {
    doDataQuery({ page: 1 });
  }
});

/** 动态列单元格显示：数组顿号连接、日期 yyyy-MM-dd、空值 —（翻译已在后端完成） */
const renderPfCell = (meta: ProfileFieldMeta, row: RosterRow): string => {
  const value = row[meta.fieldkey];
  if (value == null || value === '') return '—';
  if (Array.isArray(value)) return value.length ? value.join('、') : '—';
  if (meta.fieldtype === '4' || meta.fieldtype === '20') {
    const text = String(value);
    return text.length === 8
      ? `${text.slice(0, 4)}-${text.slice(4, 6)}-${text.slice(6, 8)}` : text;
  }
  return String(value);
};

const isInferred = (row: { STATUSINFERRED?: boolean | string }) =>
  row.STATUSINFERRED === true || String(row.STATUSINFERRED) === 'true';

/** el-tag 类型：试用 warning、正式 success、离职/退休 info */
const lifeTagType = (code: string): 'success' | 'warning' | 'info' => {
  if (code === '1') return 'warning';
  if (code === '2') return 'success';
  return 'info';
};

/** 把传入事件合并进页面筛选状态（不直接整体替换 rules） */
const mergeIncoming = (query?: DataQuery) => {
  if (!query) return;
  if (query.sorts) dataQuery.sorts = query.sorts;
  if (query.page) dataQuery.page = query.page;
  if (query.pageSize) { dataQuery.pageSize = query.pageSize; dataQuery.page = 1; }
  if (query.rules) {
    //仅当载荷携带岗位/序列/职级/日期维度时重置高级筛选（单独的 HR_STATUS 不冲掉维度条件）
    const dimKeys = ['POSITIONID', 'SERIESID', 'LEVELID', 'DUTYID', 'ENTRYDATE_FROM', 'ENTRYDATE_TO'];
    if (query.rules.some((r: DataRule) => dimKeys.includes(r.key))) {
      adv.positionId = ''; adv.positionName = ''; adv.seriesId = '';
      adv.levelId = ''; adv.dutyId = ''; adv.entryFrom = ''; adv.entryTo = '';
    }
    for (const rule of query.rules) {
      const value = rule.value == null ? '' : String(rule.value);
      if (rule.key === 'default') {
        keyword.value = value;
      } else if (rule.key === 'HR_STATUS') {
        const parsed = value.split(',').map(s => s.trim()).filter(s => VALID_STATUS.has(s));
        statuses.value = parsed.length ? parsed : ['0', '1', '2'];
      } else if (rule.key === 'POSITIONID') {
        adv.positionId = value;
      } else if (rule.key === 'SERIESID') {
        adv.seriesId = value;
      } else if (rule.key === 'LEVELID') {
        adv.levelId = value;
      } else if (rule.key === 'DUTYID') {
        adv.dutyId = value;
      } else if (rule.key === 'ENTRYDATE_FROM') {
        adv.entryFrom = value;
      } else if (rule.key === 'ENTRYDATE_TO') {
        adv.entryTo = value;
      }
    }
    //条件类事件回到第一页（翻页事件只带 page，不带 rules）
    dataQuery.page = query.page || 1;
  }
};

const VALID_STATUS = new Set(['0', '1', '2', '3', '4']);

/** 由页面状态重建完整规则集（ORGID/HR_STATUS/维度/PF_ 动态条件各自只增删自己的 key） */
const rebuildRules = () => {
  const rules: DataRule[] = [];
  if (keyword.value.trim()) rules.push({ key: 'default', value: keyword.value.trim(), compara: 'like' });
  if (orgId.value) rules.push({ key: 'ORGID', value: orgId.value, compara: '=' });
  //HR_STATUS 始终下发（多选逗号串，后端识别后翻译；缺省 0,1,2）
  rules.push({ key: 'HR_STATUS', value: statuses.value.join(','), compara: '=' });
  if (adv.positionId) rules.push({ key: 'POSITIONID', value: adv.positionId, compara: '=' });
  if (adv.seriesId) rules.push({ key: 'SERIESID', value: adv.seriesId, compara: '=' });
  if (adv.levelId) rules.push({ key: 'LEVELID', value: adv.levelId, compara: '=' });
  if (adv.dutyId) rules.push({ key: 'DUTYID', value: adv.dutyId, compara: '=' });
  if (adv.entryFrom) rules.push({ key: 'ENTRYDATE_FROM', value: adv.entryFrom, compara: '=' });
  if (adv.entryTo) rules.push({ key: 'ENTRYDATE_TO', value: adv.entryTo, compara: '=' });
  //档案动态条件：文本 like / 值类多选逗号串 / 数字与日期区间（fieldkey 元数据缺失的条目丢弃）
  for (const [fieldkey, value] of Object.entries(adv.pf)) {
    const meta = pfMetaBykey.value.get(fieldkey);
    if (!meta) continue;
    if (meta.fieldtype === '1' || meta.fieldtype === '2' || meta.fieldtype === '17') {
      if (value.text?.trim()) {
        rules.push({ key: `PF_${fieldkey}`, value: value.text.trim(), compara: 'like' });
      }
    } else if (meta.fieldtype === '3' || meta.fieldtype === '4' || meta.fieldtype === '20') {
      if (value.from) rules.push({ key: `PF_${fieldkey}_FROM`, value: value.from, compara: '=' });
      if (value.to) rules.push({ key: `PF_${fieldkey}_TO`, value: value.to, compara: '=' });
    } else if (value.values?.length) {
      rules.push({ key: `PF_${fieldkey}`, value: value.values.join(','), compara: '=' });
    }
  }
  dataQuery.rules = rules;
  //动态列随查询下发（fieldkey 清单；后端只富化清单内合法字段）
  dataQuery.profileFields = selectedProfileFields.value.length ? [...selectedProfileFields.value] : undefined;
};

/**
 * 员工管理分页查询--HTTP(POST)
 */
const doDataQuery = async (query?: DataQuery) => {
  mergeIncoming(query);
  rebuildRules();
  farm2Request.search('api/hremproster/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: Error) => { notice.byError(msg.message); });
};

/** 导入向导 */
const importWizardRef = ref<InstanceType<typeof Emp_import_wizard>>();
const contractWinRef = ref<InstanceType<typeof Hrcontract_emp_win>>();//合同维护弹窗（行操作）
const contactsWinRef = ref<InstanceType<typeof Contacts_emp_win>>();//联系方式维护弹窗（行操作）
const importClick = () => importWizardRef.value?.open();
const onImportSuccess = () => doDataQuery();

/** 按当前筛选口径导出员工名册（列由后端按发布模板生成，忽略前端列显隐） */
const exportClick = () => {
  farm2Request.downloadReport('api/hremproster/export',
    dataQuery, '员工列表.xlsx',
    () => { notice.bySuccess('报表导出中...'); },
    () => { notice.bySuccess('导出成功'); })
    .catch((msg: Error) => { notice.byError(msg.message); });
};

/** 快捷状态多选：清空回缺省 试用+正式，回第一页重查 */
const onStatusChange = (value: string[]) => {
  if (!value || value.length === 0) statuses.value = ['0', '1', '2'];
  doDataQuery({
    rules: [{ key: 'HR_STATUS', value: statuses.value.join(','), compara: '=' }],
    page: 1,
  });
};

/** 高级抽屉查询：回传完整状态（含岗位名与档案动态条件），维度规则按状态重建 */
const onAdvQuery = (state: AdvFilterState) => {
  statuses.value = state.statuses.length ? [...state.statuses] : ['0', '1', '2'];
  Object.assign(adv, {
    positionId: state.positionId, positionName: state.positionName,
    seriesId: state.seriesId, levelId: state.levelId, dutyId: state.dutyId,
    entryFrom: state.entryFrom, entryTo: state.entryTo,
    pf: state.pf || {},
  });
  doDataQuery({ page: 1 });
};

/** 高级抽屉清除：回缺省状态并清空全部维度（含档案动态条件） */
const onAdvClear = () => {
  statuses.value = ['0', '1', '2'];
  adv.positionId = ''; adv.positionName = ''; adv.seriesId = '';
  adv.levelId = ''; adv.dutyId = ''; adv.entryFrom = ''; adv.entryTo = '';
  adv.pf = {};
  doDataQuery({ page: 1 });
};

/** 机构树点选（根节点 NONE=全部机构） */
const chooseTreeNode = (row: { NAME: string; ID: string }) => {
  orgId.value = row.ID && row.ID !== 'NONE' ? row.ID : '';
  doDataQuery({ page: 1 });
};

/** 姓名点击：打开员工详情 */
const userDetailClick = (row: RosterRow) => {
  detailWinRef.value.openWin(row);
};

/** 更新档案 */
const profileEditClick = (row: RosterRow) => {
  profileEditWinRef.value.openWin({
    userkey: row.LOGINNAME, username: row.NAME, onSubmitted: () => { },
  });
};

/** 人事动作办理成功：刷新列表并重载详情窗（未打开时 reload 内部空转安全） */
const onActionsChanged = () => {
  doDataQuery();
  detailWinRef.value?.reload();
};

//------------- 工具栏：人事变动（与用户管理页同源同口径）-------------
/** 取唯一勾选行，否则提示（入职/转正/离职只对一人生效） */
const getSingleSelection = (): RosterRow | null => {
  if (multipleSelection.value.length !== 1) {
    notice.byError('请勾选且仅勾选一名员工');
    return null;
  }
  return multipleSelection.value[0];
};

/**
 * 行内变动项按当前任职状态裁剪（与用户管理页推举同一口径，状态由后端单点分类）：
 * 无状态码（未入职/推定补录）→ 入职；试用(1) → 转正、调岗、离职；
 * 正式(2) → 调岗、离职（推定无事件人员另给入职补录）；离职/退休(3/4) → 无（一期不开放返聘）。
 * 同时按权限点过滤。
 */
interface RowActionDef {
  cmd: 'onboard' | 'regularize' | 'transfer' | 'leave' | 'profile' | 'contract' | 'contacts';
  label: string;
  perms: string[];
  visible: (row: RosterRow) => boolean;
  /** 在该项上方显示分割线（动态过滤后若成为首项则不显示） */
  divided?: boolean;
}
const ROW_ACTION_DEFS: RowActionDef[] = [
  {
    cmd: 'onboard', label: '入职', perms: ['hrEmpLifecycle.onboard'],
    visible: (r) => !r.STATUSCODE
  },
  {
    cmd: 'regularize', label: '转正', perms: ['hrEmpLifecycle.regularize'],
    visible: (r) => r.STATUSCODE === '1'
  },
  {
    cmd: 'transfer', label: '定岗/调岗', perms: ['hrEmpPosition.assign', 'hrEmpPosition.transfer'],
    visible: (r) => r.STATUSCODE === '1' || r.STATUSCODE === '2' || isInferred(r)
  },
  {
    cmd: 'leave', label: '离职/退休', perms: ['hrEmpLifecycle.leave'],
    visible: (r) => r.STATUSCODE === '1' || r.STATUSCODE === '2'
  },
  {
    cmd: 'profile', label: '更新档案', perms: ['hrEmpProfile.edit'], visible: () => true, divided: true
  },
  { cmd: 'contract', label: '合同维护', perms: ['hrEmpContract.query'], visible: () => true },
  { cmd: 'contacts', label: '联系方式', perms: ['localContacts.query'], visible: () => true },
];
/** 当前行可办理的动作（状态 + 权限双重过滤；任一权限命中即可见） */
const actionsForRow = (row: RosterRow): RowActionDef[] =>
  ROW_ACTION_DEFS.filter(a => a.visible(row) && a.perms.some(p => hasPerm(p)));

/** 行内操作：直接对该行办理（免勾选） */
const rowAction = (cmd: string, row: RosterRow) => {
  if (cmd === 'onboard') actionHostsRef.value.openOnboard(row);
  else if (cmd === 'regularize') actionHostsRef.value.openRegularize(row);
  else if (cmd === 'transfer') actionHostsRef.value.openPosition(row);
  else if (cmd === 'leave') actionHostsRef.value.openLeave(row);
  else if (cmd === 'profile') profileEditClick(row);
  else if (cmd === 'contract') contractWinRef.value?.openWin({ loginname: row.LOGINNAME, name: row.NAME });
  else if (cmd === 'contacts') contactsWinRef.value?.openWin({ loginname: row.LOGINNAME, name: row.NAME });
};

/** 入职办理 */
const onboardClick = () => {
  const row = getSingleSelection();
  if (row) actionHostsRef.value.openOnboard(row);
};

/** 转正办理 */
const regularizeClick = () => {
  const row = getSingleSelection();
  if (row) actionHostsRef.value.openRegularize(row);
};

/** 离职/退休办理 */
const leaveClick = () => {
  const row = getSingleSelection();
  if (row) actionHostsRef.value.openLeave(row);
};

/** 定岗/调岗：单人开定岗窗；多人走批量弹窗（hasMain 按行内主岗即时判定） */
const assignTransferClick = () => {
  const selection = multipleSelection.value;
  if (selection.length === 0) {
    notice.byError('请先勾选要定岗/调岗的员工');
    return;
  }
  if (selection.length === 1) {
    actionHostsRef.value.openPosition(selection[0]);
    return;
  }
  actionHostsRef.value.batchAssign(
    selection.map(s => ({ userkey: s.LOGINNAME, username: s.NAME, hasMain: !!s.POSITIONID })),
  );
};

//---------------------------------------------------------
onMounted(() => {
  //v0.18.0 F3 深链：URL 预选筛选（HR_STATUS/ORGID/SERIESID，消息/门户直达已过滤列表）；
  //写在首次查询前自然生效；参数保留不清——刷新保持筛选，清除走页面重置按钮
  const q = rosterRoute.query;
  if (typeof q.HR_STATUS === 'string' && q.HR_STATUS) {
    //非法状态码按合法集过滤（与事件载荷入口 mergeIncoming 同口径；全非法保持缺省）
    const picked = q.HR_STATUS.split(',').map(s => s.trim()).filter(s => VALID_STATUS.has(s));
    if (picked.length) {
      statuses.value = picked;
    }
  }
  if (typeof q.ORGID === 'string' && q.ORGID) {
    orgId.value = q.ORGID;
  }
  if (typeof q.SERIESID === 'string' && q.SERIESID) {
    adv.seriesId = q.SERIESID;
  }
  doDataQuery();
  //档案字段元数据（动态列/动态筛选用；失败静默降级——无动态列但固定功能不受影响）
  loadProfileFields().then(meta => {
    pfMetaFields.value = meta.fields || [];
    pfTemplateVersion.value = String(meta.version || '0');
  })
    .catch(() => { });
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string; ID: string });
  });
  //查询框清除按钮：重置全部筛选后重查（抽屉表单自身也监听同一事件清表单）
  eventBus.on(PageEvent.query_form_clear, () => {
    keyword.value = '';
    orgId.value = '';
    onAdvClear();
  });
});
</script>
<style scoped>
/*状态选择随搜索框一起浮右（搜索框 .farm2-data-querys-operators 为 float:right，
  DOM 在前贴最右，本选择器浮在其左侧相邻）*/
.status-select {
  width: 180px;
  float: right;
  margin-right: 10px;
  margin-bottom: 20px;
}

/*操作列：dropdown 触发钮与普通链接按钮基线对齐（el-icon 会撑高触发钮）*/
.row-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

/*disabled 按钮外层 span：el-tooltip 直接包裹 disabled 按钮不触发悬浮，必须有中间元素承接事件*/
.disabled-btn-wrap {
  display: inline-block;
  margin-left: 8px;
}
</style>
<style scoped>
.aside_left_tree {
  height: 100%;
  padding-left: 20px;
  padding-bottom: 55px;
}

.aside_left_tree :deep(.farm2-tree) {
  height: 100%;
}
</style>
