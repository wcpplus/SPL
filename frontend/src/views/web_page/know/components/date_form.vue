<template>
  <div style="display: flex;margin-top: 10px;">
    <el-date-picker v-model="validDateRef" type="daterange" unlink-panels range-separator="有效期" start-placeholder="开始"
      end-placeholder="截止" size="default" />
    <div style="width: 32px;" v-if="!props.widthFull">
    </div>
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from 'vue';
import farmTimeUtils from '@/hook/farmTimeUtils.ts'
const validDateRef = ref([] as Array<Date>);
const props = defineProps({
  widthFull: {
    type: Boolean, // 是否宽屏展示
    required: false,
    default: false,
  },
  validitys: {
    type: String, // 指定类型为 SkcTag 数组
    required: false,                // 必填
  },
  validitye: {
    type: String, // 指定类型为 SkcTag 数组
    required: false,                // 必填
  }

});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const getDates = () => {
  if (validDateRef.value && validDateRef.value.length == 2) {
    return [farmTimeUtils.dateTo14DigitString(new Date(validDateRef.value[0])),
    farmTimeUtils.dateTo14DigitString(new Date(validDateRef.value[1]))]
  } else {
    return ['', '']
  }
}
const setDates = () => {
  if (props.validitys && props.validitys.length === 14) {
    const date = farmTimeUtils.digitString14ToDate(props.validitys);
    if (date) {
      validDateRef.value[0] = date;
    }
  }
  if (props.validitye && props.validitye.length === 14) {
    const date = farmTimeUtils.digitString14ToDate(props.validitye);
    if (date) {
      validDateRef.value[1] = date;
    }
  }
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  setDates();
});
defineExpose({
  getDates, setDates
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
