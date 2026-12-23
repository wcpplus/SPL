<template>
  <!--单值紧凑录入窗（R23 F6b，F3-3 起承载评分附件录入）：评价表单行内只显值槽，点槽位开此窗录入。
      窗内放真实控件与完整辅助信息（区间/单位/档分/字数/扩展名）；确定才回写，取消丢弃。
      评分宿主（perfetask_score_win）附件走 094 端点真实上传并随票保存；
      sandbox=true 的三个预览/试算宿主附件区只显说明、不渲染上传控件（confirm 不回写 files）。-->
  <el-dialog v-model="isOpenWin" :title="val.name || '指标值录入'" width="min(420px, calc(100vw - 16px))"
    append-to-body :close-on-click-modal="false"
    style="background-color: var(--el-skc-theme-body-back-c);">
    <div v-if="val.valuekey" class="vv-body">
      <!--头：类型/必填/值 key-->
      <div class="vv-head">
        <el-tag size="small" effect="plain">{{ formatValueType(val.valuetype) }}</el-tag>
        <el-tag v-if="val.isrequired === '1'" size="small" type="danger" effect="plain">必填</el-tag>
        <span class="vv-key">{{ val.valuekey }}</span>
      </div>

      <!--数字：区间/单位辅助 + 越界提示（不硬拦，P4 校验口径待定）-->
      <template v-if="val.valuetype === '3'">
        <div class="vv-hints">
          <span class="vv-hint">{{ numScale === 0 ? '整数' : numScale + ' 位小数' }}</span>
          <span v-if="val.unit" class="vv-hint">单位：{{ val.unit }}</span>
          <span v-if="rangeText()" class="vv-hint">取值区间：{{ rangeText() }}</span>
        </div>
        <el-input-number v-model="form.num" :precision="numScale" :step="numStep"
          controls-position="right" class="vv-ctrl" placeholder="请输入数值" />
        <div v-if="outOfRange()" class="vv-err">
          <el-icon><WarningFilled /></el-icon>当前数值超出取值区间
        </div>
      </template>

      <!--选项单选：竖排带档分，便于窗内看全辅助信息-->
      <template v-else-if="val.valuetype === '11'">
        <el-radio-group v-model="form.opt" class="vv-opts">
          <el-radio v-for="o in val.options || []" :key="o.value" :value="o.value" border
            class="vv-opt">
            <span>{{ o.label }}</span>
            <span v-if="o.score != null" class="vv-opt-score">{{ o.score }} 分</span>
            <span v-else class="vv-opt-score vv-opt-score-na">档分挂接时配置</span>
          </el-radio>
        </el-radio-group>
      </template>

      <!--文本-->
      <template v-else-if="val.valuetype === '1'">
        <el-input v-model="form.txt" :maxlength="val.validlen ?? 256" show-word-limit
          class="vv-ctrl" placeholder="请输入文本" />
      </template>

      <!--长文本-->
      <template v-else-if="val.valuetype === '2'">
        <el-input v-model="form.txt" type="textarea" :rows="4"
          :maxlength="val.validlen ?? 2000" show-word-limit placeholder="请输入" />
      </template>

      <!--日期-->
      <template v-else-if="val.valuetype === '4'">
        <el-date-picker v-model="form.txt" type="date" class="vv-ctrl"
          value-format="YYYY-MM-DD" placeholder="请选择日期" />
      </template>

      <!--附件（F3-3）：已选清单+上传公共件（绩效专属端点，点码 094）；只读态仅清单预览/下载-->
      <template v-else-if="val.valuetype === '7'">
        <div v-if="!readonly" class="vv-file-sub">
          允许类型：{{ val.exnames || '跟随系统全局白名单' }}
        </div>
        <div v-if="form.files && form.files.length" class="vv-file-list">
          <div v-for="(fid, idx) in form.files" :key="fid" class="vv-file-item">
            <el-icon class="vv-file-icon"><Document /></el-icon>
            <span class="vv-file-name" :title="fileName(fid)">{{ fileName(fid) }}</span>
            <!--预览仅已注册的持久文件可用（本会话新传的临时文件无转换产物，同 HR 档案附件规则；
                只读查看的票全部已持久化，故只读态恒可预览）-->
            <el-button v-if="!readonly && registeredIds.has(fid)" link type="primary" icon="View"
              title="预览" @click="preview(fid)" />
            <el-button v-if="readonly" link type="primary" icon="View"
              title="预览" @click="preview(fid)" />
            <el-button link type="primary" icon="Download" title="下载" @click="download(fid)" />
            <el-button v-if="!readonly" link type="danger" icon="Delete" title="移除"
              @click="removeFile(idx)" />
          </div>
        </div>
        <el-empty v-else description="暂未上传附件" :image-size="48" />
        <!--沙盒宿主（指标/组预览、设计器试算）不落库，禁用真实上传，免产生无人注销的临时文件（审查 L2）-->
        <el-alert v-if="sandbox" type="info" :closable="false" show-icon
          title="预览沙盒不支持上传附件，附件上传请在员工评分窗口操作" class="vv-sandbox-tip" />
        <File_upload_box
          v-else-if="!readonly"
          model="FILE"
          :multiple="true"
          :show-history="false"
          :hide-tab-header="true"
          :ex-names="exNameList"
          :action="uploadAction"
          :success-handle="onUploaded"
          :error-handle="onUploadError"
        />
      </template>

      <!--填写提示：管理员维护的口径说明，控件下方灰字（纯文本，保留换行）-->
      <div v-if="val.inputtip" class="vv-tip">{{ val.inputtip }}</div>
    </div>
    <template #footer>
      <div class="vv-footer">
        <!--只读查看：无清空/确定（不产生回写），仅关闭-->
        <template v-if="readonly">
          <span class="vv-footer-right">
            <el-button @click="isOpenWin = false">关 闭</el-button>
          </span>
        </template>
        <template v-else>
          <el-button plain @click="onClear">清 空</el-button>
          <span class="vv-footer-right">
            <el-button @click="isOpenWin = false">取 消</el-button>
            <el-button type="primary" @click="onConfirm">确 定</el-button>
          </span>
        </template>
      </div>
    </template>
    <!--附件预览抽屉（通用模式；仅已注册持久文件的预览按钮会触发）-->
    <File_view_win ref="fileViewRef" />
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//预览原型·单值紧凑录入窗：供 perfindicator_preview_win 的行内值槽调用。
//打开时把当前试填值拷贝进本地 form，确定才 emit confirm 回写，取消不影响行内状态。
import { computed, reactive, ref } from 'vue';
import { WarningFilled } from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';
import dictinarys from '../utils/dictinarys';
import type { IndicatorValueForm } from '../utils/perfindicator';
import File_upload_box from '@/views/system/resourcefile/components/file_upload_box.vue';
import File_view_win from '@/views/web_page/know/components/file_view_win.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { ETASK_API, type AttachmentView } from '../../perfetask/utils/perfetask';

const formatValueType = dictinarys.formatValueType;

type SlotVal = { num: number | null; opt: string; txt: string; files?: string[] };
const emit = defineEmits<{ (e: 'confirm', valuekey: string, v: SlotVal): void }>();
/**
 * 沙盒模式：指标库预览/评价表预览/设计器试算三宿主传 true——它们的 confirm 不回写 files，
 * 附件区只展示说明，不渲染真实上传控件（否则会落 STATE=0 临时文件且无人注销，审查 L2）
 */
const props = defineProps<{ sandbox?: boolean; uploadUrl?: string }>();

const isOpenWin = ref(false);
const val = reactive<IndicatorValueForm>({
  valuekey: '', name: '', valuetype: '1', isrequired: '0',
});
const form = reactive<SlotVal>({ num: null, opt: '', txt: '', files: [] });
/** 文件 ID→元数据（本会话上传+openWin 注入的已存回显，仅用于文件名展示） */
const metaById = reactive(new Map<string, AttachmentView>());
/** 已注册持久文件 ID 集（仅这些文件有在线预览能力；本会话新传临时文件不在内） */
const registeredIds = ref(new Set<string>());
/** 只读模式（已提交评价单查看）：隐藏上传/移除/清空/确定，附件清单仅预览/下载 */
const readonly = ref(false);
/** 附件预览抽屉（复用知识模块文件预览组件；knowId 传空=通用模式，同 HR 档案附件） */
const fileViewRef = ref<InstanceType<typeof File_view_win>>();
/** 绩效专属上传端点（D-53，点码 094 授 ROLE-EMP） */
const uploadAction = computed(() => props.uploadUrl || ETASK_API.attachmentUpload);

/**数字型有效小数位数（历史值未配 scale 时按默认 2） */
const numScale = computed(() => (val.scale == null ? 2 : val.scale));
/**步进：整数 1，小数 10^-scale */
const numStep = computed(() => (numScale.value === 0 ? 1 : Number(Math.pow(10, -numScale.value).toFixed(6))));

const rangeText = () => {
  const lo = val.minval != null ? String(val.minval) : '';
  const hi = val.maxval != null ? String(val.maxval) : '';
  if (!lo && !hi) return '';
  if (!lo) return `≤ ${hi}`;
  if (!hi) return `≥ ${lo}`;
  return `${lo} ~ ${hi}`;
};
const outOfRange = () => {
  if (form.num == null) return false;
  return (val.minval != null && form.num < val.minval)
    || (val.maxval != null && form.num > val.maxval);
};

/**
 * 打开录入窗。
 * @param v       值定义（附件型读 exnames 白名单）
 * @param current 当前槽值（附件型用 files）
 * @param metas   F3-3 已存附件回显元数据（宿主从 ticket.fileMetas 取，可空）
 * @param readOnly 只读查看（已提交票）：附件清单仅预览/下载，无任何写控件
 */
const openWin = (v: IndicatorValueForm, current: SlotVal, metas?: AttachmentView[],
  readOnly = false) => {
  Object.assign(val, {
    valuekey: '', name: '', valuetype: '1', minval: null, maxval: null, scale: null, unit: '',
    options: null, exnames: '', isrequired: '0', inputtip: '', validlen: null,
  }, v);
  form.num = current.num;
  form.opt = current.opt;
  form.txt = current.txt;
  form.files = [...(current.files ?? [])];
  metaById.clear();
  for (const m of metas ?? []) {
    metaById.set(m.id, m);
  }
  //已注册集合随每次开窗重建：只有取票回显带来的文件可预览，本会话新传的临时文件不进集合
  registeredIds.value = new Set((metas ?? []).map((m) => m.id));
  readonly.value = readOnly;
  isOpenWin.value = true;
};

/**附件白名单：逗号串→无点小写数组（空=组件回落系统全局白名单） */
const exNameList = computed<string[]>(() =>
  (val.exnames ?? '').split(/[,，]/).map((s) => s.trim().replace('.', '').toLowerCase())
    .filter(Boolean));

/**上传成功：追加 ID（去重）并缓存元数据供清单展示 */
const onUploaded = (response: { data: AttachmentView }) => {
  const f = response.data;
  if (!f?.id) {
    return;
  }
  metaById.set(f.id, f);
  if (!form.files) {
    form.files = [];
  }
  if (!form.files.includes(f.id)) {
    form.files.push(f.id);
  }
};

const onUploadError = ({ message }: { message: string }) => {
  ElMessage.error(message);
};

const fileName = (fid: string) => metaById.get(fid)?.title || metaById.get(fid)?.filename || fid;

const download = (fid: string) => {
  window.open(farm2Request.getFullPath('api/files/download/' + fid), '_blank');
};

/**在线预览：通用模式（knowId 传空），图片直显/PDF·Office 走转换服务 */
const preview = (fid: string) => fileViewRef.value?.openWin(fid, '', true);

const removeFile = (idx: number) => form.files?.splice(idx, 1);

/**清空仅清窗内本地值，不关窗；点取消仍可恢复进入时的原值*/
const onClear = () => {
  form.num = null;
  form.opt = '';
  form.txt = '';
  form.files = [];
};

const onConfirm = () => {
  emit('confirm', val.valuekey, {
    num: form.num, opt: form.opt, txt: form.txt,
    //附件型回传 ID 清单副本；非附件型给空数组不影响既有三槽消费
    files: [...(form.files ?? [])],
  });
  isOpenWin.value = false;
};

defineExpose({ openWin });
</script>
<style scoped>
.vv-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.vv-footer {
  display: flex;
  align-items: center;
}

.vv-footer-right {
  margin-left: auto;
}

.vv-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.vv-key {
  font-family: Consolas, Monaco, monospace;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
}

.vv-hints {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
}

.vv-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.vv-ctrl {
  width: 100%;
}

.vv-tip {
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
  white-space: pre-line;
}

.vv-err {
  display: flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
  color: var(--el-color-danger);
}

.vv-opts {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.vv-opt {
  width: 100%;
  margin-right: 0;
  height: auto;
  padding: 6px 10px;
  background-color: #fff;
}

.vv-opt:hover,
.vv-opt.is-checked {
  background-color: #fff;
}

.vv-opt-score {
  margin-left: 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-color-primary);
}

.vv-opt-score-na {
  font-weight: 400;
  color: var(--el-text-color-placeholder);
}

.vv-file-sub {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}

.vv-sandbox-tip {
  margin-top: 8px;
}

.vv-file-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.vv-file-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 5px 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
}

.vv-file-icon {
  color: var(--el-color-primary);
  flex-shrink: 0;
}

.vv-file-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
