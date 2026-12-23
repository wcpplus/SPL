<template>
  <div class="refresh-group">
    <el-tooltip :content="tipText" placement="bottom">
      <button class="rf-btn" @click="doRefresh">
        <el-icon class="hi" :class="{ spinning: loading }"><Refresh /></el-icon>
      </button>
    </el-tooltip>
    <el-dropdown trigger="click" @command="onInterval">
      <button class="rf-caret">
        <span class="rf-label">{{ currentLabel }}</span>
        <el-icon class="hi"><ArrowDownBold /></el-icon>
      </button>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item v-for="opt in OPTIONS" :key="opt.sec" :command="opt.sec">
            <el-icon v-if="intervalSec === opt.sec" class="rf-check"><Check /></el-icon>{{ opt.label }}
          </el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>
  </div>
</template>
<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';

defineOptions({ name: 'PortalRefreshButton' });
const props = defineProps<{
  /** 外部加载中状态：控制刷新图标旋转 */
  loading?: boolean;
  /** 返回 true 时跳过本轮自动刷新（如有弹窗/办理窗打开），10 秒后重试 */
  busy?: () => boolean;
}>();
const emit = defineEmits<{ (e: 'refresh'): void }>();

/** 自动刷新间隔（秒），0=关闭；选择持久化，门户各视图共用同一偏好 */
const LS_KEY = 'spl.portal.refreshIntervalSec';
const OPTIONS = [
  { sec: 0, label: '关闭自动刷新', short: '手动' },
  { sec: 60, label: '每 1 分钟自动刷新', short: '1分钟' },
  { sec: 300, label: '每 5 分钟自动刷新', short: '5分钟' },
] as const;

const intervalSec = ref(Number(localStorage.getItem(LS_KEY)) || 300);
const remaining = ref(intervalSec.value);
let lastFireAt = Date.now();
let timer: ReturnType<typeof setInterval> | null = null;

/** 按钮上常驻显示的当前刷新类型 */
const currentLabel = computed(() => OPTIONS.find((o) => o.sec === intervalSec.value)?.short ?? '手动');
const fmtCountdown = (s: number) => `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
const tipText = computed(() => {
  if (!intervalSec.value) return '手动刷新 · 自动刷新已关闭';
  return `手动刷新 · 每 ${intervalSec.value / 60} 分钟自动刷新（剩余 ${fmtCountdown(remaining.value)}）`;
});

const resetCountdown = () => {
  remaining.value = intervalSec.value;
  lastFireAt = Date.now();
};

/** 触发刷新并重置倒计时；自动路径在调用前已做 busy 判定 */
const doRefresh = () => {
  emit('refresh');
  resetCountdown();
};

const onInterval = (sec: number) => {
  intervalSec.value = sec;
  localStorage.setItem(LS_KEY, String(sec));
  resetCountdown();
};

/** 每秒计时：标签页隐藏时暂停；到点若有弹窗则推迟 10 秒再试，避免打断操作 */
const tick = () => {
  if (!intervalSec.value || document.hidden) return;
  remaining.value -= 1;
  if (remaining.value <= 0) {
    if (props.busy?.()) {
      remaining.value = 10;
      return;
    }
    doRefresh();
  }
};

/** 从后台切回标签页：若已超过一个刷新周期且不忙，立即补刷一次，否则继续倒计时 */
const onVisible = () => {
  if (!document.hidden && intervalSec.value && !props.busy?.()
    && Date.now() - lastFireAt >= intervalSec.value * 1000) {
    doRefresh();
  }
};

onMounted(() => {
  timer = setInterval(tick, 1000);
  document.addEventListener('visibilitychange', onVisible);
});
onBeforeUnmount(() => {
  if (timer) clearInterval(timer);
  document.removeEventListener('visibilitychange', onVisible);
});
</script>
