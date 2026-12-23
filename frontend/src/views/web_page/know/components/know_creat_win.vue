<template>
  <!--文档知识创建弹窗：el-dialog 内嵌 know_creat 编辑器（窗口模式）。
      窗口形式与"附件知识/批量上传"一致（el-dialog + 固定宽 + max-width 95% + 禁遮罩关闭），
      尺寸加大到 1400px；弹窗体固定高 + overflow hidden，弹窗级不出现滚动条-->
  <!--append-to-body：弹窗传送到 body，避免嵌套在知识抽屉标题栏（.know-drawer-header 设了 font-weight:700）
      内部时，字重沿 DOM 继承导致编辑器正文默认粗体；同时规避抽屉层叠上下文对弹窗的影响-->
  <el-dialog v-model="winOpenIsRef" :close-on-click-modal="false" :close-on-press-escape="false"
    :destroy-on-close="true" append-to-body width="1400px" top="4vh" class="know-creat-win"
    :title="knowidRef ? '编辑知识' : '创建知识'"
    style="max-width: 95%;background-color: var(--el-farms-win-bg-color);">
    <know_creat v-if="winOpenIsRef" :win-model="true" :close-handle="closeWin" :knowid="knowidRef || undefined"
      :versionid="versionidRef || undefined" :submit-handle="props.submitHandle"></know_creat>
  </el-dialog>
</template>
<script setup lang="ts">
import { ref } from 'vue';
import know_creat from '../know_creat.vue';
const props = defineProps({
  submitHandle: {//提交成功回调（透传给 know_creat；用户取消关窗不触发）
    type: Function,
    required: false
  }
});
const winOpenIsRef = ref(false);
const knowidRef = ref('');//编辑模式的知识id（空为创建模式）
const versionidRef = ref('');//编辑模式的历史版本id（"更新到版本"场景）
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 打开创建/编辑弹窗
 * @param isOpen 是否打开
 * @param knowid 可选，传入则为编辑模式
 * @param versionid 可选，编辑指定历史版本的内容
 */
const openWin = (isOpen: boolean, knowid?: string, versionid?: string) => {
  knowidRef.value = knowid || '';
  versionidRef.value = versionid || '';
  winOpenIsRef.value = isOpen;
}
const closeWin = () => {
  winOpenIsRef.value = false;
}
// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style>
/* 非 scoped：消掉 el-dialog 体部 padding，编辑器铺满窗口且弹窗级无滚动条 */
.know-creat-win .el-dialog__body {
  padding: 0px;
  height: 86vh;
  overflow: hidden;
}

.know-creat-win .el-dialog__header {
  padding: 12px 16px;
  margin-right: 0px;
  border-bottom: 1px solid #f0f0f0;
}

/* 目录区原为 100vh 硬编码（按整页设计），窗口内按 86vh 体高适配，溢出只在区域内滚动 */
.know-creat-win .farm-know-title-box {
  max-height: calc(86vh - 190px) !important;
}

/* 右侧 AI/检索侧栏同为 100vh 系硬编码，窗口内封顶，防止顶出弹窗 */
.know-creat-win .el-aside {
  max-height: 86vh;
}

/* 检索侧栏 search_min_box 的内容区仍是 100vh 系内联高度（其 height prop 仅支持 px），
   窗口内按 86vh 体高重算：消息区内部滚动保留，侧栏容器不再出现垂直滚动条。
   （ai_view 已改为经 win-height prop 适配，见 know_creat.vue，不走此覆盖） */
.know-creat-win .el-aside>.content {
  height: calc(86vh - 210px) !important;
}
</style>
