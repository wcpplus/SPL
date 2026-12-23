<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" :append-to-body="true" :with-header="false" size="340px">
    <div class="title">条件查询</div>
    <el-form :model="{}" label-width="auto" style="max-width: 600px">
      <el-form-item label="机构：">
        <el-input :model-value="orgName" readonly placeholder="点击选择机构" @click="orgChooseRef?.openWin(true)">
          <template #append v-if="rules[4].value">
            <el-button icon="Close" @click="clearOrg" />
          </template>
        </el-input>
      </el-form-item>
      <el-form-item label="来源渠道：">
        <el-select v-model="sourceKeys" multiple collapse-tags placeholder="请选择" clearable style="width: 100%;">
          <el-option v-for="s in SOURCE_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="当日状态：">
        <!--天级口径：状态是合并标签串，按"包含"匹配（如选迟到，命中"迟到,加班"）-->
        <el-select v-model="dayStatusKey" placeholder="请选择" clearable style="width: 100%;">
          <el-option v-for="s in DAY_STATUS_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="归属日期：">
        <el-date-picker v-model="workDateRange" type="daterange" value-format="YYYYMMDD" range-separator="至"
          start-placeholder="起" end-placeholder="止" style="width: 100%;" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="onQuery">查询</el-button>
        <el-button type="info" @click="onClear">清除</el-button>
      </el-form-item>
    </el-form>
  </el-drawer>
  <Org_choose ref="orgChooseRef" :choosehandle="onOrgChoose" />
</template>
<script setup lang="ts">
import farmFormUtils from '@/hook/farmFormUtils';
import type { DataRule } from '@/types/commons/DataRule';
import { onMounted, reactive, ref } from 'vue';
import { PageEvent } from '@/types/commons/PageEvent';
import { useEventBus } from '@/hook/useEventBus';
import Org_choose from '@/components/datas/org_choose.vue';
import { DAY_STATUS_OPTIONS, SOURCE_OPTIONS } from '../utils/hrcheckinrecord';

const drawerWin = ref(false);//窗口
const eventBus = useEventBus();//注入页面事件总线
const orgChooseRef = ref();//机构选择器
const orgName = ref('');//机构名（展示）

const sourceKeys = ref<string[]>([]);//来源渠道（多选）
const dayStatusKey = ref('');//当日状态（单选，按包含匹配）
const workDateRange = ref<[string, string] | null>(null);//归属日期区间

/**
 * 查询条件（key 用后端白名单大写 key；区间拆 FROM/TO）
 */
const rules = reactive<DataRule[]>([
  { key: 'SOURCE', value: '', compara: '=' },//0（多选 join 逗号串 → IN）
  { key: 'DAYSTATUS', value: '', compara: 'LIKE' },//1（合并标签串模糊匹配）
  { key: 'WORKDATE_FROM', value: '', compara: '>=' },//2
  { key: 'WORKDATE_TO', value: '', compara: '<=' },//3
  { key: 'ORGID', value: '', compara: '=' },//4（机构树下钻）
]);

const onOrgChoose = (d: { id: string, name: string }) => {
  rules[4].value = d.id;
  orgName.value = d.name;
};
const clearOrg = () => {
  rules[4].value = '';
  orgName.value = '';
};

/**
 * 打开或关闭高级查询窗口
 */
const drawerIs = (isOpen: boolean) => {
  drawerWin.value = isOpen;
};

/**
 * 调用执行查询-事件
 */
const onQuery = () => {
  rules[0].value = sourceKeys.value.join(',');
  rules[1].value = dayStatusKey.value;
  rules[2].value = workDateRange.value ? workDateRange.value[0] : '';
  rules[3].value = workDateRange.value ? workDateRange.value[1] : '';
  eventBus?.emit(PageEvent.data_do_query, farmFormUtils.getRules(rules));
}

/**
 * 清除高级查询条件
 */
const onClear = () => {
  farmFormUtils.clearQueryForm(rules);
  sourceKeys.value = [];
  dayStatusKey.value = '';
  workDateRange.value = null;
  clearOrg();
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
