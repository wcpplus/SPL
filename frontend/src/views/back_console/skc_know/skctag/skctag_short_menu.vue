<template>
  <el-button link icon="Setting" title="标签管理" @click="farmRoutUtils.gotoPage('/system/skctag',true)" v-if="isShowMenu">
  </el-button>
</template>
<script setup lang="ts">
import farmRoutUtils from '@/hook/farmRoutUtils';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { ref } from 'vue';
const isShowMenu = ref(false);
const userInfo = useUserInfoStore();
userInfo.containAppMenu("/system/skctag", (isContain: boolean) => {
  isShowMenu.value = isContain;
});
</script>
<style scoped></style>
