<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" :append-to-body="true" :with-header="false" size="300px">
    <div class="title">条件查询</div>
    <el-form :model="rules" label-width="auto" style="max-width: 600px">
      <el-form-item label="登录名:">
        <el-input v-model="rules[0].value" />
      </el-form-item>
      <el-form-item label="联系方式类型:">
        <el-select v-model="rules[1].value" clearable placeholder="全部">
          <el-option v-for="o in dic.CONTACT_MODEL_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="联系方式值:">
        <el-input v-model="rules[2].value" />
      </el-form-item>
      <el-form-item label="备注:">
        <el-input v-model="rules[3].value" />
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
import dic from '../utils/dictinarys';
const drawerWin = ref(false);
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;

const rules = reactive<DataRule[]>([
  { key: 'LOGINNAME', value: '', compara: 'like' },
  { key: 'MODEL', value: '', compara: '=' },
  { key: 'CONTACT', value: '', compara: 'like' },
  { key: 'NOTE', value: '', compara: 'like' },
]);

const drawerIs = (isOpen: boolean) => { drawerWin.value = isOpen; };
const onQuery = () => { eventBus.emit(PageEvent.data_do_query, farmFormUtils.getRules(rules)); };
const onClear = () => { farmFormUtils.clearQueryForm(rules); onQuery(); };

onMounted(() => {
  eventBus.on(PageEvent.query_form_open, (data) => { drawerIs(data as boolean); });
  eventBus.on(PageEvent.query_form_clear, () => { onClear(); });
});
</script>
