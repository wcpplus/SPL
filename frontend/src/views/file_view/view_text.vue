<template>
  <div style=" background-color: #eeeeee;padding: 4px;" :style="props.scrollAble ? 'height: calc(100% - 10px);' : ''"
    v-loading="isLoading">
    <!-- Markdown 预览 -->
    <ViewMarkdown v-if="isMarkdown" :content="mdText" :scrollAble="props.scrollAble" />
    <!-- 其他文本类型走 ace 编辑器预览 -->
    <template v-else>
      <div ref="editor" style="height: calc(100% - 20px); width: 100%;border-radius: 12px 12px 4px 4px; "
        :style="props.scrollAble ? '' : 'height: calc(100vh - 400px);'"></div>
      <div style="font-size: 12px;color:#999999;padding-left: 20px;padding-top: 4px;">{{ exname }}</div>
    </template>
  </div>
</template>
<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue';
import ace from 'ace-builds';
import 'ace-builds/src-noconflict/ext-language_tools'
import 'ace-builds/src-noconflict/theme-monokai' // 默认设置的主题
import 'ace-builds/src-noconflict/snippets/javascript'
import 'ace-builds/src-noconflict/snippets/sql'
import 'ace-builds/src-noconflict/snippets/json'
import 'ace-builds/src-noconflict/snippets/java'
import 'ace-builds/src-noconflict/snippets/text'
import modelist from 'ace-builds/src-noconflict/ext-modelist';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import ViewMarkdown from './view_markdown.vue';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const props = defineProps({
  scrollAble: {
    type: Boolean,
    required: false,
    default: true,
  },
  extendFileId: {
    type: String,
    required: true
  }
});
const exname = ref('txt');
const isLoading = ref(false);//加载状态：true|false
const isMarkdown = ref(false);// 是否是 markdown 文件
const mdText = ref('');// markdown 原文
let aceEditor: ace.Editor | null = null;
watch(() => {
  return props.extendFileId;
}, () => {
  loadText();
});

const loadText = () => {
  Farm2Request.submit('api/exfiles/download/text/' + props.extendFileId, RequestTypeEnum.post, isLoading)
    .then((response: DataResponse) => {
      const text = (response as { data: { text: string } }).data.text;
      let rexname = (response as { data: { exname: string } }).data.exname;

      // 判断是否为 markdown 文件
      const lower = (rexname || '').toLowerCase();
      if (lower === 'md' || lower === 'markdown') {
        isMarkdown.value = true;
        mdText.value = text;
        exname.value = rexname;
        return;
      }

      // 非 markdown：走 ace 编辑器预览
      isMarkdown.value = false;
      mdText.value = '';
      if (!isModeSupported(rexname)) {
        rexname = 'html';
      }
      // ace 编辑器所在 DOM 依赖 v-else 分支，需要等 DOM 更新后再初始化/写入
      nextTick(() => {
        ensureAceEditor();
        aceEditor!.setValue(text, -1);
        aceEditor!.session.setMode('ace/mode/' + rexname);
        exname.value = ('ace/mode/' + rexname);
      });
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
}



function isModeSupported(mode: string) {
  // 获取所有的模式
  const modes = modelist.modes;

  // 遍历所有模式，检查目标模式是否在其中
  for (let i = 0; i < modes.length; i++) {
    if (modes[i].name === mode || modes[i].caption.toLowerCase() === mode.toLowerCase()) {
      return true;
    }
  }
  return false;
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const editor = ref<HTMLElement | null>(null);

ace.config.set('basePath', '/node_modules/ace-builds/src-noconflict/');

// 按需初始化 ace 编辑器（在从 markdown 切回其他类型、或首次进入非 markdown 分支时使用）
function ensureAceEditor() {
  if (aceEditor || !editor.value) return;
  aceEditor = ace.edit(editor.value);
  aceEditor.setOptions({
    enableSnippets: false,//启用代码片段（snippets）支持。
    enableLiveAutocompletion: false,//启用实时自动补全（live autocompletion）。
    enableBasicAutocompletion: true,//启用基本自动补全（basic autocompletion）。
    mode: 'ace/mode/java', // 设置语言模式
    theme: 'ace/theme/github', // 设置主题
    selectionStyle: 'text',//选中风格
    readOnly: true,
    wrap: true, // 启用自动换行
  })
}

onMounted(() => {
  loadText();
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
