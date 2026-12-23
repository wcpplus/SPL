<template>
  <el-dialog
    :model-value="modelValue"
    :title="''"
    :width="width"
    top="7vh"
    class="spl-portal-dialog"
    append-to-body
    @update:model-value="(v: boolean) => $emit('update:modelValue', v)"
  >
    <div class="pdl-head">
      <span v-if="icon" class="pdl-ico"><el-icon class="hi"><component :is="icon" /></el-icon></span>
      <div class="pdl-titles">
        <div class="pdl-title">{{ title }}</div>
        <div v-if="subtitle" class="pdl-sub">{{ subtitle }}</div>
      </div>
      <div class="pdl-filters"><slot name="filters" /></div>
    </div>

    <div v-loading="loading" class="pdl-body">
      <slot />
    </div>

    <div class="pdl-foot">
      <el-pagination
        v-if="totalSize > 0"
        class="pdl-pager"
        background
        size="small"
        layout="total, prev, pager, next"
        :total="totalSize"
        :page-size="pageSize"
        :current-page="page"
        @current-change="(p: number) => $emit('page-change', p)"
      />
      <span v-else></span>
      <div class="pdl-foot-right">
        <el-button @click="$emit('update:modelValue', false)">关闭</el-button>
        <el-button v-if="consoleUrl" type="primary" class="pdl-console-btn" @click="$emit('console')">
          {{ consoleText }}<el-icon class="el-icon--right"><ArrowRight /></el-icon>
        </el-button>
      </div>
    </div>
  </el-dialog>
</template>
<script setup lang="ts">
defineOptions({ name: 'PortalListDialog' });
withDefaults(defineProps<{
  modelValue: boolean;
  title: string;
  subtitle?: string;
  icon?: string;
  width?: string;
  loading?: boolean;
  totalSize?: number;
  page?: number;
  pageSize?: number;
  /** 传入后台对应完整功能页地址时，底部显示“进入…”按钮 */
  consoleUrl?: string;
  /** “进入…”按钮文案（默认员工管理；合同等其它列表各自传） */
  consoleText?: string;
}>(), {
  consoleText: '进入员工管理',
  // 自适应宽度：宽屏 1080px，窄屏（手机/平板竖屏/桌面拖窄）自动收缩留边 24px（移动专项走查拍板）
  width: 'min(1080px, calc(100vw - 24px))',
  loading: false,
  totalSize: 0,
  page: 1,
  pageSize: 10,
});
defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'page-change', page: number): void;
  (e: 'console'): void;
}>();
</script>
<style src="./portal_dialog.css"></style>
