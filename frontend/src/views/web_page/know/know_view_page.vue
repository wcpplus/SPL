<template>
  <div class="gradient-background">
    <web_head_view active-menu-key="KNOW" :is-wide-model="isWideModel"><!--头--></web_head_view>
    <div class="skc-content-box" style="background-color: transparent;"
      :style="(!isMobile && isWideModel ? 'max-width:calc(100vw);' : '') + (isMobile || isWideModel ? '' : 'padding-right: 70px;')">
      <div style="display: flex;">
        <div v-if="!isMobile" style="width: 60px;min-width: 50px;text-align: center;">
          <know_buttons v-if="knowHtml" :html="knowHtml" :knowid="knowidRef"></know_buttons>
        </div>
        <div
          :style="{ minHeight: windowHeight + 'px', maxWidth: isMobile ? '100%' : 'calc(100vw - 60px)', width: '100%' }"
          style="flex: 1; min-width: 0; overflow: hidden;">
          <know_view :show-document-title="true" :cache-able="cacheAbleRef" :knowid="knowidRef"
            :set-html-handle="setHtmlHandle"></know_view>
        </div>
        <div v-if="!isMobile && isWideModel" style="width: 60px;">
        </div>
      </div>
    </div>
    <div style="text-align: center;">
      <web_foot></web_foot>
    </div>
  </div>
</template>
<script setup lang="ts">
import web_head_view from '../components/web_head_view.vue';
import 'element-plus/theme-chalk/display.css'
import know_buttons from './components/know_buttons.vue'
import know_view from './components/know_view.vue';
import web_foot from '../components/web_foot.vue';
import { computed, ref } from 'vue';
import { useRoute } from 'vue-router';
import { useDeviceStore } from '@/store/useDeviceStore';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
const sysConfig = useSystemConfigStore();
// 宽屏模式：配置在 router.beforeEach 中已预加载，此处可同步读取
const isWideModel = computed(() => sysConfig.isConfigTrue('farm2.config.web.wide.model'));
const knowidRef = ref('');
const windowHeight = ref(window.innerHeight - 170);
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const route = useRoute();
const knowHtml = ref('');
const cacheAbleRef = ref(true);//是否可用缓存
//_NOCACHE表示进制缓存
const paras = route.params.id as string;
knowidRef.value = paras.replace('_NOCACHE', '');
cacheAbleRef.value = !(paras.indexOf('_NOCACHE') >= 0);

const setHtmlHandle = (html: string) => {
  knowHtml.value = html;
}


</script>
<style scoped>
/* 背景渐变样式 */
.gradient-background {
  background: linear-gradient(to bottom, var(--el-skc-theme-body-back-c), #ffffff 150px);
  min-height: 100vh;
}
</style>
