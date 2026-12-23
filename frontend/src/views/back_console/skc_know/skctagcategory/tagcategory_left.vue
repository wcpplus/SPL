<template>
  <div style="height: 100%; margin: 0px 0px 0px 0px;background-color: #ffffff;border-radius: 16px;overflow: hidden;">
    <div style="padding: 16px 20px;background-color: var(--el-skc-theme-color);
      font-size: 14px;color:#ffffff;display: flex;padding-bottom: 12px;">
      <div style="">类别</div>
      <div style="margin-left: auto;display: flex;">
        <el-button size="small" @click="refrash" icon="Refresh" round>刷新</el-button>
        <el-button v-if="!props.isView" icon="Plus" style="width: 100%;" size="small" @click="openDataFormClick"
          round>添加类别</el-button>
      </div>
    </div>
    <!--标签分级筛选-->
    <div style="padding: 8px 12px 4px 12px;display:flex;align-items:center;flex-wrap:wrap;gap:4px;">
      <el-tag :effect="tagLevelFilter === '' ? 'dark' : 'plain'" size="small" style="cursor:pointer;"
        @click="tagLevelFilter = ''">全部</el-tag>
      <el-tag :effect="tagLevelFilter === '__NONE__' ? 'dark' : 'plain'" size="small" type="info"
        style="cursor:pointer;" @click="tagLevelFilter = '__NONE__'">未分级</el-tag>
      <el-tag v-for="lv in tagLevels" :key="lv.key" :type="lv.type"
        :effect="tagLevelFilter === lv.key ? 'dark' : 'plain'" size="small" style="cursor:pointer;"
        @click="tagLevelFilter = lv.key">{{ lv.label }}</el-tag>
    </div>
    <div style="min-height: 300px; overflow: auto; max-height:calc(100vh - 300px); " v-loading="loadingFlag">
      <div class="skc_for_node_out" v-for="value in filteredData" :key="value.ID">
        <div class="skc_for_node" :class="currentIdRef == value.ID ? 'current' : ''"
          @click="setCurrentId(value.ID, value.NAME)">
          {{ value.NAME }}
          <div>
            <span v-if="value.TAGLEVEL">
              <el-tag style="margin-left: 4px;" size="small" :type="tagLevelType(value.TAGLEVEL)">{{ tagLevelLabel(value.TAGLEVEL) }}</el-tag>
            </span>
            <span v-if="value.APPMODELS">
              <span v-for="model in value.APPMODELS" :key="model" :title="model">
                <el-text style="margin-right: 4px;" v-if="model !== 'NONE' && model" type="success"><el-icon>
                    <StarFilled />
                  </el-icon></el-text>
              </span>
            </span>
          </div>
          <div style="margin-left: auto;" v-if="!props.isView">
            <span v-if="value.TAGNUM > 0" class="skc_num"> {{ value.TAGNUM }}</span>

            <el-popover class="box-item" placement="bottom">
              <div>
                <div class="skc_short_button"> <el-button @click="dataEditClick(value)" style="width: 100%;"
                    type="primary" size="small" round>修改类别</el-button></div>
                <div class="skc_short_button"> <el-button style="width: 100%;" type="danger" size="small" round
                    @click="dataDeleteClick(value)">删除类别</el-button></div>
              </div>
              <template #reference> <el-button size="small" icon="MoreFilled" circle link /></template>
            </el-popover>
          </div>
        </div>
      </div>
      <Web_null_know tip="暂无数据" v-if="filteredData.length <= 0"></Web_null_know>
    </div>
  </div>
  <!--数据实体表单-->
  <Skctagcategory_form_data></SkcTagCategory_form_data>
</template>
<script setup lang="ts">
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import notice from '@/components/msg/FarmNotice';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref, computed, type PropType } from 'vue';
import farmQueryUtils from '@/hook/farmQueryUtils';
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import { getCreatType, getUpdateType, type FormParam } from '@/types/commons/FormType';
import Skctagcategory_form_data from './components/skctagcategory_form_data.vue';
import { ElMessageBox } from 'element-plus';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import Web_null_know from '@/views/web_page/components/web_null_know.vue';
import { tagLevelLabel, tagLevelType, tagLevels } from '../utils/tagLevels';
const currentIdRef = ref('');
const eventBus = mitt();//事件总线
const loadingFlag = ref(true);//加载中遮罩
const dataQuery: DataQuery = reactive({});//查询条件
const dataResult: DataResult<{ ID: string, NAME: string, TAGNUM: number, APPMODELS: Array<string>, TAGLEVEL: string }> = reactive(farmQueryUtils.getDefaultResult()) as DataResult<{ ID: string, NAME: string, TAGNUM: number, APPMODELS: Array<string>, TAGLEVEL: string }>;//数据查询结果
const props = defineProps({
  isView: {
    type: Boolean,
    required: false,
    default: false,
  },
  chooseHandle: {
    type: Function as PropType<(id: string, name: string) => void>,
    required: true
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

// 当前筛选：'' 全部；'__NONE__' 未分级；其余为 DOMAIN/ENTITY/SCENE/MANAGE
const tagLevelFilter = ref('');
const filteredData = computed(() => {
  const list = dataResult.data || [];
  if (!tagLevelFilter.value) return list;
  if (tagLevelFilter.value === '__NONE__') return list.filter(v => !v.TAGLEVEL);
  return list.filter(v => v.TAGLEVEL === tagLevelFilter.value);
});

const refrash = () => {
  tagLevelFilter.value = '';
  doDataQuery();
  props.chooseHandle('', '');
  currentIdRef.value = '';
}

/**
 * 删除一条-事件
 * @param row 选定行数据
 */
const dataDeleteClick = (row: { ID: string }) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete([row.ID]);
    }).catch(() => { });
}
/**
 * 后台批量删除--HTTP(DELETE)
 * @param ids
 */
const doDataDelete = (ids: string[]) => {
  Farm2Request.submit(
    'api/skctagcategory/batch',
    RequestTypeEnum.delete,
    loadingFlag, ids
  ).then(() => {
    doDataQuery();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 打开数据更新窗口-事件
 * @param row 选定行数据
 */
const dataEditClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
}
/**
 * 打开数据创建窗口-事件
 */
const openDataFormClick = () => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType() } });
}
/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Farm2Request.search('api/skctagcategory/query', Object.assign(dataQuery, query), loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}
const setCurrentId = (id: string, name: string) => {
  currentIdRef.value = id;
  props.chooseHandle(id, name);
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  //页面加载后调用默认查询事件
  doDataQuery();
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  })
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
onBeforeUnmount(() => {
  eventBus.all.clear();//移除事件总线
})
//设置当前菜单
defineExpose({
  setCurrentId,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc_for_node_out {
  font-size: 14px;
  border-bottom: 1px dashed #cccccc;

  .skc_for_node {
    padding: 8px 20px;
    margin: 8px;
    border-radius: 14px;
    cursor: pointer;
    color: #666666;
    display: flex;

    .skc_num {
      font-size: 12px;
      margin-right: 20px;
      color: var(--el-skc-theme-h-color);
    }
  }

  .skc_for_node.current {
    background-color: var(--el-skc-theme-gray-color);
    color: #666666;
    font-weight: 700;
  }

  .skc_for_node:hover {
    color: #666666;
    background-color: var(--el-skc-theme-gray-color);
  }

  .skc_for_node.current:hover {
    background-color: var(--el-skc-theme-gray-color);
    color: #666666;
  }
}


.skc_short_button {
  margin: 4px;
}
</style>
