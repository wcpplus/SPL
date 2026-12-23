<template>
  <!--F6b 定档时间线（静态步骤条；详设 §2.3/§11.2）：
      数据=trygrade 逐人 timeline；两宿主共用——等次窗测试卡展开行、测试抽屉算分卡得分明细。
      每步=色点（动作语义色）+动作名+（ENTER 时）档徽标+白话原因，下挂规则节点中文路径。-->
  <div v-if="steps && steps.length" class="gtl">
    <div v-for="(s, i) in steps" :key="i" class="gtl-item">
      <div class="gtl-rail">
        <span class="gtl-dot" :style="{ background: meta(s.action).color }"></span>
        <span v-if="i < steps.length - 1" class="gtl-line"></span>
      </div>
      <div class="gtl-body">
        <div class="gtl-head">
          <span class="gtl-action" :style="{ color: meta(s.action).color }">
            {{ meta(s.action).label }}
          </span>
          <el-tag v-if="s.toGrade" size="small" effect="dark" disable-transitions
            class="gtl-grade-tag" :color="gradeColor(s.toGrade)">
            {{ gradeLabel(s.toGrade) }}
          </el-tag>
          <span v-if="stepReason(s)" class="gtl-reason">{{ stepReason(s) }}</span>
        </div>
        <div class="gtl-path" :title="s.nodePath">{{ s.nodePath }}</div>
      </div>
    </div>
  </div>
  <div v-else class="gtl-empty">无定档过程数据</div>
</template>
<script setup lang="ts">
import type { GradeTimelineStep } from '../utils/perfproject';

const props = defineProps<{
  steps: GradeTimelineStep[] | null | undefined;
  /**档字典（ENTER 步 toGrade 渲染色/名；缺省回落裸 key）*/
  grades?: { key: string; name: string; color: string | null }[];
}>();

/*动作语义色：入选=绿、压档/末位=橙（警戒不用红，红留给否决）、同分=蓝、流过=灰、定档=绿*/
const META: Record<string, { label: string; color: string }> = {
  ENTER: { label: '定档', color: '#67c23a' },
  RATIO_KEEP: { label: '比例入选', color: '#67c23a' },
  RATIO_PRESS: { label: '压入后名额', color: '#e6a23c' },
  RATIO_ZERO: { label: '比例名额为 0', color: '#e6a23c' },
  TIED_OVERFLOW: { label: '同分并列保留', color: '#409eff' },
  LAST_DROP: { label: '末位降入', color: '#e6a23c' },
  TIED_LAST: { label: '同分全降', color: '#409eff' },
  QUAL_SKIP: { label: '资格不符流过', color: '#909399' },
};
const meta = (action: string): { label: string; color: string } =>
  META[action] || { label: action, color: '#909399' };

const gradeColor = (key: string): string =>
  props.grades?.find((g) => g.key === key)?.color || '#909399';
const gradeLabel = (key: string): string => {
  const g = props.grades?.find((x) => x.key === key);
  return g ? `${g.key} ${g.name}` : key;
};

const ratioPercent = (ratio: number): string => {
  const percent = ratio * 100;
  return `${Number(percent.toFixed(6))}%`;
};
const roundingLabel = (rounding: string): string => {
  if (rounding === 'CEILING') { return '向上取整'; }
  if (rounding === 'FLOOR') { return '向下取整'; }
  return '四舍五入';
};
/**0 名额优先用结构化证据讲清“比例×人数→取整→0”；旧快照无证据时回落原 reason*/
const stepReason = (s: GradeTimelineStep): string => {
  const e = s.quotaEvidence;
  if (s.action !== 'RATIO_ZERO' || !e) { return s.reason || ''; }
  const grade = e.gradeKey ? `${gradeLabel(e.gradeKey)}档` : '本档';
  return `${grade}比例 ${ratioPercent(e.ratio)} × 参评 ${e.base} 人，`
    + `${roundingLabel(e.rounding)}后名额为 ${e.quota}，本档不取人，流入后续名额`;
};
</script>
<style scoped>
.gtl {
  padding: 4px 2px;
}
.gtl-item {
  display: flex;
  align-items: stretch;
}
.gtl-rail {
  display: flex;
  flex: none;
  flex-direction: column;
  align-items: center;
  width: 14px;
}
.gtl-dot {
  flex: none;
  width: 9px;
  height: 9px;
  margin-top: 6px;
  border-radius: 50%;
}
.gtl-line {
  flex: 1;
  width: 2px;
  min-height: 14px;
  margin: 2px 0;
  background: var(--el-border-color);
}
.gtl-body {
  flex: 1;
  padding: 0 0 12px 8px;
  min-width: 0;
}
.gtl-item:last-child .gtl-body {
  padding-bottom: 2px;
}
.gtl-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 13px;
  line-height: 20px;
}
.gtl-action {
  font-weight: 600;
  white-space: nowrap;
}
.gtl-grade-tag {
  border: none;
}
.gtl-reason {
  color: var(--el-text-color-regular);
}
.gtl-path {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
  word-break: break-all;
}
.gtl-empty {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
</style>
