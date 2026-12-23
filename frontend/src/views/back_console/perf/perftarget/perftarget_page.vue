<template>
  <!--最大化时移出带 transform 的框架容器，fixed 才能真正相对浏览器视口；停用时先退出避免游离层残留-->
  <Teleport to="body" :disabled="!maximized">
  <el-container class="target-page-shell" :class="{ 'is-maximized': maximized }">
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-container>
          <el-header :class="{ 'target-map-header': viewMode === 'map' }">
            <!--普通查询条件（关键字=名称模糊，平铺模式生效）-->
            <!--视图切换开关（最左）：双文案同显，激活侧高亮（开=目标地图 / 关=树表格）-->

            <Data_querys v-if="viewMode === 'table'" placeholder="目标名称" :isShowQueryPlus="false">
            </Data_querys>
            <!--筛选下拉贴着检索框（合同台账页同款：Data_querys 同级、float:right 序列）-->
            <template v-if="viewMode === 'table'">
            <el-select v-model="filterLevel" placeholder="层级" clearable class="filter-select" style="width: 100px"
              @change="doDataQuery()">
              <el-option label="企业" value="1" />
              <el-option label="部门" value="2" />
              <el-option label="岗位" value="3" />
              <el-option label="个人" value="4" />
            </el-select>
            <el-select v-model="filterTags" multiple collapse-tags collapse-tags-tooltip :max-collapse-tags="1"
              placeholder="标签" clearable class="filter-select" style="width: 160px" @change="doDataQuery()">
              <el-option v-for="t in tagOptions" :key="t.TAGKEY" :label="t.NAME" :value="t.TAGKEY">
                <span class="tag-dot" :style="{ backgroundColor: dic.tagColor(t.COLOR) }"></span>{{ t.NAME }}
              </el-option>
            </el-select>
            </template>
            <div class="farm2-data-buttons-operators" :class="{ 'target-map-toolbar': viewMode === 'map' }">
              <!--视图切换分段器（三态单控件，与工具栏按钮同高）-->
              <!--视图开关：关=树表格（维护）/开=目标地图（关系图，含对齐连线）-->
              <el-switch style="margin-bottom: 20px;" v-model="viewMode" active-value="map" inactive-value="table"
                active-text="目标地图" inactive-text="树表格" class="view-switch" />
              <el-button v-if="hasPerm('perfTarget.add') && viewMode === 'table'" icon="Plus" type="primary"
                @click="openCreatForm" plain>新建目标</el-button>
              <el-button v-if="hasPerm('perfTarget.move') && viewMode === 'table'" icon="Rank" type="primary"
                @click="moveClick" plain>移动</el-button>
              <el-button v-if="hasPerm('perfTarget.del') && viewMode === 'table'" icon="Delete" type="danger"
                @click="datasDeleteClick" plain>删除</el-button>
              <el-button v-if="hasPerm('perfTarget.info') && viewMode === 'table'" icon="Clock" type="primary"
                @click="auditClick" plain>变更历史</el-button>
              <!--地图筛选：与切换开关同一排，靠右（原地图内部工具条上移，省一行纵向空间）-->
              <template v-if="viewMode === 'map'">
                <div class="map-search-shell map-filter-ctl">
                <el-autocomplete ref="mapSearchRef" v-model="mapSearchKeyword" :fetch-suggestions="queryTargetSuggestions"
                  value-key="value" placeholder="搜索目标名称" clearable class="map-filter-ctl map-search"
                  popper-class="target-map-search-popper" @select="onSearchSelect">
                  <template #suffix>
                    <el-tooltip v-if="searchMatchTotal > 20" content="匹配较多，仅列出前 20 条，请继续输入缩小范围">
                      <span class="map-search-total">{{ searchMatchTotal }}</span>
                    </el-tooltip>
                  </template>
                  <template #default="{ item }">
                    <div class="target-search-item">
                      <div class="target-search-main">
                        <span class="target-search-name">{{ item.row.NAME }}</span>
                        <span class="target-search-meta">{{ TGTLEVEL_MAP[item.row.TGTLEVEL] || '—' }}<template
                            v-if="item.row.BINDNAME"> · {{ item.row.BINDNAME }}</template></span>
                      </div>
                      <div class="target-search-actions">
                        <el-link type="primary" underline="never" @mousedown.prevent.stop
                          @click.prevent.stop="onSuggestionLocate(item)">定位</el-link>
                        <el-link type="primary" underline="never" @mousedown.prevent.stop
                          @click.prevent.stop="onSuggestionFocus(item)">聚焦</el-link>
                      </div>
                    </div>
                  </template>
                </el-autocomplete>
                </div>
                <template v-if="!mapFocusActive">
                  <el-select v-model="mapFilterTags" multiple collapse-tags collapse-tags-tooltip
                    :max-collapse-tags="1" placeholder="标签" clearable class="map-filter-ctl" style="width: 160px">
                    <el-option v-for="t in tagOptions" :key="t.TAGKEY" :label="t.NAME" :value="t.TAGKEY">
                      <span class="tag-dot" :style="{ backgroundColor: dic.tagColor(t.COLOR) }"></span>{{ t.NAME }}
                    </el-option>
                  </el-select>
                  <el-select v-model="mapFilterLevel" placeholder="层级" clearable class="map-filter-ctl"
                    style="width: 100px">
                    <el-option label="企业" value="1" />
                    <el-option label="部门" value="2" />
                    <el-option label="岗位" value="3" />
                    <el-option label="个人" value="4" />
                  </el-select>
                </template>
                <template v-else>
                  <el-button icon="Back" type="primary" plain class="map-filter-ctl"
                    @click="exitMapFocus">返回全图</el-button>
                  <el-tag class="map-filter-ctl map-focus-tag" effect="plain" :title="mapFocusTargetName">
                    聚焦：{{ mapFocusTargetName }}
                  </el-tag>
                </template>
                <el-switch v-model="mapShowAlign" active-text="对齐线" class="map-filter-ctl" />
                <el-button icon="Refresh" type="primary" plain class="map-filter-ctl"
                  @click="graphRef?.reload()">刷新</el-button>
              </template>
              <el-button v-if="hasPerm('perfTtag.query')" icon="PriceTag" type="primary"
                @click="ttagWinRef?.openWin()" plain>标签管理</el-button>
            </div>
          </el-header>
          <el-main v-if="viewMode === 'table'">
            <!--全幅目标树表格：筛选/关键字激活时切平铺列表模式（命中节点脱离祖先链平铺）-->
            <div class="farm2-data-table">
              <el-table ref="tableRef" v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                row-key="ID" :lazy="!isFlat" :load="loadNode"
                :tree-props="{ children: 'children', hasChildren: 'hasChildren', checkStrictly: true }"
                :highlight-current-row="true" class="table" @current-change="(row: PerfTargetRow) => currentRow = row"
                @selection-change="(rows: PerfTargetRow[]) => selectionRows = rows">
                <el-table-column fixed="left" type="selection" width="48" />
                <el-table-column fixed="left"  label="目标名称" min-width="440" show-overflow-tooltip>
                  <template #default="scope">
                    <span class="name-link"
                      :class="['lv-' + scope.row.TGTLEVEL, { 'row-disabled': scope.row.STATE !== '1' }]"
                      @click="dataViewClick(scope.row)">{{ scope.row.NAME }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="层级" width="80">
                  <template #default="scope">
                    <el-tag size="small" effect="plain"
                      :color="dic.levelColor(scope.row.TGTLEVEL) + '1A'"
                      :style="{ color: dic.levelColor(scope.row.TGTLEVEL), borderColor: dic.levelColor(scope.row.TGTLEVEL) }">
                      {{ TGTLEVEL_MAP[scope.row.TGTLEVEL] }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="BINDNAME" label="绑定对象" min-width="110" show-overflow-tooltip>
                  <template #default="scope">{{ scope.row.BINDNAME || '—' }}</template>
                </el-table-column>
                <el-table-column label="标签" min-width="150">
                  <template #default="scope">
                    <el-tag v-for="tk in splitTags(scope.row.TAGS)" :key="tk.key" size="small" effect="plain"
                      class="row-tag"
                      :style="{ color: tk.color, borderColor: tk.color, backgroundColor: tk.color + '1A' }">
                      {{ tk.name }}
                    </el-tag>
                    <span v-if="splitTags(scope.row.TAGS).length === 0">—</span>
                  </template>
                </el-table-column>
                <el-table-column label="截至日期" width="100">
                  <template #default="scope">
                    {{ scope.row.ENDDATE ? dic.formatDate8(scope.row.ENDDATE) : '—' }}
                  </template>
                </el-table-column>
                <el-table-column prop="VERSION" label="版本" width="64">
                  <template #default="scope">v{{ scope.row.VERSION }}</template>
                </el-table-column>
                <el-table-column label="指标" width="72">
                  <template #default="scope">
                    <el-button v-if="hasPerm('perfIndicator.query')" link type="primary"
                      @click="openIndicators(scope.row)">
                      {{ scope.row.INDICATORCOUNT ?? 0 }}
                    </el-button>
                    <span v-else>{{ scope.row.INDICATORCOUNT ?? 0 }}</span>
                  </template>
                </el-table-column>
                <el-table-column fixed="right" label="操作" width="220">
                  <template #default="scope">
                    <el-button v-if="hasPerm('perfTarget.add')" link type="primary"
                      @click="openCreatChild(scope.row)">添加</el-button>
                    <el-button v-if="hasPerm('perfTarget.edit')" link type="success"
                      @click="dataEditClick(scope.row)">编辑</el-button>
                    <el-button v-if="hasPerm('perfTalign.query')" link type="warning"
                      @click="alignWinRef?.openWin(scope.row)">对齐</el-button>
                    <el-button v-if="hasPerm('perfIndicator.query')" link type="primary"
                      @click="openIndicators(scope.row)">指标</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-main>
          <el-main v-else>
            <!--目标地图：graph 系列自算分层，树形边+承接虚线+协同曲线（对齐关系在图上可见）；选中节点后工具栏操作经 node-action 上抛复用本页逻辑-->
            <Perftarget_graph ref="graphRef" :tagOptions="tagOptions" :filter-tags="mapFilterTags"
              :filter-level="mapFilterLevel" :show-align="mapShowAlign"
              @node-action="onGraphNodeAction" @relation-loaded="onRelationLoaded"
              @focus-change="onMapFocusChange">
              <template #floating-tools>
                <el-tooltip content="全部展开：显示当前范围内的所有下级分支" placement="bottom" :show-after="300">
                  <el-button icon="Expand" type="primary" plain size="small"
                    @click="runMapViewCommand('expandAll')">展开</el-button>
                </el-tooltip>
                <el-tooltip v-if="!mapFocusActive" content="全部收起：仅保留全图根层目标" placement="bottom"
                  :show-after="300">
                  <el-button icon="Fold" type="primary" plain size="small"
                    @click="runMapViewCommand('collapseAll')">收起</el-button>
                </el-tooltip>
                <el-tooltip content="适应屏幕：将当前可见目标调整到画布内" placement="bottom" :show-after="300">
                  <el-button icon="Aim" type="primary" plain size="small"
                    @click="runMapViewCommand('fit')">适应</el-button>
                </el-tooltip>
                <el-tooltip content="回到总览：重置当前视角，不退出局部聚焦" placement="bottom" :show-after="300">
                  <el-button icon="Position" type="primary" plain size="small"
                    @click="runMapViewCommand('overview')">总览</el-button>
                </el-tooltip>
                <el-tooltip content="缩小地图" placement="bottom" :show-after="300">
                  <el-button icon="ZoomOut" type="primary" plain size="small"
                    @click="runMapViewCommand('zoomOut')">缩小</el-button>
                </el-tooltip>
                <el-tooltip content="放大地图" placement="bottom" :show-after="300">
                  <el-button icon="ZoomIn" type="primary" plain size="small"
                    @click="runMapViewCommand('zoomIn')">放大</el-button>
                </el-tooltip>
                <el-tooltip :content="maximized ? '退出页面全屏' : '页面全屏：铺满当前浏览器工作区'"
                  placement="bottom" :show-after="300">
                  <el-button icon="FullScreen" type="primary" plain size="small"
                    @click="toggleMaximized">{{ maximized ? '退出' : '全屏' }}</el-button>
                </el-tooltip>
              </template>
            </Perftarget_graph>
          </el-main>
          <el-footer v-if="viewMode === 'table'">
            <!--分页框（平铺模式分页；树模式根层分页）-->
            <Data_page :remoteData="dataResult" />
          </el-footer>
        </el-container>
      </el-container>
    </el-main>
  </el-container>
  <!--创建/编辑/查看目标抽屉-->
  <Perftarget_form_data></Perftarget_form_data>
  <!--变更历史抽屉-->
  <Perftarget_audit_win ref="auditWinRef" />
  <!--目标对齐维护弹窗-->
  <Perftarget_align_win ref="alignWinRef" />
  <!--标签管理弹窗-->
  <Perfttag_win ref="ttagWinRef" />
  <!--绑定指标抽屉（R15/F6a.2：树表格与地图三触点共用）-->
  <Perftarget_indicators_win ref="indicatorsWinRef" @changed="onIndicatorsChanged" />
  <!--移动目标：选择新父节点（含虚拟顶点"顶级目标"，可选移到顶层）-->
  <Perftarget_choose ref="moveChooseRef" :excludeId="moveExcludeId" :showRoot="true"
    :choosehandle="moveChooseHandle" />
  </Teleport>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//目标管理（P1-F2）：四级目标树全幅树表格 + 标签/形态/层级筛选（平铺模式）+ 版本留痕
import { computed, nextTick, onActivated, onBeforeUnmount, onDeactivated, onMounted, reactive, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import Data_page from '@/components/datas/data_page.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import QueryUtils from '@/hook/farmQueryUtils';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import Perftarget_form_data from './components/perftarget_form_data.vue';
import Perftarget_audit_win from './components/perftarget_audit_win.vue';
import Perftarget_align_win from './components/perftarget_align_win.vue';
import Perftarget_graph from './components/perftarget_graph.vue';
import Perftarget_choose from './components/perftarget_choose.vue';
import Perfttag_win from './components/perfttag_win.vue';
import Perftarget_indicators_win from './components/perftarget_indicators_win.vue';
import dic, { TGTLEVEL_MAP } from './utils/dictinarys';
import mittKeys from './utils/mittKeys';
import type { PerfTargetRow } from './utils/perftarget';
import type { PerfTtagRow } from './utils/perfttag';
import type { PerfTargetRelationRow } from './utils/perftargetGraphModel';

const { hasPerm } = usePermission();
//页面总线=provideEventBus 返回值（emit 用它；inject 取的是祖先总线，同组件 provide 的值 inject 拿不到）
const eventBus = provideEventBus();

const loadingFlag = ref(false);
/**视图模式：table=树表格 / map=目标地图；初始值只读一次全局参数，手动切换不反写 */
const systemConfig = useSystemConfigStore();
const readDefaultTargetView = (): 'table' | 'map' =>
  systemConfig.dic.get('farm2.config.perf.target.default.view') === 'map' ? 'map' : 'table';
const viewMode = ref<'table' | 'map'>(readDefaultTargetView());
const dataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery = reactive<DataQuery>({});
const currentRow = ref<PerfTargetRow | null>(null);
/**表格实例（局部刷新走 store.updateKeyChildren/lazyTreeNodeMap） */
const tableRef = ref();
const auditWinRef = ref();
const alignWinRef = ref();
const graphRef = ref<InstanceType<typeof Perftarget_graph>>();
const ttagWinRef = ref();
const moveChooseRef = ref();
const indicatorsWinRef = ref();
/**地图筛选状态（控件在顶部工具区，状态由页面持有下发给地图组件）*/
const mapFilterTags = ref<string[]>([]);
const mapFilterLevel = ref('');
const mapShowAlign = ref(true);

interface TargetSuggestion {
  value: string;
  id: string;
  row: PerfTargetRelationRow;
}
type MapViewCommand = 'expandAll' | 'collapseAll' | 'fit' | 'overview' | 'zoomIn' | 'zoomOut';

const mapSearchKeyword = ref('');
const mapSearchRef = ref<{ close: () => void }>();
const mapSearchRows = ref<PerfTargetRelationRow[]>([]);
const searchMatchTotal = ref(0);
const mapFocusActive = ref(false);
const mapFocusTargetName = ref('');
const maximized = ref(false);
let bodyOverflowBefore = '';

const queryTargetSuggestions = (keyword: string, callback: (items: TargetSuggestion[]) => void) => {
  const normalized = keyword.trim().toLowerCase();
  if (!normalized) {
    searchMatchTotal.value = 0;
    callback([]);
    return;
  }
  const matched = mapSearchRows.value
    .filter((row) => row.NAME.toLowerCase().includes(normalized))
    .sort((a, b) => {
      const aStarts = a.NAME.toLowerCase().startsWith(normalized) ? 0 : 1;
      const bStarts = b.NAME.toLowerCase().startsWith(normalized) ? 0 : 1;
      return aStarts - bStarts;
    });
  searchMatchTotal.value = matched.length;
  callback(matched.slice(0, 20).map((row) => ({ value: row.NAME, id: row.ID, row })));
};

const onRelationLoaded = (rows: PerfTargetRelationRow[]) => {
  mapSearchRows.value = rows;
  searchMatchTotal.value = 0;
};

/**由地图按实际可见范围判断是否被筛选挡住；不命中筛选但仍作为祖先展示的节点不应误清条件 */
const locateSearchTarget = async (item: TargetSuggestion) => {
  mapSearchRef.value?.close();
  mapSearchKeyword.value = item.row.NAME;
  await nextTick();
  const result = graphRef.value?.locateTarget(item.id);
  if (result !== 'filtered' || mapFocusActive.value) return;
  mapFilterTags.value = [];
  mapFilterLevel.value = '';
  ElMessage({ type: 'info', message: '已清除地图筛选，以显示定位目标' });
  await nextTick();
  graphRef.value?.locateTarget(item.id);
};
const onSearchSelect = (item: TargetSuggestion) => locateSearchTarget(item);
const onSuggestionLocate = (item: TargetSuggestion) => locateSearchTarget(item);
const onSuggestionFocus = (item: TargetSuggestion) => {
  mapSearchRef.value?.close();
  mapSearchKeyword.value = item.row.NAME;
  graphRef.value?.focusTarget(item.id);
};
const onMapFocusChange = (payload: { active: boolean; targetName: string }) => {
  mapFocusActive.value = payload.active;
  mapFocusTargetName.value = payload.targetName;
};
const exitMapFocus = () => graphRef.value?.exitFocus();

const runMapViewCommand = (command: MapViewCommand) => {
  switch (command) {
    case 'expandAll': graphRef.value?.expandAll(); break;
    case 'collapseAll': graphRef.value?.collapseAll(); break;
    case 'fit': graphRef.value?.fitView(); break;
    case 'overview': graphRef.value?.resetOverview(); break;
    case 'zoomIn': graphRef.value?.zoomIn(); break;
    case 'zoomOut': graphRef.value?.zoomOut(); break;
  }
};

const toggleMaximized = () => {
  maximized.value = !maximized.value;
};
watch(maximized, (value) => {
  if (value) {
    bodyOverflowBefore = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
  } else {
    document.body.style.overflow = bodyOverflowBefore;
  }
  nextTick(() => requestAnimationFrame(() => graphRef.value?.resizeView()));
});
watch(viewMode, (mode) => {
  if (mode === 'map') return;
  mapFocusActive.value = false;
  mapFocusTargetName.value = '';
  mapSearchKeyword.value = '';
  if (maximized.value) maximized.value = false;
});
/**复选行（批量移动/删除的数据源；tree-props.checkStrictly=true=勾选父子互不级联，勾谁算谁——
   select-on-indeterminate 管的是全选框半选语义，不是级联开关，此前用错被实测打脸） */
const selectionRows = ref<PerfTargetRow[]>([]);
/**批量移动的排除根（多选时排除各自子树由后端 moveTreeNode 按序保护） */
const moveExcludeId = ref('');

//---------------- 筛选（任一激活即平铺模式） ----------------
const filterTags = ref<string[]>([]);
const filterLevel = ref('');
const keyword = ref('');
const isFlat = computed(() =>
  filterTags.value.length > 0 || !!filterLevel.value || !!keyword.value.trim());

const tagOptions = ref<PerfTtagRow[]>([]);
const tagMap = computed(() => {
  const map: Record<string, { name: string; color: string }> = {};
  for (const t of tagOptions.value) {
    map[t.TAGKEY] = { name: t.NAME, color: dic.tagColor(t.COLOR) };
  }
  return map;
});

/**行标签展示（含已禁用标签灰显：不在启用选项中的 key 用灰色） */
const splitTags = (tags: string): Array<{ key: string; name: string; color: string }> => {
  if (!tags) return [];
  return tags.split(',').filter(Boolean).map((key) => {
    const hit = tagMap.value[key];
    return hit
      ? { key, name: hit.name, color: hit.color }
      : { key, name: key, color: '#A8ABB2' };
  });
};

//---------------- 查询 ----------------
const doDataQuery = (query?: DataQuery) => {
  if (query && 'value' in query) {
    keyword.value = String((query as { value?: string }).value || '');
  }
  //刷新即清掉高亮行（防残留：视觉无选中但 currentRow 仍是旧行）
  currentRow.value = null;
  loadingFlag.value = true;
  const request: DataQuery & { value?: string } = { ...dataQuery, ...query };
  if (isFlat.value) {
    //平铺模式：STATE<>'9' 规则触发后端跳过"只列根层"；标签 OR 过滤由后端 transform
    const rules = [{ key: 'STATE', value: '9', compara: '<>' }];
    if (filterTags.value.length > 0) {
      rules.push({ key: 'TAGS', value: filterTags.value.join(','), compara: '=' });
    }
    if (filterLevel.value) {
      rules.push({ key: 'TGTLEVEL', value: filterLevel.value, compara: '=' });
    }
    request.rules = rules;
    request.value = keyword.value.trim();
  } else {
    delete request.rules;
    request.value = '';
  }
  return farm2Request.search('api/perftarget/query', request, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

/**按 ID 找行（懒加载树的深层行不在 row.children 链上，而在 store.lazyTreeNodeMap 里——两路都查） */
const findRow = (id: string): PerfTargetRow | null => {
  const roots = (dataResult.data || []) as unknown as PerfTargetRow[];
  const hit = roots.find((r) => r.ID === id);
  if (hit) return hit;
  const map = tableRef.value?.store?.states?.lazyTreeNodeMap?.value || {};
  for (const key of Object.keys(map)) {
    const row = (map[key] as PerfTargetRow[]).find((r) => r.ID === id);
    if (row) return row;
  }
  return null;
};

/**
 * 重取某行的子节点并刷新 store（EP 懒加载树渲染自 lazyTreeNodeMap，不是 row.children——
 * 官方出口 updateKeyChildren(key, rows) 替换该 key 的子节点数组并触发树结构重算）；
 * 同步修正 hasChildren（箭头=normalizedLazyNode 按行字段实时计算，赋值即生效）
 */
const reloadChildrenOf = async (row: PerfTargetRow) => {
  try {
    const result = await farm2Request.search('api/perftarget/query', {
      page: 1, pageSize: 500,
      rules: [{ key: 'PARENTID', value: row.ID, compara: '=' }],
    });
    const fresh = (result.data || []) as unknown as PerfTargetRow[];
    tableRef.value?.store?.updateKeyChildren?.(row.ID, fresh);
    row.hasChildren = fresh.length > 0;
  } catch (msg) {
    notice.byError((msg as Error).message);
  }
};

/**
 * 结构变更后的外科手术式局部刷新（不重挂载、不丢展开）：
 * 只重取受影响父节点的子节点就地打补丁——新建目标就地出现、父行箭头即时正确；
 * 影响根层或找不到行时退化为根层刷新（EP 懒加载 store 按 row-key 维护展开，不丢状态）
 */
const refreshAfterChange = async (parentids: string[]) => {
  if (isFlat.value) {
    doDataQuery();
    return;
  }
  const uniq = [...new Set(parentids)];
  for (const pid of uniq) {
    if (pid === 'NONE') {
      await doDataQuery();
      continue;
    }
    const row = findRow(pid);
    if (!row) {
      await doDataQuery();
      continue;
    }
    await reloadChildrenOf(row);
  }
};

/**懒加载子节点（树模式） */
const loadNode = (tree: PerfTargetRow, _treeNode: unknown, resolve: (data: PerfTargetRow[]) => void) => {
  farm2Request.search('api/perftarget/query', {
    page: 1, pageSize: 500,
    rules: [{ key: 'PARENTID', value: tree.ID, compara: '=' }],
  })
    .then((result: DataResult) => { resolve((result.data || []) as unknown as PerfTargetRow[]); })
    .catch((msg: Error) => { notice.byError(msg.message); resolve([]); });
};

//---------------- 表单/操作 ----------------
const openCreatForm = () => {
  //父节点=恰好勾选一行时该行，否则顶层（未勾选/多选都建在顶层）
  const parent = selectionRows.value.length === 1 ? selectionRows.value[0] : null;
  eventBus?.emit(PageEvent.data_form_open, {
    isOpen: true,
    type: <FormParam>{
      type: getCreatType(),
      data: parent
        ? { parentid: parent.ID, parentname: parent.NAME }
        : { parentid: 'NONE', parentname: '顶级目标' },
    },
  });
};

/**目标地图选中虚拟总根：在顶层新建一级目标*/
const openCreatRoot = () => {
  eventBus?.emit(PageEvent.data_form_open, {
    isOpen: true,
    type: <FormParam>{
      type: getCreatType(),
      data: { parentid: 'NONE', parentname: '顶级目标' },
    },
  });
};

const openCreatChild = (row: PerfTargetRow) => {
  eventBus?.emit(PageEvent.data_form_open, {
    isOpen: true,
    type: <FormParam>{
      type: getCreatType(),
      data: { parentid: row.ID, parentname: row.NAME },
    },
  });
};

const dataEditClick = (row: PerfTargetRow) => {
  eventBus?.emit(PageEvent.data_form_open, {
    isOpen: true,
    type: <FormParam>{ type: getUpdateType(), id: row.ID, data: { bindname: row.BINDNAME || '' } },
  });
};

const dataViewClick = (row: PerfTargetRow) => {
  eventBus?.emit(PageEvent.data_form_open, {
    isOpen: true,
    type: <FormParam>{ type: getViewType(), id: row.ID, data: { bindname: row.BINDNAME || '' } },
  });
};

/**批量删除（复选驱动；逐个执行，遇"有子目标/被指标绑定"保护中止，已删不回滚） */
const datasDeleteClick = () => {
  const ids = selectionRows.value.map((row) => row.ID);
  if (ids.length === 0) {
    notice.byError('请先勾选要删除的目标');
    return;
  }
  ElMessageBox.confirm('确认删除选定的 ' + ids.length + ' 个目标？',
    '确认', { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => {
      const parentids = selectionRows.value.map((row) => row.PARENTID || 'NONE');
      farm2Request.submit('api/perftarget/batch', RequestTypeEnum.delete, loadingFlag, ids)
        .then(() => {
          notice.bySuccess('已删除');
          //清复选：局部刷新不换数据，已删行的勾选会残留成"幽灵"（再次批量操作带上旧 id 报"目标不存在"）
          tableRef.value?.clearSelection();
          refreshAfterChange(parentids);
        })
        .catch((msg: Error) => {
          notice.byError(msg.message);
          tableRef.value?.clearSelection();
          refreshAfterChange(parentids);
        });
    }).catch(() => { });
};

//---------------- 目标地图：选中节点动作（复用树表格同款逻辑） ----------------
const onGraphNodeAction = (payload: { action: string; node: {
  ID: string; NAME: string; PARENTID?: string; TGTLEVEL?: string; BINDNAME?: string;
} }) => {
  const row = payload.node as unknown as PerfTargetRow;
  switch (payload.action) {
    //虚拟总根"目标"选中：明确建在顶层（不受树表格遗留勾选影响）
    case 'add-root': openCreatRoot(); break;
    case 'add': openCreatChild(row); break;
    case 'edit': dataEditClick(row); break;
    case 'move': graphMoveClick(row); break;
    case 'align': alignWinRef.value?.openWin(row); break;
    case 'indicators': openIndicators(row); break;
    case 'audit': auditWinRef.value?.openWin({ ID: row.ID, NAME: row.NAME }); break;
    case 'delete': graphDeleteClick(row); break;
  }
};

/**地图单节点删除（同 batch 保护：有子目标/被指标绑定后端拒绝；成功后树表+图双刷新）*/
const graphDeleteClick = (row: PerfTargetRow) => {
  ElMessageBox.confirm('确认删除目标「' + row.NAME + '」？',
    '确认', { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => {
      farm2Request.submit('api/perftarget/batch', RequestTypeEnum.delete, loadingFlag, [row.ID])
        .then(() => {
          notice.bySuccess('已删除');
          refreshAfterChange([row.PARENTID || 'NONE']);
          graphRef.value?.reload();
        })
        .catch((msg: Error) => {
          notice.byError(msg.message);
          graphRef.value?.reload();
        });
    }).catch(() => { });
};

/**变更历史（当前高亮行驱动；不做禁用态，未选时点按提示——全站按钮惯例） */
const auditClick = () => {
  if (!currentRow.value) {
    notice.byError('请先点击选择一个目标');
    return;
  }
  auditWinRef.value?.openWin({ ID: currentRow.value.ID, NAME: currentRow.value.NAME });
};

//---------------- 绑定指标抽屉（R15/F6a.2） ----------------
const openIndicators = (row: { ID: string; NAME: string }) => {
  indicatorsWinRef.value?.openWin(row);
};

/**抽屉内新建/编辑/解绑后：刷受影响目标行的计数（编辑改绑时新旧两目标都刷；根层刷根、
   深层刷父层，平铺态 doDataQuery 保留筛选）+ 重画地图 */
const onIndicatorsChanged = (targetIds: string[]) => {
  let needRootRefresh = false;
  for (const id of [...new Set(targetIds)]) {
    const row = findRow(id);
    if (!row || row.PARENTID === 'NONE') {
      needRootRefresh = true;
      continue;
    }
    const parent = findRow(row.PARENTID);
    if (parent) {
      reloadChildrenOf(parent);
    } else {
      needRootRefresh = true;
    }
  }
  if (needRootRefresh) doDataQuery();
  graphRef.value?.reload();
};

//---------------- 移动（树表复选多选 / 地图选中单选，逐个移入同一新父节点） ----------------
//本次移动的行（树表 moveClick 或地图 graphMoveClick 设定，moveChooseHandle 消费）
const moveRows = ref<PerfTargetRow[]>([]);
const moveClick = () => {
  if (selectionRows.value.length === 0) {
    notice.byError('请先勾选要移动的目标');
    return;
  }
  moveRows.value = [...selectionRows.value];
  //单选时选择弹窗排除自身子树；多选不排除（后端按序移动+防移入自身子孙保护）
  moveExcludeId.value = moveRows.value.length === 1 ? moveRows.value[0].ID : '';
  moveChooseRef.value?.openWin(true);
};

/**目标地图选中单个节点移动（排除自身子树）*/
const graphMoveClick = (row: PerfTargetRow) => {
  moveRows.value = [row];
  moveExcludeId.value = row.ID;
  moveChooseRef.value?.openWin(true);
};

const moveChooseHandle = (target: { ID: string; NAME: string }) => {
  const ids = moveRows.value.map((row) => row.ID);
  if (ids.length === 0) return;
  farm2Request.submit('api/perftarget/move', RequestTypeEnum.post, loadingFlag,
    { ids, id: target.ID })
    .then(() => {
      notice.bySuccess('已移动 ' + ids.length + ' 个目标至「' + target.NAME + '」下');
      //局部刷新=旧父节点们 + 新父节点；清复选防幽灵残留；地图同步重载
      const parentids = moveRows.value.map((row) => row.PARENTID || 'NONE');
      parentids.push(target.ID);
      tableRef.value?.clearSelection();
      refreshAfterChange(parentids);
      graphRef.value?.reload();
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 标签选项 ----------------
const loadTagOptions = () => {
  farm2Request.search('api/perfttag/query', {
    page: 1, pageSize: 200,
    rules: [{ key: 'STATE', value: '1', compara: '=' }],
    sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }],
  })
    .then((result: DataResult) => { tagOptions.value = (result.data || []) as unknown as PerfTtagRow[]; })
    .catch((msg: Error) => notice.byError(msg.message));
};

//后台页签走 keep-alive：重新进入菜单也算一次进入，按当前全局参数重置默认视图
onActivated(() => {
  const defaultView = readDefaultTargetView();
  viewMode.value = defaultView;
  mapSearchKeyword.value = '';
  searchMatchTotal.value = 0;
  if (defaultView === 'map') {
    //同为 map 时组件不会因赋值重建，显式清掉旧聚焦/折叠/选中并恢复真实画布尺寸
    nextTick(() => requestAnimationFrame(() => {
      graphRef.value?.resetSession();
      graphRef.value?.resizeView();
    }));
  }
});
onDeactivated(() => {
  mapSearchRef.value?.close();
  //缓存页切走不会执行卸载，必须主动退出最大化、解除 body 锁并收回 Teleport 内容
  if (maximized.value) maximized.value = false;
});

onBeforeUnmount(() => {
  if (maximized.value) document.body.style.overflow = bodyOverflowBefore;
});

onMounted(() => {
  loadTagOptions();
  doDataQuery();
  eventBus?.on(PageEvent.data_do_query, (query) => doDataQuery(query as DataQuery));
  eventBus?.on(mittKeys.target_saved, (payload) => {
    const p = payload as { mode: string; parentid?: string };
    refreshAfterChange([p?.parentid || 'NONE']);
    //地图可能正开着：同步重拉（组件不在地图视图时 ref 为空，空安全）
    graphRef.value?.reload();
  });
  //对齐弹窗增删关系后重画地图关系线
  eventBus?.on(mittKeys.talign_changed, () => graphRef.value?.reload());
});
</script>
<style scoped>
/*名称链接：inline 元素，截断交给 .cell 自己管（show-overflow-tooltip 列的 .cell 是 nowrap，
  inline-block/inline-flex 包装会在其中塌缩成纯省略号——headless Chrome 最小复现实证）*/
.name-link {
  color: var(--el-color-primary);
  cursor: pointer;
}

.name-link:hover {
  text-decoration: underline;
}

/*层级名色（同层级色签色板：企业蓝/部门绿/岗位紫/个人青，增强树表层次感）*/
.lv-1 {
  color: #4379c6;
}

.lv-2 {
  color: #4fbe87;
}

.lv-3 {
  color: #7E6BC4;
}

.lv-4 {
  color: #3FA7D6;
}

/*禁用目标：灰字+删除线（同对齐弹窗禁用对端样式语言），不再单设状态列*/
.row-disabled {
  color: var(--el-text-color-secondary);
  text-decoration: line-through;
}

.filter-select {
  float: right;
  margin-right: 10px;
}

/*视图切换开关（最左）：与工具栏按钮同高*/
.view-switch {
  --el-switch-on-color: var(--el-color-primary);
  height: 32px;
  margin-right: 12px;
  vertical-align: middle;
}

/*地图筛选控件：在右浮动的 operators 容器内与切换开关同排，垂直对齐*/
.map-filter-ctl {
  margin-bottom: 20px;
  margin-right: 10px;
}

.view-switch :deep(.el-switch__inner) {
  min-width: 64px;
}


.tag-dot {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  margin-right: 6px;
  vertical-align: middle;
}

.row-tag {
  margin-right: 4px;
}

.target-map-header {
  height: auto;
  min-height: 60px;
}

.map-search-total {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  cursor: help;
}

.map-focus-tag {
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/*页面内最大化，不调浏览器原生全屏，避免 teleport 到 body 的维护弹窗被隔在 Fullscreen 元素之外 */
.target-page-shell.is-maximized {
  position: fixed;
  inset: 0;
  z-index: 1000;
  height: 100vh;
  min-height: 0;
  overflow: hidden;
  background: var(--el-skc-theme-body-back-c);
}

.target-page-shell.is-maximized :deep(.el-main),
.target-page-shell.is-maximized :deep(.el-container) {
  min-height: 0;
}
</style>

<!--搜索建议弹层及 autocomplete 内部结构需要唯一样式锚点；浮动视图工具已在画布内，不使用弹层 -->
<style>
/*el-autocomplete 经 ElTooltip 渲染且 inheritAttrs=false：类名会转发，但父组件 scopeId 不可靠。
  用本页唯一工具条类名锚定，不对其他 el-autocomplete/el-input 产生影响。*/
.target-map-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
}

.target-map-toolbar > .map-filter-ctl {
  flex: none;
  margin-right: 10px;
  margin-bottom: 20px;
}

.target-map-toolbar > .map-search-shell {
  flex: 0 0 280px;
  width: 280px;
  max-width: 280px;
}

.target-map-toolbar > .map-search-shell > .el-autocomplete,
.target-map-toolbar > .map-search-shell .el-input {
  width: 100%;
}

.target-map-search-popper .target-search-item {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 360px;
  padding: 4px 0;
}

.target-map-search-popper .target-search-main {
  flex: 1;
  min-width: 0;
}

.target-map-search-popper .target-search-name {
  display: block;
  overflow: hidden;
  color: var(--el-text-color-primary);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.target-map-search-popper .target-search-meta {
  display: block;
  margin-top: 2px;
  overflow: hidden;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.target-map-search-popper .target-search-actions {
  display: flex;
  flex: none;
  gap: 12px;
}
</style>
