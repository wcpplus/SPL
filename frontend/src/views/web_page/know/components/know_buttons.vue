<template>
  <el-affix :offset="100" v-if="props.buttonStyle == 'float'">
    <div class="hidden-xs-only" style="width: 64px;">
      <div class="left-button" v-if="buttonState.edit">
        <el-popover :show-after="300" class="box-item" :width="230" placement="bottom">
          <div class="skc_know_button_box" v-loading="loadingFlag">
            <el-button @click="editKnowAttribute" class="skc_button" plain type="primary">编辑属性</el-button>
            <div class="skc_tip">修改知识的标题、分类、标签等</div>
          </div>
          <div class="skc_know_button_box">
            <el-button @click="editKnow" class="skc_button" plain type="primary">更新内容</el-button>
            <div class="skc_tip">更新知识正文，同时更新版本</div>
          </div>
          <template #reference>
            <!--编辑知识-->
            <el-button size="default" type="primary" title="编辑" plain icon="Edit" circle />
          </template>
        </el-popover>
      </div>
      <div class="left-button" v-if="buttonState.delete">
        <el-button size="default" type="danger" @click="delKnow" title="删除" plain icon="Delete" circle />
      </div>
    </div>
  </el-affix>
  <el-button-group class="ml-4" v-if="props.buttonStyle != 'float'">
    <el-button size="small" type="primary" icon="Edit" @click="goKnowView">访问知识</el-button>
    <el-button size="small" type="success" icon="Edit" @click="editKnowAttribute"
      v-if="buttonState.edit">编辑属性</el-button>
    <el-button size="small" type="success" icon="Edit" @click="editKnow" v-if="buttonState.edit">更新内容</el-button>
    <el-button size="small" type="danger" icon="Delete" @click="delKnow" v-if="buttonState.delete" />
  </el-button-group>
  <submit_form :html="props.html" :submit-handle="props.editSubmitHandle" :isSubmitContent="false" ref="submitFormRef">
  </submit_form>
  <!-- 更新内容：弹窗编辑（/knowEdit 路由已删除） -->
  <know_creat_win ref="knowCcreatWinRef"></know_creat_win>
</template>
<script setup lang="ts">
import submit_form from '../../know/components/submit_form.vue';
import Know_creat_win from '../../know/components/know_creat_win.vue';
import 'element-plus/theme-chalk/display.css';
import { onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import type { User } from '@/types/system/user';
import farmRoutUtils from '@/hook/farmRoutUtils';
import { ElMessageBox } from 'element-plus';
import type { Know } from '@/types/knows/Know';
import type { KnowPop } from '@/types/knows/KnowPop';
const useUserInfo = useUserInfoStore();
const submitFormRef = ref();
const knowCcreatWinRef = ref();
const loadingFlag = ref(false);//加载中遮罩
const currentknow: Know = reactive({});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const props = defineProps({
  knowid: {
    type: String,
    required: true
  },
  buttonStyle: {
    type: String,
    required: false,
    default: 'float'
  },
  html: {
    type: String,
    required: true
  },
  editSubmitHandle:
  {
    type: Function,
    required: false
  }, delSubmitHandle:
  {
    type: Function,
    required: false
  },
});

const buttonState: KnowPop = reactive({
  edit: false,
  delete: false,
});

const editKnow = () => {
  // /knowEdit 路由已删除，统一弹窗编辑
  knowCcreatWinRef.value.openWin(true, props.knowid);
}
const editKnowAttribute = () => {
  if (!currentknow.id) {
    loadKnow((know: Know) => {
      submitFormRef.value.openWin();
      submitFormRef.value.setKnow(know);
    });
  } else {
    submitFormRef.value.openWin();
  }
}


/**
 * 访问知识浏览页面
 */
const goKnowView = () => {
  ElMessageBox.confirm('即将离开当前页面，是否继续?', { icon: 'QuestionFilled', type: 'success' })
    .then(() => {
      farmRoutUtils.gotoPage('/knowview/' + props.knowid)
    }).catch(() => { });
}

/**
 * 加载当前知识(在修改知识时)
 * @param index
 */
const loadKnow = (handle: (know: Know) => void) => {
  if (!currentknow.id) {
    farm2Request.submit('api/wknow/eview', RequestTypeEnum.post, loadingFlag, { id: props.knowid }).then((response: DataResponse) => {
      const rknow = (response.data as Know);
      Object.assign(currentknow, rknow);
      handle(currentknow);
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
  } else {
    handle(currentknow);
  }
}



const delKnow = () => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled', type: 'error' })
    .then(() => {
      farm2Request.submit('api/wknow', RequestTypeEnum.delete, null, { id: props.knowid }).then(() => {
        if (props.delSubmitHandle) {
          props.delSubmitHandle();
        } else {
          farmRoutUtils.goToHome();
        }
      }).catch((msg: string) => {
        notice.byError(msg);//报错
      });
    }).catch(() => { });
}

const loadUserPops = () => {
  useUserInfo.getUser().then((user: User) => {
    if (user.loginname) {
      farm2Request.submit('api/wknow/pop', RequestTypeEnum.post, null, { id: props.knowid }).then((response: DataResponse) => {
        if ((response.data as [string]).includes('DELETE')) {
          buttonState.delete = true;
        }
        if ((response.data as [string]).includes('EDIT')) {
          buttonState.edit = true;
        }
      }).catch((msg: string) => {
        notice.byError(msg);//报错
      });
    }
  });
}

onMounted(() => {
  loadUserPops();
})
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
/* 确保占满父容器的宽度 */
.left-button {
  margin-top: 10px;
  width: 64px;
}

.left-button-max:hover {
  opacity: 1;
}

.skc_know_button_box {
  margin-top: 10px;

  .skc_button {
    width: 100%;
  }

  .skc_tip {
    margin-top: 4px;
    font-size: 12px;
    padding: 4px;
    color: #999999;
  }
}
</style>
