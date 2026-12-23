<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" >
          <Data_tree :isShowCtrl="false" :treeReloadMittKey="TREE_RELOAD_KEY" :chooseNodeMittKey="TREE_CHOOSE_KEY"
            loadTreeUrl="api/formcategory/tree" countField="DEFINECOUNT">
            <!--头部：圆角带文字按钮（参照知识标签页头部操作风格）-->
            <template #header-actions>
              <el-button v-if="hasPerm('formCategory.add')" size="small" icon="Plus" round
                @click="ctgAdd">添加</el-button>
            </template>
            <!--节点右侧：三点按钮 popover 操作菜单（参照知识标签页节点操作风格）-->
            <template #node-actions="{ data }">
              <el-popover v-if="data.ID !== 'NONE' && (hasPerm('formCategory.edit') || hasPerm('formCategory.del'))"
                placement="bottom" :width="120">
                <template #reference>
                  <el-button size="small" icon="MoreFilled" circle link @click.stop />
                </template>
                <div class="ctg-op-pop">
                  <el-button v-if="hasPerm('formCategory.edit')" type="primary" size="small" round
                    style="width: 100%;" @click="ctgEdit(data)">修改分类</el-button>
                  <el-button v-if="hasPerm('formCategory.del')" type="danger" size="small" round
                    style="width: 100%;" @click="ctgDel(data)">删除分类</el-button>
                </div>
              </el-popover>
            </template>
          </Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <Data_querys placeholder="表单名称" :isShowQueryPlus="false"></Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="hasPerm('formDefine.add')" type="primary" icon="Plus" plain
                @click="defineAdd">新建表单</el-button>
              <el-button v-if="hasPerm('formDefine.edit')" type="primary" icon="FolderOpened" plain
                @click="setCategoryClick">设置分类</el-button>
              <el-button v-if="hasPerm('formDefine.del')" type="danger" icon="Delete" plain
                @click="datasDeleteClick">删除</el-button>
            </div>
          </el-header>
          <el-main>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column prop="NAME" label="表单名称" min-width="160" />
                <el-table-column prop="FORMKEY" label="绑定标识" min-width="160" />
                <el-table-column label="引用" min-width="170">
                  <!--内联表单（FLOW_ 前缀）显示业务引用：管理员据此判断能否删除（后端删除保护同口径）-->
                  <template #default="scope">
                    <template v-if="scope.row.FORMKEY?.startsWith('FLOW_')">
                      <el-tooltip v-if="(formRefs[scope.row.FORMKEY] || []).length > 0" placement="top"
                        :content="(formRefs[scope.row.FORMKEY] || []).map(r => r.source + '：' + r.detail).join('；')">
                        <span class="ref-used">被引用 {{ (formRefs[scope.row.FORMKEY] || []).length }} 处</span>
                      </el-tooltip>
                      <span v-else class="ref-none">未引用</span>
                    </template>
                    <span v-else class="ref-none">-</span>
                  </template>
                </el-table-column>
                <el-table-column prop="STATE" label="状态" width="90">
                  <template #default="scope">
                    <el-tag :type="scope.row.STATE === '1' ? 'success' : 'info'" size="small">
                      {{ scope.row.STATE === '1' ? '启用' : '停用' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="NOTE" label="备注" min-width="180" show-overflow-tooltip />
                <el-table-column fixed="right" label="操作" width="220">
                  <template #default="scope">
                    <el-button v-if="hasPerm('formDesign.query')" link type="primary" size="small"
                      icon="EditPen" @click="designClick(scope.row)">设计</el-button>
                    <el-button v-if="hasPerm('formDefine.edit')" link type="primary" size="small"
                      @click="defineEdit(scope.row)">修改</el-button>
                    <el-button v-if="hasPerm('formDefine.del')" link type="danger" size="small"
                      @click="defineDelete(scope.row)">删除</el-button>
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
    <!--表单定义新增/编辑-->
    <Formdefine_edit_win ref="editWinRef" @saved="onDefineSaved" />
    <!--表单设计器大弹窗-->
    <Formdesign_win ref="designWinRef" />
    <!--批量设置分类-->
    <Category_set_win ref="setCtgWinRef" treeLoadUrl="api/formcategory/tree" @confirm="onCategoryChosen" />
  </el-container>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//表单管理：左侧分类树（点节点过滤）+ 右侧表单定义列表（CRUD）+ 设计器大弹窗入口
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
import QueryUtils from '@/hook/farmQueryUtils';
import { PageEvent } from '@/types/commons/PageEvent';
import { usePermission } from '@/hook/usePermission';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import Formdefine_edit_win from './components/formdefine_edit_win.vue';
import Formdesign_win from './components/formdesign_win.vue';
import Category_set_win from '@/components/datas/category_set_win.vue';

interface DefineRow {
  ID: string; NAME: string; FORMKEY: string; CATEGORYID: string; STATE: string; NOTE: string;
}

const TREE_CHOOSE_KEY = 'formdefine_ctg_choose';
const TREE_RELOAD_KEY = 'formdefine_ctg_reload';

const eventBus = mitt();
provide('eventBus', eventBus);
const { hasPerm } = usePermission();

const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(false);
const multipleSelection = ref<DefineRow[]>([]);
const currentCtg = reactive({ NAME: '', ID: '' });
const editWinRef = ref<InstanceType<typeof Formdefine_edit_win>>();
const designWinRef = ref<InstanceType<typeof Formdesign_win>>();
const setCtgWinRef = ref<InstanceType<typeof Category_set_win>>();

const handleSelectionChange = (selection: DefineRow[]) => { multipleSelection.value = selection; };

const doDataQuery = async (query?: DataQuery) => {
  farm2Request.search('api/formdefine/query', Object.assign(dataQuery, query), loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
      loadFormRefs();
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 内联表单引用列（FLOW_ 前缀行批量查 face 聚合引用） ----------------
interface RefInfo { source: string; detail: string }
const formRefs = ref<{ [formkey: string]: RefInfo[] }>({});

const loadFormRefs = () => {
  formRefs.value = {};
  const keys = (dataResult.data || [])
    .map((r) => (r as DefineRow).FORMKEY)
    .filter((k) => k && k.startsWith('FLOW_'));
  if (keys.length === 0) { return; }
  farm2Request.submit('api/formdefine/refs?formkeys=' + keys.join(','), RequestTypeEnum.get, null, undefined)
    .then((response) => { formRefs.value = (response.data as { [k: string]: RefInfo[] }) || {}; })
    .catch(() => { });
};

onMounted(() => {
  doDataQuery();
  //名称查询条件（Data_querys 经事件总线下发）
  eventBus.on(PageEvent.data_do_query, (query) => doDataQuery(query as DataQuery));
  eventBus.on(TREE_CHOOSE_KEY, (row) => {
    const node = row as { NAME: string; ID: string };
    currentCtg.NAME = node.NAME;
    currentCtg.ID = node.ID;
    //虚拟根「表单分类」展示全部表单；具体分类按 CATEGORYID 过滤
    if (node.ID === 'NONE') {
      doDataQuery({ rules: [] });
    } else {
      doDataQuery({ rules: [{ key: 'CATEGORYID', value: node.ID, compara: '=' }] });
    }
  });
});
onBeforeUnmount(() => eventBus.all.clear());

//---------------- 分类维护（轻量弹窗） ----------------
const ctgAdd = () => {
  ElMessageBox.prompt('请输入分类名称', '新增分类', {
    confirmButtonText: '创建', cancelButtonText: '取消',
    inputValidator: (v: string) => (!!v && !!v.trim()) || '分类名称不能为空',
  }).then(({ value }) => {
    farm2Request.submit('api/formcategory', RequestTypeEnum.post, null, {
      name: value.trim(), parentid: currentCtg.ID || 'NONE',
    }).then(() => eventBus.emit(TREE_RELOAD_KEY))
      .catch((msg: Error) => notice.byError(msg.message));
  }).catch(() => { });
};
/**节点改名（操作所在节点，无需先选中） */
const ctgEdit = (node: { ID: string; NAME: string }) => {
  ElMessageBox.prompt('请输入分类名称', '分类改名', {
    confirmButtonText: '保存', cancelButtonText: '取消', inputValue: node.NAME,
    inputValidator: (v: string) => (!!v && !!v.trim()) || '分类名称不能为空',
  }).then(({ value }) => {
    farm2Request.submit('api/formcategory', RequestTypeEnum.put, null, {
      id: node.ID, name: value.trim(),
    }).then(() => eventBus.emit(TREE_RELOAD_KEY))
      .catch((msg: Error) => notice.byError(msg.message));
  }).catch(() => { });
};
/**节点删除（操作所在节点，无需先选中） */
const ctgDel = (node: { ID: string; NAME: string }) => {
  ElMessageBox.confirm('删除分类「' + node.NAME + '」？有子分类或表单引用时将被拒绝', '确认', { type: 'warning' })
    .then(() => {
      farm2Request.submit('api/formcategory/del', RequestTypeEnum.post, null, { id: node.ID })
        .then(() => eventBus.emit(TREE_RELOAD_KEY))
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};

//---------------- 表单定义 CRUD ----------------
const defineAdd = () => editWinRef.value?.openWin(null, currentCtg.ID || 'NONE');
const defineEdit = (row: DefineRow) => editWinRef.value?.openWin(row);
/**保存后：刷右侧列表 + 刷左侧树（分类下表单数量变化） */
const onDefineSaved = () => {
  doDataQuery();
  eventBus.emit(TREE_RELOAD_KEY);
};
const defineDelete = (row: DefineRow) => {
  ElMessageBox.confirm('删除表单「' + row.NAME + '」？锚点表单与被业务引用的表单将被拒绝', '确认', { type: 'warning' })
    .then(() => doDataDelete([row.ID])).catch(() => { });
};
const datasDeleteClick = () => {
  const ids = multipleSelection.value.map(r => r.ID);
  if (ids.length === 0) { notice.byError('请先勾选要删除的表单'); return; }
  ElMessageBox.confirm('当前选定 ' + ids.length + ' 条数据，确认删除？', { type: 'warning' })
    .then(() => doDataDelete(ids)).catch(() => { });
};
const doDataDelete = (ids: string[]) => {
  farm2Request.submit('api/formdefine/del', RequestTypeEnum.post, loadingFlag, { ids })
    .then(() => {
      doDataQuery();
      eventBus.emit(TREE_RELOAD_KEY);//删除后分类数量同步刷新
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 批量设置分类 ----------------
const setCategoryClick = () => {
  if (multipleSelection.value.length === 0) { notice.byError('请先勾选要移动的表单'); return; }
  setCtgWinRef.value?.openWin(multipleSelection.value.length);
};
const onCategoryChosen = (categoryid: string) => {
  const ids = multipleSelection.value.map(r => r.ID);
  farm2Request.submit('api/formdefine/setcategory', RequestTypeEnum.post, loadingFlag, { ids, categoryid })
    .then(() => {
      notice.bySuccess('已移动 ' + ids.length + ' 条');
      doDataQuery();
      eventBus.emit(TREE_RELOAD_KEY);//移动后分类数量同步刷新
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

/**打开设计器大弹窗 */
const designClick = (row: DefineRow) => designWinRef.value?.openWin({ defineid: row.ID, name: row.NAME });
</script>
<style scoped>
.aside_left_tree {
  height: 100%;
  padding-left: 20px;
  padding-bottom: 55px;
  width: 320px;
}

.aside_left_tree :deep(.farm2-tree) {
  height: 100%;
}
/*节点三点 popover 内按钮间距*/
.ctg-op-pop .el-button + .el-button {
  margin-left: 0;
  margin-top: 6px;
}

/*引用列：被引用=警示色（不可删），未引用=灰（可删）*/
.ref-used {
  color: var(--el-color-warning);
  font-size: 12px;
  cursor: default;
}

.ref-none {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}
</style>
