<template>
  <!--职务选择窗（轻量：GET /api/hrduty/map 全量+前端过滤；职务为全局管理头衔无机构归属，不做机构树）-->
  <el-dialog v-model="isOpenWin" title="选择职务" width="720px" append-to-body
    :close-on-click-modal="false">
    <div class="duty-choose">
      <el-input v-model="keyword" placeholder="名称｜编码" clearable class="kw">
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <el-table :data="filteredRows" stripe height="380" class="dt"
        @selection-change="handleSelectionChange" highlight-current-row>
        <el-table-column v-if="!single" type="selection" width="52" />
        <el-table-column prop="name" label="职务名称" min-width="200" />
        <el-table-column prop="code" label="编码" min-width="160" />
        <el-table-column fixed="right" label="操作" width="90">
          <template #default="scope">
            <el-button link type="primary" size="small" @click="chooseClick(scope.row)">选择</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
    <template #footer>
      <el-button @click="isOpenWin = false">取消</el-button>
      <el-button v-if="!single" type="primary" plain :disabled="selection.length === 0"
        @click="chooseRows">选择（{{ selection.length }}）</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//通用职务选择窗：map 全量（小表）+前端过滤，多选回调 [{id,name,code}]（小写）
//用法：<Hrduty_choose_win :choosehandle="(rows)=>{...}" ref="ref" />  ref.openWin(true)
import { computed, ref } from 'vue';
import { Search } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { RefIdName } from '@/views/back_console/perf/perfproject/utils/perfproject';

interface DutyRow extends RefIdName {
  code: string;
}

const props = defineProps({
  choosehandle: { type: Function, required: true },
  /**单选模式：隐藏勾选列与批量按钮，点行即选（回调仍为数组，取首元素）*/
  single: { type: Boolean, default: false },
});

const isOpenWin = ref(false);
const loading = ref(false);
const keyword = ref('');
const rows = ref<DutyRow[]>([]);
const selection = ref<DutyRow[]>([]);

const filteredRows = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  if (!kw) { return rows.value; }
  return rows.value.filter((r) => r.name.toLowerCase().includes(kw)
    || (r.code || '').toLowerCase().includes(kw));
});

const handleSelectionChange = (sel: DutyRow[]) => { selection.value = sel; };

const doLoad = () => {
  loading.value = true;
  farm2Request.submit('api/hrduty/map', RequestTypeEnum.get, loading)
    .then((resp: DataResponse) => {
      rows.value = (resp.data as DutyRow[]) || [];
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

const chooseRows = () => {
  if (selection.value.length === 0) { return; }
  props.choosehandle(selection.value.map((r) => ({ id: r.id, name: r.name, code: r.code })));
  isOpenWin.value = false;
};
const chooseClick = (row: DutyRow) => {
  props.choosehandle([{ id: row.id, name: row.name, code: row.code }]);
  isOpenWin.value = false;
};

const openWin = (open: boolean) => {
  if (open) {
    keyword.value = '';
    selection.value = [];
    doLoad();
  }
  isOpenWin.value = open;
};
defineExpose({ openWin });
</script>
<style scoped>
.duty-choose .kw {
  margin-bottom: 10px;
}
</style>
