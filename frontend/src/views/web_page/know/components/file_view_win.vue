<template>
  <el-drawer v-model="isOpenWin" style="background-color: var(--el-farms-win-bg-color);max-width: 100%;"
    class="farm2-data-form" :append-to-body="true" :with-header="false" :size="isFullScreen ? '100%' : winWidth">
    <div class="header" v-if="!isFullScreen">
      <img src="/icon/file.png" alt="AI Icon" />
      <div style=" white-space: nowrap;  overflow: hidden; text-overflow: ellipsis;">
        {{ file.title }}
      </div>

      <!-- 移动端：抽屉宽度已封顶屏幕 100%，最大化是无效操作且会藏起底部关闭入口，直接给关闭按钮 -->
      <el-button v-if="isMobile" style="margin-left: auto; " @click="() => { isOpenWin = false; }"
        plain icon="Close" round>关闭</el-button>
      <el-button v-else-if="showView" style="margin-left: auto; " @click="() => { isFullScreen = true; }"
        plain icon="FullScreen" round>最大化</el-button>
    </div>
    <div class="content" v-loading="loadingFlag" :style="{ height: contentHeight }">

      <el-button v-if="isFullScreen" style="margin-left: auto;z-index: 999; position: absolute; top: 6px;right: 28px;"
        @click="onMaximizeBarClick" plain icon="Close" round>
        {{ enteredAsMaximize ? '关闭' : '还原' }}
      </el-button>

      <div class="message" v-if="!showView" style="padding: 20px;">
        <div style="margin-top: 20px;"> 文件大小： {{ farmFileUnitTools.getFileSizeTitle(file.size) }}</div>
        <div style="line-height: 1.7em;">
          预览文件处理状态： {{ file.stateTitle }} <span v-if="file.state === '9' && props.managePop">,<el-link type="primary"
              style="color: var(--el-color-success);" underline="never"
              @click="showViewPdfRef = true">上传一个pdf</el-link>
            文件，以替代当前附件进行预览</span>
          <div title="预览文件转换进度" v-if="processState.isShow"> &nbsp;|&nbsp;{{
            processState.msg }}
          </div>
          <div title="预览文件转换进度" v-if="processState.isShow">
            <el-progress :percentage="processState.percent" :stroke-width="15" striped striped-flow :duration="10" />
          </div>
        </div>
      </div>
      <div v-if="file.state === '9' && props.managePop" style="padding-right: 16px;">
        <File_upload_box v-if="showViewPdfRef" :tip="'为预览失败文件添加PDF预览文件'" :multiple="false" model="FILE"
          :ex-names="['pdf']" :show-history="false" :max-size="10000000" :success-handle="(data: any) => {
            //将返回的文件，上传为预览文件 form.imgid = data.data.id;
            farmClientUtils.postObject('api/wfile/bindViewFile', { id1: file.id, id2: data.data.id }, () => {
              isOpenWin = false;
            });
          }" :error-handle="(data: any) => {
            notice.byError(data.message);
          }"></File_upload_box>
      </div>
      <div class="message" v-if="showView" style="height: 100%;">
        <view_all :fileid="file.id" :is-know-view="true" :extend-file-id="file.extendFile.id" :max-win="isFullScreen"
          :file-model="file.extendFile.filemodel"></view_all>
      </div>
    </div>
    <div class="footer" v-loading="loadingFlag" v-if="!isFullScreen">
      <div class="input-container">
        <el-button v-if="pop.download" style="width: 30%;min-width: 100px;" @click="downFile()" type="primary"
          icon="Download" round>下载附件</el-button>
        <el-button v-if="props.managePop && file.id != file.viewFileId" style="width: 30%;min-width: 100px;"
          @click="delViewFile()" type="danger" plain icon="Delete" round>删除预览</el-button>
        <el-button style="width: 30%;min-width: 100px;" @click="() => { isOpenWin = false; }" type="info" plain
          icon="Close" round>关闭窗口</el-button>
      </div>
    </div>
  </el-drawer>
</template>
<script lang="ts" setup>
import view_all from '@/views/file_view/view_all.vue'
import { computed, onUnmounted, reactive, ref, type PropType } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import farmRoutUtils from '@/hook/farmRoutUtils';
import farmFileUnitTools from '@/hook/farmFileUnitTools';
import farmProcessUtils from '@/hook/farmProcessUtils';
import farmPermissionUtils from '@/hook/farmPermissionUtils';
import { KnowPopKeyEnum } from '@/types/knows/KnowPopKeyEnum';
import File_upload_box from '@/views/system/resourcefile/components/file_upload_box.vue';
import farmClientUtils from '@/hook/farmClientUtils';
import { useDeviceStore } from '@/store/useDeviceStore';
// 移动端（含微信内置浏览器）判断：应用启动时 main.ts 调 detectDevice() 按 UA 识别
const deviceStore = useDeviceStore();
const isMobile = computed(() => deviceStore.$state.isMobile);
const props = defineProps({
  shareKey: {
    type: String,
    required: false
  },
  //分享场景下由 /api/wknow/share 下发的分享人 pop 权限集合；分享 = 让渡分享人已有的权限。
  //非分享场景不需要传；分享场景下未包含 FILE_DOWNLOAD/FILE_VIEW 就不放通对应按钮，堵住"分享绕过下载权限"漏洞。
  sharePops: {
    type: Array as PropType<string[]>,
    required: false,
    default: () => [] as string[]
  },
  knowId: {
    type: String,
    required: false
  },
  managePop: {
    type: Boolean,
    required: false,
    default: false,
  }
});
const showViewPdfRef = ref(false);
//------------------------------------------------------------------------------------
const contentHeight = computed(() => {

  return `calc(100vh - ${isFullScreen.value ? 8 : 124}px)`;

});
const isOpenWin = ref(false);
const pop = reactive({
  download: false
});
//预览文件转换进度
const processState = reactive({
  isShow: false,
  percent: 1,
  msg: ''
});

const isFullScreen = ref(false);
// 记录侧栏是否以"最大化"方式打开（嵌入预览点"在侧栏中打开"时 true）。
// true 时右上角显示"关闭"按钮（点击直接关整个侧栏，回嵌入态）；
// false 时显示"还原"按钮（点击退到 1000 宽默认状态）。普通侧栏打开默认 false 行为不变。
const enteredAsMaximize = ref(false);

// 最大化条上的按钮点击：进入方式不同则动作不同
// - 以 maximize 进入：右上角"关闭"——彻底关侧栏（isOpenWin=false + isFullScreen=false）
// - 以普通进入：右上角"还原"——退到默认 1000 宽（仅 isFullScreen=false，isOpenWin 保持 true）
const onMaximizeBarClick = () => {
  if (enteredAsMaximize.value) {
    isOpenWin.value = false;
    isFullScreen.value = false;
  } else {
    isFullScreen.value = false;
  }
};
const isReloading = ref(false);
const winWidth = ref('350px')
const loadingFlag = ref(false);//加载中遮罩
const showView = ref(false);
const file = reactive({ title: '', id: '', stateTitle: '', state: '', viewFileId: '', size: 0, extendFile: { filemodel: '', id: '' } });
let eventSource: EventSource | null;

const openWin = (fileid: string, knowid: string, isview?: boolean, maximize?: boolean) => {
  showViewPdfRef.value = false;
  // 👇 新增：关闭上一个文件的 SSE 监听
  if (eventSource) {
    eventSource.close();
    eventSource = null;
    processState.isShow = false; // 可选：清空进度状态
  }
  if (isview == null) {
    isview = true;
  }
  if (!knowid && props.knowId) {
    knowid = props.knowId;
  }
  isOpenWin.value = true;
  showView.value = false;
  winWidth.value = "300px";
  // 第 4 参数 maximize=true 时直接进入 100% 宽最大化模式（用于嵌入预览点"在侧栏中打开"时直接全屏）
  // 默认 false（兼容其他调用方，行为不变）
  isFullScreen.value = !!maximize;
  // 记录进入方式：以 maximize 进入时右上角显示"关闭"按钮（彻底关侧栏回嵌入态），
  // 普通进入时显示"还原"按钮（退到 1000 宽默认状态）。
  enteredAsMaximize.value = !!maximize;
  //加载附件信息
  farm2Request.submit('api/wfile/info', RequestTypeEnum.post, loadingFlag, { id: fileid }).then((response: DataResponse) => {
    const fileview = (response.data) as { viewFileId: string, title: string, state: string, stateTitle: string, size: number, extendFile: { filemodel: string, id: string } };
    file.title = fileview.title;
    file.state = fileview.state;
    file.viewFileId = fileview.viewFileId;
    //展示下载按钮
    file.id = fileid;
    file.size = fileview.size;
    //预览文件状态
    file.stateTitle = fileview.stateTitle;
    //是否有预览文件
    if (fileview.extendFile && isview) {
      //是否拥有预览权限：非分享按当前用户 pop 判断；分享则按"分享人是否让渡了 FILE_VIEW"判断
      farmPermissionUtils.loadKnowPops(knowid, KnowPopKeyEnum.fileView, (isHave: boolean) => {
        //待审核知识没有 knowid，走无 knowid 分支放通
        const canView = props.shareKey
          ? props.sharePops.includes(KnowPopKeyEnum.fileView)
          : isHave;
        if (canView || !knowid) {
          winWidth.value = "1000px";
          //展示预览内容
          file.extendFile.id = fileview.extendFile.id;
          file.extendFile.filemodel = fileview.extendFile.filemodel;
          showView.value = true;
        }
      });
    }
    if (knowid) {
      farmPermissionUtils.loadKnowPops(knowid, KnowPopKeyEnum.fileDownload, (isHave: boolean) => {
        //分享场景按"分享人是否让渡了 FILE_DOWNLOAD"决定；否则按当前访问者自身权限。
        //这样即便分享人自己没有下载权，他自建的分享链接也不会显示下载按钮，堵住"自己给自己分享绕权"漏洞。
        if (props.shareKey) {
          pop.download = props.sharePops.includes(KnowPopKeyEnum.fileDownload);
        } else {
          pop.download = isHave;
        }
      });
    } else {
      pop.download = true;
    }
    if (!fileview.extendFile && (fileview.state == '1' || fileview.state == '0')) {
      //加载附件处理进度
      eventSource = farmProcessUtils.processHandle(file.viewFileId, 'CONVERT_EXFILE', (msg: string, percent: number) => {
        processState.isShow = true;
        processState.msg = msg;
        processState.percent = percent;
        if (processState.percent >= 100 && !isReloading.value) {
          isReloading.value = true;
          setTimeout(() => {
            openWin(fileid, knowid, isview);
            isReloading.value = false;
          }, 500);
        }
      });
    }
  }).catch((msg: string) => {
    notice.byError(msg);//报错
    isOpenWin.value = false;
  });
};
const delViewFile = () => {
  farmClientUtils.postObject('api/wfile/bindViewFile', { id1: file.id, id2: '' }, () => {
    isOpenWin.value = false;
  });
}
const downFile = () => {
  farmRoutUtils.downloadFile(file.id);
}
//---------------------------------------------------

onUnmounted(() => {
  eventSource?.close();
  eventSource = null; // 显式置空
});


defineExpose({
  openWin
});
</script>

<style scoped>
/* 全局样式 */
.header {
  padding: 10px;
  font-size: 16px;
  height: 42px;
  overflow: hidden;
  display: flex;
  align-items: center;
  color: #555555;
  font-weight: 700;
}

.header img {
  height: 24px;
  width: 24px;
  margin-right: 20px;
}

.content {
  border-radius: 1em;
  background-color: #ffffff;
  margin: 20px;
  margin-bottom: 4px;
  margin-top: 4px;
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
  padding: 10px;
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
