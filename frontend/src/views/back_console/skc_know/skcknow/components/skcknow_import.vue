<template>
  <!--
  知识导入
  <skcknow_import title="知识导入" ref="knowImportRef"></skcknow_import>
  import skcknow_import from './components/skcknow_import.vue';
  const knowImportRef = ref();
  -->
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">{{ props.title }}</div>
    <div style="padding: 20px;background-color: #ffffff;" v-loading="loadingFlag">
      <el-collapse v-model="activeIndexRef" accordion>
        <el-collapse-item title="从默认目录导入" name="1">
          <div>
            {{ importInfo.path }}
          </div>
          <div>
            <b>（当前仅支持wcp导出的知识）</b>请将wcp导出的知识放入此目录中，然后通过下方按钮导入
          </div>

          <div v-if="importInfo.msg" style="margin-bottom: 8px;color: green;">{{ importInfo.msg }}</div>
          <div title="文件扫描进度" v-if="processState.isShow">
            <el-progress :percentage="processState.percent" :stroke-width="15" striped striped-flow :duration="10" />
          </div>
          <div style="padding-top: 20px;">
            <el-button type="info" @click="scanFiles">扫描导入内容</el-button>
            <el-button type="success" @click="importFiles">开始导入</el-button>
          </div>
        </el-collapse-item>
      </el-collapse>
    </div>
    <div style="padding: 20px;font-size: 14px;color: #666666;">
      <b>注意事项:</b>
      <ul style="">
        <li>所有正文字体大小将被统一为标准大小</li>
        <li>所有正文下划线格式将被去除</li>
        <li>表格样式无法完整还原，请导入后评估导入效果</li>
      </ul>
    </div>
  </el-drawer>
</template>
<script setup lang="ts">
import { onMounted, onUnmounted, reactive, ref } from 'vue';
const activeIndexRef = ref('1');
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import farmProcessUtils from '@/hook/farmProcessUtils';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const loadingFlag = ref(false);//加载中遮罩
const importInfo = reactive({ path: '', key: '', msg: '' });//知识导入信息：入目录等
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
});
const props = defineProps({
  title: {
    type: String,
    required: true
  }
});
let eventSource: EventSource | null;
let eventSourceImport: EventSource | null;
const processState = reactive({
  isShow: false,
  percent: 1,
  msg: ''
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 开始异步扫描导入内容
 */
const scanFiles = () => {
  farm2Request.submit('api/knowImport/filesScan', RequestTypeEnum.post, loadingFlag).then((response: DataResponse) => {
    Object.assign(importInfo, response.data);
    eventSource = farmProcessUtils.processHandle(importInfo.key, 'IMPORT_KNOW', (msg: string, percent: number) => {
      Object.assign(processState, { isShow: true, 'msg': msg, 'percent': percent })
      importInfo.msg = processState.msg;
      if (processState.percent >= 100) {
        Object.assign(processState, { isShow: false, 'msg': '', 'percent': 0 });
      }
    });
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}
/**
 * 导入知识
 */
const importFiles = () => {
  farm2Request.submit('api/knowImport/doimport', RequestTypeEnum.post, loadingFlag).then((response: DataResponse) => {
    Object.assign(importInfo, response.data);
    eventSourceImport = farmProcessUtils.processHandle(importInfo.key, 'IMPORT_KNOW', (msg: string, percent: number) => {
      Object.assign(processState, { isShow: true, 'msg': msg, 'percent': percent })
      importInfo.msg = processState.msg;
      if (processState.percent >= 100) {
        Object.assign(processState, { isShow: false, 'msg': '', 'percent': 0 });
        notice.bySuccess("导入完成");
      }
    });
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

/**
 * 初始化目录导入功能
 *
 */
const initDirImport = () => {
  //从后台调用默认导入目录
  farm2Request.submit('api/knowImport/info', RequestTypeEnum.post, loadingFlag).then((response: DataResponse) => {
    Object.assign(importInfo, response.data);  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
};

/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (isOpen: boolean) => {
  formCtrl.isDrawerOpen = isOpen;
}
onMounted(() => {
  if (activeIndexRef.value == '1') {
    initDirImport();
  }
})
onUnmounted(() => {
  if (eventSource) {
    eventSource.close();
  }

  if (eventSourceImport) {
    eventSourceImport.close();
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
