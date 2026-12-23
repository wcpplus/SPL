<template>
  <div class="header" style="display: flex;line-height: 0.6em;">
    <img src="\icon\AI.png" alt="AI Icon" />
    <div style="padding-top: 4px;">
      <span style="font-size: 16px;">{{ aiAppConfig.title ? aiAppConfig.title : '智能知识助手' }} </span><br />
      <span style="font-size: 8px;margin-top: 2px;color: #999999;font-weight: 200;margin-left: 2px;">{{
        aiAppConfig.command ?
          aiAppConfig.command :
          props.appKey }}
      </span>
    </div>
    <el-button v-if="isMobile" @click="gotoHome()" style="margin-left: 8px;" type="primary" plain link round
      size="small">返回首页</el-button>
    <div v-if="props.showHead" style="margin-left: auto;">
      <Web_head_tools></Web_head_tools>
    </div>
    <div v-if="closeHandle" class="right-align">
      <el-button @click="runCloseHandle" plain icon="Close" circle />
    </div>
  </div>
  <div class="content" :style="'height: calc(' + props.winHeight + ' - ' + (isMaxRef ? (isMobile ? 316 : 300) : 210) + 'px);'"
    ref="contentRef" @scroll="handleScroll">
    <div class="message">
      <div v-if="aiAppConfig.command" class="aiapp-box">
        <div><img
            :src="aiAppConfig.imgid ? Farm2Request.getFullPath('api/files/download/' + aiAppConfig.imgid) : '/images/logo.png'" />
        </div>
        <div class="skc-aiapp-msg"> {{ aiAppConfig.note || aiAppConfig.title }}</div>
      </div>
      <div v-if="isShowFunctipRef" class="welcome-area">
        <div class="welcome-avatar">
          <img src="\icon\ai3.png" alt="AI" class="breath-logo" />
        </div>
        <h2 class="welcome-title">{{ currentAiAppInfo?.name || '你好，我是智能助手' }}</h2>
        <p class="welcome-desc">{{ currentAiAppInfo?.note || '基于知识库，为你提供智能问答与内容创作支持' }}</p>

        <!-- 智能应用组件列表 -->
        <div v-if="aiApps.length > 0" class="ai-apps-section">
          <div class="ai-apps-label">选择智能应用</div>
          <div class="ai-apps-grid">
            <div v-for="(app, index) in aiApps" :key="index" class="ai-app-item"
              :class="{ 'active': aiAppConfig.command === app.keyid }" @click="useAiApp(app)">
              <img :src="app.imgSrc" alt="" />
              <span class="ai-app-label">{{ app.name }}</span>
            </div>
          </div>
        </div>
        <!-- 快捷提问建议 -->
        <div class="quick-prompts" v-if="isLogin && quickPrompts && quickPrompts.length > 0">
          <div class="quick-prompts-label">快捷提问建议</div>
          <div class="quick-prompts-grid">
            <div v-for="(item, idx) in quickPrompts" :key="idx" class="quick-prompt-card" @click="msg = item.text">
              <span class="quick-prompt-icon">💡</span>
              <span class="quick-prompt-text">{{ item.text }}</span>
            </div>
          </div>
        </div>
        <div class="welcome-tips">
          <span class="tip-item" style="background-color: #ffffff;border:0px;">支持多轮对话</span>
          <span class="tip-item" style="background-color: #ffffff;border:0px;">可引用知识库</span>
          <span class="tip-item" style="background-color: #ffffff;border:0px;">Ctrl+Enter 发送</span>
        </div>
      </div>
      <ai_msg ref="aiMsgRef" :is-show-msg="true" :start-handle="sendMsgStartHandle" :end-handle="sendMsgEndHandle"
        :scroll-to-bottom="scrollToBottom" :storage-key="chatStorageKey"
        @restored="onConversationRestored"></ai_msg>
    </div>
  </div>
  <div class="footer">
    <div style="padding: 8px;padding-top: 0px;">
      <el-button type="primary" :icon="isMaxRef ? 'ArrowRight' : 'ArrowLeft'" title="改变窗口大小" v-if="props.resizeHandle"
        @click="reSetAiBoxWidth()" circle size="small" />
      <el-button type="danger" icon="Delete" @click="clearTalk()" title="清空记录" circle size="small" />
      <el-button type="warning" @click="aiMsgRef.stopTalk()" v-if="showStopTalkButtonRef" icon="VideoPause"
        title="停止接收消息" circle size="small" />
      <el-button type="success" v-if="isShowInsertButtonRef && props.insertEditorHandle" size="small"
        @click="props.insertEditorHandle(getHtmlMsgs())" round>插入编辑器</el-button>
      <el-popover v-if="props.getTextHandle && props.isShowCurrentKnow" class="box-item" placement="top"
        style="max-width: 300px;" width="380">
        <div style="max-height: 200px;overflow: auto;padding: 4px;color:#999999;">
          <el-icon v-if="farmHtmlUtils.removeHtmltags(selectHtmlContentRef).length <= 0">
            <InfoFilled />
          </el-icon>
          {{ farmHtmlUtils.removeHtmltags(selectHtmlContentRef).length
            > 0 ? '[当前选中内容]:' + farmHtmlUtils.removeHtmltags(selectHtmlContentRef) : '当前知识或编辑器中的内容' }}
        </div>
        <template #reference>
          <!--当前知识-->
          <el-switch
            :title="(!isQuotingDocRef ? ('选中内容' + farmHtmlUtils.removeHtmltags(selectHtmlContentRef).length + '字') : '')"
            v-model="isQuotingDocRef" class="ml-2" width="80"
            :style="'--el-switch-off-color: ' + (selectHtmlContentRef.length > 0 ? '#eaca4a' : '#dcdfe6') + ';float:right;'"
            inline-prompt active-text="当前知识" :inactive-text="selectHtmlContentRef.length > 0 ? '选中内容' : '当前知识'" />
        </template>
      </el-popover>
      <!--全库检索-->
      <Ai_view_search_form :by-know-lib="props.byKnowLib"
        v-if="props.appKey === 'APP_QA_DEFAULT'&&!isMobile" ref="libsSearchFormRef">
      </Ai_view_search_form>
    </div>
    <div class="input-container">
      <input v-if="!isMaxRef" v-model="msg" class="skc-chart-input" placeholder="开始提问" @keyup="handleKeyup" />
      <el-input v-if="isMaxRef" v-model="msg" resize="none" input-style="border:0px;box-shadow:none;height: 120px;"
        type="textarea" placeholder="开始提问" @keyup="handleKeyup" />
      <el-button :type="sendButtonState.type" icon="ChatLineRound" @click="sendMsg()" loading-icon="ChatLineRound"
        :loading="sendButtonState.isLoading" round>{{ sendButtonState.title }}</el-button>
    </div>
    <div style="margin-top: 4px;color: #999999;"> Tip:发送消息组合键&nbsp;&nbsp;Ctrl+Enter&nbsp;&nbsp;
      <div style="float: right;margin-right: 10px;">
        <!--指令收藏-->
        <Ai_prompt_collection :is-show-button="true" :choose-handle="(str: string) => {
          msg = str;
        }"></Ai_prompt_collection>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch, type PropType } from 'vue';
import ai_msg from './ai_msg.vue';
import type { TalkMsg } from '@/types/ai/TalkMsg';
import TurndownService from 'turndown';
import type { SendMsg } from '@/types/ai/SendMsg';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import farmRoutUtils from '@/hook/farmRoutUtils';
import Ai_prompt_collection from './ai_prompt_collection.vue';
import Ai_view_search_form from './components/ai_view_search_form.vue';
import Web_head_tools from '../components/web_head_tools.vue';
import { useDeviceStore } from '@/store/useDeviceStore';
import type { AiflowApp } from '@/views/back_console/aiflow/aiflowapp/utils/aiflowapp';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import farmClientUtils from '@/hook/farmClientUtils';
import { useUserInfoStore } from '@/store/useUserInfoStore';
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const isShowFunctipRef = ref(true)
const libsSearchFormRef = ref();
const userInfo = useUserInfoStore();
const isLogin = computed(() => {
  return userInfo.isLogin;
});
const props = defineProps({
  /**
   * 窗口大小调整回调函数
   * 用于在点击“展开/收起”按钮时，动态调整 AI 助手面板宽度
   * 示例：(width: string) => { panelWidth.value = width }
   */
  resizeHandle: {
    type: Function,
    required: false,
  },

  /**
   * 插入内容到编辑器的回调函数
   * 当用户点击“插入编辑器”按钮时，将当前 AI 对话内容（HTML 格式）传入外部编辑器
   * 示例：(htmlMsgs: TalkMsg[]) => { editor.insertContent(htmlMsgs) }
   */
  insertEditorHandle: {
    type: Function,
    required: false,
  },

  /**
   * 关闭 AI 助手面板的回调函数
   * 点击右上角“关闭”按钮时触发
   * 示例：() => { aiVisible.value = false }
   */
  closeHandle: {
    type: Function,
    required: false,
  },

  /**
   * 获取当前页面/编辑器内容的回调函数（用于知识引用）
   * 当启用“引用当前知识”时，调用此函数获取当前上下文内容，作为 AI 提问的参考材料
   * 示例：() => { return editor.getContent() }
   */
  getTextHandle: {
    type: Function,
    required: false,
  },

  /**
   * 背景知识 ID（用于知识引用）
   * 设置后“引用当前知识”时只传知识 ID，由后台校验权限并组装知识正文+附件解析文本，
   * 不再通过 getTextHandle 推送页面内容（二者同时存在时 knowId 优先）
   */
  knowId: {
    type: String,
    required: false,
  },

  /**
   * 快捷功能键白名单数组
   * 控制哪些快捷按钮显示在顶部（如：校对、翻译、摘要等）
   * 若未设置或为空数组，则显示全部功能按钮
   * 可选值：['CHECK', 'TRANSLATE', 'SUMMARIZE', 'ABSTRACT']
   */
  shortcutsKeys: {
    type: Array as PropType<Array<'CHECK' | 'TRANSLATE' | 'SUMMARIZE' | 'ABSTRACT' | 'REPORT' | 'ANALYSIS'>>,
    required: false,
  },

  /**
   * AI 模型指令键（App Key）
   * 决定使用哪个 AI 模型或指令模式处理当前提问
   * 默认为通用问答模式 'APP_QA_DEFAULT'
   * 其他可能值如：'CREATE_ASSISTANT', 'CODE_REVIEW', 'KNOWLEDGE_EXTRACTION' 等
   */
  appKey: {
    type: String,
    required: false,
    default: 'APP_QA_DEFAULT'
  },

  /**
   * 是否显示“当前知识”切换开关
   * 若为 true，显示“当前知识 / 选中内容”切换按钮，允许用户选择引用范围
   * 若为 false，则始终使用 getTextHandle 提供的内容作为上下文
   */
  isShowCurrentKnow: {
    type: Boolean,
    required: false,
    default: true
  },

  /**
   * 对话区高度基准（默认 '100vh'）
   * 嵌入弹窗/抽屉等受限容器时传入容器高度（如 '86vh'），
   * 替代在外部用 !important 覆盖 .content 高度的做法
   */
  winHeight: {
    type: String,
    required: false,
    default: '100vh'
  },

  /**
   * 是否启用“知识库检索”功能
   * 若为 true，在提问时会附加知识库检索结果作为参考材料
   */
  byKnowLib: {
    type: Boolean,
    required: false,
    default: false
  },

  /**
   * 是否显示头部区域（含标题、AI 图标、工具栏）
   * 若为 true，显示完整头部（常用于独立弹窗或全屏模式）
   * 若为 false，隐藏头部（常用于侧边栏嵌入模式）
   */
  showHead: {
    type: Boolean,
    required: false,
    default: false
  },
  /** 是否把主对话按"登录账号+智能应用"持久化到 localStorage（仅门户抽屉/独立页开启） */
  persistConversation: {
    type: Boolean,
    required: false,
    default: false
  },
});
const aiAppConfig = reactive({
  command: '',//为空时通过外部方法插入
  title: '',
  note: '' as string | undefined,
  imgid: '',
})
const aiMsgRef = ref();
const isShowInsertButtonRef = ref(false);
const contentRef = ref<HTMLElement | null>(null);
const msg = ref('');
const showStopTalkButtonRef = ref(false);
const autoScrollEnabled = ref(true); // 是否启用自动滚动
const isQuotingDocRef = ref(true);//是否引用当前知识
const selectHtmlContentRef = ref('');//当前页面选中内容
const isMaxRef = ref(false);
const hasMessages = ref(false); // 是否已有对话消息
/** 智能应用（含运行时附加的 imgSrc 图标地址，见 onMounted 的 allApp 加载） */
type AiflowAppWithImg = AiflowApp & { imgSrc?: string };
const aiApps = reactive([]) as Array<AiflowAppWithImg>;
const currentAiAppInfo = computed(() => {
  const appKey = aiAppConfig.command || props.appKey;
  return aiApps.find(app => app.keyid === appKey);
});
/** 未登录不持久化（避免共享浏览器串账号）；切换应用时 key 变化，ai_msg 自动存取各自对话 */
const chatStorageKey = computed(() => {
  if (!props.persistConversation || !userInfo.user.loginname) {
    return '';
  }
  const appKey = aiAppConfig.command || props.appKey || 'DEFAULT';
  return `AI_CHAT_V1:${userInfo.user.loginname}:${appKey}`;
});
const onConversationRestored = (count: number) => {
  if (count > 0) {
    hasMessages.value = true;
    isShowFunctipRef.value = false;
  }
};

// 快捷提问建议（从数据字典 aiAppConfig.command+'_TIPS' 加载）
const quickPrompts = reactive<{ text: string }[]>([]);

watch(isQuotingDocRef, (newVal) => {
  if (newVal) {
    selectHtmlContentRef.value = '';
  }
});


//------------------------------------------------------------------------------------------------
const gotoHome = () => {
  farmRoutUtils.goToHome();
}

const runCloseHandle = () => {
  if (props.closeHandle) {
    props.closeHandle();
  }
}
/** 手动清空：只删除当前账号+当前应用的本地对话，保留当前应用选择 */
const clearTalk = () => {
  aiMsgRef.value?.stopTalk();
  isShowFunctipRef.value = true;
  hasMessages.value = false; // 清空消息后重新显示欢迎区
  aiMsgRef.value?.clearMsg();
};

/** 宿主 appKey 变化：属于切换应用，不删除本地对话；持久化开启时由 ai_msg 的 storageKey watch 载入新应用记录 */
const resetForHostAppChange = () => {
  aiMsgRef.value?.stopTalk();
  aiAppConfig.command = '';
  aiAppConfig.title = '';
  aiAppConfig.note = undefined;
  hasMessages.value = false;
  isShowFunctipRef.value = true;
  if (!props.persistConversation) {
    aiMsgRef.value?.clearMsg(false);
  }
};

/**
 *发送消息到AI模型
 * @param instruction 提示词
 * @param appkek 指定模型指令
 */
const doKnowTalk = (instruction: string, appkek?: string) => {
  if (!selectHtmlContentRef.value) {
    //页面没有选中内容就引用当前知识
    isQuotingDocRef.value = true;
  }
  msg.value = instruction;
  sendMsg(appkek);
}


/**
 * 移除 AI 消息中的思考过程与系统标记内容
 *  - div.think：模型思考块（<think> 标签转换而来）
 *  - h3.skc_think："推荐知识："等系统标题
 *  - span.skc_line_think：系统消息行（推荐知识链接、工具调用信息等）
 * 用 DOM 解析而非正则，避免嵌套标签（如 skc_line_think 内嵌 skc_think）导致截断错误
 */
const stripThinkAndSysMarks = (html: string): string => {
  const doc = new DOMParser().parseFromString(html, 'text/html');
  doc.querySelectorAll('.think, .skc_think, .skc_line_think').forEach((el) => el.remove());
  return doc.body.innerHTML;
}

/**
 * 获得所有对话消息（供"插入编辑器"使用，已剔除思考/系统标记内容）
 */
const getHtmlMsgs = (): TalkMsg[] => {
  const msgs: TalkMsg[] = aiMsgRef.value.getHtmls();
  return msgs.map((m) => ({ ...m, msg: stripThinkAndSysMarks(m.msg) }));
}

const reSetAiBoxWidth = () => {
  if (!isMaxRef.value) {
    props.resizeHandle!('650px');
  } else {
    props.resizeHandle!('400px');
  }
  updateWidth();
}

const sendButtonState = reactive({
  isLoading: false,
  title: '发送',
  type: 'primary'
});

/**
 * 消息接收中。。
 */
const sendMsgStartHandle = () => {
  autoScrollEnabled.value = true; // 发送新消息时重新启用自动滚动
  hasMessages.value = true; // 标记已有消息，隐藏欢迎区
  Object.assign(sendButtonState, {
    isLoading: true,
    title: '接收中...',
    type: 'info'
  })
  showStopTalkButtonRef.value = true;
  isShowInsertButtonRef.value = false;
  isShowFunctipRef.value = false;
  msg.value = '';
}
/**
 * 消息接收完毕
 */
const sendMsgEndHandle = () => {
  Object.assign(sendButtonState, {
    isLoading: false,
    title: '发送',
    type: 'primary'
  })
  showStopTalkButtonRef.value = false;
  if (getHtmlMsgs().length >= 2) {
    isShowInsertButtonRef.value = true;
  } else {
    isShowInsertButtonRef.value = false;
  }
}

const handleKeyup = (event: KeyboardEvent) => {
  // 检测是否按下了 Ctrl+enter
  if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
    event.preventDefault(); // 阻止浏览器默认的行为 [ty-reference](14)
    sendMsg(); // 调用发送消息的方法
  }
};

/**因为太容易触发拷贝事件，会导致知识内容无法传入上下文，所以暂时屏蔽该功能
 * 响应当前页面的拷贝事件（拷贝内容将作为模型引用知识）
 */
// farmHtmlUtils.pageHtmSelectedHandle(document, (html: string) => {
//   if (html && farmHtmlUtils.removeHtmltags(html).trim()) {
//     selectHtmlContentRef.value = html;
//     isQuotingDocRef.value = false;
//   }
// });
/**
 * 发送消息到大模型
 */
const sendMsg = (appkey?: string) => {
  if (!sendButtonState.isLoading && msg.value) {
    //引用当前知识的材料：优先按知识ID引用（后台组装正文+附件文本），否则推送页面文本
    const docMaterials: SendMsg['materials'] = [];
    if (props.knowId && isQuotingDocRef.value) {
      docMaterials.push({ id: props.knowId, model: "KNOWCONTENT" });
    } else {
      let knowText = '';
      if (props.getTextHandle && isQuotingDocRef.value) {
        //从正文拿参考知识
        knowText = props.getTextHandle!()
      }
      if (!isQuotingDocRef.value && props.getTextHandle) {
        //从拷贝区域拿参考知识
        knowText = selectHtmlContentRef.value;
      }
      const turndownService = new TurndownService();
      if (knowText) {
        knowText = (turndownService.turndown(knowText));
      }
      docMaterials.push({ text: knowText, model: "TEXT" });
    }
    //获取手动引用的知识
    const quoteMaterials = libsSearchFormRef.value ? libsSearchFormRef.value.getMaterials() : [];
    const appConfig = libsSearchFormRef.value ? (libsSearchFormRef.value.getConfig() as { kmUsed: boolean, kmModel: string, kmParas: string }) : {};
    const sendMsg = {
      userMsg: msg.value,
      materials: [...docMaterials, ...quoteMaterials],
      config: appConfig,
      commandMode: aiAppConfig.command ? aiAppConfig.command : (props.appKey ? props.appKey : appkey),
    } as SendMsg;
    aiMsgRef.value.senMsg(sendMsg);
  }
}
/**
 * 发送消息到大模型（外部传入完整 SendMsg 时使用，如 ai_min_page 的路参数提问）
 */
const sendMsgByMsg = (msg: SendMsg) => {
  if (!msg.config) {
    // 未指定检索配置时：有检索表单（APP_QA_DEFAULT 且非移动端）取表单配置，
    // 否则用后端默认口径（kmUsed=true，与 FarmAiAppRunnerImpl.loadContext 的缺省行为一致）。
    // 注意：不可无条件调用 libsSearchFormRef.value.getConfig()——移动端不渲染该表单，会为 null（NPE）。
    msg.config = libsSearchFormRef.value
      ? libsSearchFormRef.value.getConfig()
      : { kmUsed: true };
  }
  aiMsgRef.value.senMsg(msg);
}
/**
 * 获得当前会话key
 */
const getTalkHtml = () => {
  return aiMsgRef.value.getHtmls() as TalkMsg[];
}

const scrollToBottom = () => {
  if (!autoScrollEnabled.value) return;
  nextTick(() => {
    if (contentRef.value) {
      contentRef.value.scrollTop = contentRef.value.scrollHeight;
    } else {
      console.warn('Content element is not available.');
    }
  });
};

/**
 * 处理滚动事件，检测用户是否向上滚动
 */
const handleScroll = () => {
  if (!contentRef.value) return;
  const { scrollTop, scrollHeight, clientHeight } = contentRef.value;
  // 判断是否滚动到底部（允许20px误差）
  const isAtBottom = scrollHeight - scrollTop - clientHeight < 20;
  autoScrollEnabled.value = isAtBottom;
};
const setMsg = (msg_str: string) => {
  msg.value = msg_str;
}

const updateWidth = () => {
  nextTick(() => {
    if (contentRef.value) {
      isMaxRef.value = contentRef.value.offsetWidth > 450;
    }
    if (props.showHead) {
      isMaxRef.value = true;
    }
  });
};

const useAiApp = (app: AiflowApp) => {
  // 切换应用不再清空消息：ai_msg 按新的 storageKey 载入该应用自己的历史；同一应用保持现场
  aiAppConfig.command = app.keyid!;
  aiAppConfig.title = app.name!;
  aiAppConfig.note = app.note;
  aiAppConfig.imgid = app.imgid!;
  isShowFunctipRef.value = false; // 隐藏欢迎区，展示应用提示
}
//------------------------------------------------------------------------------------------------

const loadAppTips = () => {
  if (userInfo.isLogin) {
    // 加载快捷提问建议（从数据字典 aiAppConfig.command+_TIPS）
    farmClientUtils.postList('api/dictype/dicTypes', { id: props.appKey + '_TIPS' }, (list: []) => {
      const items = (list as Array<{ name: string }>).map(item => ({ text: item.name }));
      quickPrompts.length = 0;
      Object.assign(quickPrompts, items);
    });
  }
}

// 加载智能应用列表
const loadAiApps = () => {
  farmClientUtils.postList('api/aiAppRunner/allApp', { aiFlowAppKey: props.appKey }, (list: []) => {
    const apps = (list as AiflowApp[]).map(app => ({
      ...app,
      imgSrc: app.imgid
        ? Farm2Request.getFullPath('api/files/download/' + app.imgid)
        : '/icon/template.png',
    }));
    aiApps.length = 0;
    Object.assign(aiApps, apps);
  });
}

// 侧栏关闭后组件保持存活：再次打开时若智能应用已切换（appKey 变化），则重置会话并按新应用重新初始化；
// 相同应用重开时 appKey 不变，本 watch 不触发，会话现场原样保留
watch(() => props.appKey, (newKey, oldKey) => {
  if (newKey && newKey !== oldKey) {
    resetForHostAppChange();
    msg.value = '';//清空旧应用的输入草稿，避免误发给新应用
    loadAppTips();
    loadAiApps();
  }
});

/** 抽屉重开时刷新应用列表与快捷提问建议（组件保持存活，onMounted 不会再触发） */
const refreshAppData = () => {
  loadAppTips();
  loadAiApps();
}

onMounted(() => {
  //加载提示词
  loadAppTips();
  // 初始化时获取宽度
  updateWidth();
  // 加载智能应用列表
  loadAiApps();


});


defineExpose({ sendMsgByMsg, getTalkHtml, setMsg, useAiApp, doKnowTalk, updateWidth, refreshAppData })


</script>

<style scoped>
.aiapp-box {
  word-wrap: break-word;
  margin-left: 20px;
  margin-right: 20px;
  display: flex;
  margin-top: 20px;

  img {
    width: 42px;
    height: 42px;
    border-radius: 10px;
    margin-right: 10px;
    margin-top: 4px;
    background-color: #ffffff;
  }

  .skc-aiapp-msg {
    background-color: #f8f8f9;
    border-radius: 8px 16px 16px 8px;
    margin-right: 10px;
    flex: 1;
    padding: 20px;
  }
}

/* 全局样式 */
.header {
  padding: 20px;
  font-size: 18px;
  display: flex;
  align-items: center;
  color: #555555;
  font-weight: 700;

  .right-align {
    margin-left: auto;
  }
}

.header img {
  height: 32px;
  width: 32px;
  margin-right: 20px;
}

.content {
  border-radius: 1em;
  background-color: #ffffff;
  margin: 20px;
  margin-bottom: 0px;
  margin-top: 0px;
  overflow: auto;
}

.content .message {
  color: #999999;
  font-size: 14px;
}

.content ul {
  margin-left: -10px;
  line-height: 3em;
  padding-top: 20px;
}

.footer {
  font-size: 12px;
  padding: 20px;
  padding-bottom: 10px;
}

.input-container {
  display: flex;
  align-items: center;
  background-color: #ffffff;
  border: 1px solid #dddddd;
  border-radius: 8px 22px 22px 8px;
  padding: 10px;
}

.skc-chart-input {
  border: none !important;
  outline: none !important;
  resize: none;
  color: #555555;
  width: 100%;
}

.skc-chart-input:focus {
  border-color: transparent !important;
}

/* ===== 欢迎引导区 ===== */
.welcome-area {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 36px 16px 24px;
  text-align: center;
  overflow: hidden;
  min-width: 0;
}

.welcome-avatar {
  position: relative;
  width: 72px;
  height: 72px;
  margin-bottom: 16px;
}

.welcome-avatar img {
  width: 72px;
  height: 72px;
  border-radius: 20px;
  padding: 12px;
  box-sizing: border-box;
}

.breath-logo {
  animation: breath 3s ease-in-out infinite;
}

@keyframes breath {
  0% {
    opacity: 0.5;
    filter: drop-shadow(0 0 8px rgba(42, 90, 173, 0.2));
  }

  50% {
    opacity: 1;
    filter: drop-shadow(0 0 28px rgba(42, 90, 173, 0.5));
  }

  100% {
    opacity: 0.5;
    filter: drop-shadow(0 0 8px rgba(42, 90, 173, 0.2));
  }
}

.welcome-title {
  font-size: 18px;
  font-weight: 700;
  color: #1a2f5e;
  margin: 0 0 8px;
}

.welcome-desc {
  font-size: 13px;
  color: #8a9ab5;
  margin: 0 0 24px;
  line-height: 1.6;
  max-width: 100%;
  word-break: break-all;
}

/* ===== 快捷提问建议 ===== */
.quick-prompts {
  width: 100%;
  max-width: 100%;
  margin-bottom: 20px;
}

.quick-prompts-label {
  font-size: 11px;
  color: #a0aec0;
  text-align: left;
  margin-bottom: 10px;
  letter-spacing: 0.5px;
  text-transform: uppercase;
}

.quick-prompt-empty {
  font-size: 12px;
  color: #8a9ab5;
  padding: 12px 16px;
  background: #F4F6F9;
  border: 1px dashed #c0ccda;
  border-radius: 10px;
  text-align: center;
  line-height: 1.6;
}

.quick-prompt-empty b {
  color: #2a5aad;
}

.quick-prompts-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.quick-prompt-card {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  background: #F4F6F9;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.2s ease;
  text-align: left;
  overflow: hidden;
  min-width: 0;
}

.quick-prompt-card:hover {
  background: #eef4ff;
  border-color: #2a5aad;
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(42, 90, 173, 0.12);
}

.quick-prompt-icon {
  font-size: 16px;
  flex-shrink: 0;
}

.quick-prompt-text {
  font-size: 12px;
  color: #4a5568;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ===== 智能应用组件列表 ===== */
.ai-apps-section {
  width: 100%;
  max-width: 100%;
  margin-bottom: 20px;
}

.ai-apps-label {
  font-size: 11px;
  color: #a0aec0;
  text-align: left;
  margin-bottom: 10px;
  letter-spacing: 0.5px;
  text-transform: uppercase;
}

.ai-apps-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
}

.ai-app-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  background: #F4F6F9;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  padding: 10px 8px;
  cursor: pointer;
  transition: all 0.2s ease;
  gap: 6px;
}

.ai-app-item:hover {
  background: #eef4ff;
  border-color: #2a5aad;
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgba(42, 90, 173, 0.12);
}

.ai-app-item.active {
  background: #eef4ff;
  border-color: #2a5aad;
  box-shadow: 0 0 0 2px rgba(42, 90, 173, 0.2);
}

.ai-app-item img {
  width: 28px;
  height: 28px;
  object-fit: contain;
}

.ai-app-label {
  font-size: 11px;
  color: #4a5568;
  text-align: center;
  line-height: 1.3;
  word-break: break-all;
}

.welcome-tips {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  justify-content: center;
  max-width: 100%;
}

.tip-item {
  font-size: 11px;
  color: #8a9ab5;
  background: #F4F6F9;
  border: 1px solid #e2e8f0;
  border-radius: 20px;
  padding: 4px 10px;
  white-space: nowrap;
}
</style>
