<template>
  <!--批量复制指标（2026-11-19 真机走查需求）：勾选多个指标→只选目标分类→串行复制。
      每条独立取详情/下一自动标识/提交；任一失败即中止，已成功条目保留（与批量删除同口径）。
      副本名统一「原名-副本」，分类统一为所选分类，值槽/公式/绑定目标经 buildCopyPayload 原样拷贝。-->
  <el-dialog v-model="visible" title="批量复制指标" width="520px" :append-to-body="true" @closed="onClosed">
    <div v-loading="loadingFlag">
      <el-alert type="info" :closable="false" show-icon class="src-alert">
        <template #title>
          将复制选中的 {{ rows.length }} 个指标；副本名称为「原名-副本」，标识自动取库内下一序号，
          值定义、得分公式、绑定目标原样保留
        </template>
      </el-alert>
      <el-form ref="ruleFormRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="目标分类" prop="typeIds">
          <el-tree-select v-model="form.typeIds" :data="treeData"
            :props="{ label: 'NAME', children: 'children' }"
            node-key="ID" multiple show-checkbox check-strictly filterable clearable
            default-expand-all collapse-tags collapse-tags-tooltip :render-after-expand="false"
            placeholder="选择副本统一归属分类（可多选，必填）" empty-text="暂无分类，请先在左侧维护"
            style="width: 100%;" />
          <div class="field-hint">副本不再保留源指标的原分类，统一归入此处所选分类</div>
        </el-form-item>
      </el-form>
      <div class="src-list">
        <div class="src-list__title">待复制清单（{{ rows.length }}）</div>
        <div class="src-list__body">
          <div v-for="(r, i) in rows" :key="r.ID" class="src-list__row">
            <span class="src-list__idx">{{ i + 1 }}</span>
            <span class="src-list__name" :title="r.NAME">{{ r.NAME }}</span>
            <span class="src-list__key">{{ r.INDKEY }}</span>
            <span v-if="doneCount > i" class="src-list__state is-done">已复制</span>
            <span v-else-if="running && doneCount === i" class="src-list__state is-running">复制中…</span>
          </div>
        </div>
      </div>
    </div>
    <template #footer>
      <el-button :disabled="running" @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="running" @click="onSubmit">
        {{ running ? `正在复制 ${doneCount}/${rows.length}` : '执行批量复制' }}
      </el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//批量复制窗：串行三请求/条（详情→下一标识→新建），进度按行标注；失败中止不回滚已成功条目
import { reactive, ref } from 'vue';
import type { FormInstance, FormRules } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import type { IdResult } from '../../perfprocess/utils/perfprocess';
import { buildCopyPayload, type IndicatorDetail, type IndicatorRow, type ItypeMapRow }
  from '../utils/perfindicator';

interface ItypeTreeNode extends ItypeMapRow {
  children?: ItypeTreeNode[];
}

const emit = defineEmits<{ (e: 'saved'): void }>();

const visible = ref(false);
const loadingFlag = ref(false);
const running = ref(false);
const doneCount = ref(0);
const ruleFormRef = ref<FormInstance>();
const rows = ref<IndicatorRow[]>([]);
const treeData = ref<ItypeTreeNode[]>([]);
const form = reactive({ typeIds: [] as string[] });

const rules: FormRules = {
  typeIds: [{
    validator: (_r, value: string[], cb) => {
      if (!value || value.length === 0) { cb(new Error('请至少选择一个目标分类')); }
      else { cb(); }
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

const openWin = (selected: IndicatorRow[], presetTypeIds: string[] = []) => {
  visible.value = true;
  rows.value = [...selected];
  form.typeIds = [...presetTypeIds];
  doneCount.value = 0;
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

const onSubmit = () => {
  ruleFormRef.value?.validate(async (valid) => {
    if (!valid) { return; }
    running.value = true;
    doneCount.value = 0;
    try {
      for (const row of rows.value) {
        //逐条取详情与下一自动标识：串行下 nextindkey 始终含已插入副本，天然不撞码，撞码仍有后端唯一校验兜底
        const detailResp = await farm2Request.submit(
          'api/perfindicator/' + row.ID, RequestTypeEnum.get);
        const detail = (detailResp as DataResponse).data as IndicatorDetail;
        const keyResp = await farm2Request.submit(
          'api/perfindicator/nextindkey', RequestTypeEnum.get);
        const nextKey = ((keyResp as DataResponse).data as IdResult).id;
        const payload = buildCopyPayload(detail, {
          indkey: nextKey,
          name: `${row.NAME}-副本`,
          typeIds: [...form.typeIds],
        });
        await farm2Request.submit('api/perfindicator', RequestTypeEnum.post, undefined, payload);
        doneCount.value += 1;
      }
      notice.bySuccess(`批量复制完成，共 ${rows.value.length} 个指标`);
      visible.value = false;
      emit('saved');
    } catch (e) {
      //失败中止：已成功条目不回滚（与批量删除同口径），清单保留进度供核对
      const msg = (e as Error)?.message || '未知错误';
      notice.byError(`第 ${doneCount.value + 1} 个指标复制失败：${msg}；前 ${doneCount.value} 个已复制成功并保留`);
    } finally {
      running.value = false;
    }
  });
};

const onClosed = () => {
  ruleFormRef.value?.clearValidate();
  rows.value = [];
  doneCount.value = 0;
};

defineExpose({ openWin });
</script>
<style scoped>
.src-alert {
  margin-bottom: 14px;
}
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
.src-list__state {
  flex: none;
  font-size: 12px;
}
.src-list__state.is-done {
  color: var(--el-color-success);
}
.src-list__state.is-running {
  color: var(--el-color-primary);
}
</style>
