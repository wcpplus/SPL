<template>
  <el-dialog :append-to-body="true" title="记事本" @closed="closeHandle" v-if="formVisibleRef" :before-close="autoSave" v-model="formVisibleRef"
    width="700" :align-center="true" style="max-width: 90%;  background-color: var(--el-farms-win-bg-color);"
    :modal="props.freeModel === true ? true : false" :close-on-click-modal="props.freeModel === true ? true : false"
    :draggable="props.freeModel === false ? true : false" :modal-penetrable="props.freeModel === false ? true : false">
    <div class="skc_editor_box" v-loading="loadingHtml" style=" height: calc(100vh - 200px); max-height: 380px;">
      <tiptap_editor :app-id="form.id ? form.id : 'NONE'" :button-keys="isMobile ? mobileButtons : editButtons"
        ref="editorRef" app-key="NOTE">
      </tiptap_editor>
    </div>
    <template #footer>
      <div class="dialog-footer" v-loading="loadingFlag" style="text-align: center;margin-bottom: 20px;">
        <el-button style="width: 70%;" type="primary" @click="submitNote()">
          保存
        </el-button>
        <el-button style="width: 20%;" type="info" @click="copyNote()">
          复制
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue';
import tiptap_editor from '../../editor/tiptap_editor.vue';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import farmDraftUtils from '@/hook/farmDraftUtils';
import { useDeviceStore } from '@/store/useDeviceStore';
import { ElMessageBox } from 'element-plus';
import useClipboard from 'vue-clipboard3';
const { toClipboard } = useClipboard();
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const formVisibleRef = ref(false);
const loadingFlag = ref(false);
const loadingHtml = ref(false);
const editorRef = ref();
const oldHtml = ref('');
const form = reactive({ html: '', id: '', editorCloseHandle: (isSave: boolean) => { void isSave;/* 占位：关闭时无需额外动作 */ } });
const editButtons = reactive(['BOLD', 'ITALIC', 'STRIKE', 'HR', 'CODE', 'TABLE', 'LIST', 'IMGS', 'VEDIO', 'AUDIO']);
const mobileButtons = reactive(['BOLD', 'ITALIC', 'STRIKE', 'HR', 'IMG', 'VEDIO', 'AUDIO']);
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const props = defineProps({
  freeModel: {//
    type: Boolean,
    required: false,
    default: false,
  }
});
const copyNote = () => {
  const html = editorRef.value.getHtml();
  toClipboard("[SKC:MD]" + farmHtmlUtils.getMarkDown(html));
  notice.byInfo('已经复制到剪切板');
}

const autoSave = (done: () => void) => {
  if (isEdit()) {
    ElMessageBox.confirm('即将关闭窗口，是否保存内容?', { icon: 'QuestionFilled' })
      .then(() => {
        submitNote(() => {
          done();
        });
      }).catch(() => {
        done();
        if (form.editorCloseHandle) {
          form.editorCloseHandle(false);
        }
      });
  } else {
    done();
  }
}

/**
 * 记事本是否有变化
 */
const isEdit = () => {
  const html = editorRef.value.getHtml();
  if (oldHtml.value == html) {
    return false;
  }
  const text = farmHtmlUtils.getMarkDown(html);
  if (text && text.trim() || (html as string).indexOf("src=") > 0) {
    return true;
  }
  return false;
}
/**
 * 保存内容
 * @param func
 */
const submitNote = (func?: () => void) => {
  formVisibleRef.value = true;
  const html = editorRef.value.getHtml();
  if (oldHtml.value == html) {
    //没变就不提交
    farmDraftUtils.clearDraft('NOTE', form.id ? form.id : 'NONE');
    if (func) {
      func();
    } else {
      formVisibleRef.value = false;
    }
    if (form.editorCloseHandle) {
      form.editorCloseHandle(false);
    }
    return;
  }
  const text = farmHtmlUtils.getMarkDown(html);
  if (text && text.trim() || (html as string).indexOf("src=") > 0) {
    farm2Request
      .submit('api/wnote/submit', RequestTypeEnum.post, loadingFlag, { html: html, id: form.id })
      .then(() => {
        formVisibleRef.value = false;
        if (form.editorCloseHandle) {
          // 刷新列表
          form.editorCloseHandle(true);
        }
        if (func) {
          func();
        } else {
          formVisibleRef.value = false;
        }
        notice.bySuccess('记事本已保存');
        farmDraftUtils.clearDraft('NOTE', form.id ? form.id : 'NONE');
      })
      .catch((msg: string) => {
        notice.byError(msg); // 报错
      });
  } else {
    if (func) {
      func();
    } else {
      formVisibleRef.value = false;
    }
  }
}
const closeHandle = () => {
  if (form.editorCloseHandle) {
    // 刷新列表
    form.editorCloseHandle(true);
  }
}
const readNote = (noteId: string) => {
  readNoteHandle(noteId, (html: string) => {
    editorRef.value.setHtml(html);
    oldHtml.value = editorRef.value.getHtml();
  });
}
const openWin = (noteId: string, editorCloseHandle: (isSave: boolean) => void, html?: string) => {
  formVisibleRef.value = true;
  form.id = '';
  oldHtml.value = '';
  if (editorCloseHandle) {
    form.editorCloseHandle = editorCloseHandle;
  }
  if (noteId) {
    readNote(noteId);
    form.id = noteId;
  } else {
    if (editorRef.value) {
      editorRef.value.setHtml('');
    }
  }
  if (html) {
    nextTick(() => {
      editorRef.value.setHtml(farm2Request.initBasePathToHtml(html));
    });
  }
}
const readNoteHandle = (noteId: string, handle: (text: string) => void) => {
  farm2Request
    .submit('api/wnote/read', RequestTypeEnum.post, loadingHtml, { id: noteId })
    .then((response: DataResponse) => {
      const html = ((response.data as { html: string }).html);
      handle(farm2Request.initBasePathToHtml(html));
    })
    .catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

// 暴露方法给父组件
defineExpose({
  openWin, readNoteHandle
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc_editor_box {
  font-size: 14px;
  background-color: #ffffff;
  border-radius: 8px;
  min-height: 300px;
  border: 1px dashed #999;
}
</style>
