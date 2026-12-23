<template>
  <div class="header" style="display: flex;">
    <el-icon style="color: #ff5e34;font-size: 32px;font-weight: 700;margin-right: 20px;">
      <EditPen />
    </el-icon>
    <span>我的记事本</span>
    <div v-if="props.closeHandle" style="margin-left: auto;">
      <el-button @click="props.closeHandle()" plain icon="Close" circle />
    </div>
  </div>
  <div style="padding: 20px; padding-top: 0px;padding-bottom: 0px;">
    <el-row>
      <el-col :span="13">
        <el-input v-model="form.word" style="max-width: 100%" placeholder="请输入检索词..." class="input-with-select">
          <template #append>
            <el-button icon="Search" @click="doSearch" />
          </template>
        </el-input>
      </el-col>
      <el-col :span="9" style="text-align: right;">
        <el-button style="margin-bottom:20px;float: right;" @click="openEditWin" icon="DocumentAdd"
          type="success">创建笔记</el-button>
      </el-col>
    </el-row>
  </div>
  <div class="skc_content" v-loading="loadingFlag"
    :style="props.contentHeight ? ('max-height: calc(100vh - ' + props.contentHeight + 'px);') : 'max-height: calc(100vh - 150px);'">
    <div class="skc_message_node" v-for="data, index in messages.data" :key="index"
      :style="index != 0 ? '' : 'border:0px'">
      <div style=" cursor: pointer;word-break: break-all;" @click="readMsg((data as SocialNote).ID)"> {{
        (data as
          SocialNote).NAME }}</div>
      <div class="skc_info">
        <span class="skc_unit"> {{ farmViewUtils.formatDateTimeToNew((data as SocialNote).CTIME) }}</span>
        <el-button size="small" @click="delNote((data as SocialNote).ID)" style="float: right;" type="danger"
          icon="Delete" circle />
        <el-button size="small" @click="copyNote((data as SocialNote).ID)" style="float: right;margin-right: 10px;"
          type="info" icon="CopyDocument" circle />
        <!--插入按钮-->
        <el-button @click="funcHandle((data as SocialNote).ID, (data as SocialNote).NAME)" v-if="props.linkFuncTitle"
          type="success" icon="Finished" style="float: right;margin-right: 20px;" round size="small" plain>{{
            props.linkFuncTitle
          }}</el-button>
      </div>
    </div>
    <Web_null_know v-if="messages.totalSize <= 0" tip="未查询到内容"></Web_null_know>
    <div style="padding: 20px;" v-if="messages.totalSize > 0">
      <el-pagination size="small" @current-change="handleCurrentChange" class="pagination" background
        :page-size="messages.pageSize" :page-count="messages.totalPage" :pager-count="5" layout="prev, pager, next"
        :total="messages.totalSize" />
    </div>
  </div>
  <note_edit :free-model="true" ref="noteEditWinRef"></note_edit>
</template>
<script setup lang="ts">
import useClipboard from 'vue-clipboard3';
import farmViewUtils from '@/hook/farmViewUtils';
import Web_null_know from '../../components/web_null_know.vue';
import type { SocialNote } from '../type/SocialNote';
import { ElMessageBox } from 'element-plus';
import type { DataResult } from '@/types/commons/DataResult';
import { onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import note_edit from './note_edit.vue';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
const { toClipboard } = useClipboard();
const loadingFlag = ref(false);
const page = ref(1);
const noteEditWinRef = ref();
const form = reactive({
  word: ''
});
const messages: DataResult = reactive({ totalSize: 1, totalPage: 1, page: 1, pageSize: 1 })

const props = defineProps({
  linkFuncHandle: {// linkFuncHandle和linkFuncTitle同时存在才有意义，linkFuncTitle为功能按钮名称，linkFuncHandle接收两个参数，知识名称和知识id
    type: Function,
    required: false,
  },
  linkFuncTitle: {//
    type: String,
    required: false,
  },
  contentHeight: {//
    type: Number,
    required: false,
  },
  closeHandle: {//
    type: Function,
    required: false,
  },
  openNote: {//
    type: Function,
    required: false,
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

const copyNote = (id: string) => {
  noteEditWinRef.value.readNoteHandle(id, (html: string) => {
    toClipboard("[SKC:MD]" + farmHtmlUtils.getMarkDown(html));
    notice.byInfo('已经复制到剪切板');
  });
}

/**
 * 返回到自定义方法
 */
const funcHandle = (knowid: string, title: string) => {
  if (props.linkFuncHandle) {
    props.linkFuncHandle(title, knowid);
  }
}

const delNote = (id: string) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request
        .submit('api/wnote/del', RequestTypeEnum.post, loadingFlag, { id: id })
        .then(() => {
          loadMyNotes();
        })
        .catch((msg: string) => {
          notice.byError(msg); // 报错
        });
    }).catch(() => { });
}
const loadMyNotes = () => {
  farm2Request
    .submit('api/wnote/list', RequestTypeEnum.post, loadingFlag, { page: page.value, rules: [{ key: 'NAME', value: form.word, compara: 'like' }] })
    .then((response: DataResponse) => {
      Object.assign(messages, response.data);
    })
    .catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}
const openEditWin = () => {
  if (props.openNote) {
    //从外部打开非模态窗口
    props.openNote();
  } else {
    //从内部打开模态窗口
    noteEditWinRef.value.openWin('', () => {
      loadMyNotes();
    });
  }
}
const handleCurrentChange = (cpage: number) => {
  page.value = cpage;
  loadMyNotes();
};
/**
 * 读取消息
 * @param cpage
 */
const readMsg = (id: string) => {

  if (props.openNote) {
    //从外部打开非模态窗口
    props.openNote(id);
  } else {
    noteEditWinRef.value.openWin(id, () => {
      loadMyNotes();
    });
  }



};
const doSearch = () => {
  loadMyNotes();
};
const creatNote = (html: string, closeHandle?: (isSave: boolean) => void) => {
  if (props.openNote) {
    //从外部打开非模态窗口
    props.openNote();
  } else {
    noteEditWinRef.value.openWin('', (isSave: boolean) => {
      if (isSave) {
        //有数据保存
        loadMyNotes();
      }
      if (closeHandle) {
        closeHandle(isSave);
      }
    }, html);
  }
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  loadMyNotes();
});
defineExpose({
  loadMyNotes, creatNote
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.header {
  padding: 20px;
  font-size: 18px;
  display: flex;
  align-items: center;
  color: #555555;
  font-weight: 700;

  img {
    height: 32px;
    width: 32px;
    margin-right: 20px;
  }
}

.skc_content {
  background-color: #ffffff;
  border-radius: 10px;
  margin: 20px;
  margin-top: 0px;
  overflow: auto;
  line-height: 2em;
}

.skc_message_node {
  padding: 20px;
  padding-bottom: 20px;
  border-top: 2px solid var(--el-farms-win-bg-color);


  .skc_title {
    color: #444444;
    font-size: 14px;
    cursor: pointer;
    font-weight: 700;
  }

  .skc_title.skc_no_read {
    color: #999999;
    font-weight: 500;
  }


  .skc_info {
    margin-top: 4px;
    font-size: 12px;
    color: #999999;

    .skc_unit {
      margin-right: 8px;
    }
  }
}

.skc_message_node:hover {
  background-color: var(--el-skc-background-gray);
}
</style>
