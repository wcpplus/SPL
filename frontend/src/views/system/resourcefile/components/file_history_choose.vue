<template>
  <div v-loading="isLoading" style="background-color: #ffffff;border-radius: 6px;min-height: 200px;padding: 8px;">
    <el-input v-if="props.showSearchBox" clearable v-model="form.fileName" :validate-event="false"
      @keyup.enter="loadHisFiles()" style="max-width: 600px;margin-bottom: 0px;border:#999999" placeholder="文件名称"
      size="small">
      <template #append>
        <el-button icon="Search" @click="loadHisFiles()" />
      </template>
    </el-input>
    <Web_null_min v-if="files.length <= 0" tip="暂无历史文件"></Web_null_min>
    <div style="max-height: 250px;overflow: auto;margin-top: 8px;text-align: left;">
      <div v-for="file in files" :key="file.id" class="skc-file-node" @click="chooseFileHandle(file)">
        <div class="skc-title">
          <div class="skc-title_main"><el-text class="mx-1" type="success">{{ file.exname }}</el-text> {{ file.title }}
          </div>
          <div style="font-size: 12px;"> {{ farmTimeUtils.formatDate14(file.ctime!) }}</div>
        </div>
        <div class="skc-icon">
          <div v-if="['png', 'jpg', 'jpeg', 'gif'].includes(file.exname!)">
            <img :src="farmRoutUtils.getImgUrl(file.id!, 0)">
          </div>
          <div v-if="!['png', 'jpg', 'jpeg', 'gif'].includes(file.exname!)">
            <el-icon>
              <DocumentAdd />
            </el-icon>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { onMounted, reactive, ref, type PropType } from 'vue';
import farmConfig from '@/hook/farmConfig';
import Web_null_min from '@/views/web_page/components/web_null_min.vue';
import farmClientUtils from '@/hook/farmClientUtils';
import type { ResourceFile } from '../utils/resourcefile';
import farmRoutUtils from '@/hook/farmRoutUtils';
import farmTimeUtils from '@/hook/farmTimeUtils';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const form = reactive({
  fileName: '',
})
const files: Array<ResourceFile> = reactive([]);
const sysConfig = useSystemConfigStore();
const config = reactive({ exnames: "", filesize: 1000 });
const isLoading = ref(false);//加载状态：true|false
const props = defineProps({
  successHandle: {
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
  },
  showSearchBox: {
    type: Boolean,
    required: false,
    default: true
  },
});

const fileLimit = reactive({
  exNames: [] as string[],
  maxSize: 0,
});
const chooseFileHandle = (file: ResourceFile) => {
  props.successHandle({ code: 1, msg: "成功", data: file, version: "farm2" });
}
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
const loadHisFiles = () => {
  farmClientUtils.postList('api/files/files', { exnames: fileLimit.exNames, filesize: fileLimit.maxSize, title: form.fileName }, (list: []) => {
    files.length = 0;
    Object.assign(files, list);
  })
}
onMounted(() => {
  sysConfig.getParameter("farm2.config.file.length.max", (value) => {
    config.filesize = value as number;
  });
  sysConfig.getParameter("farm2.config.file.exnames", (value) => {
    config.exnames = value as string;
  });
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  loadParas();
  loadHisFiles();
});
// 暴露方法给父组件
defineExpose({
  loadHisFiles,
});
</script>
<style scoped>
/* 样式可以根据需要添加
:deep() {

}*/
.skc-file-node {
  display: flex;
  padding: 10px;
  padding-right: 20px;
  overflow: hidden;
  border-bottom: 1px dashed #999999;
  cursor: pointer;

  .skc-title {
    flex: 1;
    white-space: nowrap;
    /* 禁止换行 */
    overflow: hidden;
    /* 隐藏溢出内容 */
    text-overflow: ellipsis;
    /* 溢出部分用省略号表示 */
    font-size: 12px;
    color: #999999;

    .skc-title_main {
      color: #666666;
    }

    div {
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
      font-size: 12px;
      color: #999999;
    }
  }

  .skc-icon {
    width: 38px;
    max-width: 38px;
    overflow: hidden;
    text-align: left;

    img {
      max-width: 38px;
      max-height: 38px;
      margin-left: 4px;
    }

    .el-icon {
      font-size: 38px;
      margin-left: 0px;
      padding-left: 0px;
    }
  }
}

.skc-file-node:hover {
  background-color: var(--el-skc-theme-body-back-c);
}
</style>
