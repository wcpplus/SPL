<template>
  <div v-if="loaded">
    <template v-if="hasData">
      <div v-for="(group, gidx) in view.groups" :key="group.id" class="pv-group">
        <div class="pv-group-title">
          <el-icon><FolderOpened /></el-icon>{{ group.name }}
          <el-tag v-if="isDetail(group)" size="small" type="warning" effect="plain">明细</el-tag>
          <!--首个分组标题行右侧操作位（如用户详情窗的"编辑档案"）；无人塞插槽时不占位-->
          <div v-if="gidx === 0" class="pv-title-action"><slot name="title-action" /></div>
        </div>
        <!--明细分组：只读表格（行数据 JSON 存于 detailJson/model[groupkey]）；无行时压成一行淡字，不渲染空表头-->
        <el-table v-if="isDetail(group) && detailRows(group).length > 0" :data="detailRows(group)" size="small" border
          class="pv-detail-table">
          <el-table-column v-for="field in sortedFields(group)" :key="field.fieldkey"
            :label="field.name" min-width="110">
            <template #default="{ row }">
              <span v-if="cellText(field, row)">{{ cellText(field, row) }}</span>
              <span v-else class="pv-empty">—</span>
            </template>
          </el-table-column>
        </el-table>
        <div v-else-if="isDetail(group)" class="pv-empty-line">暂无{{ group.name }}记录</div>
        <el-descriptions v-else :column="descColumn" border size="small">
          <el-descriptions-item v-for="field in sortedFields(group)" :key="field.fieldkey"
            :label="field.name" :span="field.span === 2 ? 2 : 1">
            <!--静态文本：纯展示（占位符按上下文插值）-->
            <template v-if="field.fieldtype === '8'">
              <span class="pv-static-text">{{ resolveStatic(field.content || '') }}</span>
            </template>
            <!--附件：卡片网格（图标+名称+预览+下载）-->
            <template v-else-if="field.fieldtype === '7'">
              <div v-if="(fileMetas[field.fieldkey] || []).length > 0" class="pv-files">
                <div v-for="file in fileMetas[field.fieldkey] || []" :key="file.id"
                  class="pv-file-card">
                  <img v-if="isImage(file)" :src="downloadUrl(file.id)" class="pv-file-thumb"
                    :alt="file.title || file.filename" />
                  <el-icon v-else class="pv-file-icon"><Document /></el-icon>
                  <span class="pv-file-name" :title="file.title || file.filename">
                    {{ file.title || file.filename }}
                  </span>
                  <el-button link type="primary" icon="View" title="预览"
                    @click="preview(file.id)" />
                  <el-button link type="primary" icon="Download" title="下载"
                    @click="download(file.id)" />
                </div>
              </div>
              <span v-else class="pv-empty">—</span>
            </template>
            <!--常规字段：可读文本，空值淡化-->
            <template v-else>
              <span v-if="readText(field)">{{ readText(field) }}</span>
              <span v-else class="pv-empty">—</span>
            </template>
          </el-descriptions-item>
        </el-descriptions>
      </div>
    </template>
    <!--未建档：提示语同一行追加行内操作插槽（如"，立即编辑档案"链接）；无人塞插槽时与原空态完全一致-->
    <div v-else class="empty-tip">
      未建立档案<slot name="empty-action" />
    </div>
    <!--附件预览抽屉（复用知识模块文件预览组件；knowId 传空即通用模式，含预览+下载）-->
    <File_view_win ref="fileViewRef" />
  </div>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//用户详情中的只读员工档案面板：与「基础信息/当前任职」一致的 descriptions 展示风格
import { computed, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { useDeviceStore } from '@/store/useDeviceStore';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import File_view_win from '@/views/web_page/know/components/file_view_win.vue';
import { builtinOptionsOf, isBuiltinOptionType } from './builtinField';

interface ValueNode { value: string }
interface FileNode { id: string; title: string; filename: string; exname?: string }
interface FieldView {
  fieldkey: string; fieldtype: string; isrequired: string; readonly?: string; span: number; sortcode: number;
  name: string; dicid?: string; validreg?: string; validlen?: number; content?: string;
  /**内置选项清单 JSON [{label,value}]（fieldtype=11/12） */
  options?: string;
  values: ValueNode[]; files: FileNode[];
}
interface GroupView {
  id: string; name: string;
  gtype?: string;      // 1普通、2明细分组（行数据在 detailJson）
  groupkey?: string;
  detailJson?: string | null;
  fields: FieldView[];
}
interface ProfileView { groups: GroupView[] }

const loaded = ref(false);
const hasData = ref(false);
/** 窄屏 descriptions 单列（移动专项：与 user_detail_win 概览页同一治法，DOM 级切换） */
const deviceStore = useDeviceStore();
const descColumn = computed(() => (deviceStore.isMobile ? 1 : 2));
const view = reactive<ProfileView>({ groups: [] });
const model = reactive<{ [key: string]: unknown }>({});
const fileMetas = reactive<{ [fieldkey: string]: FileNode[] }>({});
//字典项缓存（dicid 即字典实体 KEYID）
const dicItems = reactive<{ [dicid: string]: { keyid: string; name: string }[] }>({});

const loadDicItems = (dicid: string) => {
  if (!dicid || dicItems[dicid]) return;
  farm2Request.submit('api/dictype/dicTypes', RequestTypeEnum.post, null, { id: dicid })
    .then((response: DataResponse) => {
      dicItems[dicid] = (response.data || []) as { keyid: string; name: string }[];
    }).catch(() => { });
};

//机构 ID→名称（v0.13.0）
const orgNameMap = reactive<{ [id: string]: string }>({});

/**机构名批量解析（refnames 免管理权限） */
const resolveOrgNames = (ids: string[]) => {
  const distinct = [...new Set(ids.map(s => String(s).trim()).filter(s => s && !(s in orgNameMap)))];
  if (!distinct.length) return;
  farm2Request.submit('api/flowinstance/refnames', RequestTypeEnum.post, null,
    { orgids: distinct })
    .then((response: DataResponse) => {
      const map = ((response.data as { orgs?: Record<string, string> }) || {}).orgs;
      if (map) Object.assign(orgNameMap, map);
    }).catch(() => { });
};

const load = (userkey: string) => {
  loaded.value = false;
  farm2Request.submit('api/hempprofile/' + userkey, RequestTypeEnum.get, null)
    .then((response: DataResponse) => {
      applyData(response.data as ProfileView);
    }).catch(() => { loaded.value = true; });
};

/**
 * 直接渲染外部传入的档案数据（免再次请求；供"用户详情"聚合弹窗复用，
 * 其档案数据随聚合接口一次返回）。
 */
const renderData = (data: unknown) => {
  applyData((data || { groups: [] }) as ProfileView);
};

/**把档案视图数据装配为只读模型（普通字段值/明细行/附件/字典） */
const applyData = (data: ProfileView) => {
      view.groups = data.groups || [];
      for (const key of Object.keys(model)) delete model[key];
      for (const key of Object.keys(fileMetas)) delete fileMetas[key];
      let filled = false;
      for (const group of view.groups) {
        //明细分组：行数据 JSON 解析为数组（只读表格数据源）
        if (isDetail(group)) {
          let rows: unknown[] = [];
          try {
            const parsed = group.detailJson ? JSON.parse(group.detailJson) : [];
            rows = Array.isArray(parsed) ? parsed : [];
          } catch { rows = []; }
          model[group.groupkey as string] = rows;
          if (rows.length > 0) filled = true;
          for (const field of group.fields) {
            if (field.fieldtype === '5' || field.fieldtype === '6') loadDicItems(field.dicid || '');
          }
          continue;
        }
        for (const field of group.fields) {
          if (field.fieldtype === '5' || field.fieldtype === '6') loadDicItems(field.dicid || '');
          if (field.fieldtype === '7') {
            const files = field.files || [];
            model[field.fieldkey] = files.map(f => f.id);
            fileMetas[field.fieldkey] = files;
            if (files.length > 0) filled = true;
          } else {
            const values = field.values || [];
            model[field.fieldkey] = values.length === 1 ? values[0].value : values.map(v => v.value);
            if (values.some(v => v.value)) filled = true;
          }
        }
      }
      //收集机构字段 ID 批量解析名称（普通字段）
      const orgIds: string[] = [];
      for (const group of view.groups) {
        if (isDetail(group)) continue;
        for (const field of group.fields) {
          if (field.fieldtype === '15' && model[field.fieldkey]) {
            orgIds.push(String(model[field.fieldkey]));
          }
        }
      }
      resolveOrgNames(orgIds);
      hasData.value = filled;
      loaded.value = true;
};

/**组内字段按 SORTCODE */
const sortedFields = (group: GroupView): FieldView[] =>
  [...(group.fields || [])].sort((a, b) => (a.sortcode || 0) - (b.sortcode || 0));

//---------------- 明细分组（GTYPE=2）：只读表格 ----------------
const isDetail = (group: GroupView) => group.gtype === '2' && !!group.groupkey;
const detailRows = (group: GroupView): { [fieldkey: string]: unknown }[] =>
  (model[group.groupkey as string] as { [fieldkey: string]: unknown }[]) || [];

/**明细单元格只读文本（行级版 readText） */
/**选项清单：11/12 解析字段 OPTIONS；18/19 取类型内禀固定选项（异常容错为空） */
const fieldOptions = (field: FieldView): { label: string; value: string }[] => {
  if (isBuiltinOptionType(field.fieldtype)) return builtinOptionsOf(field.fieldtype);
  try {
    return JSON.parse(field.options || '[]') as { label: string; value: string }[];
  } catch {
    return [];
  }
};

const cellText = (field: FieldView, row: { [fieldkey: string]: unknown }): string => {
  const raw = row[field.fieldkey];
  if (raw === undefined || raw === null || raw === '') return '';
  if (field.fieldtype === '4' || field.fieldtype === '20') {
    const s = String(raw);
    return s.length === 8 ? s.substring(0, 4) + '-' + s.substring(4, 6) + '-' + s.substring(6, 8) : s;
  }
  if (field.fieldtype === '14') {
    const s = String(raw);
    return s.length === 6
      ? s.substring(0, 2) + ':' + s.substring(2, 4) + ':' + s.substring(4, 6) : s;
  }
  if (field.fieldtype === '5' || field.fieldtype === '6') {
    const items = dicItems[field.dicid || ''] || [];
    const keys = Array.isArray(raw) ? raw : [raw];
    return keys.map(k => items.find(i => i.keyid === k)?.name ?? String(k)).join('、');
  }
  if (field.fieldtype === '11' || field.fieldtype === '12' || isBuiltinOptionType(field.fieldtype)) {
    const items = fieldOptions(field);
    const keys = Array.isArray(raw) ? raw : [raw];
    return keys.map(k => items.find(i => i.value === k)?.label ?? String(k)).join('、');
  }
  return Array.isArray(raw) ? raw.join('、') : String(raw);
};

/**静态文本占位符插值：{key}→上下文值（未找到留空） */
const resolveStatic = (text: string): string =>
  text.replace(/\{([^{}]+)\}/g, (_m, key: string) => {
    const v = model[key.trim()];
    return v === undefined || v === null ? '' : String(v);
  });

/**只读文本：日期/字典值解析为可读文本（多值顿号连接） */
const readText = (field: FieldView): string => {
  const raw = model[field.fieldkey];
  if (raw === undefined || raw === null || raw === '') return '';
  if (field.fieldtype === '4' || field.fieldtype === '20') {
    const s = String(raw);
    return s.length === 8 ? s.substring(0, 4) + '-' + s.substring(4, 6) + '-' + s.substring(6, 8) : s;
  }
  if (field.fieldtype === '14') {
    const s = String(raw);
    return s.length === 6
      ? s.substring(0, 2) + ':' + s.substring(2, 4) + ':' + s.substring(4, 6) : s;
  }
  if (field.fieldtype === '5' || field.fieldtype === '6') {
    const items = dicItems[field.dicid || ''] || [];
    const keys = Array.isArray(raw) ? raw : [raw];
    return keys.map(k => {
      const item = items.find(i => i.keyid === k);
      return item ? item.name : String(k);
    }).join('、');
  }
  if (field.fieldtype === '11' || field.fieldtype === '12' || isBuiltinOptionType(field.fieldtype)) {
    const items = fieldOptions(field);
    const keys = Array.isArray(raw) ? raw : [raw];
    return keys.map(k => {
      const item = items.find(i => i.value === k);
      return item ? item.label : String(k);
    }).join('、');
  }
  if (field.fieldtype === '15') {
    const name = orgNameMap[String(raw)];
    return name || String(raw);
  }
  return Array.isArray(raw) ? raw.join('、') : String(raw);
};

const downloadUrl = (id: string) => farm2Request.getFullPath('api/files/download/' + id);
const download = (id: string) => window.open(downloadUrl(id), '_blank');
/**图片附件：左侧显示缩略图（直接用下载地址，img 限高缩放） */
const IMAGE_EXTS = ['jpg', 'jpeg', 'png', 'gif', 'bmp', 'webp', 'svg'];
const isImage = (file: FileNode) => !!file.exname && IMAGE_EXTS.includes(file.exname.toLowerCase());
/**附件预览：复用 file_view_win 通用模式（knowId 传空，预览+下载均放通） */
const fileViewRef = ref<InstanceType<typeof File_view_win>>();
const preview = (id: string) => fileViewRef.value?.openWin(id, '', true);

defineExpose({ load, renderData });
</script>
<style scoped>
/*统一 descriptions 列宽：与详情页其他面板一致（label 定宽 + 内容列均分）*/
:deep(.el-descriptions__table) {
  table-layout: fixed;
}
:deep(.el-descriptions__label) {
  width: 120px;
}
/*窄屏适配（移动专项）：label 收宽，内容列让出空间*/
@media (max-width: 640px) {
  :deep(.el-descriptions__label) {
    width: 96px;
  }
}

/*分组标题：与详情页 .panel-title（基础信息/当前任职）同款——左侧灰色小图标*/
.pv-group {
  margin-bottom: 14px;
}
.pv-group:last-child {
  margin-bottom: 0;
}
.pv-group-title {
  font-size: 14px;
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
}
.pv-group-title .el-icon {
  color: var(--el-text-color-secondary);
}
/*首组标题行右侧操作位：margin-left:auto 顶到行尾（无插槽内容时空元素不占位）*/
.pv-title-action {
  margin-left: auto;
}
/*未建档空态：行内链接字号与提示语对齐（el-link 默认 14px，提示语 13px）*/
.empty-tip .el-link {
  font-size: inherit;
}
/*明细分组无行：一行淡底淡字占位（不渲染空表头表格，显著降低纵向空白）*/
.pv-empty-line {
  padding: 10px 12px;
  font-size: 13px;
  color: var(--el-text-color-placeholder);
  background: var(--el-fill-color-lighter);
  border-radius: 6px;
}
/*附件卡片：自适应网格（descriptions 单元格内），图标+名称+预览/下载按钮*/
.pv-files {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 6px;
}
.pv-file-card {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  min-width: 0;
  min-height: 54px;
  box-sizing: border-box;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
}
.pv-file-card:hover {
  background: var(--el-fill-color-light);
  border-color: var(--el-border-color-light);
}
/*图片附件缩略图*/
.pv-file-thumb {
  width: 40px;
  height: 40px;
  object-fit: cover;
  border-radius: 4px;
  flex-shrink: 0;
}
.pv-file-icon {
  color: var(--el-color-primary);
  font-size: 24px;
  flex-shrink: 0;
}
.pv-file-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/*明细表格表头：浅灰底+半粗体，对齐 descriptions label 单元格视觉语言*/
.pv-detail-table :deep(.el-table__header th.el-table__cell) {
  background: var(--el-fill-color-light);
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-regular);/*表头文字深色（主题默认主色蓝不采用）*/
}
/*静态文本：无背景块，灰字说明（同渲染组件口径）*/
.pv-static-text {
  display: block;
  font-size: 13px;
  line-height: 22px;
  color: var(--el-text-color-secondary);
}
.pv-empty {
  color: var(--el-text-color-placeholder);
}
.empty-tip {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  text-align: center;
  padding: 12px 0;
}
</style>
