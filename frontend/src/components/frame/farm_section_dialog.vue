<template>
  <!--大弹窗外壳：灰画布（与方案设计器同色 #f4f6f9）+白色分区卡（配 farm_dialog_section）。
      用于宽≥720/多逻辑分区的大维护窗；单表单小窗仍用默认白底 el-dialog。-->
  <el-dialog :model-value="modelValue" :title="title" :width="width" append-to-body
    :close-on-click-modal="closeOnClickModal" :before-close="handleBeforeClose"
    class="farm-section-dialog" :class="{ 'fsd-cap-dialog': !!dialogMaxHeight }"
    :style="dialogMaxHeight ? { '--fsd-dialog-max-height': dialogMaxHeight } : undefined"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)">
    <!--可选头部插槽：需要在标题旁放标签/按钮时使用；不传则与原行为一致，只渲染 title。-->
    <template #header="headerProps">
      <slot name="header" v-bind="headerProps">
        <span :id="headerProps.titleId" :class="headerProps.titleClass" role="heading" aria-level="2">{{ title }}</span>
      </slot>
    </template>
    <div class="fsd-body" :style="{ maxHeight: bodyMaxHeight }">
      <slot></slot>
    </div>
    <template #footer>
      <slot name="footer">
        <el-button @click="handleBeforeClose(closeViaVmodel)">取消</el-button>
        <el-button v-if="showSave" type="primary" :loading="saving" @click="emit('save')">
          {{ saveText }}
        </el-button>
      </slot>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//SPL 大弹窗规范件（2026-10-26 立规）：灰底白卡，见 docs/2-开发指南/组件文档/frontend/farm_section_dialog.md
//脏检查：透传 beforeClose（X/ESC/遮罩/取消同一路径），父组件给函数弹确认后调 done()
const props = withDefaults(defineProps<{
  modelValue: boolean;
  title: string;
  width?: string | number;
  /**保存按钮 loading*/
  saving?: boolean;
  saveText?: string;
  /**是否显示默认保存按钮（纯展示窗可关）*/
  showSave?: boolean;
  closeOnClickModal?: boolean;
  /**body 区最大高（超出内滚）*/
  bodyMaxHeight?: string;
  /**
   * 整个弹窗（标题栏+body+底部按钮栏合计）最大高，如 calc(100vh - 200px)。
   * 传入后弹窗改弹性布局：头/脚自然高，body 吃剩余空间且滚动收口在 fsd-body，
   * 严格保证整窗不超高；不传则维持 bodyMaxHeight 旧行为。
   * ≤639px 移动端自动解除（回归遮罩层整体滚动，与既有手机体验一致）。
   */
  dialogMaxHeight?: string;
  /**关闭前钩子（X/ESC/遮罩/取消统一走它；有未保存修改时父组件弹确认，done 才真关）*/
  beforeClose?: (done: () => void) => void;
}>(), {
  width: '760px',
  saving: false,
  saveText: '保存',
  showSave: true,
  closeOnClickModal: false,
  bodyMaxHeight: '66vh',
  beforeClose: undefined,
});

const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'save'): void;
}>();

const closeViaVmodel = () => emit('update:modelValue', false);
const handleBeforeClose = (done: () => void) => {
  //无钩子=直接关；有钩子（通常脏检查确认）由父组件决定何时调 done
  if (props.beforeClose) {
    props.beforeClose(done);
  } else {
    done();
  }
};
</script>
<!--外壳样式必须非 scoped：el-dialog teleport 到 body，scoped data-v 不随外壳（EP 弹窗坑）-->
<style>
.farm-section-dialog.el-dialog {
  background: var(--el-skc-theme-body-back-c, #f4f6f9);
  border-radius: 12px;
  overflow: hidden;
}
.farm-section-dialog .el-dialog__header {
  margin: 0;
  padding: 18px 24px 14px;
  background: transparent;
}
.farm-section-dialog .el-dialog__title {
  font-weight: 600;
}
.farm-section-dialog .el-dialog__body {
  padding: 0 20px;
  background: transparent;
}
.farm-section-dialog .el-dialog__footer {
  padding: 14px 24px 18px;
  background: transparent;
}
.fsd-body {
  overflow-y: auto;
}
/* 整体限高模式（dialogMaxHeight 传入时挂 fsd-cap-dialog）：
   弹窗盒 max-height=宿主给定 CSS 变量，头/脚自然高不被压缩，
   body 吃掉剩余空间，滚动仍收口在 fsd-body（外层不出现第二条滚动条）。*/
.farm-section-dialog.fsd-cap-dialog.el-dialog {
  max-height: var(--fsd-dialog-max-height);
  display: flex;
  flex-direction: column;
}
.farm-section-dialog.fsd-cap-dialog .el-dialog__header,
.farm-section-dialog.fsd-cap-dialog .el-dialog__footer {
  flex: none;
}
.farm-section-dialog.fsd-cap-dialog .el-dialog__body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.farm-section-dialog.fsd-cap-dialog .fsd-body {
  flex: 1 1 auto;
  min-height: 0;
  /*!important 覆盖宿主 body-max-height 内联限高：cap 模式高度由 flex 剩余空间决定*/
  max-height: none !important;
}
/* 窄屏（手机门户）：
   1. 头/体/脚留白收紧；
   2. 去掉 fsd-body 限高与内部滚动——弹窗随内容自然撑开，超高时走 el-overlay 遮罩层整体滚动
      （el-overlay 原生 overflow:auto），不再出现"框里一条滚动条、按钮悬浮不动"的割裂感；
   3. el-descriptions 保持 Element 原生表格布局（天然 100% 宽、单元格内容自动换行），
      不要 display:block 拆表——实测 block 化后 table 宽度坍缩成 fit-content 只剩半幅。
   仅 ≤639px 生效，PC 宽屏表现不变；所有用本规范件的大窗统一受益。 */
@media (max-width: 639px) {
  .farm-section-dialog .el-dialog__header {
    padding: 14px 14px 10px;
  }
  .farm-section-dialog .el-dialog__body {
    padding: 0 12px;
  }
  .farm-section-dialog .el-dialog__footer {
    padding: 10px 12px 14px;
  }
  .farm-section-dialog .fsd-body {
    /*!important 必需：宿主常通过 body-max-height prop 以内联样式给限高，普通媒体查询压不住内联*/
    max-height: none !important;
    overflow: visible !important;
  }
  /* cap 整体限高手机端同步解除：弹窗随内容自然撑开，走 el-overlay 遮罩层整体滚动*/
  .farm-section-dialog.fsd-cap-dialog.el-dialog {
    max-height: none;
    display: block;
  }
  .farm-section-dialog.fsd-cap-dialog .el-dialog__body {
    display: block;
  }
}
</style>
