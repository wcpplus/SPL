<template>
  <Transition name="ai-drawer-slide">
    <!--懒挂载 + 关闭不销毁：首次打开才挂载 ai_view，之后仅隐藏；对话另按账号+应用存 localStorage，重开/刷新可恢复-->
    <div v-if="hasMountedRef" v-show="isShowRef" class="right-drawer"
      :style="{ backgroundColor: 'var(--el-farms-win-bg-color)', width: drawerWidthRef }">
      <ai_view :is-show-current-know="props.html === undefined ? false : true"
        :know-id="currentKnowId" persist-conversation
        :resizeHandle="resizeHandle" :get-text-handle="getTextHandle" :close-handle="closeHandle"
        :app-key="currentCommand"
        :shortcuts-keys="props.shortcutsKeys ? props.shortcutsKeys : ['TRANSLATE', 'SUMMARIZE', 'ABSTRACT']"
        ref="aiViewRef">
      </ai_view>
    </div>
  </Transition>
  <div class="toggle-button" v-if="!isShowRef && !isMobile && isAbleAIRef && showIcon">
    <img @click="openWin()" src="/icon/AI.png" alt="AI Icon">
  </div>
</template>
<script setup lang="ts">
import ai_view from './ai_view.vue';
import { nextTick, ref, watch, type PropType } from 'vue';
import { computed } from 'vue';
import { useDeviceStore } from '@/store/useDeviceStore';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { useAiDrawerStore } from '@/store/useAiDrawerStore';
import farmClientUtils from '@/hook/farmClientUtils.ts';
const aiDrawerStore = useAiDrawerStore();
const sysConfig = useSystemConfigStore();
const isAbleAIRef = ref(false);
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const drawerWidthRef = ref('400px');
const aiViewRef = ref();
const props = defineProps({
  html: {
    type: String,
    required: false,
  },
  getHtml: {//如果传染getHtml方法，则优先从getHtml方法取值
    type: Function,
    required: false,
  },
  command: {
    type: String,
    required: true,
  },
  shortcutsKeys: {
    type: Array as PropType<Array<'CHECK' | 'TRANSLATE' | 'SUMMARIZE' | 'ABSTRACT' | 'REPORT' | 'ANALYSIS'>>,
    required: false,
  },
  /** 是否作为全局单例响应 store 驱动，默认 false。仅 App.vue 的实例应设为 true */
  standalone: {
    type: Boolean,
    default: false,
  },
  showIcon: {
    type: Boolean,
    required: false,
    default: false,
  },
});
// 当前生效的 command：standalone 实例优先使用 store 传入的 command，否则使用 prop
const currentCommand = computed(() => {
  if (props.standalone && aiDrawerStore.command) {
    return aiDrawerStore.command;
  }
  return props.command;
});
// 当前生效的背景知识 ID：standalone 实例从 store 读取（知识页打开 AI 助手时带入，后台组装知识内容）
const currentKnowId = computed(() => {
  if (props.standalone) {
    return aiDrawerStore.contextKnowId || undefined;
  }
  return undefined;
});

sysConfig.isAiAble((able: boolean) => {
  //读取AI状态
  if (able) {
    farmClientUtils.postObject('api/current/aiAppState', { key: props.command }, (res: object) => {
      isAbleAIRef.value = res as unknown as boolean;
      //console.log(props.command + 'AI状态：' + isAbleAIRef.value);
    })
  }
})
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const isShowRef = ref(false);
const hasMountedRef = ref(false);//ai_view 是否已挂载（首次打开后置 true，关闭不再销毁，保留会话）

const getTextHandle = () => {
  // standalone 模式：优先从 store 读取 contextHtml
  if (props.standalone && aiDrawerStore.contextHtml) {
    return aiDrawerStore.contextHtml;
  }
  if (props.getHtml) {
    return props.getHtml();
  } else {
    if (props.html) {
      return props.html;
    } else {
      return null;
    }
  }
}
const closeHandle = () => {
  isShowRef.value = false
  //aiDrawerStore ：通过pinia记录AI窗口状态，避免同时打开多个ai侧边栏（仅 standalone 单例回写，内嵌实例不动全局状态）
  if (props.standalone) {
    aiDrawerStore.close();
  }
}
const resizeHandle = (size: string) => {
  drawerWidthRef.value = size;
}
const openWin = (msg?: string) => {
  // 内嵌（非 standalone）实例不响应 store（triggerId watch 有 standalone 守卫），本地直接开关
  if (!props.standalone) {
    if (isShowRef.value) {
      closeHandle();
      return;
    }
    hasMountedRef.value = true;
    isShowRef.value = true;
    if (msg) {
      nextTick(() => {
        aiViewRef.value?.setMsg(msg);
      });
    }
    return;
  }
  // 全部交给 store + watch 处理，保持统一的打开/关闭逻辑
  if (!aiDrawerStore.isOpen) {
    aiDrawerStore.open(msg)
    if (msg) {
      nextTick(() => {
        aiViewRef.value?.setMsg(msg);
      });
    }
  } else {
    // 已打开 → 关闭
    closeHandle();
  }
}
watch(
  //监控pinia当前AI消息框的内容，如果有就赋值给AI消息框
  () => aiDrawerStore.openMessage,
  (newMsg) => {
    if (newMsg) {
      nextTick(() => {
        if (aiDrawerStore.openMessage && aiViewRef.value) {
          aiViewRef.value.setMsg(aiDrawerStore.openMessage);
        }
      });
    }
  }
);
// 监听 store 的 triggerId，外部调用 useAiDrawerStore().open() 时自动展开/关闭侧栏
// 仅 standalone 实例响应，避免页面内嵌实例重复展开
watch(
  () => aiDrawerStore.triggerId,
  () => {
    if (!props.standalone || !aiDrawerStore.isOpen) return;
    // 已打开时再次调用 → 按 toggleClose 决定是否关闭侧栏（false 时保持打开，仅接收 openMessage）
    if (isShowRef.value) {
      if (aiDrawerStore.toggleClose) {
        closeHandle();
      }
      return;
    }
    // 根据 store 的 wide 参数调整宽度
    if (aiDrawerStore.wide) {
      drawerWidthRef.value = '700px';
    } else {
      drawerWidthRef.value = '400px';
    }
    hasMountedRef.value = true;
    isShowRef.value = true;
    nextTick(() => {
      // 组件保持存活（onMounted 不再触发）：重开时重算宽度模式（本 watch 刚重置了宽度），并刷新应用列表/快捷提示避免长期存活数据过期
      aiViewRef.value?.updateWidth();
      aiViewRef.value?.refreshAppData();
    });
  }
);
defineExpose({
  openWin
});

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */

.right-drawer {
  position: fixed;
  top: 0;
  right: 0;
  width: 400px;
  height: 100%;
  background-color: white;
  box-shadow: -2px 0 25px rgba(0, 0, 0, 0.3);
  z-index: 1001;
}

/* 平滑滑出动画 */
.ai-drawer-slide-enter-active,
.ai-drawer-slide-leave-active {
  transition: transform 0.35s cubic-bezier(0.4, 0, 0.2, 1);
}

.ai-drawer-slide-enter-from,
.ai-drawer-slide-leave-to {
  transform: translateX(100%);
}

.toggle-button {
  position: fixed;
  top: calc(100vh - 106px);
  right: 22px;
  width: 50px;
  height: 40px;
  z-index: 1000;
  opacity: 0.3;

  /* 确保按钮在抽屉层之上 */
  img {
    width: 48px;
    height: 48px;
    cursor: pointer;
    margin-right: 8px;
  }
}

.toggle-button:hover {
  opacity: 1;
}
</style>
