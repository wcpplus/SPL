<template>
  <!--批量设置指标分类（导入后补分类/批量纠错）：勾选指标→选模式+目标分类→一次提交。
      APPEND 追加补缺（原归属保留）；REPLACE 整体重写（不勾分类=清空全部归属，二次确认）。
      后端单事务整体成败，权限点复用 perfIndicator.edit。-->
  <el-dialog v-model="visible" title="批量设置分类" width="560px" :append-to-body="true" @closed="onClosed">
    <div v-loading="loadingFlag">
      <el-form ref="ruleFormRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="处理方式" prop="mode">
          <el-radio-group v-model="form.mode">
            <el-radio value="APPEND">追加归属</el-radio>
            <el-radio value="REPLACE">替换归属</el-radio>
          </el-radio-group>
          <div class="field-hint">
            {{ form.mode === 'APPEND'
              ? '只增不减：指标原有分类全部保留，仅补挂新选分类'
              : '整体重写：指标的分类统一改成下面所选，与编辑抽屉保存口径一致；一个都不勾=移出全部分类' }}
          </div>
        </el-form-item>
        <el-form-item label="目标分类" prop="typeIds">
          <el-tree-select v-model="form.typeIds" :data="treeData"
            :props="{ label: 'NAME', children: 'children' }"
            node-key="ID" multiple show-checkbox check-strictly filterable clearable
            default-expand-all collapse-tags collapse-tags-tooltip :render-after-expand="false"
            :placeholder="form.mode === 'APPEND' ? '选择要补挂的分类（可多选，必填）' : '选择替换后的分类（可多选，留空=清空归属）'"
            empty-text="暂无分类，请先在左侧维护"
            style="width: 100%;" />
        </el-form-item>
      </el-form>
      <div class="src-list">
        <div class="src-list__title">待处理清单（{{ rows.length }}）</div>
        <div class="src-list__body">
          <div v-for="(r, i) in rows" :key="r.ID" class="src-list__row">
            <span class="src-list__idx">{{ i + 1 }}</span>
            <span class="src-list__name" :title="r.NAME">{{ r.NAME }}</span>
            <span class="src-list__key">{{ r.INDKEY }}</span>
          </div>
        </div>
      </div>
    </div>
    <template #footer>
      <el-button :disabled="submitting" @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="onSubmit">执行批量设置</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//批量分类窗：一次请求整体事务；替换模式留空=清空归属，提交前二次确认
import { reactive, ref } from 'vue';
import { ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import type { BatchItypeBody, BatchItypeMode, IndicatorRow, ItypeMapRow }
  from '../utils/perfindicator';

interface ItypeTreeNode extends ItypeMapRow {
  children?: ItypeTreeNode[];
}

const emit = defineEmits<{ (e: 'saved'): void }>();

const visible = ref(false);
const loadingFlag = ref(false);
const submitting = ref(false);
const ruleFormRef = ref<FormInstance>();
const rows = ref<IndicatorRow[]>([]);
const treeData = ref<ItypeTreeNode[]>([]);
const form = reactive<{ mode: BatchItypeMode; typeIds: string[] }>({
  mode: 'APPEND',
  typeIds: [],
});

const rules: FormRules = {
  typeIds: [{
    validator: (_r, value: string[], cb) => {
      //追加模式必须选分类；替换模式允许空（=清空归属，提交时二次确认）
      if (form.mode === 'APPEND' && (!value || value.length === 0)) {
        cb(new Error('追加模式请至少选择一个分类'));
      } else {
        cb();
      }
    },
    trigger: 'change',
  }],
};

/**扁平行组树（与 perfindicator_itype_pick 同口径）*/
const buildTree = (list: ItypeMapRow[]): ItypeTreeNode[] => {
  const map = new Map<string, ItypeTreeNode>();
  list.forEach((r) => map.set(r.ID, { ...r }));
  const roots: ItypeTreeNode[] = [];
  map.forEach((node) => {
    const parent = node.PARENTID && node.PARENTID !== 'NONE' ? map.get(node.PARENTID) : undefined;
    if (parent) {
      (parent.children = parent.children || []).push(node);
    } else {
      roots.push(node);
    }
  });
  return roots;
};

const openWin = (selected: IndicatorRow[]) => {
  visible.value = true;
  rows.value = [...selected];
  form.mode = 'APPEND';
  form.typeIds = [];
  loadingFlag.value = true;
  farm2Request.search('api/perfitype/map', {})
    .then((resp: DataResult) => {
      treeData.value = buildTree((resp.data || []) as unknown as ItypeMapRow[]);
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
      visible.value = false;
    })
    .finally(() => { loadingFlag.value = false; });
};

const doSubmit = () => {
  submitting.value = true;
  const body: BatchItypeBody = {
    ids: rows.value.map((r) => r.ID),
    typeIds: [...form.typeIds],
    mode: form.mode,
  };
  farm2Request.submit('api/perfindicator/batch/itype', RequestTypeEnum.post, undefined, body)
    .then(() => {
      notice.bySuccess(`批量分类完成，共处理 ${rows.value.length} 个指标`);
      visible.value = false;
      emit('saved');
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { submitting.value = false; });
};

const onSubmit = () => {
  ruleFormRef.value?.validate((valid) => {
    if (!valid) { return; }
    //替换模式留空=清空全部归属，破坏性操作二次确认
    if (form.mode === 'REPLACE' && form.typeIds.length === 0) {
      ElMessageBox.confirm(
        `替换模式下未选任何分类，将把选中的 ${rows.value.length} 个指标移出全部分类，确认继续？`,
        '清空分类确认', { type: 'warning', confirmButtonText: '仍要清空' })
        .then(doSubmit)
        .catch(() => { });
      return;
    }
    doSubmit();
  });
};

const onClosed = () => {
  ruleFormRef.value?.clearValidate();
  rows.value = [];
};

defineExpose({ openWin });
</script>
<style scoped>
.field-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
  margin-top: 2px;
}
.src-list {
  margin-top: 4px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  overflow: hidden;
}
.src-list__title {
  padding: 8px 12px;
  font-size: 13px;
  font-weight: 600;
  background: var(--el-fill-color-light);
}
.src-list__body {
  max-height: 200px;
  overflow-y: auto;
}
.src-list__row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 12px;
  font-size: 13px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.src-list__idx {
  color: var(--el-text-color-secondary);
  width: 20px;
  flex: none;
}
.src-list__name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.src-list__key {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  flex: none;
}
</style>
