<template>
  <!-- display:contents 让包装节点在布局上"消失"，父组件的样式作用于内部 el-button 时不受影响；
       同时保证组件有单一根节点，避免 Vue 对多根组件使用 v-if/ref 时的运行时警告 -->
  <span class="doodle-root" style="display: contents;">
    <el-button v-if="!props.hideTrigger" title="图片编辑" type="info" plain @click="openImageEditor">
      <el-icon>
        <PictureRounded />
      </el-icon>
    </el-button>
    <el-dialog v-model="isOpen" width="95%" top="3vh" :append-to-body="true" :show-close="false"
      :close-on-click-modal="false" @opened="handleDialogOpened" @closed="handleDialogClosed" class="doodle-dialog">
    <div class="doodle-layout">
      <!-- ============ 底层：画布（铺满整个 dialog） ============ -->
      <div v-loading="importingImage"
        element-loading-text="图片加载中…"
        element-loading-background="rgba(255, 255, 255, 0.78)"
        class="doodle-canvas-wrap" ref="canvasWrapRef">
        <div class="doodle-canvas-inner">
          <canvas ref="canvasRef" class="doodle-canvas" @pointerdown="handlePointerDown"
            @pointermove="handlePointerMove" @pointerup="handlePointerUp" @pointerleave="handlePointerUp"
            @dblclick="handleDoubleClick" @wheel.prevent="handleWheel" @contextmenu.prevent></canvas>
        </div>
        <div class="canvas-status">
          <span class="status-item">
            <el-icon><Files /></el-icon>
            图形数：{{ shapeCount }}
          </span>
          <span v-if="hasSelection" class="status-item status-item-active">
            已选中 {{ selectionCount }} 个
          </span>
          <span class="status-item">{{ TOOL_LABELS[currentTool] || '' }} · 缩放 {{ zoomPercent }}%</span>
        </div>
      </div>

      <!-- ============ 悬浮层：顶部工具栏 ============ -->
      <div class="doodle-toolbar" ref="toolbarRef">
        <!-- 工具选择 -->
        <div class="tool-group">
          <el-tooltip content="选择 (V)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'select' ? 'primary' : ''" @click="setTool('select')" class="tool-btn">
              <el-icon>
                <Pointer />
              </el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="平移 (H / 空格)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'pan' ? 'primary' : ''" @click="setTool('pan')" class="tool-btn">
              <el-icon>
                <Rank />
              </el-icon>
            </el-button>
          </el-tooltip>
        </div>


        <!-- 绘制工具 -->
        <div class="tool-group">
          <el-tooltip content="铅笔 (B)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'pen' ? 'primary' : ''" @click="setTool('pen')" class="tool-btn">
              <el-icon>
                <EditPen />
              </el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="马克笔 (M)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'marker' ? 'primary' : ''" @click="setTool('marker')" class="tool-btn">
              <el-icon>
                <Brush />
              </el-icon>
            </el-button>
          </el-tooltip>

          <el-tooltip content="橡皮擦 (E)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'eraser' ? 'primary' : ''" @click="setTool('eraser')" class="tool-btn">
              <el-icon>
                <Refrigerator />
              </el-icon>
            </el-button>
          </el-tooltip>
        </div>


        <!-- 形状工具 -->
        <div class="tool-group">
          <el-tooltip content="直线 (L)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'line' ? 'primary' : ''" @click="setTool('line')" class="tool-btn">
              <el-icon>
                <Minus />
              </el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="箭头 (A)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'arrow' ? 'primary' : ''" @click="setTool('arrow')" class="tool-btn">
              <el-icon>
                <Right />
              </el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="矩形 (R)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'roundRect' ? 'primary' : ''" @click="setTool('roundRect')" class="tool-btn">
              ▢
            </el-button>
          </el-tooltip>
          <el-tooltip content="椭圆 (O)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'ellipse' ? 'primary' : ''" @click="setTool('ellipse')" class="tool-btn">
              ◯
            </el-button>
          </el-tooltip>
          <el-tooltip content="文字 (T)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'text' ? 'primary' : ''" @click="setTool('text')" class="tool-btn">
             T
            </el-button>
          </el-tooltip>
          <el-tooltip content="马赛克 (Z)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button :type="currentTool === 'mosaic' ? 'primary' : ''" @click="setTool('mosaic')" class="tool-btn">
              <span class="mosaic-icon"></span>
            </el-button>
          </el-tooltip>
        </div>


        <!-- 颜色 & 粗细 -->
        <div class="tool-group">
          <el-tooltip content="描边颜色" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <span class="picker-wrap">
              <el-color-picker v-model="strokeColor" @change="onStrokeColorChange" @active-change="onStrokeColorActive" size="default"
                :predefine="predefineColors" />
            </span>
          </el-tooltip>
          <el-tooltip content="填充颜色（点击右侧 × 清除填充）" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <span class="picker-wrap">
              <el-color-picker v-model="fillColor" @change="onFillColorChange" @active-change="onFillColorActive" size="default" show-alpha
                :predefine="predefineColors" />
            </span>
          </el-tooltip>
          <el-tooltip content="虚线样式" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-dropdown trigger="click" @command="onDashChange">
              <el-button class="tool-btn">
                <span class="dash-preview" :style="{ borderBottom: `2px ${dashStyleName} #333` }"></span>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="solid">实线</el-dropdown-item>
                  <el-dropdown-item command="dashed">虚线</el-dropdown-item>
                  <el-dropdown-item command="dotted">点线</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </el-tooltip>
        </div>


        <!-- 粗细 -->
        <div class="tool-group">
          <span class="label-text">粗细</span>
          <el-slider v-model="strokeWidth" @change="onStrokeWidthChange" :min="1" :max="48" :step="1"
            style="width: 90px;" />
          <span class="value-text">{{ strokeWidth }}</span>
        </div>

        <!-- 文字大小 -->
        <div class="tool-group" v-if="currentTool === 'text'">
          <span class="label-text">字号</span>
          <el-slider v-model="fontSize" @change="onFontSizeChange" :min="10" :max="80" :step="2" style="width: 80px;" />
          <span class="value-text">{{ fontSize }}</span>
        </div>

        <!-- 马赛克像素大小 -->
        <div class="tool-group" v-if="currentTool === 'mosaic'">
          <span class="label-text">块大小</span>
          <el-slider v-model="pixelSize" @change="onPixelSizeChange" :min="4" :max="40" :step="2" style="width: 80px;" />
          <span class="value-text">{{ pixelSize }}</span>
        </div>


        <!-- 撤销/重做 -->
        <div class="tool-group">
          <el-tooltip content="撤销 (Ctrl+Z)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="undo" class="tool-btn" :disabled="!canUndo">
              <el-icon>
                <RefreshLeft />
              </el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="重做 (Ctrl+Y)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="redo" class="tool-btn" :disabled="!canRedo">
              <el-icon>
                <RefreshRight />
              </el-icon>
            </el-button>
          </el-tooltip>
        </div>


        <!-- 缩放 -->
        <div class="tool-group">
          <el-tooltip content="缩小 (Ctrl+-)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="zoomOut" class="tool-btn"><el-icon>
                <ZoomOut />
              </el-icon></el-button>
          </el-tooltip>
          <span class="zoom-value" @click="zoomReset" title="点击重置">{{ zoomPercent }}%</span>
          <el-tooltip content="放大 (Ctrl++)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="zoomIn" class="tool-btn"><el-icon>
                <ZoomIn />
              </el-icon></el-button>
          </el-tooltip>
          <el-tooltip content="适应画布 (F)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="zoomToFit" class="tool-btn"><el-icon>
                <FullScreen />
              </el-icon></el-button>
          </el-tooltip>
        </div>


        <!-- 背景模板 -->
        <div class="tool-group">
          <el-dropdown trigger="click" @command="onBackgroundChange">
            <el-button class="tool-btn tool-btn-wide" title="背景">
              <el-icon>
                <Grid />
              </el-icon>
              <span class="tool-btn-label">{{ backgroundLabel }}</span>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-for="(label, key) in BG_TEMPLATES" :key="key" :command="key">{{ label
                  }}</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>


        <!-- 图片操作：翻转 / 旋转（仅当有图片可操作时显示） -->
        <div class="tool-group" v-if="hasImageTarget">
          <el-tooltip content="水平翻转（左右镜像）" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="flipImageX" class="tool-btn" :disabled="cropping">
              <span class="img-op-icon img-op-flip-x" title="水平翻转">⇋</span>
            </el-button>
          </el-tooltip>
          <el-tooltip content="垂直翻转（上下镜像）" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="flipImageY" class="tool-btn" :disabled="cropping">
              <span class="img-op-icon img-op-flip-y" title="垂直翻转">⇋</span>
            </el-button>
          </el-tooltip>
          <el-tooltip content="向左旋转 90°" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="rotateImageLeft" class="tool-btn" :disabled="cropping">
              <el-icon><RefreshLeft /></el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="向右旋转 90°" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="rotateImageRight" class="tool-btn" :disabled="cropping">
              <el-icon><RefreshRight /></el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip :content="cropping ? '确认裁剪 (Enter)' : '裁剪 (C)'" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="cropping ? confirmCrop() : startCrop()" class="tool-btn"
              :type="cropping ? 'primary' : ''">
              <span class="img-op-icon">✂</span>
            </el-button>
          </el-tooltip>
          <el-tooltip v-if="cropping" content="取消裁剪 (Esc)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="cancelCrop" class="tool-btn" type="danger">
              <el-icon><Close /></el-icon>
            </el-button>
          </el-tooltip>
        </div>


        <!-- 更多操作 -->
        <div class="tool-group">
          <el-tooltip content="上移一层" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="bringForward" class="tool-btn" :disabled="!hasSelection">
              <el-icon>
                <Top />
              </el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="下移一层" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="sendBackward" class="tool-btn" :disabled="!hasSelection">
              <el-icon>
                <Bottom />
              </el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="删除选中 (Del)" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="deleteSelected" class="tool-btn" :disabled="!hasSelection" type="danger">
              <el-icon>
                <Delete />
              </el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="导入图片" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="importImage" class="tool-btn">
              <el-icon>
                <Picture />
              </el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip v-if="false" content="清空画布" placement="bottom" :show-after="500" transition="none" :hide-after="0">
            <el-button @click="clearAll" class="tool-btn" type="warning">
              <el-icon>
                <Warning />
              </el-icon>
            </el-button>
          </el-tooltip>
        </div>
      </div>

      <!-- ============ 悬浮层：左侧画笔样式面板 ============ -->
        <div class="doodle-sidebar-left" :class="{ 'sidebar-collapsed': !leftPanelOpen }">
          <div class="sidebar-header">
            <span class="sidebar-title">
              <el-icon><Brush /></el-icon>
              画笔样式
            </span>
            <el-tooltip content="折叠面板" placement="right" :show-after="500" transition="none" :hide-after="0">
              <el-icon class="sidebar-fold-btn" @click="leftPanelOpen = false"><ArrowLeftBold /></el-icon>
            </el-tooltip>
          </div>
          <div class="sidebar-body">
            <div class="palette-title">常用颜色</div>
            <div class="palette-grid">
              <div v-for="c in DEFAULT_COLORS" :key="c" class="palette-color" :class="{ active: c === strokeColor }"
                :style="{ background: c }" @click="setStrokeColor(c)" :title="c"></div>
            </div>
            <template v-if="recentColors.length">
              <div class="palette-title">最近使用</div>
              <div class="palette-grid">
                <div v-for="c in recentColors" :key="'r' + c" class="palette-color"
                  :class="{ active: c === strokeColor }" :style="{ background: c }" @click="setStrokeColor(c)"></div>
              </div>
            </template>

            <div class="palette-title">画笔预设</div>
            <div class="brush-preset-list">
              <div v-for="s in BRUSH_SIZES.slice(0, 8)" :key="'bs' + s" class="brush-preset"
                :class="{ active: strokeWidth === s }" @click="setStrokeWidth(s)">
                <span class="brush-dot" :style="{
                  width: Math.min(s, 24) + 'px',
                  height: Math.min(s, 24) + 'px',
                  background: strokeColor,
                }"></span>
                <span class="brush-label">{{ s }}px</span>
              </div>
            </div>
          </div>
        </div>

        <!-- 左侧展开按钮（折叠状态下显示） -->
        <div v-if="!leftPanelOpen" class="sidebar-toggle sidebar-toggle-left" @click="leftPanelOpen = true" title="展开画笔面板">
          <el-icon><ArrowRightBold /></el-icon>
        </div>

        <!-- 右侧展开按钮（折叠状态下显示） -->
        <div v-if="!rightPanelOpen" class="sidebar-toggle sidebar-toggle-right" @click="rightPanelOpen = true" title="展开图层面板">
          <el-icon><ArrowLeftBold /></el-icon>
        </div>

        <!-- ============ 悬浮层：右侧图层面板 ============ -->
        <div class="doodle-sidebar-right" :class="{ 'sidebar-collapsed': !rightPanelOpen }">
          <div class="sidebar-header">
            <span class="sidebar-title">
              <el-icon><Files /></el-icon>
              图层管理
            </span>
            <el-tooltip content="折叠面板" placement="left" :show-after="500" transition="none" :hide-after="0">
              <el-icon class="sidebar-fold-btn" @click="rightPanelOpen = false"><ArrowRightBold /></el-icon>
            </el-tooltip>
          </div>
          <div class="sidebar-body">
            <div class="layer-list">
              <div v-for="(layer, idx) in layerList" :key="'l' + idx" class="layer-item"
                :class="{ active: layer.selected }" @click="selectLayerByIndex(idx)">
                <el-icon size="14" class="layer-type-icon">
                  <View v-if="layer.visible" />
                  <Hide v-else />
                </el-icon>
                <span class="layer-name">{{ layer.name }}</span>
                <el-icon class="layer-action" @click.stop="moveLayerUp(idx)" size="14"
                  :class="{ 'layer-action-disabled': idx === 0 }" title="上移一层">
                  <Top />
                </el-icon>
                <el-icon class="layer-action" @click.stop="moveLayerDown(idx)" size="14"
                  :class="{ 'layer-action-disabled': idx === layerList.length - 1 }" title="下移一层">
                  <Bottom />
                </el-icon>
                <el-icon class="layer-action" @click.stop="toggleLayerVisible(idx)" size="14" :title="layer.visible ? '隐藏' : '显示'">
                  <View v-if="layer.visible" />
                  <Hide v-else />
                </el-icon>
                <el-icon class="layer-action layer-delete" @click.stop="deleteLayerByIndex(idx)" size="14" title="删除">
                  <Close />
                </el-icon>
              </div>
              <div v-if="layerList.length === 0" class="layer-empty">
                <el-icon size="24"><Picture /></el-icon>
                <div>暂无图层</div>
                <div class="layer-empty-hint">在画布上绘制内容后<br>图层将显示在这里</div>
              </div>
            </div>

            <div class="palette-title">键盘快捷键</div>
            <div class="shortcut-list">
              <div class="shortcut-row"><kbd>V</kbd><span>选择</span></div>
              <div class="shortcut-row"><kbd>B</kbd><span>铅笔</span></div>
              <div class="shortcut-row"><kbd>M</kbd><span>马克笔</span></div>
              <div class="shortcut-row"><kbd>E</kbd><span>橡皮</span></div>
              <div class="shortcut-row"><kbd>L</kbd><span>直线</span></div>
              <div class="shortcut-row"><kbd>A</kbd><span>箭头</span></div>
              <div class="shortcut-row"><kbd>R</kbd><span>矩形</span></div>
              <div class="shortcut-row"><kbd>O</kbd><span>椭圆</span></div>
              <div class="shortcut-row"><kbd>T</kbd><span>文字</span></div>
              <div class="shortcut-row"><kbd>Z</kbd><span>马赛克</span></div>
              <div class="shortcut-row"><kbd>C</kbd><span>裁剪图片</span></div>
              <div class="shortcut-row"><kbd>Ctrl+Z</kbd><span>撤销</span></div>
              <div class="shortcut-row"><kbd>Ctrl+Y</kbd><span>重做</span></div>
              <div class="shortcut-row"><kbd>Del</kbd><span>删除</span></div>
              <div class="shortcut-row"><kbd>空格</kbd><span>平移</span></div>
            </div>
          </div>
        </div>
    </div>

    <template #footer>
      <div class="dialog-footer">
        <el-button @click="isOpen = false">取消</el-button>
        <el-button type="success" @click="saveImageEditorAsImage" :loading="saving">
          {{ downloadMode ? '下载图片' : '插入到编辑器' }}
        </el-button>
      </div>
    </template>

    <!-- 图片导入子对话框：复用系统的 file_upload_box，含"上传/历史/粘贴"三种来源
         append-to-body + z-index 保证浮在图片编辑器对话框之上 -->
    <el-dialog v-model="isImportOpen" title="导入图片" width="640" style="max-width: 92%;"
      :append-to-body="true" :close-on-click-modal="false" class="doodle-import-dialog">
      <file_upload_box
        v-if="isImportOpen"
        :error-handle="onImportError"
        :updating-handle="onImportUpdating"
        :multiple="true"
        :success-handle="onImportSuccess"
        model="IMG" />
    </el-dialog>
    </el-dialog>
  </span>
</template>

<script setup lang="ts">
import { ref, computed, onBeforeUnmount, nextTick, reactive } from 'vue';
import { Editor } from '@tiptap/vue-3';
import {
  EditPen,  Rank, Brush,  Delete, Minus, Right,
  Files,  RefreshLeft, RefreshRight, ZoomOut, ZoomIn,
  FullScreen, Grid, Top, Bottom, Picture, Warning, View, Hide, Close,
  PictureRounded, Pointer, ArrowLeftBold, ArrowRightBold,
} from '@element-plus/icons-vue';
import notice from '@/components/msg/FarmNotice';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResponse } from '@/types/commons/DataResponse';
// 复用系统的文件上传组件：含"本地上传 / 历史选择 / 剪贴板粘贴"三种来源
import file_upload_box from '@/views/system/resourcefile/components/file_upload_box.vue';
import {
  DrawingEngine, DEFAULT_COLORS, BRUSH_SIZES, BACKGROUND_TEMPLATES,
  type ToolName, type BackgroundType, TOOL_NAMES, TextShape, ImageShape,
} from '../image_editor/image_editor_engine';

const props = defineProps<{
  /** tiptap 编辑器实例。仅当需要"插入到编辑器/更新图片标注"时提供；下载模式（openImageEditorForEdit）下可省略 */
  editor?: Editor;
  appKey?: string;
  appId?: string;
  setShortButtons?: (menus: Array<{ title?: string; func?: () => void; icon?: string }>) => void;
  /** 隐藏顶部触发按钮（只作为编程式打开的对话框容器使用） */
  hideTrigger?: boolean;
}>();

// ============================================================
// 状态定义
// ============================================================
const isOpen = ref(false);
const saving = ref(false);
// 侧边栏折叠状态（默认都折叠以最大化画布空间）
const leftPanelOpen = ref(false);
const rightPanelOpen = ref(false);
const canvasRef = ref<HTMLCanvasElement>();
const canvasWrapRef = ref<HTMLDivElement>();
const toolbarRef = ref<HTMLDivElement>();
/** 图片导入子对话框显隐 */
const isImportOpen = ref(false);
/** 引擎正在加载图片（导入/粘贴/标注背景图）。配合 v-loading 给用户"图片加载中…"反馈，避免大图加载时无响应 */
const importingImage = ref(false);
/** 加载计数器：多选导入并发场景下，避免"第一个完成把第二个误关闭" */
let importCounter = 0;
const beginImport = () => {
  importCounter += 1;
  importingImage.value = true;
};
const endImport = () => {
  importCounter = Math.max(0, importCounter - 1);
  if (importCounter === 0) importingImage.value = false;
  scheduleSyncState();
};
let engine: DrawingEngine | null = null;

// 图片标注模式：记录当前正在标注的图片信息，保存时替换原图
const annotatingImage = ref<{ src: string; title: string; width: string | null; height: string | null } | null>(null);
/** 下载模式（从图片预览组件打开）：不关联编辑器，不显示"插入到编辑器"，用"下载图片"替代 */
const downloadMode = ref(false);
// 待载入的图片（打开对话框后异步加载）
let pendingImageSrc: string | null = null;
/** 待载入图片的"富文本显示尺寸"——从富文本 width/height 属性取，
 *  传给 engine.importImage 让绘图器内显示 = 富文本里看到的大小（内外一致） */
let pendingDisplaySize: { width: number; height: number } | null = null;

const currentTool = ref<ToolName>(TOOL_NAMES.PEN);
const strokeColor = ref('#000000');
const fillColor = ref('rgba(255,255,255,0)');
const strokeWidth = ref(3);
const fontSize = ref(20);
/** 马赛克块大小（世界坐标像素）。越大越模糊 */
const pixelSize = ref(10);
const dashStyle = ref<'solid' | 'dashed' | 'dotted'>('solid');
const backgroundType = ref<BackgroundType>('blank');
const zoomPercent = ref(100);
const shapeCount = ref(0);
const canUndo = ref(false);
const canRedo = ref(false);
const hasSelection = ref(false);
const selectionCount = ref(0);
/** 当前选中集合中 ImageShape 的数量（用于控制"图片操作"工具组显隐） */
const imageSelectedCount = ref(0);
const recentColors = ref<string[]>([]);

const predefineColors = DEFAULT_COLORS;
const BG_TEMPLATES = BACKGROUND_TEMPLATES;

const dashStyleName = computed(() => dashStyle.value);
const backgroundLabel = computed(() => BG_TEMPLATES[backgroundType.value]);

const TOOL_LABELS: Record<string, string> = {
  select: '选择', pan: '平移', pen: '铅笔', marker: '马克笔', brush: '毛笔',
  eraser: '橡皮擦', line: '直线', arrow: '箭头', rect: '矩形',
  roundRect: '圆角矩形', ellipse: '椭圆', text: '文字', mosaic: '马赛克',
};

// 图层列表
const layerList = reactive<Array<{ name: string; visible: boolean; selected: boolean }>>([]);

// ============================================================
// 打开 & 初始化
// ============================================================
const openImageEditor = () => {
  // 若编辑器中当前选中了图片，则等同于对该图片执行"编辑图片"
  // 直接读取 tiptap 选区的 image 节点属性，无需依赖右键菜单流程
  if (props.editor?.isActive('image')) {
    const attr = props.editor.getAttributes('image') as Record<string, unknown>;
    const src = attr.src as string;
    if (src) {
      openImageEditorWithImage(src, {
        title: attr.title as string,
        width: (attr.width as string) || null,
        height: (attr.height as string) || null,
      });
      return;
    }
  }
  annotatingImage.value = null;
  downloadMode.value = false;
  pendingImageSrc = null;
  pendingDisplaySize = null;
  isOpen.value = true;
};

/**
 * 从图片预览/查看器打开图片编辑器：只编辑和下载，不关联编辑器。
 * 底部按钮显示"下载图片"而非"插入到编辑器"。
 */
const openImageEditorForEdit = (src: string) => {
  annotatingImage.value = {
    src,
    title: '',
    width: null,
    height: null,
  };
  downloadMode.value = true;
  pendingImageSrc = src;
  isOpen.value = true;
};

/**
 * 以图片标注模式打开图片编辑器
 * @param src 图片 URL
 * @param attrs 原图属性（保存时用来 updateAttributes）
 */
const openImageEditorWithImage = (src: string, attrs: { title?: string; width?: string | null; height?: string | null }) => {
  annotatingImage.value = {
    src,
    title: attrs.title || '',
    width: attrs.width || null,
    height: attrs.height || null,
  };
  downloadMode.value = false;
  pendingImageSrc = src;
  // 从 attrs 里提取"富文本显示尺寸"——传给引擎后，绘图器内图片大小 = 富文本里看到的大小
  //   - width 必填（CSS 像素字符串 → Number）
  //   - height 可选：富文本里若 height 为 null（浏览器按图片原始比例算），这里 height=0，由引擎按 naturalWidth/naturalHeight 比例补
  //   - 都没有：pendingDisplaySize = null → 引擎降级到"撑满画布"（保留旧行为）
  const w = attrs.width ? Number(attrs.width) : 0;
  const h = attrs.height ? Number(attrs.height) : 0;
  pendingDisplaySize = w > 0 ? { width: w, height: h } : null;
  isOpen.value = true;
};

/**
 * 供 tiptap_editor 调用：选中图片时返回"编辑图片"菜单项，由外部追加到快捷菜单
 */
const getImageAnnotateMenu = (attr: Record<string, unknown>) => {
  const src = attr.src as string;
  if (!src) return null;
  return {
    title: '编辑图片',
    icon: 'EditPen',
    func: () => {
      openImageEditorWithImage(src, {
        title: attr.title as string,
        width: (attr.width as string) || null,
        height: (attr.height as string) || null,
      });
    },
  };
};

/**
 * 快捷菜单接入 —— 由 tiptap_editor 在选中图片时调用。
 * 保留兼容，内部走 setShortButtons（会覆盖，不推荐直接用）
 */
const chooseHandle = (name: string, attr: Record<string, unknown>) => {
  if (name !== 'image') return;
  const menu = getImageAnnotateMenu(attr);
  if (menu && props.setShortButtons) {
    props.setShortButtons([menu]);
  }
};

const handleDialogOpened = async () => {
  await nextTick();
  if (!canvasRef.value || !canvasWrapRef.value) return;

  // 不再手动设置 style.width/height —— 让 CSS 布局决定显示尺寸，
  // ResizeObserver 只根据实际渲染尺寸更新内部像素缓冲区。
  engine = new DrawingEngine(canvasRef.value);
  engine.currentTool = currentTool.value;
  engine.currentStyle.strokeColor = strokeColor.value;
  engine.currentStyle.strokeWidth = strokeWidth.value;
  engine.currentFontSize = fontSize.value;
  engine.currentPixelSize = pixelSize.value;
  // 引擎主动退出裁剪时（如 commitCrop 内部）通知 UI 同步
  engine.onCropExit = () => { cropping.value = false; };

  // 初次以实际渲染尺寸初始化
  const initRect = canvasRef.value.getBoundingClientRect();
  engine.resizeCanvas(initRect.width, initRect.height);

  syncState();
  window.addEventListener('keydown', handleKeydown);
  window.addEventListener('paste', handleClipboardPaste);

  // 监听 canvas 元素本身的尺寸变化（含侧边栏折叠/窗口大小变化）
  resizeObserver = new ResizeObserver((entries) => {
    if (!engine || !canvasRef.value) return;
    for (const entry of entries) {
      const cr = entry.contentRect;
      if (cr.width > 0 && cr.height > 0) {
        engine.resizeCanvas(cr.width, cr.height);
      }
    }
  });
  resizeObserver.observe(canvasRef.value);

  // 监听工具栏高度变化（换行会导致高度变化），同步到 CSS 变量
  // 让画布/侧栏顶部始终紧贴工具栏底部
  const syncToolbarHeight = () => {
    if (!toolbarRef.value) return;
    const h = toolbarRef.value.getBoundingClientRect().height;
    const layout = toolbarRef.value.parentElement as HTMLElement | null;
    if (layout) layout.style.setProperty('--toolbar-h', `${Math.ceil(h)}px`);
  };
  syncToolbarHeight();
  toolbarObserver = new ResizeObserver(syncToolbarHeight);
  if (toolbarRef.value) toolbarObserver.observe(toolbarRef.value);

  // 若有待载入的图片（图片标注模式），作为背景加载
  if (pendingImageSrc && engine) {
    beginImport();
    // pendingDisplaySize 有值时按富文本显示尺寸导入（内外一致）；null 时降级到"撑满画布"
    const importOpts: { asBackground: true; displaySize?: { width: number; height: number } } = { asBackground: true };
    if (pendingDisplaySize) importOpts.displaySize = pendingDisplaySize;
    engine
      .importImage(pendingImageSrc, importOpts)
      .then(() => {
        // 关键：不再调 zoomToFit ——它会把小图放大、把大图再缩，导致图片脱离"原始尺寸"感受。
        // importImage 内部已经处理了"大图缩到画布内、小图保持原尺寸"（scale = Math.min(..., 1)），
        // 并已把图片放在画布可视区域中心。这里只需把视口 zoom 复位到 1x，即可实现"按原有大小展示"。
        if (engine) {
          engine.zoomReset();
        }
      })
      .finally(endImport);
    pendingImageSrc = null;
    // 切换到铅笔工具，方便标注
    setTool(TOOL_NAMES.PEN);
  }
};

let resizeObserver: ResizeObserver | null = null;
let toolbarObserver: ResizeObserver | null = null;

const handleDialogClosed = () => {
  if (engine) {
    engine.destroy();
    engine = null;
  }
  if (resizeObserver) {
    resizeObserver.disconnect();
    resizeObserver = null;
  }
  if (toolbarObserver) {
    toolbarObserver.disconnect();
    toolbarObserver = null;
  }
  window.removeEventListener('keydown', handleKeydown);
  window.removeEventListener('paste', handleClipboardPaste);
  layerList.splice(0);
  // 清理图片标注模式状态
  annotatingImage.value = null;
  downloadMode.value = false;
  pendingImageSrc = null;
  pendingDisplaySize = null;
  // 清理裁剪状态（保险起见，防止下次打开时残留）
  cropping.value = false;
};

// ============================================================
// 状态同步
// ============================================================
const syncState = () => {
  if (!engine) return;
  shapeCount.value = engine.shapeCount;
  canUndo.value = engine.canUndo;
  canRedo.value = engine.canRedo;
  hasSelection.value = engine.hasSelection;
  selectionCount.value = engine.selectedShapes.size;
  // 统计选中的图片数（图片操作按钮的显隐依据）
  let imgCnt = 0;
  engine.selectedShapes.forEach(s => { if (s instanceof ImageShape) imgCnt++; });
  imageSelectedCount.value = imgCnt;
  zoomPercent.value = Math.round(engine.zoom * 100);

  // 更新图层列表
  layerList.splice(0);
  const sorted = [...engine.shapes].sort((a, b) => b.zIndex - a.zIndex);
  sorted.forEach(s => {
    const nameMap: Record<string, string> = {
      freehand: '手绘', line: '线条', rect: '矩形',
      ellipse: '椭圆', text: '文字', image: '图片', mosaic: '马赛克',
    };
    // 图层名直接用类型名。以前追加的 "#3" 是 z-index 序号，用户容易误认为图层 ID/名称，
    // 且移动图层时会变化 → 反而不稳定。多个同类型形状靠位置和缩略图区分即可。
    // 文本形状追加内容片段（前 12 字），比"文字"更好识别
    let name = nameMap[s.type] || s.type;
    if (s instanceof TextShape && s.text) {
      const preview = s.text.trim().slice(0, 12);
      if (preview) name = `文字："${preview}${s.text.length > 12 ? '…' : ''}"`;
    }
    layerList.push({
      name,
      visible: s.visible,
      selected: s.selected,
    });
  });
};

// 装饰状态：每次渲染后更新
let syncTimer: number | null = null;
const scheduleSyncState = () => {
  if (syncTimer !== null) return;
  syncTimer = window.setTimeout(() => { syncState(); syncTimer = null; }, 50);
};

// ============================================================
// 工具事件
// ============================================================
const setTool = (tool: ToolName) => {
  currentTool.value = tool;
  if (engine) {
    engine.currentTool = tool;
    if (tool !== TOOL_NAMES.SELECT) engine.deselectAll();
    scheduleSyncState();
  }
  // 重置光标
  if (canvasRef.value) {
    const cursorMap: Record<string, string> = {
      select: 'default',
      pan: 'grab',
      eraser: 'crosshair',
      text: 'text',
    };
    canvasRef.value.style.cursor = cursorMap[tool] || 'crosshair';
  }
};

const setStrokeColor = (c: string) => {
  strokeColor.value = c;
  onStrokeColorChange(c);
};

const setStrokeWidth = (w: number) => {
  strokeWidth.value = w;
  onStrokeWidthChange(w);
};

const onStrokeColorChange = (val: string | null) => {
  if (!engine || !val) return;
  engine.currentStyle.strokeColor = val;
  // 记录最近使用色
  if (!recentColors.value.includes(val)) {
    recentColors.value.unshift(val);
    if (recentColors.value.length > 10) recentColors.value.pop();
  }
  // 修改选中形状的描边色
  engine.selectedShapes.forEach(s => { s.style.strokeColor = val; });
  if (engine.selectedShapes.size) { engine.saveState(); engine.render(); }
};

/** 拖动吸管时的实时预览（不入栈撤销/不写入最近色） */
const onStrokeColorActive = (val: string | null) => {
  if (!engine || !val) return;
  strokeColor.value = val;
  engine.currentStyle.strokeColor = val;
  engine.selectedShapes.forEach(s => { s.style.strokeColor = val; });
  if (engine.selectedShapes.size) engine.render();
};

/**
 * 判断颜色 alpha 是否为 0
 */
const isAlphaZero = (val: string | null): boolean => {
  if (!val) return true;
  if (val === 'transparent') return true;
  const m = val.match(/^rgba?\(([^)]+)\)$/i);
  if (m) {
    const parts = m[1].split(',').map(s => s.trim());
    if (parts.length === 4 && Number(parts[3]) === 0) return true;
  }
  return false;
};

/**
 * 提取颜色的 RGB 部分（用于判断"色相是否改变"）
 */
const getRGBPart = (val: string | null): string => {
  if (!val) return '';
  const m = val.match(/^rgba?\(([^)]+)\)$/i);
  if (m) {
    const parts = m[1].split(',').map(s => s.trim());
    return parts.slice(0, 3).join(',');
  }
  return val;
};

// 记录上次 active-change 的颜色值
let lastActiveColor: string | null = null;

const onFillColorActive = (val: string | null) => {
  if (!engine) return;
  let c = val || 'transparent';
  // 上次颜色：优先用记录的 lastActiveColor；若无（第一次 active），用当前 fillColor
  const prev = lastActiveColor !== null ? lastActiveColor : fillColor.value;
  // 检测："上次是透明 & 现在也是透明 & RGB 部分变了" → 用户点了色板但没动 alpha，补 alpha=1
  if (
    isAlphaZero(prev) &&
    isAlphaZero(c) &&
    getRGBPart(prev) !== getRGBPart(c)
  ) {
    const m = c.match(/^rgba?\(([^)]+)\)$/i);
    if (m) {
      const parts = m[1].split(',').map(s => s.trim());
      if (parts.length === 4) {
        c = `rgba(${parts[0]}, ${parts[1]}, ${parts[2]}, 1)`;
      }
    }
  }
  lastActiveColor = c;
  fillColor.value = c;
  engine.currentStyle.fillColor = c;
  engine.selectedShapes.forEach(s => { s.style.fillColor = c; });
  if (engine.selectedShapes.size) engine.render();
};

const onFillColorChange = (val: string | null) => {
  if (!engine) return;
  const c = val || 'transparent';
  // 点确定：完全尊重用户的最终选择，不做任何补偿
  lastActiveColor = null; // 重置，下次打开重新记录
  fillColor.value = c;
  engine.currentStyle.fillColor = c;
  engine.selectedShapes.forEach(s => { s.style.fillColor = c; });
  if (engine.selectedShapes.size) { engine.saveState(); engine.render(); }
};

/** 清除填充：完全透明 */
// const clearFillColor = () => {
//   if (!engine) return;
//   fillColor.value = 'rgba(255,255,255,0)';
//   engine.currentStyle.fillColor = 'transparent';
//   engine.selectedShapes.forEach(s => { s.style.fillColor = 'transparent'; });
//   lastActiveColor = null;
//   if (engine.selectedShapes.size) { engine.saveState(); engine.render(); }
// };

const onStrokeWidthChange = (val: number | number[]) => {
  const v = Array.isArray(val) ? val[0] : val;
  if (!engine) return;
  engine.currentStyle.strokeWidth = v;
  engine.selectedShapes.forEach(s => { s.style.strokeWidth = v; });
  if (engine.selectedShapes.size) { engine.saveState(); engine.render(); }
};

const onFontSizeChange = (val: number | number[]) => {
  const v = Array.isArray(val) ? val[0] : val;
  if (!engine) return;
  engine.currentFontSize = v;
  engine.selectedShapes.forEach(s => {
    if (s instanceof TextShape) s.fontSize = v;
  });
  if (engine.selectedShapes.size) { engine.saveState(); engine.render(); }
};

/**
 * 马赛克块大小仅影响"下一次绘制的马赛克"，
 * 不追溯修改已烘焙的马赛克（那需要重新采样底层，行为语义会更复杂，暂不做）
 */
const onPixelSizeChange = (val: number | number[]) => {
  const v = Array.isArray(val) ? val[0] : val;
  if (!engine) return;
  engine.currentPixelSize = v;
};

const onDashChange = (val: string) => {
  dashStyle.value = val as 'solid' | 'dashed' | 'dotted';
  if (!engine) return;
  const dashMap: Record<string, number[]> = { solid: [], dashed: [8, 4], dotted: [2, 4] };
  engine.currentStyle.dash = dashMap[val];
  engine.selectedShapes.forEach(s => { s.style.dash = dashMap[val]; });
  if (engine.selectedShapes.size) { engine.saveState(); engine.render(); }
};

const onBackgroundChange = (val: string) => {
  backgroundType.value = val as BackgroundType;
  if (engine) { engine.backgroundType = val as BackgroundType; engine.render(); }
};

// ============================================================
// 撤销/重做/缩放
// ============================================================
const undo = () => { engine?.undo(); scheduleSyncState(); };
const redo = () => { engine?.redo(); scheduleSyncState(); };
const zoomIn = () => { engine?.zoomIn(); scheduleSyncState(); };
const zoomOut = () => { engine?.zoomOut(); scheduleSyncState(); };
const zoomReset = () => { engine?.zoomReset(); scheduleSyncState(); };
const zoomToFit = () => { engine?.zoomToFit(); scheduleSyncState(); };

const bringForward = () => { engine?.bringForward(); scheduleSyncState(); };
const sendBackward = () => { engine?.sendBackward(); scheduleSyncState(); };
const deleteSelected = () => { engine?.deleteSelected(); scheduleSyncState(); };

// ============================================================
// 图片翻转 / 旋转
//   规则：优先作用于"当前选中的所有 ImageShape"；
//        若无选中，且处于图片标注模式，则作用于背景图（zIndex=-1 那张锁定图）。
// ============================================================
/** 是否存在可被翻转/旋转的目标图片 —— 用来控制工具组按钮是否显示 */
const hasImageTarget = computed(() => {
  // 至少有一张选中的图片
  if (imageSelectedCount.value > 0) return true;
  // 或者处于图片标注模式（背景图为默认回退目标）
  return !!annotatingImage.value;
});

/** 找到"图片标注模式"下的背景图（zIndex<0 的第一张 ImageShape），供回退目标使用 */
const findAnnotationBgImage = (): ImageShape | null => {
  if (!engine) return null;
  return engine.findFirstShape((s): s is ImageShape => s instanceof ImageShape && s.zIndex < 0);
};

const flipImageX = () => {
  if (!engine) return;
  engine.flipImages('x', findAnnotationBgImage());
  scheduleSyncState();
};
const flipImageY = () => {
  if (!engine) return;
  engine.flipImages('y', findAnnotationBgImage());
  scheduleSyncState();
};
const rotateImageLeft = () => {
  if (!engine) return;
  engine.rotateImages(-90, findAnnotationBgImage());
  scheduleSyncState();
};
const rotateImageRight = () => {
  if (!engine) return;
  engine.rotateImages(90, findAnnotationBgImage());
  scheduleSyncState();
};

// ============================================================
// 图片裁剪
//   目标图片选择规则同翻转/旋转：优先"选中的第一张图片"，回退到"背景图（标注模式）"
//   进入模式后画布上出现选框，其它工具停用，只有 Enter/Esc 或 UI 按钮生效
// ============================================================
const cropping = ref(false);

const startCrop = () => {
  if (!engine) return;
  // 找目标：先看选中集合，再回退到背景图
  let target: ImageShape | null = null;
  engine.selectedShapes.forEach(s => { if (!target && s instanceof ImageShape) target = s; });
  if (!target) target = findAnnotationBgImage();
  if (!target) {
    notice.byInfo('请先选中一张图片');
    return;
  }
  const ok = engine.enterCropMode(target);
  if (ok) {
    cropping.value = true;
    // 裁剪期间强制切到选择工具（阻止其它绘制交互）
    setTool(TOOL_NAMES.SELECT);
    scheduleSyncState();
  }
};

const confirmCrop = async () => {
  if (!engine || !cropping.value) return;
  const ok = await engine.commitCrop();
  cropping.value = false;
  if (!ok) notice.byError('裁剪失败');
  scheduleSyncState();
};

const cancelCrop = () => {
  if (!engine) return;
  engine.cancelCrop();
  cropping.value = false;
  scheduleSyncState();
};

const clearAll = () => {
  if (!engine) return;
  if (engine.shapeCount === 0) return;
  ElMessageBoxConfirm('确定要清空整个画布吗？此操作可撤销。').then(() => {
    engine?.clearAll();
    scheduleSyncState();
  }).catch(() => { /* 取消 */ });
};

// 简易 confirm 包装（避免额外依赖）
const ElMessageBoxConfirm = (msg: string) => {
  return new Promise<void>((resolve, reject) => {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const el = (window as any).ElementPlus?.ElMessageBox
      || null;
    if (el) {
      el.confirm(msg).then(resolve).catch(reject);
    } else {
      if (window.confirm(msg)) resolve(); else reject();
    }
  });
};

// ============================================================
// 画布事件
// ============================================================
const handlePointerDown = (e: PointerEvent) => {
  if (!engine) return;
  (e.target as HTMLElement).setPointerCapture?.(e.pointerId);
  // 文字工具的直觉行为：点击 → 立刻进入编辑 → 完成后切回"选择"
  //   避免用户点已有文本以为进入编辑，结果又叠了一个文本框
  const isTextTool = currentTool.value === TOOL_NAMES.TEXT;
  const shapesBefore = engine.shapeCount;
  engine.onPointerDown(e.clientX, e.clientY, e.shiftKey);
  if (isTextTool && engine.shapeCount > shapesBefore) {
    const created = engine.shapes[engine.shapes.length - 1];
    if (created instanceof TextShape) {
      // 直接弹输入框；不用 setTimeout —— prompt 是同步阻塞，
      // 关闭后再走后续逻辑不会导致重复触发 pointer 事件
      const input = window.prompt('输入文字', '');
      if (input && input.trim()) {
        created.text = input;
        engine.saveState();
      } else {
        // 用户取消或空文本 → 撤销刚才的占位文本
        engine.shapes.pop();
      }
      engine.render();
      // 切回"选择"工具；若文本已确认，顺便选中它，用户可直接拖动/缩放
      setTool(TOOL_NAMES.SELECT);
      if (created.text && engine.shapes.includes(created)) {
        engine.selectShape(created, false);
      }
    }
  }
  scheduleSyncState();
};

const handlePointerMove = (e: PointerEvent) => {
  if (!engine) return;
  engine.onPointerMove(e.clientX, e.clientY, e.shiftKey);
  // 裁剪模式：光标提示（悬停句柄 = resize 光标；框内 = move 光标；框外 = 默认）
  if (cropping.value && engine.cropRect && canvasRef.value) {
    const pos = engine.getLogicalPos(e.clientX, e.clientY);
    const handle = engine.cropHitTestHandlePublic(pos);
    let cursor = 'default';
    if (handle) {
      const cursorMap: Record<string, string> = {
        nw: 'nwse-resize', se: 'nwse-resize',
        ne: 'nesw-resize', sw: 'nesw-resize',
        n: 'ns-resize', s: 'ns-resize',
        e: 'ew-resize', w: 'ew-resize',
      };
      cursor = cursorMap[handle] || 'default';
    } else {
      const r = engine.cropRect;
      if (pos.x >= r.x && pos.x <= r.x + r.width && pos.y >= r.y && pos.y <= r.y + r.height) {
        cursor = 'move';
      }
    }
    if (canvasRef.value.style.cursor !== cursor) canvasRef.value.style.cursor = cursor;
    return;
  }
  // 更新光标提示：如果悬停在句柄上，展示对应 resize 光标
  if (!engine.isDrawing && !engine.isDragging && !engine.isResizing && currentTool.value === TOOL_NAMES.SELECT) {
    const pos = engine.getLogicalPos(e.clientX, e.clientY);
    let cursor = 'default';
    for (const shape of engine.selectedShapes) {
      const handle = shape.hitTestHandle(pos, engine.zoom);
      if (handle) {
        const cursorMap: Record<string, string> = {
          nw: 'nwse-resize', se: 'nwse-resize',
          ne: 'nesw-resize', sw: 'nesw-resize',
          n: 'ns-resize', s: 'ns-resize',
          e: 'ew-resize', w: 'ew-resize',
        };
        cursor = cursorMap[handle] || 'default';
        break;
      }
    }
    if (cursor === 'default') {
      // 检查是否在选中对象内部
      for (const shape of engine.selectedShapes) {
        if (shape.containsPoint(pos, engine.zoom)) { cursor = 'move'; break; }
      }
    }
    if (canvasRef.value && canvasRef.value.style.cursor !== cursor) {
      canvasRef.value.style.cursor = cursor;
    }
  }
};

const handlePointerUp = () => {
  if (!engine) return;
  engine.onPointerUp();
  scheduleSyncState();
};

const handleDoubleClick = (e: MouseEvent) => {
  if (!engine) return;
  const pos = engine.getLogicalPos(e.clientX, e.clientY);
  // 检查是否双击了文本
  for (let i = engine.shapes.length - 1; i >= 0; i--) {
    const s = engine.shapes[i];
    if (s instanceof TextShape && s.containsPoint(pos, engine.zoom)) {
      const newText = window.prompt('编辑文字', s.text);
      if (newText !== null) { s.text = newText; engine.saveState(); engine.render(); scheduleSyncState(); }
      return;
    }
  }
  // 空白双击：如果当前工具为 select，切到 text 工具并创建文本
  if (currentTool.value === TOOL_NAMES.SELECT || currentTool.value === TOOL_NAMES.PAN) {
    const newText = window.prompt('输入文字');
    if (newText) {
      const t = new TextShape();
      t.x = pos.x; t.y = pos.y; t.text = newText;
      t.fontSize = fontSize.value;
      t.style = { ...engine.currentStyle, fillColor: strokeColor.value, strokeWidth: 0 };
      t.zIndex = engine.shapes.length;
      engine.shapes.push(t);
      engine.saveState();
      engine.render();
      scheduleSyncState();
    }
  }
};

const handleWheel = (e: WheelEvent) => {
  if (!engine) return;
  if (e.ctrlKey) {
    if (e.deltaY < 0) engine.zoomIn(); else engine.zoomOut();
    scheduleSyncState();
  } else {
    // 平移
    engine.offsetX -= e.deltaX;
    engine.offsetY -= e.deltaY;
    engine.render();
  }
};

// ============================================================
// 键盘快捷键
// ============================================================
const handleKeydown = (e: KeyboardEvent) => {
  if (!isOpen.value || !engine) return;
  // 若焦点在输入元素上则不处理
  const t = e.target as HTMLElement;
  if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.isContentEditable)) return;

  // 裁剪模式：只响应 Enter/Esc，其它按键统统屏蔽
  if (cropping.value) {
    if (e.key === 'Enter') { e.preventDefault(); confirmCrop(); return; }
    if (e.key === 'Escape') { e.preventDefault(); cancelCrop(); return; }
    return;
  }

  if (e.ctrlKey || e.metaKey) {
    if (e.key === 'z' || e.key === 'Z') { e.preventDefault(); undo(); return; }
    if (e.key === 'y' || e.key === 'Y') { e.preventDefault(); redo(); return; }
    if (e.key === 'a' || e.key === 'A') { e.preventDefault(); engine.selectAll(); scheduleSyncState(); return; }
    if (e.key === '+' || e.key === '=') { e.preventDefault(); zoomIn(); return; }
    if (e.key === '-') { e.preventDefault(); zoomOut(); return; }
    if (e.key === '0') { e.preventDefault(); zoomReset(); return; }
    return;
  }

  const keyMap: Record<string, ToolName> = {
    'v': TOOL_NAMES.SELECT, 'V': TOOL_NAMES.SELECT,
    'h': TOOL_NAMES.PAN, 'H': TOOL_NAMES.PAN,
    'b': TOOL_NAMES.PEN, 'B': TOOL_NAMES.PEN,
    'm': TOOL_NAMES.MARKER, 'M': TOOL_NAMES.MARKER,
    'p': TOOL_NAMES.BRUSH, 'P': TOOL_NAMES.BRUSH,
    'e': TOOL_NAMES.ERASER, 'E': TOOL_NAMES.ERASER,
    'l': TOOL_NAMES.LINE, 'L': TOOL_NAMES.LINE,
    'a': TOOL_NAMES.ARROW, 'A': TOOL_NAMES.ARROW,
    'r': TOOL_NAMES.RECT, 'R': TOOL_NAMES.RECT,
    'o': TOOL_NAMES.ELLIPSE, 'O': TOOL_NAMES.ELLIPSE,
    't': TOOL_NAMES.TEXT, 'T': TOOL_NAMES.TEXT,
    'z': TOOL_NAMES.MOSAIC, 'Z': TOOL_NAMES.MOSAIC,
  };
  if (keyMap[e.key]) { setTool(keyMap[e.key]); return; }

  if (e.key === 'Delete' || e.key === 'Backspace') {
    if (engine.hasSelection) { e.preventDefault(); deleteSelected(); return; }
  }

  if (e.key === 'f' || e.key === 'F') { zoomToFit(); return; }
  // 图片裁剪快捷键（仅当有图片目标时）
  if ((e.key === 'c' || e.key === 'C') && hasImageTarget.value) { startCrop(); return; }
  if (e.key === ' ') {
    // 临时进入 pan 模式（松开还原）
    e.preventDefault();
    if (currentTool.value !== TOOL_NAMES.PAN) {
      prevTool = currentTool.value;
      setTool(TOOL_NAMES.PAN);
    }
    return;
  }

  if (e.key === 'Escape') {
    engine.deselectAll();
    scheduleSyncState();
    return;
  }
};

let prevTool: ToolName | null = null;
const handleKeyup = (e: KeyboardEvent) => {
  if (e.key === ' ' && prevTool !== null) {
    setTool(prevTool);
    prevTool = null;
  }
};
window.addEventListener('keyup', handleKeyup);

// ============================================================
// 剪贴板粘贴图片
// ============================================================
const handleClipboardPaste = (e: ClipboardEvent) => {
  if (!isOpen.value || !engine) return;
  const items = e.clipboardData?.items;
  if (!items) return;
  for (let i = 0; i < items.length; i++) {
    if (items[i].type.startsWith('image/')) {
      const file = items[i].getAsFile();
      if (file) {
        // 蒙层从 Ctrl+V 那一刻开始显示，覆盖 FileReader 读取 + Image 加载全过程（尤其大图）
        beginImport();
        const reader = new FileReader();
        reader.onload = () => {
          if (typeof reader.result === 'string') {
            engine!.importImage(reader.result).finally(endImport);
          } else {
            // dataURL 读取结果异常，主动收尾
            endImport();
          }
        };
        reader.onerror = () => {
          // FileReader 读取失败，也要收尾
          endImport();
        };
        reader.readAsDataURL(file);
        return;
      }
    }
  }
};

// ============================================================
// 图片导入
// ============================================================

/** 点击工具栏"图片"按钮 → 打开系统上传组件（支持本地/历史/粘贴三种来源、多选、进度） */
const importImage = () => { isImportOpen.value = true; };

/** file_upload_box 上传/选择成功回调
 *  - response.data = { id, filename, title }
 *  - remaining：剩余待完成的文件数（多选场景），=0 时关闭对话框
 *  - 用服务器返回的 URL 走 engine.importImage —— 与右键"编辑图片"同链路，
 *    避免走 base64 撑大画布内存
 */
const onImportSuccess = (response: DataResponse, remaining: number = 0) => {
  if (response.code !== 1) return;
  const img = response.data as { id: string; filename: string; title: string };
  const url = Farm2Request.getFullPath('api/files/download/' + img.id);
  if (engine) {
    // 蒙层从服务器返回 URL 后开始显示，覆盖浏览器下载/解码大图的过程
    beginImport();
    engine.importImage(url).finally(endImport);
  }
  if (remaining <= 0) {
    isImportOpen.value = false;
  }
};

const onImportError = (msg: { message: string }) => {
  notice.byError(msg.message || '图片上传失败');
};

const onImportUpdating = () => { /* 进度已由 file_upload_box 内部展示 */ };

// ============================================================
// 图层管理
// ============================================================
const selectLayerByIndex = (idx: number) => {
  if (!engine) return;
  const sorted = [...engine.shapes].sort((a, b) => b.zIndex - a.zIndex);
  const shape = sorted[idx];
  if (shape) { engine.selectShape(shape, false); scheduleSyncState(); }
};

const toggleLayerVisible = (idx: number) => {
  if (!engine) return;
  const sorted = [...engine.shapes].sort((a, b) => b.zIndex - a.zIndex);
  const shape = sorted[idx];
  if (shape) { shape.visible = !shape.visible; engine.render(); scheduleSyncState(); }
};

const deleteLayerByIndex = (idx: number) => {
  if (!engine) return;
  const sorted = [...engine.shapes].sort((a, b) => b.zIndex - a.zIndex);
  const shape = sorted[idx];
  if (shape) {
    engine.shapes = engine.shapes.filter(s => s !== shape);
    engine.selectedShapes.delete(shape);
    engine.saveState();
    engine.render();
    scheduleSyncState();
  }
};

/**
 * 图层上移/下移：操作对象是图层项自身（不依赖是否被选中）。
 *   layerList 按 zIndex 降序排列（顶层在前），因此：
 *     - 上移 = 与 layerList 中前一项交换 zIndex（zIndex 更大 → 更靠上层）
 *     - 下移 = 与 layerList 中后一项交换 zIndex
 *   已在顶部/底部的图层不做操作。
 */
const moveLayerUp = (idx: number) => {
  if (!engine || idx <= 0) return;
  const sorted = [...engine.shapes].sort((a, b) => b.zIndex - a.zIndex);
  const cur = sorted[idx];
  const prev = sorted[idx - 1]; // 视觉上更靠顶层的
  if (!cur || !prev) return;
  const tmp = cur.zIndex;
  cur.zIndex = prev.zIndex;
  prev.zIndex = tmp;
  engine.saveState();
  engine.render();
  scheduleSyncState();
};

const moveLayerDown = (idx: number) => {
  if (!engine) return;
  const sorted = [...engine.shapes].sort((a, b) => b.zIndex - a.zIndex);
  if (idx >= sorted.length - 1) return;
  const cur = sorted[idx];
  const next = sorted[idx + 1]; // 视觉上更靠底层的
  if (!cur || !next) return;
  const tmp = cur.zIndex;
  cur.zIndex = next.zIndex;
  next.zIndex = tmp;
  engine.saveState();
  engine.render();
  scheduleSyncState();
};

// ============================================================
// 保存 & 插入编辑器
// ============================================================
const saveImageEditorAsImage = async () => {
  if (!engine) return;
  if (engine.shapeCount === 0) {
    notice.byInfo('画布为空，请先绘制内容');
    return;
  }
  saving.value = true;
  try {
    // 先取消所有选中，避免导出时有选中框
    engine.deselectAll();
    engine.render();
    await nextTick();

    // 计算所有可见内容的联合边界（背景图 + 标注/绘制），加 4px 边距防止描边被裁
    // 统一在 if/else 之前算一次：新图片模式 / 图片标注模式 / 下载模式都走这个 bbox
    // —— 避免把整个画布（含大片空白）一起导出并插入富文本
    const bbox = engine.getContentBBox(4);
    if (!bbox) {
      notice.byInfo('画布为空');
      saving.value = false;
      return;
    }

    // 图片标注/下载模式：需要等背景图加载完，避免导出的是占位图
    if (annotatingImage.value) {
      const bgImage = engine.findFirstShape((s): s is ImageShape => s instanceof ImageShape && s.zIndex < 0)
        || engine.findFirstShape((s): s is ImageShape => s instanceof ImageShape);
      if (bgImage) {
        await waitImageLoad(bgImage.src);
      }
    }
    // 统一按内容边界导出（新图片 / 图片标注 / 下载 三种模式一致）
    const blob: Blob = await engine.exportRegionToBlob(bbox, 2);

    // 下载模式：直接触发浏览器下载，不上传、不插入编辑器
    if (downloadMode.value) {
      triggerDownload(blob, `edited_${Date.now()}.png`);
      notice.bySuccess('图片已开始下载');
      isOpen.value = false;
      return;
    }

    const file = new File([blob], `image_edited_${Date.now()}.png`, { type: 'image/png' });

    // 尝试上传到服务器
    let imgSrc: string | null = null;
    try {
      const uploadingRef = ref(false);
      const response: DataResponse = await Farm2Request.uploadFile('api/files/upload', uploadingRef, file);
      if (response.code === 1) {
        const img = response.data as { id: string; filename: string; title: string };
        imgSrc = Farm2Request.getFullPath('api/files/download/' + img.id);
      }
    } catch (err) {
      console.warn('上传失败，使用 base64', err);
    }

    // 上传失败则回退到 base64（blob 已经按内容边界导出，直接转 dataURL 即可）
    if (!imgSrc) {
      imgSrc = await blobToDataURL(blob);
      notice.byInfo('图片以内嵌方式插入（未上传服务器）');
    }

    // 图片标注模式：替换原图 src；否则插入新图
    if (annotatingImage.value) {
      const oldAttrs = annotatingImage.value;
      // 修改后图片尺寸可能变化（标注超出原图会扩展边界、裁剪会缩小），
      // 必须用修改后内容的实际边界 bbox 尺寸回填，而不是沿用原图的旧 width。
      // bbox 为 CSS 像素；导出 PNG 因 outputScale=2 而 naturalWidth 翻倍，
      // 但这里 width/height 强制按 CSS 像素显示，与"新增图片"分支保持一致。
      const w = Math.round(bbox.width);
      const h = Math.round(bbox.height);
      props.editor?.chain().focus().updateAttributes('image', {
        src: imgSrc,
        title: oldAttrs.title || '编辑图片',
        alt: oldAttrs.title || '编辑图片',
        width: w,
        height: h,
      }).run();
      notice.bySuccess('已更新图片标注');
    } else {
      // 用 bbox 尺寸（CSS 像素）作为图片在富文本中的显示尺寸 —— 保证和绘图编辑器里看到的大小一致。
      //   - 即使 PNG naturalWidth 因 exportRegionToBlob 的 2 倍 outputScale 而翻倍，width/height 属性会强制按 CSS 像素显示
      //   - style 配合 max-width:100% + height:auto，小容器里等比缩放不失真
      //   - TipTap CustomImage 扩展（extension-img.ts）已支持 width/height 属性，会被解析为节点属性
      const w = Math.round(bbox.width);
      const h = Math.round(bbox.height);
      const imgHtml = `<img src="${imgSrc}" width="${w}" height="${h}" alt="图片编辑" title="图片编辑" style="max-width:100%; height:auto;" />`;
      props.editor?.chain().focus().insertContent(imgHtml).run();
      notice.bySuccess('图片已插入到编辑器');
    }

    isOpen.value = false;
  } catch (err) {
    console.error(err);
    const msg = err instanceof Error ? err.message : String(err);
    if (msg.toLowerCase().includes('taint') || msg.includes('secur')) {
      notice.byError('图片跨域限制，无法编辑。请重新上传该图片后再试。');
    } else {
      notice.byError('保存失败：' + msg);
    }
  } finally {
    saving.value = false;
  }
};

/** 触发浏览器下载：给一个 Blob 生成临时 URL，用 <a download> 点击 */
const triggerDownload = (blob: Blob, filename: string) => {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  // 稍后释放，避免 IE / Firefox 某些情况下点击尚未生效就撤销
  setTimeout(() => URL.revokeObjectURL(url), 1500);
};

/** 等待图片加载完成 */
const waitImageLoad = (src: string): Promise<void> => {
  return new Promise((resolve) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => resolve();
    img.onerror = () => resolve();
    img.src = src;
    // 保底 3s 超时
    setTimeout(() => resolve(), 3000);
  });
};

/** Blob 转 base64 */
const blobToDataURL = (blob: Blob): Promise<string> => {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result as string);
    reader.onerror = reject;
    reader.readAsDataURL(blob);
  });
};

// ============================================================
// 生命周期
// ============================================================
onBeforeUnmount(() => {
  window.removeEventListener('keyup', handleKeyup);
  handleDialogClosed();
});

defineExpose({ openImageEditor, openImageEditorWithImage, openImageEditorForEdit, chooseHandle, getImageAnnotateMenu });
</script>

<style scoped>
/* 样式可以根据需要添加 */
.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
}
/* 让顶层触发按钮与工具栏其他按钮视觉一致（不显示边框） */
.editor-button-bar {
  border-color: #f4f4f5 !important;
  background-color: transparent !important;
}

.editor-button-bar:hover,
.editor-button-bar:focus {
  border-color: #dcdfe6 !important;
  background-color: #ecf5ff !important;
}

.doodle-dialog :deep(.el-dialog) {
  border-radius: 12px;
  overflow: hidden;
  box-shadow: 0 24px 80px rgba(0, 0, 0, 0.18);
}

/* 隐藏 header 占位，进一步扩大画布区域
   （注：scoped 样式对 teleport 到 body 的 dialog 有时失效，
   下方额外用非 scoped 的 style 块兜底） */
.doodle-dialog :deep(.el-dialog__header) {
  display: none !important;
  padding: 0 !important;
  margin: 0 !important;
  height: 0 !important;
}

.doodle-dialog :deep(.el-dialog__body) {
  padding: 0;
  background: #f7f8fb;
  overflow: hidden;
}

.doodle-dialog :deep(.el-dialog__footer) {
  padding: 12px 20px;
  border-top: 1px solid #ebedf2;
  background: #fff;
}

/* 布局：画布铺满，其他组件绝对定位悬浮
   高度 = 视口 - 顶部 top:3vh - 底部余量 3vh - footer 高度(约 60px) */
.doodle-layout {
  position: relative;
  height: calc(94vh - 100px);
  background: #f7f8fb;
  overflow: hidden;
  border-radius: 12px 12px 0 0;
}

/* ============ 顶部工具栏（贴顶，非悬浮） ============ */
.doodle-toolbar {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  z-index: 20;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 8px 12px;
  background: #ffffff;
  border-bottom: 1px solid #ebedf2;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

.tool-group {
  display: flex;
  align-items: center;
  gap: 3px;
  padding: 3px;
  background: #f5f6fa;
  border-radius: 8px;
}

.tool-divider {
  width: 1px;
  height: 22px;
  background: #dfe1e8;
  margin: 0 4px;
}

.tool-btn {
  width: 32px !important;
  height: 32px !important;
  padding: 0 !important;
  margin: 0 !important;
  border: none !important;
  background: transparent !important;
  color: #4a5060 !important;
  border-radius: 6px !important;
  transition: all 0.15s ease !important;
  position: relative;
}

.tool-btn:hover {
  background: #ffffff !important;
  color: #6d5df4 !important;
  box-shadow: 0 2px 6px rgba(109, 93, 244, 0.15) !important;
}

.tool-btn:disabled {
  color: #c0c4cf !important;
  cursor: not-allowed !important;
  background: transparent !important;
  box-shadow: none !important;
}

.tool-btn.el-button--primary {
  background: linear-gradient(135deg, #6d5df4 0%, #8f7af8 100%) !important;
  color: #fff !important;
  box-shadow: 0 3px 8px rgba(109, 93, 244, 0.35) !important;
}

.tool-btn.el-button--primary:hover {
  color: #fff !important;
  filter: brightness(1.05);
}

.tool-btn.el-button--danger {
  color: #f56c6c !important;
}
.tool-btn.el-button--danger:hover {
  background: #fff1f0 !important;
  color: #f5222d !important;
}

.tool-btn.el-button--warning {
  color: #e6a23c !important;
}
.tool-btn.el-button--warning:hover {
  background: #fff7e6 !important;
  color: #d48806 !important;
}

/* 宽版按钮：图标 + 文字 */
.tool-btn.tool-btn-wide {
  width: auto !important;
  min-width: 32px;
  padding: 0 10px !important;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.tool-btn-label {
  font-size: 12px;
  line-height: 1;
  white-space: nowrap;
  font-weight: 500;
}

.label-text {
  font-size: 12px;
  color: #6c7080;
  font-weight: 500;
  padding-left: 6px;
}

.value-text {
  font-size: 12px;
  color: #4a5060;
  min-width: 22px;
  text-align: center;
  font-weight: 600;
  font-family: 'SF Mono', Consolas, monospace;
  padding-right: 6px;
}

.zoom-value {
  font-size: 12px;
  color: #4a5060;
  font-weight: 600;
  min-width: 46px;
  text-align: center;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 6px;
  transition: background 0.15s;
  font-family: 'SF Mono', Consolas, monospace;
}

.zoom-value:hover {
  background: #ffffff;
  color: #6d5df4;
}

/* “清除填充”按钮的斜杠图标 */
.clear-fill-icon {
  display: inline-block;
  width: 16px;
  height: 16px;
  border-radius: 3px;
  border: 1px solid #d0d3db;
  background:
    linear-gradient(to top right,
      transparent 0%,
      transparent 45%,
      #ff4d4f 46%,
      #ff4d4f 54%,
      transparent 55%,
      transparent 100%);
}

.dash-preview {
  display: inline-block;
  width: 20px;
  height: 6px;
  border-bottom-width: 2px;
  border-bottom-style: solid;
  border-color: #4a5060;
}

/* 翻转按钮的双向箭头图标：⇋ 天然是水平的；垂直翻转旋转 90° 复用同一符号 */
.img-op-icon {
  display: inline-block;
  font-size: 18px;
  line-height: 1;
  font-weight: 700;
  color: inherit;
}
.img-op-flip-y {
  transform: rotate(90deg);
}

/* 马赛克按钮图标：3×3 的灰白格子，形象表达"像素化" */
.mosaic-icon {
  display: inline-block;
  width: 16px;
  height: 16px;
  background:
    linear-gradient(#8a8f9f 33.33%, transparent 33.33% 66.66%, #8a8f9f 66.66%),
    linear-gradient(90deg, #ffffff 33.33%, #d0d3db 33.33% 66.66%, #ffffff 66.66%);
  background-blend-mode: multiply;
  border-radius: 2px;
  border: 1px solid #b8bcc8;
}
.tool-btn.el-button--primary .mosaic-icon {
  border-color: rgba(255, 255, 255, 0.6);
  filter: brightness(1.1);
}

/* tooltip 触发元素必须是"元素节点"，用 span 包一层给 el-color-picker 兜底 */
.picker-wrap {
  display: inline-flex;
  align-items: center;
}

/* Color picker 内嵌样式 */
:deep(.el-color-picker__trigger) {
  border-radius: 6px !important;
  border: 1px solid #dfe1e8 !important;
  padding: 2px !important;
  height: 32px !important;
  width: 32px !important;
}

/* Slider 样式 */
:deep(.el-slider) {
  padding: 0 4px;
}
:deep(.el-slider__runway) {
  height: 4px;
}
:deep(.el-slider__bar) {
  background: linear-gradient(90deg, #6d5df4, #8f7af8);
  height: 4px;
}
:deep(.el-slider__button) {
  border-color: #6d5df4;
  width: 14px;
  height: 14px;
}

/* ============ 侧边栏（悬浮） ============ */
.doodle-sidebar-left,
.doodle-sidebar-right {
  position: absolute;
  top: calc(var(--toolbar-h, 56px) + 12px);
  bottom: 44px;
  width: 220px;
  z-index: 15;
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
  display: flex;
  flex-direction: column;
  font-size: 12px;
  transition: transform 0.25s cubic-bezier(0.4, 0, 0.2, 1),
              opacity 0.2s;
  box-shadow: 0 6px 24px rgba(0, 0, 0, 0.08);
  border: 1px solid rgba(235, 237, 242, 0.9);
  border-radius: 12px;
  overflow: hidden;
}

.doodle-sidebar-left {
  left: 12px;
}
.doodle-sidebar-right {
  right: 12px;
}

.sidebar-collapsed {
  opacity: 0;
  pointer-events: none;
}
.doodle-sidebar-left.sidebar-collapsed {
  transform: translateX(-110%);
}
.doodle-sidebar-right.sidebar-collapsed {
  transform: translateX(110%);
}

.sidebar-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 14px;
  border-bottom: 1px solid #f0f2f6;
  background: linear-gradient(180deg, #fafbff 0%, #ffffff 100%);
}

.sidebar-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  color: #2c3040;
}

.sidebar-title .el-icon {
  color: #6d5df4;
}

.sidebar-fold-btn {
  cursor: pointer;
  color: #9ca0af;
  padding: 4px;
  border-radius: 4px;
  transition: all 0.15s;
}
.sidebar-fold-btn:hover {
  background: #f0f2f6;
  color: #6d5df4;
}

.sidebar-body {
  flex: 1;
  overflow-y: auto;
  padding: 14px;
}

/* 侧边栏折叠时的展开按钮（悬浮） */
.sidebar-toggle {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  width: 24px;
  height: 60px;
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(6px);
  border: 1px solid #ebedf2;
  color: #6d5df4;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 12;
  transition: all 0.15s;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
}

.sidebar-toggle:hover {
  background: linear-gradient(135deg, #6d5df4 0%, #8f7af8 100%);
  color: #ffffff;
  box-shadow: 0 4px 12px rgba(109, 93, 244, 0.25);
  width: 26px;
}

.sidebar-toggle-left {
  left: 0;
  border-left: none;
  border-radius: 0 8px 8px 0;
}

.sidebar-toggle-right {
  right: 0;
  border-right: none;
  border-radius: 8px 0 0 8px;
}

.palette-title {
  font-size: 11px;
  color: #8a8f9f;
  margin: 14px 0 8px 0;
  font-weight: 600;
  letter-spacing: 0.6px;
  text-transform: uppercase;
}
.palette-title:first-child { margin-top: 0; }

.palette-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 6px;
}

.palette-color {
  width: 100%;
  aspect-ratio: 1;
  border: 2px solid #ffffff;
  cursor: pointer;
  border-radius: 8px;
  transition: all 0.2s cubic-bezier(0.4, 0, 0.2, 1);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.08);
  position: relative;
}

.palette-color:hover {
  transform: scale(1.15) translateY(-2px);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.15);
}

.palette-color.active {
  border-color: #6d5df4;
  box-shadow: 0 0 0 2px rgba(109, 93, 244, 0.25), 0 3px 8px rgba(0, 0, 0, 0.1);
  transform: scale(1.08);
}

.brush-preset-list {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.brush-preset {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.15s;
  color: #4a5060;
}

.brush-preset:hover {
  background: #f5f6fa;
}

.brush-preset.active {
  background: linear-gradient(135deg, rgba(109, 93, 244, 0.08) 0%, rgba(143, 122, 248, 0.08) 100%);
  color: #6d5df4;
  font-weight: 500;
}

.brush-dot {
  display: inline-block;
  border-radius: 50%;
  min-width: 4px;
  min-height: 4px;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.15);
  transition: all 0.15s;
}

.brush-label {
  font-size: 12px;
  color: inherit;
  font-family: 'SF Mono', Consolas, monospace;
  font-weight: 500;
}

/* ============ 画布（底层，撑满整个 dialog） ============ */
.doodle-canvas-wrap {
  position: absolute;
  top: var(--toolbar-h, 56px);
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 1;
  background:
    linear-gradient(45deg, #e8eaf0 25%, transparent 25%),
    linear-gradient(-45deg, #e8eaf0 25%, transparent 25%),
    linear-gradient(45deg, transparent 75%, #e8eaf0 75%),
    linear-gradient(-45deg, transparent 75%, #e8eaf0 75%);
  background-size: 20px 20px;
  background-position: 0 0, 0 10px, 10px -10px, -10px 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
}

/* canvas 显示区域：占据父容器除状态栏外的所有剩余空间 */
.doodle-canvas-inner {
  flex: 1;
  min-height: 0;
  padding: 0;
  display: flex;
}

.doodle-canvas {
  display: block;
  width: 100%;
  height: 100%;
  background: #ffffff;
  touch-action: none;
  cursor: crosshair;
}

.canvas-status {
  position: absolute;
  left: 12px;
  bottom: 12px;
  z-index: 10;
  height: 30px;
  padding: 4px 14px;
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(6px);
  border: 1px solid rgba(235, 237, 242, 0.9);
  border-radius: 999px;
  font-size: 12px;
  color: #6c7080;
  display: flex;
  gap: 14px;
  align-items: center;
  font-family: 'SF Mono', Consolas, monospace;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.06);
}

.status-item {
  display: flex;
  align-items: center;
  gap: 4px;
}

.status-item .el-icon {
  color: #6d5df4;
}

.status-item-active {
  color: #6d5df4;
  font-weight: 600;
}

/* ============ 图层面板 ============ */
.layer-list {
  overflow-y: auto;
  margin-bottom: 4px;
}

.layer-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  font-size: 12px;
  color: #4a5060;
  transition: all 0.15s;
  margin-bottom: 3px;
}

.layer-item:hover {
  background: #f5f6fa;
}

.layer-item.active {
  background: linear-gradient(135deg, rgba(109, 93, 244, 0.1) 0%, rgba(143, 122, 248, 0.1) 100%);
  color: #6d5df4;
  font-weight: 500;
}

.layer-type-icon {
  color: #8a8f9f;
  flex-shrink: 0;
}

.layer-item.active .layer-type-icon {
  color: #6d5df4;
}

.layer-name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
}

.layer-action {
  color: #9ca0af;
  cursor: pointer;
  padding: 2px;
  border-radius: 4px;
  transition: all 0.15s;
  flex-shrink: 0;
}

.layer-action:hover {
  background: rgba(109, 93, 244, 0.1);
  color: #6d5df4;
}

/* 首/末项的上/下移按钮禁用：置灰 + 阻断点击 + 无 hover 反馈 */
.layer-action.layer-action-disabled {
  color: #d0d3db;
  cursor: not-allowed;
  pointer-events: none;
}

.layer-delete:hover {
  background: #fff1f0 !important;
  color: #f56c6c !important;
}

.layer-empty {
  color: #b8bcc8;
  font-size: 12px;
  text-align: center;
  padding: 32px 0 16px;
  line-height: 1.8;
}

.layer-empty .el-icon {
  margin-bottom: 8px;
  color: #d0d3db;
}

.layer-empty-hint {
  font-size: 11px;
  color: #c8ccd6;
  margin-top: 6px;
  line-height: 1.6;
}

/* ============ 快捷键 ============ */
.shortcut-list {
  font-size: 11px;
  color: #6c7080;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 3px 8px;
}

.shortcut-row {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 3px 0;
}

.shortcut-list kbd {
  background: linear-gradient(180deg, #ffffff 0%, #f5f6fa 100%);
  border: 1px solid #dfe1e8;
  border-radius: 4px;
  padding: 2px 6px;
  font-family: 'SF Mono', Consolas, monospace;
  font-size: 10px;
  color: #4a5060;
  min-width: 24px;
  display: inline-block;
  text-align: center;
  box-shadow: 0 1px 0 rgba(0, 0, 0, 0.05);
  font-weight: 600;
  line-height: 1.4;
}

.shortcut-row span {
  color: #6c7080;
}

/* ============ 底部按钮 ============ */
.dialog-footer {
  text-align: right;
}

.dialog-footer :deep(.el-button--success) {
  background: linear-gradient(135deg, #6d5df4 0%, #8f7af8 100%);
  border: none;
  color: #fff;
  padding: 10px 22px;
  font-weight: 500;
  box-shadow: 0 3px 8px rgba(109, 93, 244, 0.25);
  transition: all 0.15s;
}
.dialog-footer :deep(.el-button--success:hover) {
  filter: brightness(1.05);
  box-shadow: 0 4px 12px rgba(109, 93, 244, 0.35);
  transform: translateY(-1px);
}

/* 滚动条美化 */
.sidebar-body::-webkit-scrollbar,
.layer-list::-webkit-scrollbar {
  width: 6px;
  height: 6px;
}
.sidebar-body::-webkit-scrollbar-thumb,
.layer-list::-webkit-scrollbar-thumb {
  background: #dfe1e8;
  border-radius: 3px;
}
.sidebar-body::-webkit-scrollbar-thumb:hover,
.layer-list::-webkit-scrollbar-thumb:hover {
  background: #b8bcc8;
}
.sidebar-body::-webkit-scrollbar-track,
.layer-list::-webkit-scrollbar-track {
  background: transparent;
}
</style>

<!-- 非 scoped 样式：dialog 使用 append-to-body 时，scoped 的 data-v-xxx
     无法穿到被 teleport 到 body 的 dialog 元素上，导致 :deep(...) 失效。
     header 元素虽然内容为空，仍会占据一段高度。这里用全局选择器兜底隐藏。 -->
<style>
.doodle-dialog .el-dialog__header {
  display: none !important;
  padding: 0 !important;
  margin: 0 !important;
  height: 0 !important;
  border: 0 !important;
}
</style>
