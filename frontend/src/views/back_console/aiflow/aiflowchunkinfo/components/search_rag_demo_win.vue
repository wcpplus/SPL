<template>
  <el-dialog v-model="state.dialogVisible" :append-to-body="true" width="800" class="rag-search-dialog" destroy-on-close
    style="background-color: var(--el-skc-theme-body-back-c)" top="5vh">
    <!-- 自定义头部 -->
    <template #header="{ }">
      <div class="dialog-header">
        <div class="header-title" style="margin-left: 20px;">
          <span>知识切片全文检索</span>
        </div>
      </div>
    </template>
    <div class="search-content" v-loading="isLoading">
      <!-- 1. 搜索输入区 -->
      <div class="search-box-wrapper">
        <el-input v-model="searchForm.keyword" placeholder="输入关键词，探索数据海洋 (支持语义匹配)..." size="large" clearable
          @keyup.enter="executeSearch" class="main-search-input">
          <template #prefix>
            <el-icon>
              <Search />
            </el-icon>
          </template>
          <template #append>
            <el-button type="primary" size="large" :loading="state.loading" @click="executeSearch" class="search-btn">
              {{ state.loading ? '检索中...' : '立即搜索' }}
            </el-button>
          </template>
        </el-input>
        <div style="display: flex;gap: 16px;">
          <div style="flex:1">
            <!-- AI客户端 类型 -->
            <el-select v-model="searchForm.embeddingClientId" :placeholder="'选择向量模型后使用向量检索'" clearable>
              <el-option v-for="option in talkClients.filter(node => node.funckey == 'EMB')" :key="option.id"
                :label="option.title! + ':' + option.modelkey!" :value="option.id" />
            </el-select>
          </div>
          <div style="flex:1">
            <el-select v-model="searchForm.modelList" placeholder="全部内容类型" multiple>
              <el-option label="知识" value="KNOW" />
              <el-option label="标签" value="TAG" />
              <el-option label="分类" value="TYPE" />
            </el-select>
          </div>
        </div>
        <!-- 搜索结果统计 -->
        <div class="search-stats" v-if="state.hasSearched">
          <span>找到约 <strong>{{ state.resultList.length }}</strong> 条相关切片</span>
          <span class="time-cost">耗时 {{ state.searchTime }}ms</span>
        </div>
      </div>
      <!-- 2. 结果列表区 -->
      <div class="results-area">
        <el-scrollbar height="500px">
          <!-- 初始空状态 -->
          <div v-if="!state.hasSearched && !state.loading" class="empty-state">
            <el-empty description="请输入关键词开始检索" :image-size="100">
              <template #image>
                <el-icon :size="60" color="#dcdfe6">
                  <Search />
                </el-icon>
              </template>
            </el-empty>
          </div>
          <!-- 加载中骨架屏 -->
          <div v-else-if="state.loading" class="loading-state">
            <el-skeleton :rows="4" animated style="margin-bottom: 20px;" />
            <el-skeleton :rows="4" animated />
          </div>
          <!-- 无结果状态 -->
          <div v-else-if="state.resultList.length === 0" class="empty-state">
            <el-empty description="未找到匹配内容，请尝试其他关键词" :image-size="80" />
          </div>
          <!-- 结果列表 -->
          <div v-else class="result-list">
            <div v-for="(item, index) in state.resultList" :key="item.id || index" class="result-card">
              <div class="card-header">
                <p class="card-title" v-html="farmHtmlUtils.sanitizeHtml(item.title || '暂无摘要')"></p>
                <div class="card-meta">
                  <el-tag size="small" type="info">{{ item.model || '通用' }}</el-tag>
                </div>
              </div>
              <div style="margin-bottom: 4px;font-size: 12px;text-align: right;">
               <span style="background-color: #F4F4F5;padding: 2px;border-radius: 2px;border: 1px solid #cccccc;"> APPID: {{ item.appId }}</span>
              </div>
              <div class="card-body">
                <p class="text-snippet" v-html="farmHtmlUtils.sanitizeHtml(item.text || '暂无摘要')"></p>
              </div>
              <div class="card-body">
                <p class="text-snippet" v-html="farmHtmlUtils.sanitizeHtml(item.tagTitles || '暂无标签')"></p>
              </div>
              <div class="card-body">
                <p class="text-snippet" v-html="farmHtmlUtils.sanitizeHtml(item.typeTitles || '暂无分类')"></p>
              </div>
              <div class="card-footer">
                <span class="footer-date">
                  <el-icon>
                    <Clock />
                  </el-icon> {{ farmTimeUtils.formatDate14(item.etime!) || '-' }}
                </span>
              </div>
            </div>
          </div>
        </el-scrollbar>
      </div>
    </div>
  </el-dialog>
</template>
<script setup lang="ts">
import { reactive, nextTick, ref } from 'vue';
import { Search, Clock } from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';
import farmClientUtils from '@/hook/farmClientUtils';
import type { SkcChunkIndexDoc } from '../utils/SkcChunkIndexDoc';
import farmTimeUtils from '@/hook/farmTimeUtils';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import type { LlmClient } from '@/views/back_console/llm/llmclient/utils/llmclient';
// 如果有需要，可以在这里引入 farm2Request
// import farm2Request from '@/service/remoteRequests/Farm2Request';
const isLoading = ref(false);
const state = reactive({
  dialogVisible: false,
  loading: false,
  hasSearched: false,
  keyword: '',
  resultList: [] as Array<SkcChunkIndexDoc>,
  total: 0,
  searchTime: 0
});
//可用的AI客户端
const talkClients = reactive([]) as Array<LlmClient>;
// 搜索表单数据
const searchForm = reactive({
  keyword: '',
  embeddingClientId: '',
  modelList: []
});

// 打开窗口
const openWin = (isOpen: boolean) => {
  state.dialogVisible = isOpen;
  if (isOpen) {
    farmClientUtils.postList('api/llmclient/ableClients', { key: 'FUNCKEY', value: 'TALK' }, (list: []) => {
      talkClients.length = 0;
      Object.assign(talkClients, list);
    })
    // 重置状态（可选）
    // state.hasSearched = false;
    // state.resultList = [];
    nextTick(() => {
      // 聚焦输入框逻辑可在此添加
    });
  }
};

// 执行搜索
const executeSearch = async () => {
  const kw = searchForm.keyword.trim();
  if (!kw) {
    ElMessage.warning('请输入搜索关键词');
    return;
  }

  state.loading = true;
  state.hasSearched = true;
  state.resultList = [];

  const startTime = Date.now();

  try {
    farmClientUtils.postList('api/aiflowchunkinfo/ragSearch', { word: kw, clientId: searchForm.embeddingClientId, model: searchForm.modelList.join(',') }, (list: []) => {
      const docs = list as Array<SkcChunkIndexDoc>;
      state.resultList.length = 0;
      Object.assign(state.resultList, docs)
      state.searchTime = Date.now() - startTime;
    }, isLoading);

  } catch (error) {
    console.error(error);
    ElMessage.error('检索服务异常');
    state.resultList = [];
    state.total = 0;
  } finally {
    state.loading = false;
  }
};



// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>

<style scoped>
/* 对话框整体背景 */
.rag-search-dialog :deep(.el-dialog) {
  border-radius: 12px;
  overflow: hidden;
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.15);

}

.rag-search-dialog :deep(.el-dialog__header) {
  padding: 16px 24px;
  border-bottom: 1px solid #ebeef5;
  background: #fff;
  margin-right: 0;
}

.rag-search-dialog :deep(.el-dialog__body) {
  padding: 0;
  background-color: rgb(248, 248, 250);
}

/* 头部样式 */
.dialog-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.header-title {
  display: flex;
  align-items: center;
  font-size: 18px;
  font-weight: 600;
  color: #303133;
}

.close-btn {
  color: #909399;
  transition: color 0.2s;
}

.close-btn:hover {
  color: #f56c6c;
}

/* 内容区域 */
.search-content {
  padding: 24px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* 搜索框区域 */
.search-box-wrapper {
  background: #fff;
  padding: 20px;
  border-radius: 8px;
}

.main-search-input :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px #dcdfe6 inset;
  border-radius: 26px 0px 0px 26px;
  padding: 8px 15px;
  transition: all 0.3s;
}

.main-search-input :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #409EFF inset, 0 0 0 2px rgba(64, 158, 255, 0.2);
}

.search-btn {
  border-radius: 0 6px 6px 0;
  padding: 0 25px;
  font-weight: 500;
}

/* 统计信息 */
.search-stats {
  margin-top: 12px;
  font-size: 13px;
  color: #606266;
  display: flex;
  gap: 15px;
}

.time-cost {
  color: #909399;
  font-style: italic;
}

/* 结果列表区域 */
.results-area {
  background: transparent;
}

.empty-state,
.loading-state {
  display: flex;
  justify-content: center;
  padding: 40px 0;
}

.result-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.result-list:deep(.lucene_index) {
  color: #f56c6c;
}


/* 结果卡片 - 核心样式 */
.result-card {
  background: #fff;
  border-radius: 8px;
  padding: 16px 20px;
  border: 1px solid #ebeef5;
  transition: all 0.25s cubic-bezier(0.25, 0.8, 0.25, 1);
  cursor: pointer;
  position: relative;
  overflow: hidden;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 10px;
}

.card-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  line-height: 1.4;
}

.card-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
  margin-left: 10px;
}

.match-score {
  font-size: 12px;
  color: #67c23a;
  font-weight: bold;
}

.card-body {
  margin-bottom: 12px;
}

.text-snippet {
  font-size: 14px;
  color: #606266;
  line-height: 1.6;
  display: -webkit-box;
  /*-webkit-line-clamp: 2;*/
  /* 限制显示2行 */
  -webkit-box-orient: vertical;
  overflow: hidden;
  margin: 0;
}

/* 高亮样式 */
:deep(.highlight-mark) {
  background-color: rgba(255, 235, 59, 0.5);
  color: #e6a23c;
  font-weight: bold;
  padding: 0 2px;
  border-radius: 2px;
  box-decoration-break: clone;
  -webkit-box-decoration-break: clone;
}

.card-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-top: 1px solid #f2f6fc;
  padding-top: 12px;
  font-size: 12px;
  color: #909399;
}

.footer-date {
  display: flex;
  align-items: center;
  gap: 4px;
}
</style>
