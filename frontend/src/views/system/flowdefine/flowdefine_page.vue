<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" >
          <Data_tree :isShowCtrl="false" :treeReloadMittKey="TREE_RELOAD_KEY" :chooseNodeMittKey="TREE_CHOOSE_KEY"
            loadTreeUrl="api/flowcategory/tree" countField="DEFINECOUNT">
            <!--头部：圆角带文字按钮（参照表单管理页分类树风格）-->
            <template #header-actions>
              <el-button v-if="hasPerm('flowCategory.add')" size="small" icon="Plus" round
                @click="ctgAdd">添加</el-button>
            </template>
            <!--节点右侧：三点按钮 popover 操作菜单-->
            <template #node-actions="{ data }">
              <el-popover
                v-if="data.ID !== 'NONE' && (hasPerm('flowCategory.edit') || hasPerm('flowCategory.del') || hasPerm('flowCategory.move'))"
                trigger="click" placement="bottom" :width="120">
                <template #reference>
                  <el-button size="small" icon="MoreFilled" circle link @click.stop />
                </template>
                <div class="ctg-op-pop">
                  <el-button v-if="hasPerm('flowCategory.edit')" type="primary" size="small" round style="width: 100%;"
                    @click="ctgEdit(data)">修改分类</el-button>
                  <el-button v-if="hasPerm('flowCategory.move')" type="warning" size="small" round style="width: 100%;"
                    @click="ctgMove(data)">移动分类</el-button>
                  <el-button v-if="hasPerm('flowCategory.move')" type="success" size="small" round style="width: 100%;"
                    @click="ctgSort(data)">排序设置</el-button>
                  <el-button v-if="hasPerm('flowCategory.del')" type="danger" size="small" round style="width: 100%;"
                    @click="ctgDel(data)">删除分类</el-button>
                </div>
              </el-popover>
            </template>
          </Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <Data_querys placeholder="流程名称" :isShowQueryPlus="false"></Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="hasPerm('flowDefine.add')" type="primary" icon="Plus" plain
                @click="defineAdd">新建流程</el-button>
              <el-button v-if="hasPerm('flowDefine.add')" type="primary" icon="CopyDocument" plain
                @click="copyClick">复制</el-button>
              <el-button v-if="hasPerm('flowDefine.edit')" type="primary" icon="FolderOpened" plain
                @click="setCategoryClick">设置分类</el-button>
              <el-button v-if="hasPerm('flowDefine.edit')" type="success" icon="CircleCheck" plain
                @click="setStateClick('1')">启用</el-button>
              <el-button v-if="hasPerm('flowDefine.edit')" type="warning" icon="CircleClose" plain
                @click="setStateClick('0')">停用</el-button>
              <el-button v-if="hasPerm('flowDefine.del')" type="danger" icon="Delete" plain
                @click="datasDeleteClick">删除</el-button>
              <el-button v-if="hasPerm('flowBiztype.query')" type="primary" icon="CollectionTag" plain
                @click="biztypeClick">业务分组定义</el-button>
            </div>
          </el-header>
          <el-main>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column fixed="left" prop="NAME" label="流程名称" min-width="150" />
                <el-table-column prop="FLOWKEY" label="流程标识" min-width="160" />
                <el-table-column prop="SCOPETYPE" label="发起范围" width="110">
                  <template #default="scope">
                    <el-tag size="small" :type="scope.row.SCOPETYPE === '0' ? 'success' : 'warning'" effect="plain">
                      {{ scopeTypeName(scope.row.SCOPETYPE) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="业务类型" min-width="130" show-overflow-tooltip>
                  <template #default="scope">
                    <template v-if="scope.row.PORTALTYPES">
                      <el-tag v-for="t in portalTypeNames(scope.row.PORTALTYPES)" :key="t" size="small"
                        effect="plain" class="portal-type-tag">{{ t }}</el-tag>
                    </template>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column prop="STATE" label="状态" width="90">
                  <template #default="scope">
                    <el-tag :type="scope.row.STATE === '1' ? 'success' : 'info'" size="small">
                      {{ scope.row.STATE === '1' ? '启用' : '停用' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="发布状态" width="110">
                  <template #default="scope">
                    <el-tag v-if="scope.row.PUBVERSION != null" type="success" size="small" effect="plain">
                      已发布 v{{ scope.row.PUBVERSION }}
                    </el-tag>
                    <el-tag v-else type="info" size="small">未发布</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="SORTCODE" label="排序号" width="80" />
                <el-table-column prop="TITLETPL" label="实例标题模板" min-width="180" show-overflow-tooltip />
                <el-table-column prop="NOTE" label="备注" min-width="150" show-overflow-tooltip />
                <el-table-column fixed="right" label="操作" width="186">
                  <template #default="scope">
                    <el-button v-if="hasPerm('flowDesign.save')" link type="primary" size="small"
                      @click="designClick(scope.row)">设计</el-button>
                    <el-button v-if="hasPerm('flowDesign.query')" link type="primary" size="small"
                      @click="versionsClick(scope.row)">版本</el-button>
                    <el-button v-if="hasPerm('flowDefine.edit')" link type="primary" size="small"
                      @click="defineEdit(scope.row)">修改</el-button>
                    <el-button v-if="hasPerm('flowDefine.del')" link type="danger" size="small"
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
    <!--流程定义新增/编辑-->
    <Flowdefine_edit_win ref="editWinRef" @saved="onDefineSaved" />
    <!--历史版本/发布-->
    <Flowversion_list_win ref="versionsWinRef" />
    <!--业务分组定义（流程「业务类型」的动态来源）-->
    <Flowbiztype_win ref="biztypeWinRef" />
    <!--流程设计器（90% 抽屉）-->
    <!--设计窗口关闭后刷新列表（设计器内可能已保存/发布，发布状态列需同步）-->
    <Flowdesign_win ref="designWinRef" @closed="doDataQuery()" />
    <!--批量设置分类-->
    <Category_set_win ref="setCtgWinRef" treeLoadUrl="api/flowcategory/tree" @confirm="onCategoryChosen" />
    <!--移动分类：选择目标父分类（内嵌分类树，蓝本 demotype 移动弹窗）-->
    <el-dialog v-model="moveDialogVisible" :title="'移动分类「' + movingNode.NAME + '」到'" width="300" :append-to-body="true">
      <Data_tree :isShowCtrl="false" loadTreeUrl="api/flowcategory/tree" :treeReloadMittKey="TREE_RELOAD_KEY"
        :chooseNodeMittKey="MOVE_CHOOSE_KEY"></Data_tree>
    </el-dialog>
    <!--复制流程：命名新副本（其余属性与内容继承源流程）-->
    <el-dialog v-model="copyDialogVisible" :title="'复制流程「' + copySource.NAME + '」'" width="420"
      :append-to-body="true">
      <div class="copy-form">
        <div class="copy-row">
          <span class="copy-label">流程名称</span>
          <el-input v-model="copyForm.name" maxlength="64" placeholder="默认为源名称加-副本" />
        </div>
        <div class="copy-row">
          <span class="copy-label">流程标识</span>
          <el-input v-model="copyForm.flowkey" maxlength="64" placeholder="大写字母/数字/下划线" />
        </div>
        <div class="copy-row">
          <span class="copy-label">所属分类</span>
          <el-tree-select :key="copyCtgTreeKey" v-model="copyForm.categoryid"
            :props="{ label: 'NAME', isLeaf: 'isLeaf' }" node-key="ID" lazy :load="loadCopyCtgNodes"
            check-strictly :render-after-expand="false"
            :default-expanded-keys="['NONE', ...copyCtgPath]" style="width: 100%" placeholder="流程分类=未分类" />
        </div>
        <div class="copy-tip">复制内容=当前设计（草稿优先，无草稿取已发布版本），节点表单一并复制；
          不含历史版本与流程实例。标识全局唯一，保存后不可修改</div>
      </div>
      <template #footer>
        <el-button @click="copyDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="copySubmit">复制</el-button>
      </template>
    </el-dialog>
    <!--排序设置：数字输入目标位置（1=第一位，越界后端自动夹到首/末）-->
    <el-dialog v-model="sortDialogVisible" :title="'排序设置·' + sortingNode.NAME" width="360" :append-to-body="true">
      <div class="ctg-sort-form">
        <div class="ctg-sort-row">
          <span class="ctg-sort-label">目标位置</span>
          <el-input-number v-model="sortTarget" :min="1" :step="1" step-strictly :controls="true" />
        </div>
        <div class="ctg-sort-tip">当前第 {{ sortingNode.SORTCODE }} 位，超出范围自动排到最后</div>
      </div>
      <template #footer>
        <el-button @click="sortDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="sortSubmit">确定</el-button>
      </template>
    </el-dialog>
  </el-container>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//流程管理：左侧分类树（点节点过滤）+ 右侧流程定义列表（CRUD+启停）+ 版本/发布入口（设计器 M4.1b 接入）
import { onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import mitt from 'mitt';
import { ElMessageBox } from 'element-plus';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmClientUtils from '@/hook/farmClientUtils';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { PageEvent } from '@/types/commons/PageEvent';
import { usePermission } from '@/hook/usePermission';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import Flowdefine_edit_win from './components/flowdefine_edit_win.vue';
import Flowversion_list_win from './components/flowversion_list_win.vue';
import Flowbiztype_win from './components/flowbiztype_win.vue';
import Flowdesign_win from './components/flowdesign_win.vue';
import Category_set_win from '@/components/datas/category_set_win.vue';

interface DefineRow {
  ID: string; NAME: string; FLOWKEY: string; SCOPETYPE: string; SCOPEKEYS: string;
  STATE: string; TITLETPL: string; CATEGORYID: string; NOTE: string;
  /**业务类型（flow_biztype.TYPEKEY 逗号串；空=普通流程） */
  PORTALTYPES?: string;
  /**排序号（发起中心/快捷发起同分类组内升序） */
  SORTCODE?: number;
  /**当前发布版本号（后端批量补；无发布版本则不返回） */
  PUBVERSION?: number;
}

const TREE_CHOOSE_KEY = 'flowdefine_ctg_choose';
const TREE_RELOAD_KEY = 'flowdefine_ctg_reload';
const MOVE_CHOOSE_KEY = 'flowdefine_ctg_move_choose';//移动分类弹窗内树的选择事件

const eventBus = mitt();
provide('eventBus', eventBus);
const { hasPerm } = usePermission();

const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(false);
const multipleSelection = ref<DefineRow[]>([]);
const currentCtg = reactive({ NAME: '', ID: '' });
const moveDialogVisible = ref(false);//移动分类弹窗
const movingNode = reactive({ ID: '', NAME: '' });//待移动的分类节点
const sortDialogVisible = ref(false);//排序设置弹窗
const sortingNode = reactive({ ID: '', NAME: '', PARENTID: '', SORTCODE: 1 });//待排序的分类节点
const sortTarget = ref(1);//排序目标位置
const copyDialogVisible = ref(false);//复制流程弹窗
const copySource = reactive({ ID: '', NAME: '' });//待复制的源流程
const copyForm = reactive({ name: '', flowkey: '', categoryid: 'NONE' });//新副本命名与归类
const editWinRef = ref<InstanceType<typeof Flowdefine_edit_win>>();
const versionsWinRef = ref<InstanceType<typeof Flowversion_list_win>>();
const biztypeWinRef = ref<InstanceType<typeof Flowbiztype_win>>();
const designWinRef = ref<InstanceType<typeof Flowdesign_win>>();
const setCtgWinRef = ref<InstanceType<typeof Category_set_win>>();

const handleSelectionChange = (selection: DefineRow[]) => { multipleSelection.value = selection; };

const scopeTypeName = (type: string) =>
  type === '1' ? '指定角色' : type === '2' ? '指定岗位' : '全体';

//---------------- 业务类型列：key→名称映射（选项接口一次加载，失败退化为显示原 key 文本） ----------------
const portalTypeNameMap = ref<Record<string, string>>({});
const loadPortalTypeNames = () => {
  farm2Request.submit('api/flowdefine/portaltypes', RequestTypeEnum.post)
    .then((resp) => {
      const options = (resp.data || []) as { key: string; name: string }[];
      portalTypeNameMap.value = Object.fromEntries(options.map(o => [o.key, o.name]));
    })
    .catch(() => { portalTypeNameMap.value = {}; });
};
/**PORTALTYPES 逗号串 → 分组名称数组（未知名义按原 key 显示） */
const portalTypeNames = (portalTypes: string) =>
  portalTypes.split(',').map(k => portalTypeNameMap.value[k.trim()] ?? k.trim());

const doDataQuery = async (query?: DataQuery) => {
  farm2Request.search('api/flowdefine/query', Object.assign(dataQuery, query), loadingFlag)
    .then((remoteResult: DataResult) => Object.assign(dataResult, remoteResult))
    .catch((msg: Error) => notice.byError(msg.message));
};

onMounted(() => {
  doDataQuery();
  loadPortalTypeNames();
  eventBus.on(PageEvent.data_do_query, (query) => doDataQuery(query as DataQuery));
  eventBus.on(MOVE_CHOOSE_KEY, (row) => {
    moveTreeChooseNode(row as { NAME: string; ID: string });
  });
  eventBus.on(TREE_CHOOSE_KEY, (row) => {
    const node = row as { NAME: string; ID: string };
    currentCtg.NAME = node.NAME;
    currentCtg.ID = node.ID;
    //虚拟根「流程分类」展示全部流程；具体分类按 CATEGORYID 过滤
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
    farm2Request.submit('api/flowcategory', RequestTypeEnum.post, null, {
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
    farm2Request.submit('api/flowcategory', RequestTypeEnum.put, null, {
      id: node.ID, name: value.trim(),
    }).then(() => eventBus.emit(TREE_RELOAD_KEY))
      .catch((msg: Error) => notice.byError(msg.message));
  }).catch(() => { });
};
/**节点移动：打开目标父分类选择弹窗 */
const ctgMove = (node: { ID: string; NAME: string }) => {
  movingNode.ID = node.ID;
  movingNode.NAME = node.NAME;
  moveDialogVisible.value = true;
};
/**移动弹窗内选中目标分类：确认后提交移动 */
const moveTreeChooseNode = (row: { NAME: string; ID: string }) => {
  ElMessageBox.confirm('确认把分类「' + movingNode.NAME + '」移动到「' + row.NAME + '」下？', '确认', { type: 'warning' })
    .then(() => {
      farm2Request.submit('api/flowcategory/move', RequestTypeEnum.post, null,
        { ids: [movingNode.ID], id: row.ID })
        .then(() => {
          moveDialogVisible.value = false;
          eventBus.emit(TREE_RELOAD_KEY, 'ALL');//跨父移动：源/目标父层缓存都可能过期，整树重建
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};
/**节点排序：打开数字输入弹窗（1=第一位，越界后端自动夹到首/末） */
const ctgSort = (node: { ID: string; NAME: string; PARENTID: string; SORTCODE: number }) => {
  Object.assign(sortingNode, node);
  sortTarget.value = node.SORTCODE;
  sortDialogVisible.value = true;
};
/**排序提交 */
const sortSubmit = () => {
  farm2Request.submit('api/flowcategory/doSort', RequestTypeEnum.post, null,
    { id: sortingNode.ID, parentId: sortingNode.PARENTID, sort: sortTarget.value })
    .then(() => {
      sortDialogVisible.value = false;
      eventBus.emit(TREE_RELOAD_KEY, 'ALL');//排序层未必是当前选中层，整树重建
    })
    .catch((msg: Error) => notice.byError(msg.message));
};
/**节点删除（操作所在节点，无需先选中） */
const ctgDel = (node: { ID: string; NAME: string }) => {
  ElMessageBox.confirm('删除分类「' + node.NAME + '」？有子分类或流程引用时将被拒绝', '确认', { type: 'warning' })
    .then(() => {
      farm2Request.submit('api/flowcategory/del', RequestTypeEnum.post, null, { id: node.ID })
        .then(() => eventBus.emit(TREE_RELOAD_KEY))
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};

//---------------- 流程定义 CRUD ----------------
const defineAdd = () => editWinRef.value?.openWin(null, currentCtg.ID || 'NONE');
const defineEdit = (row: DefineRow) => editWinRef.value?.openWin(row);
/**保存后：刷右侧列表 + 刷左侧树（分类下流程数量变化） */
const onDefineSaved = () => {
  doDataQuery();
  eventBus.emit(TREE_RELOAD_KEY);
};
const defineDelete = (row: DefineRow) => {
  ElMessageBox.confirm('删除流程「' + row.NAME + '」？其全部设计版本（含已发布历史）与内联表单将一并删除，不可恢复',
    '确认', { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => doDataDelete([row.ID])).catch(() => { });
};
const datasDeleteClick = () => {
  const ids = multipleSelection.value.map(r => r.ID);
  if (ids.length === 0) { notice.byError('请先勾选要删除的流程'); return; }
  ElMessageBox.confirm('当前选定 ' + ids.length + ' 条数据，确认删除？各流程的全部版本与内联表单将一并删除，不可恢复',
    { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => doDataDelete(ids)).catch(() => { });
};
const doDataDelete = (ids: string[]) => {
  farm2Request.submit('api/flowdefine/del', RequestTypeEnum.post, loadingFlag, { ids })
    .then(() => {
      doDataQuery();
      eventBus.emit(TREE_RELOAD_KEY);//删除后分类数量同步刷新
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 批量设置分类 ----------------
const setCategoryClick = () => {
  if (multipleSelection.value.length === 0) { notice.byError('请先勾选要移动的流程'); return; }
  setCtgWinRef.value?.openWin(multipleSelection.value.length);
};
const onCategoryChosen = (categoryid: string) => {
  const ids = multipleSelection.value.map(r => r.ID);
  farm2Request.submit('api/flowdefine/setcategory', RequestTypeEnum.post, loadingFlag, { ids, categoryid })
    .then(() => {
      notice.bySuccess('已移动 ' + ids.length + ' 条');
      doDataQuery();
      eventBus.emit(TREE_RELOAD_KEY);//移动后分类数量同步刷新
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

//---------------- 批量启用/停用（停用不影响在途实例，仅发起中心/门户不再展示） ----------------
const setStateClick = (state: '1' | '0') => {
  const ids = multipleSelection.value.map(r => r.ID);
  const isEnable = state === '1';
  if (ids.length === 0) {
    notice.byError(isEnable ? '请先勾选要启用的流程' : '请先勾选要停用的流程');
    return;
  }
  const tip = isEnable
    ? '确认启用选中的 ' + ids.length + ' 条流程？启用且已发布的流程将出现在发起中心/门户'
    : '确认停用选中的 ' + ids.length + ' 条流程？停用后发起中心与门户将不再展示，在途流程不受影响';
  ElMessageBox.confirm(tip, '确认', { type: isEnable ? 'info' : 'warning' })
    .then(() => {
      farm2Request.submit('api/flowdefine/setstate', RequestTypeEnum.post, loadingFlag, { ids, state })
        .then(() => {
          notice.bySuccess((isEnable ? '已启用 ' : '已停用 ') + ids.length + ' 条');
          doDataQuery();
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};

//---------------- 复制流程（工具栏，单选；名称/标识弹窗输入，其余继承源流程） ----------------
const copyClick = () => {
  if (multipleSelection.value.length !== 1) {
    notice.byError('请先勾选 1 条要复制的流程');
    return;
  }
  const row = multipleSelection.value[0];
  copySource.ID = row.ID;
  copySource.NAME = row.NAME;
  copyForm.name = row.NAME + '-副本';
  copyForm.flowkey = (row.FLOWKEY + '_COPY').substring(0, 64);
  copyForm.categoryid = row.CATEGORYID || 'NONE';//默认继承源分类，可改
  loadCopyCtgPath();//异步加载祖先路径，到位后强制重挂载树选择器完成回显
  copyDialogVisible.value = true;
};
/**复制弹窗分类树：懒加载（与 flowdefine_edit_win 同协议；根节点「流程分类」=未分类 NONE） */
interface CtgNode { ID: string; NAME: string; isLeaf: boolean }
const copyCtgTreeKey = ref(0);//树选择器刷新key（路径到位后强制重挂载，蓝本 flowdefine_edit_win）
const copyCtgPath = ref<string[]>([]);//回显时的分类祖先展开路径
const loadCopyCtgNodes = (node: { level: number; data: CtgNode }, resolve: (data: CtgNode[]) => void) => {
  const rules = node.level === 0 ? [] : [{ key: 'parentid', value: node.data.ID, compara: '=' }];
  farm2Request.search('api/flowcategory/tree', { rules }, undefined)
    .then((result) => resolve((result?.data || []) as CtgNode[]))
    .catch(() => resolve([]));
};

/**回显时加载分类祖先路径：懒加载树沿 default-expanded-keys 自动展开到目标节点后 label 才能解析
（/path 返回实体 JSON 为小写 id，区别于 /tree 的 DataResult 大写行——蓝本 flowdefine_edit_win 同取 node.id） */
const loadCopyCtgPath = () => {
  copyCtgPath.value = [];
  if (copyForm.categoryid && copyForm.categoryid !== 'NONE') {
    farmClientUtils.postList('api/flowcategory/path', { id: copyForm.categoryid }, (list: []) => {
      copyCtgPath.value = (list as { id: string }[]).map(n => n.id);
      copyCtgTreeKey.value++;
    });
  } else {
    copyCtgTreeKey.value++;
  }
};
const copySubmit = () => {
  if (!copyForm.name.trim()) { notice.byError('请填写新流程名称'); return; }
  if (!/^[A-Z][A-Z0-9_]{1,63}$/.test(copyForm.flowkey)) {
    notice.byError('流程标识须为大写字母开头的字母/数字/下划线(2~64位)');
    return;
  }
  if (!copyForm.categoryid) { notice.byError('请选择所属分类'); return; }
  farm2Request.submit('api/flowdefine/copy', RequestTypeEnum.post, loadingFlag,
    { id: copySource.ID, name: copyForm.name.trim(), flowkey: copyForm.flowkey, categoryid: copyForm.categoryid })
    .then(() => {
      copyDialogVisible.value = false;
      notice.bySuccess('已复制为新流程「' + copyForm.name.trim() + '」');
      doDataQuery();
      eventBus.emit(TREE_RELOAD_KEY);//分类下流程数量同步刷新
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

/**打开版本/发布窗口 */
const versionsClick = (row: DefineRow) => versionsWinRef.value?.openWin({ defineid: row.ID, name: row.NAME });
/**打开业务分组定义维护窗口 */
const biztypeClick = () => biztypeWinRef.value?.openWin();
/**打开流程设计器（90% 抽屉，不丢列表上下文） */
const designClick = (row: DefineRow) => designWinRef.value?.openWin(true, row);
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
.ctg-op-pop .el-button+.el-button {
  margin-left: 0;
  margin-top: 6px;
}

/*业务类型列多标签间距*/
.portal-type-tag {
  margin-right: 4px;
}

/*排序设置弹窗：输入行 + 提示行*/
.ctg-sort-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.ctg-sort-label {
  flex-shrink: 0;
  white-space: nowrap;
}

.ctg-sort-tip {
  margin-top: 8px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

/*复制流程弹窗：命名行 + 说明行*/
.copy-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.copy-row+.copy-row {
  margin-top: 10px;
}

.copy-label {
  flex-shrink: 0;
  white-space: nowrap;
}

.copy-tip {
  margin-top: 10px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
}
</style>
