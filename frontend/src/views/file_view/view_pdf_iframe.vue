<template>
  <!--pdf.js渲染预览：canvas绘制+透明文本层(可复制)，无浏览器内置阅读器工具栏，产品层面禁止下载-->
  <!--scrollAble=true框内滚动(默认)；false平铺模式：高度自适应内容、不显示工具栏，页面直接铺开跟随外层滚动-->
  <div class="pdf-viewer" :class="{ 'pdf-flat': !props.scrollAble }" @contextmenu.prevent>
    <!--工具栏：缩放 + 翻页（平铺模式下隐藏，翻页靠外层滚动自然完成）-->
    <div v-if="props.scrollAble" class="pdf-toolbar">
      <div class="pdf-toolbar-group">
        <el-button size="small" icon="ZoomOut" :disabled="zoom <= ZOOM_STEPS[0] || loadingFlag"
          @click="zoomBy(-1)" />
        <span class="pdf-toolbar-text">{{ Math.round(zoom * 100) }}%</span>
        <el-button size="small" icon="ZoomIn" :disabled="zoom >= ZOOM_STEPS[ZOOM_STEPS.length - 1] || loadingFlag"
          @click="zoomBy(1)" />
        <el-button size="small" :disabled="zoom === 1 || loadingFlag" @click="zoomFit">适应宽度</el-button>
      </div>
      <div class="pdf-toolbar-group">
        <el-button size="small" icon="ArrowUp" :disabled="currentPage <= 1" @click="goToPage(currentPage - 1)" />
        <span class="pdf-toolbar-text">{{ currentPage }} / {{ totalPages || '-' }}</span>
        <el-button size="small" icon="ArrowDown" :disabled="currentPage >= totalPages"
          @click="goToPage(currentPage + 1)" />
      </div>
    </div>
    <!--页面区-->
    <div ref="scrollRef" class="pdf-scroll">
      <div v-if="loadingFlag" class="pdf-state">PDF加载中...</div>
      <div v-else-if="errorMsg" class="pdf-state">{{ errorMsg }}</div>
      <div v-show="!loadingFlag && !errorMsg" ref="containerRef" class="pdf-pages"></div>
    </div>
  </div>
</template>
<script setup lang="ts">
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import pdfWorkerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import type { PDFDocumentLoadingTask, PDFDocumentProxy } from 'pdfjs-dist';

// pdfjs-dist v6 顶层含 `Iterator.prototype.join` 兼容垫片，在缺迭代器助手全局的旧内核
// （如 Chrome<122 的 MiuiBrowser）上会抛 ReferenceError: Iterator is not defined。
// 若静态 import 会被打进首屏 modulepreload 的 chunk，导致整站启动即崩（Vue 未挂载）。
// 故改为按需动态加载：仅 PDF 预览真正使用时才 import，隔离其顶层副作用。
let pdfjsLib: typeof import('pdfjs-dist') | null = null;
let pdfjsLoading: Promise<void> | null = null;
const ensurePdfjs = async () => {
  if (pdfjsLib) {
    return pdfjsLib;
  }
  if (!pdfjsLoading) {
    pdfjsLoading = import('pdfjs-dist').then((m) => {
      m.GlobalWorkerOptions.workerSrc = pdfWorkerUrl;
      pdfjsLib = m;
    });
  }
  await pdfjsLoading;
  return pdfjsLib;
};

const props = defineProps({
  extendFileId: {
    type: String,
    required: true
  },
  scrollAble: {
    type: Boolean,
    required: false,
    default: true,
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const containerRef = ref<HTMLDivElement>();
const scrollRef = ref<HTMLDivElement>();
const loadingFlag = ref(true);//加载中状态
const errorMsg = ref('');//加载失败信息
const zoom = ref(1);//缩放倍率（1=适应宽度）
const currentPage = ref(1);//当前页码（滚动跟踪）
const totalPages = ref(0);//总页数
let loadSeq = 0;//加载序号：extendFileId快速切换时丢弃过期的渲染结果
let currentTask: PDFDocumentLoadingTask | null = null;//当前文档加载任务，切换/销毁时释放
let currentPdf: PDFDocumentProxy | null = null;//当前文档，缩放重绘时复用
let resizeObserver: ResizeObserver | null = null;//容器尺寸监听（抽屉动画/窗口变化时重绘）
let resizeTimer: ReturnType<typeof setTimeout> | null = null;//尺寸变化重绘防抖
let lastRenderedWidth = 0;//上次渲染用的容器宽度，避免重复重绘

/**缩放步进档位*/
const ZOOM_STEPS = [0.3,0.5, 0.75, 1, 1.25, 1.5, 2, 2.5, 3];

/**平铺模式下的最大内容宽度(px)：宽屏时限制页面宽度居中显示，避免页面过大*/
const FLAT_MAX_WIDTH = 1000;

/**
 * 渲染全部页面（按容器宽度*缩放倍率适配，纵向滚动）
 */
const renderPages = async (keepPage: number) => {
  const pdf = currentPdf;
  const lib = await ensurePdfjs();
  const seq = loadSeq;
  if (!pdf || !lib) {
    return;
  }
  await nextTick();
  const container = containerRef.value;
  const scrollBox = scrollRef.value;
  if (!container || !scrollBox || seq !== loadSeq) {
    return;
  }
  container.innerHTML = '';
  const dpr = window.devicePixelRatio || 1;
  const baseWidth = getRenderBaseWidth();
  lastRenderedWidth = baseWidth;
  const cssWidth = Math.round((baseWidth > 0 ? baseWidth : 600) * zoom.value);
  for (let pageNo = 1; pageNo <= pdf.numPages; pageNo++) {
    const page = await pdf.getPage(pageNo);
    if (seq !== loadSeq) {
      return;//期间已切换，停止渲染
    }
    const baseViewport = page.getViewport({ scale: 1 });
    const scale = cssWidth / baseViewport.width;
    const cssHeight = Math.round(cssWidth * baseViewport.height / baseViewport.width);
    const viewport = page.getViewport({ scale: scale * dpr });
    //页面容器：canvas(图像层)+textLayer(透明文本层，支持选中复制)
    //注意：动态创建的元素没有scoped的data-v属性，关键布局样式必须内联设置
    //（position:relative是文本层absolute定位的锚点，缺失会导致文本层锚定到整个文档而跑偏）
    const pageDiv = document.createElement('div');
    pageDiv.className = 'pdf-page';
    pageDiv.style.cssText = `position:relative;width:${cssWidth}px;height:${cssHeight}px;`
      + 'margin:0 auto 16px auto;background-color:#fff;border-radius:2px;'
      + 'box-shadow:0 2px 12px rgba(0,0,0,0.12);';
    pageDiv.style.scrollMarginTop = '8px';
    container.appendChild(pageDiv);
    const canvas = document.createElement('canvas');
    canvas.width = viewport.width;
    canvas.height = viewport.height;
    canvas.style.cssText = `display:block;width:${cssWidth}px;height:${cssHeight}px;`;
    pageDiv.appendChild(canvas);
    await page.render({ canvas, viewport }).promise;
    //文本层：透明文字覆盖在canvas上，使内容可选中复制
    const textDiv = document.createElement('div');
    textDiv.className = 'textLayer';
    textDiv.style.setProperty('--scale-factor', String(scale));
    pageDiv.appendChild(textDiv);
    const textLayer = new lib.TextLayer({
      textContentSource: page.streamTextContent(),
      container: textDiv,
      viewport: page.getViewport({ scale }),
    });
    await textLayer.render();
  }
  totalPages.value = pdf.numPages;
  goToPage(Math.min(keepPage, pdf.numPages));
}

/**
 * 加载PDF文档并渲染
 * @param extendFileId 转换后附件id
 */
const loadPdf = async (extendFileId: string) => {
  const seq = ++loadSeq;
  loadingFlag.value = true;
  errorMsg.value = '';
  zoom.value = 1;
  currentPage.value = 1;
  totalPages.value = 0;
  if (currentTask) {
    currentTask.destroy();
    currentTask = null;
    currentPdf = null;
  }
  try {
    const lib = await ensurePdfjs();
    if (!lib) {
      throw new Error('pdfjs 加载失败');
    }
    const url = Farm2Request.getFullPath('api/exfiles/download/pdf/' + extendFileId + '.pdf');
    const task = lib.getDocument({
      url,
      withCredentials: true,
      //CJK字库映射（中文等文字转码）、wasm图像解码器（JPEG2000/JBIG2）、标准字体
      //资源在public/pdfjs下，用前端根路径引用（同/icon/用法；不能用getFullPath——那是后端API地址）
      cMapUrl: '/pdfjs/cmaps/',
      cMapPacked: true,
      wasmUrl: '/pdfjs/wasm/',
      standardFontDataUrl: '/pdfjs/standard_fonts/',
    });
    const pdf = await task.promise;
    if (seq !== loadSeq) {
      task.destroy();//期间已切换到其他文件，丢弃本次结果
      return;
    }
    currentTask = task;
    currentPdf = pdf;
    //先关闭加载态使容器可见，nextTick后才能测到真实宽度（display:none时clientWidth为0，会算出负缩放导致空白页）
    loadingFlag.value = false;
    await renderPages(1);
  } catch (e) {
    if (seq === loadSeq) {
      errorMsg.value = 'PDF加载失败';
      console.error('pdf预览失败:', e);
    }
  }
}

/**
 * 缩放（沿档位步进）
 * @param direction 1放大 -1缩小
 */
const zoomBy = async (direction: number) => {
  const idx = ZOOM_STEPS.findIndex(s => s >= zoom.value - 0.001);
  const next = ZOOM_STEPS[Math.min(Math.max(idx + direction, 0), ZOOM_STEPS.length - 1)];
  if (next !== zoom.value) {
    zoom.value = next;
    await renderPages(currentPage.value);
  }
}

/**恢复适应宽度*/
const zoomFit = async () => {
  zoom.value = 1;
  await renderPages(currentPage.value);
}

/**
 * 滚动到指定页
 * @param pageNo 页码（1起）
 */
const goToPage = (pageNo: number) => {
  const container = containerRef.value;
  if (!container) {
    return;
  }
  const pageDiv = container.children[pageNo - 1] as HTMLElement | undefined;
  if (pageDiv) {
    //scrollIntoView同时兼容框内滚动和平铺（外层滚动）两种模式；scroll-margin-top避开吸顶工具栏
    pageDiv.scrollIntoView({ block: 'start' });
    currentPage.value = pageNo;
  }
}

/**滚动时跟踪当前页码（用视口坐标计算，兼容内部滚动和外层页面滚动）*/
const onScroll = () => {
  const container = containerRef.value;
  if (!container) {
    return;
  }
  const anchor = window.innerHeight / 3;
  for (let i = 0; i < container.children.length; i++) {
    const pageDiv = container.children[i] as HTMLElement;
    if (pageDiv.getBoundingClientRect().bottom > anchor) {
      currentPage.value = i + 1;
      return;
    }
  }
}

/**
 * 计算渲染基准宽度：容器宽扣除两侧留白；平铺模式限制最大宽度（宽屏下居中显示）
 */
const getRenderBaseWidth = () => {
  const scrollBox = scrollRef.value;
  if (!scrollBox) {
    return 600;
  }
  let baseWidth = scrollBox.clientWidth - 32;
  if (!props.scrollAble) {
    baseWidth = Math.min(baseWidth, FLAT_MAX_WIDTH);
  }
  return baseWidth;
}

/**
 * 容器尺寸变化时重绘（防抖，保持当前页）
 * 用ResizeObserver而非window.resize：预览抽屉打开动画等场景容器宽度变化但window不触发resize
 */
const onContainerResize = () => {
  if (!currentPdf || loadingFlag.value) {
    return;
  }
  //基准宽度实际变化才重绘（高度变化、平铺模式宽屏下的无效宽度变化不触发）
  if (Math.abs(getRenderBaseWidth() - lastRenderedWidth) <= 2) {
    return;
  }
  if (resizeTimer) {
    clearTimeout(resizeTimer);
  }
  resizeTimer = setTimeout(() => {
    if (currentPdf && !loadingFlag.value) {
      renderPages(currentPage.value);
    }
  }, 300);
}

watch(() => props.extendFileId, (newId) => {
  if (newId) {
    loadPdf(newId);
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  loadPdf(props.extendFileId);
  if (scrollRef.value) {
    resizeObserver = new ResizeObserver(onContainerResize);
    resizeObserver.observe(scrollRef.value);
  }
  //capture监听全局滚动：平铺模式下滚动发生在外层页面元素上，组件自身的@scroll捕获不到
  window.addEventListener('scroll', onScroll, true);
});
onBeforeUnmount(() => {
  loadSeq++;//使进行中的渲染失效
  window.removeEventListener('scroll', onScroll, true);
  if (resizeObserver) {
    resizeObserver.disconnect();
    resizeObserver = null;
  }
  if (resizeTimer) {
    clearTimeout(resizeTimer);
  }
  if (currentTask) {
    currentTask.destroy();
    currentTask = null;
    currentPdf = null;
  }
});
</script>
<style scoped>
.pdf-viewer {
  width: 100%;
  height: calc(100% - 4px);
  display: flex;
  flex-direction: column;
  background-color: #f0f2f5;
  border-radius: 4px;
  overflow: hidden;
}

/*工具栏*/
.pdf-toolbar {
  flex-shrink: 0;
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 6px 12px;
  background-color: #fff;
  border-bottom: 1px solid #e4e7ed;
  box-shadow: 0 1px 4px rgba(0, 21, 41, 0.08);
  z-index: 1;
}

.pdf-toolbar-group {
  display: flex;
  align-items: center;
  gap: 6px;
}

.pdf-toolbar-text {
  min-width: 52px;
  text-align: center;
  font-size: 13px;
  color: #606266;
}

/*页面滚动区*/
.pdf-scroll {
  flex: 1;
  overflow-y: auto;
}

/*平铺模式：高度由内容撑开、无内部滚动条，跟随外层页面滚动（工具栏不显示）*/
.pdf-flat {
  height: auto;
  overflow: visible;
}

.pdf-flat .pdf-scroll {
  overflow: visible;
}

.pdf-pages {
  padding: 16px;
}

/* .pdf-page/.pdf-page-canvas 为JS动态创建的元素，scoped样式对其不生效，样式已在创建时内联设置 */

.pdf-state {
  color: #909399;
  padding-top: 60px;
  text-align: center;
  font-size: 14px;
}

/*pdf.js文本层样式（动态创建的span无scoped属性，需用:deep穿透）
  必须复刻官方pdf_viewer.css的CSS变量链：pdf.js v6的span字号/缩放/容器尺寸全部通过这些变量计算，
  缺失会导致文字错乱溢出页面、覆盖滚动条*/
.pdf-viewer :deep(.textLayer) {
  position: absolute;
  inset: 0;
  overflow: clip;
  line-height: 1;
  text-align: initial;
  letter-spacing: normal;
  word-spacing: normal;
  text-size-adjust: none;
  transform-origin: 0 0;
  z-index: 0;
  /*官方变量链：--scale-factor由组件内联设置为当前css缩放倍率*/
  --user-unit: 1;
  --total-scale-factor: calc(var(--scale-factor) * var(--user-unit));
  --scale-round-x: 1px;
  --scale-round-y: 1px;
  --min-font-size: 1;
  --text-scale-factor: calc(var(--total-scale-factor) * var(--min-font-size));
  --min-font-size-inv: calc(1 / var(--min-font-size));
}

.pdf-viewer :deep(.textLayer :is(span, br)) {
  color: transparent;
  position: absolute;
  white-space: pre;
  cursor: text;
  transform-origin: 0% 0%;
  user-select: text;
}

.pdf-viewer :deep(.textLayer > :not(.markedContent)),
.pdf-viewer :deep(.textLayer .markedContent span:not(.markedContent)) {
  --font-height: 0;
  --scale-x: 1;
  --rotate: 0deg;
  font-size: calc(var(--text-scale-factor) * var(--font-height));
  transform: rotate(var(--rotate)) scaleX(var(--scale-x)) scale(var(--min-font-size-inv));
}

.pdf-viewer :deep(.textLayer .markedContent) {
  display: contents;
}

.pdf-viewer :deep(.textLayer ::selection) {
  background: rgba(0, 96, 223, 0.4);
  color: transparent;
}
</style>
