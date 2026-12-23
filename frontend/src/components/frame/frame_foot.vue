<template>
  <div style="">
    <el-row id="farm2-frame-foot">
      <el-col :span="24" style="text-align: center;padding-top: 4px;">
        {{ footVersionRef }}
      </el-col>
    </el-row>
  </div>
</template>
<script setup lang="ts">
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { onMounted, ref } from 'vue';
const sysConfig = useSystemConfigStore();
const footVersionRef = ref('');

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  //左栏底部空间有限，只显示版本号（系统名称在登录页/顶部标题展示）
  sysConfig.getParameter("farm2.conf.server.version", (value) => {
    footVersionRef.value = value as string;
  });
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
#farm2-frame-foot {
  color: #7c8db5 !important;
  font-size: 0.8em;
  height: 36px;
  text-align: center;
  padding-top: 6px;
  background-color: #ffffff;
  border-top: 1px solid #eee;
}


.dark #farm2-frame-foot {
  background-color: #000000;
  border-top: 1px solid #111111;
}
</style>
