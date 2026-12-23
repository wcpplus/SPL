<template>
  <el-drawer class="farm2-query-form" v-model="drawerWin" title="条件查询" :append-to-body="true" :with-header="false"
    size="300px">
    <div class="title">条件查询</div>
    <el-form :model="rules" label-width="auto" style="max-width: 600px">

      <!-- 开始时间 -->
      <el-form-item label="开始时间：">
        <el-date-picker v-model="rules[0].value" type="date" placeholder="选择开始时间" format="YYYY-MM-DD"
          value-format="YYYYMMDD000000" :default-time="new Date(2000, 0, 1, 0, 0, 0)" style="width: 100%" clearable />
      </el-form-item>

      <!-- 结束时间 -->
      <el-form-item label="结束时间：">
         <el-date-picker v-model="rules[1].value" type="date" placeholder="选择结束时间" format="YYYY-MM-DD"
          value-format="YYYYMMDD235959" :default-time="new Date(2000, 0, 1, 0, 0, 0)" style="width: 100%" clearable />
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
import { ElMessage } from 'element-plus';

const drawerWin = ref(false);//窗口
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 将查询条件绑定到表单中
 * 注意：请根据实际数据库字段名修改 key (例如 'a.create_time', 'a.update_time' 等)
 */
const rules = reactive<DataRule[]>([
  { key: 'a.start_time', value: '', compara: '>=' }, // 0: 开始时间，通常用 >=
  { key: 'a.end_time', value: '', compara: '<=' }    // 1: 结束时间，通常用 <=
]);

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 校验时间格式 YYYYMMDDHHmm (14位数字)
 */
const validateTimeFormat = (val?: string): boolean => {
  if (!val) return true; // 空值允许通过，由后端或业务逻辑决定是否必填
  const reg = /^\d{14}$/;
  return reg.test(val);
};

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
  const startTime = rules[0].value;
  const endTime = rules[1].value;
  if (startTime && !validateTimeFormat(startTime as string)) {
    ElMessage.warning('开始时间格式错误，应为14位数字 (如：202408150118)');
    return;
  }
  if (endTime && !validateTimeFormat(endTime as string)) {
    ElMessage.warning('结束时间格式错误，应为14位数字 (如：202408150118)');
    return;
  }

  if (startTime && endTime && startTime > endTime) {
    ElMessage.warning('开始时间不能晚于结束时间');
    return;
  }

  // 发送查询事件
  eventBus.emit(PageEvent.data_do_query, farmFormUtils.getRules(rules));
};

/**
 * 清除高级查询条件
 */
const onClear = () => {
  farmFormUtils.clearQueryForm(rules);
  // 清除后是否立即触发查询？根据原代码逻辑是触发的
  onQuery();
};

onMounted(() => {
  //注册方法
  eventBus.on(PageEvent.query_form_open, (data) => {
    drawerIs(data as boolean);//打开高级查询窗口方法
  });
  eventBus.on(PageEvent.query_form_clear, () => {
    onClear();//清空高级查询表单方法
  });
});
</script>
