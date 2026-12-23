<template>
  <el-form class="skc_json_form" :model="formData" label-width="auto" ref="formRef" v-if="fields && fields.length > 0">
    <el-form-item v-for="field in fields" :key="field.key" :prop="field.key"
      :rules="getFieldRules(field)" v-show="isFieldVisible(field)">
      <!-- 字段说明收进 label 旁的问号图标（click 弹层，保留 {{{VAR}}} 点击复制）；不再占用字段下方空间 -->
      <template #label>
        <span class="skc-field-label-box">
          <span>{{ field.label }}:</span>
          <el-popover v-if="field.placeholder" placement="top-start" trigger="click" :width="380">
            <template #reference>
              <el-icon class="skc-field-help-icon"><QuestionFilled /></el-icon>
            </template>
            <div class="skc-field-help" :style="{ cursor: value.indexOf('\{\{\{') > 0 ? 'pointer' : '' }"
              @click="copyParaFlag(value)" v-for="value, index in field.placeholder?.split(' - ')" :key="index">
              {{ value }}
            </div>
          </el-popover>
        </span>
      </template>
      <!-- TEXT 类型 -->
      <el-input v-if="field.type === 'TEXT'" v-model="formData[field.key]" :placeholder="field.placeholder"
        :disabled="field.disabled" />

      <!-- AI客户端 类型 -->
      <el-select v-else-if="field.type === 'CHAT_MODEL_LLM'" v-model="formData[field.key]"
        :placeholder="field.placeholder || '请选择'" :disabled="field.disabled">
        <el-option label="~自动适配~" value="AUTO" />
        <el-option v-for="option in talkClients.filter(node => node.funckey == 'TALK')" :key="option.id"
          :label="option.title! + ':' + option.modelkey!" :value="option.id" />
      </el-select>
      <!-- 向量客户端 类型 -->
      <el-select v-else-if="field.type === 'EMBEDDING_MODEL_LLM'" v-model="formData[field.key]"
        :placeholder="field.placeholder || '请选择'" :disabled="field.disabled">
        <el-option label="~禁用向量~" value="NONE" />
        <el-option label="~自动适配~" value="AUTO" />
        <el-option v-for="option in talkClients.filter(node => node.funckey == 'EMB')" :key="option.id"
          :label="option.title! + ':' + option.modelkey!" :value="option.id" />
      </el-select>
      <!-- NUMBER 类型 -->
      <el-input-number v-else-if="field.type === 'NUMBER'" v-model="formData[field.key]"
        :placeholder="field.placeholder" :disabled="field.disabled" />

      <!-- SELECT 类型 -->
      <el-select v-else-if="field.type === 'SELECT'" v-model="formData[field.key]"
        :placeholder="field.placeholder || '请选择'" :disabled="field.disabled">
        <el-option v-for="option in getOptions(field.options)" :key="option.value" :label="option.label"
          :value="option.value" />
      </el-select>

      <!-- SWITCH 类型 -->
      <el-switch v-else-if="field.type === 'SWITCH'" v-model="formData[field.key]" :disabled="field.disabled" />

      <!-- TEXTAREA 类型（自增高上限 4 行≈100px，超出滚动，避免长提示词占满表单） -->
      <el-input v-else-if="field.type === 'TEXTAREA'" v-model="formData[field.key]" type="textarea"
        :autosize="{ minRows: 1, maxRows: 4 }" :placeholder="field.placeholder" :disabled="field.disabled" />

      <!-- RADIO 类型 -->
      <el-radio-group v-else-if="field.type === 'RADIO'" v-model="formData[field.key]" :disabled="field.disabled">
        <el-radio v-for="option in getOptions(field.options)" :key="option.value" :label="option.value">
          {{ option.label }}
        </el-radio>
      </el-radio-group>

      <!-- CHECKBOX 类型（纵向整行紧凑排列；label 含全角冒号时拆"名称+简短说明"同行展示——
           典型如 Agent 节点可用工具列表；选项带 note 时行尾 ⓘ 点击弹出完整说明；
           ⓘ 放在 el-checkbox 外，避免点图标误触勾选） -->
      <el-checkbox-group v-else-if="field.type === 'CHECKBOX'" v-model="formData[field.key]"
        :disabled="field.disabled" class="skc-checkbox-group">
        <div v-for="option in getOptions(field.options)" :key="String(option.value)" class="skc-checkbox-row">
          <el-checkbox :label="option.value" class="skc-checkbox-block">
            <span class="skc-checkbox-opt-name">{{ splitOptionLabel(String(option.label)).name }}</span>
            <span v-if="splitOptionLabel(String(option.label)).desc" class="skc-checkbox-opt-brief">{{
              splitOptionLabel(String(option.label)).desc }}</span>
          </el-checkbox>
          <el-popover v-if="option.note" placement="top-start" trigger="click" :width="380">
            <template #reference>
              <el-icon class="skc-field-help-icon skc-checkbox-note-icon"><QuestionFilled /></el-icon>
            </template>
            <div class="skc-checkbox-note">{{ option.note }}</div>
          </el-popover>
        </div>
      </el-checkbox-group>

      <!-- DATE 类型 -->
      <el-date-picker v-else-if="field.type === 'DATE'" v-model="formData[field.key]" type="date"
        :placeholder="field.placeholder || '选择日期'" :disabled="field.disabled" style="width: 100%" />

      <!-- TIME 类型 -->
      <el-time-picker v-else-if="field.type === 'TIME'" v-model="formData[field.key]"
        :placeholder="field.placeholder || '选择时间'" :disabled="field.disabled" style="width: 100%" />

      <!-- PASSWORD 类型 -->
      <el-input v-else-if="field.type === 'PASSWORD'" v-model="formData[field.key]" type="password" show-password
        :placeholder="field.placeholder" :disabled="field.disabled" />

      <!-- KNOW_TYPES 类型：知识分类多选（值为分类ID的JSON数组） -->
      <el-tree-select v-else-if="field.type === 'KNOW_TYPES'" v-model="formData[field.key]" multiple
        :placeholder="field.placeholder || '请选择知识分类'" :disabled="field.disabled" lazy
        :load="loadKnowTypeNode" :props="knowTypeTreeProps" :cache-data="knowTypeCache[field.key] || []"
        node-key="ID" :check-strictly="true" :render-after-expand="false" filterable
        style="width: 100%" />

      <!-- KNOW_TAGS 类型：知识标签多选（值为标签 tagkey 的JSON数组） -->
      <!-- 复用 tag_form 弹窗式标签选择，与知识/课程/题目的标签选择保持一致 -->
      <div v-else-if="field.type === 'KNOW_TAGS'" class="skc-know-tags-box">
        <div class="skc-know-tags-display">
          <span v-if="!(knowTagOptions[field.key] || []).filter(t => (formData[field.key] as string[] || []).includes(t.tagkey)).length"
            style="color: #aaaaaa;font-size: 14px;">请选择知识标签...</span>
          <el-tag v-for="tag in (knowTagOptions[field.key] || []).filter(t => (formData[field.key] as string[] || []).includes(t.tagkey))"
            :key="tag.tagkey" closable type="primary" effect="dark" round class="skc-know-tags-tag"
            @close="removeKnowTag(field.key, tag.tagkey)">
            {{ tag.name }}
          </el-tag>
        </div>
        <div class="skc-know-tags-buttons">
          <el-button type="primary" size="small" :disabled="field.disabled" plain icon="Plus"
            @click="openKnowTagChoose(field.key)">选择标签</el-button>
          <el-button v-if="(formData[field.key] as string[] || []).length > 0" type="danger" size="small"
            :disabled="field.disabled" plain icon="Delete" @click="clearKnowTags(field.key)">清空</el-button>
        </div>
      </div>

    </el-form-item>
  </el-form>
  <!-- 共享标签选择弹窗（KNOW_TAGS 字段使用，参考知识/课程/题目的标签选择） -->
  <Tag_form ref="knowTagFormRef" :know-tags="[]" :know-types="[]" :is-show-form="false"
    :open-win-choose-handle="onKnowTagWinChoose" />
</template>

<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import type { JsonParamFieldModel, JsonParamOption } from '../utils/JsonParamFieldType';
import type { FormItemRule } from 'element-plus';
import farmClientUtils from '@/hook/farmClientUtils';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResult } from '@/types/commons/DataResult';
import type { LlmClient } from '@/views/back_console/llm/llmclient/utils/llmclient';
import type { SkcTag } from '@/types/knows/SkcTag';
import type { SkcType } from '@/views/back_console/skc_know/skctype/utils/skctype';
import farmJsonUtils from '@/hook/farmJsonUtils';
import Tag_form from '@/views/web_page/know/components/tag_form.vue';
import useClipboard from 'vue-clipboard3';
import FarmNotice from '@/components/msg/FarmNotice';
const { toClipboard } = useClipboard()



// 表单引用
const formRef = ref();

// 字段配置数组
const fields = reactive<Array<JsonParamFieldModel>>([]);

// 表单数据对象
const formData = reactive<Record<string, unknown>>({});
//可用的AI客户端
const talkClients = reactive([]) as Array<LlmClient>;

// ==== KNOW_TYPES（知识分类）相关状态 ====
// el-tree-select 的字段映射（懒加载使用 isLeaf 标记）
const knowTypeTreeProps = {
  value: 'ID',
  label: 'NAME',
  children: 'children',
  isLeaf: 'isLeaf'
};
// 已选分类的预填数据：每个 KNOW_TYPES 字段一份缓存（{ID, NAME}），避免回显时只显示id
const knowTypeCache = reactive<Record<string, Array<{ ID: string; NAME: string }>>>({});

// ==== KNOW_TAGS（知识标签）相关状态 ====
// 每个 KNOW_TAGS 字段的可选项缓存（用于回显已选标签的中文名）
const knowTagOptions = reactive<Record<string, Array<{ tagkey: string; name: string }>>>({});

/**
 * el-tree-select 懒加载：加载知识分类子节点
 */
const loadKnowTypeNode = (
  node: { data?: { ID?: string }; level?: number },
  resolve: (data: unknown) => void
) => {
  const theRules = [];
  if (node.data && node.data.ID) {
    theRules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search('api/wtype/creattree', { rules: theRules })
    .then((remoteResult: DataResult) => {
      resolve(remoteResult.data || []);
    })
    .catch(() => {
      resolve([]);
    });
};

/**
 * 预加载已选分类的名称（用于回显）
 */
const preloadKnowTypeNames = (key: string, ids: string[]) => {
  if (!ids || ids.length <= 0) {
    knowTypeCache[key] = [];
    return;
  }
  farmClientUtils.postList('api/wtype/userTypes', { ids }, (list: []) => {
    knowTypeCache[key] = (list as Array<SkcType>).map(t => ({ ID: t.id!, NAME: t.name! }));
  });
};

/**
 * 预加载已选标签的名称（用于回显）
 */
const preloadKnowTagNames = (key: string, tagkeys: string[]) => {
  if (!tagkeys || tagkeys.length <= 0) {
    knowTagOptions[key] = [];
    return;
  }
  farmClientUtils.postList('api/wtag/tags', { ids: tagkeys }, (list: []) => {
    knowTagOptions[key] = (list as Array<SkcTag>).map(t => ({
      tagkey: t.tagkey!,
      name: t.name || t.tagkey!
    }));
  });
};

// ==== KNOW_TAGS 弹窗式标签选择 ====
const knowTagFormRef = ref();
// 当前正在使用 Tag_form 弹窗的字段 key
const activeKnowTagKey = ref<string>('');

/**
 * 打开标签选择弹窗
 */
const openKnowTagChoose = (key: string) => {
  if (!knowTagFormRef.value) return;
  activeKnowTagKey.value = key;
  knowTagFormRef.value.openWin(true);
  if (knowTagFormRef.value.loadSysTags) {
    knowTagFormRef.value.loadSysTags();
  }
};

/**
 * Tag_form 弹窗”确定”回调：把选中的标签写回到当前字段
 */
const onKnowTagWinChoose = (chosen: Array<SkcTag>) => {
  const key = activeKnowTagKey.value;
  if (!key) return;
  // 合并到 knowTagOptions（保持名称展示）
  const exist = knowTagOptions[key] || [];
  const seen = new Set<string>();
  const merged: Array<{ tagkey: string; name: string }> = [];
  [...exist, ...chosen.map(t => ({ tagkey: t.tagkey!, name: t.name || t.tagkey! }))].forEach(t => {
    if (t.tagkey && !seen.has(t.tagkey)) {
      seen.add(t.tagkey);
      merged.push(t);
    }
  });
  knowTagOptions[key] = merged;
  // 把弹窗中确定后的标签写回 formData（覆盖式：以弹窗结果为准）
  formData[key] = chosen.map(t => t.tagkey!).filter(Boolean);
};

/**
 * 删除单个已选标签
 */
const removeKnowTag = (key: string, tagkey?: string) => {
  if (!tagkey) return;
  const list = ((formData[key] as string[]) || []).filter(k => k !== tagkey);
  formData[key] = list;
};

/**
 * 清空当前字段已选标签
 */
const clearKnowTags = (key: string) => {
  formData[key] = [];
};

/**
 * 把可能为 JSON 字符串/逗号分隔串/数组的输入，统一转成字符串数组
 */
const toStringArray = (value: unknown): string[] => {
  if (value === null || value === undefined || value === '') return [];
  if (Array.isArray(value)) {
    return value.map(v => String(v)).filter(v => v.length > 0);
  }
  if (typeof value === 'string') {
    const trimmed = value.trim();
    if (!trimmed) return [];
    if (trimmed.startsWith('[')) {
      const arr = farmJsonUtils.jsonToArray(trimmed);
      if (arr.length > 0) return arr;
    }
    return trimmed.split(',').map(s => s.trim()).filter(s => s.length > 0);
  }
  return [];
};

/**
 * 将 options 转换为统一的 JsonParamOption 格式
 */
const getOptions = (options?: JsonParamOption[] | string[]): JsonParamOption[] => {
  if (!options) return [];
  // 如果是字符串数组，转换为 {label, value} 格式
  if (Array.isArray(options) && options.length > 0 && typeof options[0] === 'string') {
    return (options as string[]).map(opt => ({
      label: opt,
      value: opt
    }));
  }
  return options as JsonParamOption[];
};
/**
 * CHECKBOX 选项 label 拆分：按第一个全角冒号拆成"名称/描述"两段（Agent 可用工具等长描述选项），
 * 无全角冒号时整段作为名称、描述为空（兼容"知识:KNOW"这类半角冒号短选项）
 */
const splitOptionLabel = (label: string): { name: string; desc: string } => {
  const idx = label ? label.indexOf('：') : -1;
  if (idx < 0) return { name: label || '', desc: '' };
  return { name: label.substring(0, idx), desc: label.substring(idx + 1) };
};
/**
 * 拷贝参数
 */
const copyParaFlag = (text: string) => {
  const regex = /\{\{\{[^}]*?\}\}\}/g;
  const flag = [...text.matchAll(regex)].map(match => match[0]);
  if (flag && flag.length > 0) {
    toClipboard(flag[0]);
    FarmNotice.bySuccess('已复制:' + flag[0]);
  }
}
/**
 * 字段可见性联动：目前只服务于 Dify 节点（app_type 值联动隐藏 query / conversation_var_name / show_thinking / output_field_path）。
 * 后端 JsonParamFieldModel 没有 showIf 机制，故在渲染层按 key + 当前 formData.app_type 做特判；
 * 其他节点没有 app_type 字段，isFieldVisible 恒返回 true，不受影响。
 * 详见 docs/requirement/conception/aiflow-dify-node-design.md §5.2.1。
 */
const isFieldVisible = (field: JsonParamFieldModel): boolean => {
  const appType = formData['app_type'];
  if (!appType) return true; // 非 Dify 节点，或表单尚未初始化，全部字段可见
  if (appType === 'WORKFLOW') {
    // Workflow 不用 query、无会话、无 Agent 思考展示
    return !['query', 'conversation_var_name', 'show_thinking'].includes(field.key);
  }
  if (appType === 'COMPLETION') {
    // Completion 无会话概念、无 Agent 思考
    return !['conversation_var_name', 'show_thinking'].includes(field.key);
  }
  if (appType === 'CHATFLOW') {
    // Chatflow 有会话但没有 Agent 思考事件；WORKFLOW 专用的 output_field_path 也不显示
    return !['show_thinking', 'output_field_path'].includes(field.key);
  }
  if (appType === 'AGENT') {
    // Agent 全部字段可见（show_thinking 就是给它用的），仅隐藏 Workflow 的 output_field_path
    return field.key !== 'output_field_path';
  }
  return true;
};

/**
 * 切换 app_type 时清除被隐藏字段的残留校验错误。
 * <p>el-form 不会因 rules 变空而自动清除已展示的红字，需主动调用 clearValidate。
 * 该 watch 只在 Dify 节点场景（fields 里包含 app_type）真正生效；其他节点 formData.app_type 永远 undefined，
 * 触发一次初始 fire 后就不再动。
 */
watch(() => formData['app_type'], () => {
  if (!formRef.value) return;
  const hiddenKeys = fields.filter(f => !isFieldVisible(f)).map(f => f.key);
  if (hiddenKeys.length > 0) {
    formRef.value.clearValidate(hiddenKeys);
  }
});

/**
 * 获取字段验证规则
 */
const getFieldRules = (field: JsonParamFieldModel): FormItemRule[] => {
  const rules: FormItemRule[] = [];

  // 必填验证：仅当字段显式声明 required 时才校验
  // 用统一的自定义 validator 判空，避免 element-plus 内置规则对数字 0 / 数组等误判
  // 隐藏字段（isFieldVisible=false）不参与校验，避免联动隐藏后卡在必填错误
  if (field.required === true && isFieldVisible(field)) {
    const isArrayType = field.type === 'CHECKBOX'
      || field.type === 'KNOW_TYPES'
      || field.type === 'KNOW_TAGS';

    rules.push({
      required: true,
      // 双触发：el-input-number / el-date-picker / el-switch 等只触发 change，
      // 普通输入框走 blur；同时挂上避免任一类型遗漏
      trigger: ['change', 'blur'],
      validator: (_rule, value, callback) => {
        const empty =
          value === undefined ||
          value === null ||
          (typeof value === 'string' && value.trim() === '') ||
          (isArrayType && Array.isArray(value) && value.length === 0);
        if (empty) {
          callback(new Error(`${field.label}不能为空`));
        } else {
          callback();
        }
      }
    });
  }

  return rules;
};

/**
 * 初始化表单字段
 * @param params 参数字段配置数组
 */
const initFields = (params?: Array<JsonParamFieldModel>) => {
  if ((params?.filter(node => node.type === 'CHAT_MODEL_LLM') && params.filter(node => node.type === 'CHAT_MODEL_LLM' || node.type === 'EMBEDDING_MODEL_LLM') || []).length > 0) {
    farmClientUtils.postList('api/llmclient/ableClients', { key: 'FUNCKEY', value: 'TALK' }, (list: []) => {
      talkClients.length = 0;
      Object.assign(talkClients, list);
    })
  }

  if (!params) {
    fields.length = 0;
    Object.keys(formData).forEach(key => delete formData[key]);
    return;
  }

  // 清空现有字段
  fields.length = 0;
  Object.keys(formData).forEach(key => delete formData[key]);

  // 按 order 排序（如果有）
  const sortedParams = [...params].sort((a, b) => {
    const orderA = a.order ?? Number.MAX_SAFE_INTEGER;
    const orderB = b.order ?? Number.MAX_SAFE_INTEGER;
    return orderA - orderB;
  });

  // 填充字段配置和默认值
  sortedParams.forEach(field => {
    fields.push(field);

    // 设置默认值
    if (field.defaultValue !== undefined && field.defaultValue !== null) {
      if (field.type === 'CHECKBOX') {
        let values: string[] = [];
        if (typeof field.defaultValue === 'string') {
          values = field.defaultValue.split(',').map(s => s.trim()).filter(s => s.length > 0);
        } else if (Array.isArray(field.defaultValue)) {
          values = field.defaultValue.map(v => String(v)).filter(v => v.length > 0);
        }
        // "空值=全量"双向映射之加载向（仅 emptyMeansAll 声明字段，如 enabled_tools）：
        // 存储为空（含 [""] 历史形态）时界面全部打勾表示"全量"；与 getFields 的"全选存空"互为镜像。
        // 未声明字段（如 quote_fields"空=默认字段集"）不得映射——空值就是空值（审查 F1）
        formData[field.key] = field.emptyMeansAll === true && values.length === 0
          ? getOptions(field.options).map(o => o.value)
          : values;
      } else if (field.type === 'KNOW_TYPES') {
        // 默认值可能是 JSON 字符串 / 逗号分隔串 / 数组
        const ids = toStringArray(field.defaultValue);
        formData[field.key] = ids;
        preloadKnowTypeNames(field.key, ids);
      } else if (field.type === 'KNOW_TAGS') {
        const tagkeys = toStringArray(field.defaultValue);
        formData[field.key] = tagkeys;
        preloadKnowTagNames(field.key, tagkeys);
      } else {
        formData[field.key] = field.defaultValue;
      }
    } else {
      // 根据类型设置默认初始值
      if (field.type === 'CHECKBOX') {
        // 无默认值：仅 emptyMeansAll 声明字段按"空=全量"全部打勾，其余空值
        formData[field.key] = field.emptyMeansAll === true
          ? getOptions(field.options).map(o => o.value)
          : [];
      } else if (field.type === 'KNOW_TYPES' || field.type === 'KNOW_TAGS') {
        formData[field.key] = [];
        if (field.type === 'KNOW_TYPES') {
          knowTypeCache[field.key] = [];
        } else {
          knowTagOptions[field.key] = [];
        }
      } else if (field.type === 'SWITCH') {
        formData[field.key] = false;
      } else if (field.type === 'NUMBER') {
        formData[field.key] = undefined;
      } else {
        formData[field.key] = '';
      }
    }
  });
};

/**
 * 获取当前表单数据
 * @returns 表单数据的 JSON 对象
 */
const getFields = (): Record<string, unknown> => {
  const result: Record<string, unknown> = {};

  fields.forEach(field => {
    // 只保留已定义的字段
    if (formData.hasOwnProperty(field.key)) {
      if (field.type === 'CHECKBOX' && field.emptyMeansAll === true) {
        // "空值=全量"双向映射之保存向（仅声明字段）：全部勾选按空数组落库
        //（"全量"对新注册工具/新增选项自动可用；显式子集则固化当前勾选，新选项默认不可用）
        const values = (formData[field.key] as unknown[]) || [];
        const allValues = getOptions(field.options).map(o => o.value);
        const allChecked = allValues.length > 0 && allValues.every(v => values.includes(v));
        result[field.key] = allChecked ? [] : values;
      } else {
        result[field.key] = formData[field.key];
      }
    }
  });

  return result;
};
const isValided = async (): Promise<boolean> => {
  // 1. 检查 formRef 是否存在
  if (!formRef.value) {
    console.warn('Form ref is not available');
    return false;
  }

  try {
    // 2. 执行验证
    // validate() 成功时 resolve，失败时 reject (抛出错误)
    await formRef.value.validate();

    // 3. 如果没有抛出错误，说明验证通过
    return true;
  } catch (error) {
    console.warn(error)
    // 4. 捕获验证失败的错误
    // Element Plus 验证失败时会抛出包含错误信息的对象
    // 此时表单上会自动显示错误提示，无需额外处理
    return false;
  }
};

// 暴露方法给父组件
defineExpose({
  initFields,//initFields = (params?: Array<JsonParamFieldModel>)
  getFields,
  /**
   * 用传入对象的值按 key 覆盖当前 formData 中已定义的字段
   * 不存在的 key 自动忽略（不破坏当前 fields 定义），用于"从同类型组件复用配置"场景
   * @param values 源组件参数对象（paras JSON 反序列化结果）
   */
  setFields: (values: Record<string, unknown>) => {
    if (!values) return;
    Object.keys(values).forEach((key) => {
      if (formData.hasOwnProperty(key)) {
        const field = fields.find(f => f.key === key);
        if (field?.type === 'CHECKBOX' && field.emptyMeansAll === true) {
          // 与 initFields 同一"空=全量"映射（仅声明字段）：复用进来的空数组也要全部打勾
          const arr = toStringArray(values[key]);
          formData[key] = arr.length === 0 ? getOptions(field.options).map(o => o.value) : arr;
        } else {
          formData[key] = values[key];
        }
      }
    });
  },
  /**使用异步验证
   * const isValid = await paramFieldsFormRef.value.isValided();
    // 3. 如果验证不通过 (isValid 为 false)，则提示错误并返回
    if (!isValid) {
      notice.byError("请检查必填项！");
      return;
    }
   */
  isValided,
});
</script>

<style scoped>
/* 样式可以根据需要添加 */
.skc_json_form {
  padding: 10px;
  border-radius: 20px;
  margin: 4px;
  margin-bottom: 20px;
}

.skc-field-help {
  line-height: 1.2em;
  font-size: 12px;
  color: chocolate;
  margin-top: 4px;
  padding: 2px 4px;
}

.skc-field-help:hover {
  opacity: 0.8;
}

.skc-field-label-box {
  display: inline-flex;
  align-items: center;
}

.skc-field-help-icon {
  margin-left: 4px;
  font-size: 14px;
  color: chocolate;
  cursor: pointer;
}

/* CHECKBOX 纵向整行紧凑布局 + 名称/短名同行 + ⓘ 完整说明弹层 */
.skc-checkbox-group {
  display: flex;
  flex-direction: column;
  width: 100%;
}

.skc-checkbox-row {
  display: flex;
  align-items: center;
}

:deep(.skc-checkbox-block.el-checkbox) {
  height: auto;
  margin-right: 0;
  padding: 2px 4px;
}

/* 长文本允许换行，不被对话框宽度裁切 */
:deep(.skc-checkbox-block .el-checkbox__label) {
  white-space: normal;
  word-break: break-word;
  line-height: 1.5;
}

.skc-checkbox-opt-name {
  color: #2563eb;
  font-weight: 600;
}

.skc-checkbox-opt-brief {
  color: #606266;
  margin-left: 6px;
}

.skc-checkbox-note-icon {
  flex-shrink: 0;
}

.skc-checkbox-note {
  line-height: 1.6;
  font-size: 13px;
  color: #606266;
  white-space: pre-wrap;
  word-break: break-word;
}

/* KNOW_TAGS 标签选择 */
.skc-know-tags-box {
  width: 100%;
}

.skc-know-tags-display {
  border: 1.5px solid #dddddd;
  border-radius: 4px;
  padding: 10px 12px;
  background-color: #ffffff;
  min-height: 36px;
  margin-bottom: 8px;
}

.skc-know-tags-tag {
  margin-right: 8px;
  margin-bottom: 4px;
}

.skc-know-tags-buttons {
  display: flex;
  gap: 8px;
}
</style>
