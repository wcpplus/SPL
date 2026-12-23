<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" title="I am the title2" :append-to-body="true"
    :with-header="false" size="300px">
    <div class="title">条件查询</div>
    <el-form :model="rules" label-width="auto" style="max-width: 600px">
      <el-form-item label="标题：">
        <el-input v-model="rules[0].value" />
      </el-form-item>
      <el-form-item label="名称：">
        <el-input v-model="rules[1].value" />
      </el-form-item>
      <el-form-item label="状态：">
        <el-select v-model="rules[2].value" placeholder="请选择">
          <el-option label="可用" value="1" />
          <el-option label="禁用" value="0" />
        </el-select>
      </el-form-item>
      <el-form-item label="功能类型">
        <el-select v-model="rules[3].value" placeholder="请选择">
          <el-option v-for="key in funcKeys" :key="key" :label="key" :value="key.split(':')[0]" />
        </el-select>
      </el-form-item>

      <el-form-item label="指令类型">
        <el-select v-model="rules[7].value" placeholder="请选择">
          <el-option v-for="key in appKeys" :key="key.key" :label="key.title + ':' + key.key" :value="key.key" />
        </el-select>
      </el-form-item>

      <el-form-item label="BASEURL：">
        <el-input v-model="rules[4].value" />
      </el-form-item>
      <el-form-item label="MODELKEY：">
        <el-input v-model="rules[5].value" />
      </el-form-item>
      <el-form-item label="代理IP：">
        <el-input v-model="rules[6].value" />
      </el-form-item>



      <el-form-item>
        <el-button type="primary" @click="onQuery">查询</el-button>
        <el-button type="info" @click="onClear">清除</el-button>
      </el-form-item>
    </el-form>
  </el-drawer>
</template>
<script setup lang="ts">
import farmFormUtils from '@/hook/farmFormUtils';
import type { DataRule } from '@/types/commons/DataRule';
import type { Emitter, EventType } from 'mitt';
import { inject, onMounted, reactive, ref } from 'vue';
import { PageEvent } from '@/types/commons/PageEvent';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
const drawerWin = ref(false);//窗口
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
import notice from '@/components/msg/FarmNotice';
import farm2Request from '@/service/remoteRequests/Farm2Request';
const appKeys = reactive<{ key?: string; title?: string; funckey?: string }[]>([]);//当前模型功能key对应的实现类，在模型功能key改变时更新
//对实现类信息的封装
type ImplType = {
  title: string;
  note: string;
  funcKey: string;
  className: string;
};
//实现类
const implsMap = new Map<string, Array<ImplType>>();
const funcKeys = reactive<string[]>([]);//实现类型数组
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 将查询条件绑定到表单中
 */
const rules = reactive<DataRule[]>([
  { key: 'TITLE', value: '', compara: 'like' },//0
  { key: 'NAME', value: '', compara: 'like' },//1
  { key: 'STATE', value: '', compara: '=' },//2
  { key: 'FUNCKEY', value: '', compara: 'like' },//3
  { key: 'BASEURL', value: '', compara: 'like' },//4
  { key: 'MODELKEY', value: '', compara: 'like' },//5
  { key: 'PROXYIP', value: '', compara: 'like' },//6
  { key: 'APPKEYS', value: '', compara: 'like' },//7
]);

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 打开或关闭高级查询窗口
 * @param isOpen
 */
const drawerIs = (isOpen: boolean) => {
  drawerWin.value = isOpen;
};
/**
 * 调用执行查询-事件
 */
const onQuery = () => {
  eventBus.emit(PageEvent.data_do_query, farmFormUtils.getRules(rules));
}
/**
 * 清除高级查询条件
 */
const onClear = () => {
  farmFormUtils.clearQueryForm(rules)
  onQuery();
}

/**
 * 加载客户端业务指令类型集
 */
const loadClientAppkeys = () => {
  farm2Request.submit('api/llmclient/appkeys', RequestTypeEnum.post, null).then((response: DataResponse) => {
    const remoteKeys = response.data as Array<{ key: string, title: string }>;
    Object.assign(appKeys, remoteKeys);
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}


/**
 * 获取系统支持的客户端实现类
 */
const loadClientImpls = () => {
  farm2Request.submit('api/llmclient/clients', RequestTypeEnum.post, null).then((response: DataResponse) => {
    const remoteImpls = response.data as Array<ImplType>;
    // 创建 Map，key 为 funcKey，值为对应的数组
    remoteImpls.forEach(item => {
      // 如果 key 已存在，则将当前对象推入数组；否则初始化一个新的数组
      if (implsMap.has(item.funcKey.split(":")[0])) {
        implsMap.get(item.funcKey.split(":")[0])?.push(item);
      } else {
        implsMap.set(item.funcKey.split(":")[0], [item]);
      }
      if (!funcKeys.includes(item.funcKey)) {
        funcKeys.push(item.funcKey);
      }
    });
    //console.log(implsMap);
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}



onMounted(() => {
  //加载枚举类型
  loadClientImpls();
  //加载指令类型
  loadClientAppkeys();

  //注册方法
  eventBus.on(PageEvent.query_form_open, (data) => {
    drawerIs(data as boolean);//打开高级查询窗口方法
  });
  eventBus.on(PageEvent.query_form_clear, () => {
    onClear();//清空高级查询表单方法
  });
});
</script>
