<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" :append-to-body="true" :with-header="false" size="300px">
    <div class="title">条件查询</div>
    <el-form :model="rules" label-width="auto" style="max-width: 600px">
      <el-form-item label="标题：">
        <el-input v-model="rules[0].value" />
      </el-form-item>
      <el-form-item label="类型：">
        <el-select v-model="rules[1].value" placeholder="请选择" clearable style="width: 100%;">
          <el-option v-for="node in typeOptions" :key="node.value" :label="node.label" :value="node.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="计划日期：">
        <el-date-picker v-model="rules[2].value" type="date" value-format="YYYYMMDD" placeholder="请选择日期"
          style="width: 100%;" />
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

//类型枚举项（与数据库 TYPE 列 COMMENT 一致：1日常、2重点、3临时）
const typeOptions = [
  { value: '1', label: '日常' },
  { value: '2', label: '重点' },
  { value: '3', label: '临时' },
];

/**
 * 将查询条件绑定到表单中（key 用数据库列名大写，后端 DataQuery 直接映射）
 */
const rules = reactive<DataRule[]>([
  { key: 'TITLE', value: '', compara: 'like' },//0
  { key: 'TYPE', value: '', compara: '=' },//1
  { key: 'PLANDATE', value: '', compara: '=' },//2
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
