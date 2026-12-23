<template>
  <div v-loading="loadingHtml" style="height: 100%; width: 100%; background-color: #ffffff;" v-if="!props.showDocId">
    <tiptap_editor :app-id="'NONE'" :button-keys="editButtons" ref="editorRef" app-key="NOTE">
    </tiptap_editor>
  </div>
  <div v-if="props.showDocId" class="farm-content farm-view-content" ref="htmlContainer"
    style="background-color: #ffffff;margin: 10px;border-radius: 10px;">
    <div v-html="farmHtmlUtils.sanitizeHtml(htmlRef || '')"></div>
  </div>
  <know_view_side title="知识预览" ref="sideKnowViewRef"></know_view_side>
  <view_viewer_image ref="imgViewerRef"></view_viewer_image>
  <file_view_win ref="fileViewRef"></file_view_win>
</template>
<script setup lang="ts">
import farmClientUtils from '@/hook/farmClientUtils';
import Tiptap_editor from '@/views/web_page/editor/tiptap_editor.vue';
import { nextTick, onMounted, reactive, ref } from 'vue';
import type { ResourceDoc } from '../utils/resourcedoc';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import farmViewUtils from '@/hook/farmViewUtils';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import farmRoutUtils from '@/hook/farmRoutUtils';
import { ElMessageBox } from 'element-plus';
import Know_view_side from '@/views/web_page/know/components/know_view_side.vue';
import type { ViewImg } from '@/types/file/viewImg';
import View_viewer_image from '@/views/file_view/view_viewer_image.vue';
import File_view_win from '@/views/web_page/know/components/file_view_win.vue';
const loadingHtml = ref(false);
const editButtons = reactive(['BOLD', 'ITALIC', 'STRIKE', 'HR', 'TABLE', 'LIST', 'IMGS', 'VEDIO', 'AUDIO', 'LINK']);
const editorRef = ref();
const htmlRef = ref('');
const htmlContainer = ref<HTMLElement | null>(null);
const sideKnowViewRef = ref();
const images: Array<ViewImg> = reactive([]);
const imgViewerRef = ref();
const fileViewRef = ref();
//--------------------------------------------------------------------------------------------------
const props = defineProps({
  buttons: {
    type: Array<string>,
    required: false
  }, showDocId: {//如果传入docid，则启动展示模式
    type: String,
    required: false
  }
});
if (props.buttons) {
  editButtons.length = 0;
  Object.assign(editButtons, props.buttons)
}
//---------------------------------------------------------
const saveDocById = (
  successHandle: (backDoc?: ResourceDoc) => void,
  appmodel: string,
  name: string,
  id?: string,) => {
  farmClientUtils.postObject('api/resourcedoc/save', { id: id, appmodel: appmodel, name: name, html: editorRef.value.getHtml() }, (obj: object) => {
    successHandle(obj as ResourceDoc);
  }, loadingHtml)
}
const saveDocByAppid = (
  successHandle: (backDoc?: ResourceDoc) => void,
  appmodel: string,
  name: string,
  appid?: string,) => {
  farmClientUtils.postObject('api/resourcedoc/save', { appid: appid, appmodel: appmodel, name: name, html: editorRef.value.getHtml() }, (obj: object) => {
    successHandle(obj as ResourceDoc);
  }, loadingHtml)
}
const getHtmlById = (
  successHandle: (html?: string) => void,
  id: string,
) => {
  farmClientUtils.postObject('api/resourcedoc/htmlById', { id: id }, (obj: object) => {
    successHandle(Farm2Request.initBasePathToHtml(obj as unknown as string));
  }, loadingHtml)
}
const getHtmlByAppId = (
  successHandle: (html?: string) => void,
  appid: string,
) => {
  farmClientUtils.postObject('api/resourcedoc/htmlByAppid', { id: appid }, (obj: object) => {
    successHandle(Farm2Request.initBasePathToHtml(obj as unknown as string));
  }, loadingHtml)
}

const setHtml = (html: string) => {
  editorRef.value.setHtml(html);
}
/**
 * 执行超链接跳转
 * @param href
 * @param linktarget
 */
const doLink = (href?: string | null, linktarget?: string | null) => {
  if (href) {
    if (farmRoutUtils.getKnowIdByUrl(href)) {
      if (sideKnowViewRef.value) {
        sideKnowViewRef.value.openWin(true, farmRoutUtils.getKnowIdByUrl(href));
      }
    } else {
      if (linktarget && linktarget == '_blank') {
        farmRoutUtils.gotoPage(href, true);
      } else {
        ElMessageBox.confirm('即将跳转到新的页面，是否继续?', { icon: 'QuestionFilled' })
          .then(() => {
            farmRoutUtils.gotoPage(href);
          }).catch(() => {

          });
      }
    }
  }
}
//---------------------------------------------------------
onMounted(() => {
  if (props.showDocId) {
    getHtmlById((html?: string) => {
      if (html) {
        htmlRef.value = Farm2Request.initBasePathToHtml(html);

        nextTick(() => {
          //绑定图片预览事件
          farmViewUtils.bindImgClickEvents(images, imgViewerRef, htmlContainer);
          //绑定附件预览事件
          farmViewUtils.bindFileClickEvents(fileViewRef, htmlContainer);
          //卡片链接
          farmViewUtils.bindCardLinkClickEvents(htmlContainer, doLink);
          //链接点击事件
          farmViewUtils.bindALinkClickEvents(htmlContainer, doLink);
          //代码高亮
          farmViewUtils.bindCodeHighlight(htmlContainer);
        });
      }
    }, props.showDocId)
  }
})
defineExpose({
  saveDocByAppid, saveDocById, setHtml, getHtmlById, getHtmlByAppId
});
</script>
<style scoped></style>
