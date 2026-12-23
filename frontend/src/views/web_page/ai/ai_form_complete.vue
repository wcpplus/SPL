<template>
  <el-popover v-if="isAbleAIRef" class="ai-popover" :visible="visible" placement="bottom" :width="390">
    <div ref="scrollContainerRef" v-html="farmHtmlUtils.sanitizeHtml(aiMsgRef || '')" v-if="props.setFormValueHandle"
      style="padding: 20px;max-height: 200px;overflow: auto; background-color: var(--el-color-success-light-8);border-radius: 10px 10px 0px 0px;">
    </div>
    <el-button type="danger" size="small" style="width: 100%;margin-top: 4px;" @click="stopAiMsg" plain>停止</el-button>
    <template #reference>
      <!-- reference 必须恰好一个子节点（ElOnlyChild）：v-if 按钮 + 游离文本节点曾致两个/零个子节点报错 -->
      <span v-show="props.showButton">
        <el-button style="margin-left: 8px;" :loading="isLoadingAiRef"
          @click="doAiCompleteChooseFunc()" size="small" circle type="success" icon="MagicStick"></el-button>
      </span>
    </template>
  </el-popover>
  <ai_msg ref="aiRef" :is-show-msg="false" :start-handle="aiStartHandle" :end-handle="aiEndHandle">
  </ai_msg>
  <el-dialog v-model="dialogVisibleRef" :title="aiTipInputTitleRef" width="500">
    <template #footer>
      <el-input v-model="aiTipInputRef" style="width: 100%" :autosize="{ minRows: 2, maxRows: 4 }" type="textarea"
        :placeholder="'请录入' + aiTipInputTitleRef" />
      <div class="dialog-footer" style="margin-top: 20px;">
        <el-button type="success" @click="doAiTipInput">立即生成</el-button>
        <el-button @click="dialogVisibleRef = false">取消</el-button>
      </div>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import type { SendMsg } from '@/types/ai/SendMsg';
import { nextTick, ref } from 'vue'
import ai_msg from './ai_msg.vue';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import farmClientUtils from '@/hook/farmClientUtils.ts';
const sysConfig = useSystemConfigStore();
const isAbleAIRef = ref(false);//AI是否可用
const visible = ref(false);
const isLoadingAiRef = ref(false);
const aiRef = ref();
const aiMsgRef = ref('');
const aiTipInputRef = ref('');
const dialogVisibleRef = ref(false);
const aiTipInputTitleRef = ref<string | null>(null);
const scrollContainerRef = ref<HTMLElement | null>(null); // 引用 div 元素

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

const props = defineProps({
  isAbleAiHandle: {
    type: Function,
    required: false,
  },
  showButton: {
    type: Boolean,
    required: false,
    default: true
  },
  setFormValueHandle: {//返回的是text，完成后返回
    type: Function,
    required: false
  },
  setHtmlValueHandle: {//返回的是html，实时返回
    type: Function,
    required: false
  },
  getQuoteHtmlHandle: {
    type: Function,
    required: true
  },
  /**
   *  <!--
  如果tip中包含[input(XXXXX)]则在生成前弹出提示框，由用户录入提示词并在最终生成时替换[input(XXXXX)]，其中XXXXX将作为表单描述，如：[input(业务描述)]
  如果tip中不包含[input(XXXXX)]则直接生成
  使用方法如：:tip="'请返回不超过200字的，用逗号分隔的一组业务标签业务描述为[input(业务描述)]'"
  -->
   */
  tip: {
    type: String,
    required: true
  },
  appKey: {//指令类型
    type: String,
    required: true
  },
});
sysConfig.isAiAble((able: boolean) => {
  //读取AI状态
  if (able) {
    farmClientUtils.postObject('api/current/aiAppState', { key: props.appKey }, (res: object) => {
      isAbleAIRef.value = res as unknown as boolean;
      if (props.isAbleAiHandle) {
        props.isAbleAiHandle(isAbleAIRef.value);
      }
      //console.log(props.appKey + 'AI状态：' + isAbleAIRef.value);
    })
  }
})
const stopAiMsg = () => {
  try {
    aiRef.value.stopTalk();
  } catch (e) {
    console.error(e);
  }
  visible.value = false;
}
/**
 * AI完善表单
 */
const doAiCompleteForm = () => {
  const aiTip = props.tip.replace(/\[input\((.*?)\)\]/, aiTipInputRef.value);
  const msg = {
    userMsg: aiTip,
    materials: [{ text: farmHtmlUtils.getMarkDown(props.getQuoteHtmlHandle()), model: 'TEXT' }],
    commandMode: props.appKey ? props.appKey : 'APP_FORM_COMPLETE',
  } as SendMsg;
  aiRef.value.senMsg(msg, (text: string, html: string) => {
    aiMsgRef.value = (html);
    scrollToBottom(); // 更新内容后立即滚动到底部
    if (props.setHtmlValueHandle) {
      props.setHtmlValueHandle(html);
    }
  });
}
/**
 * 判断完善表单的方式，是否需要提示词录入
 */
const doAiCompleteChooseFunc = () => {
  aiTipInputTitleRef.value = extractInputContent(props.tip);
  if (aiTipInputTitleRef.value) {
    //需要提示词
    dialogVisibleRef.value = true;
  } else {
    //不需要提示词
    doAiCompleteForm();
  }
}

/**
 * 完成提示词，从新提交
 */
const doAiTipInput = () => {
  dialogVisibleRef.value = false;
  doAiCompleteForm();
}

function extractInputContent(inputString: string): string | null {
  const regex = /\[input\((.*?)\)\]/;
  const match = inputString.match(regex);
  if (match && match[1]) {
    return match[1];
  }
  return null;
}


const aiStartHandle = () => {
  isLoadingAiRef.value = true;
  visible.value = true;
  aiMsgRef.value = '...';
}
const aiEndHandle = () => {
  isLoadingAiRef.value = false;
  visible.value = false;
  if (!aiMsgRef.value) {
    aiMsgRef.value = "";
  }
  const backmsg = farmHtmlUtils.removeHtmltags(
    aiMsgRef.value
      .replace(/<div\s+class="think">\s*.*?<\/div>/gs, '')
      .replace(/<span\s+class="skc_line_think">[^]*?<\/span>/gs, '')
  ).trim();

  if (props.setFormValueHandle) {
    props.setFormValueHandle(backmsg.replaceAll('&quot;', "\""));
  }
}
// 滚动到底部的方法
const scrollToBottom = () => {
  nextTick(() => { // 确保 DOM 已更新
    if (scrollContainerRef.value) {
      scrollContainerRef.value.scrollTop = scrollContainerRef.value.scrollHeight; // 设置 scrollTop 为最大值
    }
  });
}
const trigger = () => {
  doAiCompleteChooseFunc();
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
defineExpose({
  trigger,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
