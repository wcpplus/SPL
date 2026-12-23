<template>
  <!--挂接指标选择大抽屉（P2-F4a，蓝本 hrposition_choose_win）：左指标分类树+右指标列表（仅启用）。
      流转（P2-31）：行内"选择"单选直进配置抽屉；勾选多选按默认配置（权重空/人工/无目标值）批量建行；
      已挂接到本组的指标置灰（勾选列 selectable+行内钮 disabled+原因 tooltip）。-->
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="1000px">
    <!--无头抽屉补显式关闭出口（F6-2 遗留 UX：原先仅能 ESC/点遮罩关闭）；挂接后窗口保持打开，支持连续分批挂接。
        .title 为蓝底通栏，× 放在栏内右侧，不得用外层 flex 包裹（会把通栏挤成内容宽蓝块）-->
    <div class="title gitem-choose-title" style="margin-bottom: 10px;">
      <span>挂接指标到「{{ groupName }}」</span>
      <el-button link class="gitem-close-btn" title="关闭（ESC）" @click="isOpenWin = false">
        <el-icon size="18"><Close /></el-icon>
      </el-button>
    </div>
    <el-container style="height: calc(100vh - 76px);background-color: var(--el-farms-win-bg-color);">
      <el-main>
        <el-container>
          <el-aside width="280px" style="padding-left: 20px;">
            <!--指标分类树（点节点过滤右侧列表；INDICATORCOUNT=分类直属指标数）-->
            <Data_tree :isShowCtrl="false" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
              :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/perfitype/tree"
              countField="INDICATORCOUNT" :expandDepth="2"></Data_tree>
          </el-aside>
          <el-container>
            <el-header>
              <Data_querys placeholder="名称|标识" :isShowQueryPlus="false">
              </Data_querys>
              <div class="farm2-data-buttons-operators">
                <el-button type="primary" plain :disabled="choosableSelection.length === 0"
                  :loading="batchSaving" @click="attachRows">
                  <el-icon>
                    <Plus />
                  </el-icon>批量挂接（{{ choosableSelection.length }}）
                </el-button>
              </div>
            </el-header>
            <el-main>
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                  @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                  @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column fixed="left" type="selection" width="55"
                    :selectable="(row: IndicatorRow) => !isAttached(row)" />
                  <el-table-column sortable="custom" prop="NAME" label="指标名称" min-width="200">
                    <template #default="scope">
                      <!--名称可点=预览指标定义（行式录入原型+定义信息；名称列无 tooltip 不踩塌缩坑）-->
                      <el-link type="primary" :underline="'never'"
                        @click="previewIndicator(scope.row)">{{ scope.row.NAME }}</el-link>
                    </template>
                  </el-table-column>
                  <el-table-column prop="INDKEY" label="标识" min-width="140" show-overflow-tooltip />
                  <el-table-column prop="TAGS" label="标签" min-width="120" show-overflow-tooltip />
                  <el-table-column fixed="right" label="操作" width="100">
                    <template #default="scope">
                      <el-tooltip v-if="isAttached(scope.row)" content="已挂接到本组，请勿重复挂接"
                        placement="left" effect="light">
                        <span>
                          <el-button link type="info" icon="Check" disabled>已挂接</el-button>
                        </span>
                      </el-tooltip>
                      <el-button v-else link type="primary" icon="View" @click="chooseClick(scope.row)">
                        选择
                      </el-button>
                    </template>
                  </el-table-column>
                </el-table>
              </div>
            </el-main>
            <el-footer>
              <Data_page :remoteData="dataResult" />
            </el-footer>
          </el-container>
        </el-container>
      </el-main>
    </el-container>
    <!--指标预览（行式录入原型+定义信息；点指标名称打开，叠在本抽屉上）-->
    <Perfindicator_preview_win ref="previewRef" />
  </el-drawer>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//挂接指标选择抽屉（P2-F4a）：单选直配（emit pick 由父开配置抽屉）+多选批量挂（本组件内顺序调 POST
///api/perfgitem 默认配置建行，完成后 emit attached 由父局部刷新）。
//已挂接置灰=新增能力（蓝本无），依据父组件传入的 existingIndids。
import Data_querys from '@/components/datas/data_querys.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import { ElMessage, ElMessageBox } from 'element-plus';
import { provideEventBus } from '@/hook/useEventBus';
import Perfindicator_preview_win from '../../perfindicator/components/perfindicator_preview_win.vue';
import type { IndicatorDetail } from '../../perfindicator/utils/perfindicator';

interface IndicatorRow {
  ID: string;
  NAME: string;
  INDKEY: string;
  TAGS: string | null;
}

const props = defineProps({
  /**本组已挂接的指标 ID（置灰依据）*/
  existingIndids: { type: Array as () => string[], default: () => [] },
});

const emit = defineEmits<{
  /**单选直配：父组件开配置抽屉（新建态预填该指标）*/
  (e: 'pick', row: IndicatorRow): void;
  /**批量挂接完成：父组件局部刷新本组挂接*/
  (e: 'attached'): void;
}>();

const eventBus = provideEventBus();//事件总线（创建+provide+卸载自动清理）
const isOpenWin = ref(false);
const groupId = ref('');
const groupName = ref('');
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(true);
const batchSaving = ref(false);
const multipleSelection = ref<IndicatorRow[]>([]);
const handleSelectionChange = (selection: IndicatorRow[]) => {
  multipleSelection.value = selection;
};

const attachedSet = computed(() => new Set(props.existingIndids));
const isAttached = (row: IndicatorRow) => attachedSet.value.has(row.ID);
/**可挂接的勾选项（已挂接行被 selectable 挡住，双保险再过滤一次）*/
const choosableSelection = computed(() => multipleSelection.value.filter((r) => !isAttached(r)));

/**后台检索查询（仅启用指标；TYPEID=左树选中分类，直属归属不累计子孙）*/
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  QueryUtils.initRule(dataQuery, 'STATE', '1', '=');
  farm2Request.search('api/perfindicator/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
}

/**分类树节点选择（虚拟根/空=全部；规则类查询会冲掉 rules，TYPEID 每次重注）*/
const chooseTreeNode = (row: { NAME: string, ID: string }) => {
  if (dataQuery.rules) {
    QueryUtils.removeRuleByKey(dataQuery.rules, 'TYPEID');
  }
  if (row.ID && row.ID !== 'NONE') {
    QueryUtils.initRule(dataQuery, 'TYPEID', row.ID, '=');
  }
  doDataQuery();
}

/**行内单选：直进配置抽屉（本抽屉不关，叠在配置抽屉下，配置完回得来）*/
const chooseClick = (row: IndicatorRow) => {
  emit('pick', row);
}

/**点指标名称：拉详情开预览窗（行式录入原型+定义信息；预览不离开本抽屉）*/
const previewRef = ref<InstanceType<typeof Perfindicator_preview_win>>();
const previewIndicator = (row: IndicatorRow) => {
  farm2Request.submit('api/perfindicator/' + row.ID, RequestTypeEnum.get, undefined)
    .then((resp) => {
      const d = (resp as { data: IndicatorDetail }).data;
      previewRef.value?.openWin({
        name: d.name, indkey: d.indkey, content: d.content,
        scoreformula: d.scoreformula, values: d.values,
      });
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

/**勾选多选：按默认配置（权重空/人工/无目标值）逐条建行；单条失败即中止并报错*/
const attachRows = async () => {
  const rows = choosableSelection.value;
  if (rows.length <= 0) {
    ElMessage.info('请至少勾选一个未挂接的指标');
    return;
  }
  try {
    await ElMessageBox.confirm(
      `确认批量挂接所选 ${rows.length} 个指标？`,
      '批量挂接', { type: 'warning', confirmButtonText: '开始挂接' });
  } catch {
    return;
  }
  batchSaving.value = true;
  let done = 0;
  try {
    for (const row of rows) {
      await farm2Request.submit('api/perfgitem', RequestTypeEnum.post, undefined, {
        groupid: groupId.value,
        indid: row.ID,
        dynamicadd: '0',
        valuemode: '1',
      });
      done++;
    }
    notice.bySuccess(`已挂接 ${done} 个指标，请逐条配置权重与目标值`);
    emit('attached');
  } catch (msg) {
    notice.byError(`已挂接 ${done} 个后中止：${(msg as Error).message}`);
    if (done > 0) { emit('attached'); }
  } finally {
    batchSaving.value = false;
  }
}

/**打开/关闭窗口（openWin(true, 评价组ID, 评价组名)）*/
const openWin = (isOpen: boolean, gid?: string, gname?: string) => {
  if (isOpen) {
    groupId.value = gid || '';
    groupName.value = gname || '';
    doDataQuery();
  }
  isOpenWin.value = isOpen;
};
defineExpose({
  openWin
});
onMounted(() => {
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string, ID: string });
  });
});
onBeforeUnmount(() => {
  eventBus.all.clear();
})
</script>
<style scoped>
/* 规范：维护弹窗容器 padding 清零由 farm2-data-form 体系承担，本组件无附加样式 */
/* .title 蓝条自带 display:flex/align-items:center；补右内边距，× 推到最右且呈白色 */
.gitem-choose-title {
  padding-right: 12px;
}
.gitem-choose-title .gitem-close-btn {
  margin-left: auto;
  color: #ffffff;
  font-size: 18px;
}
.gitem-choose-title .gitem-close-btn:hover {
  color: rgba(255, 255, 255, 0.85);
}
</style>
