<template>
  <!--分组 新建（结构操作小窗：名/key 即时保存）/重命名（仅名；key 锁定）-->
  <el-dialog v-model="isOpen" :title="mode === 'add' ? '新建' + typeName : '重命名分组'" width="480px"
    append-to-body :close-on-click-modal="false">
    <el-form :model="form" label-width="92px" @submit.prevent>
      <el-form-item v-if="mode === 'add'" label="上级分组">
        {{ parentName }}
      </el-form-item>
      <el-form-item v-if="mode === 'add'" label="分组类型">
        {{ typeName }}
      </el-form-item>
      <el-form-item v-if="mode === 'rename'" label="分组类型">
        {{ typeName }}
      </el-form-item>
      <el-form-item label="分组名称" required>
        <el-input ref="nameInputRef" v-model="form.name" maxlength="256" placeholder="如：业绩" />
      </el-form-item>
      <el-form-item v-if="mode === 'add'" label="分组标识" required>
        <el-input v-model="form.grpkey" maxlength="16"
          placeholder="自动短码 g###；或小写字母开头 2~16 位，项目内唯一">
          <template #append>
            <el-button icon="MagicStick" type="primary" plain
              title="自动生成（g+3位顺序号，撞码由后端唯一校验兜底）" @click="genKey" />
          </template>
        </el-input>
      </el-form-item>
      <el-form-item v-else label="分组标识">
        <el-input :model-value="form.grpkey" disabled />
      </el-form-item>
      <!--权重随建组顺手配（2026-12 界面简化）：仅新建模式；留空=未配，口径同右侧面板-->
      <el-form-item v-if="mode === 'add'" label="分组权重">
        <el-input-number v-model="form.weight" :precision="2" :step="1" :min="0" :max="100"
          controls-position="right" placeholder="留空＝未配（按0）" class="weight-input" />
        <span class="weight-unit">%</span>
        <div class="weight-hint">在上级聚合组眼中的权重；留空＝未配，按 0 计入并在方案校验时提示，之后可在右侧面板补配</div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="isOpen = false">取消</el-button>
      <el-button type="primary" :loading="savingFlag" @click="saveSubmit">保存</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//结构操作即时保存：新建 POST /api/perfgroup；重命名 PUT（带当前权重/分数，避免白名单全量覆盖被清空）
import { nextTick, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { GROUP_TYPE_NAME, nextShortCode, type GroupNode } from '../utils/perfproject';

const emit = defineEmits<{ (e: 'saved'): void }>();

const isOpen = ref(false);
const savingFlag = ref(false);
const nameInputRef = ref();
/**add=新建（选父后弹窗）；rename=重命名*/
const mode = ref<'add' | 'rename'>('add');
const grouptype = ref('1');
const parentName = ref('');
const form = reactive({ id: '', projectid: '', parentid: '', name: '', grpkey: '',
  weight: null as number | null });
/**重命名时携带的当前面板值（后端 edit 白名单全量覆盖+childaggr 为 @NotBlank，不传会被 400/置空；
 * P4-F0：itemagg/FORMULAITEM 已下沉评分单元，不再经组 PUT 提交）*/
const carry = reactive<{ weight: number | null; maxscore: number | null;
  capplus: number | null; capminus: number | null; initscore: number | null;
  childaggr: string }>({
  weight: null, maxscore: null, capplus: null, capminus: null,
  initscore: 0, childaggr: 'weighted_sum',
});

const typeName = ref('');

/**项目内现有分组 key（短码生成用，R28）*/
const projectKeys = ref<string[]>([]);

/**新建：parent=所挂聚合组，type=1聚合/2环评/3引用/4共评（F7），groupKeys=项目内全部 GRPKEY*/
const openAdd = (parent: GroupNode, type: '1' | '2' | '3' | '4', groupKeys: string[]) => {
  mode.value = 'add';
  grouptype.value = type;
  typeName.value = GROUP_TYPE_NAME[type];
  parentName.value = parent.name;
  projectKeys.value = groupKeys;
  form.id = '';
  form.projectid = parent.projectid;
  form.parentid = parent.id;
  form.name = '';
  form.grpkey = nextShortCode(groupKeys, 'g');//自动建议 g###（可手改）
  form.weight = null;//每次新建重置，避免带上次弹窗的残留值
  isOpen.value = true;
  nextTick(() => nameInputRef.value?.focus());
};

/**重命名：key 锁定，仅名可改；面板当前值随提交携带*/
const openRename = (node: GroupNode) => {
  mode.value = 'rename';
  grouptype.value = node.grouptype;
  typeName.value = GROUP_TYPE_NAME[node.grouptype] || '分组';
  parentName.value = '';
  form.id = node.id;
  form.projectid = node.projectid;
  form.parentid = node.parentid;
  form.name = node.name;
  form.grpkey = node.grpkey;
  carry.weight = node.weight;
  carry.maxscore = node.maxscore;
  carry.capplus = node.capplus ?? null;
  carry.capminus = node.capminus ?? null;
  carry.initscore = node.initscore ?? 0;
  carry.childaggr = node.childaggr || 'weighted_sum';
  isOpen.value = true;
  nextTick(() => nameInputRef.value?.focus());
};

/**自动生成分组短码：g+3 位顺序号（R28）*/
const genKey = () => {
  form.grpkey = nextShortCode(projectKeys.value, 'g');
};

const saveSubmit = () => {
  const name = form.name.trim();
  if (!name) { notice.byError('分组名称不能为空'); return; }
  if (mode.value === 'add') {
    if (!/^[a-z][a-z0-9_]{1,15}$/.test(form.grpkey)) {
      notice.byError('分组标识须小写字母开头的小写字母/数字/下划线（2~16位）');
      return;
    }
    farm2Request.submit('api/perfgroup', RequestTypeEnum.post, savingFlag, {
      projectid: form.projectid, parentid: form.parentid,
      grpkey: form.grpkey, name, grouptype: grouptype.value,
      weight: form.weight,
    }).then(() => {
      notice.bySuccess('创建成功');
      isOpen.value = false;
      emit('saved');
    }).catch((msg: Error) => notice.byError(msg.message));
  } else {
    farm2Request.submit('api/perfgroup/' + form.id, RequestTypeEnum.put, savingFlag, {
      name, weight: carry.weight, maxscore: carry.maxscore,
      capplus: carry.capplus, capminus: carry.capminus,
      initscore: carry.initscore,
      childaggr: carry.childaggr,
    }).then(() => {
      notice.bySuccess('已重命名');
      isOpen.value = false;
      emit('saved');
    }).catch((msg: Error) => notice.byError(msg.message));
  }
};

defineExpose({ openAdd, openRename });
</script>
<style scoped>
.weight-input {
  width: 180px;
}
.weight-unit {
  margin-left: 8px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
/*el-form-item__content 为 flex 布局，width:100% 让提示语独占一行*/
.weight-hint {
  width: 100%;
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}
</style>
