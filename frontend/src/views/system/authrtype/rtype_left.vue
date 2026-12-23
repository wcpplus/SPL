<template>
  <div style="margin: 0px 0px 0px 0px;height: 100%;background-color: #ffffff;border-radius: 16px;overflow: hidden;">
    <div style="padding: 16px 20px;background-color: var(--el-skc-theme-color);
      font-size: 14px;color:#ffffff;display: flex;padding-bottom: 12px;">
      <div style="">角色类别</div>
      <div style="margin-left: auto;display: flex;">
        <el-button size="small" @click="refrash" icon="Refresh" round>刷新</el-button>
        <el-button v-if="!props.isView" icon="Plus" style="width: 100%;" size="small" @click="openDataFormClick"
          round>添加类别</el-button>
      </div>
    </div>
    <div style="min-height: 300px; overflow: auto; max-height:calc(100vh - 300px); " v-loading="loadingFlag">
      <div class="rtype_for_node_out">
        <div class="rtype_for_node" @click="refrash">
          <div><el-icon style="top: 2px;margin-right: 4px;">
              <Refresh />
            </el-icon>全部</div>
        </div>
      </div>
      <div class="rtype_for_node_out" v-for="value in dataResult.data" :key="value.ID">
        <div class="rtype_for_node" :class="currentIdRef == value.ID ? 'current' : ''"
          @click="setCurrentId(value.ID, value.NAME)">
          <div>{{ value.NAME }}</div>
          <div style="margin-left: auto;" v-if="!props.isView">
            <span v-if="value.ROLENUM > 0" class="rtype_num"> {{ value.ROLENUM }}</span>

            <el-popover class="box-item" placement="bottom">
              <div>
                <div class="rtype_short_button"> <el-button @click="dataEditClick(value)" style="width: 100%;"
                    type="primary" size="small" round>修改类别</el-button></div>
                <div class="rtype_short_button"> <el-button style="width: 100%;" type="danger" size="small" round
                    @click="dataDeleteClick(value)">删除类别</el-button></div>
              </div>
              <template #reference> <el-button size="small" icon="MoreFilled" circle link /></template>
            </el-popover>
          </div>
        </div>
      </div>
      <Web_null_know tip="暂无数据" v-if="dataResult.totalSize <= 0"></Web_null_know>
    </div>
  </div>
  <!--数据实体表单-->
  <Authrtype_form_data></Authrtype_form_data>
</template>
<script setup lang="ts">
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import notice from '@/components/msg/FarmNotice';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref, type PropType } from 'vue';
import farmQueryUtils from '@/hook/farmQueryUtils';
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import { getCreatType, getUpdateType, type FormParam } from '@/types/commons/FormType';
import { ElMessageBox } from 'element-plus';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import Web_null_know from '@/views/web_page/components/web_null_know.vue';
import Authrtype_form_data from './components/authrtype_form_data.vue';
const currentIdRef = ref('');
const eventBus = mitt();//事件总线
const loadingFlag = ref(true);//加载中遮罩
const dataQuery: DataQuery = reactive({});//查询条件
const dataResult: DataResult<{ ID: string, NAME: string, ROLENUM: number }> = reactive(farmQueryUtils.getDefaultResult()) as DataResult<{ ID: string, NAME: string, ROLENUM: number }>;//数据查询结果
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

const refrash = () => {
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
    'api/authrtype/batch',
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
  Farm2Request.search('api/authrtype/query', Object.assign(dataQuery, query), loadingFlag)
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
/**
 * 仅刷新类别列表（含角色数量），不清空当前选中（供角色增删/移动后调用）
 */
const refreshNums = () => {
  doDataQuery();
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
  refreshNums,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.rtype_for_node_out {
  font-size: 14px;
  border-bottom: 1px dashed #cccccc;

  .rtype_for_node {
    padding: 8px 20px;
    margin: 8px;
    border-radius: 14px;
    cursor: pointer;
    color: #666666;
    display: flex;

    .rtype_num {
      font-size: 12px;
      margin-right: 20px;
      color: var(--el-skc-theme-h-color);
    }
  }

  .rtype_for_node.current {
    background-color: var(--el-skc-theme-gray-color);
    color: #666666;
    font-weight: 700;
  }

  .rtype_for_node:hover {
    color: #666666;
    background-color: var(--el-skc-theme-gray-color);
  }

  .rtype_for_node.current:hover {
    background-color: var(--el-skc-theme-gray-color);
    color: #666666;
  }
}


.rtype_short_button {
  margin: 4px;
}
</style>
