<template>
  <Portal_card icon="ChatDotRound" title="最新消息">
    <div v-loading="loading" class="feed">
      <template v-if="messages.length">
        <div v-for="m in messages" :key="m.ID" class="feed-item" :class="{ unread: m.READSTATE === '0' }"
          @click="openMsg(m.ID)">
          <span class="sq" :class="m.READSTATE === '0' ? 't-orange' : 't-gray'" style="width:36px;height:36px">
            <el-icon class="hi" style="width:17px;height:17px"><Promotion /></el-icon>
          </span>
          <div>
            <div class="feed-title">{{ m.TITLE }}<span v-if="m.READSTATE === '0'" class="rdot"></span></div>
            <div class="feed-sub">{{ m.USERNAME || '系统' }} · {{ fmtTime(m.CTIME) }}</div>
          </div>
        </div>
      </template>
      <div v-else-if="!loading" class="empty-mini">暂无消息</div>
    </div>
    <!--仅用于弹出单条消息详情（标记已读/链接/删除），不打开列表抽屉-->
    <Message_list ref="messageRef" @changed="onMsgChanged" />
  </Portal_card>
</template>
<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Portal_card from '../../components/portal_card.vue';
import Message_list from '@/views/web_page/social/message/message_list.vue';
import { notifyMsgRefresh, useMsgRefreshFlag } from '@/hook/useMsgRefresh';

defineOptions({ name: 'MeMessageFeed' });
interface MsgRow { ID: string; TITLE: string; CTIME?: string; READSTATE?: string; USERNAME?: string }

const loading = ref(false);
const messages = ref<MsgRow[]>([]);
const messageRef = ref();
/**点击消息：标记已读并直接弹出该条详情（不进列表抽屉）*/
const openMsg = (id: string) => messageRef.value?.openMsg(id);
/**消息已读/删除后：发全局信号，卡片自身 watcher 重拉列表、顶栏重查未读角标（避免重复请求）*/
const onMsgChanged = () => notifyMsgRefresh();

const fmtTime = (s?: string): string => {
  if (!s || s.length < 12) return '';
  return `${s.slice(4, 6)}-${s.slice(6, 8)} ${s.slice(8, 10)}:${s.slice(10, 12)}`;
};

const loadMessages = () => {
  farm2Request
    .search('api/wmsg/msg', { page: 1, pageSize: 3 }, loading)
    .then((res) => { messages.value = (res.data ?? []) as MsgRow[]; })
    .catch(() => { messages.value = []; });
};

onMounted(loadMessages);
//门户刷新按钮组信号：重拉最新消息
watch(useMsgRefreshFlag(), loadMessages);
</script>
