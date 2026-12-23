<template>
  <el-popover v-if="props.showButton" class="box-item" trigger="click" placement="bottom" :hide-after="0">
    <div v-for="perm in permissions" :key="perm.permmodel">
      <el-button @click="openWin(perm.permmodel)" v-if="!props.permModels || props.permModels.includes(perm.permmodel)"
        style="width: 100%;margin-top: 4px;margin-bottom: 4px;" type="success">{{ perm.permtitle }}</el-button>
    </div>
    <template #reference>
      <el-button icon=User type="success" :disabled="props.disabled" plain>
        批量授权
      </el-button>
    </template>
  </el-popover>
  <el-dialog :destroy-on-close="true" style="background-color: var(--el-farms-win-bg-color);" :append-to-body="true"
    v-model="permListWinVisibleRef" :title="currentPerm.permtitle + '-授权'" width="900">
    <skcpermission_page_win :re-load-handle="reload" :perm-model="currentPerm.permmodel" :app-id="currentPerm.appid"
      :app-model="props.appModel" :obj-model="currentPerm.objmodel">
    </skcpermission_page_win>
  </el-dialog>
</template>
<script setup lang="ts">
import skcpermission_page_win from './skcpermission_page_win.vue';
import type { SkcPermissionModel } from '@/types/permission/skcPermissionModel';
import notice from '@/components/msg/FarmNotice';
import { reactive, ref } from 'vue';
const permListWinVisibleRef = ref(false);
const props = defineProps({
  showButton: {//绑定的业务类型，如type表示分类
    type: Boolean,
    required: true,
  },
  disabled: {//是否禁用批量授权按钮（如选中包含无权限数据时）
    type: Boolean,
    required: false,
    default: false,
  },
  appModel: {//绑定的业务类型，如type表示分类
    type: String,
    required: true,
  },
  objModel: {//绑定目标对象类型，如POST表示角色
    type: String,
    required: true,
  },
  permModels: {//绑定权限类型，如['KNOW_READ', 'KNOW_CREAT']
    type: Array<string>,
    required: false,
  },
  reLoadHandle: {
    type: Function,
    required: true,
  },
  getAllAppIdsHandle: {
    type: Function,
    required: false,
  }
});
const currentPerm = reactive({
  permmodel: '',
  permtitle: '',
  appmodel: '',
  appid: '',
  objmodel: ''
});
const permissions: Array<SkcPermissionModel> = [
  {
    permmodel: 'KNOW_READ',
    permtitle: '知识阅读',
  }, {
    permmodel: 'KNOW_CREAT',
    permtitle: '知识发布',
  }, {
    permmodel: 'FILE_VIEW',
    permtitle: '附件预览',
  }, {
    permmodel: 'FILE_DOWNLOAD',
    permtitle: '附件下载',
  }, {
    permmodel: 'KNOW_SHARE',
    permtitle: '知识分享',
  }, {
    permmodel: 'TYPE_MNG',
    permtitle: '分类管理',
}];
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

function getPermTitleByPermModel(permmodel: string): string | undefined {
  const permission = permissions.find(p => p.permmodel === permmodel);
  return permission ? permission.permtitle : undefined;
}
const openWin = (permModel: string, appId?: string,) => {
  if (!appId && !(props.getAllAppIdsHandle && (props.getAllAppIdsHandle() as Array<string>).length > 0)) {
    notice.byError('请选择业务数据后进行授权');
    return;
  }
  let appNum = 0;
  if (props.getAllAppIdsHandle) {
    appNum = (props.getAllAppIdsHandle() as Array<string>).length;
    currentPerm.appid = (props.getAllAppIdsHandle() as Array<string>).join("-");
  }
  if (appId) {
    appNum = 1;
    currentPerm.appid = appId;
  }
  currentPerm.objmodel = "ROLE";
  currentPerm.appmodel = props.appModel;
  currentPerm.permmodel = permModel;
  currentPerm.permtitle = (appNum > 1 ? ('选中' + appNum + '条业务数据-') : '') + getPermTitleByPermModel(permModel)!;
  permListWinVisibleRef.value = true;
}


const reload = () => {
  props.reLoadHandle();
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
