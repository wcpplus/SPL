<template>
  <div class="skc_evalu" v-loading="loadingFlag">
    <div class="skc_tip">获得评价<span class="skc_num1">{{ evaluPoint.allnum }}</span>次,平均得分<span class="skc_num2">{{
      evaluPoint.point }}</span>分</div>
    <div class="skc_star_box">
      <el-rate @click="onSubmit" :disabled="readOnlyRef" v-model="evaluPoint.cpoint" :max="10" size="large" />
    </div>
    <div v-if="readOnlyRef" style="font-size: 12px;color: #dc3545;margin-top: 4px;">请登录后评价</div>
    <div v-else-if="myPointRef > 0" style="font-size: 12px;color: #e6a23c;margin-top: 4px;">您已评价{{ myPointRef }}分，可随时修改</div>
  </div>
</template>
<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import type { User } from '@/types/system/user';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import type { DataResponse } from '@/types/commons/DataResponse';
const useUserInfo = useUserInfoStore();
const props = defineProps({
  appId: {
    type: String,
    required: true
  },
  appModel: {
    type: String,
    required: true
  },
  updatePointHandle: {
    type: Function,
    required: false
  },
  loadEvaluNums: {//(num,sum)返回评价信息，如果外部按钮需要回显评价值时用到
    type: Function,
    required: false
  },
});
const evaluPoint = reactive({
  allnum: 0,//评价次数
  allsum: 0,//评价总分
  point: 0,//平均分
  cpoint: 0,//当前得分
});//评价得分
const readOnlyRef = ref(true);
const loadingFlag = ref(false);
const myPointRef = ref(0);//当前用户已提交的评分（0表示未评价）
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const onSubmit = () => {
  if (!useUserInfo.isLogin) {
    return;
  }
  // 不允许0分：点击评分组件空白区域时 cpoint 仍为 0，需拦截
  if (!evaluPoint.cpoint) {
    notice.byInfo('请先点击星星选择评分（1-10分）');
    return;
  }
  const tipMsg = myPointRef.value > 0
    ? '确认将评分由' + myPointRef.value + '分修改为' + evaluPoint.cpoint + '分?'
    : '该操作无法撤回，确认评价为' + evaluPoint.cpoint + '分?';
  ElMessageBox.confirm(tipMsg, { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request
        .submit('api/social/evalu', RequestTypeEnum.post, loadingFlag, { appId: props.appId, appModel: props.appModel, point: evaluPoint.cpoint })
        .then((response: DataResponse) => {
          evaluPoint.point = response.data as number;
          notice.bySuccess(myPointRef.value > 0
            ? '评分已修改为' + evaluPoint.cpoint + '分'
            : '评价成功：' + evaluPoint.cpoint + '分');
          if (props.updatePointHandle) {
            props.updatePointHandle();
          }
          loadNums();
        }).catch((msg: string) => {
          notice.byError(msg); // 报错
        });
    }).catch((msg: string) => {
      if (msg !== 'cancel') {
        // 如果是其他异常（理论上很少），才报错
        console.warn('Message box closed with reason:', msg);
        notice.byError('操作异常');
      } else {
        // 用户取消后，星星回退到已提交的评分
        evaluPoint.cpoint = myPointRef.value;
      }
    });
}


const loadNums = () => {
  const socialInfo = {
    commentnum: 0,
    evalunum: 1,
    evalusum: 0,
    visitnum: 0,
    joinnum: 0,
    booknum: 0,
    sharenum: 0,
    favornum: 0,
    versionnum: 0,
    userjoin: false,
    mypoint: 0,
  };
  farm2Request.submit('api/social/info', RequestTypeEnum.post, null, { appId: props.appId, appModel: props.appModel }).then((response: DataResponse) => {
    Object.assign(socialInfo, response.data);
    if (props.loadEvaluNums) {
      //外部按钮需要回显评价次数/总分时通知父组件
      props.loadEvaluNums(socialInfo.evalunum, socialInfo.evalusum);
    }
    //回显当前用户的评分（评价不限制修改时间）
    myPointRef.value = socialInfo.mypoint || 0;
    evaluPoint.cpoint = myPointRef.value;
    evaluPoint.point = Math.floor(socialInfo.evalusum / socialInfo.evalunum);
    if (!evaluPoint.point) {
      evaluPoint.point = 0;
    }
    evaluPoint.allnum = socialInfo.evalunum;
    evaluPoint.allsum = socialInfo.evalusum
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

const loadUser = () => {
  useUserInfo.getUser().then((user: User) => {
    if (user.loginname) {
      readOnlyRef.value = false;
    }
  });
}
onMounted(() => {
  loadUser();
  loadNums();
})
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc_evalu {
  text-align: center;

  .skc_star_box {
    background-color: var(--el-farms-win-bg-color);
    border-radius: 10px;
    padding-bottom: 4px;
    margin-top: 20px;
    border: 1px solid var(--el-color-primary-light-7);
  }

  .skc_tip {
    font-size: 13px;
    color: #999999;
    margin-top: 10px;

    .skc_num1 {
      color: var(--bs-orange);
      margin-left: 4px;
    }

    .skc_num2 {
      color: var(--bs-orange);
      margin-left: 4px;
      font-size: 22px;
      font-weight: 700;
    }
  }
}
</style>
