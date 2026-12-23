<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside width="424px" style="padding-left: 20px;">
          <div style="background-color: #ffffff;height: calc(100% - 60px);margin-top: 0px;margin-right: 20px;border-radius: 10px;padding: 20px;">
            <div class="aside-head">
              <h2 style="margin: 0;">应用程序接口说明</h2>
              <el-button type="primary" round size="small" :icon="Download" @click="downloadAllMarkdown">
                下载全部说明（.md）
              </el-button>
            </div>
            <el-tree style="max-width: 600px" :data="treeData" :props="defaultProps" @node-click="handleNodeClick">
              <template #default="{ node, data }">
                <div class="custom-tree-node">
                  <span style="margin-right: 10px; color: chocolate; font-weight: 700;">{{ data.no }}</span>
                  <span>{{ node.label }}</span>
                  <el-tag v-if="data.paid" type="danger" size="small"
                    style="">授权版</el-tag>
                </div>
              </template>
            </el-tree>
          </div>
        </el-aside>
        <el-container>
          <el-main>
            <!--Markdown 单一事实源：docs/*.md 同时驱动页面渲染与全量下载-->
            <ApiHelpMarkdown v-if="currentDoc" :key="ckey" :content="currentDoc" />
          </el-main>
        </el-container>
      </el-container>
    </el-main>
  </el-container>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import { ref, computed, watch } from 'vue';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { Download } from '@element-plus/icons-vue';
import ApiHelpMarkdown from './components/ApiHelpMarkdown.vue';
import notice from '@/components/msg/FarmNotice';

interface Tree {
  label: string,
  key: string,
  no: string,
  paid?: boolean,
  // 若设置，则该分组仅在对应栏目开关启用时显示（取值为 farm2.config.column.head.show.xxx 的末段）
  column?: string,
  // 若设置，节点右侧显示该系统参数的实时启停状态（farm2.config.openapi.xxx.able）
  switchKey?: string,
  children?: Tree[]
}
const ckey = ref('get_token');
const handleNodeClick = (data: Tree) => {
  ckey.value = data.key;
}

// 接口按"业务模块 + 用户实际调用先后顺序"组织：
// 1) 接入准备（鉴权、免密）→ 2) 组织与用户同步（主数据）→ 3) 分类与标签（查询与管理）
// → 4) 知识查询与检索（读）→ 5) 知识上传（写）→ 6) 附件 → 7) 用户消息 → 8) 绩效数据
const data: Tree[] = [
  {
    label: '接入指南与全局约定',
    key: 'global_conventions',
    no: '0',
    children: [
      {
        label: '接入指南与全局约定（base URL/信封/分页/时间/限流）',
        no: '0.1',
        key: 'global_conventions',
      }
    ],
  },
  {
    label: '接入准备（鉴权与免密）',
    key: 'get_token',
    no: '1',
    children: [
      {
        label: '获取接口访问令牌（Access Token）',
        no: '1.1',
        key: 'get_token',
      },
      {
        label: '获取临时登录票据（SSO Ticket）',
        no: '1.2',
        key: 'get_sso_ticket',
      }
    ],
  },
  {
    label: '组织与用户同步',
    key: 'sycn_org',
    no: '2',
    children: [
      {
        label: '全量同步机构（org/sync）',
        no: '2.1',
        key: 'sycn_org',
      },
      {
        label: '全量同步用户（user/sync）',
        no: '2.2',
        key: 'sycn_user',
      },
      {
        label: '同步单个用户（user/update）',
        no: '2.3',
        key: 'update_user',
      },
      {
        label: '删除单个用户（user/del）',
        no: '2.4',
        key: 'del_user',
      },
      {
        label: '机构 code→ID 查询（org/query）',
        no: '2.5',
        key: 'org_query',
      }
    ],
  },
  {
    label: '分类与标签（查询与管理）',
    key: 'type_query',
    no: '3',
    column: 'know',
    children: [
      {
        label: '知识分类查询（type/query）',
        no: '3.1',
        key: 'type_query',
      },
      {
        label: '系统标签查询（tag/query）',
        no: '3.2',
        key: 'tag_query',
      },
      {
        label: '知识分类管理（type 增删改/建树）',
        no: '3.3',
        key: 'type_manage',
        switchKey: 'farm2.config.openapi.type.able',
      },
      {
        label: '标签类别管理（category 增删改查）',
        no: '3.4',
        key: 'category_manage',
        switchKey: 'farm2.config.openapi.tag.able',
      },
      {
        label: '标签管理（tag 增删改/批量/绑类别）',
        no: '3.5',
        key: 'tag_manage',
        switchKey: 'farm2.config.openapi.tag.able',
      }
    ],
  },
  {
    label: '知识查询与检索',
    key: 'know_search',
    no: '4',
    column: 'know',
    children: [
      {
        label: '全文检索知识列表（know/query/search）',
        no: '4.1',
        key: 'know_search',
      },
      {
        label: '分类知识查询列表（know/query/typeknows）',
        no: '4.2',
        key: 'know_typeknows',
      },
      {
        label: '知识详情列表（know/query/details）',
        no: '4.3',
        key: 'know_details',
      },
    ],
  },
  {
    label: '知识上传',
    key: 'know_create',
    no: '5',
    column: 'know',
    paid: true,
    children: [
      {
        label: '知识创建/更新上传（know/upload）',
        no: '5.1',
        key: 'know_create',
        paid: true,
      }
    ],
  },
  {
    label: '附件管理',
    key: 'file_download',
    no: '6',
    children: [
      {
        label: '附件下载（file/download/{fileId}）',
        no: '6.1',
        key: 'file_download',
      },
      {
        label: '附件上传（file/upload）',
        no: '6.2',
        key: 'file_upload',
        paid: true,
      }
    ],
  },
  {
    label: '用户消息',
    key: 'msg_query',
    no: '7',
    children: [
      {
        label: '消息查询（msg/query）',
        no: '7.1',
        key: 'msg_query',
      }
    ],
  },
  {
    label: '绩效数据',
    key: 'perf_push',
    no: '8',
    children: [
      {
        label: '绩效数据推送（perf/values/push）',
        no: '8.1',
        key: 'perf_push',
      },
      {
        label: '绩效数据查询（perf/values/query）',
        no: '8.2',
        key: 'perf_query',
      },
      {
        label: '考核方案包校验（perf/package/validate）',
        no: '8.3',
        key: 'perf_package_validate',
      },
      {
        label: '数据注册行查询（perf/registers/query）',
        no: '8.4',
        key: 'perf_register_query',
      }
    ],
  },
]

const defaultProps = {
  children: 'children',
  label: 'label',
}

// 栏目开关：与导航栏 web_head_column.vue 使用同一套系统参数。
// 某接口分组依赖某栏目时，该栏目关闭则隐藏分组（如任务栏目关闭则不显示项目/任务导入接口）。
const sysConfig = useSystemConfigStore();
const columnEnabled = (col?: string): boolean => {
  if (!col) return true;
  return sysConfig.isConfigTrue(`farm2.config.column.head.show.${col}`);
};
// 子节点可见性：带 switchKey 的写接口受对应系统参数控制（关闭则从导航隐藏），其余始终可见。
const childEnabled = (child: Tree): boolean => {
  if (!child.switchKey) return true;
  return sysConfig.isConfigTrue(child.switchKey);
};

// 按栏目开关过滤分组、按 openapi 开关过滤写接口子节点，并重新编号保持连续（过滤后不跳号）。
// 返回浅拷贝的节点数组（children 也为新数组），避免就地修改原 data 导致重复过滤。
const treeData = computed<Tree[]>(() => {
  const visible = data.filter(node => columnEnabled(node.column)).map(node => {
    const visibleChildren = (node.children ?? []).filter(childEnabled).map(c => ({ ...c }));
    return { ...node, children: visibleChildren };
  });
  visible.forEach((node, idx) => {
    node.no = String(idx + 1);
    node.children.forEach((child, ci) => {
      child.no = `${idx + 1}.${ci + 1}`;
    });
  });
  return visible;
});
// 收集所有可见节点 key（含子节点），供选中项失活时判定。
const visibleKeys = (list: Tree[]): Set<string> => {
  const keys = new Set<string>();
  list.forEach(n => {
    keys.add(n.key);
    n.children?.forEach(c => keys.add(c.key));
  });
  return keys;
};
// 若当前选中的节点（顶层或子项）因开关关闭而被隐藏，自动切到第一个可见节点，避免右侧空白。
watch(treeData, (list) => {
  if (list.length && !visibleKeys(list).has(ckey.value)) {
    const first = list[0];
    ckey.value = first.children?.length ? first.children[0].key : first.key;
  }
}, { immediate: true });

/*---------------- Markdown 单一事实源：构建期打包，运行时零请求 ----------------*/
// 文件名主干与树节点 key 一一对应（docs/get_token.md ↔ key=get_token）
const docModules = import.meta.glob('./docs/*.md', { query: '?raw', import: 'default', eager: true }) as
  Record<string, string>;
const docByKey = new Map<string, string>();
Object.entries(docModules).forEach(([path, content]) => {
  const stem = path.split('/').pop()?.replace(/\.md$/, '') ?? '';
  docByKey.set(stem, content);
});
const currentDoc = computed(() => docByKey.get(ckey.value) ?? '');

/**
 * 下载件剥离图片：图片都是系统内相对路径（/images/apihelp/...），脱离部署后必然裂图，
 * 导出 MD 时移除图片语法；连带清理只剩标题的空章节（如「认证示例」），最后压缩多余空行。
 * 仅作用于下载拼接，页面渲染与 docs 源文件不受影响。
 */
const stripImagesForDownload = (md: string): string => {
  let text = md.replace(/^[ \t]*!\[[^\]]*\]\([^)]*\)[ \t]*\r?\n?/gm, '');
  //循环清理：二级/三级标题后除空白外无任何正文（直接遇到下一标题、分隔线或文末）即为空章节
  let previous: string;
  do {
    previous = text;
    text = text.replace(/^#{2,3}[^\n]+\n+(?=#{1,3} |---|$)/gm, '');
  } while (text !== previous);
  return text.replace(/\n{3,}/g, '\n\n').trim();
};

/**
 * 下载当前部署可见的全部接口说明为单个 Markdown（尊重栏目/openapi 开关，与左侧树一致）。
 * 封面+目录+各篇正文拼接，UTF-8 BOM 便于 Windows 记事本识别中文。
 */
const downloadAllMarkdown = () => {
  const sections: { no: string; title: string; body: string }[] = [];
  treeData.value.forEach((group) => {
    (group.children ?? []).forEach((child) => {
      const body = docByKey.get(child.key);
      if (body) {
        sections.push({ no: child.no, title: child.label, body: stripImagesForDownload(body) });
      }
    });
  });
  if (!sections.length) {
    notice.byError('当前没有可导出的接口说明');
    return;
  }
  const today = new Date();
  const ymd = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;
  const lines: string[] = [];
  lines.push('# SPL 开放接口说明（API 集成手册）', '');
  lines.push(`> 导出日期：${ymd}　共 ${sections.length} 篇；内容与系统「接口说明」页当前可见节点一致。`, '');
  lines.push('> 说明：① 文中 `http://your-api.com` 为占位地址，实际 base URL 与门户地址由部署实施方提供；');
  lines.push('> ② 分类/标签管理类写接口受系统开关控制，开关关闭时不在本导出件中；');
  lines.push('> ③ 本导出件已移除系统内示意图（页面版「接口说明」仍可查看图片），关键流程均有文字说明。', '');
  lines.push('## 目录', '');
  sections.forEach((s) => lines.push(`${s.no} ${s.title}`));
  lines.push('', '---', '');
  sections.forEach((s, idx) => {
    lines.push(s.body.trim());
    if (idx < sections.length - 1) {
      lines.push('', '---', '');
    }
  });
  const blob = new Blob(['﻿' + lines.join('\n')], { type: 'text/markdown;charset=utf-8' });
  const link = document.createElement('a');
  const href = window.URL.createObjectURL(blob);
  link.href = href;
  link.setAttribute('download', `SPL开放接口说明-${ymd}.md`);
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  window.URL.revokeObjectURL(href);
};
</script>
<style scoped>
.aside-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin: 0 0 16px 20px;
}
.aside-head h2 {
  font-size: 18px;
  white-space: nowrap;
}
</style>
