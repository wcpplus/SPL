<template>
  <div v-if="able" class="ai-fab" title="HR 智能助手" @click="onClick">
    <span class="ai-orb"><el-icon class="hi"><MagicStick /></el-icon></span>
    <span class="fab-label">HR 智能助手</span>
  </div>
</template>
<script setup lang="ts">
/**
 * 门户 AI 悬浮入口（PC 胶囊）。受 aiAppState + AI 总开关两级门控。
 * 唤起专用 HR 助手应用（appKey 后台配置，不做种子）。
 */
import { computed, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import { useAiDrawerStore } from '@/store/useAiDrawerStore';

const props = withDefaults(defineProps<{
  appKey?: string;
  /** 移动端模式：点击跳 /aimin 全页助手（AI 抽屉是 PC 定宽，移动不走抽屉） */
  toPage?: boolean;
}>(), {
  appKey: 'APP_QA_HR',
  toPage: false,
});
const router = useRouter();
const aiStore = useAiDrawerStore();
const activeKey = props.appKey;
// loadAppKeyAble 为 fire-and-forget，结果写入 appKeyState，这里响应式读取
const able = computed(() => aiStore.appKeyState[activeKey]?.able === true);

onMounted(() => {
  aiStore.loadAppKeyAble(activeKey);
});

const onClick = () => {
  if (props.toPage) {
    router.push({ path: '/aimin', query: { appkey: activeKey } });
    return;
  }
  aiStore.open({ msg: '', command: activeKey });
};
</script>
