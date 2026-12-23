<template>
  <div>
    <el-tabs :tab-position="'left'" v-model="sourceModelRef" class="demo-tabs"
      :class="{ 'hide-tab-header': props.hideTabHeader }">
      <el-tab-pane :label="props.showHistory ? '上传' : '上传'" name="upload">
        <div class="upload-area" v-loading="isLoading" element-loading-custom-class="upload-loading-mask">
          <el-upload :before-upload="handleBeforeUpload" :show-file-list="false" class="upload-demo" drag
            :http-request="handleUpload" :multiple="props.multiple">
            <el-icon v-if="props.model == 'IMG'" class="el-icon--upload">
              <PictureFilled />
            </el-icon>
            <el-icon v-if="props.model == 'VEDIO'" class="el-icon--upload">
              <VideoPlay />
            </el-icon>
            <el-icon v-if="props.model == 'AUDIO'" class="el-icon--upload">
              <Headset />
            </el-icon>
            <el-icon v-if="props.model == 'FILE'" class="el-icon--upload"><upload-filled /></el-icon>
            <div class="el-upload__text">
              拖动文件到此或 <em>点击上传</em>
            </div>
            <div class="el-upload__tip"
              style="font-size: 12px;color: #aaaaaa;line-height: 1.7em;overflow-wrap: break-word;">
              <div v-if="props.tip">{{ props.tip }}</div>
              支持附件类型{{ fileLimit.exNames ? fileLimit.exNames.join(',') : config.exnames }}，
              附件大小{{ fileLimit.maxSize ? (fileLimit.maxSize / 1024 / 1024).toFixed(2) : (config.filesize / 1024 /
                1024).toFixed(2) }}mb {{ props.multiple ? '多选' : '单选' }}
            </div>
          </el-upload>
        </div>
        <div class="upload-progress-list" style="max-width: 100%;overflow:auto;">
          <div v-for="state in uploadfiles" :key="state.index" style="max-width: 100%;overflow:auto;">
            <el-progress :percentage="state.pnum">
              <el-button text :title="state.name">{{ state.name.length > 5 ? state.name.substring(0, 5) + '...' :
                state.name
              }}上传中...</el-button>
            </el-progress>
          </div>
        </div>
      </el-tab-pane>
      <el-tab-pane label="历史" name="history"
        v-if="props.showHistory && fileLimit.exNames && fileLimit.maxSize && fileLimit.exNames.length > 0">
        <File_history_choose ref="historyRef" :show-search-box="props.showSearchBox"
          :ex-names="fileLimit.exNames ? fileLimit.exNames : config.exnames.split(',')" :model="props.model"
          :max-size="fileLimit.maxSize ? fileLimit.maxSize : config.filesize" :multiple="props.multiple"
          :success-handle="props.successHandle"></File_history_choose>
      </el-tab-pane>
      <!--页签头隐藏（hideTabHeader）时无切换入口，粘贴页签不渲染，避免不可达死页签（审查 L6）-->
      <el-tab-pane label="粘贴" name="paste"
        v-if="!props.hideTabHeader && (exNames?.includes('png') || exNames?.includes('jpg') || exNames?.includes('jpeg') || exNames?.includes('gif') || exNames == null)">
        <div class="paste-area" tabindex="0" ref="pasteAreaRef" @paste="handlePaste" @click="focusPasteArea"
          @dragover.prevent @drop.prevent="handleDrop">
          <div v-if="!pastePreview" class="paste-placeholder">
            <el-icon :size="36" style="color:#c0c4cc;">
              <DocumentCopy />
            </el-icon>
            <p v-if="!pasteTip" style="color:#606266;font-size:14px;">按 Ctrl+V 粘贴</p>
            <p v-if="pasteTip" style="color:#E6A23C;font-size:14px;">{{ pasteTip }}</p>
            <p style="color:#909399;font-size:12px;">支持粘贴截图、复制的图片或文件</p>
          </div>
          <div v-else class="paste-preview">
            <img v-if="pastePreview.type === 'image'" :src="pastePreview.url"
              style="max-width:100%;max-height:180px;border-radius:4px;" />
            <div v-else style="display:flex;align-items:center;gap:8px;">
              <el-icon :size="24" style="color:#409EFF;">
                <Document />
              </el-icon>
              <span style="font-size:13px;color:#303133;">{{ pastePreview.name }}</span>
            </div>
            <div style="margin-top:12px;display:flex;gap:8px;">
              <el-button type="primary" size="small" @click="uploadPastedFile"
                :loading="pasteUploading">确认上传</el-button>
              <el-button size="small" @click="clearPaste">清除</el-button>
            </div>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>
<script setup lang="ts">
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { onMounted, reactive, ref, type PropType } from 'vue';
import type { DataResponse } from "@/types/commons/DataResponse";
import type { FileUploadState } from '../utils/fileUploadState';
import farmConfig from '@/hook/farmConfig';
import File_history_choose from './file_history_choose.vue';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const config = reactive({ exnames: "", filesize: 1000 });
const sourceModelRef = ref('upload');
const sysConfig = useSystemConfigStore();
const isLoading = ref(false);//加载状态：true|false
const historyRef = ref();
const props = defineProps({
  showHistory: {
    type: Boolean,
    required: false,
    default: true,
  },
  successHandle: {
    // props.successHandle(response, uploadfiles.length);
    // （文件信息【 response.data as { id: string, filename: string, title: string };】，剩余文件数量【多文件上传时判断是否完成所有文件上传】）
    type: Function,
    required: true
  },
  updatingHandle: {
    type: Function,
    required: false
  },
  errorHandle: {
    type: Function,
    required: true
  },
  exNames: {
    type: Array<string>,
    required: false
  },
  maxSize: {
    type: Number,
    required: false
  },
  model: {
    type: String as PropType<'IMG' | 'VEDIO' | 'AUDIO' | 'FILE'>,
    required: true
  },
  multiple: {
    type: Boolean,
    required: true
  },
  tip: {
    type: String,
    required: false
  }, showSearchBox: {
    type: Boolean,
    required: false,
    default: true
  },
  /**
   * 上传端点（F3-3）：默认通用 api/files/upload（点码 files.upload，管理员口径）；
   * 全员场景传业务专属端点（如绩效 api/perfetask/attachment/upload，点码 perfEtask.upload 授 ROLE-EMP）。
   * 两处实际上传（拖拽/点选、粘贴）统一走此 prop，16 处旧消费不传=原行为零影响。
   */
  action: {
    type: String,
    required: false,
    default: 'api/files/upload'
  },
  /**
   * 隐藏页签头（F3-3 评分附件场景）：只剩「上传」单页签（showHistory=false 且无图片粘贴页）时，
   * 页签头无切换意义，传 true 隐藏整个 el-tabs 头、上传区撑满；默认 false，旧消费零影响。
   */
  hideTabHeader: {
    type: Boolean,
    required: false,
    default: false
  },
});

const fileLimit = reactive({
  exNames: [] as string[],
  maxSize: 0,
});



//缓存所有上传文件
const uploadfiles = reactive<FileUploadState[]>([]);

/**
 * 加载远程参数
 */
const loadParas = () => {
  let key = 'file';
  if (props.model == 'IMG') {
    key = 'img';
  }
  if (props.model == 'VEDIO' || props.model == 'AUDIO') {
    key = 'media';
  }
  if (props.model == 'FILE') {
    key = 'file';
  }
  if (props.exNames) {
    fileLimit.exNames = props.exNames;
  } else {
    farmConfig.loadPara('farm2.config.' + key + '.exnames', (val) => {
      const exnames = (val as string).split(',').map(s => s.trim()).filter(node => node);
      fileLimit.exNames = exnames;
    });
  } if (props.maxSize) {
    fileLimit.maxSize = props.maxSize;
  } else {
    farmConfig.loadPara('farm2.config.' + key + '.length.max', (val) => {
      const maxsize = (val as number);
      fileLimit.maxSize = maxsize;
    });
  }
}



//校验上传文件
function handleBeforeUpload(file: File) {
  // 校验扩展名
  if (fileLimit.exNames && fileLimit.exNames.length > 0) {
    const fileExtension = file.name.split('.').pop()?.toLowerCase();
    if (!fileExtension) {
      props.errorHandle({ message: '无法识别文件类型: ' + file.name });
      return false;
    }
    // 将配置中的扩展名也转为小写再比较（确保忽略大小写）
    const allowedExtensions = fileLimit.exNames.map(ext => ext.toLowerCase());
    const isValidFile = allowedExtensions.includes(fileExtension);
    if (!isValidFile) {
      props.errorHandle({ message: '文件类型不允许上传: ' + file.name });
      return false;
    }
  }
  if (fileLimit.maxSize) {
    if (file.size > fileLimit.maxSize) {
      const maxMB = (fileLimit.maxSize / 1024 / 1024).toFixed(1);
      const curMB = (file.size / 1024 / 1024).toFixed(2);
      props.errorHandle({ message: `文件超大（最大 ${maxMB}MB）: ${curMB}MB - ${file.name}` });
      return false;
    }
    if (file.size <= 0) {
      props.errorHandle({ message: '《' + file.name + '》文件内容不可为空' });
      return false;
    }
  }
  return true;
}

//通过index查找元素
function findByIndex(targetIndex: number, files: FileUploadState[]): FileUploadState | undefined {
  return files.find(item => item.index === targetIndex);
}
// 通过 index 删除元素
function removeByIndex(targetIndex: number, files: FileUploadState[]) {
  // 使用 findIndex 找到目标元素在数组中的索引
  const indexInArray = files.findIndex(item => item.index === targetIndex);
  if (indexInArray !== -1) {
    // 使用 splice 方法从数组中删除该元素
    files.splice(indexInArray, 1);
  }
}


const handleUpload = (option: { file: File }) => {
  const index = uploadfiles.length + 1;
  uploadfiles.push({
    name: option.file.name,
    index: index,
    pnum: 0,
  });
  if (props.updatingHandle) {
    //开始上传
    props.updatingHandle();
  }
  Farm2Request.uploadFile(props.action, isLoading, option.file, (pnum: number) => {
    if (pnum > 0) {
      if (findByIndex(index, uploadfiles)) {
        findByIndex(index, uploadfiles)!.pnum = pnum;
      }
    }
  }).then((response: DataResponse) => {
    //上传完成
    removeByIndex(index, uploadfiles);
    props.successHandle(response, uploadfiles.length);
    //showHistory=false 时历史页签不渲染、ref 恒空，可选链防 TypeError（审查 L3）
    historyRef.value?.loadHisFiles?.();
  }).catch((msg: Error) => {
    if (findByIndex(index, uploadfiles)) {
      const state = findByIndex(index, uploadfiles)
      props.errorHandle({ message: state?.name + msg.message });
    }
    removeByIndex(index, uploadfiles);
  });
}
onMounted(() => {
  sysConfig.getParameter("farm2.config.file.length.max", (value) => {
    config.filesize = value as number;
  });
  sysConfig.getParameter("farm2.config.file.exnames", (value) => {
    config.exnames = value as string;
  });
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  loadParas();
});

// ========== 粘贴上传功能 ==========
const pasteAreaRef = ref<HTMLElement>();
const pastePreview = ref<{ file: File; type: 'image' | 'file'; name: string; url: string } | null>(null);
const pasteUploading = ref(false);
const pasteTip = ref('');

const focusPasteArea = async () => {
  pasteAreaRef.value?.focus();
  pasteTip.value = '';
  // 尝试通过 Clipboard API 直接读取剪切板文件
  try {
    if (navigator.clipboard && typeof navigator.clipboard.read === 'function') {
      const clipboardItems = await navigator.clipboard.read();
      for (const item of clipboardItems) {
        const imageType = item.types.find(t => t.startsWith('image/'));
        if (imageType) {
          const blob = await item.getType(imageType);
          const ext = imageType.split('/')[1] || 'png';
          const file = new File([blob], '粘贴图片.' + ext, { type: imageType });
          setPasteFile(file);
          return;
        }
      }
      pasteTip.value = '剪切板中没有图片，请先复制图片后再试';
    } else {
      pasteTip.value = '请使用 Ctrl+V 粘贴';
    }
  } catch {
    pasteTip.value = '请使用 Ctrl+V 粘贴';
  }
};

const handlePaste = (e: ClipboardEvent) => {
  const items = e.clipboardData?.items;
  if (!items) return;
  for (let i = 0; i < items.length; i++) {
    const item = items[i];
    if (item.kind === 'file') {
      const file = item.getAsFile();
      if (file) {
        setPasteFile(file);
        return;
      }
    }
  }
};

const handleDrop = (e: DragEvent) => {
  const files = e.dataTransfer?.files;
  if (files && files.length > 0) {
    setPasteFile(files[0]);
  }
};

const setPasteFile = (file: File) => {
  if (!handleBeforeUpload(file)) return;
  const isImage = file.type.startsWith('image/');
  pastePreview.value = {
    file,
    type: isImage ? 'image' : 'file',
    name: file.name || ('粘贴图片.' + (file.type.split('/')[1] || 'png')),
    url: isImage ? URL.createObjectURL(file) : '',
  };
};

const clearPaste = () => {
  if (pastePreview.value?.url) {
    URL.revokeObjectURL(pastePreview.value.url);
  }
  pastePreview.value = null;
};

const uploadPastedFile = () => {
  if (!pastePreview.value) return;
  pasteUploading.value = true;
  const file = pastePreview.value.file;
  Farm2Request.uploadFile(props.action, isLoading, file, () => { })
    .then((response: DataResponse) => {
      pasteUploading.value = false;
      clearPaste();
      props.successHandle(response, 0);
    }).catch((msg: Error) => {
      pasteUploading.value = false;
      props.errorHandle({ message: '粘贴上传失败: ' + msg.message });
    });
};

</script>
<style scoped>
/* 样式可以根据需要添加 */
:deep(.el-upload .el-upload-dragger) {
  padding-top: 10px;
}

:deep(.el-tabs .el-tabs__item) {
  padding: 0px 10px;
  padding-left: 0px;


}

:deep(.el-tabs--left .el-tabs__header.is-left) {
  margin-right: 8px;
}

/*单页签场景隐藏整个页签头，上传区自然撑满（el-tabs 为 flex 布局，header 消失后 content 占满）*/
:deep(.hide-tab-header.el-tabs .el-tabs__header) {
  display: none;
}

/* 自定义加载遮罩类，降低遮罩 z-index，避免覆盖外层进度条 */
:deep(.upload-loading-mask) {
  z-index: 1000 !important;
}

.upload-progress-list {
  position: relative;
  z-index: 2000;
}

.paste-area {
  border: 1px dashed #dcdfe6;
  border-radius: 8px;
  padding: 10px 20px;
  text-align: center;
  cursor: pointer;
  transition: border-color 0.2s;
  outline: none;
  min-height: 160px;
  display: flex;
  align-items: center;
  justify-content: center;

  &:focus,
  &:hover {
    border-color: var(--el-color-primary);
  }
}

.paste-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.paste-preview {
  display: flex;
  flex-direction: column;
  align-items: center;
}
</style>
