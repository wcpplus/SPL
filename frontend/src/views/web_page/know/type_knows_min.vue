<template>
  <div style="background-color: #ffffff;padding:20px;border-radius: 8px;padding-bottom: 0px;">
    <!-- 填满抽屉窗口：整版白底扁平化，两栏之间仅一条竖线分隔，不再灰底衬白卡 -->
    <div style="min-height: calc(100vh - 120px);">
      <div style="display: flex;">
        <div style="width: 230px;flex-shrink: 0;border-right: 1px solid #eeeeee;padding: 12px 22px 12px 4px;">
          <div v-loading="loadingTreeRef" style="height: calc(100vh - 150px);overflow: auto;">
            <Types_tree v-if="isShowTypeTreesRef" :c-type-ids="currentTypeIds" ref="typesTreeRef"
              :click-handle="clickHandle"></Types_tree>
          </div>
        </div>
        <div style="flex: 1;min-width: 0;height: calc(100vh - 150px);overflow: auto;" v-loading="loadingFlag">
          <div style="padding: 20px;padding-bottom: 0px;padding-top: 0px;">
            <!--分类路径 + 创建知识按钮（右上角）：分类由 loadKnowResult 写入的 CREAT_KNOW_TYPES 自动预填-->
            <div style="margin-left: 0px;display: flex;align-items: center;">
              <el-breadcrumb separator="/" separator-icon="ArrowRight">
                <el-breadcrumb-item v-for="data, index in pathTypeInfos" :key="index">
                  <el-button size="small" style="font-weight: 200; " v-if="index != pathTypeInfos.length - 1"
                    @click="clickHandle(data.typeId!)" type="primary" plain>{{
                      data.name }}</el-button>
                  <el-button size="small" type="primary" text disabled style="color:var(--el-skc-theme-h-color)"
                    v-if="index == pathTypeInfos.length - 1">
                    {{ data.name }}</el-button>
                </el-breadcrumb-item>
              </el-breadcrumb>
            </div>
            <!--分类路径----------------结束-->
          </div>
          <!--知识子分类----------------开始-->
          <div style="padding: 20px;padding-top: 20px; padding-bottom: 0px;"
            v-if="subTypeInfos.length > 0 && searchParas.showSubType">
            <Type_subtypes :data="subTypeInfos" v-if="subTypeInfos.length > 0"
              :type-click-handle="(typeid: string) => { clickHandle(typeid) }"
              :know-click-handle="(knowid: string) => { openKnowViewSide(knowid) }"
              @retry="refreshAll"></Type_subtypes>
          </div>

          <div style="padding: 12px 20px 20px;">
            <!--当前分类无知识时隐藏检索控件；用 v-show 而非 v-if：该组件负责远程加载分类配置并初始化搜索参数，销毁会打乱查询时序-->
            <Types_paras_form v-show="result.totalSize > 0" :type-id="typeidRef" :layout-order-horizontal="true"
              :search-paras-handle="searchParasHandle">
            </Types_paras_form>
            <!--当前分类下知识实际使用的标签云：点击标签跨分页过滤知识列表-->
            <Type_know_tags :model-value="selectedTagKey" :tags="knowTags" @update:model-value="tagSelectHandle">
            </Type_know_tags>
          </div><!--结果集参数-->

          <!--知识子分类----------------结束-->
          <div style="padding: 0 10px 10px;"
            v-if="!searchParas.showSubType || subTypeInfos.length == 0 || (result.data && result.data.length > 0)">
            <!--知识列表-->
            <!--根据视图模式动态切换列表组件-->
            <component :is="getListViewComponent" :result="result" :search-paras="searchParas"
              :is-load-result-ref="isLoadResultRef" :do-know-view="doKnowView" :open-know-view-side="openKnowViewSide">
            </component>
            <el-pagination v-if="result.totalSize > 0" @current-change="handleCurrentChange" size="small"
              :current-page="result.page" class="pagination" background :page-size="result.pageSize"
              :page-count="result.totalPage" :pager-count="5" layout="prev, pager, next" :total="result.totalSize" />
            <!--知识检索----------------结束-->
          </div>
        </div>
      </div>
    </div>
  </div>
  <Know_view_side title="知识预览" ref="sideKnowViewRef"></Know_view_side>
</template>
<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { SearchParas } from './types/SearchParas';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import type { SkcTypeInfo } from '@/types/knows/SkcTypeInfo';
import type { SkcTag } from '@/types/knows/SkcTag';
import type { SkcType } from '@/views/back_console/skc_know/skctype/utils/skctype';
import farmKnowCreatFormInfoUtils from '@/hook/farmKnowCreatFormInfoUtils';
import { useKnowChangeFlag } from '@/hook/useKnowChange';
import FarmNotice from '@/components/msg/FarmNotice';
import Types_tree from './components/types_tree.vue';
import Type_subtypes from './components/type_subtypes.vue';
import Know_view_side from '../know/components/know_view_side.vue';
import Types_paras_form from './components/types_paras_form.vue';
import Type_know_tags from './components/type_know_tags.vue';
import Default_list from './components/default_list.vue';
import Titles_list from './components/titles_list.vue';
import Gallery_list from './components/gallery_list.vue';


// 根据视图模式获取对应的列表组件
const getListViewComponent = computed(() => {
  if (searchParas.viewModel === 'TITLES') return Titles_list;
  if (searchParas.viewModel === 'GALLERY') return Gallery_list;
  return Default_list;
});
const loadingFlag = ref(false);//加载中遮罩
const loadingTreeRef = ref(false);
const isShowTypeTreesRef = ref(false);
const currentTypeIds = reactive([]);
// 本组件已不再是路由页面（/types 路由已删除），仅作为 type_knows_drawer 抽屉的内容组件：
// 通过 typeId 属性接收外部指定的初始分类，不再读写地址栏
const props = defineProps({
  typeId: {
    type: String,
    required: false,
  }
});
const typeidRef = ref(props.typeId || '');
const typesTreeRef = ref();
const isLoadResultRef = ref(false);
const sideKnowViewRef = ref();
const result = reactive({} as DataResult);//知识列表
const subTypeInfos = reactive(new Array<SkcTypeInfo>());//当前分类下有知识的子分类
const pathTypeInfos = reactive(new Array<SkcTypeInfo>());//当前分类的所有上级分类
const searchParas = reactive({} as SearchParas);
const knowTags = ref(new Array<SkcTag>());//当前分类下知识实际使用的标签（标签云）
const selectedTagKey = ref('');//当前选中的标签过滤key，''为不过滤
const tagsTypeidRef = ref('');//标签云已加载的分类id，用于识别分类切换
// 创建知识按钮显隐：与头部入口一致，受 CREAT_KNOW 应用菜单权限控制


//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 翻页
const handleCurrentChange = (cpage: number) => {
  loadKnowResult(null, cpage);
};
//打开知识：分类知识组件内统一抽屉预览，不再跳转 /knowview 独立页面
const doKnowView = (knowid: string) => {
  openKnowViewSide(knowid);
}
/**
 * 查询参数改变
 * @param paras
 */
const searchParasHandle = (paras: SearchParas) => {
  let isReSearch = false;
  if (paras.pagesize != searchParas.pagesize) {
    isReSearch = true;
  }
  if (paras.sortModel != searchParas.sortModel) {
    isReSearch = true;
  }
  if (paras.viewModel != searchParas.viewModel) {
    isReSearch = true;
  }
  Object.assign(searchParas, paras);  if (isReSearch) {
    loadKnowResult(typeidRef.value, 1);
  }
}

const clickHandle = (typeid: string) => {
  //加载知识
  loadKnowResult(typeid);
  typeidRef.value = typeid;
  typesTreeRef.value.setCurrentKey(typeid);
}
/**
 * 刷新按钮：左树重建（保留展开与选中节点），右侧当前分类的知识列表/标签云/子分类整体重新拉取
 */
const refreshAll = () => {
  typesTreeRef.value?.refresh();
  tagsTypeidRef.value = '';//清空标签云缓存标记，loadKnowResult 会重新加载标签云并清除标签过滤
  loadKnowResult(null, 1);
}
// 刷新按钮已移至抽屉标题栏（父组件 type_knows_drawer），经 ref 暴露给父组件调用
defineExpose({
  refreshAll,
});
// 抽屉已打开状态下，外部再次指定分类（如分类树/分类图点击）时联动切换
watch(() => props.typeId, (id) => {
  if (id && id !== typeidRef.value) {
    clickHandle(id);
  }
})
// 知识变更（创建/更新/删除成功）后自动刷新：左树重建（更新分类知识数量角标，保留展开/选中）+ 右侧列表/标签云整体重拉
watch(useKnowChangeFlag(), () => {
  refreshAll();
})
/**
 * 标签云选择：点击标签按标签过滤（再次点击或点"全部"取消），始终重置到第 1 页。
 * 过滤范围是分类下全部知识（后端在全量知识集合上取交集），与分页无关。
 */
const tagSelectHandle = (tagkey: string) => {
  selectedTagKey.value = tagkey;
  loadKnowResult(null, 1);
}
/**
 * 加载分类下知识实际使用的标签（标签云）
 */
const loadKnowTags = (typeid: string) => {
  knowTags.value = [];
  Farm2Request.submit('api/wtype/knowTags', RequestTypeEnum.post, null, { id: typeid })
    .then((response: DataResponse) => {
      knowTags.value = (response.data as SkcTag[]) || [];
    }).catch((msg: string) => {
      FarmNotice.byError(msg);//报错
    });
}
//预览知识
const openKnowViewSide = (knowid?: string) => {
  sideKnowViewRef.value.openWin(true, knowid);
}
/**
 * 加载知识列表
 * @param typeid
 */
const loadKnowResult = (typeid?: string | null, page?: number) => {
  if (!typeid) {
    typeid = typeidRef.value;
  }
  if (!page) {
    page = 1;
  }
  //分类切换（含首次加载）时重新加载标签云并清除标签过滤；翻页、标签过滤、排序切换时分类不变，保持标签状态
  if (typeid && typeid !== tagsTypeidRef.value) {
    tagsTypeidRef.value = typeid;
    selectedTagKey.value = '';
    loadKnowTags(typeid);
  }
  Farm2Request.submit('api/wtype/searchKnows', RequestTypeEnum.post, isLoadResultRef, { typeid: typeid, page: page, pagesize: searchParas.pagesize, sortModel: searchParas.sortModel, tagkey: selectedTagKey.value || undefined })//
    .then((response: DataResponse) => {
      Object.assign(result, (response.data as { knows: DataResult }).knows);
      subTypeInfos.length = 0;
      Object.assign(subTypeInfos, (response.data as { subTypes: Array<SkcTypeInfo> }).subTypes);
      pathTypeInfos.length = 0;
      Object.assign(pathTypeInfos, (response.data as { path: Array<SkcTypeInfo> }).path);
      const type = (response.data as { type: SkcType }).type;
      if (type) {
        //写入知识创建表单
        farmKnowCreatFormInfoUtils.setCreatFormInfo([{ id: type.id!, name: type.name! }]);
      }
    }).catch((msg: string) => {
      FarmNotice.byError(msg);//报错
    });
}
const loadTypeTree = () => {
  Farm2Request.submit('api/wtype/path', RequestTypeEnum.post, loadingTreeRef, { id: typeidRef.value }).then((response: DataResponse) => {
    Object.assign(currentTypeIds, response.data);
    //console.log(response.data);
    isShowTypeTreesRef.value = true;
  }).catch((msg: string) => {
    FarmNotice.byError(msg);//报错
  });
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  loadTypeTree();
})
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc_types_know_result {
  padding: 24px 28px;
  background-color: #ffffff;
  border-radius: 8px;
  padding-top: 10px;
  padding-bottom: 20px;

  .skc_type_info {
    background-color: var(--el-color-primary-light-9);
    padding: 20px;
    padding-bottom: 10px;
    padding-top: 10px;
    border-radius: 8px;
    margin-right: 20px;
    margin-bottom: 10px;
    margin-top: 10px;
    color: #666666;
    font-size: 14px;
    font-weight: 500;
    cursor: pointer;

    .num {
      color: #f3616d;
      margin-left: 8px;
      font-size: 12px;
    }

    a {
      color: var(--el-color-primary);
      font-weight: lighter;
    }
  }

  .skc_type_info:hover {
    background-color: var(--el-color-primary);
    color: #ffffff;
  }
}

/* ===== 知识条目 ===== */
.result-item {
  padding: 4px 0;
}

/* 标题行 */
.result-title {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.result-title__text {
  flex: 1;
  font-size: 16px;
  font-weight: 600;
  color: #1a2340;
  cursor: pointer;
  line-height: 1.5;
  word-break: break-word;
  transition: color 0.2s;
}

.result-title__text:hover {
  color: var(--el-skc-theme-h-color);
}

.preview-btn {
  flex-shrink: 0;
  margin-top: 2px;
}

/* 元信息行 */
.info {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-top: 8px;
  flex-wrap: wrap;
}

.info-author,
.info-time {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;

  .el-icon {
    font-size: 13px;
  }
}

.info-author {
  color: #9aa3b3;
}

.info-time {
  color: var(--el-color-success);
}

/* 标签 */
.tags {
  margin-top: 10px;
}

/* 摘要文本 */
.result-text {
  font-size: 13.5px;
  color: #6b7691;
  line-height: 1.85;
  margin-top: 10px;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

/* 图片组 */
.result-imgs {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  max-height: 108px;
  margin-top: 14px;
  overflow: hidden;

  img {
    height: 100px;
    border-radius: 8px;
    object-fit: cover;
    transition: transform 0.2s;
  }

  img:hover {
    transform: scale(1.02);
  }
}

/* 分隔线（渐变淡出） */
.item-divider {
  height: 1px;
  margin: 20px 0 16px;
  background: linear-gradient(to right, transparent, #e4eaf5 20%, #e4eaf5 80%, transparent);
}

/* 分页 */
.pagination {
  display: flex;
  justify-content: center;
  margin-top: 12px;
  margin-bottom: 8px;
  padding-top: 20px;
  border-top: 1px dashed #e8edf5;
}
</style>
