<template>
  <div class="common-layout" style="height: 100%;">
    <el-container v-loading="loadingFlag">
      <el-aside width="250px" v-show="!maxFullRef">
        <!--logo（窗口模式下隐藏页面级导航条）-->
        <div class="skc-theme-headbox " v-if="!props.winModel"
          style="display: flex; justify-content: space-between; align-items: center;padding-bottom:8px ; background-color: #f4f4f5;">
          <div>
            <mini_logo :height="32" :font-size="16"></mini_logo>
          </div>
          <div style="margin-left: auto;height: 43px;padding-right: 8px;padding-top: 3px; ">
            <web_head :is-hiden-creat="true"></web_head>
          </div>
        </div>
        <div class="farm-know-title-box">
          <el-tabs v-model="tabsNameRef" class="demo-tabs">
            <el-tab-pane label="创作" name="buttons">
              <div class="skc_tab_content">
                <h1>提示：</h1>
                <ul style="margin-left: -20px;line-height: 2em;">
                  <li v-for="sbutton, index in shortButtons" :key="index">
                    {{ sbutton.tip }}<br v-if="sbutton.tip" />
                    <el-button v-if="sbutton.title" :type="sbutton.type ? sbutton.type : 'primary'" size="small" plain
                      round :icon="sbutton.icon" @click="sbutton.func">{{
                        sbutton.title }}</el-button>
                  </li>
                </ul>
              </div>
            </el-tab-pane>
            <el-tab-pane label="目录" name="menus">
              <div class="skc_tab_content" style="font-size: 14px;color:#999999;">
                <div v-if="htmlTitles.length <= 0">
                  <ul style="margin-left: -20px;line-height: 2em;">
                    <li>
                      请通过H1创建目录格式</li>
                  </ul>
                </div>
                <div :class="'link leve' + node.level" v-for="node in htmlTitles" :key="node.index"
                  @click="scrollIntoVDom(node.index)">
                  {{ node.title }}
                </div>
              </div>
            </el-tab-pane>
          </el-tabs>
        </div>
        <div style="font-size: 12px;color: #aaaaaa;padding-left: 10px;padding-top: 8px;">
          当前字数：{{ chartLenght }}
          <div v-if="props.knowid" style="width: 100%; display: flex; align-items: center;">
            <span style="color: var(--el-color-danger); white-space: nowrap;">编辑知识：</span>
            <span style="
      display: inline-block;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
      flex: 1;
      min-width: 0;
    ">{{ know.title }}</span>
          </div>
        </div>
        <div class="farm-full-button-box" v-if="!props.knowid">
          <el-button type="info" round plain @click="goBackPage">返回</el-button>
        </div>
        <div class="farm-full-button-box" v-if="props.knowid">
          <el-button type="info" round plain @click="goBackPage">{{ props.winModel ? '返回' : '返回知识' }}</el-button>
        </div>
        <div class="farm-full-button-box">
          <el-button type="success" @click="openSubmitForm()" round plain>提交知识</el-button>
        </div>
      </el-aside>
      <el-container>
        <el-main style="border-left: 1px solid #f4f4f5;border-right: 1px solid #dddddd;position: relative;">
          <div class="common-layout" style="height: 100%;background-color: #ffffff;margin: auto;overflow: hidden;">
            <el-container>
              <el-main>
                <tiptap_editor :save-able="true" :app-id="props.knowid ? props.knowid : 'NONE'"
                  :max-handle="editorMaxHandle"
                  :button-keys="['BOLD', 'ITALIC', 'STRIKE', 'FORMAT_PAINT', 'GRAPH', 'BLOCKQUOTE', 'H1', 'HR', 'TABLE', 'CODE', 'MATH', 'LIST', 'LINK', 'IMGS', 'VEDIO', 'AUDIO', 'FILE', 'WEB']"
                  app-key="KNOW" :set-short-buttons="setShortButtons" ref="editorRef"></tiptap_editor>
              </el-main>
            </el-container>
          </div>
          <!--AI侧边栏开关按钮-->
          <div class="ai-toggle-btn" :class="{ 'ai-toggle-active': showSideRef }"
            :title="showSideRef ? '关闭知识助手' : '打开知识助手'" @click="toggleAiSide" v-show="winWidth > 1200 && !maxFullRef">
            <el-icon v-if="!showSideRef">
              <DArrowLeft />
            </el-icon>
            <el-icon v-else>
              <DArrowRight />
            </el-icon>
            <span class="ai-toggle-label">知识助手</span>
          </div>
        </el-main>
      </el-container>
      <el-aside v-show="!maxFullRef && showSideRef && (winWidth > 1200)" :width="aiWidthRef"
        style="font-size: 32px;background-color: var(--el-farms-win-bg-color);">
        <!--ai侧边栏-->
        <ai_view v-if="isAbleAIRef" :shortcuts-keys="['CHECK', 'TRANSLATE', 'SUMMARIZE', 'ABSTRACT']"
          :get-text-handle="getTextHandle" :resize-handle="resizeAiBoxWidth" :insert-editor-handle="insertEditorHandle"
          :win-height="winModel ? '86vh' : '100vh'" :app-key="aiAppkey"></ai_view>
        <!--知识检索-侧边栏-->
        <search_min_box :creat-know-able="false" link-func-title="插入编辑器" :link-func-handle="insertLinkHandle"
          v-if="!isAbleAIRef">
        </search_min_box>
      </el-aside>
    </el-container>
  </div>
  <submit_form :html="html" ref="submitFormRef" :error-handle="submitError"
    :submit-handle="props.winModel ? submitWinHandle : undefined"></submit_form>
</template>
<script setup lang="ts">
import web_head from '../components/web_head_tools.vue';
import search_min_box from '../search/search_box/search_min_box.vue';
import ai_view from '../ai/ai_view.vue'
import mini_logo from '../know/components/mini_logo.vue';
import tiptap_editor from '../editor/tiptap_editor.vue';
import submit_form from '../know/components/submit_form.vue';
import farmHtmlUtils from '@/hook/farmHtmlUtils.ts'
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import type { HtmlTitle } from "@/types/knows/HtmlTitle";
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { Know } from '@/types/knows/Know';
import farmRoutUtils from '@/hook/farmRoutUtils';
import type { TalkMsg } from '@/types/ai/TalkMsg';
import { useRoute, useRouter } from 'vue-router';
import type { ShortButton } from './types/shortButton'
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import farmKnowCreatFormInfoUtils from '@/hook/farmKnowCreatFormInfoUtils';
import { notifyKnowChanged } from '@/hook/useKnowChange';
import farmConfig from '@/hook/farmConfig';
import farmClientUtils from '@/hook/farmClientUtils.ts';
const sysConfig = useSystemConfigStore();
const tabsNameRef = ref('buttons');
const aiAppkey = "APP_WORK_KNOW";
const maxFullRef = ref(false);
const isAbleAIRef = ref(false);
const showSideRef = ref(true); // 用户手动控制AI侧边栏显隐

const toggleAiSide = () => {
  showSideRef.value = !showSideRef.value;
}
const shortButtons: Array<ShortButton> = reactive([]);
const defaultButtons: Array<ShortButton> = [
  {
    tip: '设置H1\H2\H3创建目录...'
  }, {
    tip: 'Ctrl+Enter为换行，Enter为换段落'
  }, {
    tip: '可以插入图片视频等', title: '添加视频', icon: 'VideoPlay', func: () => {
      callButton('video')
    }
  }, {
    tip: '插入附件并在浏览时访问', title: '添加附件', icon: 'Paperclip', func: () => {
      callButton('file')
    }
  }, {
    tip: '下载网页到知识库中', title: '下载网页', icon: 'Eleme', func: () => {
      callButton('web')
    }
  }
];
const winWidth = ref(window.innerWidth);

sysConfig.isAiAble((able: boolean) => {
  //读取AI状态
  if (able) {
    farmClientUtils.postObject('api/current/aiAppState', { key: aiAppkey }, (res: object) => {
      isAbleAIRef.value = res as unknown as boolean;
      //console.log(aiAppkey + 'AI状态：' + isAbleAIRef.value);
    })
  }
})
const setShortButtons = (buttons: Array<ShortButton>) => {
  shortButtons.length = 0;
  if (buttons && buttons.length > 0) {
    Object.assign(shortButtons, buttons);
    shortButtons.push({
      tip: '返回默认按钮',
      title: '返回',
      func: () => {
        setShortButtons([]);
      }, icon: 'Back', type: 'info'
    });
  } else {
    Object.assign(shortButtons, defaultButtons);
  }
}

const props = defineProps({
  knowid: {
    type: String,
    required: false
  },
  versionid: {
    type: String,
    required: false
  },
  winModel: {//窗口模式（know_creat_win 弹窗内嵌）：隐藏页面导航、返回和提交成功均走关窗
    type: Boolean,
    required: false,
    default: false
  },
  closeHandle: {//窗口模式下的关窗回调
    type: Function,
    required: false
  },
  submitHandle: {//窗口模式下提交成功的回调（区别于用户取消关窗）
    type: Function,
    required: false
  }
});
const aiWidthRef = ref('400px');
const loadingFlag = ref(false);//加载中遮罩
const chartLenght = ref(0);
const html = ref('');
const editorRef = ref();
const submitFormRef = ref();
const htmlTitles: Array<HtmlTitle> = reactive([]);
const know = reactive({ text: '', title: '', author: '', pubtime: '' }) as Know;
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const router = useRouter();
const goBackPage = () => {
  // 窗口模式：返回即关窗
  if (props.winModel && props.closeHandle) {
    props.closeHandle();
    return;
  }
  // 如果是从其他页面进来的（有历史），就返回
  // 否则跳首页
  if (window.history.state?.back) {
    router.back();
  } else {
    farmRoutUtils.goToHome();
  }
}

// 窗口模式：提交成功后提示并关窗（页面模式默认由 submit_form 跳 /knowview）
const submitWinHandle = () => {
  notice.bySuccess(props.knowid ? '知识更新成功' : '知识创建成功');
  notifyKnowChanged();//通知知识库抽屉等列表自动刷新
  if (props.submitHandle) {
    props.submitHandle();//提交成功回调（如预览抽屉连锁关闭）
  }
  if (props.closeHandle) {
    props.closeHandle();
  }
}


const editorMaxHandle = () => {
  if (maxFullRef.value) {
    maxFullRef.value = false;
  } else {
    maxFullRef.value = true;
  }
}

const openSubmitForm = () => {
  html.value = editorRef.value.getHtml();
  submitFormRef.value.openWin();
}
const submitError = (msg: string) => {

  editorRef.value.save(msg + "当前内容已保存为草稿");

  return msg;
}

/**
 * 获得编辑器中的内容
 */
const getTextHandle = () => {
  return editorRef.value.getHtml();
}

/**
 * 插入html到编辑器中
 */
const insertEditorHandle = (html: TalkMsg[]) => {
  editorRef.value.insertHtml(html[html.length - 1].msg);
}
/**
 * 插入超链接到编辑器中
 */
const insertLinkHandle = (title: string, knowid: string, img?: string) => {
  editorRef.value.insertLink(title, knowid, img);
}


const resizeAiBoxWidth = (width: string) => {
  aiWidthRef.value = width;
}

/**
 * 生成知识目录
 */
const loadHtml = () => {
  if (editorRef.value) {
    html.value = editorRef.value.getHtml();
    htmlTitles.length = 0;
    Object.assign(htmlTitles, farmHtmlUtils.getTitles(html.value));
    chartLenght.value = farmHtmlUtils.removeHtmltags(html.value).length;
    setTimeout(loadHtml, 2000);
  }
}
const callButton = (button: string) => {
  editorRef.value.callButton(button);
}
/**
 * 滚动到指定位置
 * @param index
 */
const scrollIntoVDom = (index: number) => {
  editorRef.value.scrollIntoVDom(index);
}

/**
 * 加载当前知识(在修改知识时)
 * @param index
 */
const loadKnowByEdit = (knowid: string) => {
  farm2Request.submit('api/wknow/eview', RequestTypeEnum.post, loadingFlag, { id: knowid, versionid: props.versionid }).then((response: DataResponse) => {
    const rknow = (response.data as Know);
    Object.assign(know, rknow);
    if (editorRef.value) {
      editorRef.value.setHtml(farm2Request.initBasePathToHtml(know.text!));
    }
    if (submitFormRef.value) {
      submitFormRef.value.setKnow(know);
    }
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}
onMounted(() => {
  setTimeout(loadHtml, 2000);
  Object.assign(shortButtons, defaultButtons);
  if (props.knowid) {
    loadKnowByEdit(props.knowid);
  }

  {//加载参数中的初始化html
    const route = useRoute();
    if (route.query.initHtml) {
      editorRef.value.setHtml(route.query.initHtml);
    } else {
      //加载sessionStorage中缓存的初始化html（如从任务转知识时带入的内容）
      const initHtml = farmKnowCreatFormInfoUtils.getCreatInitHtml();
      if (initHtml) {
        farmKnowCreatFormInfoUtils.clearCreatInitHtml();
        editorRef.value.setHtml(initHtml);
      }
    }
  }
  {
    submitFormRef.value.setKnow(farmKnowCreatFormInfoUtils.getCreatFormInfoByKnow());
  }
  farmConfig.loadPara('farm2.config.system.editor.ai.open', (val) => {
    showSideRef.value = val as boolean;
  });

  window.addEventListener('resize', () => { winWidth.value = window.innerWidth; });
});

onBeforeUnmount(() => {
  window.removeEventListener('resize', () => { winWidth.value = window.innerWidth; });
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */

.farm-full-button-box {
  margin: 20px;
}

.farm-full-button-box button {
  width: 100%;
}

.farm-know-title-box {
  color: #666666;
  padding: 10px;
  padding-top: 0px;
  max-height: calc(100vh - 244px);
  border-right: 1px double #f4f4f5;

  H1 {
    font-size: 18px;
    font-weight: 700;
  }

  .title {
    font-size: 16px;
    font-weight: 700;
    margin-bottom: 10px;
  }

  .leve1 {
    font-size: 14px;
    font-weight: 700;
    margin: 16px 0px 16px 0px;
  }

  .leve2 {
    font-size: 14px;
    margin-left: 1em;
    margin: 16px 0px 16px 2px;
  }

  .leve3 {
    font-size: 14px;
    margin-left: 2em;
    color: #aaaaaa;
    margin: 8px 0px 8px 8px;
  }

  .link:hover {
    cursor: pointer;
    color: #f3616d;
  }
}

.skc_tab_content {
  font-size: 14px;
  color: #999999;
  padding: 10px;
  overflow: auto;
}

.ai-toggle-btn {
  position: absolute;
  right: 0;
  top: 50%;
  transform: translateY(-50%);
  z-index: 10;
  display: flex;
  align-items: center;
  gap: 5px;
  padding: 20px 9px;
  border-radius: 8px 0 0 8px;
  background: var(--el-skc-theme-h-color);
  color: #fff;
  border: 1px solid var(--el-color-primary);
  border-right: none;
  cursor: pointer;
  writing-mode: vertical-lr;
  transition: all 0.3s ease;
  box-shadow: -2px 0 10px rgba(64, 158, 255, 0.3);
  user-select: none;
  font-size: 14px;
}

.ai-toggle-btn .ai-toggle-label {
  font-size: 13px;
  letter-spacing: 2px;
}

.ai-toggle-btn:hover {
  background: #66b1ff;
  border-color: #66b1ff;
  box-shadow: -3px 0 12px rgba(64, 158, 255, 0.4);
}

.ai-toggle-btn.ai-toggle-active {
  background: #f0f2f5;
  color: #909399;
  border-color: #dcdfe6;
  box-shadow: -1px 0 6px rgba(0, 0, 0, 0.06);
}

.ai-toggle-btn.ai-toggle-active:hover {
  background: #e8e9ec;
  color: #606266;
  border-color: #c0c4cc;
  box-shadow: -2px 0 8px rgba(0, 0, 0, 0.1);
}
</style>
