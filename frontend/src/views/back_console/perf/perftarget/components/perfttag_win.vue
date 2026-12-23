<template>
  <el-dialog v-model="isOpenWin" title="目标标签管理" width="820px" append-to-body
    :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="ttag-toolbar">
      <el-button v-if="hasPerm('perfTtag.add')" type="primary" icon="Plus" plain
        @click="addClick">新增标签</el-button>
      <span class="ttag-tip">目标的功能性标识与筛选维度；禁用=不再可选，存量目标上的标签灰显保留；
        被目标引用的标签不可删除</span>
    </div>
    <el-table v-loading="loadingFlag" :data="rows" :stripe="true" max-height="440">
      <el-table-column prop="SORTCODE" label="排序" width="60" />
      <el-table-column label="标签" min-width="130">
        <template #default="scope">
          <span class="ttag-dot" :style="{ backgroundColor: dic.tagColor(scope.row.COLOR) }"></span>
          <span :class="{ 'ttag-disabled': scope.row.STATE !== '1' }">{{ scope.row.NAME }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="TAGKEY" label="标识" min-width="120" />
      <el-table-column label="状态" width="80">
        <template #default="scope">
          <el-tag :type="scope.row.STATE === '1' ? 'success' : 'info'" size="small">
            {{ scope.row.STATE === '1' ? '启用' : '禁用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="NOTE" label="备注" min-width="150" show-overflow-tooltip />
      <el-table-column label="操作" width="130" fixed="right">
        <template #default="scope">
          <el-button v-if="hasPerm('perfTtag.edit')" link type="primary"
            @click="editClick(scope.row)">修改</el-button>
          <el-button v-if="hasPerm('perfTtag.del')" link type="danger"
            @click="delClick(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!loadingFlag && rows.length === 0" description="暂无标签" />

    <!--新增/修改标签-->
    <el-dialog v-model="editOpen" :title="isCreate ? '新增标签' : '修改标签'" width="520px" append-to-body
      :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
      <el-form :model="form" label-width="90px">
        <el-form-item label="标签名称" required>
          <el-input v-model="form.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="标签标识" required>
          <el-input v-model="form.tagkey" :disabled="!isCreate" maxlength="64"
            placeholder="小写字母/数字/下划线">
            <template #append>
              <el-button v-if="isCreate" icon="MagicStick" type="primary" plain
                title="自动生成（tag_+16位随机码，撞码由后端唯一校验兜底）" @click="genKey" />
            </template>
          </el-input>
          <div class="ttag-key-tip">小写字母开头（2~64 位），目标按标识打标，保存后不可修改</div>
        </el-form-item>
        <el-form-item label="颜色">
          <div class="ttag-colors">
            <span v-for="c in colorOptions" :key="c.value" class="ttag-color-item"
              :class="{ 'ttag-color-active': form.color === c.value }"
              :style="{ backgroundColor: c.hex }" :title="c.label" @click="form.color = c.value"></span>
            <span class="ttag-color-item ttag-color-none" :class="{ 'ttag-color-active': form.color === '' }"
              title="默认色" @click="form.color = ''">无</span>
          </div>
        </el-form-item>
        <el-form-item label="排序号">
          <el-input-number v-model="form.sortcode" :min="0" :step="1" step-strictly :controls="true" />
          <div class="ttag-key-tip">目标位次（1=最前，其余自动让位）；0=排末尾</div>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.state">
            <el-radio value="1">启用</el-radio>
            <el-radio value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.note" type="textarea" :rows="2" maxlength="256" />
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
//目标标签管理（perf_ttag）：维护弹窗内嵌列表+编辑表单
//删除保护在后端（被目标引用 FIND_IN_SET 命中禁删），前端只做确认提示
import { reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import farmUuidUtils from '@/hook/farmUuidUtils';
import type { DataResult } from '@/types/commons/DataResult';
import dic, { TAG_COLOR_MAP } from '../utils/dictinarys';
import type { PerfTtagRow } from '../utils/perfttag';

const { hasPerm } = usePermission();
const isOpenWin = ref(false);
const loadingFlag = ref(false);
const rows = ref<PerfTtagRow[]>([]);

/**色板选项（值=COLOR 列存储值） */
const colorOptions = Object.keys(TAG_COLOR_MAP).map((key) => ({
  value: key,
  hex: TAG_COLOR_MAP[key],
  label: key,
}));

const loadRows = () => {
  loadingFlag.value = true;
  //sort_type 只认大写枚举（小写运行期 400）；标签量小，固定 pageSize=200 全量加载（超量需改分页时再排查此处）
  farm2Request.search('api/perfttag/query',
    { page: 1, pageSize: 200, sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }] })
    .then((result: DataResult) => { rows.value = (result.data || []) as unknown as PerfTtagRow[]; })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

//---------------- 新增/修改 ----------------
const editOpen = ref(false);
const isCreate = ref(true);
const savingFlag = ref(false);
const form = reactive({
  id: '', name: '', tagkey: '', color: '', note: '', state: '1', sortcode: 0,
});

const addClick = () => {
  isCreate.value = true;
  Object.assign(form, { id: '', name: '', tagkey: '', color: '', note: '', state: '1', sortcode: 0 });
  editOpen.value = true;
};

/**自动生成标签标识：tag_+16位随机码（同岗位编码 POS- 先例；撞码由后端唯一校验兜底）*/
const genKey = () => {
  form.tagkey = 'tag_' + farmUuidUtils.getUUIDMin();
};

const editClick = (row: PerfTtagRow) => {
  isCreate.value = false;
  Object.assign(form, {
    id: row.ID, name: row.NAME, tagkey: row.TAGKEY, color: row.COLOR || '',
    note: row.NOTE || '', state: row.STATE, sortcode: row.SORTCODE || 0,
  });
  editOpen.value = true;
};

const saveSubmit = () => {
  if (!form.name.trim()) { notice.byError('请填写标签名称'); return; }
  if (isCreate.value && !/^[a-z][a-z0-9_]{1,63}$/.test(form.tagkey)) {
    notice.byError('标签标识须为小写字母开头的小写字母/数字/下划线(2~64位)');
    return;
  }
  savingFlag.value = true;
  const body = {
    name: form.name.trim(), tagkey: form.tagkey, color: form.color || null,
    note: form.note || null, state: form.state, sortcode: form.sortcode,
  };
  const req = isCreate.value
    ? farm2Request.submit('api/perfttag', RequestTypeEnum.post, null, body)
    : farm2Request.submit('api/perfttag/' + form.id, RequestTypeEnum.put, null, body);
  req.then(() => {
    editOpen.value = false;
    notice.bySuccess('已保存');
    loadRows();
  })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { savingFlag.value = false; });
};

//---------------- 删除（引用拦截以后端报错为准） ----------------
const delClick = (row: PerfTtagRow) => {
  ElMessageBox.confirm('删除标签「' + row.NAME + '」？', '确认',
    { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => {
      farm2Request.submit('api/perfttag/' + row.ID, RequestTypeEnum.delete, loadingFlag, null)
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
/*无分页器的维护弹窗：表格底部留白（同合同维护弹窗先例）*/
.el-table {
  margin-bottom: 12px;
}

.ttag-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.ttag-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.ttag-key-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.5;
}

.ttag-dot {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  margin-right: 6px;
  vertical-align: middle;
}

.ttag-disabled {
  color: var(--el-text-color-secondary);
  text-decoration: line-through;
}

.ttag-colors {
  display: flex;
  align-items: center;
  gap: 10px;
}

.ttag-color-item {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  cursor: pointer;
  border: 2px solid transparent;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.ttag-color-none {
  border: 1px dashed var(--el-border-color);
  border-radius: 4px;
  width: 34px;
}

.ttag-color-active {
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 2px var(--el-color-primary-light-7);
}
</style>
