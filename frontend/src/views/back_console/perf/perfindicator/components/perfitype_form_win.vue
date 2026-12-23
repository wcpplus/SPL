<template>
  <!--指标分类 新建/编辑窗口（正式表单窗，便于后续扩展字段；排序并入表单，不另设排序弹窗）-->
  <el-dialog v-model="isOpen" :title="isCreate ? '新增指标分类' : '修改指标分类'" width="520px" append-to-body
    :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
    <el-form :model="form" label-width="90px" v-loading="loadingFlag">
      <el-form-item v-if="isCreate" label="上级分类">
        {{ parentName }}
      </el-form-item>
      <el-form-item label="分类名称" required>
        <el-input v-model="form.name" maxlength="256" placeholder="请输入分类名称" />
      </el-form-item>
      <el-form-item label="排序号">
        <el-input-number v-model="form.sortcode" :min="0" :step="1" step-strictly :controls="true" />
        <div class="itype-form-tip">指定位次（1=同级最前，其余自动让位）；0=排末尾</div>
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.note" type="textarea" :rows="2" maxlength="512" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="isOpen = false">取消</el-button>
      <el-button type="primary" :loading="savingFlag" @click="saveSubmit">保存</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//指标分类新建/编辑：名称/排序/备注；树位置（parentid）新建由页面选中节点决定、编辑走"移动"
import { reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';

const emit = defineEmits<{ (e: 'saved'): void }>();

interface ItypeNode { ID: string; NAME: string }

const isOpen = ref(false);
const isCreate = ref(true);
const loadingFlag = ref(false);
const savingFlag = ref(false);
const parentName = ref('顶级分类');
const form = reactive({ id: '', name: '', sortcode: 0, note: '', parentid: 'NONE' });

/** 新建：parent=左树当前选中节点（虚拟根 NONE=顶级分类） */
const openCreate = (parent: ItypeNode) => {
  isCreate.value = true;
  form.id = '';
  form.name = '';
  form.sortcode = 0;
  form.note = '';
  form.parentid = parent.ID || 'NONE';
  parentName.value = !parent.ID || parent.ID === 'NONE' ? '顶级分类' : parent.NAME;
  isOpen.value = true;
};

/** 编辑：加载详情回显（GET 返回实体 JSON，字段小驼峰） */
const openEdit = (node: ItypeNode) => {
  isCreate.value = false;
  form.id = node.ID;
  form.name = '';
  form.sortcode = 0;
  form.note = '';
  form.parentid = 'NONE';
  isOpen.value = true;
  farm2Request.submit('api/perfitype/' + node.ID, RequestTypeEnum.get, loadingFlag)
    .then((resp: DataResponse) => {
      const data = resp.data as { name: string; sortcode: number; note: string; parentid: string };
      form.name = data.name;
      form.sortcode = data.sortcode ?? 0;
      form.note = data.note ?? '';
      form.parentid = data.parentid;
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

const saveSubmit = () => {
  if (!form.name.trim()) { notice.byError('分类名称不能为空'); return; }
  if (isCreate.value) {
    farm2Request.submit('api/perfitype', RequestTypeEnum.post, savingFlag,
      { name: form.name.trim(), parentid: form.parentid, sortcode: form.sortcode, note: form.note })
      .then(() => {
        notice.bySuccess('创建成功');
        isOpen.value = false;
        emit('saved');
      })
      .catch((msg: Error) => notice.byError(msg.message));
  } else {
    //编辑不带 parentid：树位置由移动接口维护
    farm2Request.submit('api/perfitype/' + form.id, RequestTypeEnum.put, savingFlag,
      { name: form.name.trim(), sortcode: form.sortcode, note: form.note })
      .then(() => {
        notice.bySuccess('更新成功');
        isOpen.value = false;
        emit('saved');
      })
      .catch((msg: Error) => notice.byError(msg.message));
  }
};

defineExpose({ openCreate, openEdit });
</script>
<style scoped>
.itype-form-tip {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
