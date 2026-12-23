<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" :append-to-body="true" :with-header="false" size="300px">
    <div class="title">条件查询</div>
    <el-form :model="rules" label-width="auto" style="max-width: 600px">
      <el-form-item label="名称：">
        <el-input v-model="rules[0].value" />
      </el-form-item>
      <el-form-item label="编码：">
        <el-input v-model="rules[1].value" />
      </el-form-item>
      <el-form-item label="索引码：">
        <el-input v-model="rules[2].value" />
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
import { onMounted, reactive, ref } from 'vue';
import { PageEvent } from '@/types/commons/PageEvent';
import { useEventBus } from '@/hook/useEventBus';
const drawerWin = ref(false);//窗口
const eventBus = useEventBus();//注入页面事件总线
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 将查询条件绑定到表单中（key 用数据库列名大写，后端 DataQuery 直接映射）
 */
const rules = reactive<DataRule[]>([
  { key: 'NAME', value: '', compara: 'like' },//0
  { key: 'CODE', value: '', compara: 'like' },//1
  { key: 'TREECODE', value: '', compara: 'like' },//2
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
  eventBus?.emit(PageEvent.data_do_query, farmFormUtils.getRules(rules));
}
/**
 * 清除高级查询条件
 */
const onClear = () => {
  farmFormUtils.clearQueryForm(rules)
  onQuery();
}

onMounted(() => {
  //注册方法
  eventBus?.on(PageEvent.query_form_open, (data) => {
    drawerIs(data as boolean);//打开高级查询窗口方法
  });
  eventBus?.on(PageEvent.query_form_clear, () => {
    onClear();//清空高级查询表单方法
  });
});
</script>
