<template>
  <!-- 盘点精简人员卡片（TR-20）：姓名+岗位+状态小标记；双轨 HR 信息（账号注销回退快照） -->
  <div class="pc" :class="{ resigned: isResigned }" :title="tooltip">
    <span class="pc-name">{{ person.name }}</span>
    <span class="pc-post">{{ person.postname || '—' }}</span>
    <span class="pc-flags">
      <el-tooltip v-for="tag in person.tags || []" :key="tag.tagkey" :content="tag.tagnamesnap">
        <span class="pc-dot pc-dot--talent" :style="{ background: talentTagColor(tag.tagkey) }" />
      </el-tooltip>
      <el-tooltip v-if="person.sourcetype === '2'" content="被拖动过"><span class="pc-dot pc-dot--moved" /></el-tooltip>
      <el-tooltip v-else-if="person.sourcetype === '3'" content="纯人工安置"><span class="pc-dot pc-dot--manual" /></el-tooltip>
      <el-tooltip v-if="hasMiss" content="缺考核数据"><span class="pc-dot pc-dot--miss" /></el-tooltip>
      <el-tooltip v-if="person.accountCanceled" content="账号已注销"><span class="pc-tag pc-tag--canceled">销</span></el-tooltip>
      <el-tooltip v-else-if="isResigned" content="已离职"><span class="pc-tag pc-tag--resigned">离</span></el-tooltip>
    </span>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { talentTagColor } from '../utils/perftreview';
import type { MatrixMemberRow } from '../utils/perftreview';

const props = defineProps<{ person: MatrixMemberRow }>();

const isResigned = computed(() => props.person.empstatus === '3' || props.person.empstatus === '4');
const hasMiss = computed(() => props.person.missx === '2' || props.person.missy === '2');
const tooltip = computed(() =>
  `${props.person.name}（${props.person.memberkey}）\n机构：${props.person.orgname || '—'}\n岗位：${props.person.postname || '—'}`);
</script>

<style scoped>
.pc {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px;
  width: 100%;
  box-sizing: border-box;
  background: #eef3ff;
  border: 1px solid #c8d6f5;
  border-radius: 6px;
  font-size: 13px;
}
.pc.resigned {
  background: #f0f1f3;
  border-color: #d5d8dd;
  opacity: 0.7;
}
.pc-name {
  font-weight: 600;
  color: #2f3b52;
  white-space: nowrap;
}
.pc-post {
  flex: 1;
  color: #8a94a8;
  font-size: 12px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.pc-flags {
  display: flex;
  align-items: center;
  gap: 4px;
}
.pc-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}
.pc-dot--moved { background: #e6a23c; }
.pc-dot--manual { background: #909399; }
.pc-dot--miss { background: #f56c6c; }
.pc-tag {
  font-size: 11px;
  padding: 0 3px;
  border-radius: 3px;
  color: #fff;
}
.pc-tag--canceled { background: #909399; }
.pc-tag--resigned { background: #a8abb2; }
</style>
