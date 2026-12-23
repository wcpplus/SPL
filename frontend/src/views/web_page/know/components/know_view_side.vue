<template><!--知识预览-->
  <el-drawer :destroy-on-close="true" style="max-width: 90%;background-color: #ffffff;" v-model="formCtrl.isDrawerOpen"
    class="farm2-data-form" :append-to-body="true" :with-header="false" size="1400px">
    <div class="knowScrollWin" style="height: 100%;overflow: auto;">
      <el-affix :offset="0">
        <div class="title" style="display: flex;">
          <span style="margin-right: 20px;"> {{ props.title }}</span>
          <el-button type="primary" circle size="large" title="新窗口打开" @click="openKnow(true)"
            icon="Monitor"></el-button>
          <el-button v-if="cuser.type == '3'" type="primary" circle size="large" title="更新属性" @click="knowEdit()"
            icon="Edit"></el-button>
          <el-button v-if="cuser.type == '3'" type="primary" circle size="large" title="更正内容" @click="editKnowContent()"
            icon="EditPen"></el-button>
          <el-button v-if="cuser.type == '3'" type="primary" circle size="large" title="删除知识" @click="delKnow()"
            icon="Delete"></el-button>
          <el-button v-if="useUserInfo.isLogin" type="primary" circle size="large" title="收藏知识" @click="joinKnow()">
            <img v-if="joinRef" data-v-34066143="" src="/icon/collect1.png" style="width: 14px; height: 14px;">
            <img v-if="!joinRef" data-v-34066143="" src="/icon/collect0.png" style="width: 14px; height: 14px;">
          </el-button>
          <div style="margin-left: auto;">
            <el-button @click="() => { formCtrl.isDrawerOpen = false; }" type="primary" icon="Close" circle />
          </div>
        </div>
      </el-affix>
      <div style="padding: 20px;background-color: #ffffff;">
        <know_view :knowid="knowIdRef" :set-html-handle="(html: string) => { KnowInfo.html = html; }"
          :set-know-handle="(know: Know) => { KnowInfo.know = know; }" :has-head="false" :versionid="versionIdRef"
          :is-show-menu="true"></know_view>
      </div>
      <Submit_form v-if="cuser.type == '3'" :html="KnowInfo.html" :submit-handle="reloadTip" :isSubmitContent="false"
        ref="submitFormRef">
      </Submit_form>
      <!-- 更正内容：弹窗编辑知识正文（提交成功后连锁关闭预览抽屉，与更新属性行为一致） -->
      <know_creat_win ref="knowCcreatWinRef" :submit-handle="onContentEdited"></know_creat_win>
    </div>
  </el-drawer>
</template>
<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import know_view from './know_view.vue';
import farmRoutUtils from '@/hook/farmRoutUtils';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import notice from '@/components/msg/FarmNotice';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import Submit_form from '../../know/components/submit_form.vue';
import Know_creat_win from '../../know/components/know_creat_win.vue';
import { notifyKnowChanged } from '@/hook/useKnowChange';
import { ElMessageBox } from 'element-plus';
import type { Know } from '@/types/knows/Know';
import type { User } from '@/types/system/user';
const useUserInfo = useUserInfoStore();
const cuser: User = reactive({});
const knowIdRef = ref('');
const versionIdRef = ref('');
const submitFormRef = ref();
const knowCcreatWinRef = ref();
const joinRef = ref(false);
const KnowInfo = reactive({
  html: '',
  know: {} as Know,
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

const knowEdit = () => {
  submitFormRef.value.openWin();
  submitFormRef.value.setKnow(KnowInfo.know);
}

// 更正内容：弹窗编辑知识正文
const editKnowContent = () => {
  knowCcreatWinRef.value.openWin(true, knowIdRef.value);
}

// 更正内容提交成功：连锁关闭预览抽屉（与更新属性的 reloadTip 行为一致）
const onContentEdited = () => {
  formCtrl.isDrawerOpen = false;
}

// 删除知识（与 know_buttons.delKnow 同一模式）
const delKnow = () => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled', type: 'error' })
    .then(() => {
      farm2Request.submit('api/wknow', RequestTypeEnum.delete, null, { id: knowIdRef.value }).then(() => {
        formCtrl.isDrawerOpen = false;
        notice.bySuccess('知识已删除');
        notifyKnowChanged();//通知知识库抽屉等列表自动刷新
      }).catch((msg: string) => {
        notice.byError(msg);//报错
      });
    }).catch(() => { });
}



const reloadTip = () => {
  formCtrl.isDrawerOpen = false;
  submitFormRef.value.openWin(false);
  notice.bySuccess('知识属性已更新');
  notifyKnowChanged();//通知知识库抽屉等列表自动刷新
}
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
});
/**
 * 打开知识
 * @param isNew 是否新窗口
 */
const openKnow = (isNew: boolean) => {
  farmRoutUtils.gotoPage("/knowview/" + knowIdRef.value, isNew);
}
/**
 * 收藏知识
 */
const joinKnow = () => {
  if (!useUserInfo.isLogin) {
    notice.byInfo('请登录后收藏');
    return;
  }
  farm2Request.submit('api/social/join', RequestTypeEnum.post, null, { appId: knowIdRef.value, appModel: 'KNOW' })
    .then((response: DataResponse) => {
      joinRef.value = response.data as boolean;
      if (joinRef.value) {
        notice.bySuccess("已收藏");
      } else {
        notice.byInfo("取消收藏");
      }
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
}
const loadJoin = () => {
  farm2Request.submit('api/social/userjoin', RequestTypeEnum.post, null, { appId: knowIdRef.value, appModel: 'KNOW' })
    .then((response: DataResponse) => {
      joinRef.value = response.data as boolean;
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
}

//document.querySelectorAll('.farm2-data-form.el-drawer.rtl.open')

const props = defineProps({
  title: {
    type: String,
    required: true
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>



/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (isOpen: boolean, knowId: string, versionId?: string) => {
  knowIdRef.value = knowId;
  if (versionId) {
    versionIdRef.value = versionId;
  }
  formCtrl.isDrawerOpen = isOpen;
  if (versionIdRef.value != knowId && useUserInfo.isLogin) {
    loadJoin();
  }
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  useUserInfo.getUser().then((user: User) => {
    if (useUserInfo.isLogin) {
      Object.assign(cuser, user)
    }
  });
})
// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
