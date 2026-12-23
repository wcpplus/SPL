<template>
  <!--在当前位置展示预览文件，一般用于资源知识附件展示-->
  <!-- 下载按钮受知识分类的附件下载权限（KnowPopKeyEnum.fileDownload）控制，与侧边栏 file_view_win.vue 保持一致 -->
  <el-affix v-if="props.hasDownload && pop.download" :offset="props.hasHead ? 58 : 58">
    <div style="background-color: #ffffff;text-align: center;padding: 8px;opacity:0.9;">
      <el-button @click="downloadFile(file.id)" style="width: 50% ;opacity: 1;" type="primary"
        icon="Download">下载文件</el-button>
    </div>
  </el-affix>
  <div style="margin-top: 0px;border-radius: 8px; overflow: hidden;">
    <view_all v-if="isLoaded" :fileid="file.id" :is-know-view="true" :extend-file-id="file.extendFile.id"
      :file-model="file.extendFile.filemodel" :scroll-able="false"></view_all>
  </div>
</template>
<script lang="ts" setup>
import view_all from '@/views/file_view/view_all.vue'
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import { reactive, ref, type PropType } from 'vue';
import farmRoutUtils from '@/hook/farmRoutUtils';
import farmPermissionUtils from '@/hook/farmPermissionUtils';
import { KnowPopKeyEnum } from '@/types/knows/KnowPopKeyEnum';
const file = reactive({ title: '', id: '', stateTitle: '', size: 0, extendFile: { filemodel: '', id: '' } });
const isLoaded = ref(false);
const props = defineProps({
  hasHead: {
    type: Boolean,
    required: false,
    default: true
  },
  hasDownload: {
    type: Boolean,
    required: false,
    default: true
  },
  //分享 key：分享链接场景下匿名访客拿不到当前用户的 pop 权限，需按"分享人已让渡权限"处理，与 file_view_win.vue 保持一致
  shareKey: {
    type: String,
    required: false
  },
  //分享场景下由 /api/wknow/share 下发的分享人 pop 权限集合。
  //分享 = 让渡分享人已有的权限：分享人没有的权，前端就不该在分享页显示对应按钮。
  //堵住"无下载权用户给自己分享一条知识即可绕过下载权限"的漏洞。
  sharePops: {
    type: Array as PropType<string[]>,
    required: false,
    default: () => [] as string[]
  },
});
const pop = reactive({
  download: false
});
const loadView = (fileid: string, knowid: string) => {
  farmPermissionUtils.loadKnowPops(knowid, KnowPopKeyEnum.fileDownload, (isHave: boolean) => {
    //加载知识的下载权限；分享场景按分享人是否让渡了 FILE_DOWNLOAD 判断，与 file_view_win.vue 口径一致
    if (props.shareKey) {
      pop.download = props.sharePops.includes(KnowPopKeyEnum.fileDownload);
    } else {
      pop.download = isHave;
    }
  });
  isLoaded.value = false;
  if (!fileid) {
    return;
  }


  //加载附件信息
  farm2Request.submit('api/wfile/info', RequestTypeEnum.post, null, { id: fileid }).then((response: DataResponse) => {
    const fileview = (response.data) as { title: string, stateTitle: string, size: number, extendFile: { filemodel: string, id: string } };
    file.title = fileview.title;
    //展示下载按钮
    file.id = fileid;
    file.size = fileview.size;
    //预览文件状态
    file.stateTitle = fileview.stateTitle;
    //是否有预览文件
    if (fileview.extendFile) {
      //展示预览内容
      file.extendFile.id = fileview.extendFile.id;
      file.extendFile.filemodel = fileview.extendFile.filemodel;
    }
    isLoaded.value = true;
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
};
/**
 * 下载附件
 */
const downloadFile = (fileid: string) => {
  if (fileid) {
    farmRoutUtils.downloadFile(fileid);
    notice.byInfo("请等待附件下载完成");
  }
}
//---------------------------------------------------
defineExpose({
  loadView
});
</script>

<style scoped>
/* 全局样式 */
.header {
  padding: 20px;
  font-size: 18px;
  display: flex;
  align-items: center;
  color: #555555;
  font-weight: 700;
}

.header img {
  height: 32px;
  width: 32px;
  margin-right: 20px;
}

.content {
  height: calc(100vh - 170px);
  border-radius: 1em;
  background-color: #ffffff;
  margin: 20px;
  margin-bottom: 0px;
  margin-top: 0px;
  overflow: auto;
}

.content .message {
  color: #999999;
  font-size: 14px;
}

.content ul {
  margin-left: -10px;
  line-height: 3em;
  padding-top: 20px;
}

.footer {
  font-size: 12px;
  padding: 20px;
}

.input-container {
  background-color: #ffffff;
  border: 1px solid #dddddd;
  border-radius: 8px 22px 22px 8px;
  padding: 10px;
  text-align: center;
}

.skc-chart-input {
  border: none !important;
  outline: none !important;
  resize: none;
  width: 200px;
  color: #555555;
}

.skc-chart-input:focus {
  border-color: transparent !important;
}
</style>
