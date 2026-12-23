<template>
  <!--知情卡指标叶子：环评挂评价单元下；共评直接挂组下，并以 editors 标记指标/值级填写授权-->
  <div class="csu-leaf">
    <span class="csu-arrow csu-arrow--leaf"></span>
    <span class="csu-leaf-name">{{ gi.indname || gi.indkey || gi.gitemId }}</span>
    <span class="csu-leaf-weight">（权重 {{ gi.weight ?? '—' }}）</span>
    <el-tag v-if="gi.dynamicadd === '1'" size="small" type="info" effect="plain">动态行</el-tag>
    <el-tooltip v-if="shared && gi.editors?.length" placement="top" effect="light">
      <template #content>以下评价人可填写本指标的部分或全部值，具体分工见指标详情</template>
      <span class="csu-editor-list">
        <el-tag v-for="editor in gi.editors" :key="editor" size="small" type="success" effect="plain">
          {{ editor }}
        </el-tag>
      </span>
    </el-tooltip>
    <el-button v-if="hasDetail(gi)" link type="primary" class="csu-detail-button"
      @click="detailVisible = true">指标详情</el-button>
  </div>

  <!--详情使用大弹窗规范件，替代小 popover；内容自然撑高，超过 72vh 时由外壳内容区滚动-->
  <!--纯只读指标说明/计分规则窗：允许点遮罩关闭-->
  <Farm_section_dialog v-model="detailVisible" :title="`指标详情 · ${gi.indname || gi.indkey || gi.gitemId}`"
    width="min(860px, calc(100vw - 16px))" :show-save="false" body-max-height="72vh"
    :close-on-click-modal="true">
    <div class="cst-dialog-body">
      <Farm_dialog_section v-if="hasTip(gi.tipHtml)" title="指标说明">
        <div class="cst-tip-html" v-html="gi.tipHtml"></div>
      </Farm_dialog_section>

      <Farm_dialog_section v-if="gi.values?.length" title="取值与计分规则">
        <div class="cst-table-scroll">
          <table class="cst-pop-table" :class="{ 'is-shared': shared }">
            <thead>
              <tr>
                <th>指标项</th><th>类型</th><th>取值/选项</th>
                <th v-if="shared">可填写评价人</th><th>说明</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="v in gi.values" :key="v.valuekey">
                <td>
                  {{ v.name }}
                  <el-tag v-if="v.assist" size="small" type="info" effect="plain">佐证不计分</el-tag>
                </td>
                <td>{{ v.valuetypeText || v.valuetype }}</td>
                <td>
                  <template v-if="v.options?.length">
                    <span v-for="(o, i) in v.options" :key="i" class="cst-pop-option">
                      {{ o.label }}<i v-if="o.score != null">（{{ o.score }}分）</i>
                    </span>
                  </template>
                  <span v-else-if="v.minval != null || v.maxval != null">
                    范围 [{{ v.minval ?? '−∞' }}, {{ v.maxval ?? '+∞' }}]
                  </span>
                  <span v-else>—</span>
                  <i v-if="v.unit"> {{ v.unit }}</i>
                </td>
                <td v-if="shared">
                  <span v-if="v.editors?.length" class="csu-value-editor-list">
                    <el-tag v-for="editor in v.editors" :key="editor" size="small" effect="plain">
                      {{ editor }}
                    </el-tag>
                  </span>
                  <span v-else>—</span>
                </td>
                <td>{{ v.inputtip || (v.exnames ? '附件：' + v.exnames : '—') }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </Farm_dialog_section>

      <Farm_dialog_section v-if="gi.rule" title="计分公式与规则">
        <div class="cst-rule-list">
          <section v-if="gi.rule.scoreFormula" class="cst-formula-block">
            <div class="cst-rule-caption">
              <span>指标公式</span>
              <el-tag size="small" type="info" effect="plain">{{ gi.rule.scoreFormulaSource }}</el-tag>
            </div>
            <div class="cst-formula-box">
              <template v-for="(part, index) in formulaParts(gi.rule.scoreFormula)" :key="index">
                <span v-if="part.param" class="cst-formula-param">{{ part.text }}</span>
                <span v-else class="cst-formula-text">{{ part.text }}</span>
              </template>
            </div>
          </section>

          <section v-else-if="gi.rule.defaultScoreText" class="cst-default-rule">
            <div class="cst-rule-caption">默认计分</div>
            <div class="cst-default-text">{{ gi.rule.defaultScoreText }}</div>
          </section>

          <section v-if="gi.rule.dynamicAggrText" class="cst-formula-block">
            <div class="cst-rule-caption">动态行聚合</div>
            <div class="cst-formula-box">
              <template v-for="(part, index) in formulaParts(gi.rule.dynamicAggrText)" :key="index">
                <span v-if="part.param" class="cst-formula-param">{{ part.text }}</span>
                <span v-else class="cst-formula-text">{{ part.text }}</span>
              </template>
            </div>
          </section>

          <div v-if="(gi.rule.veto === '1' && gi.rule.vetoJson) || gi.rule.mapJson" class="cst-other-rules">
            <div class="cst-rule-caption">其他计分规则</div>
            <div v-if="gi.rule.veto === '1' && gi.rule.vetoJson" class="cst-other-rule">
              <span class="cst-other-label">跨级加减分</span>
              <span class="cst-other-value">{{ gi.rule.vetoJson }}</span>
            </div>
            <div v-if="gi.rule.mapJson" class="cst-other-rule">
              <span class="cst-other-label">档分覆盖</span>
              <span class="cst-other-value">{{ gi.rule.mapJson }}</span>
            </div>
          </div>
        </div>
      </Farm_dialog_section>
    </div>
    <template #footer>
      <el-button @click="detailVisible = false">关闭</el-button>
    </template>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import type { ConfirmGitemBlock } from '../utils/perfconfirm';

defineOptions({ name: 'PerfconfirmSchemeGitem' });

defineProps<{
  gi: ConfirmGitemBlock;
  /** 共评=true：显示指标/值级评价人编辑授权；环评=false */
  shared: boolean;
}>();

const detailVisible = ref(false);
const hasDetail = (gi: ConfirmGitemBlock): boolean =>
  hasTip(gi.tipHtml) || !!gi.values?.length || !!gi.rule;
const hasTip = (html?: string | null): boolean => {
  if (!html) return false;
  return html.replace(/<[^>]+>/gis, '').replace(/&nbsp;/g, '').trim().length > 0;
};

interface FormulaPart {
  text: string;
  param: boolean;
}

/**后端已把坐标转为【中文标题】；这里仅做展示分词，不改动公式文本与运算顺序*/
function formulaParts(formula: string): FormulaPart[] {
  const parts: FormulaPart[] = [];
  const pattern = /【([^】]+)】/g;
  let last = 0;
  let match: RegExpExecArray | null;
  while ((match = pattern.exec(formula)) !== null) {
    if (match.index > last) {
      parts.push({ text: formula.slice(last, match.index), param: false });
    }
    parts.push({ text: match[1], param: true });
    last = match.index + match[0].length;
  }
  if (last < formula.length) {
    parts.push({ text: formula.slice(last), param: false });
  }
  return parts.filter((part) => part.text.length > 0);
}
</script>

<style scoped>
.csu-leaf {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-height: 34px;
  padding: 5px 12px;
  border-radius: 10px;
  background: var(--el-fill-color-extra-light);
  border: 1px solid var(--el-border-color-lighter);
  margin-top: 6px;
}
.csu-arrow {
  flex: none;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.csu-arrow--leaf {
  visibility: hidden;
  width: 12px;
}
.csu-leaf-name {
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.csu-leaf-weight {
  color: var(--el-color-warning);
  font-size: 13px;
  font-weight: 500;
}
.csu-leaf .csu-detail-button {
  margin-left: auto;
  flex: none;
}
.csu-editor-list,
.csu-value-editor-list {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
}
.cst-dialog-body :deep(.farm-dialog-section) {
  padding-bottom: 16px;
}
.cst-table-scroll {
  width: 100%;
  overflow-x: auto;
}
.cst-pop-table {
  width: 100%;
  min-width: 520px;
  border-collapse: collapse;
  font-size: 12px;
}
.cst-pop-table.is-shared {
  min-width: 720px;
}
.cst-pop-table th,
.cst-pop-table td {
  border: 1px solid var(--el-border-color-lighter);
  padding: 6px 8px;
  text-align: left;
  vertical-align: top;
}
.cst-pop-table th {
  background: var(--el-fill-color-light);
  font-weight: 600;
}
.cst-pop-option {
  display: inline-block;
  margin-right: 10px;
}
.cst-rule-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.cst-formula-block {
  min-width: 0;
}
.cst-rule-caption {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 7px;
  color: var(--el-text-color-primary);
  font-size: 13px;
  font-weight: 600;
}
.cst-formula-box {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  padding: 10px 12px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  line-height: 1.8;
  overflow-wrap: anywhere;
}
.cst-formula-text {
  color: var(--el-text-color-primary);
  font-size: 13px;
  white-space: pre-wrap;
}
.cst-formula-param {
  display: inline-flex;
  align-items: center;
  padding: 1px 7px;
  background: var(--el-fill-color-darker);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 5px;
  color: var(--el-text-color-regular);
  font-size: 12px;
  line-height: 20px;
}
.cst-default-text {
  color: var(--el-text-color-regular);
  font-size: 13px;
  line-height: 1.7;
}
.cst-other-rules {
  padding-top: 10px;
  border-top: 1px dashed var(--el-border-color);
}
.cst-other-rule {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-top: 7px;
  font-size: 12px;
  line-height: 1.7;
}
.cst-other-label {
  flex: none;
  color: var(--el-text-color-secondary);
}
.cst-other-value {
  min-width: 0;
  color: var(--el-text-color-regular);
  overflow-wrap: anywhere;
}
.cst-tip-html {
  max-width: 100%;
  line-height: 1.7;
}
.cst-tip-html img {
  max-width: 100%;
}
</style>
