<template>
  <el-dialog v-model="isOpenWin" title="设置分类" width="420px" append-to-body :close-on-click-modal="false"
    style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="ctg-set-tip">将选中的 {{ count }} 条数据移动到：</div>
    <el-tree-select v-model="categoryid" :props="{ label: 'NAME', isLeaf: 'isLeaf' }" node-key="ID" lazy
      :load="loadNodes" check-strictly :render-after-expand="false" style="width: 100%" placeholder="根节点=未分类" />
    <template #footer>
      <el-button @click="isOpenWin = false">取消</el-button>
      <el-button type="primary" @click="confirm">确定</el-button>
    </template>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//批量设置分类弹窗（通用）：懒加载分类树选择，确认后 emit('confirm', categoryid)，根节点=未分类(NONE)
//用法：<Category_set_win ref="ref" treeLoadUrl="api/xxxcategory/tree" @confirm="(ctg)=>{...}" />  ref.openWin(条数)
import { ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';

const props = defineProps({
  /** 分类树懒加载数据源（Data_tree 协议：无 PARENTID 返回虚拟根行） */
  treeLoadUrl: { type: String, required: true },
});
const emit = defineEmits(['confirm']);

const isOpenWin = ref(false);
const categoryid = ref('NONE');
const count = ref(0);

interface CtgNode { ID: string; NAME: string; isLeaf: boolean }
const loadNodes = (node: { level: number; data: CtgNode }, resolve: (data: CtgNode[]) => void) => {
  const rules = node.level === 0 ? [] : [{ key: 'parentid', value: node.data.ID, compara: '=' }];
  farm2Request.search(props.treeLoadUrl, { rules }, undefined)
    .then((result) => resolve((result?.data || []) as CtgNode[]))
    .catch(() => resolve([]));
};

/**打开窗口（selectedCount=本次要移动的条数，仅用于提示文案） */
const openWin = (selectedCount?: number) => {
  categoryid.value = 'NONE';
  count.value = selectedCount || 0;
  isOpenWin.value = true;
};
const confirm = () => {
  if (!categoryid.value) { notice.byError('请选择目标分类'); return; }
  emit('confirm', categoryid.value);
  isOpenWin.value = false;
};
defineExpose({ openWin });
</script>
<style scoped>
.ctg-set-tip {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  margin-bottom: 8px;
}
</style>
