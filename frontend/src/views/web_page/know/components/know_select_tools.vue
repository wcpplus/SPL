<template>
  <div ref="noteMenu" class="note-menu" @mouseleave="scheduleHideNoteMenu" @mouseenter="cancelHideNoteMenu">
    <el-button v-if="props.tools.includes('SEARCH')" style="margin-left: 2px;" type="info" round size="small" circle
      link @click="toSearch">
      <img class="skc-button-img" src="/icon/search.png" style="width: 24px;" />
    </el-button>
    <el-button title="AI助手" v-if="isAbleAIRef && props.tools.includes('AI')" round type="info" plain circle
      size="small" link style="margin-left: 10px;" @click="toAi">
      <img class="skc-button-img" src="/icon/AI.png" style="width: 24px;" />
    </el-button>
  </div>
  <!--知识检索侧边栏-->
  <Search_right_bar ref="searchBarRef"></search_right_bar>
</template>
<script setup lang="ts">
/**
 * 划词操作工具条（选中搜索 / 选中问 AI）。
 * 由原 know_bookmark（划线书签+笔记+搜索+AI 四合一）瘦身而来：书签/笔记功能已随
 * 用户笔记、用户记事本功能一并移除，本组件只保留划词搜索与划词问 AI 两个现存能力，
 * 交互（浮动菜单定位、移出停留后淡出、划回取消）与原版一致。
 */
import { onMounted, onUnmounted, reactive, ref } from 'vue';
import farmKnowNoteTools from '../hook/farmKnowNoteTools';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import Search_right_bar from '../../search/search_box/search_right_bar.vue';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { useAiDrawerStore } from '@/store/useAiDrawerStore';
const isAbleAIRef = ref(false);
const noteMenu = ref<HTMLDivElement | null>(null);
const isChoosingNote = ref(false);
const htmlRef = ref('');
const sysConfig = useSystemConfigStore();
const searchBarRef = ref();
const showState = reactive({
  chooseHtml: '',
});

const props = defineProps({
  contentDoc: {
    type: HTMLDivElement,
    required: true,
  }, tools: {//SEARCH,AI
    type: Array,
    required: true,
  }
});

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 鼠标离开菜单后：先保持完整显示 STAY_DELAY 毫秒（反悔缓冲），再用 FADE_DURATION 毫秒淡出隐藏；
// 期间划回菜单则取消关闭，避免误关。
const STAY_DELAY = 500;
const FADE_DURATION = 300;
let stayTimer: ReturnType<typeof setTimeout> | null = null;
let fadeTimer: ReturnType<typeof setTimeout> | null = null;

/** 立即隐藏菜单（点击空白处等） */
const hideNoteMenu = () => {
  if (stayTimer) { clearTimeout(stayTimer); stayTimer = null; }
  if (fadeTimer) { clearTimeout(fadeTimer); fadeTimer = null; }
  if (noteMenu.value) {
    noteMenu.value.classList.remove('note-menu-fading');
    noteMenu.value.style.display = 'none';
  }
}
/** 鼠标移出：先停留 STAY_DELAY，再开始淡出，FADE_DURATION 后真正关闭 */
const scheduleHideNoteMenu = () => {
  if (!noteMenu.value) return;
  if (stayTimer) clearTimeout(stayTimer);
  if (fadeTimer) { clearTimeout(fadeTimer); fadeTimer = null; }
  stayTimer = setTimeout(() => {
    stayTimer = null;
    if (!noteMenu.value) return;
    noteMenu.value.classList.add('note-menu-fading');
    fadeTimer = setTimeout(() => {
      fadeTimer = null;
      if (noteMenu.value) {
        noteMenu.value.classList.remove('note-menu-fading');
        noteMenu.value.style.display = 'none';
      }
    }, FADE_DURATION);
  }, STAY_DELAY);
}
/** 鼠标划回：取消停留/淡出定时器，恢复显示 */
const cancelHideNoteMenu = () => {
  if (stayTimer) { clearTimeout(stayTimer); stayTimer = null; }
  if (fadeTimer) { clearTimeout(fadeTimer); fadeTimer = null; }
  if (noteMenu.value) {
    noteMenu.value.classList.remove('note-menu-fading');
  }
}

/**
 * 鼠标划词：有选中文本且配置了可用工具（SEARCH/AI）时，在选区旁弹出操作菜单
 */
const chooseNote = (event: MouseEvent) => {
  const html = farmKnowNoteTools.getHtml();
  if (noteMenu.value && html) {
    showState.chooseHtml = html;
    isChoosingNote.value = true;
    // 获取页面滚动偏移量
    const scrollX = window.scrollX || document.documentElement.scrollLeft;
    const scrollY = window.scrollY || document.documentElement.scrollTop;
    // 设置 div 的位置（考虑滚动偏移量）
    noteMenu.value.style.top = `${event.clientY + scrollY - 64}px`;
    noteMenu.value.style.left = `${event.clientX + scrollX - 20}px`;
    if (noteMenu.value.style.display == 'block') {
      noteMenu.value.style.display = 'none';
    } else {
      if (props.tools.includes('SEARCH') || (isAbleAIRef.value && props.tools.includes('AI'))) {
        //只有含有可用菜单时才展示
        cancelHideNoteMenu();
        noteMenu.value.classList.remove('note-menu-fading');
        noteMenu.value.style.display = 'block';
      }
    }
  }
  setTimeout(() => {
    isChoosingNote.value = false; // 延迟重置标志
  }, 100);
}

const toSearch = () => {
  const text = farmHtmlUtils.removeHtmltags(showState.chooseHtml);
  searchBarRef.value.openWin(true, text);
}
const toAi = () => {
  const text = farmHtmlUtils.removeHtmltags(showState.chooseHtml);
  useAiDrawerStore().open({
    msg: "解释“" + text + "”",
    command: 'APP_QA_KNOW',
    wide: false,
    toggleClose: false,
    html: props.contentDoc?.innerHTML ?? ''
  });
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 监听全局点击事件
const handleClickOutside = (event: MouseEvent) => {
  if (isChoosingNote.value) {
    return; // 忽略全局点击事件
  }
  if (
    noteMenu.value &&
    !noteMenu.value.contains(event.target as Node)
  ) {
    hideNoteMenu();
  }
};
const setHtml = (html: string) => {
  htmlRef.value = html;
}
onMounted(() => {
  // 添加全局点击事件监听器
  document.addEventListener('click', handleClickOutside);
  sysConfig.isAiAble((able: boolean) => {
    //读取AI状态
    isAbleAIRef.value = able;
  })
});
onUnmounted(() => {
  // 移除全局点击事件监听器
  document.removeEventListener('click', handleClickOutside);
  // 清理可能残留的菜单淡出定时器
  if (stayTimer) { clearTimeout(stayTimer); stayTimer = null; }
  if (fadeTimer) { clearTimeout(fadeTimer); fadeTimer = null; }
});
// 暴露方法给父组件
defineExpose({
  chooseNote,
  setHtml,
});
</script>
<style scoped>
.skc-button-img:hover {
  opacity: 0.7;
}

.note-menu {
  position: absolute;
  border-radius: 16px;
  display: none;
  /* 初始状态下隐藏 */
  background-color: white;
  border: 1px solid #ccc;
  padding: 8px;
  padding-left: 12px;
  padding-right: 12px;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.1);
  z-index: 1000;
  opacity: 1;
  transition: opacity 0.15s ease;
}

/* 鼠标移出、停留 STAY_DELAY 后进入淡出：FADE_DURATION 内淡出到完全透明；
   淡出期间仍可交互（pointer-events 保留），鼠标划回即取消并恢复 */
.note-menu.note-menu-fading {
  opacity: 0;
  transition: opacity 0.3s ease;
}
</style>
