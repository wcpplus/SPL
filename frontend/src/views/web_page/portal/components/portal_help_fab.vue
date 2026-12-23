<template>
  <el-tooltip v-if="helpUrl" content="帮助" placement="left" :show-after="200">
    <button type="button" class="help-fab" aria-label="帮助" @click="onClick">
      <el-icon class="hi"><QuestionFilled /></el-icon>
    </button>
  </el-tooltip>
</template>
<script setup lang="ts">
/**
 * 门户帮助悬浮入口（右下角 FAB 组的一员，位于 HR 智能助手胶囊上方）。
 * 读取系统参数 farm2.config.sys.help.url，新标签页打开管理员配置的帮助页；
 * 未配置（空 / NONE / NO_VALUE）时整个按钮不渲染。
 * 与 AI 是否可用无关：AI 总开关关闭时本按钮仍独立显示在右下角。
 */
import { onMounted, ref } from 'vue';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import farmRoutUtils from '@/hook/farmRoutUtils';

const HELP_URL_KEY = 'farm2.config.sys.help.url';
const sysConfig = useSystemConfigStore();
const helpUrl = ref('');

const onClick = () => {
  if (helpUrl.value) {
    farmRoutUtils.gotoPage(helpUrl.value, true);
  }
};

onMounted(() => {
  sysConfig.getParameter(HELP_URL_KEY, (v) => {
    const url = (v ?? '') as string;
    helpUrl.value = url && url !== 'NONE' && url !== 'NO_VALUE' ? url : '';
  });
});
</script>
