<template>
  <!--分段机构选择器（R42）：勾选的机构互为独立段（禁止包含关系），段成员=机构子树全部人。
      单选树浏览+「加入」/「加入直接下级」+已选标签（显示上级路径，不显示 treecode）。
      机构树懒加载复用 api/localorg/tree（物化路径 TREECODE 前缀=子树语义）。-->
  <div class="sop">
    <div class="sop-bar">
      <el-tree-select v-model="pickedId" :props="treeProps" node-key="ID" lazy
        :load="loadNode" :render-after-expand="false" check-strictly
        :default-expanded-keys="['NONE']"
        placeholder="浏览机构树（先展开「组织机构」）" class="sop-tree" filterable
        :disabled="!!pickedAncestorError" />
      <el-button type="primary" plain icon="Plus" :disabled="!pickedId"
        @click="addPicked">加入分段</el-button>
      <el-button plain @click="addDirectChildren" :disabled="!pickedId">
        加入其直接下级
      </el-button>
    </div>
    <div v-if="modelValue.length" class="sop-tags" style="margin-top: 8px;">
      <el-tag v-for="s in modelValue" :key="s.id" closable type="warning" effect="plain"
        class="sop-tag" @close="remove(s.id)">
        {{ pathOf(s) }}
      </el-tag>
    </div>
    <el-alert v-if="pickedAncestorError" :title="pickedAncestorError" type="error"
      :closable="false" show-icon class="sop-err" />
  </div>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
import { ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResult } from '@/types/commons/DataResult';

export interface SegmentOrg {
  id: string;
  name: string;
  treecode: string;
}
const props = defineProps<{ modelValue: SegmentOrg[] }>();
const emit = defineEmits<{ (e: 'update:modelValue', v: SegmentOrg[]): void }>();

const treeProps = {
  label: 'NAME',
  isLeaf: (d: OrgRow) => !!d.isLeaf,
  children: 'children',
  value: 'ID',
  //虚拟根仅作树顶展开锚点，不可选
  disabled: (d: OrgRow) => d.ID === 'NONE',
};
const pickedId = ref('');
/**懒加载节点缓存 id→{name,treecode,path}（加入时取元数据，path=上级链名）*/
const orgCache = new Map<string, { name: string; treecode: string; path: string }>();
/**全量机构平铺（重开信封时补已选机构路径用）；id→{name,parentid}*/
const orgFlat = new Map<string, { name: string; parentid: string }>();
let flatLoaded = false;
const pickedAncestorError = ref('');

interface OrgRow {
  ID: string; NAME: string; TREECODE?: string; isLeaf?: boolean;
}
interface LazyNode {
  level: number;
  data?: OrgRow;
  parent?: LazyNode;
}

/**当前加载节点的路径前缀（虚拟根 NONE/无 data=空前缀）*/
const parentPath = (node: LazyNode): string => {
  if (!node.data || node.data.ID === 'NONE') { return ''; }
  return orgCache.get(node.data.ID)?.path ?? node.data.NAME;
};

/**懒加载（与 org_choose 同款：无 parentid 规则返虚拟根 NONE，其余按 PARENTID 查子节点）*/
const loadNode = (
  node: LazyNode,
  resolve: (data: unknown) => void,
): void => {
  const rules: { key: string; value: string; compara: string }[] = [];
  if (node.data && node.data.ID) {
    rules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  const prefix = parentPath(node);
  farm2Request.search('api/localorg/tree', { rules })
    .then((result: DataResult) => {
      const rows = (result.data as OrgRow[]) || [];
      rows.forEach((r) => {
        if (r.ID !== 'NONE' && r.TREECODE) {
          orgCache.set(r.ID, {
            name: r.NAME,
            treecode: r.TREECODE,
            path: prefix ? `${prefix} / ${r.NAME}` : r.NAME,
          });
        }
      });
      resolve(rows);
    })
    .catch(() => resolve([]));
};

/**平铺全量机构一次（重开信封时给已选机构补上级路径）*/
const ensureFlat = async (): Promise<void> => {
  if (flatLoaded) { return; }
  const result = await farm2Request.search('api/localorg/query', {
    page: 1, pageSize: 1000, rules: [{ key: 'STATE', value: '1', compara: '=' }],
  }) as DataResult;
  for (const r of ((result.data as OrgRow[]) || [])) {
    orgFlat.set(r.ID, { name: r.NAME, parentid: (r as OrgRow & { PARENTID?: string }).PARENTID || 'NONE' });
  }
  flatLoaded = true;
};
/**按 PARENTID 上溯拼机构路径（如 市局 / 某区县局），带环保护*/
const flatPath = (id: string, guard = new Set<string>()): string => {
  const cached = orgCache.get(id)?.path;
  if (cached) { return cached; }
  const o = orgFlat.get(id);
  if (!o || guard.has(id)) { return id; }
  guard.add(id);
  if (!o.parentid || o.parentid === 'NONE') { return o.name; }
  return `${flatPath(o.parentid, guard)} / ${o.name}`;
};

/**已选标签显示：上级链路径（不显示 treecode）*/
const pathOf = (s: SegmentOrg): string => orgCache.get(s.id)?.path
  ?? (orgFlat.has(s.id) ? flatPath(s.id) : s.name);

/**已选项不在懒加载缓存中（重开场景）→ 拉平铺补路径*/
watch(() => props.modelValue, (list) => {
  if (list.some((s) => !orgCache.has(s.id) && !orgFlat.has(s.id))) {
    ensureFlat().catch(() => undefined);
  }
}, { immediate: true });

/**包含关系判定（物化路径前缀；treecode 形如 /a/b/，前缀互为祖先）*/
const conflictsWith = (treecode: string, list: SegmentOrg[]): SegmentOrg | null => {
  for (const s of list) {
    if (treecode.startsWith(s.treecode) || s.treecode.startsWith(treecode)) {
      return s;
    }
  }
  return null;
};

const addPicked = (): void => {
  const id = pickedId.value;
  if (!id) { return; }
  const meta = orgCache.get(id);
  if (!meta) {
    ElMessage.error('机构信息未加载，请展开树后重试');
    return;
  }
  if (props.modelValue.some((s) => s.id === id)) {
    ElMessage.warning('该机构已在分段集合中');
    pickedId.value = '';
    return;
  }
  const conflict = conflictsWith(meta.treecode, props.modelValue);
  if (conflict) {
    pickedAncestorError.value = `「${meta.name}」与已选「${conflict.name}」存在包含关系，一个人只能属于一个段，请去掉上级或下级机构`;
    return;
  }
  pickedAncestorError.value = '';
  emit('update:modelValue', [...props.modelValue, { id, name: meta.name, treecode: meta.treecode }]);
  pickedId.value = '';
};

/**直接下级：拉所选机构的子机构全部加入（兄弟天然互斥；与已有项再校包含）*/
const addDirectChildren = async (): Promise<void> => {
  const parentId = pickedId.value;
  if (!parentId) { return; }
  try {
    const result = await farm2Request.search('api/localorg/tree', {
      rules: [{ key: 'parentid', value: parentId, compara: '=' }],
    }) as DataResult;
    const rows = ((result.data as OrgRow[]) || []).filter((r) => r.ID !== 'NONE');
    if (rows.length === 0) {
      ElMessage.warning('该机构没有下级，可直接用「加入分段」加入其自身');
      return;
    }
    const parentMeta = orgCache.get(parentId);
    const prefix = parentMeta?.path ?? '';
    rows.forEach((r) => {
      if (r.TREECODE && !orgCache.has(r.ID)) {
        orgCache.set(r.ID, {
          name: r.NAME, treecode: r.TREECODE,
          path: prefix ? `${prefix} / ${r.NAME}` : r.NAME,
        });
      }
    });
    const next = [...props.modelValue];
    const skipped: string[] = [];
    for (const r of rows) {
      if (!r.TREECODE) { continue; }
      if (next.some((s) => s.id === r.ID)) { continue; }
      const conflict = conflictsWith(r.TREECODE, next);
      if (conflict) {
        skipped.push(`${r.NAME}（与「${conflict.name}」包含）`);
        continue;
      }
      next.push({ id: r.ID, name: r.NAME, treecode: r.TREECODE });
    }
    emit('update:modelValue', next);
    pickedId.value = '';
    if (skipped.length) {
      ElMessage.warning('已跳过：' + skipped.join('、'));
    }
  } catch (msg) {
    ElMessage.error((msg as Error).message);
  }
};

const remove = (id: string): void => {
  emit('update:modelValue', props.modelValue.filter((s) => s.id !== id));
};
</script>
<style scoped>
.sop { display: flex; flex-direction: column; gap: 8px; }
.sop-bar { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.sop-tree { width: 300px; }
.sop-tags { display: flex; flex-wrap: wrap; gap: 6px; }
.sop-tag { cursor: default; max-width: 100%; }
.sop-err { margin-top: 2px; }
</style>
