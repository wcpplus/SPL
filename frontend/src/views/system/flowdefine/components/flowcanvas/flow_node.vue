<template>
  <!--变量工具节点：弱化节点体（圆角+灰底；纯流转=虚线，有规则=实线），结构同普通节点-->
  <div v-if="node.data.nodetype === 'VAR_SET'" class="flow-node-var-wrap">
    <div class="flow-node-var"
      :class="{ 'flow-node-var--set': varRuleCount > 0 }"
      :title="node.data.title + (varRuleCount ? '（' + varRuleCount + ' 条规则）' : '（纯流转）')">
      <el-icon v-if="node.data.icon" :size="14" style="vertical-align: middle;">
        <component :is="node.data.icon" />
      </el-icon>
      <span>{{ node.data.title }}</span>
    </div>
    <!--副标题：N 条规则（0 条=纯流转，不展示回显）-->
    <div v-if="varRuleCount > 0" class="flow-node-sub flow-node-sub--var">{{ varRuleCount }} 条规则</div>
  </div>
  <template v-else>
    <div class="flow-node-title" :class="'skc_' + (node.data.className || 'primary')">
      <el-icon v-if="node.data.icon" :size="16" style="vertical-align: middle;">
        <component :is="node.data.icon" />
      </el-icon>
      {{ node.data.title }}
    </div>
    <!--人工表单节点：副标题摘要（办理按钮+执行人规则）-->
    <div class="flow-node-sub" v-if="node.data.nodetype === 'USER_FORM'">
      <div>{{ actionsName }}<span v-if="isCountersign" class="cs-badge">会签</span></div>
      <div>{{ assigneeName }}</div>
    </div>
    <!--定时等待节点：副标题摘要（延时 N 单位 / 到点时间）-->
    <div class="flow-node-sub" v-if="node.data.nodetype === 'TIMER'">
      <div class="flow-node-sub__tpl" :title="timerSubTitle">{{ timerSubTitle }}</div>
    </div>
    <!--AI 节点：智能应用名 / 模型客户端名-->
    <div class="flow-node-sub" v-if="node.data.nodetype === 'AI_NODE'">
      <div class="flow-node-sub__tpl" :title="aiSubTitle">{{ aiSubTitle }}</div>
    </div>
    <!--业务动作节点：动作标题；未配置动作时红色警示（允许先规划后配置，发布期后端硬拦）-->
    <div class="flow-node-sub" v-if="node.data.nodetype === 'BIZ_ACTION'">
      <div v-if="bizActionMissing" class="flow-node-sub__tpl flow-node-sub__tpl--warn"
        title="未配置业务动作，发布前须补选">⚠ 未配置业务动作</div>
      <div v-else class="flow-node-sub__tpl" :title="bizActionSubTitle">{{ bizActionSubTitle }}</div>
    </div>
    <!--事件触发节点：对象·动作-->
    <div class="flow-node-sub" v-if="node.data.nodetype === 'EVENT_TRIGGER'">
      <div class="flow-node-sub__tpl" :title="eventSubTitle">{{ eventSubTitle }}</div>
    </div>
  </template>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//流程画布节点渲染（vue-flow #node-default slot 内使用；改自 aiflow_flow_node.vue）
import { computed, inject, type PropType } from 'vue';
import type { FlowNodeParas } from './utils/flowTypes';

/**画布级元数据（flow_canvas provide；元数据缺席时副标题退回 ID）*/
interface NodeMeta {
  aiApps: { keyid: string; name: string }[];
  llmClients: { id: string; title: string }[];
  bizActions: { actionKey: string; title: string }[];
  eventObjects: { key: string; title: string; actions: { key: string; title: string }[] }[];
}
const nodeMeta = inject<NodeMeta>('flowNodeMeta', {
  aiApps: [], llmClients: [], bizActions: [], eventObjects: [],
});

const props = defineProps({
  node: {
    type: Object as PropType<{ data: { title: string; className: string; icon: string; nodetype: string; paras?: FlowNodeParas } }>,
    required: true,
  }
});

const actionsName = computed(() => {
  const acts = props.node.data.paras?.actions || [];
  return acts.length === 0 ? '提交' : acts.map(a => a.label).join('/');
});

/**会签节点标记*/
const isCountersign = computed(
  () => props.node.data.paras?.countersign === '1');

const ASSIGNEE_NAMES: { [key: string]: string } = {
  USER: '指定人员', ROLE: '指定角色', POSITION: '指定岗位', MANAGER: '汇报对象',
  STARTER: '发起人本人', DUTY_UPORG: '上级机构职务',
};
const assigneeName = computed(() =>
  ASSIGNEE_NAMES[props.node.data.paras?.assigneeRule || 'MANAGER'] || '汇报对象');

/**变量规则数（决定圆点实心/空心） */
const varRuleCount = computed(() => props.node.data.paras?.varRules?.length || 0);

const TIMER_UNIT_NAMES: { [key: string]: string } = { S: '秒', M: '分', H: '时', D: '天' };
/**TIMER 节点副标题：四模式摘要；空值显示 ? 提示未配置 */
const timerSubTitle = computed(() => {
  const paras = props.node.data.paras;
  switch (paras?.timerMode) {
    case 'DATETIME':
      return '指定 ' + (paras.atTimeTpl || '?');
    case 'DAILY':
      //HHmm → HH:mm 展示
      return '每日 ' + (paras.dailyTime
        ? paras.dailyTime.slice(0, 2) + ':' + paras.dailyTime.slice(2) : '?');
    case 'TEMPLATE':
      return '模板 ' + (paras.timeTemplate || '?');
    default: {
      const unit = TIMER_UNIT_NAMES[paras?.delayUnit || 'D'] || '天';
      return '延时 ' + (paras?.delayTpl || '?') + ' ' + unit;
    }
  }
});

/**AI 节点副标题：APP=应用名 / CHAT=模型客户端名（AUTO=自动适配）*/
const aiSubTitle = computed(() => {
  const paras = props.node.data.paras;
  if (!paras?.aiMode) { return '未配置'; }
  if (paras.aiMode === 'APP') {
    const app = nodeMeta.aiApps.find(a => a.keyid === paras.appId);
    return '应用：' + (app?.name || paras.appId || '?');
  }
  if (paras.llmClientId === 'AUTO' || !paras.llmClientId) {
    return '模型：自动适配';
  }
  const client = nodeMeta.llmClients.find(c => c.id === paras.llmClientId);
  return '模型：' + (client?.title || paras.llmClientId);
});

/**业务动作副标题：动作标题（取不到退回 actionKey）；未配置走红色警示行*/
const bizActionMissing = computed(() => !props.node.data.paras?.actionKey);
const bizActionSubTitle = computed(() => {
  const key = props.node.data.paras?.actionKey;
  if (!key) { return '未配置'; }
  return nodeMeta.bizActions.find(a => a.actionKey === key)?.title || key;
});

/**事件触发副标题：对象名·动作名（取不到退回原始码）*/
const eventSubTitle = computed(() => {
  const paras = props.node.data.paras;
  const objectKey = paras?.eventObject || '';
  const actionKey = paras?.eventAction || '';
  if (!objectKey && !actionKey) { return '未配置'; }
  const obj = nodeMeta.eventObjects.find(o => o.key === objectKey);
  const action = obj?.actions.find(a => a.key === actionKey);
  const objectName = obj?.title || objectKey || '默认';
  const actionName = action?.title || actionKey || '默认';
  return objectName + '·' + actionName;
});
</script>
<style scoped>
.flow-node-title {
  padding: 14px 12px;
  max-width: 200px;
  min-width: 120px;
  font-size: 15px;
  font-weight: 400;
  text-align: center;
}
.flow-node-sub {
  background-color: #ffffff;
  max-width: 200px;
  text-align: center;
  padding: 6px 10px;
  color: #999999;
  font-size: 11px;
  line-height: 1.5;
}
.skc_primary {
  background-color: var(--el-color-primary);
  color: white;
}
.skc_success {
  background-color: var(--el-color-success);
  color: white;
}
.skc_info {
  background-color: var(--el-color-info);
  color: white;
}
/*事件触发节点：warning 琥珀色（Bell 通知/触发语义）*/
.skc_event-trigger {
  background-color: var(--el-color-warning);
  color: white;
}
.skc_warning {
  background-color: #7C6DBA;
  color: white;
}
/*定时等待节点：青色 teal（时钟/等待语义；避开 START 翠绿与其他节点色）*/
.skc_timer {
  background-color: #13a4b4;
  color: white;
}
/*会签小角标*/
.cs-badge {
  display: inline-block;
  margin-left: 4px;
  padding: 0 5px;
  font-size: 10px;
  line-height: 16px;
  color: #fff;
  background-color: #7c6dba;
  border-radius: 8px;
  vertical-align: middle;
}
.flow-node-sub__tpl {
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/*未配置警示（业务动作可后补配置）：红字提醒，发布前须补齐*/
.flow-node-sub__tpl--warn {
  color: var(--el-color-danger);
  font-weight: 600;
}

/*变量工具节点包裹：节点体+副标题居中堆叠*/
.flow-node-var-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
}
/*变量工具节点：弱化节点体（圆角浅灰；纯流转=虚线，有规则=实线加深）——形状同普通节点，视觉不抢眼*/
.flow-node-var {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 10px 14px;
  min-width: 110px;
  max-width: 200px;
  font-size: 13px;
  color: #606266;
  background-color: #f4f4f5;
  border: 1px dashed #909399;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.15s ease;
}
/*有赋值规则：边框改实线、字色进一步加深（区分纯流转；背景仍浅灰保持弱化）*/
.flow-node-var--set {
  border-style: solid;
  border-color: #606266;
  color: #303133;
}
/*VAR_SET 副标题：贴合节点体宽度居中，去掉白底（节点体本身浅灰）*/
.flow-node-sub--var {
  max-width: 200px;
  background-color: transparent;
  padding: 4px 6px 0;
}
</style>
