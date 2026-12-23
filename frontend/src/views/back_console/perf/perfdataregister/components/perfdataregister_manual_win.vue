<template>
  <!--池数据手工录入（测试造数通道）：注册行随宿主抽屉锁定，单行表单走后端接收中枢，来源标记 4=手工录入-->
  <el-dialog v-model="visible" title="手工录入池数据" width="560px" top="8vh" append-to-body
    :close-on-click-modal="false" @closed="resetAll">
    <el-alert type="info" :closable="false" show-icon class="manual-tip">
      <template #title>
        测试造数专用：录入行与 HTTP/Excel 数据走同一套校验（精度、区间、选项、发生日窗口），
        来源列标记为「手工录入」，可用「作废选定」清理。
      </template>
    </el-alert>

    <el-form ref="formRef" :model="form" :rules="rules" label-width="92px" class="manual-form">
      <el-form-item label="注册行">
        <el-tag type="info" effect="plain" size="large" class="reg-tag">{{ current?.REGNAME ?? '—' }}</el-tag>
        <div v-if="current" class="field-hint">
          注册Key：{{ current.REGKEY ?? '—' }}；类型：{{ VALUETYPE_LABEL[current.VALUETYPE] ?? current.VALUETYPE }}
          <template v-if="current.PUSHWINDOWDAYS">；推送窗口 {{ current.PUSHWINDOWDAYS }} 天</template>
        </div>
      </el-form-item>

      <el-form-item label="主体" prop="subjectKey">
        <!--人：选人器回填登录名（SUBJECTKEY 须与池行登录名完全一致）-->
        <el-input v-if="current?.SUBJECTTYPE === '1'" v-model="subjectDisplay" readonly class="full"
          placeholder="点右侧选择人员，回填登录名">
          <template #append>
            <el-button @click="userChooseRef?.openWin(true)">选人</el-button>
          </template>
        </el-input>
        <!--机构：选机构器回填机构 ID-->
        <el-input v-else-if="current?.SUBJECTTYPE === '2'" v-model="subjectDisplay" readonly class="full"
          placeholder="点右侧选择机构，回填机构 ID">
          <template #append>
            <el-button @click="orgChooseRef?.openWin(true)">选机构</el-button>
          </template>
        </el-input>
        <!--公司型固定 NONE，与入池处理器同口径-->
        <el-input v-else-if="current?.SUBJECTTYPE === '3'" model-value="NONE" disabled class="full" />
        <el-input v-else disabled class="full" placeholder="注册行缺失，无法录入" />
      </el-form-item>

      <el-form-item label="发生日" prop="occurDate">
        <el-date-picker v-model="form.occurDate" type="date" value-format="YYYYMMDD" class="full"
          placeholder="选择业务发生日" />
      </el-form-item>

      <el-form-item v-if="current?.VALUETYPE === '11'" label="值" prop="optVal">
        <el-select v-model="form.optVal" filterable placeholder="选择选项值" class="full">
          <el-option v-for="o in optionItems" :key="o.value" :value="o.value" :label="o.label" />
        </el-select>
      </el-form-item>
      <el-form-item v-else label="值" prop="numVal">
        <el-input-number v-model="form.numVal" :controls="false" class="full"
          :min="current?.MINVAL ?? undefined" :max="current?.MAXVAL ?? undefined"
          :precision="current?.SCALE ?? undefined" placeholder="录入数值" />
        <div v-if="current" class="field-hint">
          <template v-if="current.MINVAL != null || current.MAXVAL != null">
            区间 [{{ current.MINVAL ?? '不限' }}，{{ current.MAXVAL ?? '不限' }}]；
          </template>
          小数位 {{ current.SCALE ?? 2 }} 位（超出按注册快照拒绝）
        </div>
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="onSubmit">提交入池</el-button>
    </template>

    <LocaluserChoose ref="userChooseRef" :single="true" :choose-handle="onUserChosen" />
    <OrgChoose ref="orgChooseRef" :choosehandle="onOrgChosen" />
  </el-dialog>
</template>

<script setup lang="ts">
import LocaluserChoose from '@/views/system/localuser/localuser_choose.vue';
import OrgChoose from '@/components/datas/org_choose.vue';
import notice from '@/components/msg/FarmNotice';
import { computed, ref, watch } from 'vue';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import dayjs from 'dayjs';
import { manualInsertPoolValue, VALUETYPE_LABEL, type RegisterRow } from '../utils/perfdataregister';

interface OptionItem { label: string; value: string; score?: number }

const props = defineProps<{
  modelValue: boolean;
  /**宿主抽屉锁定的来源注册行（唯一入口保证非空，类型留空做防御） */
  register: RegisterRow | null;
}>();
const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  success: [];
}>();

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
});

const formRef = ref<FormInstance>();
const userChooseRef = ref();
const orgChooseRef = ref();
const saving = ref(false);
const form = ref({
  subjectKey: '',
  occurDate: dayjs().format('YYYYMMDD'),
  numVal: undefined as number | undefined,
  optVal: '',
});
/**机构选择器只回 ID，额外留中文名做输入框展示（提交仍只发 ID） */
const subjectLabel = ref('');

const current = computed(() => props.register);
const subjectDisplay = computed(() => {
  if (!form.value.subjectKey) {
    return '';
  }
  return subjectLabel.value ? `${subjectLabel.value}（${form.value.subjectKey}）` : form.value.subjectKey;
});
const optionItems = computed<OptionItem[]>(() => {
  const raw = current.value?.OPTIONSJSON;
  if (!raw) {
    return [];
  }
  try {
    return JSON.parse(raw) as OptionItem[];
  } catch {
    return [];
  }
});

const rules: FormRules = {
  subjectKey: [{ required: true, message: '主体不能为空', trigger: 'change' }],
  occurDate: [{ required: true, message: '请选择发生日', trigger: 'change' }],
  numVal: [{ required: true, message: '请录入数值', trigger: 'blur' }],
  optVal: [{ required: true, message: '请选择选项值', trigger: 'change' }],
};

const onUserChosen = (loginnames: string[]) => {
  form.value.subjectKey = loginnames[0] ?? '';
  subjectLabel.value = '';
};
const onOrgChosen = (org: { id: string; name: string }) => {
  form.value.subjectKey = org.id;
  subjectLabel.value = org.name;
};

const onSubmit = async () => {
  if (!formRef.value || !current.value) {
    return;
  }
  try {
    await formRef.value.validate();
  } catch {
    return;
  }
  const isOption = current.value.VALUETYPE === '11';
  saving.value = true;
  try {
    await manualInsertPoolValue({
      registerId: current.value.ID,
      subjectKey: form.value.subjectKey,
      occurDate: form.value.occurDate,
      value: isOption ? form.value.optVal : String(form.value.numVal),
    });
    ElMessage.success('已入池 1 条（来源：手工录入）');
    emit('success');
    visible.value = false;
  } catch (e) {
    notice.byError(e instanceof Error ? e.message : String(e));
  } finally {
    saving.value = false;
  }
};

const resetAll = () => {
  formRef.value?.clearValidate();
  form.value = {
    subjectKey: '',
    occurDate: dayjs().format('YYYYMMDD'),
    numVal: undefined,
    optVal: '',
  };
  subjectLabel.value = '';
};

/**开窗：发生日默认今天，公司型同步补 NONE（注册行由宿主抽屉锁定，不存在切换） */
watch(() => props.modelValue, (open) => {
  if (!open) {
    return;
  }
  resetAll();
  if (props.register?.SUBJECTTYPE === '3') {
    form.value.subjectKey = 'NONE';
  }
});
</script>

<style scoped>
.manual-tip {
  margin-bottom: 16px;
}
.manual-form {
  padding-right: 12px;
}
.full {
  width: 100%;
}
.field-hint {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}
.reg-tag {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
