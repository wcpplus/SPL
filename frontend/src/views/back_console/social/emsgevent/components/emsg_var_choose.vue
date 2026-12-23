<template>
  <el-dialog v-model="isOpen" title="插入变量" width="520px" append-to-body
    :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
    <el-input v-model="filterText" placeholder="搜索变量名称 / 占位符" prefix-icon="Search" clearable
      style="margin-bottom: 10px;" />
    <div class="var-choose-body">
      <template v-for="group in filteredGroups" :key="group.key">
        <div class="var-group-title">{{ group.title }}</div>
        <div v-for="leaf in group.children" :key="leaf.token" class="var-leaf"
          @click="pick(leaf)">
          <span class="var-label">{{ leaf.label }}</span>
          <el-tag v-if="leaf.type" size="small" effect="plain" class="var-type">{{ leaf.type }}</el-tag>
          <span class="var-token" :title="leaf.token">{{ leaf.token }}</span>
        </div>
      </template>
      <el-empty v-if="filteredGroups.length === 0" description="暂无匹配变量" :image-size="60" />
    </div>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//事件消息模板插入变量：通用变量 + 当前事件定义的自定义参数（中文名）+ 知识链接整段（KNOW 专属）
//+ 通用深链（v0.18.0 F3：[LINK:路径:文案] 骨架；带 task_id 的事件追加待办直达预置项）。
import { computed, ref } from 'vue';
import notice from '@/components/msg/FarmNotice';

interface ParamMeta { key: string; title: string; type: string }
interface VarLeaf { label: string; token: string; type?: string }
interface VarGroup { key: string; title: string; children: VarLeaf[] }

const props = defineProps({
  /**当前事件的自定义参数（无参数传空数组） */
  params: { type: Array as () => ParamMeta[], default: () => [] },
  /**当前事件对象类型码（知识链接组仅 KNOW 对象有效，避免插入死链） */
  objecttype: { type: String, default: '' },
  /**选中回调：{ placeholder } */
  choosehandle: { type: Function, required: true },
});

const isOpen = ref(false);
const filterText = ref('');

//通用变量（与后端 SkcEmsgTemplateFlagEnum 占位符一致）
const GENERAL_VARS: VarLeaf[] = [
  { label: '操作用户名称', token: '{USER_NAME}' },
  { label: '操作用户key', token: '{USER_KEY}' },
  { label: '操作对象名称', token: '{OBJ_NAME}' },
  { label: '操作对象类型', token: '{OBJ_TYPE}' },
  { label: '操作对象ID', token: '{OBJ_ID}' },
  { label: '动作名称', token: '{ACTION_NAME}' },
  { label: '事件发生时间', token: '{TIME}' },
  { label: '事件主题', token: '{SUBJECT}' },
  { label: '事件描述', token: '{CONTENT}' },
  { label: '对象所属人名称', token: '{OBJ_USER_NAME}' },
  { label: '对象所属人key', token: '{OBJ_USER_KEY}' },
];

const groups = computed<VarGroup[]>(() => {
  const result: VarGroup[] = [
    { key: 'general', title: '事件通用变量', children: GENERAL_VARS },
  ];
  if (props.params.length > 0) {
    result.push({
      key: 'custom', title: '事件自定义参数',
      children: props.params.map(p => ({ label: p.title || p.key, token: '{p:' + p.key + '}', type: p.type })),
    });
  }
  //知识链接：仅 KNOW 对象可用，否则插入后会拼成指向非知识对象的死链
  if (props.objecttype === 'KNOW') {
    result.push({
      key: 'link', title: '知识链接',
      children: [{ label: '知识链接', token: '[KNOW:{OBJ_ID}:{OBJ_NAME}]' }],
    });
  }
  //通用深链（v0.18.0 F3）：按事件给出插入即用的预置项（默认路由取自 migration 菜单种子；
  //改过菜单 MENUKEY 的环境插入后手动调整），骨架项供高级用户自定义
  const deepLinkChildren: VarLeaf[] = [];
  //带 task_id 参数的事件（流程任务临期/超期/待办到达）：待办直达，点开原地弹办理窗（免配路径）
  if (props.params.some(p => p.key === 'task_id')) {
    deepLinkChildren.push({
      label: '待办直达（点开即弹办理窗）',
      token: '[TASK:{p:task_id}:去办理]',
    });
  }
  //人事类事件：员工管理直达
  if (props.objecttype === 'USER' || props.objecttype === 'ORG') {
    deepLinkChildren.push({ label: '查看员工管理', token: '[LINK:/system/hremproster:查看员工管理]' });
  }
  //合同事件：到期合同预筛列表直达
  if (props.objecttype === 'CONTRACT') {
    deepLinkChildren.push({ label: '查看到期合同（已按30天内筛选）', token: '[LINK:/system/hrcontract?EXPIRE_STATUS=2:查看到期合同]' });
  }
  //高级兜底：自定义骨架
  deepLinkChildren.push({ label: '自定义深链（高级，改路径与文案）', token: '[LINK:路径:按钮文案]' });
  result.push({ key: 'deeplink', title: '通用深链（点选后可直接使用）', children: deepLinkChildren });
  return result;
});

const filteredGroups = computed(() => {
  const kw = filterText.value.trim().toLowerCase();
  if (!kw) {
    return groups.value;
  }
  return groups.value
    .map(g => ({ ...g, children: g.children.filter(
      leaf => leaf.label.toLowerCase().includes(kw) || leaf.token.toLowerCase().includes(kw)) }))
    .filter(g => g.children.length > 0);
});

const pick = (leaf: VarLeaf) => {
  //深链骨架含「路径」占位字面量：插入后未改会导致消息按钮跳到无效地址，插入时即提醒
  if (leaf.token.includes('路径')) {
    notice.byInfo('已插入深链骨架：请将模板中的「路径」「按钮文案」占位改为实际值，否则消息按钮将跳转到无效地址');
  }
  props.choosehandle({ placeholder: leaf.token });
  isOpen.value = false;
};

const openWin = (open: boolean) => {
  isOpen.value = open;
  if (open) {
    filterText.value = '';
  }
};

defineExpose({ openWin });
</script>
<style scoped>
.var-choose-body {
  min-height: 160px;
  max-height: 46vh;
  overflow-y: auto;
  background-color: #ffffff;
  border-radius: 4px;
  padding: 6px 10px;
}
.var-group-title {
  position: sticky;
  top: 0;
  z-index: 1;
  margin: 4px 0;
  padding: 5px 8px;
  font-size: 13px;
  font-weight: 700;
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border-left: 3px solid var(--el-color-primary);
}
.var-leaf {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border-radius: 4px;
  cursor: pointer;
}
.var-leaf:hover {
  background: var(--el-fill-color-light);
}
.var-label {
  flex: 1;
  min-width: 0;
}
.var-type {
  flex-shrink: 0;
}
.var-token {
  /*长链接不挤占左侧标签：限宽+省略号，悬停 title 看全文（v0.18.0 F3 深链项较长）*/
  flex-shrink: 1;
  max-width: 55%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  font-family: ui-monospace, Consolas, monospace;
}
</style>
