<template>
  <el-popover class="box-item" placement="bottom">
    <div style="padding-bottom: 6px;margin-right: 10px;">
      <div style="margin-top: 4px;">
        <!--知识模板（弹窗内创建，不跳转独立页面）-->
        <el-button v-if="(!isMobile)" type="primary" size="large" link plain title="知识模板"
          @click="knowCcreatWinRef.openWin(true)" icon="Plus" style="width: 100%;">文档知识</el-button>
      </div>
      <div style="margin-top: 4px;">
        <!--附件上传-->
        <el-button v-if="(!isMobile)" type="primary" size="large" link plain title="通过单个附件创建知识"
          @click="knowFileCreatRef.openWin(true)" icon="Plus" style="width: 100%;">附件知识</el-button>
      </div>
      <hr style="margin:8px 0px;margin-left: 10px;" />
      <div style="margin-top: 8px;" v-if="cuser.isAdmin">
        <!--批量上传-->
        <el-button v-if="(!isMobile)" type="primary" size="large" link plain title="批量上传知识"
          @click="knowFilesCreatRef.openWin(true)" icon="CirclePlus" style="width: 100%;">批量上传</el-button>
      </div>
    </div>
    <template #reference>
      <el-button v-if="!isMobile" type="primary" style="margin-left:0px;" icon="Plus" round>
        创建知识
      </el-button> </template>
  </el-popover>
  <div style="text-align: left;">
  </div>
  <know_files_creat ref="knowFilesCreatRef"></know_files_creat>
  <know_file_creat ref="knowFileCreatRef"></know_file_creat>
  <know_creat_win ref="knowCcreatWinRef"></know_creat_win>
</template>
<script setup lang="ts">
import { useDeviceStore } from '@/store/useDeviceStore';
import { computed, onMounted, reactive, ref } from 'vue';
import Know_files_creat from '../know/know_files_creat.vue';
import Know_file_creat from '../know/know_file_creat.vue';
import Know_creat_win from '../know/components/know_creat_win.vue';
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const knowFilesCreatRef = ref();
const knowFileCreatRef = ref();
const knowCcreatWinRef = ref();
import farmUserUtils from '@/hook/farmUserUtils';
import type { User } from '@/types/system/user.ts';
const cuser: User = reactive({});

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  farmUserUtils.loadUser((user: User) => {
    Object.assign(cuser, user);
  });

});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
