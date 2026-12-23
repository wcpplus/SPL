<template>
  <!--
  知识导入
  <skcknow_import title="知识导入" ref="knowImportRef"></skcknow_import>
  import skcknow_import from './components/skcknow_import.vue';
  const knowImportRef = ref();
  -->
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="500px">
    <div class="title">用户模型测试</div>
    <div>
      <el-form :model="form" label-width="auto" ref="ruleFormRef">
        <el-form-item label="登录名" prop="loginName" :rules="v.getRules(true)">
          <el-input v-model="form.loginName" placeholder="请录入用户登录名,NONE时无用户" />
        </el-form-item>
        <el-form-item label="指令类型" prop="appkey" :rules="v.getRules(true)">
          <el-select v-model="form.appkey" placeholder="请选择指令类型">
            <el-option v-for="item in appKeys" :key="item.key" :label="'对话:' + item.title" :value="item.key" />
            <el-option :label="'向量:通用模型'" value="EMBEDDING" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button v-loading="isLoading" type="primary" @click="onSubmitForm(onTest)">测试获取模型</el-button>
        </el-form-item>
      </el-form>
    </div>
    <div style="padding: 20px;border:1px dotted #999999;margin: 20px;border-radius: 1em;background-color: #eeeeee;" v-if="logs.length > 0">
      <div v-for="log, index in logs" :key="index">
        {{ log }}
      </div>
      <el-button v-loading="isLoading" type="warning" size="small" style="width: 100%;margin-top: 20px;" @click="logs.length=0">清空</el-button>
    </div>
  </el-drawer>
</template>
<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
const form = reactive({
  loginName: '',
  appkey: '',
});
const appKeys = reactive<{ key?: string; title?: string; funckey?: string }[]>([]);//当前模型功能key对应的实现类，在模型功能key改变时更新
const ruleFormRef = ref()//表单对象（可调用验证表单，清空表单方法）
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
});
const isLoading = ref(false);
const logs = reactive([]);
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 加载客户端业务指令类型集
 */
const loadClientAppkeys = () => {
  farm2Request.submit('api/llmclient/appkeys', RequestTypeEnum.post).then((response: DataResponse) => {
    const remoteKeys = response.data as Array<{ key: string, title: string }>;
    Object.assign(appKeys, remoteKeys);  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

/**
 * 提交测试
 */
const onTest = () => {
  farm2Request.submit('api/llmclient/usertest', RequestTypeEnum.post, isLoading, { appkey: form.appkey, loginName: form.loginName }).then((response: DataResponse) => {
    Object.assign(logs, response.data);
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (isOpen: boolean) => {
  formCtrl.isDrawerOpen = isOpen;
}


/**
 * 校验表单，准备提交
 * @param func
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  loadClientAppkeys();
})
// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
