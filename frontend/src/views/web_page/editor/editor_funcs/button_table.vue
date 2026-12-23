<template>
  <el-dropdown>
    <el-button title="插入表格" type="info" @click="setPublicShortButtons();" plain icon="Grid"></el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item v-for="button, index in buttons" :key="index" :icon="button.icon" @click="() => {
          setPublicShortButtons();
          if (button.func) {
            button.func();
          }
        }">{{
          button.title
        }}</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
  <!-- 新增：设置列宽对话框 -->
  <el-dialog v-model="widthDialogVisible" title="设置表格列宽" width="280px" :close-on-click-modal="false" destroy-on-close
    @keyup.enter.prevent>
    <el-form :model="widthForm" size="default" @submit.prevent>
      <el-form-item label="列宽度 (px)">
        <el-input-number v-model="widthForm.width" :min="10" :max="1000" :step="10" controls-position="right"
          style="width: 100%" placeholder="请输入像素值" @keyup.enter="confirmSetWidth">
          <template #suffix>
            <span style="color: #909399; margin-left: 8px;">px</span>
          </template>
        </el-input-number>
      </el-form-item>
    </el-form>
    <div style="margin-bottom: 8px;">
      <el-text class="mx-1" type="primary"><b>使用说明：</b></el-text><br />
      <el-text class="mx-1" style="font-size: 13px;">1. 拖动鼠标选中整列单元格（至少 2 个）</el-text><br />
      <el-text class="mx-1" style="font-size: 13px;">2. 点击"确定"按钮应用宽度</el-text>
    </div>
    <template #footer>
      <div style="display: flex; justify-content: space-between;">
        <el-button @click="widthDialogVisible = false" size="small" style="height: 30px;">取消</el-button>
        <el-button type="primary" @click="confirmSetWidth" size="small" style="height: 30px;">确定</el-button>
      </div>
    </template>
  </el-dialog>
  <!-- 新增：设置表格宽度对话框 -->
  <el-dialog v-model="tableWidthDialogVisible" title="设置表格宽度" width="300px" destroy-on-close
    @keyup.enter.prevent>
    <el-form :model="tableWidthForm" size="default" @submit.prevent>
      <el-form-item label="">
        <div style="display: flex; align-items: center; gap: 8px;">
          <el-input-number v-model="tableWidthForm.width" :min="tableWidthForm.unit === '%' ? 10 : 100"
            :max="tableWidthForm.unit === '%' ? 100 : 2000" :step="tableWidthForm.unit === '%' ? 5 : 50"
            controls-position="right" placeholder="请输入数值" style="flex: 1;width: 160px;"
            @keyup.enter="confirmSetTableWidth" />
          <el-select v-model="tableWidthForm.unit" placeholder="选择单位" style="width: 60px;">
            <el-option label="px" value="px" />
            <el-option label="%" value="%" />
          </el-select>
        </div>
      </el-form-item>
    </el-form>
    <div style="text-align: left;margin-bottom: 8px;">
      <el-text class="mx-1" type="primary"><b>使用说明：</b></el-text><br />
      <el-text class="mx-1" style="font-size: 13px;">1. 将光标置于表格任意位置</el-text><br />
      <el-text class="mx-1" style="font-size: 13px;">2. 输入表格总宽度（像素或百分比）</el-text><br />
      <el-text class="mx-1" style="font-size: 13px;">3. 点击"确定"按钮应用</el-text>
    </div>
    <template #footer>
      <div style="display: flex; justify-content: space-between;">
        <el-button @click="tableWidthDialogVisible = false" size="small" style="height: 30px;">取消</el-button>
        <el-button type="primary" @click="confirmSetTableWidth" size="small" style="height: 30px;">确定</el-button>
      </div>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import { Editor } from "@tiptap/vue-3";
import type { ShortButton } from "../../know/types/shortButton";
import { reactive, ref } from "vue";
import { ElMessage } from "element-plus";
const widthDialogVisible = ref(false);
const widthForm = reactive({
  width: null as number | null // 默认值
});
const tableWidthDialogVisible = ref(false);
const tableWidthForm = reactive({
  width: null as number | null, // 默认值
  unit: 'px' as 'px' | '%' // 默认单位：px 或 %
});
const props = defineProps({
  editor: {
    type: Editor,
    required: true,
  },
  setShortButtons: {
    type: Function,
    required: false
  }
});
const buttons: Array<ShortButton> = reactive([{
  title: '插入表格',
  func: () => {
    props.editor!.chain().focus()
      .insertContent('<p>&nbsp;</p>') // 插入前面的空行
      .insertTable({ rows: 3, cols: 3, withHeaderRow: true })
      .run();
  }, icon: 'Plus'
}
  , {
  title: '删除表格',
  func: () => {
    props.editor!.chain().focus().deleteTable().run();
  }, icon: 'Minus'
},
{
  title: '设置列宽',
  func: () => {
    const { state } = props.editor!;
    const { selection } = state;

    // 检查是否有选区
    if (selection.from === selection.to) {
      ElMessage.warning('请先拖动鼠标选中整列单元格（至少 2 个），然后再点击"设置列宽"。');
      return;
    }

    // 尝试获取第一个选中单元格的宽度作为回显值
    let columnWidth: number | null = null;

    try {
      // 如果是单元格选区，遍历并获取第一个有宽度的单元格
      if ('forEachCell' in selection) {
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        (selection as any).forEachCell((node: any) => {
          // 只取第一个有宽度的单元格
          if (columnWidth === null && node.attrs) {
            // 优先从 colwidth 获取（拖拽与新版表单设置统一写入此处）
            if (node.attrs.colwidth && Array.isArray(node.attrs.colwidth)) {
              const cw = node.attrs.colwidth.find((v: unknown) => typeof v === 'number' && v > 0);
              if (typeof cw === 'number') {
                columnWidth = cw;
              }
            }
            // 兑底：兼容旧数据中的 width 属性（字符串如 "800px" 或数字）
            if (columnWidth === null && node.attrs.width) {
              const width = node.attrs.width;
              if (typeof width === 'string') {
                const match = width.match(/^([\d.]+)/);
                if (match) {
                  columnWidth = parseFloat(match[1]);
                }
              } else if (typeof width === 'number') {
                columnWidth = width;
              }
            }
          }
        });
      }
    } catch (e) {
      console.warn('获取列宽失败', e);
    }

    // 填充表单
    widthForm.width = columnWidth;
    widthDialogVisible.value = true;
  }, icon: 'Crop'
}, {
  title: '设置表宽',
  func: () => {
    const { state } = props.editor!;
    const { selection } = state;
    const { $from } = selection;

    // 检查是否在表格内
    let isInTable = false;
    let tableNode = null;
    let depth = $from.depth;
    while (depth >= 0) {
      const node = $from.node(depth);
      if (node.type.name === 'table') {
        isInTable = true;
        tableNode = node;
        break;
      }
      depth--;
    }

    if (!isInTable || !tableNode) {
      ElMessage.warning('请先将光标置于表格内，然后再点击"设置表宽"。');
      return;
    }

    // 回显当前表格宽度
    const currentWidth = tableNode.attrs.width;
    if (currentWidth) {
      // 解析宽度和单位
      const match = currentWidth.match(/^([\d.]+)(px|%)$/i);
      if (match) {
        tableWidthForm.width = parseFloat(match[1]);
        tableWidthForm.unit = match[2].toLowerCase() as 'px' | '%';
      } else {
        // 如果没有匹配到，使用默认值
        tableWidthForm.width = null;
        tableWidthForm.unit = 'px';
      }
    } else {
      tableWidthForm.width = null;
      tableWidthForm.unit = 'px';
    }

    tableWidthDialogVisible.value = true;
  }, icon: 'FullScreen'
}, {
  title: '插入列',
  func: () => {
    props.editor!.chain().focus().addColumnBefore().run()
  }, icon: 'Plus'
}, {
  title: '添加列',
  func: () => {
    props.editor!.chain().focus().addColumnAfter().run()
  }, icon: 'Plus'
}, {
  title: '删除列',
  func: () => {
    props.editor!.chain().focus().deleteColumn().run()
  }, icon: 'Minus'
}, {
  title: '插入行',
  func: () => {
    props.editor!.chain().focus().addRowBefore().run()
  }, icon: 'Plus'
}, {
  title: '添加行',
  func: () => {
    props.editor!.chain().focus().addRowAfter().run()
  }, icon: 'Plus'
}, {
  title: '删除行',
  func: () => {
    props.editor!.chain().focus().deleteRow().run()
  }, icon: 'Minus'
}, {
  title: '合并|取消',
  func: () => {
    props.editor!.chain().focus().mergeOrSplit().run()
  }, icon: 'Menu'
}, {
  title: '切换标题',
  func: () => {
    // 原来   props.editor!.chain().focus().toggleHeaderCell().run()
    props.editor!.chain().focus().toggleHeaderCell().setCellBackgroundColor(null).run()
  }, icon: 'Menu'
}
  // , {
  // title: '清除背景',
  // func: () => props.editor.chain().focus().setCellBackgroundColor(null).run(),
  // icon: 'Close',
  //}
  //, {
  // title: '背景黄',
  // func: () => props.editor.chain().focus().setCellBackgroundColor('#fff7e6').run(),
  // icon: 'Brush',
  //}
  , {
  title: '水平居左',
  func: () => smartSetTextAlign('left'),
  icon: 'ArrowLeft',
}, {
  title: '水平居中',
  func: () => smartSetTextAlign('center'),
  icon: 'Minus',
}, {
  title: '水平居右',
  func: () => smartSetTextAlign('right'),
  icon: 'ArrowRight',
},
// 垂直对齐功能
{
  title: '垂直居上',
  func: () => smartSetVerticalAlign('top'),
  icon: 'SortUp'
}, {
  title: '垂直居中',
  func: () => smartSetVerticalAlign('middle'),
  icon: 'Minus'
}, {
  title: '垂直居下',
  func: () => smartSetVerticalAlign('bottom'),
  icon: 'SortDown'
}
]);
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>



/**
 * 确认设置宽度
 */
const confirmSetWidth = () => {
  if (!widthForm.width || widthForm.width < 10) {
    ElMessage.error('宽度必须在 10-1000 像素之间');
    return;
  }
  props.editor.chain().focus().setCellWidth(widthForm.width).run();
  widthDialogVisible.value = false;
  ElMessage.success(`已将选中列的宽度设置为 ${widthForm.width}px`);
};

/**
 * 确认设置表格宽度
 */
const confirmSetTableWidth = () => {
  if (!tableWidthForm.width || tableWidthForm.width < 1) {
    ElMessage.error('请输入有效的宽度值');
    return;
  }

  // 验证范围
  const minVal = tableWidthForm.unit === '%' ? 10 : 100;
  const maxVal = tableWidthForm.unit === '%' ? 100 : 2000;

  if (tableWidthForm.width < minVal || tableWidthForm.width > maxVal) {
    ElMessage.error(`宽度必须在 ${minVal}-${maxVal} ${tableWidthForm.unit} 之间`);
    return;
  }

  // 组合宽度和单位
  const widthValue = `${tableWidthForm.width}${tableWidthForm.unit}`;
  props.editor.chain().focus().setTableWidth(widthValue).run();
  tableWidthDialogVisible.value = false;
  ElMessage.success(`已将表格宽度设置为 ${widthValue}`);
};


/**
 * 设置快捷菜单（如果有得话）
 */
const setPublicShortButtons = () => {
  if (props.setShortButtons) {
    props.setShortButtons(buttons.filter(node => !['插入表格', '删除表格'].includes(node.title!)))
  }
}



//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

// 定义一个方法(name: string, attr: object)
const chooseHandle = () => {
  setPublicShortButtons();
};

// 智能水平对齐函数 - 支持点击和选中两种场景
const smartSetTextAlign = (align: 'left' | 'center' | 'right') => {
  const editor = props.editor!;
  editor.chain().focus().run(); // 确保编辑器聚焦

  const { state } = editor;
  const { selection } = state;

  // 检查当前是否在表格内
  if (!editor.isActive('table')) {
    ElMessage.warning('请先将光标置于表格内');
    return;
  }

  // 场景1: 有选区（拖拽选择了多个单元格）
  if (selection.from !== selection.to) {
    // 直接应用到选区
    editor.chain().focus().setCellTextAlign(align).run();
    ElMessage.success(`已将选中单元格水平对齐设置为${getAlignText(align)}`);
    return;
  }

  // 场景2: 无选区（只是点击了单元格）
  // 需要找到当前光标所在的单元格并应用格式
  const { $from } = selection;

  // 向上查找 tableCell 或 tableHeader 节点
  let depth = $from.depth;
  let cellNode = null;
  let cellPos = -1;

  while (depth >= 0) {
    const node = $from.node(depth);
    if (node.type.name === 'tableCell' || node.type.name === 'tableHeader') {
      cellNode = node;
      cellPos = $from.before(depth); // 获取节点开始位置
      break;
    }
    depth--;
  }

  if (!cellNode || cellPos === -1) {
    ElMessage.warning('无法确定当前单元格位置');
    return;
  }

  // 使用 transaction 手动更新单个单元格
  const { tr } = state;
  const newAttrs = {
    ...cellNode.attrs,
    textAlign: align
  };

  // 创建新的 transaction 并应用
  const newTr = tr.setNodeMarkup(cellPos, undefined, newAttrs);

  // 分发 transaction
  editor.view.dispatch(newTr);
  ElMessage.success(`已将当前单元格水平对齐设置为${getAlignText(align)}`);
};

// 获取对齐方式的中文描述
const getAlignText = (align: string) => {
  const map: Record<string, string> = {
    'left': '左对齐',
    'center': '居中',
    'right': '右对齐'
  };
  return map[align] || align;
};

// 智能垂直对齐函数 - 支持点击和选中两种场景
const smartSetVerticalAlign = (align: 'top' | 'middle' | 'bottom') => {
  const editor = props.editor!;
  editor.chain().focus().run(); // 确保编辑器聚焦

  const { state } = editor;
  const { selection } = state;

  // 检查当前是否在表格内
  if (!editor.isActive('table')) {
    ElMessage.warning('请先将光标置于表格内');
    return;
  }

  // 场景1: 有选区（拖拽选择了多个单元格）
  if (selection.from !== selection.to) {
    // 直接应用到选区
    editor.chain().focus().setCellVerticalAlign(align).run();
    ElMessage.success(`已将选中单元格垂直对齐设置为${getVerticalAlignText(align)}`);
    return;
  }

  // 场景2: 无选区（只是点击了单元格）
  const { $from } = selection;

  // 向上查找 tableCell 或 tableHeader 节点
  let depth = $from.depth;
  let cellNode = null;
  let cellPos = -1;

  while (depth >= 0) {
    const node = $from.node(depth);
    if (node.type.name === 'tableCell' || node.type.name === 'tableHeader') {
      cellNode = node;
      cellPos = $from.before(depth);
      break;
    }
    depth--;
  }

  if (!cellNode || cellPos === -1) {
    ElMessage.warning('无法确定当前单元格位置');
    return;
  }

  // 使用 transaction 手动更新单个单元格
  const { tr } = state;
  const newAttrs = {
    ...cellNode.attrs,
    verticalAlign: align
  };

  const newTr = tr.setNodeMarkup(cellPos, undefined, newAttrs);
  editor.view.dispatch(newTr);
  ElMessage.success(`已将当前单元格垂直对齐设置为${getVerticalAlignText(align)}`);
};

// 获取垂直对齐方式的中文描述
const getVerticalAlignText = (align: string) => {
  const map: Record<string, string> = {
    'top': '顶部对齐',
    'middle': '居中对齐',
    'bottom': '底部对齐'
  };
  return map[align] || align;
};

// 暴露方法给父组件
defineExpose({
  chooseHandle,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
}

.editor-button-bar .el-dropdown {
  border: 0px solid #f4f4f5;
}
</style>
