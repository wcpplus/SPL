<template><el-dialog v-model="dialogFormVisible" title="请设置权限" width="380">
    <div class="farm-tree-choose"
      style="padding: 20px;background-color: var(--el-dialog-bg-color) ;border-radius: 1em;">
      <!-- 复选框权限树 -->
      <el-tree v-loading="loadingFlag" ref="treeRef" style="max-width: 600px" :data="treeData" show-checkbox
        :default-expanded-keys="['FRAME', 'APP']" node-key="id" highlight-current :check-on-click-node="true"
        :expand-on-click-node="false" :props="defaultTreeProps"><template v-slot="{ node, data }">
          <!--权限节点(2)显示钥匙图标；菜单节点无图标；虚拟根(后台/应用)显示 home icon-->
          <el-icon v-if="data.type === '2'" :size="14" class="perm-key-icon"><Key /></el-icon>
          <el-icon v-else-if="data.icon" :size="16">
            <span v-html="farmHtmlUtils.sanitizeHtml(data.icon || '')"></span>
          </el-icon>
          <span :class="{ 'perm-label': data.type === '2' }">{{ node.label }}</span>
        </template></el-tree>
    </div>
    <div style="text-align: center;">
      <el-button-group style="margin-top: 20px;">
        <el-button type="primary" @click="getCheckedKeys">保存</el-button>
        <el-button type="danger" @click="resetChecked" plain>清空</el-button>
        <el-button type="primary" @click="getRemoteAllTree" plain>刷新</el-button>
      </el-button-group>
    </div>
  </el-dialog>
</template>
<script setup lang="ts">
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import notice from '@/components/msg/FarmNotice';
import { MittKesEnum } from '../utils/mittKeys'
import { inject, reactive, ref } from 'vue';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { Emitter, EventType } from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const dialogFormVisible = ref(false)//显示树组件
const defaultTreeProps = {
  children: 'children',
  label: 'label',
  disabled: 'disabled'
}
let currentPostid: string;
const treeRef = ref()
const loadingFlag = ref(false);//加载中遮罩
/**
 * 保存
 */
const getCheckedKeys = () => {
  //全选节点 + 半选节点都保存：勾任意下级权限即继承半选上级菜单的权限；
  //虚拟根 FRAME/APP 无实体权限，排除
  const checkedIds = treeRef.value!.getCheckedKeys(false) as string[];
  const halfIds = (treeRef.value!.getHalfCheckedKeys() as string[])
    .filter(id => id !== 'FRAME' && id !== 'APP');
  farm2Request.submit("api/role/setactions", RequestTypeEnum.post, loadingFlag, { id: currentPostid, ids: [...checkedIds, ...halfIds] }).then(() => {
    notice.bySuccess("更新成功!");//提示成功
    eventBus.emit(PageEvent.data_do_query);//刷新列表
    dialogFormVisible.value = false;
  }).catch((msg: Error) => {
    notice.byError(msg.message);
  });
}
/**
 * 清空
 */
const resetChecked = () => {
  treeRef.value!.setCheckedKeys([], false)
}
/**
 * 收集节点下全部叶子 ID（el-tree 全量数据，节点未展开也在 store 中）
 */
const collectLeafIds = (node: { isLeaf?: boolean; data: { id: string }; childNodes?: any[] }): string[] => {
  if (node.isLeaf || !node.childNodes?.length) {
    return [node.data.id];
  }
  return node.childNodes.flatMap(collectLeafIds);
}

/**
 * 还原勾选状态。存档含全选+半选节点，不能直接 setCheckedKeys——
 * 会把半选菜单级联成全选并勾选其所有子节点。按两步重建：
 * 1. 只勾选存档中的叶子节点，el-tree 自动把其祖先置为半选；
 * 2. 存档中的父节点若全部叶子后代也在存档中 → 置全选；部分在档保持半选。
 */
const restoreChecked = (savedIds: string[]) => {
  const tree = treeRef.value!;
  const savedSet = new Set(savedIds);
  const leafIds = savedIds.filter(id => {
    const node = tree.getNode(id);
    return node && (node.isLeaf || !node.childNodes?.length);
  });
  tree.setCheckedKeys(leafIds, false);
  for (const id of savedIds) {
    const node = tree.getNode(id);
    if (!node || node.isLeaf || !node.childNodes?.length) {
      continue;
    }
    if (collectLeafIds(node).every(lid => savedSet.has(lid))) {
      tree.setChecked(node, true, false);
    }
  }
}

/**
 * 加载远程树
 */
const getRemoteAllTree = () => {
  farm2Request.search("api/actions/alltree", {})
    .then((remoteResult) => {
      Object.assign(treeData, remoteResult);
      farm2Request.submit("api/role/getactions", RequestTypeEnum.post, loadingFlag, { id: currentPostid })
        .then((result) => {
          restoreChecked((result.data as string[]) || [])
        }).catch((msg: Error) => {
          notice.byError(msg.message);
        });
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
}
eventBus.on(MittKesEnum.openActionsSettingForm, (roleid) => {//注册打开form表单方法
  dialogFormVisible.value = true;
  currentPostid = roleid as string;
  getRemoteAllTree();
})
const treeData = reactive([]);
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 权限节点钥匙图标与名称（与 data_tree 的 typeField 样式一致） */
.perm-key-icon {
  color: var(--el-color-warning);
}

.perm-label {
  color: var(--el-text-color-secondary);
}
</style>
