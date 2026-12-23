<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" title="I am the title2" :append-to-body="true"
    :with-header="false" size="300px">
    <div class="title">条件查询</div>
    <el-form :model="rules" label-width="auto" style="max-width: 600px">
      <el-form-item v-if="false" label="渠道:">
        <el-input v-model="rules[0].value" />
      </el-form-item>
      <el-form-item label="外部ID:">
        <el-input v-model="rules[1].value" />
      </el-form-item>
      <el-form-item label="外部姓名:">
        <el-input v-model="rules[2].value" />
      </el-form-item>
      <el-form-item label="本地登录名:">
        <el-input v-model="rules[3].value" />
      </el-form-item>
      <el-form-item v-if="false" label="备注:">
        <el-input v-model="rules[4].value" />
      </el-form-item>
      <!-- 远程状态：STATE 原始字段（1=正常 9=已失效），区别于列表里混合绑定态的"同步状态"展示 -->
      <el-form-item label="远程状态:">
        <el-select v-model="rules[5].value" clearable placeholder="全部">
          <el-option label="正常" value="1" />
          <el-option label="已失效" value="9" />
        </el-select>
      </el-form-item>
      <!-- 绑定状态：LOGINNAME 是否为空派生（虚拟条件，后端展开为 IS NULL/IS NOT NULL 片段） -->
      <el-form-item label="绑定状态:">
        <el-select v-model="rules[6].value" clearable placeholder="全部">
          <el-option label="已绑定" value="1" />
          <el-option label="未绑定" value="0" />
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
import type { Emitter, EventType } from 'mitt';
import { inject, onMounted, reactive, ref } from 'vue';
import { PageEvent } from '@/types/commons/PageEvent';
const drawerWin = ref(false);
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;

const rules = reactive<DataRule[]>([
  { key: 'SOURCE', value: '', compara: 'like' },
  { key: 'EXUSERID', value: '', compara: 'like' },
  { key: 'EXNAME', value: '', compara: 'like' },
  { key: 'LOGINNAME', value: '', compara: 'like' },
  { key: 'NOTE', value: '', compara: 'like' },
  { key: 'STATE', value: '', compara: '=' },
  { key: 'BINDSTATE', value: '', compara: '=' },
]);

const drawerIs = (isOpen: boolean) => {
  drawerWin.value = isOpen;
};
const onQuery = () => {
  eventBus.emit(PageEvent.data_do_query, farmFormUtils.getRules(rules));
}
const onClear = () => {
  farmFormUtils.clearQueryForm(rules);
  onQuery();
}

onMounted(() => {
  eventBus.on(PageEvent.query_form_open, (data) => {
    drawerIs(data as boolean);
  });
  eventBus.on(PageEvent.query_form_clear, () => {
    onClear();
  });
});
</script>
