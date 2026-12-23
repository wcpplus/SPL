<template>
  <el-dialog v-model="isOpenWin" :title="'员工档案 · ' + (username || userkey)" width="900px"
    append-to-body top="6vh" :close-on-click-modal="false" style="background-color:var(--el-skc-theme-body-back-c);">
    <!--联系方式置顶（独立子表，随档案同窗同事务保存；编辑器自带与明细分组同款卡片样式；无 query 权限不渲染）-->
    <Profile_contacts_editor v-if="loaded && contactsPerm" ref="contactsEditorRef"
      v-model="contactsDraft" :readonly="!contactsEditable" />
    <Profile_fields_render v-if="loaded" ref="renderRef" :groups="view.groups"
      :model-value="formModel" :file-metas="fileMetas" />
    <template #footer>
      <el-button @click="isOpenWin = false">取消</el-button>
      <el-button type="primary" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//员工档案录入窗口：按当前发布模板渲染，读取已有值/附件，保存整表
import { computed, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { ElMessageBox } from 'element-plus';
import { usePermission } from '@/hook/usePermission';
import type { DataResponse } from '@/types/commons/DataResponse';
import Profile_fields_render from './profile_fields_render.vue';
import Profile_contacts_editor from './profile_contacts_editor.vue';

interface ValueNode { seq: number; value: string; numval: number }
interface FileNode { id: string; title: string; filename: string }
/** 联系方式行（hempprofile 视图内嵌节点，小写 DTO 口径） */
interface ContactItem {
  id?: string; model: string; modelLabel?: string; contact: string; isprimary?: string; note?: string;
}
interface FieldView {
  fieldkey: string; fieldtype: string; isrequired: string; readonly?: string; span: number;
  sortcode: number; name: string; dicid?: string; validreg?: string; validlen?: number; content?: string;
  values: ValueNode[]; files: FileNode[];
}
interface GroupView {
  id: string; name: string;
  gtype?: string;      // 1普通、2明细分组（行数据在 detailJson，列定义在 fields）
  groupkey?: string;
  detailJson?: string | null;  // 明细分组行数据（JSON 数组文本）
  fields: FieldView[];
}
interface ProfileView { templateid: string; version: number; groups: GroupView[]; contacts?: ContactItem[] }

const isOpenWin = ref(false);
const loaded = ref(false);
const userkey = ref('');
const username = ref('');
const renderRef = ref<InstanceType<typeof Profile_fields_render>>();
const view = reactive<ProfileView>({} as ProfileView);
//必须用 ref 而非 reactive：子组件 v-model 回写会整体替换对象引用，ref.value 指向最新对象，
//reactive+闭包会永远攥着旧对象（保存提交空数据/下次打开回显上次数据的串号根源）
const formModel = ref<{ [key: string]: unknown }>({});
const fileMetas = reactive<{ [fieldkey: string]: FileNode[] }>({});
//联系方式内嵌区块（随档案同事务保存；草稿与档案字段同生共死，取消即丢弃）
const { hasPerm } = usePermission();
const contactsPerm = computed(() => hasPerm('localContacts.query'));
const contactsEditable = computed(() =>
  hasPerm('localContacts.add') || hasPerm('localContacts.edit') || hasPerm('localContacts.del'));
const contactsDraft = ref<ContactItem[]>([]);
const contactsEditorRef = ref<InstanceType<typeof Profile_contacts_editor>>();
let onSubmitted: (() => void) | undefined;

const openWin = async (payload: { userkey: string; username?: string; onSubmitted?: () => void }) => {
  userkey.value = payload.userkey;
  username.value = payload.username || '';
  onSubmitted = payload.onSubmitted;
  loaded.value = false;
  contactsDraft.value = [];
  isOpenWin.value = true;
  farm2Request.submit('api/hempprofile/' + payload.userkey, RequestTypeEnum.get, null)
    .then((response: DataResponse) => {
      const data = response.data as ProfileView;
      Object.assign(view, data);
      view.groups = data.groups || [];
      //拍平为 raw 模型（整体替换 formModel.value，避免残留旧字段）
      const next: { [key: string]: unknown } = {};
      for (const key of Object.keys(fileMetas)) delete fileMetas[key];
      for (const group of view.groups) {
        //明细分组：行数据 JSON 解析为数组模型（渲染组件按 groupkey 读写）
        if (group.gtype === '2' && group.groupkey) {
          try {
            const rows = group.detailJson ? JSON.parse(group.detailJson) : [];
            next[group.groupkey] = Array.isArray(rows) ? rows : [];
          } catch {
            next[group.groupkey] = [];
          }
          continue;
        }
        for (const field of group.fields) {
          //静态文本不进值模型
          if (field.fieldtype === '8') continue;
          if (field.fieldtype === '7') {
            next[field.fieldkey] = (field.files || []).map(f => f.id);
            fileMetas[field.fieldkey] = field.files || [];
          } else if (field.fieldtype === '6') {
            next[field.fieldkey] = (field.values || []).map(v => v.value);
          } else if (field.fieldtype === '3') {
            const value = field.values && field.values[0];
            next[field.fieldkey] = value ? Number(value.value) : undefined;
          } else {
            const value = field.values && field.values[0];
            next[field.fieldkey] = value ? value.value : '';
          }
        }
      }
      formModel.value = next;
      contactsDraft.value = (data.contacts || []).map(c => ({ ...c }));
      loaded.value = true;
    }).catch((msg: string) => notice.byError(msg));
}

const submit = async () => {
  const result = renderRef.value ? await renderRef.value.validate() : { valid: true, message: null };
  if (!result.valid) {
    //明细组错误挂在分组卡片头上（renderer 内），这里再 toast 保证一定有反馈并已滚动到出错分组
    notice.byError(result.message || '请完善必填项后再保存');
    return;
  }
  //联系方式：可编辑时随档案同事务全量对账（空数组=清空）；只读/无权限不传（null=后端不动）
  let contactsPayload: ContactItem[] | null = null;
  if (contactsPerm.value && contactsEditable.value && contactsEditorRef.value) {
    const validContacts = contactsEditorRef.value.validate() as ContactItem[] | null;
    if (validContacts === null) {
      notice.byError('联系方式存在未填完或格式不正确的行，请检查（空行请删除）');
      return;
    }
    contactsPayload = validContacts;
  }
  //校验全过后先确认，再真正提交
  ElMessageBox.confirm('确认保存当前档案？联系方式将与档案一起保存。', '保存确认',
    { type: 'warning', confirmButtonText: '保存', cancelButtonText: '取消' })
    .then(() => doSave(contactsPayload))
    .catch(() => { });
};

const doSave = (contactsPayload: ContactItem[] | null) => {
  farm2Request.submit('api/hempprofile', RequestTypeEnum.put, null,
    { userkey: userkey.value, values: { ...formModel.value }, contacts: contactsPayload })
    .then(() => {
      notice.bySuccess('档案已保存');
      isOpenWin.value = false;
      onSubmitted?.();
    }).catch((msg: unknown) => {
      //submit reject 的是 Error 对象：字段级错误（如身份证不合法）内联到控件下方，其余 toast
      const text = msg instanceof Error ? msg.message : String(msg ?? '');
      if (!text || !renderRef.value?.applyServerErrors(text)) notice.byError(text || (msg as string));
    });
};

defineExpose({ openWin });
</script>
