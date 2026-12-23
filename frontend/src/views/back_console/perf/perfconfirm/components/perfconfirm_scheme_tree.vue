<template>
  <!--知情卡组树：聚合组递归；环评组挂评价人→指标；共评组直接挂指标及编辑授权标签-->
  <div class="cst-tree">
    <div class="cst-row" :class="`cst-row--${node.grouptype === '1' ? 'agg' : 'eval'}`" @click="toggle">
      <el-icon class="cst-arrow" :class="{ 'is-open': open, 'is-leaf': !hasChildren }">
        <ArrowRight v-if="hasChildren" />
      </el-icon>
      <span class="cst-row-name">{{ node.groupName || node.groupId }}</span>
      <span v-if="node.weight != null" class="cst-row-weight">（权重 {{ node.weight }}）</span>
      <el-tooltip v-if="node.grouptype === '2' || node.grouptype === '4'"
        placement="top" effect="light" popper-class="cst-mode-pop">
        <template #content>
          <template v-if="node.grouptype === '2'">
            <div>每个评价人独立填写并形成评价票。</div>
            <div>指标先汇总为票内得分，多票再按配置汇总为单元分，最后进入组总分。</div>
          </template>
          <template v-else>
            <div>多人共同维护同一份当前填写结果。</div>
            <div>指标项按组级汇总规则一次算出组分，不生成评价人票分和单元分。</div>
          </template>
        </template>
        <el-tag size="small" :type="node.grouptype === '4' ? 'success' : 'primary'"
          effect="dark" class="cst-mode-tag" @click.stop>
          {{ node.grouptype === '4' ? '共评' : '环评' }}
        </el-tag>
      </el-tooltip>
      <el-tag v-if="node.childAggrText" size="small" type="info" effect="plain" class="cst-aggr-tag">
        汇总：{{ node.childAggrText }}
      </el-tag>
    </div>

    <!--聚合组递归子组；环评挂评价单元；共评直接挂指标，评价人仅是指标/值的编辑授权标签-->
    <div v-if="open && hasChildren" class="cst-children">
      <template v-if="node.grouptype === '1'">
        <PerfconfirmSchemeTree v-for="child in node.children" :key="child.groupId" :node="child" :level="level + 1" />
      </template>
      <template v-else-if="node.grouptype === '4'">
        <PerfconfirmSchemeGitem v-for="gi in node.gitems ?? []" :key="gi.gitemId" :gi="gi" :shared="true" />
      </template>
      <template v-else>
        <PerfconfirmSchemeUnit v-for="u in node.units" :key="u.unitId" :unit="u" :gitems="u.gitems ?? []" />
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * 知情卡组树递归节点（2026-11-15 统一折叠树改版）。
 * 聚合组（1）子级仍是组；环评组（2）展开评价单元；共评组（4）直接展开指标项。
 * 行式节点、无卡片底色，层级靠缩进+虚线引导，默认全展开。
 */
import { computed, ref } from 'vue';
import { ArrowRight } from '@element-plus/icons-vue';
import type { ConfirmGroupNode } from '../utils/perfconfirm';
import PerfconfirmSchemeUnit from './perfconfirm_scheme_unit.vue';
import PerfconfirmSchemeGitem from './perfconfirm_scheme_gitem.vue';

defineOptions({ name: 'PerfconfirmSchemeTree' });

const props = withDefaults(defineProps<{
  node: ConfirmGroupNode;
  level?: number;
}>(), { level: 0 });

const open = ref(true);
const hasChildren = computed(() => {
  if (props.node.grouptype === '1') {
    return !!props.node.children?.length;
  }
  if (props.node.grouptype === '4') {
    return !!props.node.gitems?.length;
  }
  return !!props.node.units?.length;
});
const toggle = () => {
  if (hasChildren.value) {
    open.value = !open.value;
  }
};
</script>

<style scoped>
.cst-tree {
  user-select: none;
  margin-bottom: 8px;
}
.cst-tree:last-child {
  margin-bottom: 0;
}
/*子级缩进：左侧虚线引导，右缘对称留白*/
.cst-children {
  padding: 6px 0 2px 20px;
  margin-left: 7px;
  border-left: 1px dashed var(--el-border-color);
}
/*统一卡片节点*/
.cst-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-height: 36px;
  padding: 6px 12px;
  border-radius: 10px;
  cursor: pointer;
  transition: border-color 0.15s, box-shadow 0.15s, background-color 0.15s;
}
/*聚合组：浅蓝填充卡（层级最高，视觉最重）*/
.cst-row--agg {
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-7);
}
/*评价组：浅灰卡+主蓝左条（强度低于聚合组）*/
.cst-row--eval {
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-color-primary-light-7);
  border-left: 3px solid var(--el-color-primary);
}
.cst-row:hover {
  box-shadow: 0 2px 8px rgba(31, 45, 61, 0.08);
}
.cst-row--agg .cst-row-name {
  font-weight: 700;
  color: var(--el-color-primary-dark-2, var(--el-color-primary));
}
.cst-row--eval .cst-row-name {
  font-weight: 600;
  color: var(--el-color-primary);
}
.cst-arrow {
  flex: none;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  transition: transform 0.2s;
}
.cst-arrow.is-open {
  transform: rotate(90deg);
}
/*叶子占位，保持名称与父级对齐*/
.cst-arrow.is-leaf {
  visibility: hidden;
}
.cst-row-name {
  font-size: 13px;
}
.cst-row-weight {
  color: var(--el-color-warning);
  font-size: 13px;
  font-weight: 500;
}
.cst-mode-tag {
  cursor: help;
}
.cst-aggr-tag {
  margin-left: auto;
}
</style>

<!--tooltip teleport 到 body，使用唯一类名限定说明文字宽度-->
<style>
.cst-mode-pop {
  max-width: 400px;
  line-height: 1.7;
}
</style>
