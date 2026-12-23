<template>
  <el-container>
    <el-header>
      <!--职级维度：序列由左侧菜单选择（seriesId 传入），此处不再有下拉-->
      <!--普通查询条件-->
      <Data_querys :placeholder="dim.queryPlaceholder" :isShowQueryPlus="false">
      </Data_querys>
      <div class="farm2-data-buttons-operators">
        <el-button icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
        <el-button icon="Delete" type="danger" @click="datasDeleteClick" plain>删除</el-button>
      </div>
    </el-header>
    <el-main>
      <!--数据集-->
      <div class="farm2-data-table">
        <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
          @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
          @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
          <el-table-column fixed="left" type="selection" width="55" />
          <el-table-column v-for="col in visibleColumns" :key="col.prop" :sortable="col.sortable ? 'custom' : false"
            :prop="col.prop" :label="col.label" :min-width="col.width"
            :formatter="getFormatter(col)" />
          <el-table-column fixed="right" label="操作" min-width="160">
            <template #default="scope">
              <el-button link type="success" icon="Edit" size="small" @click="dataEditClick(scope.row)">
                编辑
              </el-button>
              <el-button link type="danger" icon="Delete" size="small" @click="dataDeleteClick(scope.row)">删除</el-button>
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
  <!--维度数据表单（按维度动态切换）-->
  <component :is="dim.formComp"></component>
</template>
<script setup lang="ts">
import Data_page from '@/components/datas/data_page.vue';
import { computed, onMounted, reactive, ref, type PropType } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import dic from '../utils/dictinarys';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import { getCreatType, getUpdateType, type FormParam } from '@/types/commons/FormType';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import { useEventBus } from '@/hook/useEventBus';
import { MittKeysEnum } from '../utils/mittKeys';

export interface DimColumn {
  prop: string;
  label: string;
  width: number;
  sortable?: boolean;
  formatter?: 'state' | 'time' | 'series' | 'grade';
}
export interface DimConfig {
  key: string;
  title: string;
  api: string;
  queryPlaceholder: string;
  openEvent: string;
  formComp: unknown;
  columns: DimColumn[];
}

const eventBus = useEventBus();//注入页面事件总线
const props = defineProps({
  dim: {
    type: Object as PropType<DimConfig>,
    required: true
  },
  //序列/职等名称映射（职级维度列展示用）：{ series: {ID:NAME}, grade: {ID:NAME} }
  nameMaps: {
    type: Object as PropType<{ series: { [key: string]: string }, grade: { [key: string]: string } }>,
    required: true
  },
  //职级维度：左侧菜单选中的序列ID（必选，空串表示未选择、不发起查询）
  seriesId: {
    type: String,
    default: ''
  }
});

const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};

//职级维度为单序列视图，"所属序列"列恒等于上方选中的序列，隐藏避免冗余
const visibleColumns = computed(() => {
  if (props.dim.key === 'level') {
    return props.dim.columns.filter(c => c.prop !== 'SERIESID');
  }
  return props.dim.columns;
});

/**
 * 列格式化（状态/时间/序列名/职等名）
 */
const getFormatter = (col: DimColumn) => {
  if (col.formatter === 'state') return dic.formatSTATE;
  if (col.formatter === 'time') return dic.formatTime;
  if (col.formatter === 'series') {
    return (_row: never, _column: never, cellValue: string) => {
      if (cellValue === 'NONE') return '无';
      return props.nameMaps.series[cellValue] || cellValue;
    };
  }
  if (col.formatter === 'grade') {
    return (_row: never, _column: never, cellValue: string) => {
      if (cellValue === 'NONE') return '无';
      return props.nameMaps.grade[cellValue] || cellValue;
    };
  }
  return undefined;
}

/**
 * 后台检索查询--HTTP(POST)
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  //逻辑删除的记录（STATE='9'）不展示（管理员只看 有效/禁用）
  if (dataQuery.rules) {
    QueryUtils.removeRuleByKey(dataQuery.rules, 'STATE');
  }
  QueryUtils.initRule(dataQuery, 'STATE', '9', '<>');
  //职级维度：序列由左侧菜单必选，未传入不发起查询
  if (props.dim.key === 'level') {
    if (dataQuery.rules) {
      QueryUtils.removeRuleByKey(dataQuery.rules, 'SERIESID');
    }
    if (!props.seriesId) {
      Object.assign(dataResult, QueryUtils.getDefaultResult());
      loadingFlag.value = false;
      return;
    }
    QueryUtils.initRule(dataQuery, 'SERIESID', props.seriesId, '=');
  }
  farm2Request.search(props.dim.api + '/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
      //广播当前维度总数（页面左侧菜单角标刷新用；职级带序列ID以刷新对应序列的角标）
      eventBus?.emit(MittKeysEnum.dim_total_change, {
        key: props.dim.key,
        total: remoteResult.totalSize,
        seriesId: props.dim.key === 'level' ? props.seriesId : undefined
      });
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

/**
 * 后台批量删除--HTTP(DELETE)（逻辑删除，引用保护由后端校验并报错）
 */
const doDataDelete = (ids: string[]) => {
  farm2Request.submit(
    props.dim.api + '/batch',
    RequestTypeEnum.delete,
    loadingFlag, ids
  ).then(() => {
    doDataQuery();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 打开数据更新窗口-事件（按维度私有事件 key 打开对应表单）
 */
const dataEditClick = (row: { ID: string }) => {
  eventBus?.emit(props.dim.openEvent, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
}

/**
 * 删除一条-事件
 */
const dataDeleteClick = (row: { ID: string }) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete([row.ID]);
    }).catch(() => { });
}

/**
 * 删除多条-事件
 */
const datasDeleteClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  if (ids.length === 0) {
    notice.byError('请先选择要删除的数据');
    return;
  }
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete(ids);
    }).catch(() => { });
}

/**
 * 打开数据创建窗口-事件（职级维度把左侧菜单选中的序列带入表单预填）
 */
const openDataFormClick = () => {
  const preset = props.dim.key === 'level' && props.seriesId ? { SERIESID: props.seriesId } : undefined;
  eventBus?.emit(props.dim.openEvent, { isOpen: true, type: <FormParam>{ type: getCreatType(), data: preset } });
}

onMounted(() => {
  //页面加载后调用默认查询事件（职级维度需已选中序列，由左侧菜单保证）
  if (props.dim.key !== 'level' || props.seriesId) {
    doDataQuery();
  }
  //事件注册（维度表单提交后刷新）
  eventBus?.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  })
});
</script>
