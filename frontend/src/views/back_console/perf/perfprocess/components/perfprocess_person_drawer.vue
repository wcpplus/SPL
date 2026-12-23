<template>
  <el-drawer v-model="visible" :title="drawerTitle" size="620px" append-to-body destroy-on-close
    style="background-color: var(--el-skc-theme-body-back-c);">
    <div v-if="sheet" class="ppd-body">
      <el-descriptions :column="2" border size="small" class="ppd-desc">
        <el-descriptions-item label="被考核人">{{ sheet.OBJNAME || sheet.OBJKEY || '—' }}</el-descriptions-item>
        <el-descriptions-item label="登录名">{{ sheet.OBJKEY || '—' }}</el-descriptions-item>
        <el-descriptions-item label="考核周期">{{ cycleName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="周期区间">{{ formatD8(cycleBegin) }} 至 {{ formatD8(cycleEnd) }}</el-descriptions-item>
      </el-descriptions>

      <!--L2：两条时间线各自按读点码整区显隐，半权限管理员看不到的区不渲染，杜绝渲染后 403-->
      <Farm_dialog_section v-if="canQueryCheckin" title="过程沟通（员工本人登记，管理员只读）">
        <Perfcheckin_timeline mode="admin" :sheet-id="sheet.ID" />
      </Farm_dialog_section>
      <el-alert v-else type="info" :closable="false" show-icon
        title="你没有过程沟通查看权限（perfCheckin.query），该区域已隐藏" class="ppd-no-perm" />

      <Farm_dialog_section v-if="canQueryKeyevent">
        <template #title>
          <span class="ppd-sec-title">
            关键事件（管理员功过账）
            <el-popover placement="top" :width="360" trigger="hover" popper-class="ppd-help-pop">
              <template #reference>
                <el-icon class="ppd-help-icon"><InfoFilled /></el-icon>
              </template>
              <div class="ppd-help">
                <p class="ppd-help__p">
                  <b>用途</b>：记录员工考核期内的关键功过，如客户表扬、救火立功、客户投诉、重大处罚等。
                </p>
                <p class="ppd-help__p">
                  <b>如何影响考核</b>：项目等次规则可用 has_event 条件引用事件（例如“存在重大处罚，本周期最高评 B 档”）；
                  项目未配置事件条件时，事件仅作评价参考，不参与算分。类型选“普通功过”的记录不进公式判断。
                </p>
                <p class="ppd-help__p">
                  <b>登记纪律</b>：仅管理员可登记、修改、删除，每次变动都留审计记录；
                  员工在评分窗只读查看，匿名评价中不显示本区域。
                </p>
              </div>
            </el-popover>
          </span>
        </template>
        <Perfkeyevent_timeline mode="admin" :sheet-id="sheet.ID"
          :cycle-begin="cycleBegin" :cycle-end="cycleEnd" />
      </Farm_dialog_section>
      <el-alert v-else type="info" :closable="false" show-icon
        title="你没有关键事件查看权限（perfKeyevent.query），该区域已隐藏" class="ppd-no-perm" />
    </div>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import { usePermission } from '@/hook/usePermission';
import { formatD8, type ProcessSheetRow } from '../utils/perfprocess';
import Perfcheckin_timeline from './perfcheckin_timeline.vue';
import Perfkeyevent_timeline from './perfkeyevent_timeline.vue';

const props = defineProps<{
  modelValue: boolean;
  sheet: ProcessSheetRow | null;
  cycleName?: string | null;
  cycleBegin?: string | null;
  cycleEnd?: string | null;
}>();
const emit = defineEmits<{
  'update:modelValue': [boolean];
}>();

const { hasPerm } = usePermission();
const canQueryCheckin = computed(() => hasPerm('perfCheckin.query'));
const canQueryKeyevent = computed(() => hasPerm('perfKeyevent.query'));

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
});

const drawerTitle = computed(() => {
  const name = props.sheet?.OBJNAME || props.sheet?.OBJKEY || '';
  return `过程数据：${name}`;
});
</script>

<style scoped>
.ppd-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 0 4px;
}

.ppd-desc {
  margin-bottom: 4px;
}

.ppd-no-perm {
  margin: 4px 0;
}

.ppd-sec-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.ppd-help-icon {
  color: var(--el-text-color-secondary);
  font-size: 15px;
  cursor: help;
}

.ppd-help-icon:hover {
  color: var(--el-color-primary);
}
</style>

<!--popover teleport 到 body，scoped 不随组件，用全局类名-->
<style>
.ppd-help-pop {
  line-height: 1.7;
}
.ppd-help-pop .ppd-help__p {
  margin: 0 0 8px;
  font-size: 12.5px;
  color: var(--el-text-color-regular);
}
.ppd-help-pop .ppd-help__p:last-child {
  margin-bottom: 0;
}
.ppd-help-pop b {
  color: var(--el-text-color-primary);
}
</style>
