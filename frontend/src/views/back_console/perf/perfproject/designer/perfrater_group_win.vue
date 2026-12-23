<template>
  <!--360 评价人组管理窗（P4-F1，设计器第四窗）：项目级组列表 CRUD；6 型评分单元引用组 id-->
  <Farm_section_dialog v-model="isOpen" title="360评价人组" width="890px" :show-save="false">
    <Farm_dialog_section>
      <template #title>
        <span class="fds-title-text">候选组列表</span>
        <el-tooltip placement="top" effect="light">
          <template #content>
            <div>评价人组定义"谁来评"：岗位/机构/角色/指定人四类范围取并集，可设评价人数（候选多则随机抽取）与最少有效票。</div>
            <div>评分单元选择评价人类型「360评价组」时引用此处的组；周期启动时按组冻结每被评人的候选名单。</div>
          </template>
          <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
        </el-tooltip>
        <el-button v-if="hasPerm('perfProject.edit')" type="primary" plain icon="Plus"
          class="rg-add-btn" @click="onAdd">新建评价人组</el-button>
      </template>

      <el-table :data="rows" v-loading="loadingFlag" class="rg-table">
        <el-table-column label="组名" min-width="100">
          <template #default="{ row }">
            <div class="rg-name">{{ row.name }}</div>
          </template>
        </el-table-column>
        <el-table-column label="候选范围" min-width="180">
          <template #default="{ row }">
            <span :title="formatScope(row.scopejson)">{{ formatScope(row.scopejson) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="圈人模式" width="100">
          <template #default="{ row }">{{ PICK_MODE_NAME[row.pickmode] || row.pickmode }}</template>
        </el-table-column>
        <el-table-column label="评价人数" width="100">
          <template #default="{ row }">{{ formatRaterCount(row) }}</template>
        </el-table-column>
        <el-table-column label="最少票" width="80">
          <template #default="{ row }">{{ row.minrater ?? '不限' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="210" align="right">
          <template #default="{ row, $index }">
            <el-button link type="primary" :disabled="$index === 0" @click="onMove(row, -1)">上移</el-button>
            <el-button link type="primary" :disabled="$index === rows.length - 1"
              @click="onMove(row, 1)">下移</el-button>
            <el-button v-if="hasPerm('perfProject.edit')" link type="primary"
              @click="editWinRef?.openEdit(row)">编辑</el-button>
            <el-button v-if="hasPerm('perfProject.edit')" link type="danger"
              @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无评价人组，新建后即可在评分单元中引用" :image-size="70" />
        </template>
      </el-table>
    </Farm_dialog_section>

    <PerfRaterGroupEditWin ref="editWinRef" @saved="onGroupSaved" />
  </Farm_section_dialog>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//360 评价人组第四窗：项目级子资源，独立 4 端点即时落库（同结果规则面板口径）。
import { ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { InfoFilled } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import PerfRaterGroupEditWin from './perfrater_group_edit_win.vue';
import { formatRaterCount, formatScope, PICK_MODE_NAME, type RaterGroupNode } from '../utils/perfproject';

const { hasPerm } = usePermission();

/**评价人组增删改排序后通知设计器刷新发布状态签（PUB-2 保存即回草稿）；openWin 的初次 reload 不触发*/
const emit = defineEmits<{ (e: 'saved'): void }>();
const onGroupSaved = () => {
  reload();
  emit('saved');
};

const isOpen = ref(false);
const loadingFlag = ref(false);
const rows = ref<RaterGroupNode[]>([]);
const projectId = ref('');
const editWinRef = ref<InstanceType<typeof PerfRaterGroupEditWin>>();

const reload = async () => {
  if (!projectId.value) { return; }
  loadingFlag.value = true;
  try {
    const resp = await farm2Request.submit('api/perfratergroup/query',
      RequestTypeEnum.post, undefined, { projectid: projectId.value });
    rows.value = (resp.data as RaterGroupNode[]) || [];
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    loadingFlag.value = false;
  }
};

const openWin = (pid: string) => {
  projectId.value = pid;
  isOpen.value = true;
  reload();
};

const onAdd = () => editWinRef.value?.openAdd(projectId.value);

const onMove = async (row: RaterGroupNode, delta: number) => {
  const idx = rows.value.findIndex((r) => r.id === row.id);
  const target = idx + delta;
  if (target < 0 || target >= rows.value.length) { return; }
  const targetSort = rows.value[target].sortcode;
  try {
    await farm2Request.submit('api/perfratergroup/' + row.id, RequestTypeEnum.put, undefined, {
      projectid: projectId.value,
      name: row.name,
      scopejson: row.scopejson,
      pickmode: row.pickmode,
      ratercount: row.ratercount,
      minrater: row.minrater,
      note: row.note || null,
      sortcode: targetSort,
    });
    onGroupSaved();
  } catch (e) {
    notice.byError((e as Error).message);
  }
};

const onDelete = (row: RaterGroupNode) => {
  ElMessageBox.confirm(`确认删除评价人组「${row.name}」？`, '删除确认', {
    type: 'warning',
  }).then(async () => {
    try {
      await farm2Request.submit('api/perfratergroup/' + row.id, RequestTypeEnum.delete);
      notice.bySuccess('已删除');
      onGroupSaved();
    } catch (e) {
      notice.byError((e as Error).message);
    }
  }).catch(() => { /*取消*/ });
};

defineExpose({ openWin });
</script>

<style scoped>
.rg-add-btn {
  margin-left: auto;
}
.rg-name {
  font-weight: 500;
}
.rg-muted {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
/*分区卡 padding-bottom 仅 2px，el-table 自身无下 margin，末行会贴边——表格补底白*/
.rg-table {
  margin-bottom: 12px;
}
</style>
