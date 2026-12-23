<template>
  <!--360 评价人组 新建/编辑 同一弹窗（P4-F1，项目级资源；6 型评分单元按组引用）-->
  <Farm_section_dialog v-model="isOpen" :title="mode === 'add' ? '新建360评价人组' : '编辑360评价人组'"
    width="680px" :saving="savingFlag" @save="saveSubmit">
    <el-form :model="form" label-width="96px" class="rg-form">
      <Farm_dialog_section title="基本信息">
        <el-form-item label="组名" required>
          <el-input v-model="form.name" maxlength="128" show-word-limit placeholder="如：跨部门互评组" />
        </el-form-item>
        <el-form-item>
          <template #label><span class="lbl-with-tip">圈人模式<el-tooltip placement="top" effect="light">
            <template #content>
              <div>直接发卷=系统按"评价人数"自动抽取，未设人数则候选全员发卷；</div>
              <div>HR圈定=候选名单先冻结，开窗评价前由 HR 在候选中人工勾选确认</div>
            </template>
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip></span></template>
          <el-radio-group v-model="form.pickmode">
            <el-radio value="1">直接发卷</el-radio>
            <el-radio value="2">HR圈定</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.note" type="textarea" maxlength="512" show-word-limit :rows="2" />
        </el-form-item>
      </Farm_dialog_section>

      <Farm_dialog_section title="候选范围">
        <Postscope_editor v-model="scope" :allow-users="true" empty-text="（至少选择一类范围）" />
      </Farm_dialog_section>

      <Farm_dialog_section title="评价人数">
        <el-form-item>
          <template #label><span class="lbl-with-tip">评价人数<el-tooltip placement="top" effect="light">
            <template #content>
              <template v-if="form.pickmode === '1'">
                <div>留空=候选范围内全部评价；</div>
                <div>填写 N=候选多于 N 人时随机抽取 N 人（同配置重放结果一致），候选不足 N 人则全员评价</div>
              </template>
              <template v-else>
                <div>HR圈定开窗时的建议人数（不强制），留空=不提示数量</div>
              </template>
            </template>
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip></span></template>
          <el-input-number v-model="form.ratercount" :min="1" :step="1" :precision="0"
            controls-position="right" placeholder="全员" />
        </el-form-item>
        <el-form-item>
          <template #label><span class="lbl-with-tip">最少有效<el-tooltip placement="top" effect="light">
            <template #content>
              <div>算分闸：实际收到的有效票少于该数时，该评价单元挂起不出分，转人工处理；</div>
              <div>留空=不限制；不能大于评价人数 N</div>
            </template>
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip></span></template>
          <el-input-number v-model="form.minrater" :min="1" :step="1" :precision="0"
            controls-position="right" placeholder="不限" />
        </el-form-item>
        <el-alert v-if="form.pickmode === '1' && form.ratercount == null" type="info" :closable="false" show-icon class="rg-warn"
          title="全员评价时大名单（如全公司）会产生较多评价任务；周期启动时系统会按实际候选规模给出容量提醒" />
      </Farm_dialog_section>
    </el-form>

    <template #footer>
      <el-button @click="isOpen = false">取消</el-button>
      <el-button type="primary" :loading="savingFlag" @click="saveSubmit">保存</el-button>
    </template>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//360 组保存窗：范围 v-model 绑 ScopeJson 对象，提交时序列化。
import { reactive, ref } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Postscope_editor from '../components/postscope_editor.vue';
import { isScopeEmpty, type RaterGroupNode, type ScopeJson } from '../utils/perfproject';

const emit = defineEmits<{ (e: 'saved'): void }>();

const isOpen = ref(false);
const savingFlag = ref(false);
const mode = ref<'add' | 'edit'>('add');
const editId = ref('');
const projectId = ref('');

const form = reactive({
  name: '',
  pickmode: '1',
  ratercount: null as number | null,
  minrater: null as number | null,
  note: '',
});
const scope = ref<ScopeJson>({});

const resetForm = () => {
  form.name = '';
  form.pickmode = '1';
  form.ratercount = null;
  form.minrater = null;
  form.note = '';
  scope.value = {};
};

const openAdd = (pid: string) => {
  projectId.value = pid;
  mode.value = 'add';
  editId.value = '';
  resetForm();
  isOpen.value = true;
};

const openEdit = (row: RaterGroupNode) => {
  projectId.value = row.projectid;
  mode.value = 'edit';
  editId.value = row.id;
  form.name = row.name;
  form.pickmode = row.pickmode || '1';
  form.ratercount = row.ratercount;
  form.minrater = row.minrater;
  form.note = row.note || '';
  try {
    scope.value = row.scopejson ? JSON.parse(row.scopejson) as ScopeJson : {};
  } catch {
    scope.value = {};
  }
  isOpen.value = true;
};

const saveSubmit = async () => {
  if (!form.name.trim()) { notice.byError('请填写组名'); return; }
  if (isScopeEmpty(scope.value)) { notice.byError('候选范围至少选择一类（岗位/机构/角色/指定人）'); return; }
  if (form.minrater != null && form.minrater < 1) {
    notice.byError('最少有效票须 ≥1');
    return;
  }
  if (form.ratercount != null && form.ratercount < 1) {
    notice.byError('评价人数须 ≥1');
    return;
  }
  if (form.minrater != null && form.ratercount != null && form.minrater > form.ratercount) {
    notice.byError('最少有效票不能大于评价人数');
    return;
  }
  const payload = {
    projectid: projectId.value,
    name: form.name.trim(),
    scopejson: JSON.stringify(scope.value),
    pickmode: form.pickmode,
    ratercount: form.ratercount ?? null,
    minrater: form.minrater,
    note: form.note || null,
  };
  savingFlag.value = true;
  try {
    if (mode.value === 'add') {
      await farm2Request.submit('api/perfratergroup', RequestTypeEnum.post, undefined, payload);
    } else {
      await farm2Request.submit('api/perfratergroup/' + editId.value, RequestTypeEnum.put, undefined, payload);
    }
    notice.bySuccess('保存成功');
    isOpen.value = false;
    emit('saved');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    savingFlag.value = false;
  }
};

defineExpose({ openAdd, openEdit });
</script>

<style scoped>
.rg-warn {
  width: 100%;
  margin-bottom: 4px;
}
/*label 文本+ⓘ 图标 flex 居中（不依赖行高/vertical-align，避免图标偏上）*/
.lbl-with-tip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
/*辅助说明收进 info 图标（同指标/单元表单口径：灰图标，hover 主色）*/
.field-tip-icon {
  font-size: 15px;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.field-tip-icon:hover {
  color: var(--el-color-primary);
}
/*分区卡 padding-bottom 仅 2px：范围编辑器与末个 alert 自身无下 margin，补底白防贴边*/
.rg-form :deep(.scope-editor) {
  margin-bottom: 6px;
}
.rg-form :deep(.farm-dialog-section:last-child) {
  padding-bottom: 14px;
}
</style>
