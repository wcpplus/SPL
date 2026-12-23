<template>
  <article
    class="fc-card"
    :class="['fc-card--accent-' + visual.accent]"
    role="button"
    tabindex="0"
    :aria-label="`发起流程：${flow.name}`"
    @click="emit('start', flow)"
    @keydown.enter.prevent="emit('start', flow)"
    @keydown.space.prevent="emit('start', flow)"
  >
    <div class="fc-card__top">
      <span class="fc-card__icon" aria-hidden="true">
        <el-icon :size="20"><component :is="visual.icon" /></el-icon>
      </span>
      <span class="fc-scope" :class="'fc-scope--' + scope.mod">
        <span class="fc-scope__dot" aria-hidden="true"></span>{{ scope.label }}
      </span>
    </div>

    <h3 class="fc-card__title" :title="flow.name">{{ flow.name }}</h3>
    <p class="fc-card__note" :class="{ 'fc-card__note--muted': isPlaceholder }" :title="noteText || placeholder">
      {{ noteText || placeholder }}
    </p>

    <div class="fc-card__foot">
      <span class="fc-card__cta">发起流程</span>
      <el-icon class="fc-card__arrow" aria-hidden="true"><ArrowRight /></el-icon>
    </div>
  </article>
</template>

<script setup lang="ts">
import { computed, type Component } from 'vue';
import {
  ArrowRight, Calendar, Document, Files, Money, Notebook, Promotion,
  ShoppingCart, Stamp, Tickets, User, Wallet,
} from '@element-plus/icons-vue';
import { isEpIcon } from '@/hook/epIcons';
import type { FlowScopeType, StartableFlow } from '@/views/flowcenter/types';

const props = defineProps<{ flow: StartableFlow }>();
const emit = defineEmits<{ (e: 'start', flow: StartableFlow): void }>();

type AccentKey = 'primary' | 'success' | 'warning' | 'info';
interface FlowVisual { icon: Component | string; accent: AccentKey; }

const placeholder = '暂无流程说明';

/**关键词 → 语义图标 + 雅致配色（稳定、可解释） */
const KEYWORD_VISUALS: Array<{ keys: string[]; icon: Component; accent: AccentKey }> = [
  { keys: ['请假', '休假', '调休', '加班', '打卡', '考勤'], icon: Calendar, accent: 'primary' },
  { keys: ['报销', '费用', '差旅'], icon: Money, accent: 'success' },
  { keys: ['付款', '用款', '借款', '请款'], icon: Wallet, accent: 'warning' },
  { keys: ['采购', '申购'], icon: ShoppingCart, accent: 'primary' },
  { keys: ['合同', '协议', '盖章'], icon: Stamp, accent: 'info' },
  { keys: ['入职', '离职', '转正', '调岗', '招聘'], icon: User, accent: 'success' },
  { keys: ['公告', '通知', '发文'], icon: Promotion, accent: 'warning' },
  { keys: ['项目', '任务', '计划'], icon: Notebook, accent: 'info' },
];

/**未命中关键词时，按名称稳定散列取图标与配色，避免千篇一律 */
const DEFAULT_ICONS: Component[] = [Tickets, Document, Files, Notebook];
const ACCENTS: AccentKey[] = ['primary', 'success', 'warning', 'info'];

const hashName = (s: string): number => {
  let h = 0;
  for (let i = 0; i < s.length; i++) {
    h = (h * 31 + s.charCodeAt(i)) >>> 0;
  }
  return h;
};

const resolveVisual = (name: string): FlowVisual => {
  for (const v of KEYWORD_VISUALS) {
    if (v.keys.some(k => name.includes(k))) {
      return { icon: v.icon, accent: v.accent };
    }
  }
  const h = hashName(name || ' ');
  return { icon: DEFAULT_ICONS[h % DEFAULT_ICONS.length], accent: ACCENTS[h % ACCENTS.length] };
};

const SCOPE_META: Record<FlowScopeType, { label: string; mod: string }> = {
  '0': { label: '全体可发起', mod: 'all' },
  '1': { label: '角色限定', mod: 'role' },
  '2': { label: '岗位限定', mod: 'post' },
};

const visual = computed<FlowVisual>(() => {
  //配置了合法图标名：图标用配置（main.ts 全局注册，字符串名可直接渲染），配色仍按名称 hash（四套稳定可解释）
  if (isEpIcon(props.flow.icon ?? undefined)) {
    const h = hashName(props.flow.name || ' ');
    return { icon: props.flow.icon as string, accent: ACCENTS[h % ACCENTS.length] };
  }
  //未配置/非法值：关键词→语义图标/hash 全量回退，老流程零影响
  return resolveVisual(props.flow.name);
});
const scope = computed(() => SCOPE_META[props.flow.scopetype] ?? SCOPE_META['0']);

const noteText = computed(() => {
  const n = props.flow.note;
  return n && n.trim() ? n.trim() : '';
});
const isPlaceholder = computed(() => !noteText.value);
</script>

<style scoped>
.fc-card {
  position: relative;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;/*height:100% 须含 padding/边框，否则 content-box 下卡片总高溢出网格行轨、压到下一张*/
  height: 100%;
  padding: 20px;
  background-color: var(--el-bg-color);
  border: 1px solid var(--el-border-color-light);
  border-radius: var(--fc-radius-card, 12px);
  box-shadow: var(--fc-shadow-card);
  cursor: pointer;
  outline: none;
  transition:
    transform 0.2s ease,
    box-shadow 0.2s ease,
    border-color 0.2s ease;
}
.fc-card:hover {
  transform: translateY(-3px);
  border-color: var(--el-color-primary-light-5);
  box-shadow: var(--fc-shadow-card-hover);
}
.fc-card:active {
  transform: translateY(-1px);
}
.fc-card:focus-visible {
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 2px var(--el-color-primary-light-7);
}

/* 顶部：图标 + 范围胶囊 */
.fc-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 14px;
}
.fc-card__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 10px;
  transition: background-color 0.2s ease;
}

/* 图标配色（四套，全部取自 Element 变量及其浅色派生） */
.fc-card--accent-primary .fc-card__icon {
  color: var(--el-color-primary);
  background-color: var(--el-color-primary-light-9);
}
.fc-card--accent-success .fc-card__icon {
  color: var(--el-color-success);
  background-color: var(--el-color-success-light-9);
}
.fc-card--accent-warning .fc-card__icon {
  color: var(--el-color-warning);
  background-color: var(--el-color-warning-light-9);
}
.fc-card--accent-info .fc-card__icon {
  color: var(--el-color-info);
  background-color: var(--el-color-info-light-9);
}
.fc-card--accent-primary:hover .fc-card__icon { background-color: var(--el-color-primary-light-8); }
.fc-card--accent-success:hover .fc-card__icon { background-color: var(--el-color-success-light-8); }
.fc-card--accent-warning:hover .fc-card__icon { background-color: var(--el-color-warning-light-8); }
.fc-card--accent-info:hover .fc-card__icon { background-color: var(--el-color-info-light-8); }

/* 范围胶囊 */
.fc-scope {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  font-size: 12px;
  line-height: 1.4;
  white-space: nowrap;
  border-radius: 999px;
}
.fc-scope__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background-color: currentColor;
}
.fc-scope--all {
  color: var(--el-color-success);
  background-color: var(--el-color-success-light-9);
}
.fc-scope--role {
  color: var(--el-color-primary);
  background-color: var(--el-color-primary-light-9);
}
.fc-scope--post {
  color: var(--el-color-warning);
  background-color: var(--el-color-warning-light-9);
}

/* 文案 */
.fc-card__title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.4;
  color: var(--el-text-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fc-card__note {
  flex: 1 1 auto;
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.5;
  color: var(--el-text-color-regular);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.fc-card__note--muted {
  color: var(--el-text-color-placeholder);
}

/* 底部操作区 */
.fc-card__foot {
  display: flex;
  align-items: center;
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
  font-size: 13px;
  font-weight: 500;
  color: var(--el-text-color-secondary);
  transition: color 0.2s ease;
}
.fc-card__arrow {
  margin-left: auto;
  color: var(--el-text-color-secondary);
  transition: transform 0.2s ease, color 0.2s ease;
}
.fc-card:hover .fc-card__foot,
.fc-card:hover .fc-card__arrow {
  color: var(--el-color-primary);
}
.fc-card:hover .fc-card__arrow {
  transform: translateX(4px);
}
</style>
