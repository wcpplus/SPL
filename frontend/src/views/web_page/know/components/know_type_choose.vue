<template>
  <div v-show="props.hasDelPop && (!knowId) && props.showPop"
    style="display: flex;  align-items: center;margin-top: 2px;margin-bottom: 20px;">
    <span class="skc_form_title">访问权限：</span>
    <el-switch v-model="formState.needType" active-text="私有知识" inactive-text="共享知识" :active-value="false"
      :inactive-value="true" style="--el-switch-on-color: #4fbe87; --el-switch-off-color: #2d499d" />
    <el-tooltip placement="top" effect="skc">
      <template #content><b>访问权限</b><br />私有知识：仅自己可以看到的知识<br />共享知识：有分类访问权限的用户均可见</template>
      <el-icon class="skc-note-tip">
        <InfoFilled />
      </el-icon>
    </el-tooltip>
  </div>
  <div v-show="props.hasDelPop" v-if="formState.needType && props.showPop"
    style="display: flex;  align-items: center;margin-bottom: 20px;">
    <span class="skc_form_title">编辑权限：</span> <el-switch v-if="formState.needType" v-model="formState.editPop"
      :active-value="'0'" :inactive-value="'1'" inactive-text="继承分类" active-text="编辑私有"
      style="--el-switch-on-color: #4fbe87; --el-switch-off-color:#2d499d" />
    <el-tooltip v-if="formState.needType" placement="top" effect="skc">
      <template #content><b>编辑权限：</b><br />编辑私有：仅允许我自己编辑<br />继承分类：有分类发布权限的用户均可编辑</template>
      <el-icon class="skc-note-tip">
        <InfoFilled />
      </el-icon>
    </el-tooltip>
  </div>
  <div v-show="props.hasDelPop" class="skc_know_type_box" v-if="formState.needType">
    <div class="type-content">
      <div class="valideBox"
        :style="formErrorIsRef ? 'border:1px solid var(--el-color-danger);' : 'border:1px solid #e4e7ed;'">
        <div v-if="typeInput.length <= 0">
          <span>请选择知识分类...</span>
          <el-tooltip placement="top" effect="skc">
            <template #content>最多可选 {{ configs.maxTypeNum }} 条分类</template>
            <el-icon class="skc-note-tip" style="top: 2px;">
              <InfoFilled />
            </el-icon>
          </el-tooltip>
        </div>
        <el-tag class="tag" :title="tag.pathTitle || tag.name" style="margin-right: 8px;cursor: pointer;" type="success"
          @click="delTagToChoose(tag)" v-for="tag in typeInput" :key="tag.id" effect="dark" round>
          <span class="tag-text">{{ tag.pathTitle || tag.name }}</span>
        </el-tag>
        <div style="margin-top: 20px;">
          <el-button style="width: 100%;" type="primary" @click="dialogChooseTreeVisible = true;" plain>选择分类</el-button>
        </div>
      </div>
    </div>
    <div style="width: 30px;" v-if="props.showAi">
      <ai_form_complete app-key="APP_FORM_KNOWTYPE" tip="为知识内容匹配合适的分类"
        :get-quote-html-handle="() => { return props.content }" :set-form-value-handle="chooseTypeByAi">
      </ai_form_complete>
      <el-button type="danger" @click="clearChooseTag()" style="margin-left: 8px;margin-top: 4px;" size="small"
        icon="Delete" circle />
    </div>
  </div>
  <!--分类树-->
  <el-dialog v-model="dialogChooseTreeVisible" :show-close="false" width="400">
    <template #header="{ close, titleId, titleClass }">
      <div style="display: flex;">
        <h4 :id="titleId" :class="titleClass">请选择知识分类</h4>
        <div style="margin-left: auto;margin-top: -2px;">
          <Skctype_short_menu></Skctype_short_menu>
          <el-button link @click="() => {
            myMap.clear();
            componentKey += 1;
          }" icon="Refresh">
          </el-button>
          <el-button link @click="close" icon="Close">
          </el-button>
        </div>
      </div>
    </template>
    <div class="farm2-tree" v-loading="loadingFlag" :key="componentKey" style="padding: 0px;padding-bottom: 20px;">
      <el-tree :default-expanded-keys="defaultExpandedKeys" node-key="ID" draggable :expand-on-click-node="true"
        :load="loadNode" lazy :props="defaultProps" @node-click="handleNodeClick">
        <template v-slot="{ node, data }">
          <span :class="{ 'is-current-type': typeInput.some(t => t.id === data.ID) }">
            <!--此处可自定义图标-->
            <el-icon v-if="data.icon" :size="16">
              <span v-html="farmHtmlUtils.sanitizeHtml(data.icon)"></span>
            </el-icon>&nbsp;
            {{ node.label }}<span style="margin-left: 8px;color:chocolate;" v-if="data.NUM > 0" class="num">{{ data.NUM
            }}</span>
            <span v-if="(data.ALLNUM > 0) && (data.ALLNUM != data.NUM)"
              style="margin-left: 8px; color:chocolate; font-size:10px">more</span>
          </span>
        </template>
      </el-tree>
    </div>
  </el-dialog>
</template>
<script setup lang="ts">
import ai_form_complete from '../../ai/ai_form_complete.vue';
import { nextTick, onMounted, reactive, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResult } from '@/types/commons/DataResult';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
import type { SkcType } from '@/views/back_console/skc_know/skctype/utils/skctype';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import farmClientUtils from '@/hook/farmClientUtils';
import farmJsonUtils from '@/hook/farmJsonUtils';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
const sysConfig = useSystemConfigStore();
const formState = reactive({
  needType: true,//是否需要选择分类
  editPop: '1',
});
const dialogChooseTreeVisible = ref(false)//移动树窗口
const componentKey = ref(0);//组件KEY，用来刷新树
const defaultExpandedKeys = ref<string[]>([]);
const myMap = new Map();
const formErrorIsRef = ref(false);
const typeInput = ref<Array<{ id?: string, name?: string, pathTitle?: string }>>([]);
const loadingFlag = ref(false);//加载中遮罩
const defaultProps = {
  children: 'children',
  label: 'NAME',
  isLeaf: 'isLeaf'
};
const configs = reactive({
  maxTypeNum: 1
});
const props = defineProps({
  showAi: {
    type: Boolean, // 是否展示AI
    required: false,
    default: true,
  },
  showPop: {
    type: Boolean, // 是否展示权限表单
    required: false,
    default: true,
  },
  knowTypes: {
    type: Array as () => SkcType[], // 指定类型为 SkcTag 数组
    required: true,                // 必填
    default: () => []              // 默认值为空数组
  },
  hasDelPop: {
    type: Boolean,
    required: true,
  },
  editPop: {
    type: String,
    required: true,
  },
  content: {
    type: String,
    required: false,
    default: ''
  },
  chooseHandle: {//选定分类时调用（分类选定的回调方法）
    type: Function,
    required: false,
  },
  knowId: {//当前知识ID
    type: String,
    required: false
  },
  maxTypeNum: {//最大知识数量
    type: Number,
    required: false
  },
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 加载分类全路径
 */
const loadTypePath = () => {
  typeInput.value.forEach(item => {
    farmClientUtils.postObject('api/wtype/pathTitle', { id: item.id }, (obj: object) => {
      nextTick(() => {
        const pathT = obj as unknown as string;
        item.pathTitle = pathT + (pathT ? "/" : "") + item.name;
      });
    })
  });
};


/**
 * 加载远程数据
 * @param node
 * @param resolve
 */
const loadNode = (node: { data: { ID: string } }, resolve: (data: unknown) => void) => {
  myMap.set(node.data.ID, { id: node.data.ID, node: node, resolve: resolve });
  const theRules = [];
  if (node.data.ID) {
    theRules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search('api/wtype/creattree', { rules: theRules }, loadingFlag)
    .then((remoteResult: DataResult) => {
      resolve(remoteResult.data);
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
}
/**
 * 清空选择标签
 */
const clearChooseTag = () => {
  typeInput.value.length = 0;
}

/**
 * AI返回分类
 * @param text
 */
const chooseTypeByAi = (text: string) => {
  const typeids = farmJsonUtils.jsonToArray(text) as Array<string>;
  if (typeids) {
    farmClientUtils.postList('api/wtype/userTypes', { ids: typeids }, (list: []) => {
      for (const type of list as Array<SkcType>) {
        handleNodeClick({ NAME: type.name!, ID: type.id! })
      }
    })
  }
}
/**
 * 删除已经选定的分类（isChoose为flse）
 * @param tag 选定的分类
 */
const delTagToChoose = (tag: { id?: string; name?: string; }) => {
  const index = typeInput.value.findIndex(t => t.id === tag.id); // 假设 SkcTag 有一个唯一的 id 属性
  if (index !== -1) {
    typeInput.value.splice(index, 1); // 移除一个元素
    if (props.chooseHandle) {
      //分类选中回调
      props.chooseHandle();
    }
  }
}
//点击节点
const handleNodeClick = (data: { NAME: string, ID: string }) => {
  if (!typeInput.value.map(node => node.id).includes(data.ID)) {
    if (typeInput.value.length >= configs.maxTypeNum) {
      //删除多余的分类
      typeInput.value.shift(); // 删除第一个元素
    }
    typeInput.value.push({ id: data.ID, name: data.NAME });
    loadTypePath();
    dialogChooseTreeVisible.value = false;
    if (props.chooseHandle) {
      //分类选中回调
      props.chooseHandle();
    }
  } else {
    dialogChooseTreeVisible.value = false;
  }
}
//获得选中的分类<Array<{ id?: string, name?: string }>
const getTypes = () => {
  if (!formState.needType) {
    clearChooseTag();
  }
  return typeInput.value;
}
const getEditPop = () => {
  return formState.editPop;
}

/**
 * 校验
 */
const doValid = () => {
  if (!formState.needType) {
    //是否需要选择分类
    return true;
  }
  if (typeInput.value.length > 0) {
    formErrorIsRef.value = false;
    return true;
  } else {
    formErrorIsRef.value = true;
    return false;
  }
}
onMounted(() => {
  if (props.knowTypes.length <= 0 && props.knowId) {
    formState.needType = false;
  }
  formState.editPop = props.editPop;
  Object.assign(typeInput.value, props.knowTypes);
  loadTypePath();
  sysConfig.getParameter("farm2.config.permission.know.type.num.max", (value) => {
    configs.maxTypeNum = value as number;
    if (props.maxTypeNum != null && props.maxTypeNum != undefined) {
      configs.maxTypeNum = props.maxTypeNum;
    }
  });
});
/**
 * 通过分类ID加载分类信息并添加到已选列表
 * @param typeid 分类ID
 */
const addTypeById = (typeid: string) => {
  farmClientUtils.postList('api/wtype/userTypes', { ids: [typeid] }, (list: []) => {
    for (const type of list as Array<SkcType>) {
      handleNodeClick({ NAME: type.name!, ID: type.id! })
    }
  })
}

// 暴露方法给父组件
defineExpose({
  getTypes, doValid, getEditPop, addTypeById
});

/**
 * 监听分类树对话框打开，自动展开到已选分类
 */
watch(dialogChooseTreeVisible, (visible) => {
  if (visible && typeInput.value.length > 0) {
    // 获取所有已选分类的祖先路径，用于展开树
    const allIds: string[] = [];
    const promises = typeInput.value.map(item => {
      return farm2Request.submit('api/wtype/path', RequestTypeEnum.post, undefined, { id: item.id })
        .then((response: DataResponse) => {
          const ids = response.data as unknown as string[];
          if (ids && Array.isArray(ids)) {
            allIds.push(...ids);
          }
        }).catch(() => { /* 忽略单个路径加载失败 */ });
    });
    Promise.all(promises).then(() => {
      defaultExpandedKeys.value = [...new Set(allIds)];
      componentKey.value += 1; // 强制刷新树以应用新的展开节点
    });
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>

<style scoped>
/* 样式可以根据需要添加 */

.is-current-type {
  color: #333333;
  font-weight: 700;
}

.skc-note-tip {
  color: #cccccc;
  margin-left: 10px;
  margin-right: 20px;
  opacity: 0.5;
}

.skc_form_title {
  font-size: 14px;
  color: #666666;
}


.skc_know_type_box {
  display: flex;
  font-size: 14px;
  color: #aaaaaa;
  min-width: 0;

  .type-content {
    flex: 1;
    min-width: 0;
    border-radius: 4px;
    margin-bottom: 20px;
    background-color: #ffffff;
    overflow: hidden;
  }

  .valideBox {
    border-radius: 6px;
    padding: 12px;
    padding-bottom: 20px;
    overflow: hidden;

    .tag {
      margin-top: 8px;
      max-width: 100%;
      vertical-align: bottom;
    }

    .tag :deep(.el-tag__content) {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }
}
</style>
