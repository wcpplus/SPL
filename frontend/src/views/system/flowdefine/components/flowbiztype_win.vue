<template>
  <el-dialog v-model="isOpenWin" title="业务分组定义" width="880px" append-to-body
    :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="biztype-toolbar">
      <el-button v-if="hasPerm('flowBiztype.add')" type="primary" size="small" icon="Plus" plain
        @click="addClick">新增分组</el-button>
      <span class="biztype-tip">流程「业务类型」的可选分组（门户待办按此分组）；禁用=关闭新入口，存量标签保留；
        系统保留分组不可删除</span>
    </div>
    <el-table v-loading="loadingFlag" :data="rows" :stripe="true" max-height="440">
      <el-table-column prop="SORTCODE" label="排序" width="60" />
      <el-table-column prop="NAME" label="分组名称" min-width="120">
        <template #default="scope">
          {{ scope.row.NAME }}
          <el-tag v-if="scope.row.ISSYS === '1'" type="warning" size="small" effect="plain">系统</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="TYPEKEY" label="标识" min-width="110" />
      <el-table-column label="图标" width="60" align="center">
        <template #default="scope">
          <el-icon v-if="scope.row.ICON"><component :is="scope.row.ICON" /></el-icon>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column label="级别" width="80">
        <template #default="scope">
          <el-tag :type="plevelTagType(scope.row.PLEVEL)" size="small" effect="plain">
            {{ plevelName(scope.row.PLEVEL) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="80">
        <template #default="scope">
          <el-tag :type="scope.row.STATE === '1' ? 'success' : 'info'" size="small">
            {{ scope.row.STATE === '1' ? '启用' : '禁用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="NOTE" label="描述" min-width="150" show-overflow-tooltip />
      <el-table-column label="操作" width="130" fixed="right">
        <template #default="scope">
          <el-button v-if="hasPerm('flowBiztype.edit')" link type="primary" size="small"
            @click="editClick(scope.row)">修改</el-button>
          <el-button v-if="hasPerm('flowBiztype.del') && scope.row.ISSYS !== '1'" link type="danger"
            size="small" @click="delClick(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!loadingFlag && rows.length === 0" description="暂无分组" />

    <!--新增/修改分组-->
    <el-dialog v-model="editOpen" :title="isCreate ? '新增分组' : '修改分组'" width="520px" append-to-body
      :close-on-click-modal="false">
      <el-form :model="form" label-width="90px">
        <el-form-item label="分组名称" required>
          <el-input v-model="form.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="分组标识" required>
          <el-input v-model="form.typekey" :disabled="!isCreate" maxlength="32"
            placeholder="小写字母/数字/下划线" />
          <div class="biztype-key-tip">小写字母开头（2~32 位），流程按标识打标，保存后不可修改</div>
        </el-form-item>
        <el-form-item label="图标">
          <Ep_icon_picker v-model="form.icon" />
        </el-form-item>
        <el-form-item label="级别" required>
          <el-radio-group v-model="form.plevel">
            <el-radio value="URGENT">紧急</el-radio>
            <el-radio value="IMPORTANT">重要</el-radio>
            <el-radio value="NORMAL">普通</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="排序号">
          <el-input-number v-model="form.sortcode" :min="0" :step="1" step-strictly :controls="true" />
          <div class="biztype-key-tip">目标位次（1=最前，同组其余自动让位）；0=排末尾</div>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.state">
            <el-radio value="1">启用</el-radio>
            <el-radio value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="form.note" type="textarea" :rows="2" maxlength="256"
            placeholder="门户待办分组卡片副标题等展示用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editOpen = false">取消</el-button>
        <el-button type="primary" :loading="savingFlag" @click="saveSubmit">保存</el-button>
      </template>
    </el-dialog>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//业务分组定义（flow_biztype）：流程「业务类型」的动态来源——维护弹窗内嵌列表+编辑表单
//删除保护在后端（系统保留行禁删/有流程引用禁删），前端只对系统行隐藏删除按钮
import { reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import type { DataResult } from '@/types/commons/DataResult';
import Ep_icon_picker from '@/components/datas/ep_icon_picker.vue';

//DataResult 行为大写列名
interface BiztypeRow {
  ID: string; NAME: string; TYPEKEY: string; ICON: string; PLEVEL: string;
  STATE: string; ISSYS: string; NOTE: string; SORTCODE: number;
}

const { hasPerm } = usePermission();
const isOpenWin = ref(false);
const loadingFlag = ref(false);
const rows = ref<BiztypeRow[]>([]);

const plevelName = (p: string) =>
  p === 'URGENT' ? '紧急' : p === 'IMPORTANT' ? '重要' : '普通';
const plevelTagType = (p: string): 'danger' | 'warning' | 'info' =>
  p === 'URGENT' ? 'danger' : p === 'IMPORTANT' ? 'warning' : 'info';

const loadRows = () => {
  loadingFlag.value = true;
  //sort_type 只认大写枚举（小写运行期 400）
  farm2Request.search('api/flowbiztype/query',
    { page: 1, pageSize: 200, sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }] })
    .then((result: DataResult) => { rows.value = (result.data || []) as unknown as BiztypeRow[]; })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

//---------------- 新增/修改 ----------------
const editOpen = ref(false);
const isCreate = ref(true);
const savingFlag = ref(false);
const form = reactive({
  id: '', name: '', typekey: '', icon: '', plevel: 'NORMAL', note: '', state: '1', sortcode: 0,
});

const addClick = () => {
  isCreate.value = true;
  Object.assign(form, { id: '', name: '', typekey: '', icon: '', plevel: 'NORMAL', note: '', state: '1', sortcode: 0 });
  editOpen.value = true;
};

const editClick = (row: BiztypeRow) => {
  isCreate.value = false;
  Object.assign(form, {
    id: row.ID, name: row.NAME, typekey: row.TYPEKEY, icon: row.ICON || '',
    plevel: row.PLEVEL || 'NORMAL', note: row.NOTE || '', state: row.STATE,
    sortcode: row.SORTCODE || 0,
  });
  editOpen.value = true;
};

const saveSubmit = () => {
  if (!form.name.trim()) { notice.byError('请填写分组名称'); return; }
  if (isCreate.value && !/^[a-z][a-z0-9_]{1,31}$/.test(form.typekey)) {
    notice.byError('分组标识须为小写字母开头的字母/数字/下划线(2~32位)');
    return;
  }
  savingFlag.value = true;
  const body = {
    name: form.name.trim(), typekey: form.typekey, icon: form.icon || null,
    plevel: form.plevel, note: form.note || null, state: form.state, sortcode: form.sortcode,
  };
  const req = isCreate.value
    ? farm2Request.submit('api/flowbiztype', RequestTypeEnum.post, null, body)
    : farm2Request.submit('api/flowbiztype/' + form.id, RequestTypeEnum.put, null, body);
  req.then(() => {
    editOpen.value = false;
    notice.bySuccess('已保存');
    loadRows();
  })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { savingFlag.value = false; });
};

//---------------- 删除（系统保留行前端即隐藏；引用拦截以后端报错为准） ----------------
const delClick = (row: BiztypeRow) => {
  ElMessageBox.confirm('删除分组「' + row.NAME + '」？已被流程引用的分组将被拒绝删除', '确认',
    { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => {
      farm2Request.submit('api/flowbiztype/' + row.ID, RequestTypeEnum.delete, loadingFlag, null)
        .then(() => {
          notice.bySuccess('已删除');
          loadRows();
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};

const openWin = () => {
  isOpenWin.value = true;
  loadRows();
};

defineExpose({ openWin });
</script>
<style scoped>
.biztype-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.biztype-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.biztype-key-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.5;
}
</style>
