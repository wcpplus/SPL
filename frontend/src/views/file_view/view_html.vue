<template>
  <!-- 嵌入态 viewer：全屏/最大化走 file_view_win 侧栏组件，不再单独实现 el-drawer；maxWin 由外层 drawer 透传（侧栏弹窗场景） -->
  <div class="skc-html-viewer" :class="{ 'skc-fit-window': fitWindow, 'skc-hide-empty-cols': hideEmptyCols, 'skc-viewer-embedded': !props.scrollAble }" style="height: 100%;background-color: #ffffff; " v-loading="isLoading" ref="viewerRef">
    <!-- 工具栏：表格增强开关，用于对比原始/增强效果 -->
    <div class="skc-html-toolbar">
      <el-switch
        v-model="tableEnhanced"
        inline-prompt
        active-text="增强展示"
        inactive-text="原始样式"
      />
      <!-- 适配窗口宽度：开关组件，仅增强模式显示 -->
      <el-tooltip v-if="tableEnhanced && !isMobile" :content="fitWindow ? '点击关闭：列宽将按内容自适应（可能出现横向滚动条）' : '点击开启：表格列等分到窗口宽度，不出现横向滚动条'" placement="top" :show-after="300">
        <el-switch
          v-model="fitWindow"
          inline-prompt
          active-text="适配窗口"
          inactive-text="原始宽度"
        />
      </el-tooltip>
      <!-- 隐藏空列：开关组件，仅增强模式显示。开启后扫描每个表格，把整列都是空 cell 的列折叠 -->
      <el-tooltip v-if="tableEnhanced && !isMobile" :content="hideEmptyCols ? '点击关闭：恢复显示所有空列' : '点击开启：自动隐藏整列都是空 cell 的列'" placement="top" :show-after="300">
        <el-switch
          v-model="hideEmptyCols"
          inline-prompt
          active-text="隐藏空列"
          inactive-text="显示空列"
        />
      </el-tooltip>
      <!-- 按比例缩放表格内容：50% - 200%，仅增强模式显示 -->
      <el-tooltip v-if="tableEnhanced" :content="`按比例缩放表格内容（当前 ${contentScale}%）`" placement="top" :show-after="300">
        <div class="skc-html-scale-control">
          <el-icon :size="14"><ZoomIn /></el-icon>
          <el-slider
            v-model="contentScale"
            :min="30"
            :max="200"
            :step="10"
            :show-tooltip="false"
            class="skc-html-scale-slider"
          />
          <span class="skc-html-scale-label">{{ contentScale }}%</span>
        </div>
      </el-tooltip>
      <!-- 全屏：在侧栏中打开（file_view_win 组件），不调用浏览器原生 Fullscreen API 也不再单独实现 el-drawer -->
      <el-tooltip v-if="!props.scrollAble && props.fileid" content="在侧栏中全屏打开" placement="top" :show-after="300">
        <el-button
          class="skc-html-fullscreen-btn"
          text
          :icon="FullScreen"
          @click="openInSidebar"
        />
      </el-tooltip>
    </div>
    <div class="skc-openoffice-outbox" ref="outboxRef">
      <!-- :key 绑定开关状态 + 文件ID，切换时重建容器，清掉增强注入的 DOM/class/colgroup -->
      <!-- @click 拦截 sheet 概览链接（<a href="#tableN">）：
           嵌入预览 + 侧栏预览同时存在时，浏览器原生锚点跳转会跨实例命中嵌入态的 <a name>，
           导致侧栏自己的 sheet 切换失效。拦截后 preventDefault + 调实例自己的 switchSheet。 -->
      <!-- 用 CSS zoom（而非 transform:scale）缩放表格内容：
           zoom 只缩放渲染、不影响 layout——fit-window 的 table-layout:fixed + col 等分容器宽仍按原宽计算，
           不会跟着缩放 50% 后列宽也变 50%；transform:scale 会让整个 openoffice_box（含 fit-window 布局）一起缩。
           Firefox 旧版不支持 zoom，但 SKC 项目用 Chrome，完美支持。 -->
      <div class="openoffice_box farm-content skc-wdap-html"
        :key="(tableEnhanced ? 'enhanced' : 'raw') + '-' + props.extendFileId"
        :style="{ ...(props.maxWin ? { maxHeight: 'calc(100vh - 54px)' } : {}), zoom: contentScale / 100 }"
        v-html="renderedHtml"
        ref="scrollContainer"
        @click="onOpenofficeClick">
      </div>
    </div>
    <!-- 多 Sheet 导航标签栏（仅增强模式且检测到多工作表时显示） -->
    <div class="skc-sheet-tabbar" v-if="tableEnhanced && sheetTabs.length > 0">
      <div class="skc-sheet-tabbar-scroll">
        <button
          v-for="(name, idx) in sheetTabs"
          :key="idx"
          type="button"
          class="skc-sheet-tab"
          :class="{ 'is-active': idx === activeSheet }"
          @click="switchSheet(idx)"
          :title="name">
          {{ name }}
        </button>
      </div>
    </div>
  </div>

  <!-- 全屏态：删除单独实现的 el-drawer，改为调用 file_view_win 侧栏组件。
       "在侧栏中打开"按钮（嵌入态 toolbar 内）调 fileViewRef.value.openWin(fileid, null, true) 复用侧栏体验。 -->

  <!-- 侧栏附件预览组件（sibling），提供 openWin(fileid, knowid) 方法 -->
  <file_view_win ref="fileViewRef"></file_view_win>

  <!-- 返回顶部按钮 -->
  <button class="back-to-top-btn" v-if="scrollAble" @click="scrollToTop">Top</button>
  <view_viewer_image ref="imgViewerRef"></view_viewer_image>
</template>
<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import { FullScreen,  ZoomIn } from '@element-plus/icons-vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import view_viewer_image from './view_viewer_image.vue';
import file_view_win from '@/views/web_page/know/components/file_view_win.vue';
import farmHtmlPreviewUtils from '@/hook/farmHtmlPreviewUtils';
import farmHtmlTableUtils from '@/hook/farmHtmlTableUtils';
import farmHtmlSheetNav from '@/hook/farmHtmlSheetNav';
import farmViewUtils from '@/hook/farmViewUtils';
import { useDeviceStore } from '@/store/useDeviceStore';
import useFitWindowLayout from '@/hook/useFitWindowLayout';
import useHideEmptyColumns from '@/hook/useHideEmptyColumns';
import useEnhancementState from '@/hook/useEnhancementState';
import type { ViewImg } from '@/types/file/viewImg';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const imgViewerRef = ref();
const viewerRef = ref<HTMLElement | null>(null);
const viewerImages = ref<ViewImg[]>([]);
// 侧栏附件预览组件引用：通过 openWin(fileid, knowid) 在侧栏打开全屏预览
// 替代之前单独实现的 el-drawer 全屏方案——复用现有 file_view_win 侧栏滑出体验
const fileViewRef = ref<InstanceType<typeof file_view_win> | null>(null);
// 移动端判断：复用 useDeviceStore 提供的全局 isMobile 状态。
// 桌面端专属的"适配窗口"开关在移动端不展示（移动端表格宽度一般刚好无需手动适配）。
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const props = defineProps({
  extendFileId: {
    type: String,
    required: true
  },
  // wfile 主键（用于 file_view_win.openWin 打开侧栏全屏预览）
  // 父级（file_view_win / file_view_full / know_view 等）需要传过来
  // 嵌入态 toolbar 的"在侧栏中打开"按钮需要此 prop 才显示
  fileid: {
    type: String,
    required: false,
  },
  scrollAble: {
    type: Boolean,
    required: false,
    default: true,
  }, maxWin: {
    type: Boolean,
    required: false,
    default: false,
  },
});
// "适配窗口宽度"开关：v-model 绑定到 el-switch 开关。
// 列宽策略由 useFitWindowLayout 负责（apply/restore），view_html.vue 只在 sync 函数里按 fitWindow 值调。
const { fitWindow, apply: applyFitWindowLayout, restore: restoreOriginalLayout, removeTableClass: removeFitWindowTableClass } = useFitWindowLayout();
// "隐藏空列"开关：v-model 绑定到 el-switch 开关。
// 标记由 useHideEmptyColumns 负责（apply/restore），view_html.vue 只在 sync 函数里按 hideEmptyCols 值调。
const { hideEmptyCols, apply: applyHideEmptyCols, restore: restoreAllColumns } = useHideEmptyColumns();
// 表格增强状态机：跟踪"是否需要跑一次 enhanceTables"。
// 'pending' = 首次加载 / 切文件 / 切增强开关 → sync 时跑 enhanceTables；之后 markDone。
// 'done' = 切 fitWindow / hideEmptyCols / sheet → sync 时不重跑 enhanceTables（保护列宽不被 enhanceTables 清掉）。
// 替代之前用 isFitWindowSwitchingBack ref 模拟一次性事件标记的 hack。
const { enhanceMode, markPending, markDone } = useEnhancementState();
const htmlVal = ref('');
const isLoading = ref(false);//加载状态：true|false
const scrollContainer = ref<HTMLElement | null>(null); // 引用内容容器（v-html 渲染目标）
const outboxRef = ref<HTMLElement | null>(null); // 引用真正发生滚动的外层容器
// 表格增强开关：true=应用拖拽/排序/美化，false=显示原始表格
const tableEnhanced = ref(true);
// 按比例缩放表格内容：50% - 200%（toolbar 滑块控制）
// 通过 transform: scale 视觉缩放 openoffice_box（layout 不缩，父级 overflow 让用户能滚看）
const contentScale = ref(100);
// 多 sheet 导航：工作表名称列表与切换函数（仅增强模式、且检测到多表时存在）
const sheetTabs = ref<string[]>([]);
const activeSheet = ref(0);
let sheetShowFn: ((index: number) => void) | null = null; // 嵌入态

// 在侧栏中打开：调 file_view_win.openWin(fileid, knowid='', true, true)
// 替代之前的 el-drawer 全屏方案——复用侧栏体验（侧边栏滑出、可关闭、不影响多文件切换）
// 第 4 个参数 maximize=true：直接进入 100% 宽最大化模式（不显示 300/1000 过渡宽度）
// knowid 传空串：view_html 没有 knowid 概念（它只是预览组件），file_view_win 内部会按 fileid 查
const openInSidebar = () => {
  if (props.fileid && fileViewRef.value) {
    fileViewRef.value.openWin(props.fileid, '', true, true);
  }
};

// 拦截 openoffice_box 内的 sheet 概览链接（<a href="#tableN">）。
// 背景：嵌入预览 + 侧栏预览同时存在时（user 切了"在侧栏中打开"），两实例 v-html 同一份 HTML，
// 都各自渲染了顶部 <a href="#tableN"> 概览链接 + <a name="tableN"> 锚点。
// 如果不拦截，浏览器原生锚点跳转找的是整个 document 的 #tableN，
// 会命中**嵌入态**的 <a name>——跨实例错位，侧栏的 sheet 切换失效。
//
// 拦截后不依赖本实例的 sheetShowFn（原始模式下 setupSheetNav 不跑，sheetShowFn 是 null）：
//   1. 永远手动 scrollIntoView 到本实例 openoffice_box 内的 <a name="tableN"> 锚点
//      —— 每个实例各自的 anchor，不跨实例
//   2. 增强模式下额外调 switchSheet(idx) 切 setupSheetNav 建好的 sheet pane
const onOpenofficeClick = (e: MouseEvent) => {
  const target = e.target as HTMLElement | null;
  if (!target) return;
  const link = target.closest('a[href^="#table"]') as HTMLAnchorElement | null;
  if (!link) return;
  const href = link.getAttribute('href') || '';
  const m = href.match(/^#table(\d+)$/i);
  if (!m) return;
  e.preventDefault();
  const idx = parseInt(m[1], 10);

  // 1. 永远：手动滚到本实例的 <a name="tableN">——原始模式 + 增强模式都生效
  if (scrollContainer.value) {
    const nameAnchor = scrollContainer.value.querySelector(
      `a[name="table${idx}"]`,
    ) as HTMLElement | null;
    if (nameAnchor) {
      nameAnchor.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }
  // 2. 增强模式：额外调 switchSheet 切 sheetShowFn（pane 切换，anchor 滚动已处理过）
  if (tableEnhanced.value) {
    switchSheet(idx);
  }
};
// v-html 内容：始终用预览专用清洗（允许 <style> 还原 Excel 样式），
// 原始/增强的区别仅在于是否调用 enhanceTables 注入交互与美化 class
const renderedHtml = computed(() =>
  farmHtmlPreviewUtils.sanitizePreviewHtml(htmlVal.value),
);
watch(() => {
  return props.extendFileId;
}, () => {
  loadText();
});
// fit-window 开关变化时：sync 一次（按当前 fitWindow 值同步列宽策略），不重跑 enhanceTables。
// 列宽安全：sync 内部只在 enhanceMode==='pending' 时跑 enhanceTables；fitWindow 切换不动 enhanceMode，
// 所以列宽不会被 enhanceTables 的 normalizeTableWidth / ensureColgroup 破坏。
watch(fitWindow, () => {
  nextTick(() => {
    syncEnhancementState(false);
  });
});
// 隐藏空列开关变化时：sync 一次（按当前 hideEmptyCols 值同步标记），不重跑 enhanceTables。
watch(hideEmptyCols, () => {
  nextTick(() => {
    syncEnhancementState(false);
  });
});
// 滚动到顶部的方法：真正发生滚动的是外层 outbox（内层已设 overflow:visible）
const scrollToTop = () => {
  if (outboxRef.value) {
    outboxRef.value.scrollTo({ top: 0, behavior: 'smooth' });
  }
  // 兜底：兼容内层容器自身可滚动的场景
  if (scrollContainer.value) {
    scrollContainer.value.scrollTop = 0;
  }
}
const loadText = () => {
  Farm2Request.submit('api/exfiles/download/html/' + props.extendFileId, RequestTypeEnum.post, isLoading)
    .then((response: DataResponse) => {
      htmlVal.value = Farm2Request.initBasePathToHtml(((response as { data: { html: string } }).data.html));
      // 新文件加载：enhanceMode 置 pending 让 sync 跑一次 enhanceTables
      markPending();
      nextTick(() => {
        syncEnhancementState(true);
      });
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
}

// 切换增强开关：v-model 双向绑定变化时同步容器状态。
// 用 watch 替代原本的 @change 监听，避免 el-plus 在 el-drawer 内 el-switch 的
// @change 事件失火问题（drawer 动画期间 v-model 切换可能不触发 @change）。
// watch 直接监听 ref 变化，不依赖 DOM 事件，任何场景（包括 drawer 内）都稳定。
// 切回"原始样式"时同步清掉 sheetTabs，避免 sheet 栏残留显示（双保险：v-if 已加 tableEnhanced 条件）。
// 切回"原始样式"时也把缩放比例重置为 100%——缩放是增强模式特性，原始样式不该保留上次的缩放值。
// 切回"原始样式"时也关闭"适配窗口"和"隐藏空列"开关——这两个开关是增强模式特性，
// toolbar 用 v-if=tableEnhanced 隐藏，但内部 ref 状态不重置会一直保留；
// 关掉避免后续切回增强时无意中"继承"上次的偏好造成困惑。
watch(tableEnhanced, (val) => {
  if (!val) {
    // 切到原始样式：清 sheet 状态（DOM 即将 v-html 重建）
    sheetTabs.value = [];
    activeSheet.value = 0;
    sheetShowFn = null;
    // 缩放比例回到 100%（缩放是增强模式特性，原始样式恢复默认）
    contentScale.value = 100;
    // 适配窗口 / 隐藏空列开关关闭（增强模式特性，原始样式下不保留偏好）
    fitWindow.value = false;
    hideEmptyCols.value = false;
  }
  // 增强开关切换：DOM 重建后 enhanceMode 置 pending 让 sync 跑一次 enhanceTables
  markPending();
  nextTick(() => {
    syncEnhancementState(true);
  });
});

// 单一同步函数：把"容器内表格增强"作为一个完整状态转换。
// 调用方只需指定"是否要跑 enhanceTables"（由 enhanceMode 控制实际是否跑）。
// 内部自动按当前 fitWindow / hideEmptyCols / tableEnhanced 值串联三个 composable。
//
// 流程（顺序固定）：
//   1. 绑定图片点击（始终，与 tableEnhanced 无关）
//   2. 列宽策略：fitWindow ? applyFitWindowLayout : restoreOriginalLayout
//   3. shouldEnhanceTables && enhanceMode==='pending' 时：
//      a. 重置 sheetTabs / activeSheet / sheetShowFn
//      b. enhanceTables（注入拖拽/排序/美化，幂等 marker 保护）
//      c. setupSheetNav（多 sheet 导航，幂等 marker 保护）
//      d. markDone()
//   4. hideEmptyCols ? applyHideEmptyCols : restoreAllColumns
//   5. 收集 sheetTabs / sheetShowFn（如果 setupSheetNav 跑了）
//
// 参数：
//   shouldEnhanceTables - 调用方希望跑 enhanceTables 的意愿（首次加载/切文件/切增强开关时=true）
const syncEnhancementState = (shouldEnhanceTables: boolean) => {
  if (!scrollContainer.value) return;

  // 1. 图片点击：始终绑定（增强模式关时也要让图片可点击查看）
  farmViewUtils.bindImgClickEvents(viewerImages.value, imgViewerRef, scrollContainer);

  // 2. 列宽策略 + fit-window 标识 class
  //    原始样式（tableEnhanced=false）下：不动列宽（避免破坏原始 table 宽），
  //    只清掉 fit-window 标识 class——原始样式不该被 fit-window 标识污染。
  //    增强样式下：按 fitWindow 开关走 apply（加 class + 等分宽）/ restore（清 class + 还原宽）。
  if (tableEnhanced.value) {
    if (fitWindow.value) {
      applyFitWindowLayout(scrollContainer.value);
    } else {
      restoreOriginalLayout(scrollContainer.value);
    }
  } else {
    removeFitWindowTableClass(scrollContainer.value);
  }

  // 3. 增强 + sheet 导航（仅在 tableEnhanced=true 且 shouldEnhanceTables && enhanceMode==='pending' 时）
  const needEnhance = shouldEnhanceTables && enhanceMode.value === 'pending' && tableEnhanced.value;
  let justEnhanced = false;
  if (needEnhance) {
    // 重置 sheet 状态（容器可能是 :key 重建的新 DOM，旧的 sheetShowFn 引用已失效）
    sheetTabs.value = [];
    activeSheet.value = 0;
    sheetShowFn = null;

    // 先增强表格（此时所有 sheet 都在 DOM 中且可见，列宽测量准确），
    // 再装 sheet 导航：后者会把非活动工作表窗格隐藏（display:none），
    // 顺序反了会导致隐藏表测到 0 宽、列宽封顶失效
    farmHtmlTableUtils.enhanceTables(scrollContainer.value);
    const nav = farmHtmlSheetNav.setupSheetNav(scrollContainer.value);
    if (nav) {
      sheetTabs.value = nav.sheets.map((s) => s.name);
      sheetShowFn = nav.show;
      activeSheet.value = 0;
      nav.show(0);
    }
    justEnhanced = true;
  }

  // 4. 隐藏空列 / 恢复
  if (hideEmptyCols.value) {
    applyHideEmptyCols(scrollContainer.value);
  } else {
    restoreAllColumns(scrollContainer.value);
  }

  // 5. 标记 done（仅在本次真正跑了 enhanceTables 时）
  if (justEnhanced) markDone();

  // 6. 同步拖拽把手的启用/禁用状态
  // 背景：fit-window（列等分容器宽）和 hideEmptyCols（隐藏空列）模式下，拖动列宽会破坏布局
  // （fit-window 等分宽度被改 / 隐藏列的 col 重新算宽）。但 `<style scoped>` + v-html 内的动态
  // 创建的 `.skc-col-resize-handle` 元素（farmHtmlTableUtils 创建的）拿不到 data-v 属性，
  // CSS 规则不命中。直接 JS 设 inline style（优先级最高，不依赖 scoped）保证生效。
  const handles = scrollContainer.value?.querySelectorAll('.skc-col-resize-handle');
  if (handles && handles.length > 0) {
    const disableDrag = fitWindow.value || hideEmptyCols.value;
    handles.forEach((h) => {
      const el = h as HTMLElement;
      el.style.display = disableDrag ? 'none' : '';
      el.style.pointerEvents = disableDrag ? 'none' : '';
    });
  }
};

// 切换工作表标签
const switchSheet = (index: number) => {
  if (index === activeSheet.value) return;
  activeSheet.value = index;
  sheetShowFn?.(index);
  // 切换后把滚动区回顶，避免停留在上一张表的滚动位置
  if (outboxRef.value) outboxRef.value.scrollTop = 0;
  // 兜底：sync 一次让 fit-window / hideEmptyCols 标记在 sheet 切换后仍然正确
  syncEnhancementState(false);
};


//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  loadText();
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc-html-viewer {
  display: flex;
  flex-direction: column;
  height: 100%;
}

/* ============ 隐藏空列 CSS 兜底 ============
   JS 端 useHideEmptyColumns.apply() 给空列加 data-skc-hidden-col="1" + 给 cell 加
   data-skc-hidden-cell="1"。但 JS 设的 inline style（col visibility:collapse / cell display:none）
   在某些浏览器/序列化场景下不可靠（Chrome 对 <col> 的样式处理特殊）——
   这里用 attribute selector 兜底，只要 attr 标记在就强制折叠，不依赖 inline style。
   关键：用 col display:none（不是 visibility:collapse）——
   table-layout:fixed 下 visibility:collapse 不塌缩 col width，col 仍按原 width 占空间；
   display:none 让 col 完全不参与布局计算，可见 col 等分容器宽真正占满。 */
:deep(.openoffice_box table col[data-skc-hidden-col]) {
  display: none !important;
}
:deep(.openoffice_box table td[data-skc-hidden-cell]),
:deep(.openoffice_box table th[data-skc-hidden-cell]) {
  display: none !important;
}

/* ============ 适配窗口宽度模式 ============
   JS 端 useFitWindowLayout.apply() 已经设了 table.style.tableLayout=fixed + max-width:100%、
   col 清 inline width 等 inline 样式。
   这里 CSS 是兜底：万一 JS 漏了某些元素，CSS 也能保证不溢出容器。
   关键：不强制 width:100%——table 宽度按列宽之和计算，max-width:100% 保证不超容器。
   若列宽之和 > 容器宽，列内容溢出（tableLayout:fixed 列宽不可压缩），
   此时由 .openoffice_box 的 overflow:visible 配合外层 outbox 横向滚动条展示。 */
.skc-html-viewer.skc-fit-window .skc-openoffice-outbox {
  overflow-x: hidden;
}
.skc-html-viewer.skc-fit-window .openoffice_box {
  max-width: 100% !important;
  box-sizing: border-box !important;
}
.skc-html-viewer.skc-fit-window .openoffice_box table {
  max-width: 100% !important;
  table-layout: fixed !important;
}
.skc-html-viewer.skc-fit-window .openoffice_box table th,
.skc-html-viewer.skc-fit-window .openoffice_box table td {
  word-break: break-all;
  overflow-wrap: break-word;
}
.skc-html-viewer.skc-fit-window .skc-col-resize-handle,
.skc-html-viewer.skc-hide-empty-cols .skc-col-resize-handle {
  /* fit-window 和 hideEmptyCols 模式下禁用列拖动：
     display:none 视觉隐藏；pointer-events:none 防止"看不到但能拖"残留事件。
     切回原始宽度/显示空列后保留 fit 模式测量的列宽——避免用户拖动破坏等分宽度。 */
  display: none !important;
  pointer-events: none !important;
}

/* 工具栏 */
.skc-html-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 12px;
  background-color: var(--el-fill-color-light, #f5f7fa);
  border-bottom: 1px solid var(--el-border-color-lighter, #ebeef5);
  flex-shrink: 0;
}
/* 缩放控件：放大镜 + 滑块 + 百分比文字 */
.skc-html-scale-control {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 180px;
}
.skc-html-scale-slider {
  flex: 1;
  min-width: 100px;
  margin: 0 4px;
}
.skc-html-scale-label {
  font-size: 12px;
  color: var(--el-text-color-regular, #606266);
  min-width: 38px;
  text-align: right;
}
.skc-html-toolbar-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary, #909399);
}
/* 全屏按钮推到工具栏右侧 */
.skc-html-fullscreen-btn {
  margin-left: auto;
  padding: 4px 8px;
  font-size: 16px;
}

/* 全屏态：el-drawer 内的 viewer，撑满 drawer body（不再用浏览器原生全屏 API，避免盖住浏览器 chrome 影响多文件切换） */
.skc-html-viewer.skc-viewer-fullscreen {
  height: 100% !important;
  max-height: none !important;
  background-color: #ffffff;
}

/* 让 drawer 内的 el-drawer__body padding 归零，viewer 才能完整贴边 */
:deep(.skc-html-fullscreen-drawer) .el-drawer__body {
  padding: 0;
  height: 100%;
  overflow: hidden;
}

.skc-openoffice-outbox {
  flex: 1;
  min-height: 0;
  width: 100%;
  overflow: auto;
  /* border-box：上下 2px 边框计入 flex 分配高度，否则边框额外叠加导致多出 4px、出现多余垂直滚动条 */
  box-sizing: border-box;
  border-top: 2px solid var(--bs-primary-border-subtle);
  border-bottom: 2px solid var(--bs-primary-border-subtle);
  /* 画布方格网格背景 */
  background-color: #f7f8fa;
  background-image:
    linear-gradient(to right, rgba(0, 0, 0, 0.02) 1px, transparent 1px),
    linear-gradient(to bottom, rgba(0, 0, 0, 0.02) 1px, transparent 1px);
  background-size: 20px 20px;
}

/* 内层内容盒子：
   - 背景透明，让画布网格透出（表格等自带白底元素像"纸"浮在网格上）；
   - 关键：取消 base.css 给 .skc-wdap-html.farm-content 设的 max-height(~80vh) 和
     overflow，加工具栏后该 max-height 大于 outbox 实际高度，会撑破 outbox 产生多余滚动条。
     让内层随内容撑开，横纵滚动统一交给 outbox */
:deep(.openoffice_box) {
  background-color: transparent;
  max-height: none !important;
  overflow: visible !important;
}

/* 嵌入知识浏览页（scrollAble=false）时：整个预览（含工具栏）尽量撑大但不超出一屏。
   viewer 限高后内部 flex 列布局，工具栏自然高度，outbox flex:1 滚动。
   侧栏弹出/抽屉等有固定高度的场景不受影响（父容器给固定高，height:100% 生效） */
.skc-html-viewer.skc-viewer-embedded {
  height: auto;
  max-height: calc(100vh - 300px);
}

/* ============ 多 Sheet 导航标签栏（Excel 风格，底部） ============ */
.skc-sheet-tabbar {
  flex-shrink: 0;
  background-color: #f0f2f5;
  border-top: 1px solid var(--el-border-color-lighter, #ebeef5);
  overflow: hidden;
}
.skc-sheet-tabbar-scroll {
  display: flex;
  align-items: stretch;
  gap: 2px;
  padding: 6px 8px;
  overflow-x: auto;
  scrollbar-width: thin;
}
/* 横向滚动条尽量细、低调 */
.skc-sheet-tabbar-scroll::-webkit-scrollbar {
  height: 6px;
}
.skc-sheet-tabbar-scroll::-webkit-scrollbar-thumb {
  background-color: rgba(0, 0, 0, 0.18);
  border-radius: 3px;
}
.skc-sheet-tab {
  flex-shrink: 0;
  max-width: 220px;
  padding: 6px 18px;
  border: 1px solid transparent;
  border-bottom: none;
  border-radius: 6px 6px 0 0;
  background-color: #e4e7ed;
  color: var(--el-text-color-regular, #606266);
  font-size: 13px;
  line-height: 1.4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  cursor: pointer;
  transition: background-color 0.15s, color 0.15s;
}
.skc-sheet-tab:hover {
  background-color: #ebeef5;
  color: var(--el-text-color-primary, #303133);
}
.skc-sheet-tab.is-active {
  background-color: #ffffff;
  color: var(--el-color-primary, #409eff);
  font-weight: 600;
  border-color: var(--el-border-color-lighter, #ebeef5);
  box-shadow: 0 -2px 0 0 var(--el-color-primary, #409eff) inset;
}

/* 非活动工作表窗格隐藏；隐藏顶部"概览"链接块、表间分隔线和重复的表标题
   （标签栏已承担导航与表名展示，模仿 Excel 底部标签体验） */
:deep(.skc-sheet-pane) {
  display: none;
}
:deep(.skc-sheet-pane.skc-sheet-pane-active) {
  display: block;
}
:deep(.skc-sheet-chrome-hidden),
:deep(.skc-has-sheet-nav hr),
:deep(.skc-sheet-pane > a[name]),
:deep(.skc-sheet-pane > a[id]) {
  display: none !important;
}

:deep(.openoffice_box center) {
  font-size: 14px;
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
  /* 设置链接之间的间距 */
}

:deep(.openoffice_box center a) {
  background-color: var(--el-color-primary);
  color: white;
  border: none;
  border-radius: 5px;
  padding: 4px 8px;
  text-decoration: none;
}

:deep(.openoffice_box center H1) {
  display: none;
}

/* ============ 以下为 HTML/Excel 文件预览的表格增强样式 ============
   全部限定在 .openoffice_box.skc-wdap-html 作用域内，不影响知识浏览等其他页面 */

/* 预览区内图片等比缩放，避免窗口收窄时比例失真 */
:deep(.openoffice_box img) {
  height: auto;
}

/* 表格外层包装（间距/圆角；横向滚动交给 outbox 统一处理，
   横向滚动条固定在画布底部） */
:deep(.openoffice_box .skc-table-wrap) {
  margin: 0 0 20px;
  border-radius: 6px;
}

/* 表格增强：功能层（所有增强表格通用） */
:deep(.openoffice_box table.skc-table-enhanced) {
  width: auto;
  max-width: none;
  /* 覆盖 .farm-content table 的 overflow:hidden，避免列宽把手被裁切 */
  overflow: visible;
}

/* 美化皮肤：仅作用于"无原生样式"的纯 HTML 表格。
   Excel/Word 导出的表格带 .skc-table-native，保留其原边框、底色、对齐，
   只获得拖拽/排序/列宽封顶等交互能力 */
:deep(.openoffice_box table.skc-table-enhanced:not(.skc-table-native)) {
  border-collapse: collapse;
  border: 1px solid var(--el-border-color, #dcdfe6);
  border-radius: 6px;
  background-color: #ffffff;
}

:deep(.openoffice_box table.skc-table-enhanced:not(.skc-table-native) td),
:deep(.openoffice_box table.skc-table-enhanced:not(.skc-table-native) th) {
  border: 1px solid var(--el-border-color, #dcdfe6);
  padding: 8px 12px;
  vertical-align: top;
}

:deep(.openoffice_box table.skc-table-enhanced:not(.skc-table-native) th) {
  background-color: var(--el-fill-color-light, #eef0f3);
  font-weight: 600;
  text-align: left;
}

/* Word 导出表格常无 <th>，表头行是 <td>，通过 class 赋予同样样式 */
:deep(.openoffice_box table.skc-table-enhanced:not(.skc-table-native) .skc-thead-row > td) {
  background-color: var(--el-fill-color-light, #eef0f3);
  font-weight: 600;
  text-align: left;
}

:deep(.openoffice_box table.skc-table-enhanced:not(.skc-table-native) tbody tr:nth-child(even)) {
  background-color: var(--el-fill-color-lighter, #fafafa);
}

:deep(.openoffice_box table.skc-table-enhanced:not(.skc-table-native) tbody tr:hover) {
  background-color: var(--el-color-primary-light-9, #ecf5ff);
}

/* 原生样式表格（Excel/Word）：恢复 HTML align/valign 属性对齐。
   base.css 的 .farm-content table td { vertical-align:top } 会盖掉 valign 属性，
   这里按属性值还原 */
:deep(.openoffice_box table.skc-table-native [valign="top"]) {
  vertical-align: top;
}
:deep(.openoffice_box table.skc-table-native [valign="middle"]) {
  vertical-align: middle;
}
:deep(.openoffice_box table.skc-table-native [valign="bottom"]) {
  vertical-align: bottom;
}
:deep(.openoffice_box table.skc-table-native [align="left"]) {
  text-align: left;
}
:deep(.openoffice_box table.skc-table-native [align="right"]) {
  text-align: right;
}
:deep(.openoffice_box table.skc-table-native [align="center"]) {
  text-align: center;
}

/* 拖过列宽后进入 fixed 布局：列宽以 <col> 为准，文字在列内换行 */
:deep(.openoffice_box table.skc-table-enhanced.skc-col-resizable) {
  table-layout: fixed;
}
:deep(.openoffice_box table.skc-table-enhanced.skc-col-resizable td),
:deep(.openoffice_box table.skc-table-enhanced.skc-col-resizable th) {
  white-space: normal;
  word-break: break-word;
  overflow-wrap: break-word;
}

/* 列宽拖拽把手 */
:deep(.openoffice_box .skc-col-resize-handle) {
  position: absolute;
  top: 0;
  right: 0;
  width: 6px;
  height: 100%;
  cursor: col-resize;
  user-select: none;
  z-index: 2;
  background-color: transparent;
  transition: background-color 0.15s;
}
:deep(.openoffice_box .skc-col-resize-handle:hover),
:deep(.openoffice_box .skc-col-resize-handle:active) {
  background-color: var(--el-color-primary, #409eff);
}

/* 可排序表头（含 Excel 导出的 <td> 表头） */
:deep(.openoffice_box .skc-sortable) {
  cursor: pointer;
  padding-right: 22px;
  user-select: none;
}
:deep(.openoffice_box .skc-sort-indicator) {
  position: absolute;
  right: 6px;
  top: 50%;
  transform: translateY(-50%);
  font-size: 11px;
  line-height: 1;
  color: var(--el-text-color-secondary, #909399);
  opacity: 0.5;
  pointer-events: none;
}
:deep(.openoffice_box .skc-sort-asc .skc-sort-indicator),
:deep(.openoffice_box .skc-sort-desc .skc-sort-indicator) {
  opacity: 1;
  color: var(--el-color-primary, #409eff);
  font-weight: bold;
}

.back-to-top-btn {
  position: fixed;
  bottom: 100px;
  right: 20px;
  background-color: var(--el-color-primary);
  color: white;
  border: none;
  border-radius: 5px;
  padding: 10px 20px;
  cursor: pointer;
  font-size: 14px;
  box-shadow: 0 4px 6px rgba(0, 0, 0, 0.1);
  z-index: 1000;
  opacity: 0.3;
}

.back-to-top-btn:hover {
  opacity: 0.8;
}
</style>

<style>
/* 非 scoped：拖拽列宽时给 body 加全局光标/禁选。
   skc-col-resizing 仅在本组件表格拖拽的瞬间存在，拖拽结束即移除，对其他页面无影响 */
body.skc-col-resizing {
  cursor: col-resize !important;
  user-select: none !important;
}
body.skc-col-resizing * {
  cursor: col-resize !important;
  user-select: none !important;
}
</style>
