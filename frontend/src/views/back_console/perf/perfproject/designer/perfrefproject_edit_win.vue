<template>
  <!--引用项目行 新建/编辑 同一弹窗（F3.5 骨架；求值 P4）。小窗级配置用规范件灰底白卡-->
  <Farm_section_dialog v-model="isOpen" :title="mode === 'add' ? '添加引用项目' : '编辑引用项目'"
    width="640px" :saving="savingFlag" :before-close="onBeforeClose" @save="saveSubmit">
    <el-form :model="form" label-width="96px" class="unit-form">
      <Farm_dialog_section title="引用来源">
        <el-form-item label="被引项目" required>
          <el-select v-model="form.refprojectid" filterable class="full"
            :disabled="mode === 'edit'" placeholder="选择要引用的考核项目（只引其项目总分）">
            <el-option v-for="o in projectOptions" :key="o.id" :value="o.id"
              :label="`${o.name}（${o.prokey} · ${CYCLE_MAP[o.cycletype] || o.cycletype}）`" />
          </el-select>
          <div class="field-hint">不能引用当前项目自身；形成项目间循环引用将被拒绝</div>
        </el-form-item>
        <el-form-item label="权重">
          <el-input-number v-model="form.weight" :precision="2" :step="1" :min="0" :max="100"
            controls-position="right" placeholder="未配（按0）" />
          <span class="num-unit">%</span>
          <div class="field-hint">本行（被引项目）汇入引用组的权重，"按权重合计"时生效；空＝未配，按 0 计入并在校验时提示</div>
        </el-form-item>
      </Farm_dialog_section>

      <Farm_dialog_section title="周期得分汇总为项目得分">
        <div class="field-hint section-hint">实例范围无需配置：以本项目考核周期为窗口，
          被引项目"考核结束日"落入窗口的已完成实例计入汇总（P4 求值）</div>
        <el-form-item label="实例聚合" required>
          <el-select v-model="form.instaggr" class="full">
            <el-option value="avg" label="平均（多实例得分取平均）" />
            <el-option value="sum" label="累加（多实例得分相加）" />
            <el-option value="last" label="取最近（取最近一个完成实例）" />
            <el-option value="max" label="取最大（取最高实例得分）" />
            <el-option value="min" label="取最小（取最低实例得分）" />
          </el-select>
        </el-form-item>
        <el-form-item label="实例缺失" required>
          <el-select v-model="form.missingpolicy" class="full">
            <el-option value="skip" label="跳过（不计入平均分母，默认）" />
            <el-option value="zero" label="按 0（该实例按 0 分计入）" />
            <el-option value="block" label="阻塞（未全部完成时阻止本项目发布）" />
          </el-select>
        </el-form-item>
      </Farm_dialog_section>
    </el-form>
  </Farm_section_dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//引用项目行 新建/编辑（F3.5）：v1 只引项目根组总分；提交 POST/PUT /api/perfgroupref。
import { reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import { CYCLE_OPTIONS, type GroupNode, type RefProjectRow } from '../utils/perfproject';

/**项目下拉项（名称/prokey/周期）*/
interface ProjectOption { id: string; name: string; prokey: string; cycletype: string }

const CYCLE_MAP: Record<string, string> = Object.fromEntries(
  CYCLE_OPTIONS.map((o) => [o.value, o.label]));

const emit = defineEmits<{ (e: 'saved', groupId: string): void }>();

const isOpen = ref(false);
const savingFlag = ref(false);
const dirty = ref(false);
const mode = ref<'add' | 'edit'>('add');
const groupId = ref('');
const editingId = ref('');
const projectOptions = ref<ProjectOption[]>([]);
/**打开时的初始快照（脏检查）*/
const snapshot = ref('');

const form = reactive({
  refprojectid: '',
  instaggr: 'avg',
  missingpolicy: 'skip',
  weight: null as number | null,
});

const stateJson = () => JSON.stringify(form);
const captureSnapshot = () => { snapshot.value = stateJson(); dirty.value = false; };

/**新建：group=引用组；projects=全部启用项目选项；existingRefIds=本组已引用项目（去重提示靠后端，前端过滤）*/
const openAdd = (group: GroupNode, currentProjectId: string, projects: ProjectOption[],
  existingRefIds: string[]) => {
  mode.value = 'add';
  groupId.value = group.id;
  editingId.value = '';
  projectOptions.value = projects.filter((p) => p.id !== currentProjectId
    && !existingRefIds.includes(p.id));
  resetForm({ refprojectid: '', instaggr: 'avg', missingpolicy: 'skip', weight: null });
  isOpen.value = true;
};

/**编辑：row=已存行；refProjectName 仅展示*/
const openEdit = (row: RefProjectRow, _refProjectName: string) => {
  mode.value = 'edit';
  groupId.value = row.groupid;
  editingId.value = row.id;
  //编辑时项目下拉锁定，只需自身一项
  projectOptions.value = [{ id: row.refprojectid, name: _refProjectName, prokey: '', cycletype: '' }];
  resetForm({
    refprojectid: row.refprojectid, instaggr: row.instaggr,
    missingpolicy: row.missingpolicy, weight: row.weight,
  });
  isOpen.value = true;
};

const resetForm = (vals: typeof form) => {
  Object.assign(form, vals);
  captureSnapshot();
};

const onBeforeClose = (done: () => void) => {
  const close = () => { isOpen.value = false; done(); };
  if (stateJson() !== snapshot.value) {
    ElMessageBox.confirm('有未保存的修改，关闭将丢弃，确认？', '未保存', { type: 'warning' })
      .then(close).catch(() => {});
  } else {
    close();
  }
};

const saveSubmit = () => {
  if (!form.refprojectid) { notice.byError('请选择被引项目'); return; }
  if (form.weight != null && (form.weight < 0 || form.weight > 100)) {
    notice.byError('权重须在 0~100 之间'); return;
  }
  const url = mode.value === 'add' ? 'api/perfgroupref' : 'api/perfgroupref/' + editingId.value;
  const type = mode.value === 'add' ? RequestTypeEnum.post : RequestTypeEnum.put;
  farm2Request.submit(url, type, savingFlag, {
    groupid: groupId.value,
    refprojectid: form.refprojectid,
    instaggr: form.instaggr,
    missingpolicy: form.missingpolicy,
    weight: form.weight,
  }).then(() => {
    notice.bySuccess(mode.value === 'add' ? '已添加' : '已保存');
    const savedGroup = groupId.value;
    isOpen.value = false;
    emit('saved', savedGroup);
  }).catch((msg: Error) => notice.byError(msg.message));
};

defineExpose({ openAdd, openEdit });
</script>
<style scoped>
.full {
  width: 100%;
}
.num-unit {
  margin-left: 8px;
  color: var(--el-text-color-secondary);
}
.field-hint {
  width: 100%;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
  margin-top: 2px;
}
/*分区开头的口径说明（无表单项包裹，补一段下间距）*/
.section-hint {
  margin-bottom: 12px;
}
</style>
