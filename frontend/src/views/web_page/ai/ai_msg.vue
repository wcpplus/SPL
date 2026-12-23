<template>
  <div class="llm-chat-msg-box farm-content" v-if="isShowMsg" ref="linkRewritingRef">
    <div v-for="(msgNode, index) in histHtmlmsg" :key="index" class="flex-row">
      <div :class="msgNode.type" style="width: 100%;">
        <!-- 用户消息：用插值，不用 v-html -->
        <div v-if="msgNode.type === 'user'">
          {{ msgNode.msg }}
        </div>
        <!-- 系统消息：才用 v-html（已净化） -->
        <div v-else v-html="farmHtmlUtils.sanitizeHtml(msgNode.msg) "></div>
        <div v-if="msgNode.type == 'sys'" style="float: right;">
          <el-button circle type="info" size="small" icon="CopyDocument" title="复制"
            @click="copyText(msgNode.msg)"></el-button>
        </div>
        <div v-if="msgNode.type == 'user'" style="float: right;">
          <el-button circle type="info" icon="Star" link title="收藏指令"
            @click="promptRef.savePrompt(msgNode.msg)"></el-button>
        </div>
      </div>
      <div v-if="msgNode.type == 'user'" :class="'img' + msgNode.type" style="margin-left: auto;">
        <web_user_photo v-if="cuser.photoid" :photo-id="cuser.photoid" :user-key="cuser.loginname" :width="36">
        </web_user_photo>
      </div>
    </div>
    <div v-if="streamHtml" v-html="farmHtmlUtils.sanitizeHtml(streamHtml)" class="sys"></div>
    <div v-if="waitMsgRef" v-loading="waitMsgRef" style="height: 20px;width: 20px;"></div>
  </div>
  <Teleport to="body">
    <div v-if="linkChoiceVisible" ref="linkChoiceCard" class="perf-link-choice"
      :style="{ left: linkChoiceX + 'px', top: linkChoiceY + 'px' }" @click.stop>
      <div class="plc-title">选择打开方式</div>
      <div class="plc-actions">
        <el-button size="small" type="primary" @click="choosePerfLink('current')">当前页打开</el-button>
        <el-button size="small" @click="choosePerfLink('new')">新标签页打开</el-button>
      </div>
      <el-checkbox v-model="rememberLinkMode" size="small">1小时内不再询问</el-checkbox>
    </div>
  </Teleport>
  <know_view_side title="知识预览" ref="sideKnowViewRef"></know_view_side>
  <!--指令收藏-->
  <ai_prompt_collection :is-show-button="false" ref="promptRef"></ai_prompt_collection>
  <!--图片放大预览-->
  <view_viewer_image ref="viewerImageRef"></view_viewer_image>
</template>
<script setup lang="ts">
import ai_prompt_collection from './ai_prompt_collection.vue';
import know_view_side from '../know/components/know_view_side.vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import Farm2SseClient from '@/service/remoteRequests/Farm2SseClient';
import { nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
import type { TalkMsg } from '@/types/ai/TalkMsg';
import type { SendMsg } from '@/types/ai/SendMsg';
import type { User } from '@/types/system/user';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import web_user_photo from '../components/web_user_photo.vue';
import farmRoutUtils from '@/hook/farmRoutUtils';
import useClipboard from 'vue-clipboard3'
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import useAiStreamRenderer from '@/hook/useAiStreamRenderer';
import view_viewer_image from '@/views/file_view/view_viewer_image.vue';
import { useDeviceStore } from '@/store/useDeviceStore';
const { toClipboard } = useClipboard()
const userInfo = useUserInfoStore();
const deviceStore = useDeviceStore();
const router = useRouter();
const sideKnowViewRef = ref();
const promptRef = ref();
const viewerImageRef = ref();
const curentMsgId = ref('');
const histHtmlmsg = reactive<TalkMsg[]>([]);
/** 历史消息上限：超出时丢弃最早的消息，避免"关闭不销毁"模式下长会话的 DOM/内存无限增长 */
const MAX_HISTORY_MSGS = 200;
const pushHistMsg = (msgNode: TalkMsg) => {
  histHtmlmsg.push(msgNode);
  if (histHtmlmsg.length > MAX_HISTORY_MSGS) {
    histHtmlmsg.splice(0, histHtmlmsg.length - MAX_HISTORY_MSGS);
  }
}
const waitMsgRef = ref(false);
const cuser: User = reactive({});
const isStopped = ref(false);
const props = defineProps({
  isShowMsg: {
    type: Boolean,
    required: true,
  },
  scrollToBottom: {
    type: Function,
    required: false,
  },
  startHandle: {
    type: Function,
    required: true,
  },
  endHandle: {
    type: Function,
    required: true,
  },
  /** 非空时按该 key 持久化对话（localStorage）；空=不持久化（智能点评/表单补全等一次性宿主） */
  storageKey: {
    type: String,
    required: false,
    default: '',
  }
});
const emit = defineEmits<{ (e: 'restored', count: number): void }>();

/*----------------------- 对话本地持久化（按账号+应用，仅主聊天宿主启用） -----------------------*/
let restoringStorage = false;

const saveConversation = (key: string) => {
  if (!key || restoringStorage) {
    return;
  }
  try {
    if (histHtmlmsg.length === 0) {
      localStorage.removeItem(key);
      return;
    }
    localStorage.setItem(key, JSON.stringify(histHtmlmsg.slice(-MAX_HISTORY_MSGS)));
  } catch {
    // 配额不足等：退化为最近 50 条再试；仍失败只影响持久化，不影响当前会话
    try {
      if (histHtmlmsg.length === 0) {
        localStorage.removeItem(key);
      } else {
        localStorage.setItem(key, JSON.stringify(histHtmlmsg.slice(-50)));
      }
    } catch {
      // 忽略存储异常（隐私模式/配额满）
    }
  }
};

const loadConversation = (key: string) => {
  restoringStorage = true;
  let restored: TalkMsg[] = [];
  try {
    const raw = localStorage.getItem(key);
    if (raw) {
      const parsed: unknown = JSON.parse(raw);
      if (Array.isArray(parsed)) {
        restored = parsed
          .filter((m): m is TalkMsg => !!m
            && (m.type === 'user' || m.type === 'sys')
            && typeof m.msg === 'string')
          .slice(-MAX_HISTORY_MSGS)
          .map(m => ({
            msg: m.msg,
            type: m.type,
            id: typeof m.id === 'string' ? m.id : undefined,
          }));
      }
    }
  } catch {
    restored = [];
  }
  histHtmlmsg.splice(0, histHtmlmsg.length, ...restored);
  restoringStorage = false;
  emit('restored', restored.length);
  nextTick(enhanceRenderedMessages);
};

// 切换智能应用：先存旧 key，再载入新 key（每个应用各自一份，互不覆盖）
watch(() => props.storageKey, (newKey, oldKey) => {
  if (oldKey && oldKey !== newKey) {
    saveConversation(oldKey);
  }
  if (newKey) {
    loadConversation(newKey);
  }
});
// 用户消息入列、系统回答归档时同步保存；流式增量不写 localStorage，避免高频写入
watch(histHtmlmsg, () => {
  if (props.storageKey) {
    saveConversation(props.storageKey);
  }
}, { deep: true, flush: 'sync' });

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 确保内容区滚动到底部
let sseClient: Farm2SseClient | null = null;
// 当前运行 id（/creattalk 返回），停止时据此通知后端取消模型生成
let runId: string | null = null;

/**
 * 绑定唯一容器，重写其中所有a超链接
 */
const linkRewritingRef = ref<HTMLElement | null>(null);
/**
 * 重写超链接点击方法（使用唯一容器绑定事件）
 */
const linkRewriting = () => {
  const container = linkRewritingRef.value;
  if (!container) return;
  container.addEventListener('click', (event) => {
    const target = event.target as HTMLElement;
    // 拦截图片点击，调用 viewer 放大
    if (target.tagName.toLowerCase() === 'img') {
      const src = target.getAttribute('src');
      if (src && viewerImageRef.value) {
        viewerImageRef.value.show(src);
      }
      return;
    }
    // 从实际点击节点向上找 <a>：兼容 <a><strong>文案</strong></a> 等嵌套写法
    const anchor = target.closest?.('a');
    if (!anchor || !container.contains(anchor)) {
      return;
    }
    event.preventDefault();
    const url = anchor.getAttribute('href');
    if (!url) {
      return;
    }
    if (farmRoutUtils.getKnowIdByUrl(url)) {
      if (sideKnowViewRef.value) {
        sideKnowViewRef.value.openWin(true, farmRoutUtils.getKnowIdByUrl(url));
      }
      return;
    }
    // 仅 /system 后台菜单链接走 SPA + 菜单权限校验；其他历史链接（/fqa/view、/course 等）维持原整页打开
    const internalPath = toInternalPath(url);
    if (internalPath && internalPath.startsWith('/system/')) {
      if (deviceStore.isMobile) {
        // P6-6 既定口径：后台管理页大多未做移动适配，不做手机深链；同时避免 /aimin 跳走丢对话
        notice.byInfo('后台管理功能请在电脑端使用');
        return;
      }
      // 菜单 menukey 为纯路径：比较前剥 query/hash 与尾斜杠，跳转仍用完整 path
      const menuKey = internalPath.split(/[?#]/)[0].replace(/\/+$/, '') || '/';
      void handlePerfLinkClick(anchor, internalPath, menuKey);
      return;
    }
    farmRoutUtils.gotoPage(url);
  });
}

/**
 * 思考区（工具调用 trace）里的后台菜单链接降级为纯文本：
 * 移除 href/焦点与点击能力，避免与正式回答重复；只处理 /system/，知识推荐链接不受影响。
 */
const neutralizePerfLinksInThinking = () => {
  const container = linkRewritingRef.value;
  if (!container) {
    return;
  }
  container.querySelectorAll('.skc_line_think a[href^="/system/"]').forEach((anchor) => {
    anchor.removeAttribute('href');
    anchor.removeAttribute('target');
    anchor.setAttribute('tabindex', '-1');
    anchor.classList.add('tool-trace-link');
  });
};

const enhanceRenderedMessages = () => {
  neutralizePerfLinksInThinking();
  enhancePerfLists();
};

/**
 * 纯后台菜单列表去掉圆点并改为流式胶囊排列：
 * 仅当某个 ul 的每个 li 都含 /system/ 链接时才加类，混排普通文字的列表保持原样。
 */
const enhancePerfLists = () => {
  const container = linkRewritingRef.value;
  if (!container) {
    return;
  }
  container.querySelectorAll('ul').forEach((ul) => {
    const items = Array.from(ul.children).filter(el => el.tagName.toLowerCase() === 'li');
    const allSystem = items.length > 0 && items.every(li => !!li.querySelector('a[href^="/system/"]'));
    ul.classList.toggle('system-menu-list', allSystem);
  });
};

/** 同源绝对 URL 转为 path+query+hash；站内相对路径原样返回；外域/协议相对返回 null。 */
const toInternalPath = (url: string): string | null => {
  if (url.startsWith('/') && !url.startsWith('//')) {
    return url;
  }
  try {
    const parsed = new URL(url, window.location.origin);
    if (parsed.origin === window.location.origin) {
      return parsed.pathname + parsed.search + parsed.hash;
    }
  } catch {
    // 非法 URL 按外链处理
  }
  return null;
}

/*----------------------- 后台菜单链接：当前页/新标签页选择，偏好记忆 1 小时 -----------------------*/
type LinkOpenMode = 'current' | 'new';
const LINK_MODE_KEY = 'AI_PERF_LINK_OPEN_MODE_V1';
const LINK_MODE_TTL_MS = 60 * 60 * 1000;

const linkChoiceVisible = ref(false);
const linkChoiceUrl = ref('');
const linkChoiceX = ref(0);
const linkChoiceY = ref(0);
const linkChoiceCard = ref<HTMLElement | null>(null);
const rememberLinkMode = ref(false);
let linkChoiceAnchor: HTMLElement | null = null;

const readRememberedLinkMode = (): LinkOpenMode | null => {
  try {
    const raw = localStorage.getItem(LINK_MODE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as { mode?: string; expiresAt?: number };
    if ((parsed.mode === 'current' || parsed.mode === 'new')
      && typeof parsed.expiresAt === 'number' && parsed.expiresAt > Date.now()) {
      return parsed.mode;
    }
    localStorage.removeItem(LINK_MODE_KEY);
  } catch {
    // 损坏的偏好按未记忆处理
  }
  return null;
};

const saveRememberedLinkMode = (mode: LinkOpenMode) => {
  try {
    localStorage.setItem(LINK_MODE_KEY, JSON.stringify({
      mode,
      expiresAt: Date.now() + LINK_MODE_TTL_MS,
    }));
  } catch {
    // 存储不可用时仅本次选择生效
  }
};

const closeLinkChoice = () => {
  linkChoiceVisible.value = false;
  document.removeEventListener('pointerdown', onLinkChoiceOutside, true);
};

const onLinkChoiceOutside = (event: PointerEvent) => {
  const target = event.target as Node;
  if (linkChoiceCard.value?.contains(target) || linkChoiceAnchor?.contains(target)) {
    return;
  }
  closeLinkChoice();
};

const openLinkChoice = (anchor: HTMLElement, path: string) => {
  linkChoiceUrl.value = path;
  linkChoiceAnchor = anchor;
  rememberLinkMode.value = false;
  const rect = anchor.getBoundingClientRect();
  const width = 250;
  const height = 132;
  let left = rect.left;
  let top = rect.bottom + 6;
  if (left + width > window.innerWidth - 8) {
    left = window.innerWidth - width - 8;
  }
  if (top + height > window.innerHeight - 8) {
    top = Math.max(8, rect.top - height - 6);
  }
  linkChoiceX.value = Math.max(8, left);
  linkChoiceY.value = top;
  linkChoiceVisible.value = true;
  // 延迟挂载外部点击监听，避免本次 link click 冒泡立刻把选择条关掉
  setTimeout(() => document.addEventListener('pointerdown', onLinkChoiceOutside, true), 0);
};

const performOpenLink = (mode: LinkOpenMode, path: string) => {
  if (mode === 'current') {
    router.push(path).catch(() => {});
  } else {
    // 由用户第二次点击"新标签页"同步触发，避免被浏览器弹窗拦截
    window.open(path, '_blank');
  }
};

const choosePerfLink = (mode: LinkOpenMode) => {
  const path = linkChoiceUrl.value;
  if (rememberLinkMode.value) {
    saveRememberedLinkMode(mode);
  }
  closeLinkChoice();
  if (path) {
    performOpenLink(mode, path);
  }
};

const verifyPerfMenu = (menuKey: string) => new Promise<boolean>((resolve) => {
  userInfo.containAppMenu(menuKey, (allowed) => resolve(allowed)).catch(() => resolve(false));
});

const showPerfMenuDenied = () => {
  if (!userInfo.user.loginname) {
    notice.byError('登录状态失效或用户信息加载失败，请重新登录或刷新后重试');
  } else {
    notice.byError('该功能不存在、您没有菜单权限，或授权尚未刷新；刚获授权可重新登录后再试');
  }
};

const handlePerfLinkClick = async (anchor: HTMLElement, path: string, menuKey: string) => {
  const remembered = readRememberedLinkMode();
  // 记忆为新标签页时，window.open 在异步权限校验后可能被拦截：先同步开空白页，通过后再导航
  let pendingWindow: Window | null = null;
  if (remembered === 'new') {
    pendingWindow = window.open('', '_blank');
    if (pendingWindow) {
      try {
        pendingWindow.document.body.textContent = '正在打开…';
      } catch {
        // 空白页不可写时忽略，导航后自然替换
      }
    }
  }
  const allowed = await verifyPerfMenu(menuKey);
  if (!allowed) {
    pendingWindow?.close();
    showPerfMenuDenied();
    return;
  }
  if (remembered === 'current') {
    router.push(path).catch(() => {});
    return;
  }
  if (remembered === 'new') {
    if (pendingWindow && !pendingWindow.closed) {
      pendingWindow.location.href = path;
    } else {
      // 弹窗被拦截：退回显式选择，由用户第二次点击同步打开
      openLinkChoice(anchor, path);
    }
    return;
  }
  openLinkChoice(anchor, path);
};

/**
 * 拷贝到剪切板
 * @param text
 */
const copyText = (html: string) => {
  toClipboard(farmHtmlUtils.getMarkDown(html));
  notice.bySuccess('已复制');
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 流式渲染管线统一走 useAiStreamRenderer（含转义还原、marked、消毒、rAF 节流）
let currentTextHandle: ((text: string, html?: string) => void) | undefined;
const { text: streamText, html: streamHtml, append: appendStream, flush: flushStream, reset: resetStream } =
  useAiStreamRenderer({
    onRender: (t, h) => {
      if (currentTextHandle) {
        currentTextHandle(t, h);
      }
      if (props.scrollToBottom) {
        props.scrollToBottom(); // 每次实际渲染后滚动到底部
      }
    },
  });

// 流式过程中工具 trace 会反复重渲染，逐帧把其中的后台菜单链接降级为纯文本
watch(streamHtml, () => {
  nextTick(enhanceRenderedMessages);
}, { flush: 'post' });

const connectToSSE = (id: string, textHandle?: (text: string, html?: string) => void) => {
  isStopped.value = false;
  runId = id;
  currentTextHandle = textHandle;
  props.startHandle();
  // fetch 流式客户端（可携带 JWT，服务端正常结束与异常断开可区分）
  sseClient = Farm2SseClient.connect(Farm2Request.getFullPath('api/aiAppRunner/stream') + "?id=" + id, {
    onMessage: (newMessage: string) => {
      waitMsgRef.value = false;
      // 追加到渲染管线（内部完成转义还原与节流渲染）
      appendStream(newMessage);
      curentMsgId.value = id;
    },
    // 服务端正常结束：补一次最终渲染后收尾当前消息
    onEnded: () => {
      flushStream();
      stopTalkEvent();
    },
    // 网络/HTTP 异常：同样收尾（错误详情由后端错误帧或 stop 接口承载）
    onError: () => {
      flushStream();
      stopTalkEvent();
    },
  });
};
/**
 * 立即停止接收消息
 */
const stopTalkEvent = () => {
  if (isStopped.value) return;
  isStopped.value = true;

  // 渲染节流可能导致 html 落后一帧：归档前补齐最终渲染
  if (streamText.value) {
    flushStream();
  }
  if (streamHtml.value) {
    pushHistMsg({ msg: streamHtml.value, type: 'sys', id: curentMsgId.value });
  }
  //将当前消息拷贝到历史消息中
  resetStream();
  curentMsgId.value = '';
  props.endHandle();
  nextTick(enhanceRenderedMessages);
}


/**
 * 发送消息给大模型
 * @param sendMsg
 */
const senMsg = (sendMsg: SendMsg, textHandle?: (text: string, html?: string) => void) => {
  waitMsgRef.value = true;
  pushHistMsg({ msg: sendMsg.userMsg, type: 'user' });
  // console.log(histHtmlmsg);
  //P7-2：APP_PERF_INTERVIEW 为一次性起草场景，每次生成都不带前轮问答，防重复点击串味
  if (sendMsg.commandMode != 'APP_FORM_COMPLETE' && sendMsg.commandMode != 'APP_FORM_KNOWTYPE' && sendMsg.commandMode != 'APP_FORM_KNOWTAG' && sendMsg.commandMode != 'APP_PERF_INTERVIEW') {
    sendMsg.historyIds = histHtmlmsg.map(node => node.id).filter(node => node != null).slice(-5);
  }
  // console.log(sendMsg.hisTalkKeys);
  if (sendMsg && sendMsg.userMsg.trim()) {
    props.startHandle();
    Farm2Request.submit('api/aiAppRunner/creattalk', RequestTypeEnum.post, null, sendMsg).then((response: DataResponse) => {
      connectToSSE((response.data as { id: string }).id, textHandle);
    }).catch((msg: string) => {
      notice.byError(msg);//报错
      stopTalkEvent();
      waitMsgRef.value = false;
    });
  }
  if (props.scrollToBottom) {
    props.scrollToBottom(); // 每次收到新消息时立即滚动到底部
  }
};

/**
 * 清空对话
 */
const clearMsg = (forgetStorage = true) => {
  histHtmlmsg.length = 0;
  resetStream();
  if (forgetStorage && props.storageKey) {
    try {
      localStorage.removeItem(props.storageKey);
    } catch {
      // 忽略存储异常
    }
  }
  props.endHandle();
};

const stopTalk = () => {
  waitMsgRef.value = false;
  // 先通知后端停止模型生成（关闭到模型的 HTTP 连接，停止 token 消耗），再关前端 SSE。
  // fire-and-forget：停止是幂等的，无需等待响应，也不弹错误提示。
  if (runId) {
    Farm2Request.submit('api/aiAppRunner/stop', RequestTypeEnum.post, null, { id: runId }).catch(() => {
      // 忽略停止接口失败：可能 run 已结束，不影响前端收尾
    });
  }
  if (sseClient) {
    sseClient.close();
    stopTalkEvent();
  }
  runId = null;
};
const getHtmls = () => {
  return histHtmlmsg;
};
const isTalking = () => {
  return sseClient != null && sseClient.isActive() && !isStopped.value;
}

onMounted(() => {
  userInfo.getUser().then((user: User) => {
    if (userInfo.isLogin) {
      Object.assign(cuser, user)
    }
  });
  // 首次挂载恢复本应用历史（storageKey 后续变化由 watch 处理）
  if (props.storageKey) {
    loadConversation(props.storageKey);
  }
  //重写超链接点击方法
  linkRewriting();
});
// 在组件卸载时：先通知后端停止模型生成（避免后端空跑消耗 token），再中断前端 SSE
onUnmounted(() => {
  if (runId && !isStopped.value) {
    Farm2Request.submit('api/aiAppRunner/stop', RequestTypeEnum.post, null, { id: runId }).catch(() => {
      // 忽略停止接口失败：run 可能已结束，不影响卸载
    });
  }
  if (sseClient) {
    sseClient.close();
  }
  document.removeEventListener('pointerdown', onLinkChoiceOutside, true);
});

defineExpose({ senMsg, clearMsg, stopTalk, getHtmls, isTalking })

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style>
.llm-chat-msg-box {
  .think {
    font-size: 12px;
    line-height: 1.2em;
    color: #999999;
    padding: 10px;
    border-left: 5px solid #888;
    margin-bottom: 10px;
    margin-top: 10px;

    p {
      margin-top: 4px;
      margin-bottom: 4px;
    }

    h3 {
      font-size: 12px;
      color: #999999;
    }
  }

  .skc_line_think {
    font-size: 12px;
    line-height: 1.2em;
    color: #999999;
  }

  /* 推荐知识列表：仅含一个链接的系统消息行，左侧加小圆点，多条链接便于区分。
     用 :has(> a:only-child) 精确限定，避免"推荐知识："标题和工具调用消息也被加点 */
  .skc_line_think:has(> a:only-child)::before {
    content: '•';
    margin-right: 4px;
    color: #c0c4cc;
    margin-left:4px;
  }

  /* 超链接：默认去下划线保持版面干净，悬停时变色+下划线提示可点击 */
  a {
    text-decoration: none;
  }

  a:hover {
    color: var(--el-color-primary);
    text-decoration: underline;
  }
}
</style>
<style scoped>
.flex-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 20px;
}

/* 样式可以根据需要添加 */
.llm-chat-msg-box.farm-content {
  color: #555555;
  font-size: 14px;
}

.llm-chat-msg-box.farm-content .user {
  background-color: var(--el-color-primary-light-9);
  padding: 10px;
  border-radius: 16px 8px 8px 16px;
  margin-left: 10px;
  white-space: pre-line;
}

.llm-chat-msg-box.farm-content .sys {
  background-color: #f8f8f9;
  padding: 10px;
  border-radius: 8px 16px 16px 8px;
  margin-right: 10px;
  word-wrap: break-word;
  line-height: 1.8em;
}

.llm-chat-msg-box.farm-content :deep(img) {
  max-width: min(100%, 500px);
  height: auto;
  max-height: 50vh;
  cursor: pointer;
  border-radius: 4px;
  transition: opacity 0.2s;
  margin-bottom: 10px;
}

.llm-chat-msg-box.farm-content :deep(img:hover) {
  opacity: 0.85;
}

/* 后台功能入口：浅蓝胶囊按钮（模型输出的 markdown 相对 /system 链接自动命中） */
.llm-chat-msg-box.farm-content :deep(a[href^="/system/"]) {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin: 2px 6px 2px 0;
  padding: 1px 11px;
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: 999px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 13px;
  line-height: 1.7;
  text-decoration: none;
  transition: background-color 0.15s, border-color 0.15s;
}

.llm-chat-msg-box.farm-content :deep(a[href^="/system/"]::after) {
  content: '›';
  font-size: 15px;
  font-weight: 700;
  line-height: 1;
}

.llm-chat-msg-box.farm-content :deep(a[href^="/system/"]:hover) {
  background: var(--el-color-primary-light-8);
  border-color: var(--el-color-primary-light-5);
  text-decoration: none;
}

/* 思考区里的工具结果链接：灰色纯文本，不显示胶囊/箭头，不可点击 */
.llm-chat-msg-box.farm-content :deep(.skc_line_think a.tool-trace-link) {
  display: inline;
  margin: 0;
  padding: 0;
  border: 0;
  border-radius: 0;
  background: transparent;
  color: #999999;
  font-size: 12px;
  line-height: 1.2;
  pointer-events: none;
  text-decoration: none;
}

.llm-chat-msg-box.farm-content :deep(.skc_line_think a.tool-trace-link::after) {
  content: none;
}

.llm-chat-msg-box.farm-content :deep(.skc_line_think a.tool-trace-link:hover) {
  background: transparent;
  border-color: transparent;
  color: #999999;
  text-decoration: none;
}

/* 纯菜单列表：去圆点，胶囊按宽度流式排列 */
.llm-chat-msg-box.farm-content :deep(ul.system-menu-list) {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 8px 0;
  padding-left: 0;
  list-style: none;
}

.llm-chat-msg-box.farm-content :deep(ul.system-menu-list li) {
  margin: 0;
}

.llm-chat-msg-box.farm-content :deep(ul.system-menu-list li a[href^="/system/"]) {
  margin: 0;
}
</style>
<style>
/* Teleport 到 body 的链接打开方式选择条（全局类名，避免 scoped 失效） */
.perf-link-choice {
  position: fixed;
  z-index: 3000;
  width: 230px;
  padding: 10px 12px 8px;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 6px 24px rgba(0, 0, 0, 0.16);
  border: 1px solid var(--el-border-color-lighter);
}

.perf-link-choice .plc-title {
  font-size: 13px;
  color: #606266;
  margin-bottom: 8px;
}

.perf-link-choice .plc-actions {
  display: flex;
  gap: 8px;
  margin-bottom: 6px;
}
</style>
