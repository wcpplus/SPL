<template>
  <!--挂接指标配置抽屉（P2-F4a/F4b）：farm_section_dialog 灰画布+白卡平铺分区（弃 el-collapse，P2-30）。
      五区：指标定义（完整只读回显）/挂接属性（权重/取值方式/动态行）/
      档分与行为锚点（F4b §5.4）/三级目标值/跨级加减分（F4b §5.5 分数操作模型）。-->
  <Farm_section_dialog v-model="isOpen" :title="mode === 'add' ? '挂接指标' : '配置挂接指标'"
    width="860px" :saving="savingFlag" :before-close="onBeforeClose" @save="saveSubmit">
    <el-form label-width="96px" class="gitem-form" v-loading="loadingFlag">
      <!--指标定义卡：指标表单完整只读回显（F4a 增强）+「编辑定义」直达；
          单引用直达、多引用先警告（共享资产），编辑保存后鲜活刷新值定义（失效键红行即时出现）-->
      <Farm_dialog_section>
        <template #title>
          <span class="fds-title-text">指标定义</span>
          <el-tooltip placement="top" effect="light"
            content="指标定义是全局共享资产，经「编辑定义」修改将同步影响所有引用它的考核项目；值定义变更后下方目标值的失效行会即时标红引导消解">
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip>
          <el-tag v-if="refCount != null && refCount > 1" size="small" type="warning" effect="plain">
            被 {{ refCount }} 处挂接引用
          </el-tag>
          <el-button v-if="hasPerm('perfIndicator.edit')" class="fds-toggle" link type="primary"
            icon="EditPen" @click="openIndEdit">编辑定义</el-button>
        </template>
        <template v-if="indProfile">
          <el-form-item label="指标名称">
            <span class="ip-name">{{ indicatorName }}</span>
            <span class="ip-key">{{ indkey }}</span>
          </el-form-item>
          <el-form-item label="绑定目标">
            <span>{{ indProfile.targetname || '未绑定' }}</span>
          </el-form-item>
          <el-form-item label="得分公式">
            <div v-if="profileFormulaSegments.length" class="ip-formula">
              <span v-for="(s, i) in profileFormulaSegments" :key="i"
                :class="formulaSegClass(s.type)" :title="s.raw">{{ s.label }}</span>
            </div>
            <span v-else class="ip-none">无公式（按指标值四态得分）</span>
          </el-form-item>
          <el-form-item v-if="indProfile.content" label="指标说明">
            <div class="ip-content" v-html="indProfile.content"></div>
          </el-form-item>
          <el-form-item v-if="indProfile.note" label="备注">
            <span>{{ indProfile.note }}</span>
          </el-form-item>
          <el-form-item label="指标值">
            <div class="ip-values">
              <div v-for="v in values" :key="v.valuekey" class="ip-value-row" :title="valueFullText(v)">
                <i v-if="v.isrequired === '1'" class="ip-required">*</i>
                <span class="ip-value-name">{{ v.name }}</span>
                <span class="ip-value-key">（{{ v.valuekey }}）</span>
                <span class="ip-value-meta">
                  · {{ VALUE_TYPE_NAME[v.valuetype] || v.valuetype
                  }}<template v-if="v.valuetype === '3'">
                    · 区间 {{ v.minval ?? '不限' }}~{{ v.maxval ?? '不限' }}{{ v.unit || '' }}
                    · 精度{{ v.scale ?? 2 }}位<template v-if="v.inputtip"> · {{ v.inputtip }}</template>
                  </template>
                  <template v-else-if="v.valuetype === '11'">
                    · {{ parseOptions(v.options).map((o) => o.label + '=' + (o.score ?? '—')).join(' / ')
                    }}<template v-if="v.inputtip"> · {{ v.inputtip }}</template>
                  </template>
                  <template v-else-if="v.inputtip">· 提示：{{ v.inputtip }}</template>
                </span>
              </div>
            </div>
          </el-form-item>
        </template>
      </Farm_dialog_section>

      <Farm_dialog_section title="挂接属性">
        <el-form-item>
          <template #label>指标权重<el-tooltip placement="top" effect="light"
            content="本指标在评价组内的权重；汇总方式为「按权重合计」时生效，留空按 0 并在方案校验时提示">
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon></el-tooltip></template>
          <el-input-number v-model="form.weight" :precision="2" :step="1" :min="0" :max="100"
            controls-position="right" placeholder="未配（按0）" />
          <span class="num-sep">%</span>
        </el-form-item>
        <el-form-item>
          <template #label>动态加行<el-tooltip placement="top" effect="light"
            content="允许评价人填表时动态添加多行（如逐条列工作内容）">
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon></el-tooltip></template>
          <el-switch v-model="dynamicOn" />
        </el-form-item>
        <el-form-item v-if="dynamicOn">
          <template #label>行聚合<el-tooltip placement="top" effect="light"
            content="多行的值如何汇总成一个值：直接选累加/平均/最大/最小；或选自定义公式——每行先按公式算一个值（如 评分×权重），再按外层方式聚合">
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon></el-tooltip></template>
          <el-select v-model="aggrSelectValue" class="full" placeholder="多行如何聚合成一个值">
            <el-option v-for="a in AGGR_FUNC_OPTIONS" :key="a.value" :value="a.value" :label="a.label" />
          </el-select>
        </el-form-item>
        <!--自定义行公式（2026-11-27 换代为只读回显条+编辑器弹窗：row/rows/echo 连点变量树、
            人话回显、远程真编译；外层行间聚合方式下拉原位保留）-->
        <el-form-item v-if="dynamicOn && isExprMode" label=" ">
          <div class="row-expr-box full">
            <Perf_row_formula_editor ref="rowEditorRef" v-model="rowTpl"
              :group-id="groupId" :own-indkey="indkey" :values="values" />
            <div class="row-expr-bar">
              <span class="row-expr-bar-label">每行算一个值后，行间再</span>
              <el-select :model-value="rowExpr?.aggr ?? 'sum'" size="small" style="width: 120px"
                title="每行算出一个值后，多行之间如何聚合"
                @update:model-value="setRowAggr">
                <el-option v-for="(label, value) in AGGR_FUNC_NAME" :key="value" :value="value" :label="label" />
              </el-select>
              <el-tooltip placement="top" effect="light"
                content="行公式描述每一行如何先算出一个值：{row.值key} 本行值、{rows.值key.聚合} 所有动态行聚合、{echo.值key} 前排已交票回显；多行再按左侧方式合成。实际算分在引擎批次生效">
                <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
              </el-tooltip>
            </div>
            <div v-if="rowNumberValues.length === 0" class="row-expr-empty">
              该指标没有数字型值，行公式只能引用数字值，请先在指标定义中添加
            </div>
            <div class="row-expr-hint">行间聚合结果直接作为本指标项得分，无需再配「覆盖公式」</div>
          </div>
        </el-form-item>
        <!--R13 挂接级得分公式覆盖（空=用指标库公式；2026-11-27 换代为只读回显条+编辑器弹窗，
            五段式点插/同组他指标/远程真编译）。动态加行+自定义行公式时隐藏：行间聚合结果
            （EXPR_SCORE）直接即项分，引擎绕过得分公式（引擎 ItemScoreEvaluator）-->
        <el-form-item v-if="!(dynamicOn && isExprMode)">
          <template #label>覆盖公式<el-tooltip placement="top" effect="light"
            content="默认用指标库公式；此处填写后本项目本挂接按此公式算分（如项目特定的换算系数/阈值）。留空=跟随指标定义。语法同指标得分公式 {grp.unit.item.指标key.值key}">
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon></el-tooltip></template>
          <div class="score-override-box full">
            <Perf_score_formula_editor ref="scoreEditorRef" v-model="form.scoreformula"
              :group-id="groupId" :own-indkey="indkey" :own-ind-name="indicatorName"
              :values="values" :siblings="siblingGitems" />
          </div>
        </el-form-item>
      </Farm_dialog_section>

      <!--三级目标值（前置于档分卡）：得分公式引用 targetval/baseval/stretchval 时默认展开并智能必填；
          其余场景默认收起，三档均可留空-->
      <Farm_dialog_section>
        <template #title>
          <span class="fds-title-text">三级目标值</span>
          <el-tooltip placement="top" effect="light"
            content="仅数字型值可配目标值；三档默认可留空，但当得分公式或动态行模板引用了对应目标值时该项必填；小数位随该值精度；支持负数（扣分制）">
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip>
          <el-tag v-if="formulaRequiresTarget" size="small" type="warning" effect="plain">
            公式要求{{ requiredTargetCount }}项必填
          </el-tag>
          <el-tag v-if="deadTargetKeys.length > 0" size="small" type="danger" effect="plain">
            有失效行待消解
          </el-tag>
          <el-link class="fds-toggle" type="primary" :underline="'never'"
            @click="targetExpanded = !targetExpanded">
            {{ targetExpanded ? '收起' : '展开' }}
          </el-link>
        </template>
        <!--默认收起（大多数考核方法不需要目标值参与）；公式引用目标值/配过值/有失效行时自动展开-->
        <template v-if="targetExpanded || deadTargetKeys.length > 0">
          <template v-if="numericValues.length > 0 || deadTargetKeys.length > 0">
            <div class="target-head target-grid">
              <span>指标值</span>
              <span>底线值<em v-if="targetColRequired('base')" class="req-star">*</em></span>
              <span>目标值<em v-if="targetColRequired('target')" class="req-star">*</em></span>
              <span>挑战值<em v-if="targetColRequired('stretch')" class="req-star">*</em></span>
              <span></span>
            </div>
            <div v-for="v in numericValues" :key="v.valuekey" class="target-grid target-row">
              <span class="target-label" :title="v.valuekey">
                {{ v.name }}<span class="target-key">{{ v.valuekey }}</span>
              </span>
              <el-input-number v-model="targetMap[v.valuekey].base" :precision="v.scale ?? 2"
                controls-position="right" :placeholder="requiredTarget[v.valuekey]?.has('base') ? '必填' : '空'"
                :class="['target-num', { 'target-num--err': targetErrOf(v, 'base') }]" />
              <el-input-number v-model="targetMap[v.valuekey].target" :precision="v.scale ?? 2"
                controls-position="right" :placeholder="requiredTarget[v.valuekey]?.has('target') ? '必填' : '空'"
                :class="['target-num', { 'target-num--err': targetErrOf(v, 'target') }]" />
              <el-input-number v-model="targetMap[v.valuekey].stretch" :precision="v.scale ?? 2"
                controls-position="right" :placeholder="requiredTarget[v.valuekey]?.has('stretch') ? '必填' : '空'"
                :class="['target-num', { 'target-num--err': targetErrOf(v, 'stretch') }]" />
              <span class="target-unit">{{ v.unit || '' }}</span>
            </div>
            <!--失效键红行：指标值定义变更后原目标键失锚，须人工消解（删除该行）后才能保存-->
            <div v-for="k in deadTargetKeys" :key="k" class="target-grid target-row target-row--dead">
              <span class="target-label">
                <el-icon class="dead-icon"><WarningFilled /></el-icon>
                <span class="dead-name">{{ k }}</span>
                <el-tag size="small" type="danger" effect="plain">已失效</el-tag>
              </span>
              <span class="dead-note">该指标值已从指标定义中移除</span>
              <span></span><span></span>
              <el-button link type="danger" icon="Delete" @click="removeDeadTarget(k)">删除行</el-button>
            </div>
          </template>
          <el-alert v-else title="该指标没有数字型指标值，无需配置目标值" type="info" :closable="false"
            show-icon class="full" />
        </template>
        <div v-else class="target-collapsed-hint" :class="{ 'target-collapsed-hint--req': targetReqMissing }">
          <template v-if="formulaRequiresTarget">
            公式引用了三级目标值，{{ requiredTargetCount }} 项必填<template v-if="targetReqMissing">（尚有未填，点右上角展开补齐）</template>
          </template>
          <template v-else>
            {{ configuredTargetCount > 0 ? `已配置 ${configuredTargetCount} 个指标值的目标值` :
              (numericValues.length > 0 ? '未配置（大多数考核方法不需要；需设底线/目标/挑战值时点右上角展开）'
                : '该指标没有数字型指标值，无需配置目标值') }}
          </template>
        </div>
      </Farm_dialog_section>

      <!--档分与行为锚点（F4b §5.4）：从指标 OPTIONS 拷贝加载可逐项覆盖；开窗鲜活比对——失效档红行消解、新档补行打「新增」
          （位于三级目标值卡之后；含选项型值时默认展开）-->
      <Farm_dialog_section>
        <template #title>
          <span class="fds-title-text">档分与行为锚点</span>
          <el-tooltip placement="top" effect="light"
            content="从指标定义拷贝加载后独立可覆盖：档分一律必填、允许负数（扣分制）、≤2 位小数；描述可写该档典型行为表现供对档判断。指标选项变更后：失效档红行须消解（删行）、新选项自动补行打「新增」标记，保存全量落键">
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip>
          <el-tag v-if="mapDeadCount > 0" size="small" type="danger" effect="plain">
            有失效档待消解
          </el-tag>
          <el-link class="fds-toggle" type="primary" :underline="'never'"
            @click="mapExpanded = !mapExpanded">
            {{ mapExpanded ? '收起' : '展开' }}
          </el-link>
        </template>
        <template v-if="mapExpanded || mapDeadCount > 0">
          <template v-if="optionValues.length > 0 || mapDeadCount > 0">
            <div v-for="rowsKey in Object.keys(mapRows)" :key="rowsKey" class="map-block">
              <!--失效值键整块红显（该指标值已移除/改型，键下档全部待删）-->
              <div v-if="!optionValues.some((v) => v.valuekey === rowsKey)" class="map-vname map-vname--dead">
                <el-icon class="dead-icon"><WarningFilled /></el-icon>
                <span class="dead-name">{{ rowsKey }}</span>
                <el-tag size="small" type="danger" effect="plain">该指标值已失效</el-tag>
                <el-button link type="danger" icon="Delete" @click="removeDeadValue(rowsKey)">删除块</el-button>
              </div>
              <template v-else>
                <div class="map-vname">
                  {{ optionValues.find((v) => v.valuekey === rowsKey)?.name }}
                  <span class="target-key">{{ rowsKey }}</span>
                </div>
                <div class="map-head map-grid">
                  <span>档名</span><span>档分（必填）</span><span>描述</span>
                </div>
                <div v-for="row in mapRows[rowsKey]" :key="row.opt"
                  class="map-grid map-row" :class="{ 'map-row--dead': row.dead }">
                  <span class="map-label" :title="row.opt">
                    <template v-if="row.dead">
                      <el-icon class="dead-icon"><WarningFilled /></el-icon>
                      <span class="dead-name">{{ row.label || row.opt }}</span>
                      <el-tag size="small" type="danger" effect="plain">已失效</el-tag>
                    </template>
                    <template v-else>
                      {{ row.label }}
                      <el-tag v-if="row.isNew" size="small" type="success" effect="plain">新增</el-tag>
                    </template>
                  </span>
                  <el-input-number v-if="!row.dead" v-model="row.score" :precision="2"
                    controls-position="right" placeholder="必填"
                    :class="[{ 'map-score': true, 'map-score--err': scoreErrOf(row) }]"
                    :title="scoreErrOf(row) || undefined" />
                  <span v-else class="dead-note">该选项已从指标定义中移除</span>
                  <!--描述直接内联输入（2026-10-29 真机拍板：弃行内折叠，autosize 单行起步）；
                      活选项行不可删（档集随指标定义走）；失效档行删除=消解动作-->
                  <el-input v-if="!row.dead" v-model="row.bars" type="textarea"
                    :autosize="{ minRows: 1, maxRows: 4 }" maxlength="500" class="map-bars"
                    placeholder="该档典型行为，可空" />
                  <el-button v-else link type="danger" icon="Delete"
                    @click="removeDeadOpt(rowsKey, row.opt)" />
                </div>
              </template>
            </div>
          </template>
          <el-alert v-else title="该指标没有选项型指标值，无需配置档分锚点" type="info"
            :closable="false" show-icon class="full" />
        </template>
        <div v-else class="target-collapsed-hint">
          {{ mapConfiguredCount > 0 ? `已覆盖 ${mapConfiguredCount} 个选项的档分` :
            (optionValues.length > 0 ? '保存将按指标默认档分落键（展开可逐档覆盖档分与描述）'
              : '该指标没有选项型指标值，无需配置档分锚点') }}
        </div>
      </Farm_dialog_section>

      <!--跨级加减分（2026-11-03 折叠化：同档分卡交互，标题右侧展开/收起；已配置自动展开）-->
      <Farm_dialog_section>
        <template #title>
          <span class="fds-title-text">跨级加减分</span>
          <el-tooltip placement="top" effect="light"
            content="评价人命中触发条件（选中档位/录入值入范围）即执行分数操作（或仅打标转人工审议）；执行在考核汇总后处理，扣分保 0 非负">
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip>
          <el-tag v-if="vetoOn" size="small" type="warning" effect="plain" round>已配置</el-tag>
          <el-link class="fds-toggle" type="primary" :underline="'never'"
            @click="vetoExpanded = !vetoExpanded">
            {{ vetoExpanded ? '收起' : '展开' }}
          </el-link>
        </template>
        <template v-if="vetoExpanded">
        <!--卡内 label 统一 104px：默认 96px 下"触发后动作"（5字+ⓘ+必填星）折行（2026-10-29 真机反馈）-->
        <el-form-item label-width="120px">
          <template #label>规则开关<el-tooltip placement="top" effect="light"
            content="评价人命中触发条件（选中档位/录入值入范围）即执行分数操作（或仅打标转人工审议）；执行在考核汇总后处理，扣分保 0 非负">
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon></el-tooltip></template>
          <el-switch v-model="vetoOn" />
        </el-form-item>
        <template v-if="vetoOn">
          <template v-if="triggerValues.length > 0">
            <el-form-item label-width="120px" required>
              <template #label>触发条件<el-tooltip placement="top" effect="light" :content="triggerTip">
                <el-icon class="field-tip-icon"><InfoFilled /></el-icon></el-tooltip></template>
              <div class="veto-pair">
                <el-select v-model="vetoForm.valueKey" class="full" placeholder="选择指标值"
                  :class="{ 'veto-ctrl--err': vetoErr('valueKey') }"
                  :title="vetoErr('valueKey') || undefined"
                  @change="onTriggerValueChange">
                  <el-option v-for="v in triggerValues" :key="v.valuekey" :value="v.valuekey"
                    :label="`${v.name}（${v.valuekey}·${v.valuetype === '11' ? '选项' : '数字'}）`" />
                </el-select>
                <el-select v-if="vetoForm.type === 'option'" v-model="vetoForm.optValue"
                  class="full" placeholder="选择触发档"
                  :class="{ 'veto-ctrl--err': vetoErr('optValue') }"
                  :title="vetoErr('optValue') || undefined">
                  <el-option v-for="o in vetoOptOptions" :key="o.value" :value="o.value"
                    :label="`${o.label}（${o.value}）`" />
                </el-select>
              </div>
              <!--number 触发范围：与上方下拉留出行距（2026-10-29 真机反馈）-->
              <div v-if="vetoForm.type === 'number'" class="veto-range">
                录入值
                <el-input-number v-model="vetoForm.min" :precision="triggerScale" :step="1"
                  controls-position="right" placeholder="不限" class="veto-num"
                  :class="{ 'veto-ctrl--err': vetoErr('range') }"
                  :title="vetoErr('range') || undefined" />
                <span>~</span>
                <el-input-number v-model="vetoForm.max" :precision="triggerScale" :step="1"
                  controls-position="right" placeholder="不限" class="veto-num"
                  :class="{ 'veto-ctrl--err': vetoErr('range') }"
                  :title="vetoErr('range') || undefined" />
              </div>
            </el-form-item>
            <el-form-item label-width="120px" required>
              <template #label>触发后动作<el-tooltip placement="top" effect="light"
                content="加减分＝在作用域得分上加/减一个值（正数加分、负数扣分，减到 0 为止）；置为固定分＝无论多少分直接改成该值（「扣到 0」＝置为 0）；仅打标＝不自动动分，汇总时带标记转人工审议">
                <el-icon class="field-tip-icon"><InfoFilled /></el-icon></el-tooltip></template>
              <el-radio-group v-model="vetoAction" class="veto-action-group">
                <el-radio value="add">加减分</el-radio>
                <el-radio value="setto">置为固定分</el-radio>
                <el-radio value="review">仅打标</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item v-if="vetoAction !== 'review'" label-width="120px" required>
              <template #label>执行规则<el-tooltip placement="top" effect="light"
                :content="`加减分：正数=加分、负数=扣分（扣到 0 为止）；置为固定分＝直接改成该值，不可超过作用域上限分${scopeMaxHint}；作用域＝本组到总分之间的分组。分值也支持按本期值公式计算（如投诉次数×10 分）——随 F5 公式编辑器开放`">
                <el-icon class="field-tip-icon"><InfoFilled /></el-icon></el-tooltip></template>
              <div class="veto-exec">
                <template v-if="vetoForm.op === 'add'">对</template>
                <template v-else>将</template>
                <el-select v-model="vetoForm.scope" class="veto-scope"
                  :class="{ 'veto-ctrl--err': vetoErr('scope') }"
                  :title="vetoErr('scope') || undefined">
                  <el-option v-for="(g, i) in scopeChain" :key="g.id" :value="g.id"
                    :label="scopeLabel(g, i)" />
                </el-select>
                <template v-if="vetoForm.op === 'add'">
                  加减
                  <el-input-number v-model="vetoForm.value" :precision="2" :step="1"
                    controls-position="right" class="veto-num"
                    :class="{ 'veto-ctrl--err': vetoErr('value') }"
                    :title="vetoErr('value') || undefined" />
                  <span>分</span>
                </template>
                <template v-else>
                  直接置为
                  <el-input-number v-model="vetoForm.value" :precision="2" :step="1" :min="0"
                    controls-position="right" class="veto-num"
                    :class="{ 'veto-ctrl--err': vetoErr('value') }"
                    :title="vetoErr('value') || undefined" />
                  <span>分</span>
                </template>
              </div>
            </el-form-item>
            <el-alert v-if="form.dynamicadd === '1'" type="info" :closable="false" show-icon
              class="full" title="动态加行指标：任意一行命中触发条件即触发" />
          </template>
          <el-alert v-else type="warning" :closable="false" show-icon class="full"
            title="该指标没有选项型或数字型值，配置不了加减分规则" />
        </template>
        </template>
        <div v-if="!vetoExpanded" class="target-collapsed-hint">
          {{ vetoOn ? '已配置加减分规则（展开查看/编辑）'
            : '无加减分规则（师德一票否决扣到 0、投诉次数超标扣分、安全违规扣分等场景开启）' }}
        </div>
      </Farm_dialog_section>

    </el-form>

    <!--指标定义编辑（第三宿主：设计器内闭环；saved=保存后鲜活刷新；closed=关窗兜底重拉
        （未提交场景数据无变化无感、已提交场景幂等双刷，2026-10-29 真机反馈补））-->
    <Perfindicator_form_data ref="indFormRef" @saved="onIndSaved" @closed="onIndSaved" />
  </Farm_section_dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//挂接指标配置抽屉（P2-F4a）：新建=选择抽屉行内"选择"直进（openAdd，取指标详情拿值定义）；
//编辑=openEdit 走 GET /api/perfgitem/{id}/detail 鲜活比对（/design 快照会漏判指标他页改动，P2-24）。
import { computed, nextTick, reactive, ref, watch } from 'vue';
import { WarningFilled, InfoFilled } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import Perfindicator_form_data from '../../perfindicator/components/perfindicator_form_data.vue';
import Perf_score_formula_editor from './perf_score_formula_editor.vue';
import { extractScoreTargetAttrRefs, type ScoreFormulaCtx } from '../utils/perf_score_formula';
import { translateScoreFormula, type ScoreSegType } from '../utils/perf_score_formula_translate';
import { extractRowTargetAttrRefs } from '../utils/perf_row_formula';
import Perf_row_formula_editor from './perf_row_formula_editor.vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import { VALUE_TYPE_OPTIONS } from '../../perfindicator/utils/dictinarys';
import {
  AGGR_FUNC_NAME,
  ROW_EXPR_OPTION_VALUE,
  isRowExpr, parseRowExpr,
  type GitemNode, type GitemValueView, type IndicatorProfile,
  type RowExprConf, type ScopeChainItem, type TargetTriple,
} from '../utils/perfproject';

/**选择抽屉行（单选直配入参）*/
export interface GitemPickRow {
  ID: string;
  NAME: string;
  INDKEY: string;
}

/**档分覆盖编辑行（F4b：valuekey→行数组；dead=失效档、isNew=新选项补行）*/
interface MapRow {
  opt: string;
  label: string;
  score: number | null;
  /**指标定义默认档分（区分"拷贝默认"与"实际覆盖"的摘要依据，审查 L3）*/
  defScore: number | null;
  bars: string;
  isNew: boolean;
  dead: boolean;
}

const emit = defineEmits<{
  (e: 'saved', groupId: string): void;
  /**指标定义被本窗编辑保存（父组件失效快照并刷新引用组卡片）*/
  (e: 'indChanged', indid: string): void;
}>();

const AGGR_FUNC_OPTIONS = [
  ...Object.entries(AGGR_FUNC_NAME).map(([value, label]) => ({ value, label })),
  { value: ROW_EXPR_OPTION_VALUE, label: '自定义公式（每行算一个值再聚合）' },
];
const VALUE_TYPE_NAME: Record<string, string> = Object.fromEntries(
  VALUE_TYPE_OPTIONS.map((o) => [o.value, o.label]));
const { hasPerm } = usePermission();
const isOpen = ref(false);
const savingFlag = ref(false);
const loadingFlag = ref(false);
const snapshot = ref('');
const mode = ref<'add' | 'edit'>('add');
const groupId = ref('');
const editingId = ref('');
const indicatorId = ref('');
const indicatorName = ref('');
const indkey = ref('');
/**指标最新值定义（数字型用于目标值区；编辑态=detail 鲜活数据，新建态=指标详情）*/
const values = ref<GitemValueView[]>([]);
/**同组全部挂接（覆盖公式跨指标引用上下文，由设计窗开窗时传入；含自身，组件内按 indkey 去重）*/
const siblingGitems = ref<GitemNode[]>([]);

const indFormRef = ref<InstanceType<typeof Perfindicator_form_data>>();
/**指标被挂接引用总数（detail 返回；null=新建态未知，按多引用口径保守警告）*/
const refCount = ref<number | null>(null);
/**指标定义完整回显（编辑态=detail 的 indicator 字段；新建态=指标详情组装同构）*/
const indProfile = ref<IndicatorProfile | null>(null);
/**选项型值清单解析（options JSON 串 → [{label,value,score}]）*/
const parseOptions = (raw: string | null): { label: string; value: string; score: number | null }[] => {
  if (!raw) { return []; }
  try { return JSON.parse(raw); } catch { return []; }
};
/**值定义单行悬停全文（行内省略时的完整信息）*/
const valueFullText = (v: GitemValueView): string => {
  const parts = [v.name + '（' + v.valuekey + '）', VALUE_TYPE_NAME[v.valuetype] || v.valuetype];
  if (v.valuetype === '3') {
    parts.push(`区间 ${v.minval ?? '不限'}~${v.maxval ?? '不限'}${v.unit || ''}`, `精度${v.scale ?? 2}位`);
  } else if (v.valuetype === '11') {
    parts.push(parseOptions(v.options).map((o) => o.label + '=' + (o.score ?? '—')).join(' / '));
  }
  if (v.inputtip) { parts.push('提示：' + v.inputtip); }
  if (v.isrequired === '1') { parts.push('必填'); }
  return parts.filter(Boolean).join('　');
};

const form = reactive({
  weight: null as number | null,
  dynamicadd: '0',
  aggrfunc: null as string | null,
  /**R13 挂接级得分公式覆盖（空=用指标库公式）*/
  scoreformula: '' as string,
});
const dynamicOn = computed({
  get: () => form.dynamicadd === '1',
  set: (v: boolean) => {
    form.dynamicadd = v ? '1' : '0';
    if (v && !form.aggrfunc) { form.aggrfunc = 'sum'; }
  },
});
/**行聚合下拉当前值：expr JSON → 哨兵；否则裸枚举*/
const aggrSelectValue = computed({
  get: () => (isRowExpr(form.aggrfunc) ? ROW_EXPR_OPTION_VALUE : form.aggrfunc),
  set: (v: string) => {
    if (v === ROW_EXPR_OPTION_VALUE) {
      if (!isRowExpr(form.aggrfunc)) {
        form.aggrfunc = JSON.stringify({ fn: 'expr', aggr: 'sum', tpl: '' } satisfies RowExprConf);
      }
    } else {
      form.aggrfunc = v;
    }
  },
});
/**行模板编辑态（get/set 直接同步 form.aggrfunc JSON）*/
const rowExpr = computed<RowExprConf | null>({
  get: () => parseRowExpr(form.aggrfunc),
  set: (conf: RowExprConf | null) => {
    form.aggrfunc = conf ? JSON.stringify(conf) : null;
  },
});
/**是否行公式模式（v-if 用布尔 computed，勿直接 v-if 可写 computed）*/
const isExprMode = computed(() => isRowExpr(form.aggrfunc));
/**可进行级公式的数字型值（无数字值红提示用）*/
const rowNumberValues = computed(() => values.value.filter((v) => v.valuetype === '3'));
/**行公式编辑器（保存前本地静态闸）与覆盖公式编辑器*/
const rowEditorRef = ref<InstanceType<typeof Perf_row_formula_editor>>();
const scoreEditorRef = ref<InstanceType<typeof Perf_score_formula_editor>>();
/**行模板 tpl 双向绑定（get/set 同步 form.aggrfunc JSON 壳，壳由切换下拉时创建）*/
const rowTpl = computed<string>({
  get: () => rowExpr.value?.tpl ?? '',
  set: (tpl: string) => {
    const conf = rowExpr.value;
    if (conf) { rowExpr.value = { ...conf, tpl }; }
  },
});

/**外层聚合方式回写（rowExpr 每次 get 都是新 parse 对象，不能直接 v-model 改属性）*/
const setRowAggr = (aggr: string) => {
  const conf = rowExpr.value;
  if (conf) { rowExpr.value = { ...conf, aggr: aggr as RowExprConf['aggr'] }; }
};
/**否决开关编辑态（false=veto 0）*/
const vetoOn = ref(false);
/**触发后动作三选一（add/setto/review）：映射到 vetoForm.review+op（弃"开关+二选一"两层结构）*/
const vetoAction = computed({
  get: () => (vetoForm.review ? 'review' : vetoForm.op),
  set: (v: string) => {
    if (v === 'review') {
      vetoForm.review = true;
    } else {
      vetoForm.review = false;
      vetoForm.op = v;
    }
  },
});
/**三级目标值编辑态：valuekey→三档（含失效键——消解前保留在 map 里渲染红行）*/
const targetMap = reactive<Record<string, TargetTriple>>({});

/*---------------- F4b：档分锚点/否决 ----------------*/
/**档分覆盖编辑态：valuekey→行数组（含失效值键/失效档行——消解前保留渲染红行）*/
const mapRows = reactive<Record<string, MapRow[]>>({});
/**档分区展开态（默认收起；配过值或有失效行时开窗自动展开）*/
const mapExpanded = ref(false);
/**跨级加减分展开态（默认收起；已配置时开窗自动展开，同档分卡交互）*/
const vetoExpanded = ref(false);
/**保存已尝试标记（档分必填红框在首次提交后才亮——标准表单行为，2026-10-29 真机反馈）*/
const submitTried = ref(false);

/**档分行级前台校验：返回错误文案（null=通过）。空=必填未填；超 2 位小数=精度越界（后台同口径前置）*/
const scoreErrOf = (row: MapRow): string | null => {
  if (!submitTried.value || row.dead) { return null; }
  if (row.score == null) { return '档分必填（允许负数）'; }
  if (Math.round(row.score * 100) / 100 !== row.score) { return '档分最多 2 位小数'; }
  return null;
};
/**跨级加减分编辑态（2026-10-29 拍板：option/number 触发+祖先链作用域+add/setto 正负值）*/
const vetoForm = reactive({
  /**option=选中档触发 / number=录入值入范围触发 */
  type: 'option' as 'option' | 'number',
  valueKey: '',
  optValue: '',
  /**number 触发范围（空=不限；闭区间） */
  min: null as number | null,
  max: null as number | null,
  /**作用域组 ID（祖先链上任意组，默认根组=总分） */
  scope: '',
  /**add=加减分（正加负减≠0）/ setto=置为固定分 */
  op: 'add',
  value: -20 as number | null,
  review: false,
});
/**作用域链（设计器上溯构造传入：本组→…→根组）*/
const scopeChain = ref<ScopeChainItem[]>([]);
/**作用域下拉显示名：首=本组、尾=总分，中间显组名*/
const scopeLabel = (g: ScopeChainItem, idx: number): string => {
  if (idx === scopeChain.value.length - 1) { return `总分（${g.name}）`; }
  if (idx === 0) { return `本组（${g.name}）`; }
  return g.name;
};
/**置分上限提示（按当前所选作用域组的 MAXSCORE）*/
const scopeMaxHint = computed(() => {
  const g = scopeChain.value.find((x) => x.id === vetoForm.scope);
  return g && g.maxscore != null ? `（${scopeLabel(g, scopeChain.value.indexOf(g))}上限 ${g.maxscore} 分）` : '';
});
/**可作触发的值（选项型+数字型）*/
const triggerValues = computed(() => values.value
  .filter((v) => v.valuetype === '11' || v.valuetype === '3'));
/**number 触发范围输入精度（随所选数字值 SCALE）*/
const triggerScale = computed(() => {
  const v = values.value.find((x) => x.valuekey === vetoForm.valueKey);
  return v?.valuetype === '3' ? (v.scale ?? 2) : 2;
});
/**触发值切换：按值类型切触发形态并清形态专属字段*/
const onTriggerValueChange = () => {
  const v = values.value.find((x) => x.valuekey === vetoForm.valueKey);
  vetoForm.type = v?.valuetype === '3' ? 'number' : 'option';
  vetoForm.optValue = '';
  vetoForm.min = null;
  vetoForm.max = null;
};
/**触发条件说明（按形态切换，收 ⓘ tooltip——本卡说明文字全收 icon，2026-10-29 真机拍板）*/
const triggerTip = computed(() => (vetoForm.type === 'option'
  ? '任一评价人选中该档即触发（如师德问题选中「严重失范」）'
  : '评价人录入的数字落在范围内即触发：闭区间含边界、至少设一端、空=不限（如投诉次数 1~不限：出现投诉即扣分）'));

/**跨级加减分控件级前台校验（2026-10-29 真机反馈：弃纯 notice 弹错，提交后控件红框+悬停原因，
 *  与档分 scoreErrOf 同模式）；返回错误文案，null=通过*/
const vetoErr = (field: 'valueKey' | 'optValue' | 'range' | 'scope' | 'value'): string | null => {
  if (!submitTried.value || !vetoOn.value || triggerValues.value.length === 0) { return null; }
  switch (field) {
    case 'valueKey':
      return vetoForm.valueKey ? null : '触发条件必选（选择指标值）';
    case 'optValue':
      return (vetoForm.type === 'option' && !vetoForm.optValue) ? '触发档必选' : null;
    case 'range': {
      if (vetoForm.type !== 'number') { return null; }
      if (vetoForm.min == null && vetoForm.max == null) { return '范围至少设一端（空=不限）'; }
      if (vetoForm.min != null && vetoForm.max != null && vetoForm.min > vetoForm.max) {
        return '范围下限不能大于上限';
      }
      return null;
    }
    case 'scope':
      return (!vetoForm.review && !vetoForm.scope) ? '作用域必选' : null;
    case 'value': {
      if (vetoForm.review) { return null; }
      if (vetoForm.value == null) { return '数值必填'; }
      if (vetoForm.op === 'add' && vetoForm.value === 0) { return '不能为 0（正=加分，负=扣分）'; }
      if (vetoForm.op === 'setto') {
        if (vetoForm.value < 0) { return '置分不能为负数'; }
        const g = scopeChain.value.find((x) => x.id === vetoForm.scope);
        if (g && g.maxscore != null && vetoForm.value > g.maxscore) {
          return `置分不能超过作用域上限 ${g.maxscore} 分`;
        }
      }
      return null;
    }
    default:
      return null;
  }
};
/**数字型值（目标值区只列数字值）*/
const numericValues = computed(() => values.value.filter((v) => v.valuetype === '3'));
/**失效键：targetMap 里存在、但当前指标值定义已没有的 key（红行消解引导）*/
const deadTargetKeys = computed(() => Object.keys(targetMap)
  .filter((k) => !values.value.some((v) => v.valuekey === k)));
/**已配置目标值的数字值个数（收起态摘要）*/
const configuredTargetCount = computed(() => numericValues.value
  .filter((v) => {
    const t = targetMap[v.valuekey];
    return t && (t.base != null || t.target != null || t.stretch != null);
  }).length);
/**三级目标值区展开态（默认收起；配过值或有失效行时开窗自动展开）*/
const targetExpanded = ref(false);

/*---------------- 得分公式引用三级目标值 → 智能必填/默认展开 ----------------*/
/**生效得分公式：挂接覆盖优先，空则回退指标库公式（引擎 R13/后端 E5 同口径）*/
const effectiveScoreFormula = computed(() =>
  form.scoreformula.trim() || indProfile.value?.scoreformula || '');
/**指标库得分公式的人话分段（指标定义卡只读回显；与覆盖公式编辑器共用翻译器，悬停可看原始占位符）*/
const profileFormulaSegments = computed(() => {
  const raw = indProfile.value?.scoreformula;
  if (!raw) { return []; }
  const ctx: ScoreFormulaCtx = {
    ownIndkey: indkey.value,
    ownIndName: indicatorName.value,
    values: values.value,
    siblings: siblingGitems.value,
  };
  return translateScoreFormula(raw, ctx);
});
const formulaSegClass = (t: ScoreSegType): string => `ipf-seg ipf-seg--${t}`;
/**公式中全部三级目标值引用（含跨指标；跨指标本窗无法配，由后端方案校验 E5 兜底）*/
const targetAttrRefs = computed(() => extractScoreTargetAttrRefs(effectiveScoreFormula.value));
/**动态行 expr 模板中的三级目标值引用（仅 expr 模式生效；行方言恒引本指标自己的值槽）*/
const rowTargetRefs = computed(() =>
  isExprMode.value ? extractRowTargetAttrRefs(rowTpl.value) : []);
/**公式属性 → targetMap 三档字段（baseval=底线值/targetval=目标值/stretchval=挑战值）*/
const ATTR_FIELD: Record<'baseval' | 'targetval' | 'stretchval', keyof TargetTriple> = {
  baseval: 'base', targetval: 'target', stretchval: 'stretch',
};
/**本挂接需必填的目标值：valuekey→需配三档字段集。
 * 来源=得分公式引用本指标值槽（跨指标部分本窗不可配，走后端 E5）+ 动态行行模板引用（恒本指标）*/
const requiredTarget = computed<Record<string, Set<keyof TargetTriple>>>(() => {
  const map: Record<string, Set<keyof TargetTriple>> = {};
  for (const ref of targetAttrRefs.value) {
    if (ref.indkey.toLowerCase() !== indkey.value.toLowerCase()) { continue; }
    (map[ref.valuekey] ??= new Set<keyof TargetTriple>()).add(ATTR_FIELD[ref.attr]);
  }
  for (const ref of rowTargetRefs.value) {
    (map[ref.valuekey] ??= new Set<keyof TargetTriple>()).add(ATTR_FIELD[ref.attr]);
  }
  return map;
});
/**得分公式或动态行模板是否引用了三级目标值（驱动自动展开/收起态必填提示）*/
const formulaRequiresTarget = computed(() =>
  targetAttrRefs.value.length > 0 || rowTargetRefs.value.length > 0);
/**某档列是否存在必填（表头红星）*/
const targetColRequired = (field: keyof TargetTriple): boolean =>
  Object.values(requiredTarget.value).some((set) => set.has(field));
/**行内某档是否漏填（首次提交尝试后亮红框）*/
const targetErrOf = (v: GitemValueView, field: keyof TargetTriple): boolean => {
  if (!submitTried.value) { return false; }
  const need = requiredTarget.value[v.valuekey];
  return !!need?.has(field) && (targetMap[v.valuekey]?.[field] == null);
};
/**公式要求的必填目标值档位数（收起态提示用）*/
const requiredTargetCount = computed(() =>
  Object.values(requiredTarget.value).reduce((n, set) => n + set.size, 0));
/**公式要求的必填项是否仍有漏填（收起态红色提示/提交拦截依据）*/
const targetReqMissing = computed(() => numericValues.value.some((v) => {
  const need = requiredTarget.value[v.valuekey];
  if (!need) { return false; }
  const t = targetMap[v.valuekey];
  return [...need].some((f) => t?.[f] == null);
}));

//得分公式或动态行模板引用三级目标值时自动展开卡片（窗内改公式/行模板新加入引用即时生效；
//只自动展开不强制收起，用户仍可手动收）
watch(formulaRequiresTarget, (requires) => {
  if (requires) { targetExpanded.value = true; }
});

/**选项型值清单（档分区/否决触发下拉共用）*/
const optionValues = computed(() => values.value.filter((v) => v.valuetype === '11'));
/**档分区失效行数（失效值键整块+失效档行；>0 时保存阻断待消解）*/
const mapDeadCount = computed(() => {
  let n = 0;
  for (const [vkey, rows] of Object.entries(mapRows)) {
    if (!optionValues.value.some((v) => v.valuekey === vkey)) {
      n += rows.length;
    } else {
      n += rows.filter((r) => r.dead).length;
    }
  }
  return n;
});
/**实际覆盖档数（收起态摘要）：档分与指标默认不同或已配行为锚点才算——纯拷贝默认不算"已覆盖"（审查 L3）*/
const mapConfiguredCount = computed(() => optionValues.value.reduce((n, v) => {
  const rows = mapRows[v.valuekey] || [];
  return n + rows.filter((r) => !r.dead
    && ((r.score != null && r.score !== r.defScore) || !!r.bars)).length;
}, 0));
/**否决触发档下拉（按所选选项型值解析其 options）*/
const vetoOptOptions = computed(() => {
  const v = optionValues.value.find((x) => x.valuekey === vetoForm.valueKey);
  return v ? parseOptions(v.options) : [];
});

const stateJson = () => JSON.stringify({
  f: form, t: targetMap, m: mapRows,
  v: { on: vetoOn.value, ...vetoForm },
});
const captureSnapshot = () => { snapshot.value = stateJson(); };
const dirty = computed(() => isOpen.value && stateJson() !== snapshot.value);

/*-------------------------------- 开关/回填 --------------------------------*/
/**新建挂接：row=选择抽屉选中行；拉指标详情取值定义与完整定义回显*/
const openAdd = async (group: { id: string }, row: GitemPickRow, chain: ScopeChainItem[],
  siblings: GitemNode[] = []) => {
  mode.value = 'add';
  groupId.value = group.id;
  siblingGitems.value = siblings;
  editingId.value = '';
  indicatorId.value = row.ID;
  indicatorName.value = row.NAME;
  indkey.value = row.INDKEY;
  scopeChain.value = chain;
  resetState();
  isOpen.value = true;
  loadingFlag.value = true;
  try {
    const resp = await farm2Request.submit('api/perfindicator/' + row.ID,
      RequestTypeEnum.get, undefined) as {
        data: Record<string, string | null> & { values?: GitemValueView[] }
      };
    values.value = resp.data.values || [];
    indProfile.value = await buildProfile(resp.data);
    initTargetMap(null);
    targetExpanded.value = false;
    buildMapRows(null);
    //选项型指标档分区默认展开（2026-10-29 真机拍板：选项型按档分计分，档分是主配置）
    mapExpanded.value = optionValues.value.length > 0;
    resetVeto(null);
  } catch (e) {
    notice.byError((e as Error).message);
    isOpen.value = false;
    return;
  } finally {
    loadingFlag.value = false;
  }
  captureSnapshot();
  nextTick(captureSnapshot);
};

/**指标详情实体→IndicatorProfile（新建态组装；targetname 经 /api/perftarget/{id} 反查，失败静默留空）*/
const buildProfile = async (d: Record<string, string | null | undefined>): Promise<IndicatorProfile> => {
  let targetname: string | null = null;
  if (d.targetid && d.targetid !== 'NONE') {
    try {
      const t = await farm2Request.submit('api/perftarget/' + d.targetid,
        RequestTypeEnum.get, undefined) as DataResponse;
      targetname = (t.data as { name?: string })?.name ?? null;
    } catch { /* 目标名反查失败不影响开窗 */ }
  }
  return {
    scoreformula: d.scoreformula ?? null,
    tags: d.tags ?? null,
    content: d.content ?? null,
    note: d.note ?? null,
    targetid: d.targetid ?? null,
    targetname,
  };
};

/**编辑挂接：detail 开窗鲜活比对（挂接行+指标最新值定义）*/
const openEdit = async (gitem: GitemNode, chain?: ScopeChainItem[],
  siblings: GitemNode[] = []) => {
  mode.value = 'edit';
  groupId.value = gitem.groupid;
  siblingGitems.value = siblings;
  editingId.value = gitem.id;
  if (chain && chain.length > 0) { scopeChain.value = chain; }
  resetState();
  isOpen.value = true;
  loadingFlag.value = true;
  try {
    const resp = await farm2Request.submit('api/perfgitem/' + gitem.id + '/detail',
      RequestTypeEnum.get, undefined) as {
        data: { gitem: GitemNode; indkey: string; indname: string; refcount?: number;
          values?: GitemValueView[]; indicator?: IndicatorProfile }
      };
    const d = resp.data;
    indicatorId.value = d.gitem.indid;
    indicatorName.value = d.indname;
    indkey.value = d.indkey;
    refCount.value = d.refcount ?? 1;
    indProfile.value = d.indicator ?? null;
    values.value = d.values || [];
    form.weight = d.gitem.weight;
    form.dynamicadd = d.gitem.dynamicadd || '0';
    form.aggrfunc = d.gitem.aggrfunc;
    form.scoreformula = d.gitem.scoreformula || '';
    initTargetMap(d.gitem.targetjson);
    //配过值或有失效键（红行须消解）时自动展开，否则默认收起
    targetExpanded.value = deadTargetKeys.value.length > 0
      || Object.values(targetMap).some((t) => t.base != null || t.target != null || t.stretch != null);
    buildMapRows(d.gitem.mapjson);
    //选项型指标默认展开（真机拍板）；非选项型仅有失效红行须消解时展开
    mapExpanded.value = optionValues.value.length > 0 || mapDeadCount.value > 0;
    resetVeto(d.gitem);
  } catch (e) {
    notice.byError((e as Error).message);
    isOpen.value = false;
    return;
  } finally {
    loadingFlag.value = false;
  }
  captureSnapshot();
  nextTick(captureSnapshot);
};

const resetState = () => {
  form.weight = null;
  form.dynamicadd = '0';
  form.aggrfunc = null;
  form.scoreformula = '';
  values.value = [];
  refCount.value = null;
  indProfile.value = null;
  Object.keys(targetMap).forEach((k) => delete targetMap[k]);
  Object.keys(mapRows).forEach((k) => delete mapRows[k]);
  submitTried.value = false;
  vetoOn.value = false;
  vetoExpanded.value = false;
};

/**否决编辑态初始化（F4b；gitem=null=新建全默认）*/
const resetVeto = (gitem: GitemNode | null) => {
  vetoOn.value = gitem?.veto === '1';
  //已配规则默认展开（与档分卡同口径：配置过不必再点一次）
  vetoExpanded.value = vetoOn.value;
  //默认作用域=链尾根组（总分）；默认动作=add 扣 20（最常见场景），回填按已存规则覆盖
  Object.assign(vetoForm, {
    type: 'option', valueKey: '', optValue: '', min: null, max: null,
    scope: scopeChain.value[scopeChain.value.length - 1]?.id || '',
    op: 'add', value: -20, review: false,
  });
  if (gitem?.vetojson) {
    try {
      const v = JSON.parse(gitem.vetojson) as {
        trigger?: { type?: string; valueKey?: string; optValue?: string; min?: number | null; max?: number | null };
        action?: { scope?: string; op?: string; value?: number } | null;
        review?: boolean };
      vetoForm.type = v.trigger?.type === 'number' ? 'number' : 'option';
      vetoForm.valueKey = v.trigger?.valueKey || '';
      vetoForm.optValue = v.trigger?.optValue || '';
      vetoForm.min = v.trigger?.min ?? null;
      vetoForm.max = v.trigger?.max ?? null;
      vetoForm.scope = v.action?.scope || scopeChain.value[scopeChain.value.length - 1]?.id || '';
      vetoForm.op = v.action?.op === 'setto' ? 'setto' : 'add';
      vetoForm.value = v.action?.value ?? -20;
      vetoForm.review = !!v.review;
    } catch { /* 损坏串按默认，保存期校验兜底 */ }
  }
};

/**
 * 档分覆盖编辑态构建（F4b §5.4 拷贝时机=前端开窗拷贝）：
 * 每个选项型值的活选项全建行（档分带入指标默认档分）；stored 里已配的回填覆盖值；
 * stored 有而活选项无的=失效档红行；活选项有而 stored 无的=新选项补行打「新增」标记。
 * 带 prev（指标定义在本窗被编辑保存后的刷新）：同 opt 行保留用户进行中的编辑，新增活选项打「新增」。
 */
const buildMapRows = (mapjson: string | null, prev?: Record<string, MapRow[]>) => {
  let stored: Record<string, Record<string, { score?: number | null; bars?: string }>> = {};
  if (mapjson) {
    try { stored = JSON.parse(mapjson); } catch { stored = {}; }
  }
  //活选项建行（保持指标定义顺序）
  for (const v of optionValues.value) {
    const liveOpts = parseOptions(v.options);
    const storedEntry = stored[v.valuekey] || {};
    const prevRows = prev?.[v.valuekey] || [];
    const rows: MapRow[] = liveOpts.map((o) => {
      const keep = prevRows.find((r) => r.opt === o.value && !r.dead);
      return {
        opt: o.value,
        label: o.label,
        score: keep ? keep.score : (storedEntry[o.value]?.score ?? o.score ?? null),
        defScore: o.score ?? null,
        bars: keep ? keep.bars : (storedEntry[o.value]?.bars ?? ''),
        isNew: prev
          ? (!keep && prevRows.length > 0)
          : (mapjson != null && storedEntry[o.value] == null),
        dead: false,
      };
    });
    //失效档红行（stored 有、活选项无；prev 的红行保留待消解）
    const deadKeep = new Set(prevRows.filter((r) => r.dead).map((r) => r.opt));
    for (const [opt, conf] of Object.entries(storedEntry)) {
      if (!liveOpts.some((o) => o.value === opt) && !deadKeep.has(opt)) {
        rows.push({ opt, label: opt, score: conf?.score ?? null, defScore: null,
          bars: conf?.bars ?? '', isNew: false, dead: true });
      }
    }
    if (prev) {
      for (const r of prevRows.filter((r) => r.dead && !rows.some((x) => x.opt === r.opt))) {
        rows.push({ ...r });
      }
    }
    mapRows[v.valuekey] = rows;
  }
  //失效值键整块红行：来源=stored 与 prev 中已不在活值集的键（指标值已删/改型），行全标 dead
  const deadValueKeys = [...new Set([
    ...Object.keys(stored),
    ...(prev ? Object.keys(prev) : []),
  ])].filter((k) => !optionValues.value.some((v) => v.valuekey === k));
  for (const vkey of deadValueKeys) {
    const storedEntry = stored[vkey] || {};
    const prevRows = prev?.[vkey] || [];
    const rows: MapRow[] = Object.entries(storedEntry).map(([opt, conf]) => {
      const keep = prevRows.find((r) => r.opt === opt);
      return {
        opt, label: opt, dead: true, isNew: false, defScore: null,
        score: keep ? keep.score : (conf?.score ?? null),
        bars: keep ? keep.bars : (conf?.bars ?? ''),
      };
    });
    for (const r of prevRows) {
      if (!rows.some((x) => x.opt === r.opt)) { rows.push({ ...r, dead: true }); }
    }
    mapRows[vkey] = rows;
  }
};

/**删除失效档行（消解动作；活选项行不可删——档集随指标定义走）*/
const removeDeadOpt = (vkey: string, opt: string) => {
  const rows = mapRows[vkey] || [];
  const idx = rows.findIndex((r) => r.opt === opt && r.dead);
  if (idx >= 0) { rows.splice(idx, 1); }
};
/**删除失效值键整块（消解动作）*/
const removeDeadValue = (vkey: string) => { delete mapRows[vkey]; };

/**目标值编辑态初始化：现存数字值全建行（三档空），已配键回填；失效键残留待红行消解*/
const initTargetMap = (targetjson: string | null) => {
  for (const v of values.value.filter((x) => x.valuetype === '3')) {
    targetMap[v.valuekey] = { base: null, target: null, stretch: null };
  }
  if (targetjson) {
    try {
      const o = JSON.parse(targetjson) as Record<string, Partial<TargetTriple>>;
      for (const [k, triple] of Object.entries(o)) {
        targetMap[k] = {
          base: triple.base ?? null, target: triple.target ?? null, stretch: triple.stretch ?? null,
        };
      }
    } catch { /* 损坏串按空处理，红行逻辑兜底 */ }
  }
};

const removeDeadTarget = (key: string) => { delete targetMap[key]; };

/*-------------------------------- 指标定义直达编辑 --------------------------------*/
/**编辑定义：单引用直达；多引用/未知（新建态）先警告确认（共享资产）*/
const openIndEdit = () => {
  const open = () => indFormRef.value?.openEdit(indicatorId.value);
  if (refCount.value === 1) { open(); return; }
  const tip = refCount.value != null && refCount.value > 1
    ? `指标「${indicatorName.value}」正被 ${refCount.value} 处挂接引用（含本组），修改将同步影响所有引用它的考核项目。确认编辑？`
    : `指标定义是全局共享资产，修改「${indicatorName.value}」将影响所有引用它的考核项目。确认编辑？`;
  ElMessageBox.confirm(tip, '编辑共享指标定义', { type: 'warning', confirmButtonText: '仍要编辑' })
    .then(open).catch(() => {});
};
/**指标定义保存后：鲜活重拉值定义（失效键红行/新值行即时反映；进行中目标值编辑保留）*/
const onIndSaved = async () => {
  try {
    let newValues: GitemValueView[] = [];
    if (mode.value === 'edit') {
      const resp = await farm2Request.submit('api/perfgitem/' + editingId.value + '/detail',
        RequestTypeEnum.get, undefined) as DataResponse;
      const d = resp.data as { indkey: string; indname: string; refcount?: number;
        values?: GitemValueView[]; indicator?: IndicatorProfile };
      newValues = d.values || [];
      refCount.value = d.refcount ?? 1;
      indicatorName.value = d.indname;
      indkey.value = d.indkey;
      indProfile.value = d.indicator ?? null;
    } else {
      const resp = await farm2Request.submit('api/perfindicator/' + indicatorId.value,
        RequestTypeEnum.get, undefined) as DataResponse;
      const d = resp.data as Record<string, string | null> & { name: string;
        values?: GitemValueView[] };
      newValues = d.values || [];
      indicatorName.value = d.name;
      indkey.value = d.indkey ?? '';
      indProfile.value = await buildProfile(d);
    }
    values.value = newValues;
    //新加的数字值补空行（已有键保留编辑中内容；被删的键留 targetMap 走红行消解）
    for (const v of newValues.filter((x) => x.valuetype === '3')) {
      if (!targetMap[v.valuekey]) { targetMap[v.valuekey] = { base: null, target: null, stretch: null }; }
    }
    //档分区同步刷新：保留同 opt 行进行中的编辑，新选项补「新增」行、被删选项/值转红行（F4b）
    const prevRows = JSON.parse(JSON.stringify(mapRows)) as Record<string, MapRow[]>;
    Object.keys(mapRows).forEach((k) => delete mapRows[k]);
    buildMapRows(null, prevRows);
    mapExpanded.value = mapExpanded.value || mapDeadCount.value > 0
      || optionValues.value.length > 0;
    emit('indChanged', indicatorId.value);
  } catch (e) {
    notice.byError((e as Error).message);
  }
};

/*-------------------------------- 保存 --------------------------------*/

/**TARGETJSON 序列化：剔除三档全空的条目与失效键；无有效键返回空串（服务端归一 NULL）*/
const buildTargetjson = (): string => {
  const out: Record<string, TargetTriple> = {};
  for (const [k, t] of Object.entries(targetMap)) {
    if (!values.value.some((v) => v.valuekey === k)) { continue; }
    if (t.base != null || t.target != null || t.stretch != null) {
      out[k] = { base: t.base, target: t.target, stretch: t.stretch };
    }
  }
  return Object.keys(out).length > 0 ? JSON.stringify(out) : '';
};

/**MAPJSON 序列化（F4b）：活值键×活档全量落键（含未改的默认档分）；bars 空不落键；空返回空串*/
const buildMapjson = (): string => {
  const out: Record<string, Record<string, { score: number; bars?: string }>> = {};
  for (const v of optionValues.value) {
    const entry: Record<string, { score: number; bars?: string }> = {};
    for (const r of mapRows[v.valuekey] || []) {
      if (r.dead || r.score == null) { continue; }
      entry[r.opt] = r.bars ? { score: r.score, bars: r.bars } : { score: r.score };
    }
    if (Object.keys(entry).length > 0) { out[v.valuekey] = entry; }
  }
  return Object.keys(out).length > 0 ? JSON.stringify(out) : '';
};

/**VETOJSON 序列化（跨级加减分）：按触发形态组 trigger（number 端空不落键）；
 * review=true 无 action；未配齐由 validate 拦截*/
const buildVetojson = (): string => {
  const trigger: Record<string, unknown> = { type: vetoForm.type, valueKey: vetoForm.valueKey };
  if (vetoForm.type === 'option') {
    trigger.optValue = vetoForm.optValue;
  } else {
    if (vetoForm.min != null) { trigger.min = vetoForm.min; }
    if (vetoForm.max != null) { trigger.max = vetoForm.max; }
  }
  const conf: Record<string, unknown> = { trigger };
  if (!vetoForm.review) {
    conf.action = { scope: vetoForm.scope, op: vetoForm.op, value: vetoForm.value };
  }
  conf.review = vetoForm.review;
  return JSON.stringify(conf);
};

const validate = (): boolean => {
  if (deadTargetKeys.value.length > 0) {
    notice.byError('三级目标值存在已失效的指标值行，请先删除红行再保存');
    return false;
  }
  //得分公式引用的本指标三级目标值必填（与后端方案校验 E5 同尺，前置到挂接编辑窗；
  //跨指标引用本窗无法配，由后端 E5 统一兜底）。漏填自动展开卡片并点名
  const missingTarget: string[] = [];
  for (const v of numericValues.value) {
    const need = requiredTarget.value[v.valuekey];
    if (!need) { continue; }
    const t = targetMap[v.valuekey];
    if (need.has('base') && t?.base == null) { missingTarget.push(`${v.name} 底线值`); }
    if (need.has('target') && t?.target == null) { missingTarget.push(`${v.name} 目标值`); }
    if (need.has('stretch') && t?.stretch == null) { missingTarget.push(`${v.name} 挑战值`); }
  }
  if (missingTarget.length > 0) {
    targetExpanded.value = true;
    notice.byError(`公式引用了三级目标值，请补填：${missingTarget.join('、')}`);
    return false;
  }
  if (mapDeadCount.value > 0) {
    notice.byError('档分覆盖存在已失效的选项行，请先删除红行再保存');
    return false;
  }
  //档分一刀切必填（P2-25）：活选项漏配/精度越界即拦——输入框同步标红（scoreErrOf），首处定位提示
  for (const v of optionValues.value) {
    const bad = (mapRows[v.valuekey] || []).find((r) => !r.dead && scoreErrOf(r) != null);
    if (bad) {
      mapExpanded.value = true;
      notice.byError(`选项「${bad.label}」${scoreErrOf(bad)}`);
      return false;
    }
  }
  if (vetoOn.value && triggerValues.value.length === 0) {
    //无选项/数字型值配不了触发条件（审查 L2 同口径：提前拦，不放行到服务端打回）
    notice.byError('该指标没有选项型或数字型值，无法配置加减分规则（请关闭规则开关后保存）');
    return false;
  }
  if (vetoOn.value && triggerValues.value.length > 0) {
    //控件级校验同源（红框已随 vetoErr 标出），notice 只报首处定位
    const firstErr = (['valueKey', 'optValue', 'range', 'scope', 'value'] as const)
      .map((f) => vetoErr(f)).find((e) => e != null);
    if (firstErr) {
      notice.byError(firstErr);
      return false;
    }
  }
  if (form.weight != null && (form.weight < 0 || form.weight > 100)) {
    notice.byError('指标权重须在 0~100 之间'); return false;
  }
  if (form.dynamicadd === '1' && !form.aggrfunc) {
    notice.byError('开启动态加行时必须选择行聚合方式'); return false;
  }
  if (form.dynamicadd === '1' && rowExpr.value) {
    //行公式本地闸（与后端 checkRowExpr 同尺子；远程真编译由编辑器"校验"按钮与后端保存闸兜底）
    const tplErr = rowEditorRef.value?.validate();
    if (tplErr) { notice.byError(tplErr); return false; }
  }
  //覆盖公式本地闸（动态行 expr 模式下该字段被引擎绕过且界面隐藏，跳过）：零延迟拦形态/存在性错，
  //远程真编译仍由编辑器"校验"按钮与后端保存闸兜底
  if (!(dynamicOn.value && isExprMode.value) && form.scoreformula.trim()) {
    const scoreErr = scoreEditorRef.value?.validate();
    if (scoreErr) { notice.byError(scoreErr); return false; }
  }
  return true;
};

const saveSubmit = () => {
  submitTried.value = true;//档分必填红框自本次提交起亮（填上即消）
  if (!validate()) { return; }
  const payload = {
    groupid: groupId.value,
    indid: indicatorId.value,
    weight: form.weight,
    dynamicadd: form.dynamicadd,
    aggrfunc: form.dynamicadd === '1' ? form.aggrfunc : null,
    targetjson: buildTargetjson(),
    mapjson: buildMapjson(),
    veto: vetoOn.value ? '1' : '0',
    vetojson: vetoOn.value ? buildVetojson() : '',
    //R13 挂接级得分公式覆盖（空串=清空回退指标库公式）；
    //动态行+自定义行公式时该项分被引擎绕过，强制清空防残留脏值（界面已隐藏）
    scoreformula: (dynamicOn.value && isExprMode.value) ? '' : (form.scoreformula.trim() || ''),
  };
  const url = mode.value === 'add' ? 'api/perfgitem' : 'api/perfgitem/' + editingId.value;
  const type = mode.value === 'add' ? RequestTypeEnum.post : RequestTypeEnum.put;
  farm2Request.submit(url, type, savingFlag, payload).then(() => {
    notice.bySuccess(mode.value === 'add' ? '已挂接' : '已保存');
    const savedGroup = groupId.value;
    isOpen.value = false;
    emit('saved', savedGroup);
  }).catch((msg: Error) => notice.byError(msg.message));
};

/*-------------------------------- 关闭（脏检查，规范件透传）--------------------------------*/
const onBeforeClose = (done: () => void) => {
  const close = () => { isOpen.value = false; done(); };
  if (dirty.value) {
    ElMessageBox.confirm('有未保存的修改，关闭将丢弃，确认？', '未保存', { type: 'warning' })
      .then(close).catch(() => {});
  } else {
    close();
  }
};

defineExpose({ openAdd, openEdit });
</script>

<style scoped>
.full {
  width: 100%;
}
/*分区卡底部补内边距（组件默认 padding-bottom 仅 2px，内容贴下缘）*/
.gitem-form :deep(.farm-dialog-section) {
  padding-bottom: 16px;
}
/*分区标题行：标题文本+右侧收起/展开链接*/
.fds-title-text {
  font-size: 14px;
}
.fds-toggle {
  margin-left: auto;
  font-weight: 400;
}
/*三级目标值收起态摘要行*/
.target-collapsed-hint {
  padding: 4px 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
/*公式要求目标值但仍有漏填：收起态用警示色提示*/
.target-collapsed-hint--req {
  color: var(--el-color-danger);
}
/*三级目标值表头必填红星*/
.req-star {
  color: var(--el-color-danger);
  font-style: normal;
  margin-left: 2px;
}
/*指标定义卡：表单式只读回显（与挂接属性卡同 el-form 行语言；ip-* 系列）*/
.ip-name {
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.ip-key {
  margin-left: 8px;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  font-weight: 400;
  color: var(--el-text-color-placeholder);
}
.ip-formula {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
  min-height: 28px;
  padding: 4px 8px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
}
/*得分公式人话分段（与覆盖公式编辑器 sfe-seg 同视觉；悬停 title 看原始占位符）*/
.ipf-seg {
  font-size: 12.5px;
}
.ipf-seg--text {
  color: var(--el-text-color-regular);
  font-family: ui-monospace, Menlo, Consolas, monospace;
}
.ipf-seg--var {
  background: var(--el-fill-color-dark);
  color: var(--el-text-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.ipf-seg--name {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.ipf-seg--fn {
  color: var(--el-color-primary);
  font-weight: 600;
}
.ipf-seg--bad {
  background: var(--el-color-danger-light-8);
  color: var(--el-color-danger);
  border-radius: 4px;
  padding: 1px 7px;
  word-break: break-all;
}
.ip-none {
  color: var(--el-text-color-placeholder);
}
.ip-content {
  flex: 1;
  min-width: 0;
  max-height: 120px;
  overflow: auto;
  border: 1px dashed var(--el-border-color-lighter);
  border-radius: 6px;
  padding: 6px 10px;
  font-size: 12px;
}
/*值定义单行回显（纯文本行，与上方属性行同语言；超出省略+悬停全文）*/
.ip-values {
  width: 100%;
}
.ip-value-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  min-height: 32px;
  white-space: nowrap;
}
.ip-required {
  color: var(--el-color-danger);
  font-style: normal;
  flex: none;
}
/*值名称突出展示（2026-10-29 真机拍板：粗体+主色蓝——指标值是配置锚点，与灰色元信息拉开层次）*/
.ip-value-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--el-color-primary);
  flex: none;
}
.ip-value-key {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  flex: none;
}
.ip-value-meta {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.num-sep {
  margin: 0 8px;
  color: var(--el-text-color-secondary);
}
/*辅助说明收进 info 图标（el-tooltip 悬浮展开），默认只显图标节省纵向空间（同指标表单口径）。
  vertical-align 兜底 label 槽（设计器面板非 .gitem-form 作用域也对齐文字中线）*/
.field-tip-icon {
  margin-left: 6px;
  font-size: 15px;
  vertical-align: -2px;
  /*全绩效域 ⓘ 统一 secondary 灰（2026-10-29 真机批：按钮旁/label 旁不得双色），hover 主色*/
  color: var(--el-text-color-secondary);
  cursor: help;
}
.field-tip-icon:hover {
  color: var(--el-color-primary);
}
/*label 槽内"文字+图标"垂直居中对齐（el-form-item label 默认行内布局，图标需 flex 容器兜底）*/
.gitem-form :deep(.el-form-item__label) {
  display: inline-flex;
  align-items: center;
}
.farm-dialog-section .fds-head .field-tip-icon {
  display: inline-flex;
  align-items: center;
}
/*三级目标值栅格：值名列｜三档输入｜单位/操作列*/
.target-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.4fr) 130px 130px 130px minmax(40px, auto);
  align-items: center;
  gap: 8px;
  width: 100%;
}
.target-head {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  padding-bottom: 4px;
  border-bottom: 1px dashed var(--el-border-color-lighter);
  margin-bottom: 6px;
}
.target-row {
  padding: 4px 0;
}
.target-label {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  overflow: hidden;
}
.target-key {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
.target-num {
  width: 130px;
}
/*三级目标值前台校验红框（提交后必填漏填标红，填对即消——与档分卡同口径）*/
.target-num--err :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}
.target-num--err :deep(.el-input__inner) {
  color: var(--el-color-danger);
}
.target-unit {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
/*失效键红行（消解引导：只能删行，值已不在指标定义里）*/
.target-row--dead {
  background: var(--el-color-danger-light-9);
  border: 1px solid var(--el-color-danger-light-5);
  border-radius: 8px;
  padding: 6px 8px;
}
.dead-icon {
  color: var(--el-color-danger);
}
.dead-name {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  color: var(--el-color-danger);
  font-weight: 600;
}
.dead-note {
  grid-column: span 2;
  font-size: 12px;
  color: var(--el-color-danger);
}
/*---------------- F4b：档分锚点/否决 ----------------*/
/*档分区按选项值分块*/
.map-block {
  margin-bottom: 10px;
}
.map-vname {
  display: flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
  font-size: 13px;
  margin: 6px 0 2px;
}
.map-vname--dead {
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
  border: 1px solid var(--el-color-danger-light-5);
  border-radius: 8px;
  padding: 6px 8px;
}
/*档分行栅格：档名｜档分输入｜描述输入（三列内联，2026-10-29 真机拍板弃折叠展开）*/
.map-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) 150px minmax(0, 1.3fr);
  align-items: center;
  gap: 8px;
  width: 100%;
}
.map-head {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  padding-bottom: 4px;
  border-bottom: 1px dashed var(--el-border-color-lighter);
}
.map-row {
  padding: 4px 0;
}
.map-row--dead {
  display: flex;/*覆盖栅格：红行单行布局，删除钮恒在行尾不分两行（2026-10-29 真机拍板）*/
  align-items: center;
  gap: 8px;
  background: var(--el-color-danger-light-9);
  border: 1px solid var(--el-color-danger-light-5);
  border-radius: 8px;
  padding: 6px 8px;
}
/*失效说明吃剩余宽度（超长省略），删除钮固定行尾*/
.map-row--dead .dead-note {
  flex: 1;
  min-width: 0;
  grid-column: auto;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.map-row--dead .el-button {
  flex: none;
}
.map-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  overflow: hidden;
  font-size: 13px;
}
.map-score {
  width: 150px;
}
/*档分前台校验红框（提交后空值/精度越界标红，填对即消——与后台同口径前置）*/
.map-score--err :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}
.map-score--err :deep(.el-input__inner) {
  color: var(--el-color-danger);
}
/*跨级加减分控件前台校验红框（下拉/数字框同款；提交后标红填对即消）*/
.veto-ctrl--err :deep(.el-select__wrapper),
.veto-ctrl--err :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}
.veto-ctrl--err :deep(.el-input__inner) {
  color: var(--el-color-danger);
}
/*描述内联输入：单行起步自动长高（≤4 行内折行消化，不横撑抽屉）*/
.map-bars {
  width: 100%;
}
.map-bars :deep(.el-textarea__inner) {
  min-height: 28px;
  line-height: 20px;
  padding: 3px 8px;
}
/*否决区：触发档位两级下拉并排；动作三选一；执行规则整句自然语言（从…中扣除 N 分 / 将…直接置为 N 分）*/
.veto-pair {
  display: flex;
  gap: 8px;
  width: 100%;
}
.veto-action-group {
  display: flex;
  gap: 16px;
}
.veto-exec {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: var(--el-text-color-regular);
}
.veto-scope {
  width: 150px;
}
.veto-num {
  width: 130px;
}
/*number 触发范围行：录入值 [下限] ~ [上限]；与上方下拉留行距（2026-10-29 真机反馈）*/
.veto-range {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  margin-top: 10px;
  font-size: 14px;
  color: var(--el-text-color-regular);
}
/*自定义行公式（P3-F0）：布局对齐组公式编辑器（先录入框、后按钮条）*/
.row-expr-box {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.row-expr-bar {
  display: flex;
  align-items: center;
  gap: 8px;
}
.row-expr-bar-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.row-expr-empty {
  font-size: 12px;
  color: var(--el-color-danger);
}
/*中性机制说明（非错误）：与窗内其他提示同灰，红色只留给真警告 .row-expr-empty*/
.row-expr-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
/*R13 覆盖得分公式（回显条+清除链接纵向排列）*/
.score-override-box {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
</style>
