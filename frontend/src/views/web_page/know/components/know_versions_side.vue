<template><!--知识预览-->
  <el-drawer class="farm2-data-form" :destroy-on-close="true" direction="ltr"
    style="padding: 0px; max-width: 90%;background-color: var(--el-farms-win-bg-color);" v-model="formCtrl.isDrawerOpen"
    :append-to-body="true" :with-header="false" size="400px">
    <div class="header">
      <el-icon style="color: #ff5e34;font-size: 32px;font-weight: 700;margin-right: 20px;">
        <Files />
      </el-icon>
      <span>历史版本</span>
    </div>
    <div style="padding: 10px;padding-top: 0px;">
      <el-timeline style="max-width: 320px" v-loading="loadingFlag">
        <el-timeline-item center hollow :type="node.current ? 'success' : 'info'" v-for="node in versions"
          :key="node.id" :timestamp="farmViewUtils.formatDateTimeToNew(node.ctime)" placement="top">
          <div :class="node.current ? 'skc_version current' : 'skc_version '">
            <div>
              <span class="skc_name">{{ node.cusername }}</span><span class="skc_time">{{
                farmViewUtils.formatDateTime(node.ctime) }}</span>
            </div>
            <div class="skc_note">
              {{ node.pcontent }}
            </div>
            <div v-if="!node.current" style="text-align: right;margin-top: 8px;">
              <el-button size="small" type="primary"
                @click="openVersionView(node.id, node.cusername + '  ' + farmViewUtils.formatDateTime(node.ctime))"
                round plain title="查看此版本">查看</el-button>
              <el-button v-if="(props.knowPop as KnowPop).edit&&useUserInfo.isLogin" size="small" type="danger"
                @click="updateToVersion(node.id)" round plain title="更新到此版本">更新</el-button>
            </div>
          </div>
        </el-timeline-item>
      </el-timeline>
    </div>
  </el-drawer>
  <know_view_side :title="currentVersionTitleRef" ref="sideKnowViewRef"></know_view_side>
  <!-- 更新到版本：弹窗编辑（/knowEdit 路由已删除） -->
  <know_creat_win ref="knowCcreatWinRef"></know_creat_win>
</template>
<script setup lang="ts">
import know_view_side from './know_view_side.vue';
import Know_creat_win from './know_creat_win.vue';
import { reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { KnowVersion } from '@/types/knows/KnowVersion';
import farmViewUtils from '@/hook/farmViewUtils';
import type { KnowPop } from '@/types/knows/KnowPop';
import { useUserInfoStore } from '@/store/useUserInfoStore.ts';
const useUserInfo = useUserInfoStore();
const loadingFlag = ref(false);//加载中遮罩
const sideKnowViewRef = ref();
const knowCcreatWinRef = ref();
const versions: Array<KnowVersion> = reactive([]);
const currentVersionTitleRef = ref('');
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
});

const props = defineProps({
  knowid: {
    type: String,
    required: true
  },
  knowPop: {
    type: Object,
    required: true
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>


const loadVersion = () => {
  farm2Request
    .submit('api/wknow/versions', RequestTypeEnum.post, loadingFlag, { id: props.knowid })
    .then((response: DataResponse) => {
      Object.assign(versions, response.data)
    }).catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}
/**
 * 打开版本内容
 */
const openVersionView = (versionId: string, title: string) => {
  currentVersionTitleRef.value = "版本内容：" + title;
  sideKnowViewRef.value.openWin(true, props.knowid, versionId);
}

/**
 * 更新到版本
 * @param versionId
 * @param title
 */
const updateToVersion = (versionId: string) => {
  // /knowEdit 路由已删除，统一弹窗编辑（加载指定版本内容）
  knowCcreatWinRef.value.openWin(true, props.knowid, versionId);
}




/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (isOpen: boolean) => {
  formCtrl.isDrawerOpen = isOpen;
  loadVersion();
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.header {
  padding: 20px;
  font-size: 18px;
  display: flex;
  align-items: center;
  color: #555555;
  font-weight: 700;

  img {
    height: 32px;
    width: 32px;
    margin-right: 20px;
  }
}

.skc_version {
  font-size: 12px;
  color: #999999;
  background-color: #ffffff;
  padding: 20px;
  border-radius: 20px;

  .skc_name {
    font-weight: 700;
  }

  .skc_time {
    margin-left: 20px;
  }

  .skc_note {
    margin-top: 10px;
    color: var(--bs-orange);
  }
}

.skc_version.current {

  border: 1px solid var(--bs-green);

  .skc_note {
    margin-top: 10px;
    color: var(--bs-green);
  }
}
</style>
