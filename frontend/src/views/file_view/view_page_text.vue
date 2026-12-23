<template>
  <!--
    "每页文本" (PAGE_TEXT / PdfToTextByPageConvertor 产物) 的预览组件。
    - 左侧：页码列表，点击切换当前页
    - 右侧：当前页的纯文本内容（从 page_XXXX.json 中提取 text 字段）
    交互约定：首次挂载 / extendFileId 变化时自动加载第 1 页；单页内容出错走 notice.byError，不阻断整体展示。
  -->
  <div class="common-layout" :style="props.scrollAble ? 'height: 100%;' : ''" v-loading="isLoading">
    <el-container style="height: 100%; font-size: 14px; color: #999999;">
      <el-aside width="120px"
        style="border-right: 1px solid #333; background-color: #444444; overflow-y: auto;">
        <div v-for="page in pageSize" :key="page" @click="loadPage(page)"
          :class="['ptext-page-item', page === currentPage ? 'active' : '']">
          第 {{ page }} 页
        </div>
        <div v-if="pageSize === 0" style="padding: 12px; color: #ccc; font-size: 12px; text-align: center;">
          暂无分页文本
        </div>
      </el-aside>
      <el-container style="height: 100%;">
        <el-header
          style="height: 40px; line-height: 40px; padding: 0 16px; background-color: #666666; color: #ffffff;">
          <b>{{ filename || '每页文本' }}</b>
          <span style="font-size: 12px; float: right;">
            第 {{ currentPage }} / {{ pageSize }} 页
            <el-button v-if="pageText" size="small" text style="color: #fff; margin-left: 12px;"
              @click="copyCurrent">复制本页</el-button>
          </span>
        </el-header>
        <el-main style="background-color: #666666; padding: 16px;">
          <!-- ace 编辑器只读展示：换行、中文、宽字符处理都比 pre 稳，且与其它文本类预览体验一致 -->
          <div ref="editor" class="ptext-editor"></div>
        </el-main>
        <el-footer
          style="height: 24px; padding: 4px 16px; background-color: #666666; color: #ffffff; font-size: 12px; text-align: right;">
          共 {{ pageSize }} 页 · 当前页字符数 {{ pageCharCount }}
        </el-footer>
      </el-container>
    </el-container>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue';
import ace from 'ace-builds';
import 'ace-builds/src-noconflict/mode-text';
import 'ace-builds/src-noconflict/theme-github';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import farmClientUtils from '@/hook/farmClientUtils';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
import useClipboard from 'vue-clipboard3';

const { toClipboard } = useClipboard();

const props = defineProps({
  extendFileId: {
    type: String,
    required: true,
  },
  scrollAble: {
    type: Boolean,
    required: false,
    default: true,
  },
});

const isLoading = ref(false);
const filename = ref('');
const pageSize = ref(0);
const currentPage = ref(1);
const pageText = ref('');
const pageCharCount = ref(0);

const editor = ref<HTMLElement | null>(null);
let aceEditor: ace.Editor | null = null;

// 按需初始化 ace 只读编辑器；和 view_text.vue 的方式一致，但强制走 text 模式，避免误猜出 JSON/JS 高亮
function ensureAceEditor() {
  if (aceEditor || !editor.value) return;
  aceEditor = ace.edit(editor.value);
  aceEditor.setOptions({
    mode: 'ace/mode/text',
    theme: 'ace/theme/github',
    readOnly: true,
    wrap: true,
    highlightActiveLine: false,
    showPrintMargin: false,
    fontSize: 13,
  });
}

/**
 * 加载分页元信息（总页数、文件名）。
 * 后端接口在 extendFileId 指向 PAGE_TEXT 扩展文件时，pageSize 直接就是 page_XXXX.json 的文件数。
 */
const loadInfo = () => {
  Farm2Request.submit('api/exfiles/download/imgsinfo/' + props.extendFileId, RequestTypeEnum.post, isLoading)
    .then((response: DataResponse) => {
      const info = response.data as { fileName: string; pageSize: number };
      filename.value = info.fileName;
      pageSize.value = info.pageSize;
      if (pageSize.value > 0) {
        currentPage.value = 1;
        loadPage(1);
      } else {
        pageText.value = '';
        pageCharCount.value = 0;
        nextTick(() => {
          ensureAceEditor();
          aceEditor?.setValue('', -1);
        });
      }
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
};

/**
 * 加载指定页文本内容。后端返回的是 page_XXXX.json 的原始字符串（TextParagraph 序列化结果），
 * 需要在前端 JSON.parse 取 .text 字段。
 */
const loadPage = (page: number) => {
  if (page < 1 || page > pageSize.value) return;
  currentPage.value = page;
  farmClientUtils.postObject(
    'api/exfiles/page/text/' + props.extendFileId + '/' + page,
    {},
    (raw: object) => {
      let text = '';
      try {
        // 后端返回可能是 JSON 字符串（正常情况），也可能是 "暂无文字内容"（未找到时的兜底）
        const rawStr = raw as unknown as string;
        if (rawStr && rawStr.trim().startsWith('{')) {
          const parsed = JSON.parse(rawStr);
          text = parsed?.text ?? '';
        } else {
          text = rawStr || '';
        }
      } catch (e) {
        // 解析失败时把原始字符串直接展示，方便排查
        console.error('每页文本解析失败:', raw, e);
        text = raw as unknown as string;
      }
      pageText.value = text;
      pageCharCount.value = text.length;
      nextTick(() => {
        ensureAceEditor();
        aceEditor?.setValue(text, -1);
        aceEditor?.clearSelection();
        // 切页后回到文本顶部
        aceEditor?.gotoLine(1, 0, false);
      });
    },
  );
};

const copyCurrent = async () => {
  if (!pageText.value) return;
  try {
    await toClipboard(pageText.value);
    notice.bySuccess('已复制第 ' + currentPage.value + ' 页文本');
  } catch (e) {
    notice.byError('复制失败');
    console.error(e);
  }
};

watch(
  () => props.extendFileId,
  () => {
    loadInfo();
  },
);

onMounted(() => {
  loadInfo();
});
</script>

<style scoped>
.ptext-page-item {
  padding: 8px 12px;
  color: #dddddd;
  cursor: pointer;
  font-size: 12px;
  border-bottom: 1px solid #333333;
  user-select: none;
}

.ptext-page-item:hover {
  background-color: #555555;
  color: #ffffff;
}

.ptext-page-item.active {
  background-color: #000000;
  color: #ffffff;
  font-weight: bold;
}

.ptext-editor {
  height: 100%;
  width: 100%;
  min-height: 300px;
  border-radius: 4px;
  background-color: #ffffff;
}
</style>
