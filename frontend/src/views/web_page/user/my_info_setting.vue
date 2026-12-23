<template>
  <!-- append-to-body：后台祖先容器 #farm2-frame-container 带 transform，否则遮罩被收编只盖住卡片 -->
  <el-dialog v-model="dialogVisibleRef" title="个人信息修改" width="480" append-to-body>
    <el-row>
      <el-col :span="24" style="padding-top: 10px;padding-left: 20px;">
        <el-form :model="form" label-width="auto">
          <el-form-item label="姓名：" style="max-width:360px;margin-left: 24px;">
            <el-input v-model="form.name" disabled />
            <div class="name-tip">姓名由企业统一管理，不可自行修改，如需变更请联系管理员</div>
          </el-form-item>
        </el-form>
      </el-col>
    </el-row>
    <el-row>
      <el-col :span="6" style="text-align: center;padding-top: 6px;">
        <img style="height: 72px;width: 72px;cursor: pointer; border-radius:50%; "
          :src="farmFileUtils.getUserIcon(form.photoid)" />
        <div style="font-size: 12px;color: var(--el-text-color-secondary);margin-top: 6px;">当前头像预览</div>
      </el-col>
      <el-col :span="18" style="padding-right: 36px;height: 256px;">
        <el-tabs v-model="activeName">
          <el-tab-pane label="系统头像" name="user">
            <el-row>
              <el-col v-for="i in 16" :key="i" :span="6" style="text-align: center;margin-top: 8px;">
                <img class="skc_photos" :class="{ 'skc_photos_selected': form.photoid === i.toString() }"
                  style="height: 28px;width: 28px;cursor: pointer;border-radius:24px; "
                  @click="selectPhoto(i.toString())" :src="'/images/photo/photo' + i + '.png'" />
              </el-col>
            </el-row>
          </el-tab-pane>
          <el-tab-pane label="自定义头像" name="upload" style="height: 230px;">
            <File_upload_box :tip="'图片尺寸，64px:64px'" :multiple="false" model="IMG" :max-size="100000" :success-handle="(data: any) => {
              selectPhoto(data.data.id);
            }" :error-handle="(data: any) => {
              notice.byError(data.message);
            }"></File_upload_box>
          </el-tab-pane>
        </el-tabs>
      </el-col>
    </el-row>
    <template #footer>
      <div class="dialog-footer" style="text-align: center;margin-top: 20px;margin-bottom: 20px;">
        <el-button v-loading="loadingFlag" style="width: 80%;" type="primary" @click="submitForm">
          提交
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import type { User } from '@/types/system/user';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import farmRoutUtils from '@/hook/farmRoutUtils';
import { ElMessageBox } from 'element-plus';
import File_upload_box from '@/views/system/resourcefile/components/file_upload_box.vue';
import farmFileUtils from '@/hook/farmFileUtils';
const activeName = ref('user')
const userInfo = useUserInfoStore();
const loadingFlag = ref(false);//加载中遮罩
// name 仅用于回显，提交不发送：后端自助接口只收 photoid，姓名禁止本人修改
const form = reactive({
  name: '', photoid: ''
});
const dialogVisibleRef = ref(false);
//选择/上传新头像：更新表单并给出轻提示
const selectPhoto = (photoid: string) => {
  if (form.photoid !== photoid) {
    form.photoid = photoid;
    notice.byInfo('头像已更换，点击提交后生效');
  }
};
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

const submitForm = () => {
  ElMessageBox.confirm('是否立即更新?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request
        .submit('api/current/eidt', RequestTypeEnum.post, loadingFlag, { photoid: form.photoid })
        .then(() => {
          // 姓名保持登录上下文原值，仅更新头像
          userInfo.clearUser();
          userInfo.setUser(form.name, form.photoid);
          farmRoutUtils.reLoad();
        })
        .catch((msg: string) => {
          notice.byError(msg); // 报错
        });
    }).catch(() => { });
}



// 定义一个方法
const openWin = () => {
  dialogVisibleRef.value = true;
};
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

onMounted(() => {
  userInfo.getUser().then((user: User) => {
    form.name = user.name!;
    form.photoid = user.photoid!;
  });
})

// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 姓名禁用原因说明：弱化小字，不抢视觉 */
.name-tip {
  font-size: 12px;
  line-height: 1.4;
  color: var(--el-text-color-secondary);
  margin-top: 4px;
}

.skc_photos {
  opacity: 0.5;
  border: 3px solid transparent;
  box-sizing: content-box;
}

.skc_photos:hover {
  opacity: 1;
}

.skc_photos_selected {
  opacity: 1;
  border-color: #dddddd;
}
</style>
