<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" :append-to-body="true" :with-header="false" size="300px">
    <div class="title">条件查询</div>
    <el-form :model="rules" label-width="auto" style="max-width: 600px">
      <el-form-item label="注册名称：">
        <el-input v-model="rules[0].value" placeholder="注册名称模糊" />
      </el-form-item>
      <el-form-item label="主体类型：">
        <el-select v-model="rules[1].value" placeholder="请选择" clearable style="width: 100%;">
          <el-option v-for="o in SUBJECT_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态：">
        <el-select v-model="rules[2].value" placeholder="请选择" clearable style="width: 100%;">
          <el-option label="启用" value="1" />
          <el-option label="停用" value="0" />
        </el-select>
      </el-form-item>
      <el-form-item label="事件绑定：">
        <el-select v-model="rules[3].value" placeholder="请选择" clearable style="width: 100%;">
          <el-option label="已绑定事件" value="BOUND" />
          <el-option label="未绑定事件" value="UNBOUND" />
        </el-select>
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
import { SUBJECT_OPTIONS } from '../utils/perfdataregister';
const drawerWin = ref(false);//窗口
const eventBus = useEventBus();//注入页面事件总线

/**
 * 查询条件（key 用数据库列名大写，后端 DataQuery 直接映射）。
 * 事件绑定无独立列，BOUND/UNBOUND 由页面在提交前翻译为 EVENTKEY 的 IS NOT NULL/IS NULL 规则。
 */
const rules = reactive<DataRule[]>([
  { key: 'REGNAME', value: '', compara: 'like' },//0
  { key: 'SUBJECTTYPE', value: '', compara: '=' },//1
  { key: 'STATE', value: '', compara: '=' },//2
  { key: 'EVENTBIND', value: '', compara: '=' },//3 页面翻译，不直接下发
]);

const drawerIs = (isOpen: boolean) => {
  drawerWin.value = isOpen;
};
const onQuery = () => {
  //getRules 返回 DataQuery（{rules: [...]}），EVENTBIND 是前端翻译位不下发
  const built = farmFormUtils.getRules(rules);
  built.rules = (built.rules ?? []).filter((r: DataRule) => r.key !== 'EVENTBIND');
  const bind = rules[3].value;
  if (bind === 'BOUND') {
    built.rules.push({ key: 'EVENTKEY', value: 'NULL', compara: 'IS NOT' });
  } else if (bind === 'UNBOUND') {
    built.rules.push({ key: 'EVENTKEY', value: 'NULL', compara: 'IS' });
  }
  eventBus?.emit(PageEvent.data_do_query, built);
};
const onClear = () => {
  farmFormUtils.clearQueryForm(rules);
  onQuery();
};

onMounted(() => {
  eventBus?.on(PageEvent.query_form_open, (data) => {
    drawerIs(data as boolean);
  });
  eventBus?.on(PageEvent.query_form_clear, () => {
    onClear();
  });
});
</script>
