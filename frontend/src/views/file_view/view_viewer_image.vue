<template>
  <div style="height: 0; overflow: hidden;">
    <div ref="imageContainer">
      <img v-for="(img, index) in images" :key="index" :src="img.minSrc" :data-original="img.maxSrc"
        style="visibility: hidden;" />
    </div>
    <!-- 编辑模式：内嵌图片编辑器（下载模式）。hide-trigger 让它只作为编程式对话框容器
         用 v-if 挂载：默认所有图片预览场景都能编辑；调用方显式传 :editable="false" 可关闭 -->
    <Button_image_editor v-if="editableFinal" ref="imageEditorRef" hide-trigger />
  </div>
</template>
<script setup lang="ts">
import 'viewerjs/dist/viewer.css';
import Viewer from 'viewerjs';
import { nextTick, onMounted, onUnmounted, reactive, ref, watch, computed } from 'vue';
import type { ViewImg } from '@/types/file/viewImg'
import farmRoutUtils from '@/hook/farmRoutUtils';
import farmClientUtils from '@/hook/farmClientUtils';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import Button_image_editor from '@/views/web_page/editor/editor_funcs/button_image_editor.vue';

const props = withDefaults(defineProps<{
  /** 是否允许"编辑图片"（弹出图片编辑器进行标注/裁剪/翻转等，然后下载）。默认 true */
  editable?: boolean;
}>(), {
  // 关键：Vue 3 中 boolean 类型 prop 未传时默认是 false（不是 undefined），
  // 所以必须显式给出 true 才能达成"默认可编辑"
  editable: true,
});
const editableFinal = computed(() => props.editable);

/**
 * 是否启用"提取文字"按钮：仅当系统 AI 功能可用 且 用户已登录时显示。
 * 两个条件任一不满足都隐藏——未登录无法调用后台大模型，AI 未启用时该功能无意义。
 */
const ocrEnabled = ref(false);
const sysConfig = useSystemConfigStore();
const userInfo = useUserInfoStore();
onMounted(() => {
  // 必须先确保用户信息加载完成：组件挂载时 useUserInfoStore 的 user 可能尚未就绪，
  // 此时直接读 isLogin 会误判为未登录，导致按钮被永久隐藏。getUser 内部有缓存，已加载时立即返回。
  userInfo.getUser().then(() => {
    if (!userInfo.isLogin) {
      ocrEnabled.value = false;
      return;
    }
    sysConfig.isAiAble((able: boolean) => {
      ocrEnabled.value = !!able;
      updateOcrButtonVisibility();
    });
  });
});

/** 图片编辑器实例（下载模式）—— 仅当 props.editable 时挂载 */
const imageEditorRef = ref<InstanceType<typeof Button_image_editor>>();

const imageContainer = ref<HTMLElement | null>(null);
let viewer: Viewer | null = null;
const images: Array<ViewImg> = reactive([]);
const fileInfo = reactive({ text: '' });
let ocrPanel: HTMLElement | null = null;
let ocrPanelExpanded = false;
/** 当前 viewer 展示的图片索引 —— 供"编辑"按钮拿到目标 src */
let currentIndex = 0;

/** 点击"编辑图片"工具栏按钮 —— 关闭 viewer，交给图片编辑器（下载模式） */
const handleEditClick = () => {
  const img = images[currentIndex];
  if (!img) return;
  const src = img.maxSrc || img.minSrc;
  viewer?.hide();
  imageEditorRef.value?.openImageEditorForEdit(src);
};

/**
 * 根据 ocrEnabled 控制工具栏"提取文字"按钮的显隐。
 * viewerjs 把工具栏（append 到 body 的 .viewer-container）一次性渲染，
 * 自定义按钮对应 <li class="viewer-ocr">。按钮始终注册（保证 DOM 存在），
 * 再用 display 切换显隐，规避 isAiAble 异步导致按钮漏注册的问题。
 */
const updateOcrButtonVisibility = () => {
  const btn = document.querySelector('.viewer-toolbar .viewer-ocr') as HTMLElement | null;
  if (btn) {
    // CSS 默认 display:none；确认可用时设为 inline-flex，使图标+文字在按钮内垂直居中
    btn.style.display = ocrEnabled.value ? 'inline-flex' : 'none';
  }
};

// 切换OCR面板放大/缩小
const toggleOcrPanelExpand = () => {
  if (!ocrPanel) return;
  ocrPanelExpanded = !ocrPanelExpanded;
  const expandIcon = ocrPanel.querySelector('.viewer-ocr-panel__expand-icon--expand') as HTMLElement;
  const collapseIcon = ocrPanel.querySelector('.viewer-ocr-panel__expand-icon--collapse') as HTMLElement;
  const expandBtn = ocrPanel.querySelector('.viewer-ocr-panel__expand') as HTMLElement;
  if (ocrPanelExpanded) {
    ocrPanel.style.maxHeight = `${Math.round(window.innerHeight * 0.8)}px`;
    ocrPanel.style.height = `${Math.round(window.innerHeight * 0.8)}px`;
    if (expandIcon) expandIcon.style.display = 'none';
    if (collapseIcon) collapseIcon.style.display = '';
    if (expandBtn) expandBtn.title = '缩小';
  } else {
    ocrPanel.style.maxHeight = '240px';
    ocrPanel.style.height = '';
    if (expandIcon) expandIcon.style.display = '';
    if (collapseIcon) collapseIcon.style.display = 'none';
    if (expandBtn) expandBtn.title = '放大';
  }
};

// 更新OCR面板内容
const updateOcrPanel = () => {
  if (!ocrPanel) return;
  const loadingEl = ocrPanel.querySelector('.viewer-ocr-panel__loading') as HTMLElement;
  const textEl = ocrPanel.querySelector('.viewer-ocr-panel__text') as HTMLElement;
  if (!loadingEl || !textEl) return;

  // 实时提取中：展示面板与 loading（由 extractTextByLlm 主动触发）
  if (ocrLoading.value) {
    ocrPanel.style.display = 'flex';
    loadingEl.style.display = 'flex';
    textEl.textContent = '';
    return;
  }

  if (fileInfo.text) {
    ocrPanel.style.display = 'flex';
    loadingEl.style.display = 'none';
    textEl.textContent = fileInfo.text;
  } else {
    ocrPanel.style.display = 'none';
    loadingEl.style.display = 'none';
    textEl.textContent = '';
  }
};

// 创建OCR文本面板并挂载到body
const mountOcrPanel = () => {
  if (ocrPanel) return;

  ocrPanel = document.createElement('div');
  ocrPanel.className = 'viewer-ocr-panel';
  ocrPanel.style.display = 'none';
  ocrPanel.innerHTML = `
    <div class="viewer-ocr-panel__header">
      <svg class="viewer-ocr-panel__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" color="rgba(255,255,255,0.6)">
        <rect x="3" y="3" width="18" height="18" rx="2"/>
        <path d="M7 8h10M7 12h10M7 16h6"/>
      </svg>
      <span class="viewer-ocr-panel__title">图片信息</span>
      <button class="viewer-ocr-panel__expand" title="放大">
        <svg class="viewer-ocr-panel__expand-icon--expand" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
          <path d="M15 3h6v6M9 21H3v-6M21 3l-7 7M3 21l7-7"/>
        </svg>
        <svg class="viewer-ocr-panel__expand-icon--collapse" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" style="display:none">
          <path d="M8 3v5H3M21 16h-5v5M3 8l7 7M21 16l-7-7"/>
        </svg>
      </button>
      <button class="viewer-ocr-panel__close" title="关闭">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
          <path d="M18 6L6 18M6 6l12 12"/>
        </svg>
      </button>
    </div>
    <div class="viewer-ocr-panel__body">
      <div class="viewer-ocr-panel__loading" style="display:none">
        <div class="viewer-ocr-panel__loading-dot"></div>
        <div class="viewer-ocr-panel__loading-dot"></div>
        <div class="viewer-ocr-panel__loading-dot"></div>
        <span>识别中...</span>
      </div>
      <div class="viewer-ocr-panel__text"></div>
    </div>
  `;
  document.body.appendChild(ocrPanel);
  // 关闭按鈕事件
  const closeBtn = ocrPanel.querySelector('.viewer-ocr-panel__close') as HTMLElement;
  if (closeBtn) {
    closeBtn.addEventListener('click', () => {
      ocrPanel!.style.display = 'none';
    });
  }
  // 放大/缩小按钮事件
  const expandBtn = ocrPanel.querySelector('.viewer-ocr-panel__expand') as HTMLElement;
  if (expandBtn) {
    expandBtn.addEventListener('click', toggleOcrPanelExpand);
  }
  // 挂载后立即同步一次状态，避免面板闪现
  updateOcrPanel();
};

// 销毁OCR面板
const destroyOcrPanel = () => {
  if (ocrPanel) {
    ocrPanel.remove();
    ocrPanel = null;
  }
  ocrPanelExpanded = false;
};

// 监听fileInfo变化自动更新面板
watch(() => fileInfo.text, updateOcrPanel);
// AI可用状态异步返回后，若查看器已打开，立即刷新按钮显隐
watch(ocrEnabled, updateOcrButtonVisibility);

// 初始化查看器
const initViewer = (initialIndex: number = 0) => {
  if (viewer) {
    viewer.destroy();
    ocrPanel = null;
  }

  if (imageContainer.value) {
    viewer = new Viewer(imageContainer.value, {
      url: 'data-original',
      inline: false,
      zIndex: 9999,
      initialViewIndex: initialIndex,  // 指定初始显示的图片索引
      shown() {
        // viewer弹出后挂载OCR面板到body
        mountOcrPanel();
        // 工具栏已渲染，根据 ocrEnabled 刷新"提取文字"按钮显隐
        updateOcrButtonVisibility();
      },
      hide() {
        // viewer关闭时销毁OCR面板
        destroyOcrPanel();
      },
      view(event: CustomEvent) {
        const index = event.detail.index;
        currentIndex = index;
        if (images[index]) {
          // 切换图片时先隐藏面板，等接口返回再决定是否显示；
          // 同时取消上一张可能正在进行的实时提取状态
          ocrLoading.value = false;
          fileInfo.text = '';
          nextTick(mountOcrPanel);
          loadImgText(images[index].maxSrc);
        }
      },
      toolbar: {
        zoomIn: true,
        zoomOut: true,
        oneToOne: true,
        reset: true,
        prev: images.length > 1,
        next: images.length > 1,
        rotateLeft: true,
        rotateRight: true,
        flipHorizontal: true,
        flipVertical: true,
        // 自定义"编辑图片"按钮 —— viewerjs 官方支持工具栏项对象形式
        ...(editableFinal.value ? {
          edit: {
            show: true,
            click: handleEditClick,
          },
        } : {}),
        // 自定义"提取文字"按钮 —— 始终注册，显隐由 ocrEnabled 控制（见 updateOcrButtonVisibility）。
        // 不在这里用条件 spread：viewerjs 工具栏在 new Viewer 时一次性生成 DOM，
        // 而 isAiAble 是异步读取，若此刻 ocrEnabled 尚为 false，按钮就永远不会出现。
        ocr: {
          show: true,
          click: extractTextByLlm,
        },
      }
    });
  }
};
/**
 * 根据图片地址构造图片文字接口的请求参数。
 * - 普通附件图片：URL 含 /files/download/{id}，传 { id }。
 * - PPT/PDF 转出的图片册：URL 形如 /exfiles/download/imgs{page}/{type}/{extendFileId}，
 *   单页图片并非独立 ResourceFile，须传 { extendFileId, page }（page 从 1 开始）。
 */
const buildImgTextParam = (src: string): Record<string, string | number> | undefined => {
  if (!src) return undefined;
  const albumMatch = src.match(/\/exfiles\/download\/imgs(\d+)\/\d+\/([a-f0-9]{32})(?:[/?#]|$)/i);
  if (albumMatch) {
    return { extendFileId: albumMatch[2], page: parseInt(albumMatch[1], 10) };
  }
  const id = farmRoutUtils.getFileIdByUrl(src);
  return id ? { id } : undefined;
};

const loadImgText = (src: string) => {
  const param = buildImgTextParam(src);
  if (!param) return;
  farmClientUtils.postObject(`api/wfile/imgText`, param, (res) => {
    const text = res as { text: string, fileName: string, fileId: string };
    fileInfo.text = text.text;
  });
};

/** "提取文字"中状态，控制工具栏按钮 loading */
const ocrLoading = ref(false);

/**
 * 实时调用多模态大模型从当前图片提取文字（不读数据库缓存）。
 * 点击工具栏"提取文字"按钮触发；识别中在面板显示 loading，结果写入 OCR 面板。
 */
const extractTextByLlm = () => {
  const img = images[currentIndex];
  if (!img || ocrLoading.value) return;
  const param = buildImgTextParam(img.maxSrc || img.minSrc);
  if (!param) {
    notice.byError('无法识别图片来源，不能提取文字');
    return;
  }
  // 确保面板挂载并展示 loading
  mountOcrPanel();
  ocrLoading.value = true;
  fileInfo.text = '';
  if (ocrPanel) {
    ocrPanel.style.display = 'flex';
    const loadingEl = ocrPanel.querySelector('.viewer-ocr-panel__loading') as HTMLElement;
    const textEl = ocrPanel.querySelector('.viewer-ocr-panel__text') as HTMLElement;
    if (loadingEl) loadingEl.style.display = 'flex';
    if (textEl) textEl.textContent = '';
  }
  farm2Request.submit('api/wfile/imgTextLlm', RequestTypeEnum.post, ocrLoading, param)
    .then((response: DataResponse) => {
      const text = response.data as { text?: string, fileName?: string, fileId?: string };
      fileInfo.text = text.text || '';
    })
    .catch((msg: string) => {
      notice.byError(msg);
      if (ocrPanel) {
        const loadingEl = ocrPanel.querySelector('.viewer-ocr-panel__loading') as HTMLElement;
        if (loadingEl) loadingEl.style.display = 'none';
        const textEl = ocrPanel.querySelector('.viewer-ocr-panel__text') as HTMLElement;
        if (textEl) textEl.textContent = '文字提取失败，请稍后重试';
      }
    });
};

// 展示图片组并指定当前图片
const showImages = (imgArray: ViewImg[], initialIndex: number = 0) => {
  images.length = 0;
  Object.assign(images, imgArray);
  currentIndex = initialIndex;
  nextTick(() => {
    initViewer(initialIndex);
    if (viewer && imgArray.length > 0) {
      viewer.show();
    }
  });
};

// 展示单张图片（兼容旧用法）
const show = (src: string) => {
  showImages([{ minSrc: src, maxSrc: src }]);
};

onUnmounted(() => {
  destroyOcrPanel();
  if (viewer) {
    viewer.destroy();
  }
});

defineExpose({
  show,
  showImages
});
</script>
<!-- OCR文本面板样式（挂载到body，position:fixed定位，不受viewerjs样式干扰） -->
<style>
.viewer-ocr-panel {
  position: fixed;
  bottom: 120px;
  opacity: 0.6;
  left: 50%;
  transform: translateX(-50%);
  background: rgba(18, 18, 28, 0.92);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: 12px;
  display: none;
  flex-direction: column;
  overflow: hidden;
  z-index: 10000;
  box-shadow: -6px 0 32px rgba(0, 0, 0, 0.5);
  font-size: 16px;
  line-height: 1.5;
  width: 460px;
  max-width: calc(100vw - 48px);
  max-height: 240px;
  overflow: auto;
}

.viewer-ocr-panel:hover {
  opacity: 1;
}

.viewer-ocr-panel.is-empty {
  display: none;
}

.viewer-ocr-panel__header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px 10px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.07);
  flex-shrink: 0;
}

.viewer-ocr-panel__icon {
  width: 16px;
  height: 16px;
  flex-shrink: 0;
}

.viewer-ocr-panel__title {
  font-size: 11px;
  font-weight: 600;
  color: rgba(255, 255, 255, 0.45);
  letter-spacing: 0.1em;
  text-transform: uppercase;
  flex: 1;
}

.viewer-ocr-panel__expand {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  padding: 0;
  background: none;
  border: none;
  cursor: pointer;
  border-radius: 4px;
  color: rgba(255, 255, 255, 0.4);
  flex-shrink: 0;
  transition: background 0.15s, color 0.15s;
  margin-right: 2px;
}

.viewer-ocr-panel__expand:hover {
  background: rgba(255, 255, 255, 0.1);
  color: rgba(255, 255, 255, 0.9);
}

.viewer-ocr-panel__expand svg {
  width: 12px;
  height: 12px;
}

.viewer-ocr-panel__close {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  padding: 0;
  background: none;
  border: none;
  cursor: pointer;
  border-radius: 4px;
  color: rgba(255, 255, 255, 0.4);
  flex-shrink: 0;
  transition: background 0.15s, color 0.15s;
}

.viewer-ocr-panel__close:hover {
  background: rgba(255, 255, 255, 0.1);
  color: rgba(255, 255, 255, 0.9);
}

.viewer-ocr-panel__close svg {
  width: 12px;
  height: 12px;
}

.viewer-ocr-panel__loading {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 20px 16px;
  color: rgba(255, 255, 255, 0.35);
  font-size: 13px;
  line-height: 1.5;
}

.viewer-ocr-panel__loading-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: rgba(99, 179, 237, 0.8);
  flex-shrink: 0;
  animation: ocr-dot-pulse 1.4s ease-in-out infinite;
}

.viewer-ocr-panel__loading-dot:nth-child(2) {
  animation-delay: 0.2s;
}

.viewer-ocr-panel__loading-dot:nth-child(3) {
  animation-delay: 0.4s;
}

@keyframes ocr-dot-pulse {

  0%,
  80%,
  100% {
    transform: scale(0.6);
    opacity: 0.3;
  }

  40% {
    transform: scale(1);
    opacity: 1;
  }
}

.viewer-ocr-panel__body {
  flex: 1;
  overflow-y: auto;
  padding: 14px 16px 16px;
  scrollbar-width: thin;
  scrollbar-color: rgba(255, 255, 255, 0.15) transparent;
}

.viewer-ocr-panel__body::-webkit-scrollbar {
  width: 4px;
}

.viewer-ocr-panel__body::-webkit-scrollbar-track {
  background: transparent;
}

.viewer-ocr-panel__body::-webkit-scrollbar-thumb {
  background: rgba(255, 255, 255, 0.18);
  border-radius: 2px;
}

.viewer-ocr-panel__text {
  font-size: 16px;
  line-height: 1.9;
  color: rgba(255, 255, 255, 0.8);
  white-space: pre-wrap;
  word-break: break-word;
  font-family: 'PingFang SC', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  letter-spacing: 0.03em;
  user-select: text;
  -webkit-user-select: text;
}

/* "编辑图片"按钮：图标 + 中文文字（胶囊形，区别于纯图标按钮）。
   用 inline-flex + align-items:center 保证图标与文字在按钮内垂直居中，
   不再依赖固定 line-height，适配 viewerjs 默认按钮高度（24px）。 */
.viewer-toolbar > ul > li.viewer-edit {
  background-image: none;
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: auto;
  height: 24px;
  box-sizing: border-box;
  padding: 0 8px;
  border-radius: 12px;
  font-size: 12px;
  color: #ffffff;
  white-space: nowrap;
  gap: 4px;
}
.viewer-toolbar > ul > li.viewer-edit::before {
  content: '';
  flex: none;
  width: 14px;
  height: 14px;
  background: url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='%23ffffff' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'><path d='M12 20h9'/><path d='M16.5 3.5a2.121 2.121 0 1 1 3 3L7 19l-4 1 1-4L16.5 3.5z'/></svg>") no-repeat center / contain;
}
.viewer-toolbar > ul > li.viewer-edit::after {
  content: '编辑图片';
}
.viewer-toolbar > ul > li.viewer-edit:hover::before {
  filter: brightness(1.2);
}

/* "提取文字"按钮：图标 + 中文文字。
   默认隐藏，确认 AI 可用且已登录后由 updateOcrButtonVisibility 显示——
   避免"初始显示、随后因 AI 未启用又消失"的闪烁（从无到有更符合直觉）。
   显隐时 display 切换为 inline-flex，使图标+文字垂直居中。 */
.viewer-toolbar > ul > li.viewer-ocr {
  background-image: none;
  position: relative;
  display: none;
  align-items: center;
  justify-content: center;
  width: auto;
  height: 24px;
  box-sizing: border-box;
  padding: 0 8px;
  border-radius: 12px;
  font-size: 12px;
  color: #ffffff;
  white-space: nowrap;
  gap: 4px;
}
.viewer-toolbar > ul > li.viewer-ocr::before {
  content: '';
  flex: none;
  width: 14px;
  height: 14px;
  background: url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='%23ffffff' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'><path d='M14 3v4a1 1 0 0 0 1 1h4'/><path d='M17 21H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h7l5 5v11a2 2 0 0 1-2 2z'/><path d='M9 12h6M9 16h6M9 8h1'/></svg>") no-repeat center / contain;
}
.viewer-toolbar > ul > li.viewer-ocr::after {
  content: '提取文字';
}
.viewer-toolbar > ul > li.viewer-ocr:hover::before {
  filter: brightness(1.2);
}
</style>
