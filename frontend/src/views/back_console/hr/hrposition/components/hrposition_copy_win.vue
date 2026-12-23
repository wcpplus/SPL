<template>
  <el-dialog v-model="isOpenWin" title="复制岗位到机构" width="480px" :append-to-body="true">
    <el-alert type="info" :closable="false" style="margin-bottom: 12px;">
      将所选 <strong>{{ copyIds.length }}</strong> 个岗位复制到目标机构：生成新岗位（自动新编码、状态启用、排序追加末尾），默认角色随岗复制，在岗人员不复制。
    </el-alert>
    <el-form label-width="auto" @submit.prevent>
      <el-form-item label="目标机构：" required>
        <el-tree-select v-model="orgid" lazy :load="loadOrgTreeNode" :props="orgProps" check-strictly
          :default-expanded-keys="['NONE']" placeholder="请选择目标机构" style="width: 100%;" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button type="primary" :loading="isLoading" @click="saveClick">复制</el-button>
      <el-button type="info" plain @click="isOpenWin = false">取消</el-button>
    </template>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
import { ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import { PageEvent } from '@/types/commons/PageEvent';
import { useEventBus } from '@/hook/useEventBus';

const eventBus = useEventBus();//注入页面事件总线
const isOpenWin = ref(false);//窗口是否打开
const isLoading = ref(false);//加载状态
const copyIds = ref<string[]>([]);//待复制岗位 ID 列表
const orgid = ref('');//目标机构

const orgProps = {
  children: 'children',
  label: 'NAME',
  isLeaf: 'isLeaf',
  value: 'ID'
};

/**
 * 机构树懒加载（根节点 NONE 禁选，同岗位表单）
 */
const loadOrgTreeNode = (node: { data: { ID: string } }, resolve: (data: unknown) => void) => {
  const theRules = [];
  if (node.data.ID) {
    theRules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search("api/localorg/tree", { rules: theRules })
    .then((remoteResult: DataResult) => {
      const processedData = (remoteResult.data || []).map((item) => {
        const treeNode = item as { ID: string };
        if (treeNode.ID === 'NONE') {
          return { ...treeNode, disabled: true };
        }
        return item;
      });
      resolve(processedData);
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
};

/**
 * 打开窗口（传入待复制岗位 ID 列表）
 */
const openWin = (ids: string[]) => {
  copyIds.value = ids;
  orgid.value = '';
  isOpenWin.value = true;
}

/**
 * 执行复制（后端整批事务，成功后刷新岗位列表与机构树岗位数徽标）
 */
const saveClick = () => {
  if (!orgid.value) {
    notice.byError('请选择目标机构');
    return;
  }
  farm2Request.submit('api/hrposition/copy', RequestTypeEnum.post, isLoading, { ids: copyIds.value, orgid: orgid.value })
    .then((response: DataResponse) => {
      notice.bySuccess('成功复制 ' + (response.data ?? copyIds.value.length) + ' 个岗位!');
      isOpenWin.value = false;
      eventBus?.emit(PageEvent.data_do_query);//刷新岗位列表
      eventBus?.emit(PageEvent.data_do_reload_tree_node);//刷新机构树岗位数徽标
    }).catch((msg: string) => {
      notice.byError(msg);
    });
}
//------------------------------------------------------------------------------------
defineExpose({
  openWin,
});
</script>
