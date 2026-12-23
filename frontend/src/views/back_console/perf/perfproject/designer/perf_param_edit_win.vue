<template>
  <!--引用参数 新建/编辑 同一弹窗（F5；蓝本=引用项目窗，差异：允许选当前项目=本人历史周期、无权重、
      参数 key 自动=项目 PROKEY 免填）。小窗级配置用规范件灰底白卡-->
  <Farm_section_dialog v-model="isOpen" :title="mode === 'add' ? '添加引用参数' : '编辑引用参数'"
    width="640px" :saving="savingFlag" :before-close="onBeforeClose" @save="saveSubmit">
    <el-form :model="form" label-width="96px" class="unit-form">
      <Farm_dialog_section title="引用来源">
        <el-form-item label="引用项目" required>
          <el-select v-model="form.refprojectid" filterable class="full"
            :disabled="mode === 'edit'" placeholder="选择要引用的考核项目">
            <!--当前项目置顶：选它=本人历史周期结果（P4 取上一完成实例）-->
            <el-option v-if="currentProject" :key="currentProject.id"
              :value="currentProject.id"
              :label="`${currentProject.name}（本项目·本人历史周期）`" />
            <el-option v-for="o in otherProjects" :key="o.id" :value="o.id"
              :label="`${o.name}（${o.prokey} · ${cycleLabel(o.cycletype)}）`" />
          </el-select>
          <div class="field-hint">
            选其他项目＝取该项目对本人生成的结果分；选当前项目＝取本人在本项目的历史周期结果（环比改进场景）。
            参数 key 自动使用项目标识，公式中以 {param.xxx} 引用。
          </div>
        </el-form-item>
      </Farm_dialog_section>

      <Farm_dialog_section title="周期得分汇总为参数值">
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
            <el-option value="zero" label="按 0（该实例按 0 分计入，默认）" />
            <el-option value="block" label="阻塞（未全部完成时阻止本项目发布）" />
          </el-select>
        </el-form-item>
      </Farm_dialog_section>
    </el-form>
  </Farm_section_dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//引用参数行 新建/编辑（F5）：提交后由设计器装配 PARAMJSON 条目（key/prokey 自动派生），
//随评价组基本信息卡保存（PUT /api/perfgroup）。求值在 P4。
import { computed, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import { CYCLE_OPTIONS } from '../utils/perfproject';

/**项目下拉项*/
export interface ParamProjectOption {
  id: string;
  name: string;
  prokey: string;
  cycletype: string;
}
/**编辑回显行（设计器 panel.params 元素形态）*/
export interface ParamRow {
  refprojectid: string;
  instaggr: string;
  missingpolicy: string;
}
/**回调载荷：新建/编辑完成（prokey 由设计器从项目选项反查）*/
export interface ParamPickResult extends ParamRow {
  prokey: string;
  key: string;
}

const props = defineProps<{
  /**项目下拉：已被本组引用的项目不可再选（同项目不可重复引用为参数）*/
  projectOptions: ParamProjectOption[];
  /**当前项目（允许引用自身=历史周期）*/
  currentProject: ParamProjectOption | null;
}>();
const emit = defineEmits<{
  (e: 'ok', payload: ParamPickResult, mode: string, index: number | null): void;
}>();

const isOpen = ref(false);
const savingFlag = ref(false);
const mode = ref<'add' | 'edit'>('add');
const editIndex = ref<number | null>(null);
const snapshot = ref('');
const form = reactive<ParamRow>({ refprojectid: '', instaggr: 'avg', missingpolicy: 'zero' });

const resetForm = (): void => {
  form.refprojectid = '';
  form.instaggr = 'avg';
  form.missingpolicy = 'zero';
};

const cycleLabel = (t: string): string =>
  CYCLE_OPTIONS.find((o) => o.value === t)?.label ?? t;

/**项目选项中除当前项目外的（当前项目置顶单独渲染）*/
const otherProjects = computed(() =>
  props.projectOptions.filter((o) => o.id !== props.currentProject?.id));

const openAdd = (): void => {
  mode.value = 'add';
  editIndex.value = null;
  resetForm();
  isOpen.value = true;
  snapshot.value = JSON.stringify(form);
};

const openEdit = (index: number, row: ParamRow): void => {
  mode.value = 'edit';
  editIndex.value = index;
  Object.assign(form, {
    refprojectid: row.refprojectid,
    instaggr: row.instaggr || 'avg',
    //E12：skip 已取消（旧值后端归一 zero）
    missingpolicy: row.missingpolicy === 'skip' ? 'zero' : (row.missingpolicy || 'zero'),
  });
  isOpen.value = true;
  snapshot.value = JSON.stringify(form);
};

const validate = (): boolean => {
  if (!form.refprojectid) {
    ElMessageBox.alert('请选择引用项目', '提示', { type: 'warning' });
    return false;
  }
  return true;
};

const saveSubmit = (): void => {
  if (!validate()) { return; }
  const proj = props.projectOptions.find((o) => o.id === form.refprojectid);
  if (!proj) {
    ElMessageBox.alert('所选项目不存在', '提示', { type: 'error' });
    return;
  }
  emit('ok', {
    refprojectid: form.refprojectid,
    instaggr: form.instaggr,
    missingpolicy: form.missingpolicy,
    prokey: proj.prokey,
    key: proj.prokey,
  }, mode.value, editIndex.value);
  isOpen.value = false;
};

const onBeforeClose = (done: () => void): void => {
  if (JSON.stringify(form) !== snapshot.value) {
    ElMessageBox.confirm('有未保存修改，关闭将丢弃，确认？', '未保存', { type: 'warning' })
      .then(done).catch(() => {});
  } else {
    done();
  }
};

defineExpose({ openAdd, openEdit });
</script>
<style scoped>
.unit-form {
  width: 100%;
}
.field-hint {
  width: 100%;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
  margin-top: 2px;
}
.section-hint {
  margin: 0 0 10px;
}
</style>
