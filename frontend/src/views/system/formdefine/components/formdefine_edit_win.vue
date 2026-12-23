<template>
  <el-dialog v-model="isOpenWin" :title="isCreate ? '新建表单' : '修改表单'" width="480px" append-to-body
    :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
    <el-form :model="form" label-width="92px">
      <el-form-item label="表单名称" required>
        <el-input v-model="form.name" maxlength="64" />
      </el-form-item>
      <el-form-item label="绑定标识" required>
        <div class="key-input-row">
          <el-input v-model="form.formkey" :disabled="!isCreate" maxlength="64"
            placeholder="大写字母/数字/下划线，如 HR_EMP_PROFILE" />
          <el-button v-if="isCreate" type="primary" plain  title="按表单名称自动生成" @click="genKey" >自动</el-button>
          <el-button v-if="isCreate" type="primary" plain @click="openAnchorWin" style="margin-left: 0px;">系统</el-button>
        </div>
        <div class="key-tip">业务按标识绑定本表单（如工作流），保存后不可修改；锚点 KEY 是后端注册的业务锚点，附说明</div>
      </el-form-item>
      <el-form-item label="状态">
        <el-radio-group v-model="form.state">
          <el-radio value="1">启用</el-radio>
          <el-radio value="0">停用</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.note" type="textarea" :rows="2" maxlength="256" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="isOpenWin = false">取消</el-button>
      <el-button type="primary" @click="submit">保存</el-button>
    </template>
  </el-dialog>

  <!--锚点 KEY 选择窗口（后端枚举注册清单+占用状态；卡片式选择）-->
  <el-dialog v-model="anchorWinOpen" title="选择锚点 KEY" width="620px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="anchor-tip">
      锚点 KEY 是在后端注册的特殊业务锚点（消费方代码按此 KEY 绑定），点击卡片选中并回填绑定标识。
    </div>
    <div v-loading="anchorLoading" class="anchor-list">
      <div v-for="item in anchorList" :key="item.key" class="anchor-card" :class="{ 'is-used': !!item.usedBy }"
        @click="!item.usedBy && chooseAnchor(item)">
        <div class="anchor-card-head">
          <el-icon class="anchor-icon">
            <Connection />
          </el-icon>
          <span class="anchor-key">{{ item.key }}</span>
          <el-tag v-if="item.usedBy" type="info" size="small" effect="plain" class="anchor-state">
            已被「{{ item.usedBy }}」占用
          </el-tag>
          <el-tag v-else type="success" size="small" effect="light" class="anchor-state">可用</el-tag>
        </div>
        <div class="anchor-title">{{ item.title }}</div>
        <div class="anchor-note">{{ item.note }}</div>
      </div>
      <div v-if="!anchorLoading && anchorList.length === 0" class="anchor-empty">
        暂无注册的锚点 KEY（在后端 FormAnchorKeyEnum 中注册）
      </div>
    </div>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//表单定义新增/编辑弹窗：KEY 仅新建时可填（保存后只读，防业务绑定失效）
import { reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';

interface DefineRow {
  ID: string; NAME: string; FORMKEY: string; CATEGORYID: string; STATE: string; NOTE: string;
}

const emit = defineEmits(['saved']);
const isOpenWin = ref(false);
const isCreate = ref(true);
const form = reactive({ id: '', name: '', formkey: '', categoryid: 'NONE', state: '1', note: '' });

//---------------- 锚点 KEY 选择 ----------------
interface AnchorItem { key: string; title: string; note: string; usedBy: string }
const anchorWinOpen = ref(false);
const anchorLoading = ref(false);
const anchorList = ref<AnchorItem[]>([]);
const openAnchorWin = () => {
  anchorWinOpen.value = true;
  anchorLoading.value = true;
  farm2Request.submit('api/formdefine/anchorkeys', RequestTypeEnum.get, null, undefined)
    .then((response) => {
      anchorList.value = (response.data || []) as AnchorItem[];
    }).catch((msg: string) => notice.byError(msg))
    .finally(() => { anchorLoading.value = false; });
};
const chooseAnchor = (row: AnchorItem) => {
  form.formkey = row.key;
  anchorWinOpen.value = false;
};

/**自动生成标识：提取名称中英文/数字段转大写下划线连接（有语义）；
纯中文名则 FORM_+时间编码（保证唯一合法，格式 ^[A-Z][A-Z0-9_]{1,63}$） */
const genKey = () => {
  const parts = form.name.match(/[a-zA-Z0-9]+/g) || [];
  let key = parts.join('_').toUpperCase().replace(/^(\d)/, 'F$1');
  if (!key) {
    key = 'FORM_' + Date.now().toString(36).toUpperCase();
  }
  form.formkey = key.substring(0, 64);
};

/**打开：create 模式传 null+categoryid；edit 模式传行数据 */
const openWin = (row: DefineRow | null, categoryid?: string) => {
  isCreate.value = !row;
  form.id = row?.ID || '';
  form.name = row?.NAME || '';
  form.formkey = row?.FORMKEY || '';
  form.categoryid = row?.CATEGORYID || categoryid || 'NONE';
  form.state = row?.STATE || '1';
  form.note = row?.NOTE || '';
  isOpenWin.value = true;
};

const submit = () => {
  if (!form.name.trim()) { notice.byError('请填写表单名称'); return; }
  if (isCreate.value && !/^[A-Z][A-Z0-9_]{1,63}$/.test(form.formkey)) {
    notice.byError('绑定标识须为大写字母开头的字母/数字/下划线(2~64位)');
    return;
  }
  farm2Request.submit('api/formdefine', isCreate.value ? RequestTypeEnum.post : RequestTypeEnum.put, null, { ...form })
    .then(() => {
      notice.bySuccess('已保存');
      isOpenWin.value = false;
      emit('saved');
    }).catch((msg: string) => notice.byError(msg));
};

defineExpose({ openWin });
</script>
<style scoped>
.key-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 2px;
}

.key-input-row {
  display: flex;
  gap: 8px;
  width: 100%;
}

.anchor-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-bottom: 10px;
}

/*锚点卡片列表*/
.anchor-list {
  max-height: 400px;
  overflow-y: auto;
}

/*锚点卡片：可用 hover 提亮可点选；占用置灰禁点*/
.anchor-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 10px 14px;
  margin-bottom: 10px;
  background: var(--el-bg-color);
  cursor: pointer;
  transition: border-color 0.15s, box-shadow 0.15s;
}

.anchor-card:not(.is-used):hover {
  border-color: var(--el-color-primary);
  box-shadow: var(--el-box-shadow-light);
}

.anchor-card.is-used {
  background: var(--el-fill-color-light);
  cursor: not-allowed;
  opacity: 0.75;
}

.anchor-card-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.anchor-icon {
  color: var(--el-color-primary);
  font-size: 16px;
  flex-shrink: 0;
}

.anchor-key {
  flex: 1;
  min-width: 0;
  font-family: Consolas, Monaco, monospace;
  font-size: 14px;
  font-weight: 600;
  color: var(--el-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.anchor-card.is-used .anchor-key,
.anchor-card.is-used .anchor-icon {
  color: var(--el-text-color-secondary);
}

.anchor-state {
  flex-shrink: 0;
}

.anchor-title {
  font-size: 13px;
  font-weight: 600;
  margin-top: 6px;
}

.anchor-note {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
  margin-top: 4px;
}

.anchor-empty {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  text-align: center;
  padding: 24px 0;
}
</style>
