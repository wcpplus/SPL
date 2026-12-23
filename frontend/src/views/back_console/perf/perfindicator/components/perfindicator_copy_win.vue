<template>
  <!--指标复制（2026-11-19 真机走查需求）：读详情→换新名/新标识/选分类→走新建接口。
      值槽/得分公式/绑定目标原样拷贝（公式五段式只引用他指标，自身标识不入公式，无需替换）。
      纯前端编排，后端与契约零改动；权限 perfIndicator.add 由宿主按钮门控。-->
  <el-dialog v-model="visible" title="复制指标" width="520px" :append-to-body="true" @closed="onClosed">
    <div v-loading="loadingFlag">
      <el-alert v-if="detail" type="info" :closable="false" show-icon class="src-alert">
        <template #title>
          源指标：{{ detail.name }}（{{ detail.indkey }}）· {{ detail.values?.length || 0 }} 个值槽；
          值定义、得分公式、绑定目标将原样复制到副本
        </template>
      </el-alert>
      <el-form ref="ruleFormRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="新指标名称" prop="name">
          <el-input v-model="form.name" maxlength="256" placeholder="副本显示名" />
        </el-form-item>
        <el-form-item label="新指标标识" prop="indkey">
          <el-input v-model="form.indkey" maxlength="64" placeholder="如 i005，库内唯一" />
          <div class="field-hint">默认取下一个自动序号，可手改；撞码由后端唯一校验拦截</div>
        </el-form-item>
        <el-form-item label="指标分类" prop="typeIds">
          <el-tree-select v-model="form.typeIds" :data="treeData"
            :props="{ label: 'NAME', children: 'children' }"
            node-key="ID" multiple show-checkbox check-strictly filterable clearable
            default-expand-all collapse-tags collapse-tags-tooltip :render-after-expand="false"
            placeholder="选择副本归属分类（可多选）" empty-text="暂无分类，请先在左侧维护"
            style="width: 100%;" />
          <div class="field-hint">默认勾选源指标的分类，可增删</div>
        </el-form-item>
      </el-form>
    </div>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="savingFlag" @click="onSubmit()">执行复制</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//指标复制窗：三请求并行（详情/下一自动标识/分类树），提交体与指标表单新建口径 1:1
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
const savingFlag = ref(false);
const ruleFormRef = ref<FormInstance>();
const detail = ref<IndicatorDetail | null>(null);
const treeData = ref<ItypeTreeNode[]>([]);

const form = reactive({ name: '', indkey: '', typeIds: [] as string[] });

const rules: FormRules = {
  name: [{ required: true, message: '请输入新指标名称', trigger: 'blur' }],
  indkey: [{ required: true, message: '请输入新指标标识', trigger: 'blur' }],
  typeIds: [{
    validator: (_r, value: string[], cb) => {
      if (!value || value.length === 0) { cb(new Error('请至少选择一个指标分类')); }
      else { cb(); }
    },
    trigger: 'change',
  }],
};

/**扁平行组树（PARENTID 缺失的为根；与 perfindicator_itype_pick 同口径）*/
const buildTree = (rows: ItypeMapRow[]): ItypeTreeNode[] => {
  const map = new Map<string, ItypeTreeNode>();
  rows.forEach((r) => map.set(r.ID, { ...r }));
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

const openWin = (row: IndicatorRow) => {
  visible.value = true;
  loadingFlag.value = true;
  detail.value = null;
  form.name = `${row.NAME}-副本`;
  form.indkey = '';
  form.typeIds = [];
  //三请求互不依赖，并行取；任一失败整窗报错（数据不全不允许复制）
  Promise.all([
    farm2Request.submit('api/perfindicator/' + row.ID, RequestTypeEnum.get),
    farm2Request.submit('api/perfindicator/nextindkey', RequestTypeEnum.get),
    farm2Request.search('api/perfitype/map', {}),
  ]).then(([detailResp, keyResp, mapResp]) => {
    detail.value = (detailResp as DataResponse).data as IndicatorDetail;
    form.name = `${detail.value.name}-副本`;
    form.indkey = ((keyResp as DataResponse).data as IdResult).id;
    form.typeIds = [...(detail.value.typeIds || [])];
    treeData.value = buildTree(((mapResp as DataResult).data || []) as unknown as ItypeMapRow[]);
  }).catch((msg: Error) => {
    notice.byError(msg.message);
    visible.value = false;
  }).finally(() => { loadingFlag.value = false; });
};

const onSubmit = () => {
  if (!detail.value) { return; }
  ruleFormRef.value?.validate((valid) => {
    if (!valid) { return; }
    const payload = buildCopyPayload(detail.value as IndicatorDetail, {
      indkey: form.indkey.trim(),
      name: form.name.trim(),
      typeIds: [...form.typeIds],
    });
    farm2Request.submit('api/perfindicator', RequestTypeEnum.post, savingFlag, payload)
      .then(() => {
        notice.bySuccess('复制成功');
        visible.value = false;
        emit('saved');
      })
      .catch((msg: Error) => notice.byError(msg.message));
  });
};

/**关窗后清校验态与数据，下次开窗是干净表单*/
const onClosed = () => {
  ruleFormRef.value?.clearValidate();
  detail.value = null;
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
</style>
