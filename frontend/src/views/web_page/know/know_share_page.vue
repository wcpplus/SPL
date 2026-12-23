<template>
  <div class="gradient-background">
    <el-affix :offset="0">
      <div style="display: flex; width: 100%;height: 50px; background-color: #ffffff; ">
        <div class="hidden-md-and-down" style="width: 200px; ">
        </div>
        <div style="flex-grow: 1; display: flex; justify-content: center; align-items: center;">
          <!-- 左侧固定宽度 -->
          <div style="width: 200px; margin-top: -10px; ">
            <mini_logo :is-goto-home="false"></mini_logo>
          </div>
          <!-- 中间自适应宽度 -->
          <div style="flex-grow: 1; ">
          </div>
        </div>
        <div class="hidden-md-and-down" style="width: 200px; ">
          <!-- 宽度小于md时隐藏 -->
        </div>
      </div>
    </el-affix>
    <div v-loading="loadingFlag" v-show="form.isLoadedData && form.isNeedSecret"
      style=" padding:20px ;border-radius: 20px;text-align: center; margin:auto;max-width: 300px;margin-top: 20px; border:1px solid var(--el-color-primary-light-5);    background-color: var(--el-color-primary-light-9);">
      <el-form :model="form" label-width="auto">
        <el-form-item label="提取码：">
          <el-input v-model="form.shareSecret" show-word-limit />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" style="width: 100%;" @click="submitSecret">提交</el-button>
        </el-form-item>
      </el-form>
    </div>
    <div class="skc-content-box" style="background-color: transparent;">
      <know_view v-if="form.isLoadedData && !form.isNeedSecret" :cache-able="true" knowid="NONE"
        :share-key="sharekeyRef"></know_view>
    </div>
    <div style="text-align: center;">
      <web_foot></web_foot>
    </div>
  </div>
</template>
<script setup lang="ts">
import web_foot from '../components/web_foot.vue';
import know_view from './components/know_view.vue';
import mini_logo from '../know/components/mini_logo.vue';
import { useRoute } from 'vue-router';
import { onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
const form = reactive({
  shareSecret: '',
  isNeedSecret: true,//是否需要验证码
  isLoadedData: false//是否加载远程数据
});
const route = useRoute();
const sharekey = route.params.id as string;
const loadingFlag = ref(false);//加载中遮罩
const sharekeyRef = ref(sharekey);
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const submitSecret = () => {
  if (form.shareSecret.trim()) {
    sharekeyRef.value = sharekeyRef.value + "," + form.shareSecret.trim();
    form.isNeedSecret = false;
  }
}

const loadShareInfo = () => {
  farm2Request
    .submit('api/social/sharesecret', RequestTypeEnum.post, loadingFlag, { id: sharekey })
    .then((response: DataResponse) => {
      form.isLoadedData = true;
      form.isNeedSecret = response.data as boolean;
    })
    .catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}





//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  loadShareInfo();

})
</script>
<style scoped>
/* 背景渐变样式 */
.gradient-background {
  background: linear-gradient(to bottom, #f8f8f8, #ffffff 300px);
  min-height: 100vh;
}
</style>
