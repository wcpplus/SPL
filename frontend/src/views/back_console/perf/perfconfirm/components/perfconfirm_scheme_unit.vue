<template>
  <!--环评评价单元节点：可折叠，子级=按本单元“填写”白名单过滤后的指标叶子-->
  <div class="csu-tree">
    <div class="csu-row" @click="open = !open">
      <el-icon class="csu-arrow" :class="{ 'is-open': open, 'is-leaf': !gitems.length }">
        <ArrowRight v-if="gitems.length" />
      </el-icon>
      <span class="csu-row-name">{{ unit.unitName || unit.unitId }}</span>
      <span v-if="unit.weight != null" class="csu-row-weight">（权重 {{ unit.weight }}）</span>
      <el-tag size="small" effect="plain">{{ unit.evaltypeText || unit.evaltype }}</el-tag>
      <!--环评仅多评价人时显示评价汇总；指标汇总为真实票内规则-->
      <el-tag v-if="unit.unitAggrText && (unit.rater?.names?.length ?? 0) > 1"
        size="small" type="info" effect="plain">评价汇总：{{ unit.unitAggrText }}</el-tag>
      <el-tag v-if="unit.itemAggrText" size="small" type="info" effect="plain" class="csu-item-aggr-tag">
        指标汇总：{{ unit.itemAggrText }}
      </el-tag>
      <el-tag v-if="unit.anonymous === '1'" size="small" type="info" effect="plain">匿名</el-tag>
    </div>

    <div v-if="open && gitems.length" class="csu-children">
      <PerfconfirmSchemeGitem v-for="gi in gitems" :key="gi.gitemId" :gi="gi" :shared="false" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { ArrowRight } from '@element-plus/icons-vue';
import PerfconfirmSchemeGitem from './perfconfirm_scheme_gitem.vue';
import type { ConfirmUnitBlock, ConfirmGitemBlock } from '../utils/perfconfirm';

defineOptions({ name: 'PerfconfirmSchemeUnit' });

defineProps<{
  unit: ConfirmUnitBlock;
  gitems: ConfirmGitemBlock[];
}>();

const open = ref(true);
</script>

<style scoped>
.csu-tree {
  margin-bottom: 8px;
}
.csu-tree:last-child {
  margin-bottom: 0;
}
.csu-children {
  padding: 6px 0 2px 20px;
  margin-left: 7px;
  border-left: 1px dashed var(--el-border-color);
}
.csu-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-height: 34px;
  padding: 5px 12px;
  border-radius: 10px;
  cursor: pointer;
  background: var(--el-fill-color-lighter);
  border: 1px solid var(--el-border-color-lighter);
  transition: border-color 0.15s, box-shadow 0.15s;
}
.csu-row:hover {
  border-color: var(--el-border-color-hover, #b8c0cc);
  box-shadow: 0 2px 8px rgba(31, 45, 61, 0.06);
}
.csu-row-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.csu-row-weight {
  color: var(--el-color-warning);
  font-size: 13px;
  font-weight: 500;
}
.csu-item-aggr-tag {
  margin-left: auto;
  order: 99;
}
.csu-arrow {
  flex: none;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  transition: transform 0.2s;
}
.csu-arrow.is-open {
  transform: rotate(90deg);
}
.csu-arrow.is-leaf {
  visibility: hidden;
}
</style>
