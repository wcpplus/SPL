<template><el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main class="idx-main" v-loading="loadingFlag">
      <!-- 引擎状态条 -->
      <div class="engine-banner">
        <div class="engine-banner__left">
          <el-icon class="engine-banner__icon"><Coin /></el-icon>
          <div>
            <div class="engine-banner__title">
              {{ engineTitle }}
              <span class="engine-banner__health" :class="healthClass(indexs.engineInfo?.health)">
                <i class="dot"></i>{{ healthText(indexs.engineInfo?.health) }}
              </span>
            </div>
            <div class="engine-banner__sub">
              {{ engineLabel.desc }} · 切换引擎需修改配置 <code>farm2.search.engine</code> 后重启
            </div>
          </div>
        </div>
        <div class="engine-banner__right">
          <!-- ES 连接状态徽章：仅 ES 模式且后端有 esAvailable 时展示 -->
          <el-tooltip
            v-if="indexs.engine === 'es' && indexs.esAvailable"
            placement="top"
            effect="light"
            :show-after="150"
          >
            <template #content>
              <div v-if="indexs.esAvailable.status === 'AVAILABLE'" style="max-width: 280px;">
                <div>ES 已连接：{{ indexs.esAvailable.target }}</div>
                <div style="margin-top: 4px; color: #9aa6b8; font-size: 11px;">
                  连接参数生效中。修改 <code>farm2.config.es.*</code> 后点击「重新连接」。
                </div>
              </div>
              <div v-else style="max-width: 280px;">
                <div>ES 不可用：{{ indexs.esAvailable.message || '未知原因' }}</div>
                <div style="margin-top: 4px; color: #9aa6b8; font-size: 11px;">
                  客户端启动期或上次探活失败，索引读/写已转 500。修完参数后点「重新连接」即可恢复，无需重启服务。
                </div>
              </div>
            </template>
            <span class="es-status" :class="`es-status--${indexs.esAvailable.status.toLowerCase()}`">
              <i class="dot"></i>
              {{ indexs.esAvailable.status === 'AVAILABLE' ? 'ES 已连接' : 'ES 不可用' }}
            </span>
          </el-tooltip>
          <!-- 重新连接按钮：仅 UNAVAILABLE 时展示。loading 期间禁用防止重复点击。 -->
          <el-button
            v-if="indexs.engine === 'es' && indexs.esAvailable && indexs.esAvailable.status !== 'AVAILABLE'"
            type="primary"
            size="small"
            :loading="esReloading"
            @click="esReload"
          >
            重新连接
          </el-button>
          <!--
            重新加载索引目录：仅 Lucene 模式 + 索引不可用（health=RED）时展示。
            与 ES 模式"重新连接"对称：修改 farm2.config.lucene.index.dir / rag.dir 后点此按钮
            即可让新路径生效，无需重启服务。
          -->
          <el-button
            v-if="indexs.engine === 'lucene' && indexs.engineInfo && indexs.engineInfo.health === 'RED'"
            type="primary"
            size="small"
            :loading="luceneReloading"
            @click="luceneReload"
          >
            重新加载索引目录
          </el-button>
          <el-tag size="small" effect="plain" round>{{ indexs.engine || 'lucene' }}</el-tag>
        </div>
      </div>

      <!-- KPI 行 -->
      <el-row :gutter="16" class="kpi-row">
        <el-col :span="6">
          <div class="kpi-card" style="--accent: #4379c6;">
            <div class="kpi-card__icon"><el-icon><Document /></el-icon></div>
            <div class="kpi-card__meta">
              <div class="kpi-card__label">主索引文档</div>
              <div class="kpi-card__value">{{ indexs.text?.size ?? 0 }}<span class="kpi-card__unit">篇</span></div>
            </div>
          </div>
        </el-col>
        <el-col :span="6">
          <div class="kpi-card" style="--accent: #4fbe87;">
            <div class="kpi-card__icon"><el-icon><Files /></el-icon></div>
            <div class="kpi-card__meta">
              <div class="kpi-card__label">主索引磁盘</div>
              <div class="kpi-card__value">{{ formatBytes(indexs.text?.sizeBytes) }}</div>
            </div>
          </div>
        </el-col>
        <el-col :span="6">
          <div class="kpi-card" style="--accent: #e6a23c;">
            <div class="kpi-card__icon"><el-icon><Connection /></el-icon></div>
            <div class="kpi-card__meta">
              <div class="kpi-card__label">RAG 文档</div>
              <div class="kpi-card__value">{{ indexs.rag?.size ?? 0 }}<span class="kpi-card__unit">篇</span></div>
            </div>
          </div>
        </el-col>
        <el-col :span="6">
          <div class="kpi-card" style="--accent: #7a6cf0;">
            <div class="kpi-card__icon"><el-icon><Cpu /></el-icon></div>
            <div class="kpi-card__meta">
              <div class="kpi-card__label">向量维度</div>
              <div class="kpi-card__value">{{ vectorDimsText }}</div>
            </div>
          </div>
        </el-col>
      </el-row>

      <!-- 两张索引卡 -->
      <el-row :gutter="16" class="card-row">
        <el-col :span="12">
          <div class="idx-card">
            <div class="idx-card__head">
              <span class="idx-card__title">{{ indexs.text?.title }}</span>
              <el-tag :type="healthOf(indexs.text).type" size="small" effect="light" round>
                {{ healthOf(indexs.text).text }}
              </el-tag>
            </div>
            <div class="idx-card__body">
              <div class="idx-card__num">{{ indexs.text?.size ?? 0 }}<span class="idx-card__unit">篇</span></div>
              <div class="idx-card__size">磁盘 {{ formatBytes(indexs.text?.sizeBytes) }}</div>
            </div>
            <div class="idx-card__meta">
              <span>段：<b>{{ segText(indexs.text?.segmentCount) }}</b></span>
              <span class="idx-card__sep">·</span>
              <el-tooltip placement="top" effect="light" :show-after="200">
                <template #content>
                  <div style="max-width: 240px; line-height: 1.6; font-size: 12px;">
                    已被删除但尚未从磁盘物理清除的文档数（等待段合并时回收空间）。<br />
                    检索已不可见，磁盘占用要等合并后才释放；数值较大时可执行段合并优化。
                  </div>
                </template>
                <span class="meta-help">
                  已删除：<b :class="{ 'warn': (indexs.text?.deletedDocs ?? 0) > 0 }">{{ delText(indexs.text?.deletedDocs) }}</b>
                  <el-icon class="meta-help__icon"><QuestionFilled /></el-icon>
                </span>
              </el-tooltip>
            </div>
            <div class="idx-card__path" :title="indexs.text?.path">{{ indexs.text?.path }}</div>
            <div class="idx-card__actions">
              <el-button type="danger" plain size="small" @click="delAllIndex('text')">全部删除</el-button>
              <el-dropdown placement="top-start">
                <el-button type="success" size="small">重建索引<el-icon class="el-icon--right"><ArrowDown /></el-icon></el-button>
                <template #dropdown>
                  <el-dropdown-menu style="padding: 8px 8px;">
                    <el-dropdown-item v-if="showColumn.knowtypes" @click="reIndex('text')">知识索引</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-button type="info" plain size="small" @click="reLoad()">刷新</el-button>
            </div>
          </div>
        </el-col>
        <el-col :span="12">
          <div class="idx-card">
            <div class="idx-card__head">
              <span class="idx-card__title">{{ indexs.rag?.title }}</span>
              <el-tag :type="healthOf(indexs.rag).type" size="small" effect="light" round>
                {{ healthOf(indexs.rag).text }}
              </el-tag>
            </div>
            <div class="idx-card__body">
              <div class="idx-card__num">{{ indexs.rag?.size ?? 0 }}<span class="idx-card__unit">篇</span></div>
              <div class="idx-card__size">磁盘 {{ formatBytes(indexs.rag?.sizeBytes) }}</div>
            </div>
            <div class="idx-card__meta">
              <span>段：<b>{{ segText(indexs.rag?.segmentCount) }}</b></span>
              <span class="idx-card__sep">·</span>
              <el-tooltip placement="top" effect="light" :show-after="200">
                <template #content>
                  <div style="max-width: 240px; line-height: 1.6; font-size: 12px;">
                    已被删除但尚未从磁盘物理清除的文档数（等待段合并时回收空间）。<br />
                    检索已不可见，磁盘占用要等合并后才释放；数值较大时可执行段合并优化。
                  </div>
                </template>
                <span class="meta-help">
                  已删除：<b :class="{ 'warn': (indexs.rag?.deletedDocs ?? 0) > 0 }">{{ delText(indexs.rag?.deletedDocs) }}</b>
                  <el-icon class="meta-help__icon"><QuestionFilled /></el-icon>
                </span>
              </el-tooltip>
            </div>
            <div class="idx-card__path" :title="indexs.rag?.path">{{ indexs.rag?.path }}</div>
            <div class="idx-card__actions">
              <el-button type="danger" plain size="small" @click="delAllIndex('rag')">全部删除</el-button>
              <el-button type="success" size="small" @click="reIndexByRag()">重建索引</el-button>
              <el-button type="info" plain size="small" @click="reLoad()">刷新</el-button>
            </div>
          </div>
        </el-col>
      </el-row>

      <!-- 文档类型分布 -->
      <el-row :gutter="16" class="dist-row">
        <el-col :span="12">
          <div class="dist-card">
            <div class="dist-card__head">
              <span class="dist-card__title">主索引文档分布</span>
              <span class="dist-card__sub">文本索引按模型类型统计</span>
            </div>
            <div class="dist-card__body">
              <base_chart v-if="mainDonutData.length > 0" :option="donutOption(mainDonutData)" />
              <el-empty v-else description="暂无数据" :image-size="80" />
            </div>
          </div>
        </el-col>
        <el-col :span="12">
          <div class="dist-card">
            <div class="dist-card__head">
              <span class="dist-card__title">RAG 文档分布</span>
              <span class="dist-card__sub">RAG 索引按来源对象类型统计</span>
            </div>
            <div class="dist-card__body">
              <base_chart v-if="ragDonutData.length > 0" :option="donutOption(ragDonutData)" />
              <el-empty v-else description="暂无数据" :image-size="80" />
            </div>
          </div>
        </el-col>
      </el-row>

      <!-- 重建进度 -->
      <el-row style="margin-top: 24px;">
        <el-col :span="24" style="padding: 0 40px;">
          <div title="预览文件转换进度" v-if="processState.isShow">
            <div style="margin-bottom: 8px;">{{ processState.msg }}</div>
            <el-progress :percentage="processState.percent" :stroke-width="15" striped striped-flow :duration="10" />
          </div>
        </el-col>
      </el-row>
    </el-main>
  </el-container>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { ArrowDown, Connection, Cpu, Document, Files, QuestionFilled } from '@element-plus/icons-vue';
import farmProcessUtils from '@/hook/farmProcessUtils';
import farmConfig from '@/hook/farmConfig';
import base_chart from '@/views/chart/base_chart.vue';
import { donutOption } from '@/views/chart/utils/chart_options';
import type { DistItemDto } from '@/views/chart/utils/chart_options';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const loadingFlag = ref(false);//加载中遮罩
// 定义远程进度流
let eventSource: EventSource | null;
const processState = reactive({
  isShow: false,
  percent: 1,
  msg: ''
});

interface EngineInfo { name: string; version?: string; health?: string }
interface ModelCount { key: string; name: string; count: number }
interface IndexCard {
  title: string;
  path: string;
  size: number;
  exists: boolean;
  sizeBytes: number;
  deletedDocs: number;
  segmentCount: number;
}
/** ES 客户端可用性快照（对应后端 EsBackendStatus）。Lucene 模式此字段不存在。 */
interface EsAvailability {
  status: 'AVAILABLE' | 'UNAVAILABLE' | 'UNSUPPORTED';
  message?: string;
  target?: string;
  available: boolean;
}
const indexs = reactive({} as {
  engine?: 'lucene' | 'es',
  engineInfo?: EngineInfo,
  vectorDims?: number,
  models?: ModelCount[],
  ragModels?: ModelCount[],
  esAvailable?: EsAvailability,
  text: IndexCard,
  rag: IndexCard
});

/** 「重新连接」按钮的 loading 态：防止用户在 reload 进行中重复点击。 */
const esReloading = ref(false);

/** 「重新加载索引目录」按钮的 loading 态（Lucene 模式专用）。 */
const luceneReloading = ref(false);

/** 引擎显示信息 */
const engineLabel = computed(() => {
  if (indexs.engine === 'es') {
    return { desc: '外置 ES 集群，支持向量混合检索' };
  }
  return { desc: '进程内置索引目录' };
});

/** banner 标题：名称 + 版本 */
const engineTitle = computed(() => {
  const info = indexs.engineInfo;
  const name = info?.name || (indexs.engine === 'es' ? 'Elasticsearch' : 'Lucene');
  return info?.version ? `${name} ${info.version}` : name;
});

/** 向量维度展示（未知显示「—」） */
const vectorDimsText = computed(() => {
  const v = indexs.vectorDims;
  return v === undefined || v === null || v <= 0 ? '—' : `${v} 维`;
});

/** 主索引环形图数据 */
const mainDonutData = computed<DistItemDto[]>(() =>
  (indexs.models || []).map((m) => ({ key: m.key, name: m.name, value: m.count }))
);

/** RAG 环形图数据 */
const ragDonutData = computed<DistItemDto[]>(() =>
  (indexs.ragModels || []).map((m) => ({ key: m.key, name: m.name, value: m.count }))
);

/** 集群健康文字 */
const healthText = (health?: string) => {
  switch (health) {
    case 'GREEN': return '正常';
    case 'YELLOW': return '告警';
    case 'RED': return '异常';
    default: return '未知';
  }
};
const healthClass = (health?: string) => `h-${(health || 'unknown').toLowerCase()}`;

/** 索引健康状态：未创建 / 空索引 / 正常 */
const healthOf = (card?: IndexCard) => {
  if (!card || !card.exists) {
    return { text: '未创建', type: 'danger' as const };
  }
  if (card.size <= 0) {
    return { text: '空索引', type: 'warning' as const };
  }
  return { text: '正常', type: 'success' as const };
};

/** 段数量未知显示「—」 */
const segText = (seg?: number) => (seg === undefined || seg === null || seg < 0 ? '—' : seg);

/** 已删除文档数未知（-1，索引不存在）显示「—」 */
const delText = (del?: number) => (del === undefined || del === null || del < 0 ? '—' : del);

/** 字节数人类可读格式化；未知(-1)显示“—” */
const formatBytes = (bytes?: number) => {
  if (bytes === undefined || bytes === null || bytes < 0) return '—';
  if (bytes === 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(bytes) / Math.log(1024));
  return `${(bytes / Math.pow(1024, i)).toFixed(i === 0 ? 0 : 1)} ${units[i]}`;
};

const showColumn = reactive({
  knowtypes: false,
});

/**
 * 加载索引信息
 */
const loadLuceneInfo = () => {
  farm2Request.submit('api/lucene/info', RequestTypeEnum.post, loadingFlag)
    .then((response: DataResponse) => {
      Object.assign(indexs, (response.data as {
        engine?: 'lucene' | 'es',
        engineInfo?: EngineInfo,
        vectorDims?: number,
        models?: ModelCount[],
        ragModels?: ModelCount[],
        esAvailable?: EsAvailability,
        text: IndexCard,
        rag: IndexCard
      }))
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
}

/**
 * 重新连接 ES：调 /api/lucene/es/reload 重建客户端。
 * 成功后立即刷新 info（拿到最新 availability）；失败时弹错并刷新（availability 标红）。
 * loading 期间禁用按钮避免重复点击。
 */
const esReload = () => {
  if (esReloading.value) return;
  esReloading.value = true;
  farm2Request.submit('api/lucene/es/reload', RequestTypeEnum.post)
    .then((_response: DataResponse) => {
      notice.bySuccess('ES 重新连接成功');
      loadLuceneInfo();
    }).catch((msg: string) => {
      notice.byError(msg || 'ES 重新连接失败');
      // 即使失败也刷新一次，确保徽章显示最新标红状态（而不是停留在旧值）
      loadLuceneInfo();
    }).finally(() => {
      esReloading.value = false;
    });
}

/**
 * 重新加载 Lucene 索引目录：调 /api/lucene/reload 重建 LuceneIndexAccess。
 * 与 esReload 行为对称：成功后立即刷新 info（health 从 RED 变 GREEN，按钮自动消失）；
 * 失败时弹错（message 含失败原因）并刷新（旧 access 仍可用，状态保持 RED）。
 */
const luceneReload = () => {
  if (luceneReloading.value) return;
  luceneReloading.value = true;
  farm2Request.submit('api/lucene/reload', RequestTypeEnum.post)
    .then((_response: DataResponse) => {
      notice.bySuccess('索引目录已重新加载');
      loadLuceneInfo();
    }).catch((msg: string) => {
      notice.byError(msg || '重新加载索引目录失败');
      // 失败也刷新一次，确保状态显示最新值
      loadLuceneInfo();
    }).finally(() => {
      luceneReloading.value = false;
    });
}


const reLoad = () => {
  loadLuceneInfo();
}

loadLuceneInfo();
/**
 * 删除索引
 * @param delkey
 */
const delAllIndex = (delkey: string) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/lucene/del', RequestTypeEnum.post, loadingFlag, { key: delkey })
        .then(() => {
          loadLuceneInfo();
        }).catch((msg: string) => {
          notice.byError(msg);
        });
    }).catch(() => { });
}


const reIndexByRag = () => {
  ElMessageBox.confirm('确认重建rag索引?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/aiflowchunkinfo/reRagIndex', RequestTypeEnum.post, loadingFlag)
        .then(() => {
          eventSource = farmProcessUtils.processHandle("reRagIndex", 'CONVERT_INDEX', (msg: string, percent: number) => {
            Object.assign(processState, { isShow: true, 'msg': msg, 'percent': percent })
            if (processState.percent >= 100) {
              notice.bySuccess(processState.msg);
              loadLuceneInfo();
              Object.assign(processState, { isShow: false, 'msg': '', 'percent': 0 })
            }
          });
        }).catch((msg: string) => {
          notice.byError(msg);
        });
    }).catch(() => { });
}

/**
 * 重建索引
 * @param delkey
 */
const reIndex = (reIndexkey: string) => {
  ElMessageBox.confirm('确认重建索引?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/lucene/index', RequestTypeEnum.post, loadingFlag, { key: reIndexkey })
        .then(() => {
          eventSource = farmProcessUtils.processHandle(reIndexkey, 'CONVERT_INDEX', (msg: string, percent: number) => {
            Object.assign(processState, { isShow: true, 'msg': msg, 'percent': percent })
            if (processState.percent >= 100) {
              notice.bySuccess(processState.msg);
              loadLuceneInfo();
              Object.assign(processState, { isShow: false, 'msg': '', 'percent': 0 })
            }
          });
        }).catch((msg: string) => {
          notice.byError(msg);
        });
    }).catch(() => { });
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/** ES 模式下 5s 轮询 info，让用户看到"刚刚不可用现在好了"的状态变化；Lucene 不轮询（本地文件无意义）。 */
let pollTimer: ReturnType<typeof setInterval> | null = null;

const startEsPolling = () => {
  if (pollTimer) return;
  pollTimer = setInterval(() => {
    // 轮询期间不闪 loading 遮罩（loadingFlag=true 会让整页转圈，体验差）
    farm2Request.submit('api/lucene/info', RequestTypeEnum.post)
      .then((response: DataResponse) => {
        Object.assign(indexs, (response.data as {
          engine?: 'lucene' | 'es',
          engineInfo?: EngineInfo,
          vectorDims?: number,
          models?: ModelCount[],
          ragModels?: ModelCount[],
          esAvailable?: EsAvailability,
          text: IndexCard,
          rag: IndexCard
        }))
      }).catch(() => {
        // 轮询失败静默：避免连续弹错干扰用户；用户主动点"刷新"会展示真实错误
      });
  }, 5000);
};

const stopEsPolling = () => {
  if (pollTimer) {
    clearInterval(pollTimer);
    pollTimer = null;
  }
};

onMounted(() => {
  farmConfig.loadPara('farm2.config.column.head.show.know', (val) => {
    showColumn.knowtypes = val as boolean;
  })
  // 启动 5s 轮询 info：Lucene 模式后端 esAvailable=null，UI 不渲染但请求仍发；
  // ES 模式能让用户看到"刚刚不可用现在好了"的状态变化。请求很轻。
  startEsPolling();
});
onUnmounted(() => {
  if (eventSource) {
    eventSource.close();
  }
  stopEsPolling();
});
</script>
<style scoped>
.idx-main {
  padding: 20px;
  background: #f4f6f9;
}

/* 引擎 banner */
.engine-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 16px 20px;
  background: linear-gradient(135deg, #ffffff 0%, #f3f7ff 100%);
  border: 1px solid #e7ecf5;
  border-radius: 14px;
  box-shadow: 0 1px 3px rgba(16, 24, 40, 0.06);
}

.engine-banner__left {
  display: flex;
  align-items: center;
  gap: 14px;
}

.engine-banner__icon {
  font-size: 30px;
  color: #4379c6;
  background: #eaf1fc;
  padding: 10px;
  border-radius: 12px;
}

.engine-banner__title {
  font-size: 17px;
  font-weight: 700;
  color: #1f2a44;
  display: flex;
  align-items: center;
  gap: 10px;
}

.engine-banner__sub {
  margin-top: 4px;
  font-size: 12px;
  color: #7a869a;
}

.engine-banner__sub code {
  background: #eef2f8;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 11px;
  color: #4379c6;
}

.engine-banner__health {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
}

.engine-banner__health .dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}

/* 右侧 cluster：状态徽章 + 重新连接按钮 + 引擎 tag */
.engine-banner__right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

/* ES 连接状态徽章（available=绿，unavailable=红） */
.es-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  cursor: help;
  border: 1px solid;
}
.es-status .dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}
.es-status--available {
  color: #2e8b57;
  background: #e8f7f0;
  border-color: #b8e6cf;
}
.es-status--available .dot {
  background: #4fbe87;
  box-shadow: 0 0 0 3px rgba(79, 190, 135, 0.18);
}
.es-status--unavailable {
  color: #b53b3b;
  background: #fdecec;
  border-color: #f4b8b8;
}
.es-status--unavailable .dot {
  background: #ef6d59;
  box-shadow: 0 0 0 3px rgba(239, 109, 89, 0.18);
  animation: es-status-pulse 1.6s ease-in-out infinite;
}
/* 红点慢呼吸：让"不可用"状态更显眼，避免被忽略 */
@keyframes es-status-pulse {
  0%, 100% { box-shadow: 0 0 0 3px rgba(239, 109, 89, 0.18); }
  50%      { box-shadow: 0 0 0 6px rgba(239, 109, 89, 0.04); }
}

.h-green { color: #4fbe87; }
.h-green .dot { background: #4fbe87; box-shadow: 0 0 0 3px rgba(79, 190, 135, 0.18); }
.h-yellow { color: #e6a23c; }
.h-yellow .dot { background: #e6a23c; box-shadow: 0 0 0 3px rgba(230, 162, 60, 0.18); }
.h-red { color: #ef6d59; }
.h-red .dot { background: #ef6d59; box-shadow: 0 0 0 3px rgba(239, 109, 89, 0.18); }
.h-unknown { color: #9aa6b8; }
.h-unknown .dot { background: #9aa6b8; }

/* KPI 行 */
.kpi-row { margin-top: 16px; }
.card-row { margin-top: 16px; }

.kpi-card {
  --accent: #4379c6;
  position: relative;
  display: flex;
  align-items: center;
  gap: 14px;
  background: #fff;
  border: 1px solid #eef1f6;
  border-radius: 14px;
  padding: 18px 20px;
  box-shadow: 0 1px 3px rgba(16, 24, 40, 0.06);
  overflow: hidden;
  transition: box-shadow 0.2s, transform 0.2s;
}
.kpi-card::before {
  content: '';
  position: absolute;
  left: 0; top: 0; bottom: 0;
  width: 4px;
  background: var(--accent);
}
.kpi-card:hover {
  box-shadow: 0 6px 18px rgba(16, 24, 40, 0.10);
  transform: translateY(-2px);
}
.kpi-card__icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
  color: var(--accent);
  background: color-mix(in srgb, var(--accent) 12%, #fff);
  flex-shrink: 0;
}
.kpi-card__label {
  font-size: 13px;
  color: #7a869a;
}
.kpi-card__value {
  margin-top: 4px;
  font-size: 24px;
  font-weight: 700;
  color: #1f2a44;
  line-height: 1.1;
}
.kpi-card__unit {
  font-size: 13px;
  font-weight: 500;
  color: #7a869a;
  margin-left: 4px;
}

/* 索引卡 */
.idx-card {
  background: #fff;
  border: 1px solid #eef1f6;
  border-radius: 14px;
  padding: 20px 22px;
  box-shadow: 0 1px 3px rgba(16, 24, 40, 0.06);
  transition: box-shadow 0.2s, transform 0.2s;
}
.idx-card:hover {
  box-shadow: 0 6px 18px rgba(16, 24, 40, 0.10);
  transform: translateY(-2px);
}
.idx-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.idx-card__title {
  font-size: 15px;
  font-weight: 700;
  color: #1f2a44;
}
.idx-card__body {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-top: 18px;
}
.idx-card__num {
  font-size: 32px;
  font-weight: 700;
  color: #4379c6;
  line-height: 1;
}
.idx-card__unit {
  font-size: 14px;
  font-weight: 500;
  color: #7a869a;
  margin-left: 4px;
}
.idx-card__size {
  font-size: 13px;
  color: #7a869a;
}
.idx-card__meta {
  margin-top: 14px;
  font-size: 13px;
  color: #5b6678;
  display: flex;
  align-items: center;
  gap: 6px;
}
.idx-card__meta b { color: #1f2a44; font-weight: 600; }
.idx-card__meta .warn { color: #e6a23c; }
.idx-card__sep { color: #c4ccda; }
.meta-help {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  cursor: help;
  border-bottom: 1px dashed #c4ccda;
}
.meta-help__icon {
  font-size: 13px;
  color: #9aa6b8;
}
.idx-card__path {
  margin-top: 8px;
  font-size: 12px;
  color: #9aa6b8;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.idx-card__actions {
  margin-top: 18px;
  display: flex;
  gap: 8px;
}

/* 分布卡 */
.dist-row { margin-top: 16px; }
.dist-card {
  background: #fff;
  border: 1px solid #eef1f6;
  border-radius: 14px;
  box-shadow: 0 1px 3px rgba(16, 24, 40, 0.06);
  height: 100%;
}
.dist-card__head {
  padding: 16px 22px 0;
}
.dist-card__title {
  font-size: 15px;
  font-weight: 700;
  color: #1f2a44;
}
.dist-card__sub {
  margin-left: 10px;
  font-size: 12px;
  color: #9aa6b8;
}
.dist-card__body {
  height: 280px;
  padding: 8px 16px 16px;
}
.dist-card__body :deep(.dashboard-chart) {
  width: 100%;
  height: 100%;
}
</style>
