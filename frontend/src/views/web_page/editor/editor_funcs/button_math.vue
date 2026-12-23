<template>
  <el-button :title="editor.isActive('math') ? '编辑公式' : '插入公式'" type="info" plain @click="onToolbarClick">
    <span>f(x)</span>
  </el-button>

  <!-- 公式插入/编辑弹窗 -->
  <el-dialog v-model="dialogVisible" :title="editingMath ? '编辑 LaTeX 公式' : '插入 LaTeX 公式'" width="900px"
    style="max-width: 90%;" @close="clearFormula" append-to-body>
    <div class="common-layout">
      <div class="math-editor-container">
        <!-- LaTeX 输入框 -->
        <el-input clearable v-model="inputFormula" :autosize="{ minRows: 2, maxRows: 4 }"
          placeholder="请输入 LaTeX 公式，例如：\frac{a}{b} 或 \sqrt{x^2 + y^2}" @input="debouncedPreview" />
        <div class="math-error">
          {{ previewError }}
        </div>
        <!-- 预览区域 -->
        <div class="math-preview-box">
          <div ref="previewRef" class="math-preview"></div>
        </div>
        <el-tabs v-model="activeName" style="margin-top: 20px;">
          <el-tab-pane label="常用公式" name="first"> <!-- 快捷模板按钮（分组展示） -->
            <div class="math-templates">
              <div v-for="group in templateGroups" :key="group.category" class="template-group">
                <div style="width: 90px;padding-left: 10px;"><span class="template-category">{{ group.category
                    }}:</span>
                </div>
                <div class="template-buttons">
                  <el-button v-for="tpl in group.items" :key="tpl.label" type="primary" plain round size="small"
                    @click="insertTemplate(tpl.code)">
                    {{ tpl.label }}
                  </el-button>
                </div>
              </div>
            </div>
          </el-tab-pane>
          <el-tab-pane label="历史公式" name="second">
            <div v-if="historyFormulas.length === 0" class="history-empty">
              <web_null_min tip="暂无历史公式"></web_null_min>
            </div>
            <div v-else class="history-list">
              <el-button v-for="(item, index) in historyFormulas" :key="index" type="primary" plain round size="small"
                @click="insertTemplate(item.code)">
                {{ item.label }}
              </el-button>
            </div>
          </el-tab-pane>
          <el-tab-pane label="自定义公式" name="mymath">
            <div style="margin-bottom: 12px;">
              <el-button type="primary" size="small" @click="openAddCustomDialog">
                + 新增自定义公式
              </el-button>
            </div>

            <div v-if="customFormulas.length === 0" class="history-empty">
              <web_null_min tip="暂无自定义公式"></web_null_min>
            </div>

            <div v-else class="custom-formula-list">
              <div v-for="item in customFormulas" :key="item.id" class="custom-formula-item">
                <el-button type="primary" plain round size="small" @click="insertTemplate(item.code)"
                  style="flex: 1; margin-right: 0px; text-align: left; justify-content: flex-start;">
                  {{ item.name }}
                </el-button>
                <el-button type="danger" size="small" circle @click="removeCustom(item.id)" style="flex-shrink: 0;">
                  ×
                </el-button>
              </div>
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
      <div style="text-align: center;">
        <el-button size="large" @click="dialogVisible = false" type="info">取消</el-button>
        <el-button size="large" type="primary" :disabled="!validFormula" @click="confirmInsert">
          {{ editingMath ? '保存修改' : '插入公式' }}
        </el-button>
      </div>
    </div>
    <!-- 新增自定义公式弹窗 -->
    <el-dialog v-model="addCustomDialogVisible" title="新增自定义公式" width="500px" append-to-body>
      <el-form :model="newCustom" label-width="60px">
        <el-form-item label="名称">
          <el-input v-model="newCustom.name" placeholder="例如：欧拉公式" clearable ref="nameInputRef"
            @keyup.enter="saveNewCustom" />
        </el-form-item>
        <el-form-item label="公式">
          <el-input v-model="newCustom.code" type="textarea" :autosize="{ minRows: 2, maxRows: 3 }" readonly
            style="background-color: #f5f7fa;" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addCustomDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveNewCustom">保存</el-button>
      </template>
    </el-dialog>
  </el-dialog>
</template>

<script setup lang="ts">
import { Editor } from '@tiptap/vue-3'
import { reactive, ref, nextTick, computed, onMounted } from 'vue'
import katex from 'katex'
import 'katex/dist/katex.min.css'
import { ElMessage } from 'element-plus'
import Web_null_min from '../../components/web_null_min.vue'
import { debounce } from 'lodash-es' // 或自行实现
import { onUnmounted } from 'vue'

const activeName = ref('first')
const props = defineProps({
  editor: {
    type: Editor,
    required: true
  },
  setShortButtons: {
    type: Function,
    required: false
  }
})

// 按钮定义（用于左侧快捷菜单）。选中公式后显示"编辑公式"
const buttons = reactive([
  {
    title: '编辑公式',
    func: () => onToolbarClick(),
    icon: 'Tickets'
  }
])
const nameInputRef = ref()
// 弹窗状态
const dialogVisible = ref(false)
const inputFormula = ref('')
const previewError = ref('')
const previewRef = ref<HTMLDivElement | null>(null)
// 是否处于"编辑已有公式"模式（false = 新增插入）
const editingMath = ref(false)

// 常用公式模板（带分类）
const templateGroups = [
  {
    category: '基础运算',
    items: [
      { label: '分数', code: '\\frac{a}{b}' },
      { label: '平方根', code: '\\sqrt{x}' },
      { label: 'n次根', code: '\\sqrt[n]{x}' },
      { label: '上标', code: 'x^{2}' },
      { label: '下标', code: 'x_{i}' },
      { label: '上下标', code: 'x_{i}^{2}' },
      { label: '绝对值', code: '|x|' }
    ]
  },
  {
    category: '微积分',
    items: [
      { label: '导数', code: '\\frac{dy}{dx}' },
      { label: '偏导', code: '\\frac{\\partial f}{\\partial x}' },
      { label: '二阶偏导', code: '\\frac{\\partial^2 f}{\\partial x^2}' },
      { label: '积分', code: '\\int_{0}^{\\infty} f(x) \\, dx' },
      { label: '二重积分', code: '\\iint_{D} f(x,y) \\, dx \\, dy' },
      { label: '极限', code: '\\lim_{x \\to \\infty} f(x)' },
      { label: '求和', code: '\\sum_{i=1}^{n} x_i' },
      { label: '连乘', code: '\\prod_{i=1}^{n} x_i' }
    ]
  },
  {
    category: '希腊字母',
    items: [
      { label: 'α', code: '\\alpha' },
      { label: 'β', code: '\\beta' },
      { label: 'γ', code: '\\gamma' },
      { label: 'δ', code: '\\delta' },
      { label: 'Δ', code: '\\Delta' },
      { label: 'θ', code: '\\theta' },
      { label: 'λ', code: '\\lambda' },
      { label: 'μ', code: '\\mu' },
      { label: 'π', code: '\\pi' },
      { label: 'σ', code: '\\sigma' },
      { label: 'φ', code: '\\phi' },
      { label: 'ω', code: '\\omega' }
    ]
  },
  {
    category: '矩阵向量',
    items: [
      { label: '行向量', code: '\\begin{bmatrix} x & y & z \\end{bmatrix}' },
      { label: '列向量', code: '\\begin{bmatrix} x \\\\ y \\\\ z \\end{bmatrix}' },
      { label: '2×2矩阵', code: '\\begin{bmatrix} a & b \\\\ c & d \\end{bmatrix}' },
      { label: '3×3矩阵', code: '\\begin{bmatrix} a & b & c \\\\ d & e & f \\\\ g & h & i \\end{bmatrix}' },
      { label: '行列式', code: '\\begin{vmatrix} a & b \\\\ c & d \\end{vmatrix}' }
    ]
  },
  {
    category: '集合逻辑',
    items: [
      { label: '属于', code: 'x \\in A' },
      { label: '不属于', code: 'x \\notin A' },
      { label: '子集', code: 'A \\subset B' },
      { label: '并集', code: 'A \\cup B' },
      { label: '交集', code: 'A \\cap B' },
      { label: '空集', code: '\\varnothing' },
      { label: '任意', code: '\\forall x' },
      { label: '存在', code: '\\exists x' }
    ]
  },
  {
    category: '函数符号',
    items: [
      { label: 'sin', code: '\\sin x' },
      { label: 'cos', code: '\\cos x' },
      { label: 'log', code: '\\log_{a} b' },
      { label: 'ln', code: '\\ln x' },
      { label: 'e^x', code: 'e^{x}' },
      { label: '范数', code: '\\| \\mathbf{x} \\|' },
      { label: '∞', code: '\\infty' },
      { label: '≈', code: 'a \\approx b' },
      { label: '≠', code: 'a \\neq b' },
      { label: '≥', code: 'a \\geq b' },
      { label: '≤', code: 'a \\leq b' },
      { label: '→', code: 'A \\rightarrow B' }
    ]
  }
]
//---------------------------自定义公式----------------------------------
// 自定义公式类型
interface CustomFormula {
  id: string
  name: string
  code: string
}

// 响应式自定义公式列表
const customFormulas = ref<CustomFormula[]>([])

// 最大自定义公式数量（可选）
const MAX_CUSTOM = 50

// 从 localStorage 加载自定义公式
const loadCustomFormulas = () => {
  const saved = localStorage.getItem('math-editor-custom-formulas')
  if (!saved) return

  try {
    const parsed = JSON.parse(saved)
    if (Array.isArray(parsed) && parsed.every(item => typeof item === 'object' && item.id && item.name && item.code)) {
      customFormulas.value = parsed
    } else {
      console.warn('Invalid custom formulas format, resetting.')
      localStorage.removeItem('math-editor-custom-formulas')
    }
  } catch (e) {
    console.error('Failed to parse custom formulas:', e)
    localStorage.removeItem('math-editor-custom-formulas')
  }
}

// 保存自定义公式到 localStorage
const saveCustomFormulas = () => {
  localStorage.setItem('math-editor-custom-formulas', JSON.stringify(customFormulas.value))
}
// 表单数据
const newCustom = reactive({
  name: '',
  code: ''
})

// 控制新增弹窗
const addCustomDialogVisible = ref(false)

// 打开新增弹窗
// 打开新增弹窗，并自动填充当前公式
const openAddCustomDialog = () => {
  const currentFormula = inputFormula.value.trim()
  if (!currentFormula) {
    previewError.value = '请先在上方输入一个 LaTeX 公式';
    return
  }

  newCustom.name = ''
  newCustom.code = currentFormula
  addCustomDialogVisible.value = true

  // 下一帧聚焦到名称输入框
  nextTick(() => {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    (nameInputRef.value?.focus?.() as any)?.()
  })
}

// 保存新自定义公式
const saveNewCustom = () => {
  const { name, code } = newCustom
  if (!name.trim() || !code.trim()) {
    ElMessage.warning('名称和公式不能为空')
    return
  }

  // 检查重复名称（可选）
  if (customFormulas.value.some(f => f.name === name.trim())) {
    ElMessage.warning('该名称已存在')
    return
  }

  customFormulas.value.unshift({
    id: Date.now().toString(),
    name: name.trim(),
    code: code.trim()
  })

  if (customFormulas.value.length > MAX_CUSTOM) {
    customFormulas.value.pop()
  }

  saveCustomFormulas()
  addCustomDialogVisible.value = false
  ElMessage.success('自定义公式已保存')
}

// 删除自定义公式
const removeCustom = (id: string) => {
  customFormulas.value = customFormulas.value.filter(f => f.id !== id)
  saveCustomFormulas()
  ElMessage.success('已删除')
}

//---------------------------其他----------------------------------
// 最大历史记录数
const MAX_HISTORY = 20

// 响应式历史公式列表
const historyFormulas = ref<{ label: string; code: string }[]>([])

// 从 localStorage 读取并更新 historyFormulas
const loadHistory = () => {
  const formulas = getSafeHistoryFromStorage()
  historyFormulas.value = formulas.map(f => ({
    label: truncateFormula(f),
    code: f
  }))
}
// 安全地从 localStorage 读取历史公式数组
const getSafeHistoryFromStorage = (): string[] => {
  const saved = localStorage.getItem('math-editor-history')
  if (!saved) return []

  try {
    const parsed = JSON.parse(saved)
    if (Array.isArray(parsed) && parsed.every(item => typeof item === 'string')) {
      return parsed
    } else {
      console.warn('Invalid history format in localStorage, resetting.')
      localStorage.removeItem('math-editor-history')
      return []
    }
  } catch (e) {
    console.error('Failed to parse math history from localStorage:', e)
    localStorage.removeItem('math-editor-history')
    return []
  }
}
// 保存公式到历史（去重 + 截断）
const saveToHistory = (formula: string) => {
  if (!formula.trim()) return

  const history = getSafeHistoryFromStorage()
  const filtered = history.filter(f => f !== formula)
  const newHistory = [formula, ...filtered].slice(0, MAX_HISTORY)
  localStorage.setItem('math-editor-history', JSON.stringify(newHistory))

  loadHistory() // 刷新 UI
}

// 辅助函数：截断长公式用于显示
const truncateFormula = (formula: string): string => {
  return formula.length > 20 ? formula.substring(0, 18) + '...' : formula
}
//-------------------------------------------------------------
/**
 * 打开公式弹窗
 * @param latex 传入已有 LaTeX 时为"编辑模式"，回填内容；不传为"新增模式"
 */
const openMathDialog = (latex?: string) => {
  editingMath.value = !!latex;
  inputFormula.value = latex || '';
  previewError.value = '';
  dialogVisible.value = true
  loadHistory() // 👈 加载历史
  nextTick(() => {
    previewFormula();
  })
}

/**
 * 工具栏公式按钮点击：
 * - 当前已选中某个公式节点 → 进入编辑模式，回填该公式 LaTeX
 * - 否则 → 新增模式
 */
const onToolbarClick = () => {
  const { editor } = props;
  // editor.isActive('math') 仅在 math 节点被 NodeSelection 整体选中时为 true
  if (editor.isActive('math')) {
    const selectedNode = (editor.state.selection as unknown as { node?: { attrs?: { latex?: string } } }).node;
    openMathDialog(selectedNode?.attrs?.latex || '');
  } else {
    openMathDialog();
  }
}

// 插入模板
const insertTemplate = (code: string, isReplace?: boolean) => {
  if (isReplace && isReplace === true) {
    inputFormula.value = code;
  } else {
    // 如果已有内容，追加；否则替换
    inputFormula.value = inputFormula.value ? inputFormula.value + ' ' + code : code;
  }
  previewFormula()
}

// 渲染预览（带错误处理）
const previewFormula = () => {
  if (!previewRef.value) return

  const tex = inputFormula.value.trim()
  previewError.value = ''

  if (!tex) {
    previewRef.value.innerHTML = '<span style="color:#999">请输入公式...</span>'
    return
  }

  try {
    katex.render(tex, previewRef.value, {
      throwOnError: true,
      strict: 'warn',
      displayMode: false // 行内公式
    })
  } catch (err: unknown) {
    previewError.value = '公式错误: ' + ((err as { message: string }).message || '无效 LaTeX')
    previewRef.value.innerHTML = ''
  }
}

// 防抖预览（可选，这里简化为直接调用）
const debouncedPreview = debounce(() => {
  previewFormula()
}, 300)

// 确认插入 / 保存修改
const confirmInsert = () => {
  const formula = inputFormula.value.trim()
  if (!formula) return

  try {
    if (editingMath.value) {
      // 编辑模式：原地更新已选中公式节点的 LaTeX（由 NodeView 自动重渲染）
      (props.editor!.commands as unknown as { updateMath: (text: string) => boolean }).updateMath(formula);
      ElMessage.success('公式已更新')
    } else {
      // 新增模式
      (props.editor!.commands as unknown as { insertMath: (text: string) => void }).insertMath(formula)
      ElMessage.success('公式已插入')
    }
    saveToHistory(formula)
    dialogVisible.value = false
    setPublicShortButtons()
  } catch (_e) {
    ElMessage.error('公式保存失败')
  }
}

// 关闭时清空
const clearFormula = () => {
  inputFormula.value = ''
  previewError.value = ''
}

// 快捷按钮注册
const setPublicShortButtons = () => {
  if (props.setShortButtons) {
    props.setShortButtons(buttons)
  }
}

// 计算是否可插入
const validFormula = computed(() => {
  return inputFormula.value.trim() !== '' && !previewError.value
});


/**
 * 公式双击监听：NodeView 在双击时派发 farm-math-edit 自定义事件，
 * 这里捕获并打开编辑弹窗（回填该公式的 LaTeX）。
 * 渲染已由 MathExtension 的 NodeView 接管，此处不再手动改 DOM。
 */
const onMathEdit = (event: Event) => {
  const custom = event as CustomEvent<{ latex?: string }>
  openMathDialog(custom.detail?.latex || '')
}

// 选中某个节点时由父组件调用：若选中的是公式，注册"编辑公式"快捷按钮
const chooseHandle = (type: string, attr: object) => {
  if (type === 'math') {
    const latexObj = attr as { latex?: string }
    // 快捷菜单按钮：点击即回填当前公式进入编辑
    buttons[0].func = () => openMathDialog(latexObj.latex || '')
    if (props.setShortButtons) {
      props.setShortButtons(buttons)
    }
  }
};


// 初始挂载
onMounted(() => {
  loadHistory()
  loadCustomFormulas()
  props.editor.view.dom.addEventListener('farm-math-edit', onMathEdit as EventListener)
})

onUnmounted(() => {
  props.editor.view.dom.removeEventListener('farm-math-edit', onMathEdit as EventListener)
})
defineExpose({
  chooseHandle,
});
</script>

<style scoped>
.math-editor-container {
  padding: 20px;
  min-height: 480px;
}

.template-group {
  margin-bottom: 16px;
  display: flex;
}

.template-category {
  font-size: 14px;
  font-weight: 600;
  color: #555;
}

.template-buttons {
  display: flex;
  flex: 1;
  flex-wrap: wrap;

  .el-button {
    margin-top: 0px;
    margin-bottom: 4px;
    margin-right: 8px;
    margin-left: 0px;
  }
}

.math-preview-box {
  border: 2px dashed #dcdfe6;
  border-radius: 6px;
  padding: 12px;
  padding-top: 12px;
  background-color: #f9fafc;
  min-height: 60px;
  margin-top: 20px;
  font-size: 1.3em;
}

.math-error {
  color: #f56c6c;
  font-size: 14px;
  white-space: pre-wrap;
}

.math-preview {
  min-height: 24px;
  line-height: 1.6;
  text-align: center;
}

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

.history-empty {
  text-align: center;
  color: #999;
  padding: 20px;
  font-style: italic;
}

.history-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.history-list .el-button {
  max-width: 100%;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}


/**自定义公式 */
.custom-formula-list {
  display: flex;
  flex-wrap: wrap;
}

.custom-formula-item {
  padding: 10px 20px;
  padding-left: 0px;
  width: 25%;
  display: flex;
  align-items: center;
}
</style>
