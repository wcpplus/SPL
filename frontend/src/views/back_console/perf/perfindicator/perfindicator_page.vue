<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" >
          <!--指标分类树（F5；交互蓝本=流程管理页流程分类）；指标数徽标=perf_itype_rel 直属计数-->
          <Data_tree :isShowCtrl="false" :treeReloadMittKey="TREE_RELOAD_KEY" :chooseNodeMittKey="TREE_CHOOSE_KEY"
            loadTreeUrl="api/perfitype/tree" countField="INDICATORCOUNT">
            <template #header-actions>
              <el-button v-if="hasPerm('perfItype.add')" size="small" icon="Plus" round
                @click="ctgAdd">添加</el-button>
            </template>
            <template #node-actions="{ data }">
              <el-popover
                v-if="data.ID !== 'NONE' && data.ID !== UNCATEGORIZED_ID && (hasPerm('perfItype.edit') || hasPerm('perfItype.del') || hasPerm('perfItype.move'))"
                trigger="click" placement="bottom" :width="120">
                <template #reference>
                  <el-button size="small" icon="MoreFilled" circle link @click.stop />
                </template>
                <div class="ctg-op-pop">
                  <el-button v-if="hasPerm('perfItype.edit')" type="primary" size="small" round style="width: 100%;"
                    @click="ctgEdit(data)">修改分类</el-button>
                  <el-button v-if="hasPerm('perfItype.move')" type="warning" size="small" round style="width: 100%;"
                    @click="ctgMove(data)">移动分类</el-button>
                  <el-button v-if="hasPerm('perfItype.del')" type="danger" size="small" round style="width: 100%;"
                    @click="ctgDel(data)">删除分类</el-button>
                </div>
              </el-popover>
            </template>
          </Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <!--关键字查询（default 映射 NAME/INDKEY）。R23 多值后值型筛选取消（值在 perf_ivalue），
                需要时按后端 VALUETYPE EXISTS 改写口径恢复高级查询-->
            <Data_querys placeholder="标识|名称" :isShowQueryPlus="false"></Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="hasPerm('perfIndicator.add')" type="primary" icon="Plus" plain
                @click="indAdd">新建指标</el-button>
              <el-button v-if="hasPerm('perfIndicator.add')" type="primary" icon="DocumentCopy" plain
                :disabled="multipleSelection.length === 0" @click="indBatchCopy">
                批量复制{{ multipleSelection.length > 0 ? `（${multipleSelection.length}）` : '' }}
              </el-button>
              <el-button v-if="hasPerm('perfIndicator.edit')" type="warning" icon="CollectionTag" plain
                :disabled="multipleSelection.length === 0" @click="indBatchItype">
                批量分类{{ multipleSelection.length > 0 ? `（${multipleSelection.length}）` : '' }}
              </el-button>
              <el-button v-if="hasPerm('perfIndicator.del')" type="danger" icon="Delete" plain
                @click="indBatchDelete">删除</el-button>
            </div>
          </el-header>
          <el-main>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column fixed="left" label="指标名称" min-width="360" show-overflow-tooltip>
                  <template #default="scope">
                    <!--名称点击=评价人视角控件预览（tooltip 列内可点文本用 inline span，防 nowrap 塌缩）-->
                    <span class="ind-preview" @click="indPreview(scope.row)">{{ scope.row.NAME }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="BINDNAME" label="绑定目标" min-width="200">
                  <template #default="scope">
                    <span v-if="scope.row.BINDNAME"
                      :class="hasPerm('perfTarget.info') ? 'bind-target' : 'bind-target is-static'"
                      @click="hasPerm('perfTarget.info') && targetInfoRef?.openWin(scope.row.TARGETID)">
                      <i class="bind-dot" :style="{ backgroundColor: targetDic.levelColor(scope.row.BINDLEVEL) }"></i>
                      <span class="bind-name">{{ scope.row.BINDNAME }}</span>
                    </span>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <!--方案引用：0 灰色不可点；>0 蓝色链接开引用方案抽屉（数字按方案去重，与删除拦截的"处数"口径不同）-->
                <el-table-column label="方案引用" width="100" align="center">
                  <template #default="scope">
                    <span v-if="(scope.row.REFCOUNT ?? 0) > 0" class="ref-link"
                      @click="openRefWin(scope.row)">{{ scope.row.REFCOUNT }}</span>
                    <span v-else class="ref-zero">0</span>
                  </template>
                </el-table-column>
                <el-table-column label="创建时间" width="110">
                  <template #default="scope">{{ dic.formatDate14(scope.row.CTIME) }}</template>
                </el-table-column>
                <el-table-column prop="INDKEY" label="指标标识" min-width="150"
                  show-overflow-tooltip />
                <el-table-column fixed="right" label="操作" width="170">
                  <template #default="scope">
                    <el-button v-if="hasPerm('perfIndicator.edit')" link type="primary" size="small"
                      @click="indEdit(scope.row)">编辑</el-button>
                    <el-button v-if="hasPerm('perfIndicator.add')" link type="primary" size="small"
                      @click="indCopy(scope.row)">复制</el-button>
                    <el-button v-if="hasPerm('perfIndicator.del')" link type="danger" size="small"
                      @click="indDelete(scope.row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-main>
          <el-footer>
            <!--筛选条件变化时 key 递增强制回第 1 页（Data_page 页码是纯本地态）-->
            <Data_page :key="pageKey" :remoteData="dataResult" />
          </el-footer>
        </el-container>
      </el-container>
    </el-main>
    <!--指标 新建/编辑抽屉-->
    <Perfindicator_form_data ref="indFormRef" @saved="onIndSaved" />
    <!--指标分类 新建/编辑窗口-->
    <Perfitype_form_win ref="formWinRef" @saved="onItypeSaved" />
    <!--移动分类：选择目标父分类（内嵌分类树）-->
    <el-dialog v-model="moveDialogVisible" :title="'移动分类「' + movingNode.NAME + '」到'" width="300"
      :append-to-body="true">
      <Data_tree :isShowCtrl="false" loadTreeUrl="api/perfitype/tree" :treeReloadMittKey="TREE_RELOAD_KEY"
        :chooseNodeMittKey="MOVE_CHOOSE_KEY"></Data_tree>
    </el-dialog>
    <!--目标信息公共只读窗（点列表绑定目标名打开）-->
    <Perftarget_info_win ref="targetInfoRef" />
    <!--评价人视角控件预览（点指标名称打开）-->
    <Perfindicator_preview_win ref="previewRef" />
    <!--指标复制：读详情换新名/新标识/选分类后走新建接口-->
    <Perfindicator_copy_win ref="copyWinRef" @saved="onIndSaved" />
    <!--批量复制：勾选指标只选目标分类，串行复制-->
    <Perfindicator_batch_copy_win ref="batchCopyWinRef" @saved="onIndSaved" />
    <!--批量分类：勾选指标选模式（追加/替换）+目标分类，单事务整体写入-->
    <Perfindicator_batch_itype_win ref="batchItypeWinRef" @saved="onBatchTypesSaved" />
    <!--方案引用：点列表引用数字打开，展示引用该指标的考核方案清单-->
    <Perfindicator_refproject_win ref="refprojectWinRef" />
  </el-container>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//指标管理（P1-F6a）：左指标分类树（点击经 rel 多对多过滤，虚拟根=全部）+ 右侧指标列表五件套
import { onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import mitt from 'mitt';
import { ElMessageBox } from 'element-plus';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import QueryUtils from '@/hook/farmQueryUtils';
import { PageEvent } from '@/types/commons/PageEvent';
import { usePermission } from '@/hook/usePermission';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import type { DataRule } from '@/types/commons/DataRule';
import dic from './utils/dictinarys';
import targetDic from '../perftarget/utils/dictinarys';
import Perftarget_info_win from '../perftarget/components/perftarget_info_win.vue';
import { UNCATEGORIZED_ID, type IndicatorCreateOpts, type IndicatorDetail, type IndicatorRow }
  from './utils/perfindicator';
import Perfindicator_form_data from './components/perfindicator_form_data.vue';
import Perfindicator_preview_win from './components/perfindicator_preview_win.vue';
import Perfindicator_copy_win from './components/perfindicator_copy_win.vue';
import Perfindicator_batch_copy_win from './components/perfindicator_batch_copy_win.vue';
import Perfindicator_batch_itype_win from './components/perfindicator_batch_itype_win.vue';
import Perfindicator_refproject_win from './components/perfindicator_refproject_win.vue';
import Perfitype_form_win from './components/perfitype_form_win.vue';

const TREE_CHOOSE_KEY = 'perfindicator_ctg_choose';
const TREE_RELOAD_KEY = 'perfindicator_ctg_reload';
const MOVE_CHOOSE_KEY = 'perfindicator_ctg_move_choose';

const eventBus = mitt();
provide('eventBus', eventBus);
const { hasPerm } = usePermission();

//---------------- 右侧指标列表 ----------------
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(false);
const multipleSelection = ref<IndicatorRow[]>([]);
/**Data_page 重挂载 key（筛选条件变化时递增，页码视觉回到第 1 页） */
const pageKey = ref(0);
const indFormRef = ref<InstanceType<typeof Perfindicator_form_data>>();
/**目标信息只读窗（绑定目标名点击） */
const targetInfoRef = ref<InstanceType<typeof Perftarget_info_win>>();
/**评价人视角控件预览窗（指标名称点击） */
const previewRef = ref<InstanceType<typeof Perfindicator_preview_win>>();
/**指标复制窗 */
const copyWinRef = ref<InstanceType<typeof Perfindicator_copy_win>>();
/**指标批量复制窗 */
const batchCopyWinRef = ref<InstanceType<typeof Perfindicator_batch_copy_win>>();
/**指标批量分类窗 */
const batchItypeWinRef = ref<InstanceType<typeof Perfindicator_batch_itype_win>>();
/**方案引用清单窗 */
const refprojectWinRef = ref<InstanceType<typeof Perfindicator_refproject_win>>();
const openRefWin = (row: IndicatorRow) => refprojectWinRef.value?.openWin(row);

const handleSelectionChange = (selection: IndicatorRow[]) => { multipleSelection.value = selection; };

/**
 * 列表查询：合并条件后重注 TYPEID（左树选中分类，虚拟根/空=全部）。
 * 规则类查询（关键字/高级查询/点树）会冲掉 dataQuery.rules，故 TYPEID 不能只在点树时塞一次。
 */
const doDataQuery = (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  //规则类查询会整体替换 rules，TYPEID 每次按当前选中分类重注（不能只在点树时塞一次）
  const rules = ((dataQuery.rules ?? []) as DataRule[]).filter((r) => r.key !== 'TYPEID');
  if (currentCtg.ID && currentCtg.ID !== 'NONE') {
    rules.push({ key: 'TYPEID', value: currentCtg.ID, compara: '=' });
  }
  dataQuery.rules = rules;
  farm2Request.search('api/perfindicator/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => Object.assign(dataResult, remoteResult))
    .catch((msg: Error) => notice.byError(msg.message));
};

/**规则类查询（非翻页）：回第 1 页并重挂载分页器 */
const doFilterQuery = (query?: DataQuery) => {
  dataQuery.page = 1;
  pageKey.value++;
  doDataQuery(query);
};

/**新建：左树选中具体分类时预勾归属（虚拟根/未分类虚拟节点=不带入，用户可在抽屉里增删） */
const indAdd = () => {
  const opts: IndicatorCreateOpts = {};
  if (currentCtg.ID && currentCtg.ID !== 'NONE' && currentCtg.ID !== UNCATEGORIZED_ID) {
    opts.typeIds = [currentCtg.ID];
  }
  indFormRef.value?.openCreate(opts);
};
const indEdit = (row: IndicatorRow) => indFormRef.value?.openEdit(row.ID);
/**复制：弹窗内自行拉详情/下一标识/分类树，完成后 onIndSaved 刷新列表与分类徽标 */
const indCopy = (row: IndicatorRow) => copyWinRef.value?.openWin(row);
/**批量复制：只选目标分类；左树正选中真实分类时预勾它（未分类虚拟节点不预勾） */
const indBatchCopy = () => {
  if (multipleSelection.value.length === 0) { notice.byError('请先勾选要复制的指标'); return; }
  const preset = currentCtg.ID && currentCtg.ID !== 'NONE' && currentCtg.ID !== UNCATEGORIZED_ID
    ? [currentCtg.ID] : [];
  batchCopyWinRef.value?.openWin(multipleSelection.value, preset);
};
/**批量分类：勾选指标进弹窗，追加/替换模式在窗内选择 */
const indBatchItype = () => {
  if (multipleSelection.value.length === 0) { notice.byError('请先勾选要设置分类的指标'); return; }
  batchItypeWinRef.value?.openWin(multipleSelection.value);
};
/**批量分类后：多个分类与未分类徽标都可能变化，列表刷新+整树重建 */
const onBatchTypesSaved = () => {
  doDataQuery();
  eventBus.emit(TREE_RELOAD_KEY, 'ALL');
};
/**控件预览：列表行只含主字段，指标值定义走 GET 详情（预览行需要值集合） */
const indPreview = (row: IndicatorRow) => {
  farm2Request.submit('api/perfindicator/' + row.ID, RequestTypeEnum.get)
    .then((resp: DataResponse) => {
      const d = resp.data as IndicatorDetail;
      previewRef.value?.openWin({
        name: d.name, indkey: d.indkey,
        content: d.content ?? '',
        scoreformula: d.scoreformula ?? '',
        values: (d.values || []).map((x) => ({
          valuekey: x.valuekey, name: x.name, valuetype: x.valuetype,
          minval: x.minval ?? null, maxval: x.maxval ?? null,
          scale: x.valuetype === '3' ? (x.scale ?? 2) : null, unit: x.unit ?? '',
          options: x.options ?? null, exnames: x.exnames ?? null,
          isrequired: x.isrequired ?? '0', inputtip: x.inputtip ?? null,
          validlen: x.validlen ?? null,
        })),
      });
    })
    .catch((msg: Error) => notice.byError(msg.message));
};
const onIndSaved = () => {
  doDataQuery();
  eventBus.emit(TREE_RELOAD_KEY);//分类指标数徽标变化
};
const indDelete = (row: IndicatorRow) => {
  const tip = row.BINDNAME
    ? `删除指标「${row.NAME}」？它当前绑定目标「${row.BINDNAME}」，其分类归属与全部指标值将一并删除`
    : `删除指标「${row.NAME}」？其分类归属与全部指标值将一并删除`;
  ElMessageBox.confirm(tip, '确认', { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => doIndDelete([row.ID]))
    .catch(() => { });
};
const indBatchDelete = () => {
  const ids = multipleSelection.value.map((r) => r.ID);
  if (ids.length === 0) { notice.byError('请先勾选要删除的指标'); return; }
  ElMessageBox.confirm(`当前选定 ${ids.length} 条指标，确认删除？分类归属与全部指标值将一并删除`, '确认',
    { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => doIndDelete(ids))
    .catch(() => { });
};
const doIndDelete = (ids: string[]) => {
  farm2Request.submit('api/perfindicator/batch', RequestTypeEnum.delete, loadingFlag, ids)
    .then(() => {
      doDataQuery();
      eventBus.emit(TREE_RELOAD_KEY);
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 左侧分类树（F5 维护功能） ----------------
const currentCtg = reactive<{ ID: string; NAME: string }>({ ID: '', NAME: '' });
const moveDialogVisible = ref(false);
const movingNode = reactive({ ID: '', NAME: '' });
const formWinRef = ref<InstanceType<typeof Perfitype_form_win>>();

const ctgAdd = () => {
  //「未分类」是虚拟节点不能当父级，在它上头点添加=根级新建
  if (currentCtg.ID === UNCATEGORIZED_ID) {
    formWinRef.value?.openCreate({ ID: 'NONE', NAME: '指标分类' });
    return;
  }
  formWinRef.value?.openCreate(currentCtg.ID ? currentCtg : { ID: 'NONE', NAME: '指标分类' });
};
const ctgEdit = (node: { ID: string; NAME: string }) => formWinRef.value?.openEdit(node);
const onItypeSaved = () => eventBus.emit(TREE_RELOAD_KEY);
const ctgMove = (node: { ID: string; NAME: string }) => {
  movingNode.ID = node.ID;
  movingNode.NAME = node.NAME;
  moveDialogVisible.value = true;
};
const moveTreeChooseNode = (row: { ID: string; NAME: string }) => {
  //移动目标树同样含「未分类」虚拟节点，不能当父级，前端先拦（后端亦有不存在兜底）
  if (row.ID === UNCATEGORIZED_ID) {
    notice.byError('「未分类」是虚拟节点，不能作为分类的父级');
    return;
  }
  ElMessageBox.confirm('确认把分类「' + movingNode.NAME + '」移动到「' + row.NAME + '」下？', '确认', { type: 'warning' })
    .then(() => {
      farm2Request.submit('api/perfitype/move', RequestTypeEnum.post, null,
        { ids: [movingNode.ID], id: row.ID })
        .then(() => {
          moveDialogVisible.value = false;
          eventBus.emit(TREE_RELOAD_KEY, 'ALL');
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};
const ctgDel = (node: { ID: string; NAME: string }) => {
  ElMessageBox.confirm('删除分类「' + node.NAME + '」？', '确认', { type: 'warning' })
    .then(() => {
      farm2Request.submit('api/perfitype/' + node.ID, RequestTypeEnum.delete)
        .then(() => {
          if (currentCtg.ID === node.ID) {
            currentCtg.ID = '';
            currentCtg.NAME = '';
            doFilterQuery({ rules: [] });
          }
          eventBus.emit(TREE_RELOAD_KEY, 'ALL');
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};

onMounted(() => {
  doDataQuery();
  eventBus.on(PageEvent.data_do_query, (query) => {
    //翻页事件只带 page/pageSize（保留规则）；关键字/高级查询带 rules，回第 1 页
    const q = query as DataQuery;
    if (q.rules) {
      doFilterQuery(q);
    } else {
      doDataQuery(q);
    }
  });
  eventBus.on(TREE_CHOOSE_KEY, (row) => {
    const node = row as { ID: string; NAME: string };
    currentCtg.ID = node.ID;
    currentCtg.NAME = node.NAME;
    doFilterQuery();
  });
  eventBus.on(MOVE_CHOOSE_KEY, (row) => {
    moveTreeChooseNode(row as { ID: string; NAME: string });
  });
});
onBeforeUnmount(() => eventBus.all.clear());
</script>
<style scoped>
/*指标名称可点（控件预览）：inline span 交 .cell 省略号，hover 主色下划线*/
.ind-preview {
  color: var(--el-color-primary);
  cursor: pointer;
}

.ind-preview:hover {
  text-decoration: underline;
}

/*方案引用数：>0 主色链接可点开窗；0 灰字不可点*/
.ref-link {
  color: var(--el-color-primary);
  font-weight: 600;
  cursor: pointer;
}

.ref-link:hover {
  text-decoration: underline;
}

.ref-zero {
  color: var(--el-text-color-placeholder);
}

/*绑定目标：层级色点+名称（色板同目标树/地图/选择窗：企业蓝/部门绿/岗位紫/个人青）；
  名称超长走省略号（整格宽度内截断…，不是硬切），色点不参与压缩*/
.bind-target {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  cursor: pointer;
}

.bind-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  min-width: 0;
}

.bind-target:hover .bind-name {
  color: var(--el-color-primary);
  text-decoration: underline;
}

/*无目标查看权限：不可点纯文本*/
.bind-target.is-static {
  cursor: default;
}

.bind-dot {
  flex: none;
  width: 8px;
  height: 8px;
  border-radius: 50%;
}
.aside_left_tree {
  height: 100%;
  padding-left: 20px;
  padding-bottom: 55px;
  width: 320px;
}

.aside_left_tree :deep(.farm2-tree) {
  height: 100%;
}
.ctg-op-pop .el-button+.el-button {
  margin-left: 0;
  margin-top: 6px;
}
</style>
