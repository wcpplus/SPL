<template>
  <a class="mini-logo-box" :style="props.isGotoHome ? 'cursor: pointer;' : ''" :href="urlRef">
    <img :src="config.logoPath"
      :style="'border-radius: 4px 4px 4px 4px;height: ' + props.height + 'px;margin-right: 10px;'" />
    <span :style="fontSize ? ('font-size:' + fontSize + 'px') : ''"> {{ config.title }}</span>
  </a>
</template>
<script setup lang="ts">
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { onMounted, reactive, ref } from 'vue';
import farmRoutUtils from '@/hook/farmRoutUtils';
const urlRef = ref('');
farmRoutUtils.getHomeUrl((url) => {
  urlRef.value = url;
})
const sysConfig = useSystemConfigStore();
const config = reactive({ title: "", logoPath: "" });
const props = defineProps({
  isGotoHome: {
    type: Boolean,
    required: false,
    default: true
  },
  height: {
    type: Number,
    required: false,
    default: 32
  },
  fontSize: {
    type: Number,
    required: false,
    default:14
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  sysConfig.getParameter("farm2.config.sys.title.head", (value) => {
    config.title = value as string;
  });
  sysConfig.getParameter("logoPath", (value) => {
    config.logoPath = value as string;
  });
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
.mini-logo-box {
  /* 使用flex布局让子元素水平垂直居中 */
  display: flex;
  align-items: center;
  padding: 10px;
  text-decoration: none;
  padding-bottom: 0px;
  font-size: 16px;
  font-weight: 700;
  color: #999999;
}
</style>
