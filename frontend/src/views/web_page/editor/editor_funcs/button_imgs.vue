<template>
  <el-dropdown v-if="props.exMenu">
    <el-button class="editor-button-bar" title="插入图片" @click="setPublicShortButtons();" type="info" plain
      icon="Picture"></el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item v-for="button, index in buttons" :icon="button.icon" :key="index" @click="() => {
          setPublicShortButtons();
          if (button.func) {
            button.func();
          }
        }">{{
          button.title
        }}</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
  <el-button v-if="!props.exMenu" class="editor-button-bar" @click="() => {
    if (buttons[0].func) {
      buttons[0].func();
    }
  }" title="插入图片" type="info" plain icon="Picture"></el-button>

  <el-dialog v-model="isUploadOpenWin" title="图片上传" width="500" style="max-width: 90%;" :append-to-body="true">
    <file_upload_box :error-handle="imgErrorHandle" :updating-handle="imgUpdatingHandle" :multiple="true"
      :success-handle="imgSuccessHandle" model="IMG">
    </file_upload_box>
  </el-dialog>

  <el-dialog v-model="isImgFormOpenWin" title="图片编辑" width="500" :append-to-body="true">
    <template #footer>
      <el-form label-width="auto" style="max-width: 600px;text-align: left;">
        <el-form-item label="图片宽度">
          <el-input-number :model-value="imgWidth" :min="12" :max="1200" :step="10" clearable placeholder="自动"
            controls-position="right" @update:model-value="handleWidthInput" @change="handleWidthChange" />
          <el-switch v-model="aspectRatio" style="margin-left: 8px;" size="small" active-text="约束比例" />
        </el-form-item>

        <el-form-item label="图片高度">
          <el-input-number :model-value="imgHeight" :min="12" :max="1200" :step="10" clearable placeholder="自动"
            controls-position="right" @update:model-value="handleHeightInput" @change="handleHeightChange" />
        </el-form-item>

        <el-form-item label="图片地址">
          <div style="word-break: break-all; color: #999; font-size: 12px;">{{ imgSrc }}</div>
        </el-form-item>

        <div style="text-align: center;">
          <!--
             关键点：给 img 添加 :key，当宽高变化时强制重绘图片
             或者确保宽高的绑定是响应式的
          -->
          <img :key="renderKey"
            style="max-width: 100%; border: 0px solid #eee;"
            :style="{
              width: previewSize.width === 'auto' ? 'auto' : previewSize.width + 'px',
              height: previewSize.height === 'auto' ? 'auto' : previewSize.height + 'px',
              objectFit: previewSize.bothSet ? 'fill' : 'contain'
            }"
            :src="imgSrc">
        </div>
      </el-form>

      <div class="dialog-footer" style="margin-top: 20px; text-align: right;">
        <el-button type="success" @click="changeImageWidth()">确定</el-button>
        <el-button @click="isImgFormOpenWin = false">取消</el-button>
      </div>
    </template>
  </el-dialog>

  <!--
    图片编辑器（图片下拉的二级菜单 / 右键"编辑图片"）：以 hide-trigger 的形式挂载，
    仅作为编程式对话框容器 —— 由本组件的下拉菜单项 / 右键菜单通过 ref 调用其方法打开。
    无条件挂载：即使 IMG 场景（没有下拉菜单），选中图片后右键仍能进入图片编辑器。
  -->
  <Button_image_editor
    ref="imageEditorRef"
    :editor="props.editor"
    :app-key="props.appKey"
    :app-id="props.appId"
    hide-trigger />
</template>

<script setup lang="ts">
// =============================================================================
// 🖼️ 图片编辑功能说明
// =============================================================================
//
// 本组件提供富文本编辑器中图片的上传、预览、宽高设置及比例约束功能。
// 核心特性：
// 1. 支持上传本地图片并插入编辑器；
// 2. 支持选中已有图片后编辑其宽高；
// 3. 提供“约束比例”开关：开启后自动按原始宽高比联动调整；
// 4. 宽度优先策略：当开启比例约束时，优先以当前宽度为准重算高度；
// 5. 预览图自动缩放至最大 380×380，避免溢出；
// 6. 支持“自动”宽高（即不设置 width/height 属性，由浏览器自适应）。
//
// 数据流：
// - imgSrc / imgTitle：当前选中图片的地址与标题；
// - imgWidth / imgHeight：用户输入的宽高（null 表示“自动”）；
// - ratio：图片原始宽高比（naturalWidth / naturalHeight）；
// - aspectRatio：是否启用比例约束；
// - previewSize：计算后的预览尺寸（受 MAX_PREVIEW 限制）；
//
// 注意事项：
// - 所有输入框使用 @update:model-value 实现实时响应；
// - @change 仅用于确认值（目前等同于赋值，可简化）；
// - 开启“约束比例”时，会立即按宽度优先修正当前尺寸；
// - 关闭“约束比例”后，保留用户手动输入的非比例值；
// =============================================================================
import type { DataResponse } from "@/types/commons/DataResponse";
import file_upload_box from "@/views/system/resourcefile/components/file_upload_box.vue";
import Button_image_editor from "./button_image_editor.vue";
import { Editor } from "@tiptap/vue-3";
import { ref, reactive, nextTick, computed, watch } from "vue";
import notice from '@/components/msg/FarmNotice';
import Farm2Request from "@/service/remoteRequests/Farm2Request";
import type { ShortButton } from "../../know/types/shortButton";

const props = defineProps({
  editor: {
    type: Editor,
    required: true,
  },
  setShortButtons: {
    type: Function,
    required: false
  },
  exMenu: {
    type: Boolean,
    required: true
  },
  appKey: {
    type: String,
    required: false,
  },
  appId: {
    type: String,
    required: false,
  },
});

/** 图片编辑器（仅当 IMGS 高阶菜单启用时挂载）—— 由下拉菜单项通过 ref 打开 */
const imageEditorRef = ref<InstanceType<typeof Button_image_editor>>();

const buttons: Array<ShortButton> = reactive([{
  title: '插入图片',
  func: () => {
    openUploadForm();
  }, icon: 'Plus'
}, {
  title: '图片设置',
  func: () => {
    openImageparasForm();
  }, icon: 'Edit'
}, {
  // 图片编辑器：空白画布 or 图片标注（选中图片时自动切标注模式）
  // 仅当 exMenu(IMGS 高阶菜单) 启用时才有意义 —— 未启用时点击退化为"什么也不做"
  // 文字随选区动态切换：未选中图片→"插入手绘"，选中图片→"编辑图片"（见下方 isImageActive watch）
  title: '插入手绘',
  func: () => {
    openImageEditor();
  },
  icon: 'PictureRounded'
}]);

/** 打开图片编辑器：若当前选中图片则进标注模式；否则空白画板 */
const openImageEditor = () => {
  if (!imageEditorRef.value) return;
  imageEditorRef.value.openImageEditor();
};

/** 当前选区是否落在正文图片上——切换第三项菜单文字（选中图片→编辑图片，未选中→插入手绘） */
const isImageActive = ref(false);
watch(() => props.editor, (editor) => {
  if (!editor) return;
  const update = () => {
    isImageActive.value = editor.isActive('image');
    buttons[2].title = isImageActive.value ? '编辑图片' : '插入手绘';
  };
  editor.on('selectionUpdate', update);
  editor.on('blur', update);
  update();
}, { immediate: true });

const isUploadOpenWin = ref(false);
const isImgFormOpenWin = ref(false);

// --- 核心修改：使用独立的 ref 而不是 reactive 对象，以确保响应式更新 ---
const imgSrc = ref('');
const imgTitle = ref('');
const imgWidth = ref<number | null>(null);
const imgHeight = ref<number | null>(null);
const aspectRatio = ref(true);
const ratio = ref(0);
const renderKey = ref(0); // 用于强制重绘图片

//----控制图片展示
// 最大预览尺寸（基于窗口）
const MAX_PREVIEW_WIDTH = 380;
const MAX_PREVIEW_HEIGHT = 250;
const previewSize = computed(() => {
  let w = imgWidth.value;
  let h = imgHeight.value;

  // 情况1：用户同时设置了宽和高 → 尊重用户输入（可能变形）
  if (w !== null && h !== null && w > 0 && h > 0) {
    // 但要限制在窗口内（等比缩放至不超出）
    const scaleW = MAX_PREVIEW_WIDTH / w;
    const scaleH = MAX_PREVIEW_HEIGHT / h;
    const scale = Math.min(1, scaleW, scaleH); // 如果没超，scale=1

    return {
      width: Math.round(w * scale),
      height: Math.round(h * scale),
      bothSet: true
    };
  }

  // 情况2：只设了宽
  if (w !== null && w > 0) {
    h = Math.round(w / ratio.value);
  }
  // 情况3：只设了高
  else if (h !== null && h > 0) {
    w = Math.round(h * ratio.value);
  }
  // 情况4：都没设 → 用原始尺寸
  else {
    w = Math.round(ratio.value * 100); // 假设高度100，宽度按比例（后续会被 natural 尺寸覆盖）
    h = 100;
    // 实际尺寸由 <img> 加载后获取，但预览先用 ratio 估算
  }

  // 现在 w/h 是"理想尺寸"，需限制在窗口内（保持比例）
  if (w <= 0 || h <= 0) {
    return { width: 'auto' as const, height: 'auto' as const, bothSet: false };
  }

  const scaleW = MAX_PREVIEW_WIDTH / w;
  const scaleH = MAX_PREVIEW_HEIGHT / h;
  const scale = Math.min(1, scaleW, scaleH);

  return {
    width: Math.round(w * scale),
    height: Math.round(h * scale),
    bothSet: false
  };
});

// 当切换“约束比例”开关时，自动按宽度优先修正尺寸
watch(aspectRatio, (newVal) => {
  if (newVal && ratio.value > 0) {
    const w = imgWidth.value;
    const h = imgHeight.value;

    // ✅ 宽度优先策略：
    if (w !== null && w > 0) {
      // 有宽度 → 以宽度为准，重算高度
      imgHeight.value = Math.round(w / ratio.value);
    } else if (h !== null && h > 0) {
      // 没宽度但有高度 → 用高度反推宽度（作为 fallback）
      imgWidth.value = Math.round(h * ratio.value);
    } else {
      // 都没有 → 可选：设为原始尺寸的参考值（如 200px 宽）
      // 或保持 null（用户输入时再计算）
      imgWidth.value = 200;
      imgHeight.value = Math.round(200 / ratio.value);
    }

    triggerRender(); // 强制刷新预览图
  }
  // 如果关闭约束比例，不做任何事，保留当前用户输入的值
});

const setPublicShortButtons = () => {
  if (props.setShortButtons) {
    props.setShortButtons(buttons);
  }
}

/**
 * 处理宽度输入 (实时响应，用于预览)
 */
const handleWidthInput = (val: number | null) => {
  imgWidth.value = val;
  // 如果开启约束，实时计算高度（仅当高度已有值时才联动，避免主动填充空高度）
  if (aspectRatio.value && ratio.value > 0) {
    if (val === null || val === undefined) {
      imgHeight.value = null;
    } else if (imgHeight.value !== null) {
      imgHeight.value = Math.round(val / ratio.value);
    }
    triggerRender();
  }
}

/**
 * 处理宽度变化 (失去焦点或回车时确认)
 */
const handleWidthChange = (val: number | null) => {
  imgWidth.value = val;
}

/**
 * 处理高度输入
 */
const handleHeightInput = (val: number | null) => {
  imgHeight.value = val;
  // 如果开启约束，实时计算宽度（仅当宽度已有值时才联动，避免主动填充空宽度）
  if (aspectRatio.value && ratio.value > 0) {
    if (val === null || val === undefined) {
      imgWidth.value = null;
    } else if (imgWidth.value !== null) {
      imgWidth.value = Math.round(val * ratio.value);
    }
    triggerRender();
  }
}

const handleHeightChange = (val: number | null) => {
  imgHeight.value = val;
}

// 强制触发重新渲染图片
const triggerRender = () => {
  renderKey.value++;
}

const changeImageWidth = () => {
  const img = props.editor.getAttributes('image');
  if (!img.src) {
    notice.byError('请选中图片');
    return;
  }

  // 获取当前输入框的值，如果为空则为 null
  const w = imgWidth.value === null || imgWidth.value === 0 ? null : imgWidth.value;
  const h = imgHeight.value === null || imgHeight.value === 0 ? null : imgHeight.value;

  // 使用 updateAttributes 直接更新已选中图片的宽高属性，避免 insertContent 导致选区丢失或属性丢失
  props.editor.chain().focus().updateAttributes('image', {
    width: w ? String(w) : null,
    height: h ? String(h) : null,
  }).run();

  isImgFormOpenWin.value = false;

  // 只有当设置了具体宽度时，才添加到快捷按钮
  if (w && w > 0) {
    addWidthButton(w);
  }
  // 只有当设置了具体高度时，才添加到快捷按钮
  if (h && h > 0) {
    addHeightButton(h);
  }
}

const openImageparasForm = () => {
  const img = props.editor.getAttributes('image');

  if (!img.src) {
    notice.byError('请选中图片');
    return;
  }

  isImgFormOpenWin.value = true;
  imgSrc.value = img.src;
  imgTitle.value = img.title || '';
  aspectRatio.value = true;
  renderKey.value = 0;

  // 关键点：解析现有宽高
  // 如果编辑器里的图片没有 width 属性，img.width 可能是 undefined 或 空字符串
  let w = img.width ? Number(img.width) : 0;
  let h = img.height ? Number(img.height) : 0;

  const calculateRatioAndSet = (naturalW: number, naturalH: number) => {
    if (naturalW > 0 && naturalH > 0) {
      ratio.value = naturalW / naturalH;
      // 如果原图没设宽高 (w=0)，我们可以选择显示自然宽高供参考，或者保持 null 表示 auto
      // 这里策略：如果原图是 auto (w=0)，我们暂时用自然宽高填充输入框方便用户查看，
      // 但如果用户想改回 auto，他们可以清空输入框。
      // 或者更严格的做法：如果原图没设，就设为 null。

      // 方案 A (推荐): 如果原图没设宽高，输入框显示 null (即显示 placeholder "自动")
      // 这样用户知道当前是自动的。
      if (w === 0) w = naturalW; // 仅用于计算比例，不一定赋给 input
      if (h === 0) h = naturalH;
    } else {
      ratio.value = 1;
    }

    // 如果原图本身就没有宽高属性，我们将 input 设为 null，体现 "auto" 状态
    // 如果原图有属性，则填入具体数值
    imgWidth.value = (img.width && Number(img.width) > 0) ? Number(img.width) : null;
    imgHeight.value = (img.height && Number(img.height) > 0) ? Number(img.height) : null;

    nextTick(() => {
      triggerRender();
    });
  };

  if (w > 0 && h > 0) {
    calculateRatioAndSet(w, h);
  } else {
    const tempImg = new Image();
    tempImg.onload = () => {
      calculateRatioAndSet(tempImg.naturalWidth, tempImg.naturalHeight);
    };
    tempImg.onerror = () => {
      notice.byError('图片加载失败，无法计算比例');
      ratio.value = 1;
      imgWidth.value = null;
      imgHeight.value = null;
      triggerRender();
    };
    tempImg.src = img.src;
  }
}

const imgErrorHandle = (msg: { message: string }) => {
  notice.byError(msg.message);
}

const imgSuccessHandle = (response: DataResponse, remaining: number = 0) => {
  const img = response.data as { id: string, filename: string, title: string };
  insertImg(Farm2Request.getFullPath('api/files/download/' + img.id), img.title);
  if (remaining <= 0) {
    isUploadOpenWin.value = false;
  }
}

const imgUpdatingHandle = () => { }

const openUploadForm = () => {
  isUploadOpenWin.value = true;
}

const insertImg = (src: string, title: string, width?: number | null, height?: number | null) => {
  const imgElement = document.createElement('img');
  imgElement.src = src;
  imgElement.alt = title;
  if (title) imgElement.title = title;
  // 修改点：只有当值是有效的正数时，才设置属性。
  // 如果是 null, undefined, 0 或者 NaN，则不设置属性，浏览器/CSS 会自动处理 (auto)
  if (width && width > 0) {
    imgElement.setAttribute('width', String(width));
  }
  if (height && height > 0) {
    imgElement.setAttribute('height', String(height));
  }
  // 插入到编辑器
  props.editor!.chain().focus().insertContent(imgElement.outerHTML).run();
}

const MAX_SHORTCUT_BUTTONS = 3; // 宽度+高度快捷按钮总数上限

const isShortcutBtn = (btn: ShortButton) => btn.title?.startsWith('宽 ') || btn.title?.startsWith('高 ');

/** 添加快捷按钮，新按钮插入队首，超出上限时从队尾淘汰 */
const addShortcutButton = (newButton: ShortButton) => {
  const fixedButtons = buttons.filter(btn => !isShortcutBtn(btn));
  const shortcutButtons = buttons.filter(btn => isShortcutBtn(btn));

  // 去重：如果已存在相同标题则不重复添加
  if (shortcutButtons.some(btn => btn.title === newButton.title)) {
    return;
  }

  // 新按钮插入队首，超出上限从队尾淘汰
  const updated = [newButton, ...shortcutButtons].slice(0, MAX_SHORTCUT_BUTTONS);

  buttons.splice(0);
  buttons.push(...fixedButtons, ...updated);
};

const addWidthButton = (width: number) => {
  addShortcutButton({
    title: `宽 ${width}px`,
    func: () => {
      const img = props.editor.getAttributes('image');
      if (img.src) {
        insertImg(img.src, img.title || '', width, undefined);
      }
    },
    icon: 'Picture'
  });
};

const addHeightButton = (height: number) => {
  addShortcutButton({
    title: `高 ${height}px`,
    func: () => {
      const img = props.editor.getAttributes('image');
      if (img.src) {
        insertImg(img.src, img.title || '', undefined, height);
      }
    },
    icon: 'Picture'
  });
};

const chooseHandle = () => {
  setPublicShortButtons();
};

defineExpose({
  chooseHandle, openUploadForm,
});
</script>

<style scoped>
.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
}

.editor-button-bar .el-dropdown {
  border: 0px solid #f4f4f5;
}
</style>
