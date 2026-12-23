<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">模型接口测试</div>
    <div style="padding: 20px;font-size: 14px;color:#777777;">
      <b> {{ clientTitleRef }}</b><span style="color:chocolate;margin-left: 20px;">(名称)</span><br />
      {{ clientIdRef }}<span style="color:chocolate;margin-left: 20px;">(客户端ID)</span><br />
      {{ clientModelkeyRef }}<span style="color:chocolate;margin-left: 20px;">(模型)</span><br />
      {{ clientImplclassRef }}<span style="color:chocolate;margin-left: 20px;">(实现类)</span><br />
      <el-input v-model="chatMsgRef" style="margin-top: 8px;margin-bottom: 6px;" :disabled="formCtrl.sendding" @keydown.enter="sendMsg"
        placeholder="请输入提示词..." class="input-with-select">
        <template #append>
          <el-button @click="sendMsg" icon="ChatRound" />
        </template>
      </el-input>
      <!--预置提示词：点击填入输入框-->
      <div style="margin-top: 0px;margin-bottom: 6px;">
        <el-check-tag v-for="word in presetWords" :key="word" :checked="chatMsgRef === word"
          :disabled="formCtrl.sendding" @click="chatMsgRef = word"
          style="margin-right: 6px;margin-bottom: 4px;">{{ word }}</el-check-tag>
      </div>
      <el-form-item label="附件:" style="" prop="fileId">
        <el-popover class="box-item" title="上传文件" placement="left" width="328" v-if="!formCtrl.fileId">
          <div style="padding-top: 10px;text-align: center;margin: auto;">
            <file_upload_box :show-search-box="false" :multiple="false" model="FILE" :success-handle="(data: any) => {
              formCtrl.fileId = data.data.id;
            }" :error-handle="(data: any) => {
              notice.byError(data.message);
            }"></File_upload_box>
          </div>
          <template #reference>
            <el-button style="width: 40%;" type="success" size="small" round>上传文件</el-button>
          </template>
        </el-popover><el-button v-if="formCtrl.fileId" size="small" type="danger" @click="formCtrl.fileId = ''"
          round>删除文件: {{
            formCtrl.fileId }}</el-button>
      </el-form-item>
      <div v-if="formCtrl.sendding">
        <el-progress :percentage="100" status="warning" :indeterminate="true" :duration="1" />
        发送中...
        <el-button type="danger" size="small" round @click="stopTalk">停止生成</el-button>
      </div>
      <div v-if="!formCtrl.sendding">
        <ol style="font-size: 14px;color:#999999;">
          <li>请录入提示词</li>
          <li>点击发送</li>
          <li>等待返回消息</li>
        </ol>
      </div>
    </div>
    <div style="padding: 20px;padding-top: 0px; word-break: break-all;color:darkgreen;font-size: 14px;"
      v-html="farmHtmlUtils.sanitizeHtml(curentMsg.html || '')">
    </div>
  </el-drawer>
</template>
<script setup lang="ts">
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import Farm2SseClient from '@/service/remoteRequests/Farm2SseClient';
import type { DataResponse } from '@/types/commons/DataResponse';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { onUnmounted, reactive, ref } from 'vue';
import notice from '@/components/msg/FarmNotice';
import { marked } from 'marked';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import File_upload_box from '@/views/system/resourcefile/components/file_upload_box.vue';
const chatMsgRef = ref('你是谁');
//预置提示词（点击填入输入框）
const presetWords = ['你好', '你是谁', '解释图片', '提取文字'];
const clientTitleRef = ref('');
const clientIdRef = ref('');
const clientModelkeyRef = ref('');//回显：加载的模型modelkey
const clientImplclassRef = ref('');//回显：加载的客户端实现类
const curentMsg = reactive({ text: '', html: '', talkKey: '' });
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
  sendding: false,//消息发送中
  fileId: '',
});

let sseClient: Farm2SseClient | null = null;
// 当前测试运行 key（/creattalk 返回），停止时据此通知后端取消模型生成
let talkKey: string | null = null;
const connectToSSE = (key: string) => {
  talkKey = key;
  formCtrl.sendding = true;
  const handleEnd = () => {
    formCtrl.sendding = false;
    talkKey = null;
  };
  // fetch 流式客户端（可携带 JWT，服务端正常结束与异常断开可区分）
  sseClient = Farm2SseClient.connect(Farm2Request.getFullPath('api/llmtest/stream') + "?key=" + key, {
    onMessage: (newMessage: string) => {
      // 将新消息追加到 messages 中
      curentMsg.text += newMessage;
      //处理think标签
      curentMsg.text = curentMsg.text.replace('<think>', '<div class="think">').replace('</think>', '</div>').replaceAll(/<div class="think">\s*<\/div>/g, '').replaceAll('[KG|KG]', ' ').replaceAll('[HH|HH]', '\n');
      curentMsg.html = marked.parse(curentMsg.text) as string;
      curentMsg.talkKey = key;
      formCtrl.sendding = false;
    },
    onEnded: handleEnd,
    onError: handleEnd,
  });
};

/**
 * 停止模型生成：先通知后端取消（关闭到模型的 HTTP 连接、停止 token 消耗），再关前端 SSE。
 */
const stopTalk = () => {
  if (talkKey) {
    Farm2Request.submit('api/llmtest/stop', RequestTypeEnum.post, null, { key: talkKey }).catch(() => {
      // 忽略停止接口失败（run 可能已结束）
    });
  }
  if (sseClient) {
    sseClient.close();
  }
  formCtrl.sendding = false;
  talkKey = null;
};
/**
 * 发送消息
 */
const sendMsg = () => {
  if (!formCtrl.sendding) {
    curentMsg.html = '';
    curentMsg.text = '';
    curentMsg.talkKey = '';
    if (sseClient) {
      sseClient.close();
    }
    senMsg();
  }
}


/**
 * 发送消息给大模型
 * @param sendMsg
 */
const senMsg = () => {
  // console.log(sendMsg.hisTalkKeys);
  if (chatMsgRef.value.trim()) {
    Farm2Request.submit('api/llmtest/creattalk', RequestTypeEnum.post, null,
      { msg: chatMsgRef.value, clientId: clientIdRef.value, fileId: formCtrl.fileId }).then((response: DataResponse) => {
        connectToSSE((response.data as { key: string }).key);
      }).catch((msg: string) => {
        notice.byError(msg);//报错
      });
  }
};

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

// 在组件卸载时：通知后端停止生成（避免空跑消耗 token），并中断前端 SSE
onUnmounted(() => {
  if (talkKey) {
    Farm2Request.submit('api/llmtest/stop', RequestTypeEnum.post, null, { key: talkKey }).catch(() => {
      // 忽略停止接口失败：run 可能已结束，不影响卸载
    });
  }
  if (sseClient) {
    sseClient.close();
  }
});

/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (isOpen: boolean, clientId: string, clientTitle: string, modelkey?: string, implclass?: string) => {
  formCtrl.isDrawerOpen = isOpen;
  clientIdRef.value = clientId;
  curentMsg.html = '';
  curentMsg.text = '';
  curentMsg.talkKey = '';
  chatMsgRef.value = '你是谁';
  clientTitleRef.value = clientTitle;
  clientModelkeyRef.value = modelkey || '';
  clientImplclassRef.value = implclass || '';
  if (sseClient) {
    sseClient.close();
  }
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
:deep(.think) {
  border-left: 2px solid #999999;
  padding-left: 10px;
  font-size: 12px;
  color: #999999;
}
</style>
