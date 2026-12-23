<template>
  <el-dialog v-model="isOpen" :title="'节点配置 · ' + nodeTypeName"
    :width="nodetype === 'USER_FORM' ? '1000px' : '680px'" append-to-body
    :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="param-body" :class="{ 'param-body-start': nodetype === 'START' || nodetype === 'END' || nodetype === 'BIZ_ACTION' || nodetype === 'EVENT_TRIGGER' || nodetype === 'AI_NODE' || nodetype === 'VAR_SET' || nodetype === 'TIMER' }">
      <div class="param-config">
        <el-form label-width="110px">
      <el-form-item label="节点标题" required>
        <el-input v-model="localTitle" maxlength="32" />
      </el-form-item>

      <!--人工表单节点：办理动作与执行人-->
      <template v-if="nodetype === 'USER_FORM'">
        <el-divider content-position="left"></el-divider>
        <el-form-item label="表单按钮" required>
          <div class="actions-editor">
            <el-radio-group v-model="actionTplChoice" @change="(v: string) => applyActionTemplate(v)"
              class="actions-tpl">
              <el-radio value="SUBMIT">单按钮·提交</el-radio>
              <el-radio value="APPROVE">按钮组·同意/拒绝</el-radio>
              <el-radio value="CUSTOM">自定义</el-radio>
            </el-radio-group>
            <div v-for="(act, idx) in localParas.actions" :key="idx" class="action-row">
              <el-input v-model="act.label" placeholder="按钮名（如 同意）" maxlength="8" class="action-label-input"
                :disabled="actionTplChoice !== 'CUSTOM'" />
              <el-input v-model="act.value" placeholder="返回值（如 PASS）" maxlength="32" class="action-value-input"
                :disabled="actionTplChoice !== 'CUSTOM'" />
              <el-select v-if="localParas.countersign === '1'" v-model="act.vote"
                class="action-vote-select" placeholder="归类">
                <el-option label="同意类" value="approve" />
                <el-option label="否决类" value="reject" />
              </el-select>
              <el-button link type="danger" icon="Delete" :disabled="actionTplChoice !== 'CUSTOM' || actionCount <= 1"
                @click="removeAction(idx)" />
            </div>
            <el-button v-if="actionTplChoice === 'CUSTOM'" size="small" type="primary" plain icon="Plus"
              :disabled="actionCount >= 4" @click="addAction">添加按钮</el-button>
            <div class="field-tip">办理时点按钮即完成任务；≥2 个按钮时返回值写入决策变量 node.{{ currentNodeId }}.result，供条件连线判断
            </div>
          </div>
        </el-form-item>
        <el-divider content-position="left"></el-divider>
        <el-form-item label="执行人规则" required>
          <el-radio-group v-model="localParas.assigneeRule">
            <el-radio value="MANAGER">汇报对象</el-radio>
             <el-radio value="STARTER">发起人员</el-radio>
            <el-radio value="DUTY_UPORG">上级职务</el-radio>
            <el-radio value="USER">指定人员</el-radio>
            <el-radio value="ROLE">指定角色</el-radio>
            <el-radio value="POSITION">指定岗位</el-radio>
          </el-radio-group>
        </el-form-item>
        <!--相对规则基准来源：发起人(默认)/基准人员/基准岗位，三选一、互斥-->
        <el-form-item v-if="localParas.assigneeRule === 'MANAGER' || localParas.assigneeRule === 'DUTY_UPORG'"
          label="基准来源">
          <el-radio-group v-model="anchorKind">
            <el-radio value="starter">发起人</el-radio>
            <el-radio value="user">基准人员</el-radio>
            <el-radio value="position">基准岗位</el-radio>
          </el-radio-group>
        </el-form-item>
        <!--基准人员变量（U 型 + 发起人登录名）-->
        <el-form-item v-if="anchorKind === 'user'" label="基准人员">
          <div class="target-choose">
            <el-tag v-if="localParas.anchorUserVar" closable size="small"
              @close="localParas.anchorUserVar = ''">{{ localParas.anchorUserVar }}</el-tag>
            <el-button size="small" type="primary" plain
              @click="openAnchorUserChoose">{{ localParas.anchorUserVar ? '重选' : '选择变量' }}</el-button>
          </div>
        </el-form-item>
        <!--基准岗位变量（P 型）-->
        <el-form-item v-if="anchorKind === 'position'" label="基准岗位">
          <div class="target-choose">
            <el-tag v-if="localParas.anchorPositionVar" closable size="small"
              @close="localParas.anchorPositionVar = ''">{{ localParas.anchorPositionVar }}</el-tag>
            <el-button size="small" type="primary" plain
              @click="openAnchorPositionChoose">{{ localParas.anchorPositionVar ? '重选' : '选择变量' }}</el-button>
          </div>
        </el-form-item>
        <el-form-item v-if="(localParas.assigneeRule === 'MANAGER' || localParas.assigneeRule === 'DUTY_UPORG')"
          label=" ">
          <div class="field-tip">
            <template v-if="localParas.assigneeRule === 'MANAGER'">
              基准人员=此人的汇报对象；基准岗位=该岗位当前在任者的汇报对象；发起人=发起人的汇报对象；汇报对象取自 HR 汇报关系台账
            </template>
            <template v-else>
              基准人员=从其主岗机构起向上找目标职务；基准岗位=从该岗位所属机构起向上找；发起人=从发起人主岗机构起
            </template>
          </div>
        </el-form-item>
        <el-form-item v-if="localParas.assigneeRule === 'USER'" label="指定人员" required>
          <div class="target-choose">
            <el-tag v-for="key in currentAssigneeKeys" :key="key" closable size="small"
              @close="removeAssigneeKey(key)">{{ key }}</el-tag>
            <el-button size="small" type="primary" plain icon="User" @click="userChooseRef?.openWin(true)">选择人员
            </el-button>
          </div>
        </el-form-item>
        <el-form-item v-if="localParas.assigneeRule === 'ROLE'" label="指定角色" required>
          <div class="target-choose">
            <el-tag v-for="key in currentAssigneeKeys" :key="key" closable size="small"
              @close="removeAssigneeKey(key)">{{ roleName(key) }}</el-tag>
            <el-button size="small" type="primary" plain icon="Avatar" @click="roleChooseRef?.openWin()">选择角色
            </el-button>
          </div>
        </el-form-item>
        <el-form-item v-if="localParas.assigneeRule === 'POSITION'" label="指定岗位" required>
          <div class="target-choose">
            <el-tag v-for="key in currentAssigneeKeys" :key="key" closable size="small"
              @close="removeAssigneeKey(key)">{{ positionName(key) }}</el-tag>
            <el-button size="small" type="primary" plain icon="OfficeBuilding"
              @click="positionChooseRef?.openWin(true)">选择岗位
            </el-button>
          </div>
        </el-form-item>
        <el-form-item v-if="localParas.assigneeRule === 'DUTY_UPORG'" label="目标职务" required>
          <el-select v-model="localParas.dutyid" placeholder="选择职务（从发起人所在机构向上逐级找）" style="width: 100%" filterable>
            <el-option v-for="d in dutyOptions" :key="d.ID" :label="d.NAME" :value="d.ID" />
          </el-select>
          <div class="field-tip">从发起人任职机构沿机构树向上，找第一个有该职务在岗人员的机构（任一办理）</div>
        </el-form-item>
        <!--高级（默认收起；任一项已启用时打开参数窗自动展开）：会签/允许转办/任务预警 SLA-->
        <div class="advanced-toggle" @click="advancedOpen = !advancedOpen">
          <span class="advanced-pill">
            <el-icon class="advanced-arrow" :class="{ 'is-open': advancedOpen }">
              <ArrowRight />
            </el-icon>高级<span v-if="advancedSummary">（已启用 {{ advancedSummary }}）</span><span
              v-else>（会签 · 转办 · 预警）</span>
          </span>
        </div>
        <div v-show="advancedOpen">
        <el-form-item label="会签">
          <el-switch :model-value="localParas.countersign === '1'"
            @update:model-value="onToggleCountersign" />
          <div class="field-tip">开启后节点派给多人各自独立办理；关闭=任一人办理即结束；
          </div>
        </el-form-item>
        <template v-if="localParas.countersign === '1'">
          <el-form-item label="完成条件" required>
            <el-radio-group v-model="localParas.csMode">
              <el-radio value="VETO">一票否决
                <el-tooltip placement="top" :show-after="150">
                  <template #content>
                    全员同意才通过；任一人投否决立即收口，其余人待办作废。<br />
                    适合否决后无需再征求意见的审批。
                  </template>
                  <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </el-radio>
              <el-radio value="ALL">全员收齐
                <el-tooltip placement="top" :show-after="150">
                  <template #content>
                    必须等所有人办完才收口：零否决票=通过、有否决票=否决。<br />
                    出现否决也不终止，继续收集每人意见，适合评审/调研、意见需留痕归档。
                  </template>
                  <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </el-radio>
              <el-radio value="ANY">任一同意
                <el-tooltip placement="top" :show-after="150">
                  <template #content>
                    任一人同意即通过；全员办完仍无人同意才否决。<br />
                    适合多候选人中争取一人认可即可的场景。
                  </template>
                  <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </el-radio>
              <el-radio value="RATIO">比例通过
                <el-tooltip placement="top" :show-after="150">
                  <template #content>
                    同意数 ≥ 总数×比例（向上取整）即通过；<br />
                    剩余票数已不可能达标时提前否决。
                  </template>
                  <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </el-radio>
              <el-radio value="CUSTOM">表达式值
                <el-tooltip placement="top" :show-after="150">
                  <template #content>
                    自行编写通过/否决表达式，可引用会签统计 cs.total/approveCount/rejectCount/pending；<br />
                    两式都不成立且全员办完时按否决处理。
                  </template>
                  <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
                </el-tooltip>
              </el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="localParas.csMode === 'RATIO'" label="通过比例" required>
            <el-input v-model="localParas.csRatio" class="cs-ratio-input" maxlength="3">
              <template #append>%</template>
            </el-input>
            <div class="field-tip">1~100 整数；同意数 ≥ ceil(总数×比例/100) 即通过；例：3 人要 2 人同意填 66
            </div>
          </el-form-item>
          <el-form-item v-if="localParas.csMode === 'CUSTOM'" label="自定义" required>
            <div class="cs-expr-block">
              <div class="cs-expr-row">
                <span class="cs-expr-label">通过：</span>
                <el-input v-model="localParas.csPassExpr" type="textarea" :rows="2"
                  placeholder='如 cs.approveCount >= 2' />
                <el-button size="small" plain @click="openCsExprChoose('pass')">插入变量</el-button>
              </div>
              <div class="cs-expr-row">
                <span class="cs-expr-label">否决：</span>
                <el-input v-model="localParas.csRejectExpr" type="textarea" :rows="2"
                  placeholder="可空；空=不单独判否决" />
                <el-button size="small" plain @click="openCsExprChoose('reject')">插入变量</el-button>
              </div>
              <div class="field-tip">
                可用变量：cs.total 总数 / cs.approveCount 同意数 / cs.rejectCount 否决数 / cs.pending 待办数；
                两式都不成立且全员办完时按否决处理
              </div>
            </div>
          </el-form-item>
        </template>
        <el-divider content-position="left"></el-divider>
        <el-form-item label="允许转办">
          <el-switch :model-value="localParas.allowTransfer === '1'"
            @update:model-value="(v: boolean) => localParas.allowTransfer = v ? '1' : '0'" />
        </el-form-item>
        <!--v0.18.0 SLA：任务预警时长（从任务派发起算；两档可单配，双配时发布校验 预警≤超期）-->
        <el-form-item label="预警时长">
          <el-input-number v-model="localParas.warnHours" :min="0" :max="87600" :step="1"
            :precision="2" controls-position="right" style="width: 150px" />
          <span style="margin-left: 8px; color: var(--el-text-color-secondary)">小时</span>
          <div class="field-tip">任务派发后经该时长未办，发出临期事件（FLOW_TASK.WARN）；是否通知、通知谁由事件消息规则配置；0=不启用；支持小数（0.5=30分钟）</div>
        </el-form-item>
        <el-form-item label="超期时长">
          <el-input-number v-model="localParas.dueHours" :min="0" :max="87600" :step="1"
            :precision="2" controls-position="right" style="width: 150px" />
          <span style="margin-left: 8px; color: var(--el-text-color-secondary)">小时</span>
          <div class="field-tip">任务派发后经该时长未办，发出超期事件（FLOW_TASK.DUE）；可与预警时长单配；双配时预警须不大于超期（发布时校验）</div>
        </el-form-item>
        </div>
      </template>

      <!--结束节点：结果模板（结果文本自由表达，支持插入变量）-->
      <template v-if="nodetype === 'END'">
        <el-divider content-position="left"></el-divider>
        <el-form-item label="结果模板">
          <el-input ref="resultTplRef" v-model="localParas.resultTemplate" type="textarea"
            :rows="4" maxlength="500" show-word-limit
            placeholder="可选。支持 {变量key} 占位，如：{sys.starterName}的请假申请，审批通过" />
          <div class="result-tpl-ops">
            <el-button type="primary" plain size="small" icon="MagicStick"
              @click="beforeChooseResultVar">插入变量</el-button>
          </div>
          <div class="field-tip">办结查看时按当时数据渲染为结果说明；留空则以结束节点名称作为结果</div>
        </el-form-item>
      </template>

      <!--业务动作节点：选动作 + 参数映射（不绑表单）-->
      <template v-if="nodetype === 'BIZ_ACTION'">
        <el-divider content-position="left"></el-divider>
        <!--动作可后补配置：规划期允许只改标题先保存（未配置时画布节点红字警示，发布期仍硬拦）-->
        <el-form-item label="业务动作">
          <div class="biz-action-pick">
            <el-input :model-value="selectedBizAction?.title || ''" readonly placeholder="未选择"
              class="biz-action-input" />
            <el-button type="primary" plain icon="Menu" @click="openBizActionChoose">选择</el-button>
            <el-button v-if="selectedBizAction" link type="danger" icon="Close"
              @click="clearBizAction" />
          </div>
          <div v-if="selectedBizAction" class="field-tip">
            {{ selectedBizAction.actionKey }}：{{ selectedBizAction.description }}
          </div>
        </el-form-item>
        <template v-if="selectedBizAction && selectedBizAction.params.length > 0">
          <el-divider content-position="left"></el-divider>
          <el-form-item label="参数映射" required>
            <div class="biz-param-list">
              <div v-for="p in selectedBizAction.params" :key="p.name" class="biz-param-row">
                <span class="biz-param-name">
                  <el-icon v-if="p.required" title="必填" class="required-star"><StarFilled /></el-icon>
                  <span class="biz-param-label">{{ p.note }}</span>
                  <el-tag size="small" effect="plain" class="biz-param-vtype"
                    :title="paramTypeNote(p)">{{ paramTypeText(p) }}</el-tag>
                  <!--描述：点击弹出（非悬停）-->
                  <el-popover :width="280" trigger="click" placement="right">
                    <template #reference>
                      <el-icon class="biz-param-info"><InfoFilled /></el-icon>
                    </template>
                    <div class="param-info-pop">
                      <p><b>{{ p.note }}</b></p>
                      <p class="param-info-key">参数名：{{ p.name }}</p>
                      <p>类型：{{ paramTypeNote(p) }}{{ p.required ? '；必填' : '；选填' }}</p>
                      <p>{{ paramDefaultHint(p.name)
                        || (p.required ? '' : '未映射时按动作默认处理') }}</p>
                    </div>
                  </el-popover>
                </span>
                <div class="biz-param-choose" @click="openBizVarChoose(p.name)">
                  <span v-if="bizParamKey(p.name)" class="var-pick-label">{{ bizParamDisplay(p.name) }}</span>
                  <span v-else class="var-pick-placeholder">选择变量</span>
                </div>
                <el-button v-if="bizParamKey(p.name)" link type="danger" icon="Close"
                  @click="clearBizParam(p.name)" />
              </div>
            </div>
            <div class="field-tip">流程流转到该节点时立即执行动作；参数取自流程上下文变量；动作失败按失败分支走
            </div>
          </el-form-item>
        </template>
        <!--动态字段映射（动作声明 dynamicSchema 时）：档案字段 ← 流程变量；未映射字段不动 -->
        <template v-if="selectedBizAction && selectedBizAction.dynamicSchema">
          <el-divider content-position="left"></el-divider>
          <el-form-item label="字段映射">
            <div class="biz-dyn-list">
              <div v-for="(m, idx) in localParas.dynamicMappings" :key="idx"
                class="biz-dyn-row">
                <el-select v-model="m.target" filterable placeholder="档案字段"
                  class="biz-dyn-target" :disabled="isDynRequiredTarget(m.target)">
                  <el-option v-for="o in dynamicFieldOptions" :key="o.value"
                    :label="o.label" :value="o.value" :disabled="o.disabled" />
                </el-select>
                <div class="biz-dyn-source" @click="openDynSourceChoose(idx)">
                  <span v-if="m.source" class="var-pick-label">{{ dynSourceDisplay(idx) }}</span>
                  <span v-else class="var-pick-placeholder">{{ isDynRequiredTarget(m.target) ? '选变量（必填）' : '选变量（可空）' }}</span>
                </div>
                <el-select v-if="isMultiTarget(m.target)" v-model="m.mode"
                  class="biz-dyn-mode" title="写入模式">
                  <el-option label="覆盖" value="OVERWRITE" />
                  <el-option label="追加" value="APPEND" />
                </el-select>
                <el-tooltip content="勾选：来源变量为空时中止流程；不勾：空则跳过该字段"
                  placement="top">
                  <el-checkbox v-model="m.abortOnEmpty" size="small" class="biz-dyn-abort">
                    空则中止
                  </el-checkbox>
                </el-tooltip>
                <el-button v-if="!isDynRequiredTarget(m.target)" link type="danger" icon="Close"
                  @click="removeDynMapping(idx)" />
              </div>
              <el-button type="primary" plain size="small" icon="Plus"
                @click="addDynMapping">添加映射</el-button>
            </div>
            <div class="field-tip">仅映射字段写入目标（档案/台账等，随动作而定），其余保持不变；带 * 的必填字段已自动成行且不可移除；
              来源变量留空=不写入；附件/多选字段选「追加」可沉淀历次记录
            </div>
          </el-form-item>
        </template>
        <!--输出声明（只读）：动作成功后回写的流程变量，供下游条件/模板引用-->
        <template v-if="selectedBizAction && selectedBizAction.outputs.length > 0">
          <el-divider content-position="left"></el-divider>
          <el-form-item label="输出声明">
            <div class="biz-output-list">
              <div v-for="o in selectedBizAction.outputs" :key="o.name" class="biz-output-row">
                <el-tag size="small" class="biz-output-type" :title="vtypeNote(o.vtype)">
                  {{ o.vtype }}
                </el-tag>
                <span class="biz-output-name" :title="o.name">{{ o.name }}</span>
                <span class="biz-output-note" :title="o.note">{{ o.note }}</span>
              </div>
            </div>
            <div class="field-tip">动作成功后这些变量回写流程上下文；下游连线条件
            </div>
          </el-form-item>
        </template>
        <!--失败原因（只读说明）：节点级 node.<id>.error，动作失败时写入。
            恒显示（不依赖输出声明有无输出），样式复用输出声明行-->
        <template v-if="selectedBizAction">
          <el-divider content-position="left"></el-divider>
          <el-form-item label="失败原因">
            <div class="biz-output-list">
              <div class="biz-output-row">
                <el-tag size="small" class="biz-output-type">S</el-tag>
                <span class="biz-output-name" :title="'node.' + currentNodeId + '.error'">
                  node.{{ currentNodeId }}.error</span>
                <span class="biz-output-note" title="动作失败（含试运行模拟失败）时写入失败原因">
                  动作失败时写入失败原因</span>
              </div>
            </div>
            <div class="field-tip">失败分支的下游节点（如人工补救）
            </div>
          </el-form-item>
        </template>
      </template>

      <!--事件触发节点：选事件 + 对象ID/人员/主题内容模板 + 参数绑定（不绑表单）-->
      <template v-if="nodetype === 'EVENT_TRIGGER'">
        <el-divider content-position="left"></el-divider>
        <el-form-item label="事件" required>
          <div class="biz-action-pick">
            <el-input :model-value="selectedEvent
                ? selectedEvent.objectTitle + ' : ' + selectedEvent.actionTitle : ''"
              readonly placeholder="未选择" class="biz-action-input" />
            <el-button type="primary" plain icon="Menu" @click="openEventChoose">选择事件</el-button>
          </div>
          <div class="field-tip">流程流转到该节点时立即发布事件；流程生命周期事件（待办/完结/终止）不在可选范围
          </div>
        </el-form-item>

        <el-divider content-position="left"></el-divider>
        <el-form-item label="对象ID模板">
          <div class="tpl-inline">
            <el-input v-model="localParas.objectIdTpl" class="tpl-inline__input"
              placeholder="留空取流程实例ID；其他对象必填。支持 {变量key} 占位" />
            <el-button type="primary" plain icon="MagicStick" class="tpl-inline__btn"
              @click="beforeChooseEventObjectIdVar">插入变量</el-button>
          </div>
        </el-form-item>

        <el-divider content-position="left"></el-divider>
        <el-form-item>
          <template #label>
            <span class="op-label">
              操作人
              <el-tooltip placement="top">
                <template #content>
                  <div>事件触发是自动节点，不设办理人。</div>
                  <div>当前办理人 = 驱动当前自动推进段的人：流程起始段为发起人，
                    上一人工节点提交后的段为该提交人。</div>
                  <div>留空即以当前办理人作为事件操作人。</div>
                </template>
                <el-icon class="op-info-icon"><InfoFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <div class="biz-action-pick">
            <el-input v-model="localParas.operatorVar" class="biz-action-input"
              placeholder="留空=当前办理人；也可填用户key或 {变量key}" />
            <el-button type="primary" plain icon="MagicStick"
              @click="beforeChooseEventOperatorVar">插入变量</el-button>
          </div>
        </el-form-item>
        <el-form-item label="对象归属人">
          <div class="biz-action-pick">
            <el-input v-model="localParas.objectOwnerVar" class="biz-action-input"
              placeholder="缺省=该对象自身属主；可直接填用户key或 {变量key}" />
            <el-button type="primary" plain icon="MagicStick"
              @click="beforeChooseEventOwnerVar">插入变量</el-button>
          </div>
        </el-form-item>

        <el-divider content-position="left"></el-divider>
        <el-form-item label="主题模板">
          <div class="tpl-inline">
            <el-input ref="eventSubjectTplRef" v-model="localParas.eventSubjectTpl" type="textarea"
              :rows="2" maxlength="128" show-word-limit class="tpl-inline__input"
              placeholder="可选。支持 {变量key} 占位；留空走事件默认主题" />
            <el-button type="primary" plain icon="MagicStick" class="tpl-inline__btn"
              @click="beforeChooseEventSubjectVar">插入变量</el-button>
          </div>
        </el-form-item>
        <el-form-item label="内容模板">
          <div class="tpl-inline">
            <el-input ref="eventContentTplRef" v-model="localParas.eventContentTpl" type="textarea"
              :rows="4" maxlength="1000" show-word-limit class="tpl-inline__input"
              placeholder="可选。支持 {变量key} 占位；预发送通知事件必填" />
            <el-button type="primary" plain icon="MagicStick" class="tpl-inline__btn"
              @click="beforeChooseEventContentVar">插入变量</el-button>
          </div>
        </el-form-item>

        <template v-if="selectedEvent && selectedEvent.params.length > 0">
          <el-divider content-position="left"></el-divider>
          <el-form-item label="参数绑定" required>
            <div class="biz-param-list">
              <div v-for="p in selectedEvent.params" :key="p.key"
                class="biz-param-row event-param-row">
                <span class="biz-param-name" :title="p.title">
                  <el-icon title="必填" class="required-star"><StarFilled /></el-icon>
                  {{ p.title }}
                  <el-tag size="small" class="event-param-type">{{ p.type }}</el-tag>
                </span>
                <div class="biz-param-choose" @click="openEventParamVarChoose(p)">
                  <span v-if="eventBoundKey(p.key)" class="var-pick-label">
                    {{ eventParamDisplay(p.key) }}</span>
                  <span v-else class="var-pick-placeholder">选择变量</span>
                </div>
                <el-button v-if="eventBoundKey(p.key)" link type="danger" icon="Close"
                  @click="clearEventParam(p.key)" />
              </div>
            </div>
            <div class="field-tip">事件参数取自流程上下文变量，按参数规格做类型转换；失败则中止流程
            </div>
          </el-form-item>
        </template>
      </template>

      <!--定时等待节点：四种模式平级-->
      <template v-if="nodetype === 'TIMER'">
        <el-divider content-position="left"></el-divider>
        <el-form-item label="定时模式" required>
          <el-radio-group v-model="localParas.timerMode">
            <el-radio value="DELAY">延时等待</el-radio>
            <el-radio value="DATETIME">指定日期时间</el-radio>
            <el-radio value="DAILY">每日时刻</el-radio>
            <el-radio value="TEMPLATE">时间模板</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-divider content-position="left"></el-divider>
        <!--延时等待：数值 + 秒(仅试运行)/分/时/天-->
        <el-form-item v-if="localParas.timerMode === 'DELAY'" label="延时" required>
          <div class="biz-action-pick">
            <el-input v-model="localParas.delayTpl" class="biz-action-input"
              placeholder="正数；支持 {变量key}，渲染后须为正数" />
            <el-select v-model="localParas.delayUnit" class="timer-unit-select" title="单位">
              <el-option label="秒" value="S" />
              <el-option label="分" value="M" />
              <el-option label="时" value="H" />
              <el-option label="天" value="D" />
            </el-select>
            <el-button type="primary" plain icon="MagicStick"
              @click="beforeChooseTimerDelayVar">插入变量</el-button>
          </div>
          <div v-if="localParas.delayUnit === 'S'" class="timer-seconds-tip">
            「秒」单位仅试运行有效（试运行扫描间隔 5 秒）；正式发布前请改回分/时/天，否则无法发布
          </div>
          <div class="field-tip">进入节点后等待所填时长再自动继续；变量渲染后非法将走失败分支，无失败分支则中止流程
          </div>
        </el-form-item>

        <!--指定日期时间：内联可见选择器-->
        <el-form-item v-else-if="localParas.timerMode === 'DATETIME'" label="日期时间" required>
          <el-date-picker v-model="localParas.atTimeTpl" type="datetime"
            value-format="YYYYMMDDHHmmss" placeholder="选择日期时间" class="timer-datetime-pick" />
          <div class="field-tip">到达该绝对时间后自动继续；过去的在下一轮触发
          </div>
        </el-form-item>

        <!--每日时刻：HHmm，算该时刻下一次-->
        <el-form-item v-else-if="localParas.timerMode === 'DAILY'" label="每日时刻" required>
          <el-time-picker v-model="localParas.dailyTime" format="HH:mm"
            value-format="HHmm" placeholder="选择时刻" class="timer-daily-pick" />
          <div class="field-tip">每天到该时刻自动继续；当前时间已过则取明天该时刻
          </div>
        </el-form-item>

        <!--时间模板：开放式输入，严格格式校验-->
        <el-form-item v-else label="时间模板" required>
          <div class="tpl-inline">
            <el-input v-model="localParas.timeTemplate" class="tpl-inline__input"
              placeholder="yyyyMMddHHmmss；支持 {变量key}" />
            <el-button type="primary" plain icon="MagicStick" class="tpl-inline__btn"
              @click="beforeChooseTimerTplVar">插入变量</el-button>
          </div>
          <div class="field-tip">渲染后必须为 14 位数字时间编码 yyyyMMddHHmmss；非法将走失败分支，无失败分支则中止流程
          </div>
        </el-form-item>
      </template>

      <!--AI 节点：APP 智能应用 / CHAT 简单问答 双形态-->
      <template v-if="nodetype === 'AI_NODE'">
        <el-divider content-position="left"></el-divider>
        <el-form-item label="节点类型" required>
          <el-radio-group v-model="localParas.aiMode" @change="onAiModeChange">
            <el-radio value="APP">智能应用</el-radio>
            <el-radio value="CHAT">简单问答</el-radio>
          </el-radio-group>
        </el-form-item>

        <!--APP：选智能应用 + 槽位模板（与 CHAT 布局对称：一个选择器 + 两个模板框）-->
        <template v-if="localParas.aiMode === 'APP'">
          <el-form-item label="智能应用" required>
            <el-select v-model="localParas.appId" filterable placeholder="选择智能应用"
              :loading="aiAppsLoading" style="width: 100%">
              <el-option v-for="a in aiAppOptions" :key="a.keyid"
                :label="a.name + '（' + a.keyid + '）'" :value="a.keyid" />
            </el-select>
          </el-form-item>
          <el-form-item label="用户消息">
            <el-input :ref="(el: unknown) => setSlotTplRef('MSG_FROM_USER', el)"
              :model-value="localParas.inputs?.MSG_FROM_USER || ''"
              @update:model-value="(v: string) => updateSlotTpl('MSG_FROM_USER', v)"
              type="textarea" :rows="3" maxlength="1000"
              placeholder="如：请评估 {form_x.reason} 的风险，支持 {变量key} 占位；留空不灌入该槽" />
            <div class="result-tpl-ops">
              <el-button type="primary" plain size="small" icon="MagicStick"
                @click="beforeChooseAiSlotVar('MSG_FROM_USER')">插入变量</el-button>
            </div>
          </el-form-item>
          <el-form-item label="背景信息">
            <el-input :ref="(el: unknown) => setSlotTplRef('BG_INFO_FROM_USER', el)"
              :model-value="localParas.inputs?.BG_INFO_FROM_USER || ''"
              @update:model-value="(v: string) => updateSlotTpl('BG_INFO_FROM_USER', v)"
              type="textarea" :rows="2" maxlength="1000"
              placeholder="可选。背景资料模板，支持 {变量key} 占位；留空不灌入该槽" />
            <div class="result-tpl-ops">
              <el-button type="primary" plain size="small" icon="MagicStick"
                @click="beforeChooseAiSlotVar('BG_INFO_FROM_USER')">插入变量</el-button>
            </div>
          </el-form-item>
        </template>

        <!--CHAT：模型客户端 + 系统/用户提示词-->
        <template v-if="localParas.aiMode === 'CHAT'">
          <el-form-item label="模型客户端" required>
            <el-select v-model="localParas.llmClientId" filterable :loading="llmClientsLoading"
              style="width: 100%">
              <el-option label="~自动适配~" value="AUTO" />
              <el-option v-for="c in llmClientOptions" :key="c.id"
                :label="c.title + ':' + c.modelkey" :value="c.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="系统提示词">
            <el-input ref="aiSysTplRef" v-model="localParas.sysPrompt" type="textarea"
              :rows="2" maxlength="1000"
              placeholder="可选。角色/规则约束，支持 {变量key} 占位" />
            <div class="result-tpl-ops">
              <el-button type="primary" plain size="small" icon="MagicStick"
                @click="beforeChooseAiSysVar">插入变量</el-button>
            </div>
          </el-form-item>
          <el-form-item label="用户提示词" required>
            <el-input ref="aiUserTplRef" v-model="localParas.userPrompt" type="textarea"
              :rows="4" maxlength="2000" show-word-limit
              placeholder="必填。支持 {变量key} 占位" />
            <div class="result-tpl-ops">
              <el-button type="primary" plain size="small" icon="MagicStick"
                @click="beforeChooseAiUserVar">插入变量</el-button>
            </div>
          </el-form-item>
        </template>

        <el-divider content-position="left"></el-divider>
        <el-form-item label="输出模式" required>
          <el-radio-group v-model="localParas.outputMode" @change="onOutputModeChange">
            <el-radio value="TEXT">纯文本声明</el-radio>
            <el-radio value="JSON">JSON 解析</el-radio>
          </el-radio-group>
        </el-form-item>

        <!--TEXT：动态输出声明（可编辑行）-->
        <template v-if="localParas.outputMode === 'TEXT'">
          <el-form-item label="输出声明" required>
            <div class="ai-output-edit">
              <div v-for="(o, idx) in localParas.outputs" :key="idx" class="ai-output-edit-row">
                <el-input v-model="o.name" placeholder="输出名" maxlength="32" class="ai-out-name" />
                <el-select v-model="o.vtype" class="ai-out-vtype">
                  <el-option label="文本 S" value="S" />
                  <el-option label="数字 N" value="N" />
                  <el-option label="布尔 B" value="B" />
                </el-select>
                <el-input v-model="o.note" placeholder="说明" maxlength="30" class="ai-out-note" />
                <el-button link type="danger" icon="Delete"
                  :disabled="(localParas.outputs?.length || 0) <= 1"
                  @click="removeAiOutput(idx)" />
              </div>
            </div>
            <el-button size="small" type="primary" plain icon="Plus"
              :disabled="(localParas.outputs?.length || 0) >= 10" @click="addAiOutput">添加输出</el-button>
            <div class="field-tip">AI 整段返回写入 ai.{{ currentNodeId }}.输出名；N/B 无法转换按失败走失败边</div>
          </el-form-item>
        </template>

        <!--JSON：模板录入-->
        <template v-if="localParas.outputMode === 'JSON'">
          <el-form-item label="JSON 模板" required>
            <el-input v-model="localParas.jsonTemplate" type="textarea" :rows="6"
              placeholder='{"riskLevel":"","score":0,"pass":false}' />
            <div class="field-tip">
              key 限一层、合法标识符；类型由样例值推断（""→文本、数字、true/false→布尔）；实际返回多余 key 忽略、缺 key 跳过；无法解析走失败边
            </div>
          </el-form-item>
        </template>

        <!--高级：容错档（仅 JSON 模式）/超时节点级覆盖-->
        <el-divider content-position="left"></el-divider>
        <el-form-item label="高级">
          <div class="ai-advanced">
            <div v-if="localParas.outputMode === 'JSON'" class="ai-adv-row">
              <span class="ai-adv-label">容错档</span>
              <el-select v-model="localParas.tolerance" placeholder="默认（标准）" clearable
                class="ai-adv-control">
                <el-option label="严格" value="strict" />
                <el-option label="标准" value="standard" />
                <el-option label="宽松" value="lenient" />
              </el-select>
            </div>
            <div class="ai-adv-row">
              <span class="ai-adv-label">超时(秒)</span>
              <el-input v-model="localParas.nodeTimeout" placeholder="默认 60" maxlength="5"
                class="ai-adv-control" />
            </div>
          </div>
        </el-form-item>

        <!--失败原因（只读说明）-->
        <el-divider content-position="left"></el-divider>
        <el-form-item label="失败原因">
          <div class="biz-output-list">
            <div class="biz-output-row">
              <el-tag size="small" class="biz-output-type">S</el-tag>
              <span class="biz-output-name">node.{{ currentNodeId }}.error</span>
              <span class="biz-output-note" title="调用失败/超时/结果无法解析时写入">失败时写入失败原因</span>
            </div>
          </div>
          <div class="field-tip">失败分支的下游节点（如人工补救）可在变量树本节点下绑定/引用</div>
        </el-form-item>
      </template>

      <!--变量工具节点：赋值规则（零规则=纯流转/接线柱）-->
      <template v-if="nodetype === 'VAR_SET'">
        <el-divider content-position="left"></el-divider>
        <div style="padding: 0px 20px;">
          <div class="var-rule-list">
            <div v-for="(r, idx) in localParas.varRules" :key="idx" class="var-rule">
              <div class="var-rule__row">
                <el-input v-model="r.targetKey" placeholder="目标变量 key（手填新建，或点右侧选择已有）"
                  maxlength="64" class="var-rule__target">
                  <template #append>
                    <el-icon class="var-rule__target-search" title="选择已有变量（给它赋值）"
                      @click="openVarRuleTargetChoose(idx)"><Search /></el-icon>
                  </template>
                </el-input>
                <el-select v-model="r.vtype" class="var-rule__vtype" title="目标变量值类型">
                  <el-option label="文本 S" value="S" />
                  <el-option label="数字 N" value="N" />
                  <el-option label="布尔 B" value="B" />
                  <el-option label="用户 U" value="U" />
                  <el-option label="岗位 P" value="P" />
                  <el-option label="机构 O" value="O" />
                </el-select>
                <el-select v-model="r.mode" class="var-rule__mode" @change="onVarRuleModeChange(idx)">
                  <el-option label="复制变量" value="COPY" />
                  <el-option label="模板" value="TPL" />
                  <el-option label="常量" value="CONST" />
                </el-select>
                <el-button link type="danger" icon="Delete"
                  @click="localParas.varRules?.splice(idx, 1)" />
              </div>
              <!--值区：按模式渲染（复制=变量选择；模板=textarea+插变量；常量=输入框）-->
              <div v-if="r.mode === 'COPY'" class="var-rule__row">
                <div class="biz-param-choose var-rule__val" @click="openVarRuleSourceChoose(idx)">
                  <span v-if="r.sourceKey" class="var-pick-label">{{ r.sourceKey }}</span>
                  <span v-else class="var-pick-placeholder">选择来源变量</span>
                </div>
              </div>
              <template v-else-if="r.mode === 'TPL'">
                <el-input :ref="(el: unknown) => setVarRuleTplRef(idx, el)" class="var-rule__val"
                  :model-value="r.tpl || ''" @update:model-value="(v: string) => r.tpl = v"
                  type="textarea" :rows="2" maxlength="500"
                  placeholder="如：{form_a.name}的{form_a.type}申请，支持 {变量key} 占位" />
                <el-button class="var-rule__op" type="primary" plain size="small" icon="MagicStick"
                  @click="beforeChooseVarRuleTpl(idx)">插入变量</el-button>
              </template>
              <div v-else-if="r.mode === 'CONST'" class="var-rule__row">
                <el-input :model-value="r.value || ''" @update:model-value="(v: string) => r.value = v"
                  class="var-rule__val" maxlength="200" placeholder="固定值（如 web）" />
              </div>
            </div>
          </div>
          <el-button  type="primary"  icon="Plus" class="var-rule__add" style="width: 100%;"
            @click="addVarRule">添加规则</el-button>
          <div class="field-tip">
            <ul>
              <li>到达节点时按规则写入流程上下文（同键覆盖，供下游条件/模板引用）；</li>
              <li>不配置任何规则 = 纯流转（仅作连线引导）</li>
            </ul>
          </div>
        </div>
      </template>
        </el-form>
      </div>
      <!--右栏：节点专属表单预览+设计（仅 START/USER_FORM 1:1 绑定；其余节点含 TIMER 无表单）-->
      <div v-if="nodetype !== 'END' && nodetype !== 'BIZ_ACTION' && nodetype !== 'EVENT_TRIGGER' && nodetype !== 'AI_NODE' && nodetype !== 'VAR_SET' && nodetype !== 'TIMER'" class="form-preview">
        <div class="preview-head">
          <div class="preview-head-text">
            <span class="preview-title" :title="localParas.formName">
              表单预览{{ localParas.formName ? ' · ' + localParas.formName : '' }}
            </span>
            <span v-if="localParas.formKey" class="preview-key">{{ localParas.formKey }}</span>
          </div>
          <el-icon v-if="localParas.formDefineId" class="preview-refresh" title="刷新预览"
            @click="loadFormPreview">
            <Refresh />
          </el-icon>
        </div>
        <div class="preview-body" v-loading="previewLoading || inlineEnsuring">
          <Profile_fields_render v-if="localParas.formDefineId && previewGroups.length > 0"
            :groups="previewGroups" :disabled="true" />
          <el-empty v-else description="表单暂无字段（点下方「设计表单」添加）" :image-size="60" />
        </div>
        <div class="preview-ops">
          <el-button type="primary" size="small" plain icon="EditPen" class="preview-op-btn"
            :disabled="!localParas.formDefineId" @click="designForm">设计表单</el-button>
        </div>
      </div>
    </div>
    <template #footer>
      <el-button @click="isOpen = false">取消</el-button>
      <el-button type="primary" @click="confirm">确定</el-button>
    </template>

    <!--内联表单设计器（复用表单管理设计组件；字段级绑定回传 fieldBinds）-->
    <Formdesign_win ref="formDesignWinRef" :fieldBindsHandle="onFieldBinds"
      :detailBindsHandle="onDetailBinds" />
    <!--指定人员选择-->
    <Localuser_choose ref="userChooseRef" :chooseHandle="onUsersChosen" />
    <!--指定角色选择-->
    <Role_choose ref="roleChooseRef" :choosehandle="onRolesChosen" />
    <!--指定岗位选择-->
    <Hrposition_choose_win ref="positionChooseRef" :choosehandle="onPositionsChosen" />
    <!--END 结果模板插入变量-->
    <Flow_var_choose ref="resultVarChooseRef" :defineid="props.defineid"
      :choosehandle="onResultVarInsert" />
    <!--BIZ_ACTION 参数映射选变量（画布实时模式）-->
    <Flow_var_choose ref="bizVarChooseRef" :defineid="props.defineid" :livenodes="props.livenodes"
      :choosehandle="onBizVarChosen" />
    <!--BIZ_ACTION 动态字段映射来源变量（按目标字段类型过滤）-->
    <Flow_var_choose ref="dynVarChooseRef" :defineid="props.defineid" :livenodes="props.livenodes"
      :choosehandle="onDynSourceChosen" />
    <!--BIZ_ACTION 业务动作选择（分组+卡片）-->
    <Bizaction_choose ref="bizActionChooseRef" :choosehandle="onBizActionChosen" />
    <!--EVENT_TRIGGER 事件选择（分组→对象→动作）-->
    <Event_choose ref="eventChooseRef" :choosehandle="onEventChosen" />
    <!--EVENT_TRIGGER 参数绑定/人员变量选择（按 eventPickKind 路由）-->
    <Flow_var_choose ref="eventVarChooseRef" :defineid="props.defineid" :livenodes="props.livenodes"
      :choosehandle="onEventVarChosen" />
    <!--变量工具节点 COPY 选来源变量-->
    <Flow_var_choose ref="varRuleSourceRef" :defineid="props.defineid" :livenodes="props.livenodes"
      :choosehandle="onVarRuleSourceChosen" />
    <!--变量工具节点 目标选已有变量（全量；回填=给已有变量赋值）-->
    <Flow_var_choose ref="varRuleTargetRef" :defineid="props.defineid" :livenodes="props.livenodes"
      :choosehandle="onVarRuleTargetChosen" />
    <!--相对规则基准人员选择（U 型 + 发起人登录名）-->
    <Flow_var_choose ref="anchorUserChooseRef" :defineid="props.defineid" :livenodes="props.livenodes"
      :vtype-filter="['U']" :key-allowlist="['sys.starterKey']"
      :choosehandle="onAnchorUserChosen" />
    <!--相对规则基准岗位选择（P 型）-->
    <Flow_var_choose ref="anchorPositionChooseRef" :defineid="props.defineid" :livenodes="props.livenodes"
      :vtype-filter="['P']"
      :choosehandle="onAnchorPositionChosen" />
    <!--会签 CUSTOM 表达式变量插入：树顶固定「会签统计」cs.* 分组（非上下文变量，不经 loadAllVars）-->
    <Flow_var_choose ref="csExprChooseRef" :defineid="props.defineid" :livenodes="props.livenodes"
      :extra-groups="csStatGroups" :choosehandle="onCsExprChosen" />
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//流程节点参数弹窗（手写；START=节点表单绑定，USER_FORM=表单+办理按钮+执行人规则+转办）
//表单复用「表单管理」设计组件（决策：设计完自动绑定节点、独立存入表单管理）；
//执行人规则 6 种：MANAGER 直属上级/USER 指定人员/ROLE 指定角色/POSITION 指定岗位/STARTER 发起人/DUTY_UPORG 上级机构职务；
//办理按钮：默认单按钮提交，≥2 个按钮时返回值写决策变量 node.<节点ID>.result（条件连线判断，取代原驳回语义）。
import { computed, reactive, ref, watch, type PropType } from 'vue';
import type { Node } from '@vue-flow/core';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import Formdesign_win from '@/views/system/formdefine/components/formdesign_win.vue';
import Profile_fields_render from '@/views/system/empprofile/components/profile_fields_render.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import Role_choose from '@/views/system/role/role_choose.vue';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import Flow_var_choose from '@/components/datas/flow_var_choose.vue';
import Bizaction_choose from '@/components/datas/bizaction_choose.vue';
import type { BizActionMeta } from '@/components/datas/bizaction_choose.vue';
import Event_choose from './event_choose.vue';
import type { EventChooseParam, EventChooseResult } from './event_choose.vue';
import { InfoFilled, StarFilled, Search } from '@element-plus/icons-vue';
import type { FlowNodeParas } from './utils/flowTypes';

const props = defineProps({
  /**流程定义 ID（变量树/内联表单接口用） */
  defineid: { type: String, required: true },
  /**画布实时节点提供者（透传到内联表单设计器的变量树，与画布即时一致） */
  livenodes: { type: Function as unknown as PropType<(() => unknown[]) | null>, required: false, default: null },
});

const isOpen = ref(false);
const nodetype = ref('');
const localTitle = ref('');
const localParas = reactive<FlowNodeParas>({});
let currentNode: Node | null = null;

/**高级折叠区（会签/允许转办/SLA）：默认收起；任一项已启用时打开参数窗自动展开 */
const advancedOpen = ref(false);
const advancedSummary = computed(() => {
  const parts: string[] = [];
  if (localParas.countersign === '1') parts.push('会签');
  if (localParas.allowTransfer === '1') parts.push('转办');
  const sla: string[] = [];
  if ((localParas.warnHours ?? 0) > 0) sla.push(`临期${localParas.warnHours}h`);
  if ((localParas.dueHours ?? 0) > 0) sla.push(`超期${localParas.dueHours}h`);
  if (sla.length) parts.push(sla.join('·'));
  return parts.join(' · ');
});

const NODE_TYPE_NAMES: { [key: string]: string } = {
  START: '启动节点', USER_FORM: '人工表单节点', BIZ_ACTION: '业务动作节点',
  EVENT_TRIGGER: '事件触发节点',
  AI_NODE: 'AI 节点', VAR_SET: '业务流转节点', TIMER: '定时等待节点', END: '结束节点',
};
const nodeTypeName = computed(() => NODE_TYPE_NAMES[nodetype.value] || nodetype.value);

const openWin = (isOpenFlag: boolean, node: Node) => {
  currentNode = node;
  nodetype.value = (node.data?.nodetype as string) || '';
  localTitle.value = (node.data?.title as string) || '';
  //深拷贝参数，取消不回写
  Object.keys(localParas).forEach(k => delete localParas[k as keyof FlowNodeParas]);
  //清掉上一节点的参数显示标签缓存（仅当次打开有效；不清会串台显示成别的节点选的变量名）
  Object.keys(bizParamLabels).forEach(k => delete bizParamLabels[k]);
  Object.keys(dynSourceLabels).forEach(k => delete dynSourceLabels[k]);
  const rawParas = JSON.parse(JSON.stringify(node.data?.paras || {})) as FlowNodeParas & {
    taskType?: string; allowReject?: string; rejectTarget?: string;
  };
  //旧口径迁移：无 actions 时按 taskType 生成办理按钮（APPROVE→同意/拒绝按钮组，否则单提交按钮），剔除废弃字段
  if (nodetype.value === 'USER_FORM' && !rawParas.actions) {
    rawParas.actions = rawParas.taskType === 'INPUT'
      ? [{ label: '提交', value: '1' }]
      : [{ label: '同意', value: '1' }, { label: '拒绝', value: '2' }];
  }
  delete rawParas.taskType;
  delete rawParas.allowReject;
  delete rawParas.rejectTarget;
  Object.assign(localParas, rawParas);
  //高级区自动展开：任一项已启用/已配置时（防"配过被遗忘"），否则收起
  advancedOpen.value = localParas.countersign === '1' || localParas.allowTransfer === '1'
    || (localParas.warnHours ?? 0) > 0 || (localParas.dueHours ?? 0) > 0;
  //分类型名单初始化：已存 assigneeKeys 只属于当前规则，载入对应暂存，其余清空
  assigneeStash.USER = [];
  assigneeStash.ROLE = [];
  assigneeStash.POSITION = [];
  const rule0 = (localParas.assigneeRule || 'MANAGER') as 'USER' | 'ROLE' | 'POSITION';
  if (rule0 === 'USER' || rule0 === 'ROLE' || rule0 === 'POSITION') {
    assigneeStash[rule0] = [...(localParas.assigneeKeys || [])];
  }
  //TIMER 老数据/空配置防御：模式默认延时（旧 AT 值迁移为 DATETIME）、延时单位默认天
  if (nodetype.value === 'TIMER') {
    if (localParas.timerMode === 'AT') localParas.timerMode = 'DATETIME';
    if (!localParas.timerMode) localParas.timerMode = 'DELAY';
    if (!localParas.delayUnit) localParas.delayUnit = 'D';
  }
  //老数据兼容：VAR_SET 规则新增 vtype，缺失补默认文本 S（保证类型下拉正确回显）
  if (nodetype.value === 'VAR_SET' && localParas.varRules) {
    localParas.varRules.forEach(r => { if (!r.vtype) r.vtype = 'S'; });
  }
  //基准来源回显：按已存锚点字段（岗位优先，二者互斥），都无=发起人
  anchorKind.value = localParas.anchorPositionVar ? 'position'
    : localParas.anchorUserVar ? 'user' : 'starter';
  //模板选择初值：优先读持久化的 actionTpl（手选 CUSTOM 即使 value 与预设相同也保持）；
  //老数据无该字段时按按钮 value 序列兜底推导
  if (localParas.actionTpl === 'SUBMIT' || localParas.actionTpl === 'APPROVE'
      || localParas.actionTpl === 'CUSTOM') {
    actionTplChoice.value = localParas.actionTpl;
  } else {
    const vals = (localParas.actions || []).map(a => a.value).join(',');
    actionTplChoice.value = (localParas.actions || []).length === 1 && vals === '1' ? 'SUBMIT'
      : vals === '1,2' ? 'APPROVE' : 'CUSTOM';
    localParas.actionTpl = actionTplChoice.value;
  }
  isOpen.value = isOpenFlag;
  if (isOpenFlag) {
    loadRoleNames();
    loadDuties();
    //START/USER_FORM：打开即确保专属表单存在（1:1 自动绑定，幂等不重建）
    if (nodetype.value === 'START' || nodetype.value === 'USER_FORM') {
      ensureInlineForm();
    }
    if (nodetype.value === 'BIZ_ACTION') {
      if (!localParas.paramMap) {
        localParas.paramMap = {};
      }
      //动态映射行级老数据兜底：缺 mode 补覆盖、缺 abortOnEmpty 补 false
      localParas.dynamicMappings = (localParas.dynamicMappings || []).map(m => ({
        target: m.target || '',
        source: m.source || '',
        mode: m.mode || 'OVERWRITE',
        abortOnEmpty: !!m.abortOnEmpty,
      }));
      loadBizActions();
    } else {
      selectedBizAction.value = undefined;
      dynamicFields.value = [];
    }
    if (nodetype.value === 'EVENT_TRIGGER') {
      if (!localParas.eventParamMap) {
        localParas.eventParamMap = {};
      }
      loadEventSelection();
    } else {
      selectedEvent.value = undefined;
    }
    if (nodetype.value === 'AI_NODE') {
      if (!localParas.inputs) { localParas.inputs = {}; }
      loadAiAppOptions();
      loadLlmClientOptions();
    }
  }
};

//---------------- 相对规则基准来源（发起人/人员/岗位，互斥） ----------------
/**基准来源独立状态（不用 computed 双向同步 reactive 动态属性，避免视图不更新）；
 * watch 同步回 localParas 的两个互斥字段 */
const anchorKind = ref<'starter' | 'user' | 'position'>('starter');
watch(anchorKind, (kind) => {
  localParas.anchorUserVar = kind === 'user' ? (localParas.anchorUserVar || '') : '';
  localParas.anchorPositionVar = kind === 'position' ? (localParas.anchorPositionVar || '') : '';
});
const anchorUserChooseRef = ref<InstanceType<typeof Flow_var_choose>>();
const anchorPositionChooseRef = ref<InstanceType<typeof Flow_var_choose>>();
const openAnchorUserChoose = () => {
  anchorUserChooseRef.value?.openWin(true, localParas.anchorUserVar || undefined);
};
const openAnchorPositionChoose = () => {
  anchorPositionChooseRef.value?.openWin(true, localParas.anchorPositionVar || undefined);
};
const onAnchorUserChosen = (v: { key: string }) => {
  localParas.anchorUserVar = v.key;
};
const onAnchorPositionChosen = (v: { key: string }) => {
  localParas.anchorPositionVar = v.key;
};

//---------------- 业务动作（动作选择器 + 参数映射变量选择） ----------------
/**当前选中动作的元信息（描述/参数声明；选择器回传或打开时按 actionKey 回显） */
const selectedBizAction = ref<BizActionMeta | undefined>(undefined);
const bizActionChooseRef = ref<InstanceType<typeof Bizaction_choose>>();
const bizVarChooseRef = ref<InstanceType<typeof Flow_var_choose>>();
/**当前正在映射的动作参数名（变量选择回调写回用） */
let bizPickParam = '';
/**参数名→已选变量展示名（仅本次打开内有效；重开弹窗时回退显示变量 key） */
const bizParamLabels = reactive<{ [paramName: string]: string }>({});

/**拉动作清单：按当前 actionKey 回显选中项（无匹配=动作已注销，按未配置待重选） */
const loadBizActions = () => {
  farm2Request.submit('api/flownode/bizactions', RequestTypeEnum.get, null, undefined)
    .then((response) => {
      const list = (response.data as BizActionMeta[]) || [];
      selectedBizAction.value = list.find(a => a.actionKey === localParas.actionKey);
      //动态映射目标字段（按动作 schema 实时拉取已发布表单字段）
      if (selectedBizAction.value?.dynamicSchema) {
        loadDynamicFields(selectedBizAction.value.dynamicSchema);
      } else {
        dynamicFields.value = [];
      }
      //刷新后标签缓存为空：按本节点已绑定的变量 key 反查中文名回填
      backfillParamLabels();
    }).catch((msg: string) => notice.byError(msg));
};

/**收集本节点参数映射与动态映射引用的变量 key，从变量树反查 label 回填到显示缓存 */
const backfillParamLabels = () => {
  const keys = [
    ...Object.values(localParas.paramMap || {}).map(k => String(k).trim()),
    ...(localParas.dynamicMappings || []).map(m => String(m.source || '').trim()),
  ].filter(Boolean);
  if (!keys.length) return;
  //画布实时聚合（与变量选择窗同源；含每个叶子 key→label）
  const live = props.livenodes
    ? farm2Request.submit('api/flownode/loadAllVars', RequestTypeEnum.post, null,
      { defineid: props.defineid, nodes: props.livenodes() })
    : farm2Request.submit('api/flownode/loadAllVars?defineid=' + props.defineid,
      RequestTypeEnum.get, null, undefined);
  live.then((response) => {
    const labelByKey: Record<string, string> = {};
    const walk = (nodes: unknown[]) => {
      for (const n of nodes) {
        const node = n as { key?: string; label?: string; children?: unknown[] };
        //同一 key 可能在多个节点回显、label 不同：保留最先出现的，不被后面覆盖
        if (node.key && node.label && !(node.key in labelByKey)) {
          labelByKey[node.key] = node.label;
        }
        if (node.children) walk(node.children);
      }
    };
    walk((response.data as unknown[]) || []);
    //按 paramMap 反向回填：参数名→对应 key 的中文名
    for (const [paramName, varkey] of Object.entries(localParas.paramMap || {})) {
      const label = labelByKey[String(varkey)];
      if (label) bizParamLabels[paramName] = label;
    }
    //动态映射按 source key 回填（dynSourceLabels 以 source 为键，与行序无关）
    for (const m of localParas.dynamicMappings || []) {
      const label = labelByKey[String(m.source)];
      if (label) dynSourceLabels[String(m.source)] = label;
    }
  }).catch(() => { });
};

const openBizActionChoose = () => {
  bizActionChooseRef.value?.openWin(true);
};

/**选择器回传：换动作后旧参数名/字段口径可能已变，清空全部映射避免跨业务脏写 */
const onBizActionChosen = (action: BizActionMeta) => {
  localParas.actionKey = action.actionKey;
  selectedBizAction.value = action;
  localParas.paramMap = {};
  localParas.dynamicMappings = [];
  Object.keys(bizParamLabels).forEach(k => delete bizParamLabels[k]);
  Object.keys(dynSourceLabels).forEach(k => delete dynSourceLabels[k]);
  if (action.dynamicSchema) {
    loadDynamicFields(action.dynamicSchema);
  } else {
    dynamicFields.value = [];
  }
};

const clearBizAction = () => {
  localParas.actionKey = '';
  localParas.paramMap = {};
  localParas.dynamicMappings = [];
  selectedBizAction.value = undefined;
  dynamicFields.value = [];
  Object.keys(bizParamLabels).forEach(k => delete bizParamLabels[k]);
  Object.keys(dynSourceLabels).forEach(k => delete dynSourceLabels[k]);
};

/**选填参数未映射时的默认口径提示（按参数名；无=空串） */
const paramDefaultHint = (paramName: string): string => {
  if (paramName === 'eventdate') return '未映射 = 执行当天';
  if (paramName === 'positioncode') return '未映射 = 不定岗';
  if (paramName === 'orgid') return '未映射：有岗位时取岗位机构，无岗位则该动作失败';
  return '';
};

const bizParamKey = (paramName: string): string =>
  localParas.paramMap?.[paramName] || '';
const bizParamDisplay = (paramName: string): string =>
  bizParamLabels[paramName] || bizParamKey(paramName);

const openBizVarChoose = (paramName: string) => {
  bizPickParam = paramName;
  const declared = selectedBizAction.value?.params.find(p => p.name === paramName);
  //多值参数（multiType，如附件）：按同类多值字段过滤（与动态映射 source 同口径）
  if (declared?.multiType) {
    bizVarChooseRef.value?.openWin(true, bizParamKey(paramName) || undefined, {
      multi: true, multiType: declared.multiType,
    });
    return;
  }
  //按参数声明 vtype 过滤可绑变量（防 positioncode 误绑 sys.startTime 类事故）；
  //U 型参数额外放行 sys.starterKey（sys 变量统一标 S，但其语义是登录名，与锚点人员同款）
  const vtype = declared?.vtype;
  bizVarChooseRef.value?.openWin(true, bizParamKey(paramName) || undefined, {
    vtypeFilter: vtype ? [vtype] : null,
    keyAllowlist: vtype === 'U' ? ['sys.starterKey'] : null,
  });
};

const onBizVarChosen = (v: { key: string; label: string }) => {
  if (!localParas.paramMap) {
    localParas.paramMap = {};
  }
  localParas.paramMap[bizPickParam] = v.key;
  bizParamLabels[bizPickParam] = v.label;
};

const clearBizParam = (paramName: string) => {
  if (localParas.paramMap) {
    delete localParas.paramMap[paramName];
  }
  delete bizParamLabels[paramName];
};

//---------------- 动态字段映射（目标 schema 字段 ← 上下文变量） ----------------
interface DynamicFieldView {
  fieldkey: string; name: string; fieldtype: string;
  required: boolean; multi: boolean; groupName: string;
}
/**当前动作 schema 的目标字段清单 */
const dynamicFields = ref<DynamicFieldView[]>([]);
const dynVarChooseRef = ref<InstanceType<typeof Flow_var_choose>>();
let dynPickIdx = -1;
/**来源变量 key→展示名（选择时写入；重开窗口经 backfillParamLabels 反查回填） */
const dynSourceLabels = reactive<{ [key: string]: string }>({});

/**拉目标 schema 字段清单；必填字段自动补为映射行（直接展示，不待用户手动添加） */
const loadDynamicFields = (schemaKey: string) => {
  farm2Request.submit('api/flownode/dynamicfields?schemaKey=' + encodeURIComponent(schemaKey),
    RequestTypeEnum.get, null, undefined)
    .then((response) => {
      dynamicFields.value = (response.data as DynamicFieldView[]) || [];
      ensureRequiredMappings();
    }).catch((msg: string) => { dynamicFields.value = []; notice.byError(msg); });
};

/**必填目标字段无条件成行（不可删/不可改目标）；已有该 target 的行不重复补 */
const ensureRequiredMappings = () => {
  if (!localParas.dynamicMappings) localParas.dynamicMappings = [];
  const existing = new Set(localParas.dynamicMappings.map(m => m.target));
  for (const f of dynamicFields.value) {
    if (f.required && !existing.has(f.fieldkey)) {
      localParas.dynamicMappings.push(
        { target: f.fieldkey, source: '', mode: 'OVERWRITE', abortOnEmpty: false });
    }
  }
};

const addDynMapping = () => {
  if (!localParas.dynamicMappings) localParas.dynamicMappings = [];
  localParas.dynamicMappings.push(
    { target: '', source: '', mode: 'OVERWRITE', abortOnEmpty: false });
};

const removeDynMapping = (idx: number) => {
  localParas.dynamicMappings?.splice(idx, 1);
};

const findDynamicField = (target: string) =>
  dynamicFields.value.find(f => f.fieldkey === target);

const isMultiTarget = (target: string) => !!findDynamicField(target)?.multi;

const isDynRequiredTarget = (target: string) => !!findDynamicField(target)?.required;

/**字段下拉选项（带分组名/必填标记；已失效 target 补 disabled 占位项） */
const dynamicFieldOptions = computed(() => {
  const options = dynamicFields.value.map(f => ({
    value: f.fieldkey,
    label: (f.groupName ? '（' + f.groupName + '）' : '') + f.name + (f.required ? ' *' : ''),
    disabled: false,
  }));
  const valid = new Set(dynamicFields.value.map(f => f.fieldkey));
  (localParas.dynamicMappings || []).forEach(m => {
    if (m.target && !valid.has(m.target)) {
      options.push({ value: m.target, label: '（已失效）' + m.target, disabled: true });
    }
  });
  return options;
});

const dynSourceDisplay = (idx: number): string => {
  const m = localParas.dynamicMappings?.[idx];
  return dynSourceLabels[m?.source || ''] || m?.source || '';
};

/**打开来源变量选择：多值目标只放行同类 multi 叶子；标量目标按字段 vtype 过滤 */
const openDynSourceChoose = (idx: number) => {
  const m = localParas.dynamicMappings?.[idx];
  if (!m || !m.target) { notice.byError('请先选择档案字段'); return; }
  const field = findDynamicField(m.target);
  if (!field) { notice.byError('目标字段已失效，请重新选择'); return; }
  dynPickIdx = idx;
  const sourceVtype = field.fieldtype === '3' ? 'N'
    : field.fieldtype === '9' ? 'U'
    : field.fieldtype === '10' ? 'P' : 'S';
  const opts: {
    vtypeFilter?: string[] | null; multi?: boolean | null;
    multiType?: string | null; keyAllowlist?: string[] | null;
  } = field.multi
    ? { multi: true, multiType: field.fieldtype }
    : {
        vtypeFilter: [sourceVtype],
        keyAllowlist: field.fieldtype === '9' ? ['sys.starterKey'] : null,
      };
  dynVarChooseRef.value?.openWin(true, m.source || undefined, opts);
};

const onDynSourceChosen = (v: { key: string; label: string }) => {
  const list = localParas.dynamicMappings;
  if (!list || !list[dynPickIdx]) return;
  list[dynPickIdx].source = v.key;
  dynSourceLabels[v.key] = v.label;
};

/**输出类型标签的说明（S/N/B/U/P 含义） */
const vtypeNote = (vtype: string): string => {
  const map: Record<string, string> = {
    S: '文本', N: '数字', B: '布尔', U: '用户（登录名）', P: '岗位（编码）', O: '机构（ID）',
  };
  return map[vtype] || vtype;
};

/**多值参数的字段类型中文名（multiType：表单字段类型口径，7=附件） */
const multiTypeNote = (multiType: string): string => {
  const map: Record<string, string> = { '6': '字典多选', '7': '附件', '12': '选项多选' };
  return map[multiType] || multiType;
};

/**参数行徽标文本：多值参数显示「多值·附件」，标量显示 vtype */
const paramTypeText = (p: { vtype: string; multiType?: string }): string => {
  return p.multiType ? '多值·' + multiTypeNote(p.multiType) : p.vtype;
};

/**参数类型完整说明（popover 用）：多值参数注明可绑同类多值表单字段 */
const paramTypeNote = (p: { vtype: string; multiType?: string }): string => {
  return p.multiType
    ? multiTypeNote(p.multiType) + '多值（可绑定同类多值表单字段）'
    : vtypeNote(p.vtype);
};

//---------------- 事件触发节点（事件选择 + 参数绑定/人员/模板） ----------------
/**cascade 原始结构（仅本块取数用） */
interface EventCascadeParam { key: string; title: string; type: string }
interface EventCascadeAction { title: string; key: string; params: EventCascadeParam[] }
interface EventCascadeObject { key: string; title: string; actions: EventCascadeAction[] }
interface EventCascadeGroup { group: string; title: string; objects: EventCascadeObject[] }

/**当前选中事件（含参数规格；选择器回传或打开时按 cascade 回显） */
const selectedEvent = ref<EventChooseResult | undefined>(undefined);
const eventChooseRef = ref<InstanceType<typeof Event_choose>>();
const eventVarChooseRef = ref<InstanceType<typeof Flow_var_choose>>();
/**当前变量选择用途：参数绑定（记参数名）/各模板插入 */
let eventPickKind: 'param'
  | 'tplOperator' | 'tplOwner'
  | 'tplObjectId' | 'tplSubject' | 'tplContent'
  | 'tplTimerDelay' | 'tplTimerTpl' = 'param';
let eventPickParam = '';
/**参数名→已选变量展示名（仅本次打开有效；重开回退显示变量 key） */
const eventParamLabels = reactive<{ [paramName: string]: string }>({});
/**模板插入的光标位置 */
let eventTplPos = -1;
/**主题/内容 textarea 引用（取光标位置用） */
const eventSubjectTplRef = ref();
const eventContentTplRef = ref();

/**打开时按已存事件身份从 cascade 回显（无匹配=事件已注销，待重选） */
const loadEventSelection = () => {
  farm2Request.submit('api/eventlog/cascade', RequestTypeEnum.post, null, {})
    .then((response) => {
      const objKey = localParas.eventObject;
      const actKey = localParas.eventAction;
      //事件不再默认：未显式选择即无选中
      if (!objKey || !actKey) {
        selectedEvent.value = undefined;
        return;
      }
      const groups = (response.data as EventCascadeGroup[]) || [];
      for (const g of groups) {
        const obj = g.objects.find(o => o.key === objKey);
        const act = obj?.actions.find(a => a.key === actKey);
        if (obj && act) {
          selectedEvent.value = {
            object: obj.key, objectTitle: obj.title,
            action: act.key, actionTitle: act.title, params: act.params || [],
          };
          return;
        }
      }
      selectedEvent.value = undefined;
    }).catch((msg: string) => notice.byError(msg));
};

const openEventChoose = () => {
  eventChooseRef.value?.openWin(true);
};

/**事件选择器回传：换事件后参数规格可能已变，清空绑定避免脏绑定 */
const onEventChosen = (event: EventChooseResult) => {
  localParas.eventObject = event.object;
  localParas.eventAction = event.action;
  selectedEvent.value = event;
  localParas.eventParamMap = {};
  Object.keys(eventParamLabels).forEach(k => delete eventParamLabels[k]);
};

const eventBoundKey = (paramName: string): string =>
  localParas.eventParamMap?.[paramName] || '';
const eventParamDisplay = (paramName: string): string =>
  eventParamLabels[paramName] || eventBoundKey(paramName);

/**参数绑定选变量：按参数规格类型过滤变量 */
const openEventParamVarChoose = (p: EventChooseParam) => {
  eventPickKind = 'param';
  eventPickParam = p.key;
  const vtype = eventSpecVtype(p.type);
  eventVarChooseRef.value?.openWin(true, eventBoundKey(p.key) || undefined, {
    vtypeFilter: vtype ? [vtype] : null,
  });
};

/**操作人/归属人模板插入变量（U 型；额外放行 sys.starterKey；插入为 {key} 占位，
 *  也可不点按钮直接手填用户key） */
const beforeChooseEventOperatorVar = () => {
  eventPickKind = 'tplOperator';
  eventTplPos = -1;
  eventVarChooseRef.value?.openWin(true, undefined, {
    vtypeFilter: ['U'], keyAllowlist: ['sys.starterKey'],
  });
};
const beforeChooseEventOwnerVar = () => {
  eventPickKind = 'tplOwner';
  eventTplPos = -1;
  eventVarChooseRef.value?.openWin(true, undefined, {
    vtypeFilter: ['U'], keyAllowlist: ['sys.starterKey'],
  });
};

const onEventVarChosen = (v: { key: string; label: string }) => {
  if (eventPickKind === 'param') {
    if (!localParas.eventParamMap) {
      localParas.eventParamMap = {};
    }
    localParas.eventParamMap[eventPickParam] = v.key;
    eventParamLabels[eventPickParam] = v.label;
    return;
  }
  //模板插入：人员模板追加（单行），其余按记录光标写入 {key}
  const placeholder = '{' + v.key + '}';
  if (eventPickKind === 'tplOperator') {
    localParas.operatorVar = (localParas.operatorVar || '') + placeholder;
  } else if (eventPickKind === 'tplOwner') {
    localParas.objectOwnerVar = (localParas.objectOwnerVar || '') + placeholder;
  } else if (eventPickKind === 'tplObjectId') {
    localParas.objectIdTpl = insertAtPos(localParas.objectIdTpl || '', eventTplPos, placeholder);
  } else if (eventPickKind === 'tplSubject') {
    localParas.eventSubjectTpl = insertAtPos(localParas.eventSubjectTpl || '', eventTplPos, placeholder);
  } else if (eventPickKind === 'tplContent') {
    localParas.eventContentTpl = insertAtPos(localParas.eventContentTpl || '', eventTplPos, placeholder);
  } else if (eventPickKind === 'tplTimerDelay') {
    localParas.delayTpl = (localParas.delayTpl || '') + placeholder;
  } else if (eventPickKind === 'tplTimerTpl') {
    localParas.timeTemplate = (localParas.timeTemplate || '') + placeholder;
  }
  eventTplPos = -1;
};

//---------------- TIMER 定时等待节点 ----------------
/**延时数值插入变量（单行直接追加；fnDocs:false——纯数值位插函数表达式会运行期溢出失败） */
const beforeChooseTimerDelayVar = () => {
  eventPickKind = 'tplTimerDelay';
  eventTplPos = -1;
  eventVarChooseRef.value?.openWin(true, undefined, { fnDocs: false });
};
/**时间模板插入变量 */
const beforeChooseTimerTplVar = () => {
  eventPickKind = 'tplTimerTpl';
  eventTplPos = -1;
  eventVarChooseRef.value?.openWin(true);
};

/**光标处插入（无光标位置则追加） */
const insertAtPos = (current: string, pos: number, placeholder: string): string =>
  pos >= 0 && pos <= current.length
    ? current.slice(0, pos) + placeholder + current.slice(pos)
    : current + placeholder;

const clearEventParam = (paramName: string) => {
  if (localParas.eventParamMap) {
    delete localParas.eventParamMap[paramName];
  }
  delete eventParamLabels[paramName];
};

/**事件参数规格类型 → 流程变量 vtype（DATETIME 以 time14 字符串承载） */
const eventSpecVtype = (specType: string): string => {
  if (specType === 'INT' || specType === 'LONG' || specType === 'DECIMAL') {
    return 'N';
  }
  if (specType === 'BOOL') {
    return 'B';
  }
  return 'S';
};

/**对象ID模板插入变量（单行输入，直接追加） */
const beforeChooseEventObjectIdVar = () => {
  eventPickKind = 'tplObjectId';
  eventTplPos = -1;
  eventVarChooseRef.value?.openWin(true);
};
const beforeChooseEventSubjectVar = () => {
  eventPickKind = 'tplSubject';
  const ta = eventSubjectTplRef.value?.textarea as HTMLTextAreaElement | undefined;
  eventTplPos = ta?.selectionStart ?? -1;
  eventVarChooseRef.value?.openWin(true);
};
const beforeChooseEventContentVar = () => {
  eventPickKind = 'tplContent';
  const ta = eventContentTplRef.value?.textarea as HTMLTextAreaElement | undefined;
  eventTplPos = ta?.selectionStart ?? -1;
  eventVarChooseRef.value?.openWin(true);
};

//---------------- AI 节点（APP/CHAT 双形态） ----------------

interface AiAppOption { keyid: string; name: string }
const aiAppOptions = ref<AiAppOption[]>([]);
const aiAppsLoading = ref(false);
/**加载可引用智能应用（aiAppRunner/allApp，与 AI 对话页同源） */
const loadAiAppOptions = () => {
  aiAppsLoading.value = true;
  farm2Request.submit('api/aiAppRunner/allApp', RequestTypeEnum.post, null, {})
    .then((resp) => { aiAppOptions.value = (resp.data as AiAppOption[]) || []; })
    .catch((m: string) => notice.byError(m))
    .finally(() => { aiAppsLoading.value = false; });
};

interface LlmClientOption { id: string; title: string; modelkey: string; funckey?: string }
const llmClientOptions = ref<LlmClientOption[]>([]);
const llmClientsLoading = ref(false);
/**加载可用对话模型客户端 */
const loadLlmClientOptions = () => {
  llmClientsLoading.value = true;
  farm2Request.submit('api/llmclient/ableClients', RequestTypeEnum.post, null,
    { key: 'FUNCKEY', value: 'TALK' })
    .then((resp) => {
      llmClientOptions.value = ((resp.data as LlmClientOption[]) || [])
        .filter((c) => c.funckey === 'TALK');
    })
    .catch(() => { })
    .finally(() => { llmClientsLoading.value = false; });
};

//APP 槽位输入（纯模板：{变量key} 占位，渲染后灌槽；内容清空即删除条目，等同未配置）
let aiPickSlot = '';
//模板录入（textarea 值 + 光标处插入变量）
const slotTplRefs: { [slot: string]: { textarea?: HTMLTextAreaElement } | null } = {};
const setSlotTplRef = (slot: string, el: unknown) => {
  slotTplRefs[slot] = el as { textarea?: HTMLTextAreaElement } | null;
};
const updateSlotTpl = (slot: string, val: string) => {
  if (!localParas.inputs) { localParas.inputs = {}; }
  if (val.trim()) {
    localParas.inputs[slot] = val;
  } else {
    delete localParas.inputs[slot];
  }
};
let aiSlotTplPos = -1;
const beforeChooseAiSlotVar = (slot: string) => {
  const ta = slotTplRefs[slot]?.textarea;
  aiSlotTplPos = ta?.selectionStart ?? -1;
  aiPickSlot = slot;
  varInsertTarget.value = 'aiSlotTpl';
  resultVarChooseRef.value?.openWin(true);
};

/**形态切换：初始化对应容器（保留已选内容，不重置其它字段） */
const onAiModeChange = (mode: string | number | boolean | undefined) => {
  const m = String(mode);
  if (m === 'APP' && !localParas.inputs) { localParas.inputs = {}; }
};
/**输出模式切换：TEXT 确保声明行、JSON 确保模板初值 */
const onOutputModeChange = (mode: string | number | boolean | undefined) => {
  const m = String(mode);
  if (m === 'TEXT') {
    if (!localParas.outputs || !localParas.outputs.length) {
      localParas.outputs = [{ name: 'result', vtype: 'S', note: '' }];
    }
    //容错档只作用于 JSON 修复阶梯，TEXT 模式清掉残留（避免无效配置进 PARAS）
    delete localParas.tolerance;
  } else if (m === 'JSON' && !(localParas.jsonTemplate || '').trim()) {
    localParas.jsonTemplate = '{"result":""}';
  }
};

//TEXT 输出声明行增删
const addAiOutput = () => {
  (localParas.outputs || (localParas.outputs = []))
    .push({ name: '', vtype: 'S', note: '' });
};
const removeAiOutput = (idx: number) => localParas.outputs?.splice(idx, 1);

//CHAT 提示词插入变量（复用 END 结果模板的变量选择器，按目标路由；系统/用户提示词均可插）
const aiSysTplRef = ref();
const aiUserTplRef = ref();
let aiSysTplPos = -1;
let aiUserTplPos = -1;
const varInsertTarget = ref<'end' | 'aiSys' | 'aiUser' | 'aiSlotTpl' | 'varRuleTpl'>('end');
const beforeChooseAiSysVar = () => {
  const ta = aiSysTplRef.value?.textarea as HTMLTextAreaElement | undefined;
  aiSysTplPos = ta?.selectionStart ?? -1;
  varInsertTarget.value = 'aiSys';
  resultVarChooseRef.value?.openWin(true);
};
const beforeChooseAiUserVar = () => {
  const ta = aiUserTplRef.value?.textarea as HTMLTextAreaElement | undefined;
  aiUserTplPos = ta?.selectionStart ?? -1;
  varInsertTarget.value = 'aiUser';
  resultVarChooseRef.value?.openWin(true);
};

//---------------- 变量工具节点（VAR_SET 规则编辑） ----------------
const addVarRule = () => {
  (localParas.varRules || (localParas.varRules = []))
    .push({ targetKey: '', mode: 'COPY', vtype: 'S' });
};
/**切换模式清掉另一模式的残留值（数据干净；切回需重填） */
const onVarRuleModeChange = (idx: number) => {
  const rule = localParas.varRules?.[idx];
  if (!rule) return;
  if (rule.mode === 'COPY') { rule.tpl = undefined; rule.value = undefined; }
  if (rule.mode === 'TPL') { rule.sourceKey = undefined; rule.value = undefined; }
  if (rule.mode === 'CONST') { rule.sourceKey = undefined; rule.tpl = undefined; }
};

//COPY：来源变量选择
const varRuleSourceRef = ref<InstanceType<typeof Flow_var_choose>>();
let varRulePickIdx = -1;
const openVarRuleSourceChoose = (idx: number) => {
  varRulePickIdx = idx;
  varRuleSourceRef.value?.openWin(true,
    localParas.varRules?.[idx]?.sourceKey || undefined);
};
const onVarRuleSourceChosen = (v: { key: string }) => {
  const rule = localParas.varRules?.[varRulePickIdx];
  if (rule) { rule.sourceKey = v.key; }
};

//目标变量：选已有变量（全量，可给任意已有变量赋值；与手填新建共用 targetKey）
const varRuleTargetRef = ref<InstanceType<typeof Flow_var_choose>>();
let varRuleTargetIdx = -1;
const openVarRuleTargetChoose = (idx: number) => {
  varRuleTargetIdx = idx;
  varRuleTargetRef.value?.openWin(true,
    localParas.varRules?.[idx]?.targetKey || undefined);
};
const onVarRuleTargetChosen = (v: { key: string }) => {
  const rule = localParas.varRules?.[varRuleTargetIdx];
  if (rule) { rule.targetKey = v.key; }
};

//TPL：模板录入 + 光标处插入变量（复用变量选择器目标路由）
const varRuleTplRefs: { textarea?: HTMLTextAreaElement }[] = [];
const setVarRuleTplRef = (idx: number, el: unknown) => {
  varRuleTplRefs[idx] = el as { textarea?: HTMLTextAreaElement };
};
let varRuleTplPos = -1;
const beforeChooseVarRuleTpl = (idx: number) => {
  const ta = varRuleTplRefs[idx]?.textarea;
  varRuleTplPos = ta?.selectionStart ?? -1;
  varRulePickIdx = idx;
  varInsertTarget.value = 'varRuleTpl';
  resultVarChooseRef.value?.openWin(true);
};

//---------------- 办理按钮（模板预设+自定义；≥2 个按钮产出决策变量 node.<节点ID>.result） ----------------
const currentNodeId = computed(() => currentNode?.id || '');
/**模板选择（独立状态，非派生：选 CUSTOM 后即使值与预设相同也保持可编辑） */
const actionTplChoice = ref<'SUBMIT' | 'APPROVE' | 'CUSTOM'>('SUBMIT');
const actionCount = computed(() => (localParas.actions || []).length);

//---------------- END 结果模板：插入变量（光标处插入 {key}，取不到光标则追加） ----------------
const resultTplRef = ref();
const resultVarChooseRef = ref<InstanceType<typeof Flow_var_choose>>();
/**记录打开变量选择时的光标位置（点击按钮会使 textarea 失焦，先存选区） */
let resultTplPos = -1;
const onResultVarInsert = (v: { key: string }) => {
  //APP 槽位模板插入：写入 inputs[槽位]（光标位置在 beforeChooseAiSlotVar 记录）
  if (varInsertTarget.value === 'aiSlotTpl') {
    const current = localParas.inputs?.[aiPickSlot] || '';
    const pos = aiSlotTplPos;
    const next = pos >= 0 && pos <= current.length
      ? current.slice(0, pos) + '{' + v.key + '}' + current.slice(pos)
      : current + '{' + v.key + '}';
    updateSlotTpl(aiPickSlot, next);
    aiSlotTplPos = -1;
    varInsertTarget.value = 'end';
    return;
  }
  //CHAT 系统提示词插入：写入 sysPrompt（光标位置在 beforeChooseAiSysVar 记录）
  if (varInsertTarget.value === 'aiSys') {
    const current = localParas.sysPrompt || '';
    const pos = aiSysTplPos;
    localParas.sysPrompt = pos >= 0 && pos <= current.length
      ? current.slice(0, pos) + '{' + v.key + '}' + current.slice(pos)
      : current + '{' + v.key + '}';
    aiSysTplPos = -1;
    varInsertTarget.value = 'end';
    return;
  }
  //CHAT 用户提示词插入：写入 userPrompt（光标位置在 beforeChooseAiUserVar 记录）
  if (varInsertTarget.value === 'aiUser') {
    const current = localParas.userPrompt || '';
    const pos = aiUserTplPos;
    localParas.userPrompt = pos >= 0 && pos <= current.length
      ? current.slice(0, pos) + '{' + v.key + '}' + current.slice(pos)
      : current + '{' + v.key + '}';
    aiUserTplPos = -1;
    varInsertTarget.value = 'end';
    return;
  }
  //变量工具节点 TPL 模板插入：写入 varRules[idx].tpl（光标位置在 beforeChooseVarRuleTpl 记录）
  if (varInsertTarget.value === 'varRuleTpl') {
    const rule = localParas.varRules?.[varRulePickIdx];
    const current = rule?.tpl || '';
    const pos = varRuleTplPos;
    if (rule) {
      rule.tpl = pos >= 0 && pos <= current.length
        ? current.slice(0, pos) + '{' + v.key + '}' + current.slice(pos)
        : current + '{' + v.key + '}';
    }
    varRuleTplPos = -1;
    varInsertTarget.value = 'end';
    return;
  }
  const placeholder = '{' + v.key + '}';
  const current = localParas.resultTemplate || '';
  const pos = resultTplPos;
  localParas.resultTemplate = pos >= 0 && pos <= current.length
    ? current.slice(0, pos) + placeholder + current.slice(pos)
    : current + placeholder;
  resultTplPos = -1;
};

/**点插入变量前先保存 textarea 光标位置 */
const beforeChooseResultVar = () => {
  const ta = resultTplRef.value?.textarea as HTMLTextAreaElement | undefined;
  resultTplPos = ta?.selectionStart ?? -1;
  resultVarChooseRef.value?.openWin(true);
};

const applyActionTemplate = (tpl: string) => {
  localParas.actionTpl = tpl;//持久化当前模板选择
  if (tpl === 'SUBMIT') {
    localParas.actions = [{ label: '提交', value: '1' }];
  } else if (tpl === 'APPROVE') {
    localParas.actions = [{ label: '同意', value: '1' }, { label: '拒绝', value: '2' }];
  }
  //CUSTOM：保留当前行进入可编辑状态（actionTplChoice 已由 v-model 更新）
  //会签：按钮自动补投票归类（value=2 否决，其余同意）
  if (localParas.countersign === '1') {
    localParas.actions?.forEach(a => {
      if (!a.vote) a.vote = a.value === '2' ? 'reject' : 'approve';
    });
  }
};
const addAction = () => {
  (localParas.actions || (localParas.actions = [])).push(
    localParas.countersign === '1'
      ? { label: '', value: '', vote: 'approve' as const }
      : { label: '', value: '' });
};

//---------------- 会签开关（v0.11.0） ----------------
const onToggleCountersign = (v: boolean) => {
  if (v) {
    localParas.countersign = '1';
    if (!localParas.csMode) localParas.csMode = 'VETO';
    //会签须能区分同意/否决：自动切同意/拒绝按钮模板（随后补 vote）
    if (actionTplChoice.value !== 'APPROVE') {
      actionTplChoice.value = 'APPROVE';
      applyActionTemplate('APPROVE');
    } else {
      localParas.actions?.forEach(a => {
        if (!a.vote) a.vote = a.value === '2' ? 'reject' : 'approve';
      });
    }
  } else {
    localParas.countersign = '0';
    localParas.csMode = undefined;
    localParas.csRatio = undefined;
    localParas.csPassExpr = undefined;
    localParas.csRejectExpr = undefined;
    localParas.actions?.forEach(a => { a.vote = undefined; });
  }
};

//会签 CUSTOM 表达式变量插入
const csExprChooseRef = ref<InstanceType<typeof Flow_var_choose>>();
/**
 * 会签统计静态分组：cs.* 由会签运行时在每次投票后评估表达式时临时绑定，
 * 不是流程上下文变量，故不走后端变量树；口径与后端 CsVoteAssessment 一致。
 */
const csStatGroups = [{
  key: 'group:cs',
  label: '会签统计',
  children: [
    { key: 'cs.total', label: '会签总人数', vtype: 'N' },
    { key: 'cs.approveCount', label: '同意人数', vtype: 'N' },
    { key: 'cs.rejectCount', label: '否决人数', vtype: 'N' },
    { key: 'cs.pending', label: '未办理人数', vtype: 'N' },
  ],
}];
let csPickKind: 'pass' | 'reject' = 'pass';
const openCsExprChoose = (kind: 'pass' | 'reject') => {
  csPickKind = kind;
  csExprChooseRef.value?.openWin(true);
};
const onCsExprChosen = (v: { key: string }) => {
  if (csPickKind === 'pass') {
    localParas.csPassExpr = (localParas.csPassExpr || '') + v.key;
  } else {
    localParas.csRejectExpr = (localParas.csRejectExpr || '') + v.key;
  }
};
const removeAction = (idx: number) => {
  localParas.actions?.splice(idx, 1);
};

//---------------- 绑定表单预览（右栏；草稿树只读渲染，复用 Profile_fields_render） ----------------
//含只读标记/静态内容（预览渲染组件按类型出文本或静态块）
interface PreviewField {
  fieldkey: string; name: string; fieldtype: string; isrequired: string; readonly?: string;
  span: number; sortcode: number; dicid?: string; validreg?: string; validlen?: number | null; content?: string;
}
interface PreviewGroup {
  id: string; name: string;
  gtype?: string;      // 1普通、2明细分组（渲染组件按此出表格）
  groupkey?: string;   // 明细分组标识
  fields: PreviewField[];
}
const previewGroups = ref<PreviewGroup[]>([]);
const previewLoading = ref(false);

/**加载绑定表单的草稿树预览（设计器语境看草稿：内联表单在流程发布前只有草稿；无绑定时清空） */
const loadFormPreview = () => {
  previewGroups.value = [];
  if (!localParas.formDefineId) { return; }
  previewLoading.value = true;
  farm2Request.submit('api/formversion/draft?defineid=' + localParas.formDefineId,
    RequestTypeEnum.get, null, undefined)
    .then((response) => {
      const tree = response.data as { groups?: PreviewGroup[] };
      previewGroups.value = tree?.groups || [];
    }).catch(() => { })
    .finally(() => { previewLoading.value = false; });
};

//---------------- 节点专属表单（打开即自动 1:1 绑定；仅设计，无新建/复制/解绑） ----------------
const inlineEnsuring = ref(false);
const formDesignWinRef = ref<InstanceType<typeof Formdesign_win>>();

/**
 * 确保节点专属表单存在：未绑定时静默创建（接口幂等，重复打开不重建空表），
 * 创建后回写本地 PARAS 并加载预览；已绑定则直接刷新预览。
 */
const ensureInlineForm = () => {
  if (localParas.formDefineId) {
    loadFormPreview();
    return;
  }
  inlineEnsuring.value = true;
  farm2Request.submit('api/flownode/inlineform', RequestTypeEnum.post, null, {
    defineid: props.defineid,
    nodeid: currentNode?.id,
    nodeName: localTitle.value || nodeTypeName.value,
  }).then((response) => {
    bindForm(response.data as { id: string; formkey: string; name: string });
  }).catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { inlineEnsuring.value = false; });
};

const bindForm = (form: { id: string; formkey: string; name: string }) => {
  localParas.formKey = form.formkey;
  localParas.formName = form.name;
  localParas.formDefineId = form.id;
  loadFormPreview();
};

const designForm = () => {
  if (!localParas.formDefineId) return;
  formDesignWinRef.value?.openWin({
    defineid: localParas.formDefineId,
    name: localParas.formName || '',
    flowCtx: {
      defineid: props.defineid, nodeid: currentNode?.id || '', livenodes: props.livenodes,
      fieldBinds: localParas.fieldBinds, detailBinds: localParas.detailBinds,
    },
  });
};

/**表单设计器草稿保存后回传的字段级绑定（绑定变量/默认值绑定），写入节点 PARAS；
 * 草稿保存即表单内容可能变化，顺带刷新右栏预览 */
const onFieldBinds = (binds: { [fieldkey: string]: { bind?: string; default?: string } }) => {
  if (Object.keys(binds).length > 0) {
    localParas.fieldBinds = binds;
  } else {
    delete localParas.fieldBinds;
  }
  loadFormPreview();
};

/**表单设计器回传的明细分组绑定（groupkey→数据源变量），写入节点 PARAS.detailBinds */
const onDetailBinds = (binds: { [groupkey: string]: { bind?: string } }) => {
  if (Object.keys(binds).length > 0) {
    localParas.detailBinds = binds;
  } else {
    delete localParas.detailBinds;
  }
  loadFormPreview();
};

//---------------- 执行人目标选择 ----------------
const userChooseRef = ref();
const roleChooseRef = ref();
const positionChooseRef = ref();
const roleNameMap = ref<{ [keyid: string]: string }>({});
const positionNameMap = ref<{ [id: string]: string }>({});
const dutyOptions = ref<{ ID: string; NAME: string }[]>([]);

/**角色 KEYID→名称（小表全载+客户端映射；compara 白名单无 IN，见 SPL测试规范坑9） */
const loadRoleNames = () => {
  if (Object.keys(roleNameMap.value).length > 0) return;
  farm2Request.search('api/role/queryByPop', { page: 1, pageSize: 500 }, ref(false))
    .then((result: DataResult) => {
      const map: { [keyid: string]: string } = {};
      for (const row of result.data as { KEYID: string; NAME: string }[]) {
        map[row.KEYID] = row.NAME;
      }
      roleNameMap.value = map;
    }).catch(() => { });
};
const roleName = (keyid: string) => roleNameMap.value[keyid] || keyid;

const loadDuties = () => {
  if (dutyOptions.value.length > 0) return;
  farm2Request.search('api/hrduty/query', { page: 1, pageSize: 500 }, ref(false))
    .then((result: DataResult) => {
      dutyOptions.value = (result.data as { ID: string; NAME: string; STATE: string }[])
        .filter(d => d.STATE === '1');
    }).catch(() => { });
};

/**
 * 三类指定型名单分类型暂存：人员/角色/岗位共用 PARAS.assigneeKeys 字段但语义不同，
 * 切换规则时各自独立暂存（切回不丢），确定时只回写当前规则那一份，杜绝跨类型脏数据。
 */
const assigneeStash = reactive<{ USER: string[]; ROLE: string[]; POSITION: string[] }>({
  USER: [], ROLE: [], POSITION: [],
});
const currentAssigneeKeys = computed(
  () => assigneeStash[(localParas.assigneeRule as 'USER' | 'ROLE' | 'POSITION') || 'MANAGER']
    || assigneeStash.USER);

const onUsersChosen = (loginnames: string[]) => {
  assigneeStash.USER = Array.from(new Set([...assigneeStash.USER, ...loginnames]));
};
const onRolesChosen = (keyids: string[]) => {
  assigneeStash.ROLE = Array.from(new Set([...assigneeStash.ROLE, ...keyids]));
};
/**岗位选择回调（选择窗返回行对象；ID 入暂存，名称留本地回显） */
const onPositionsChosen = (rows: { ID: string; NAME: string }[]) => {
  assigneeStash.POSITION = Array.from(
    new Set([...assigneeStash.POSITION, ...rows.map(r => r.ID)]));
  for (const r of rows) {
    positionNameMap.value[r.ID] = r.NAME;
  }
};
const positionName = (id: string) => positionNameMap.value[id] || id;
const removeAssigneeKey = (key: string) => {
  const list = currentAssigneeKeys.value;
  const idx = list.indexOf(key);
  if (idx >= 0) {
    list.splice(idx, 1);
  }
};

//---------------- 确定/取消 ----------------
const confirm = () => {
  if (!localTitle.value.trim()) { notice.byError('请填写节点标题'); return; }
  if (nodetype.value === 'USER_FORM') {
    //只回写当前规则那一份名单（另两类临时暂存丢弃），保证 PARAS.assigneeKeys 语义干净
    if (localParas.assigneeRule === 'USER'
        || localParas.assigneeRule === 'ROLE'
        || localParas.assigneeRule === 'POSITION') {
      localParas.assigneeKeys = [...currentAssigneeKeys.value];
    } else {
      delete localParas.assigneeKeys;
    }
    const acts = localParas.actions || [];
    if (acts.length === 0) { notice.byError('请配置办理按钮'); return; }
    for (const a of acts) {
      if (!a.label.trim()) { notice.byError('按钮名不能为空'); return; }
      if (!/^[A-Za-z0-9_]{1,32}$/.test(a.value)) {
        notice.byError('按钮返回值须为字母/数字/下划线（建议 1/2/3…）'); return;
      }
    }
    if (new Set(acts.map(a => a.value)).size !== acts.length) {
      notice.byError('按钮返回值不能重复'); return;
    }
    //会签：模式/RATIO 范围/CUSTOM 通过表达式/按钮归类（与后端发布校验同口径）
    if (localParas.countersign === '1') {
      const csMode = localParas.csMode || 'VETO';
      if (!['VETO', 'ALL', 'ANY', 'RATIO', 'CUSTOM'].includes(csMode)) {
        notice.byError('完成条件模式非法'); return;
      }
      if (csMode === 'RATIO') {
        const r = (localParas.csRatio || '').trim();
        const n = Number(r);
        if (!/^\d+$/.test(r) || n < 1 || n > 100) {
          notice.byError('通过比例必须为 1~100 的整数'); return;
        }
      }
      if (csMode === 'CUSTOM' && !(localParas.csPassExpr || '').trim()) {
        notice.byError('自定义模式须填写通过表达式'); return;
      }
      if (!acts.some(a => a.vote === 'approve')) {
        notice.byError('须至少 1 个同意类按钮'); return;
      }
      if (csMode === 'VETO' && !acts.some(a => a.vote === 'reject')) {
        notice.byError('一票否决模式须配置否决类按钮'); return;
      }
      //每个按钮必须归类（与后端发布校验同口径，防运行时"未归类决策"）
      const unclassified = acts.find(a => a.vote !== 'approve' && a.vote !== 'reject');
      if (unclassified) {
        notice.byError(`请为按钮「${unclassified.label || unclassified.value}」选择同意类/否决类`);
        return;
      }
    }
    if (localParas.assigneeRule === 'USER' && !(localParas.assigneeKeys || []).length) {
      notice.byError('请选择指定人员'); return;
    }
    if (localParas.assigneeRule === 'ROLE' && !(localParas.assigneeKeys || []).length) {
      notice.byError('请选择指定角色'); return;
    }
    if (localParas.assigneeRule === 'POSITION' && !(localParas.assigneeKeys || []).length) {
      notice.byError('请选择指定岗位'); return;
    }
    if (localParas.assigneeRule === 'DUTY_UPORG' && !localParas.dutyid) {
      notice.byError('请选择目标职务'); return;
    }
  }
  if (nodetype.value === 'BIZ_ACTION') {
    //动作允许暂缺（先规划后配置）：未选动作时跳过参数/映射整段校验，保存后画布红字警示，发布期后端硬拦
    if (localParas.actionKey) {
      for (const p of selectedBizAction.value?.params || []) {
        if (p.required && !bizParamKey(p.name)) {
          notice.byError(`动作参数「${p.name}」为必填，请映射上下文变量`); return;
        }
      }
      //动态映射：目标必填/未失效/不重复；APPEND 仅多值字段（与后端发布校验同口径）
      const mappedTargets = new Set<string>();
      for (const m of localParas.dynamicMappings || []) {
        if (!m.target) { notice.byError('存在未选择目标字段的映射行，请补选或删除'); return; }
        if (!findDynamicField(m.target)) {
          notice.byError(`字段映射目标「${m.target}」已失效，请删除或重选`); return;
        }
        if (mappedTargets.has(m.target)) {
          notice.byError(`目标字段「${m.target}」重复映射`); return;
        }
        mappedTargets.add(m.target);
        if (m.mode === 'APPEND' && !isMultiTarget(m.target)) {
          notice.byError(`字段「${m.target}」不是多值字段，不支持追加`); return;
        }
      }
    }
  }
  if (nodetype.value === 'EVENT_TRIGGER') {
    //与后端发布校验同口径；事件不再默认，必选
    if (!selectedEvent.value) { notice.byError('请选择事件'); return; }
    const objKey = localParas.eventObject || '';
    const actKey = localParas.eventAction || '';
    if (objKey !== 'FLOW_INSTANCE' && objKey !== 'SYSTEM'
        && !(localParas.objectIdTpl || '').trim()) {
      notice.byError(`对象为 ${objKey} 时必须配置对象ID模板`); return;
    }
    for (const p of selectedEvent.value.params) {
      if (!eventBoundKey(p.key)) {
        notice.byError(`事件参数「${p.title}」请绑定上下文变量`); return;
      }
    }
    if (objKey === 'SYSTEM' && actKey === 'NOTIFY'
        && !(localParas.eventContentTpl || '').trim()) {
      notice.byError('预发送通知需要内容模板'); return;
    }
  }
  if (nodetype.value === 'TIMER') {
    //与后端发布校验同口径：四模式分别校验；开放式 TEMPLATE 含 {变量} 跳过字面格式（运行期硬门）
    const mode = localParas.timerMode;
    if (mode !== 'DELAY' && mode !== 'DATETIME'
        && mode !== 'DAILY' && mode !== 'TEMPLATE') {
      notice.byError('请选择有效定时模式'); return;
    }
    if (mode === 'DELAY') {
      if (localParas.delayUnit !== 'S' && localParas.delayUnit !== 'M'
          && localParas.delayUnit !== 'H' && localParas.delayUnit !== 'D') {
        notice.byError('请选择延时单位（秒/分/时/天）'); return;
      }
      const val = (localParas.delayTpl || '').trim();
      if (!val) { notice.byError('请配置延时数值'); return; }
      if (!val.includes('{')) {
        if (!/^\d+$/.test(val)) {
          notice.byError('延时数值必须为整数，当前值：' + val); return;
        }
        if (Number(val) <= 0) {
          notice.byError('延时数值必须为正数（>0），当前值：' + val); return;
        }
      }
    } else if (mode === 'DATETIME') {
      //选择器值天然 14 位；只需非空
      if (!(localParas.atTimeTpl || '').trim()) {
        notice.byError('请选择日期时间'); return;
      }
    } else if (mode === 'DAILY') {
      if (!/^([01]\d|2[0-3])[0-5]\d$/.test((localParas.dailyTime || '').trim())) {
        notice.byError('请选择每日时刻（HH:mm）'); return;
      }
    } else {
      const val = (localParas.timeTemplate || '').trim();
      if (!val) { notice.byError('请配置时间模板'); return; }
      //格式校验：含 {变量} 跳过；纯字面量必须 14 位数字
      if (!val.includes('{') && !/^\d{14}$/.test(val)) {
        notice.byError('时间模板必须为 14 位数字时间编码 yyyyMMddHHmmss，当前值：' + val); return;
      }
    }
  }
  if (nodetype.value === 'VAR_SET') {
    //规则校验（零规则=纯流转放行）：目标 key 合法不重复 + 模式必填项（与发布校验同口径）
    const targets: string[] = [];
    for (const rule of localParas.varRules || []) {
      const target = rule.targetKey.trim();
      if (!/^[A-Za-z_][A-Za-z0-9_]*(\.[a-zA-Z0-9_]+)*$/.test(target)) {
        notice.byError(`目标变量 key 非法（字母开头，字母/数字/下划线/点号）：${target || '（空）'}`); return;
      }
      if (targets.includes(target)) { notice.byError('目标变量重复：' + target); return; }
      targets.push(target);
      if (rule.mode === 'COPY' && !(rule.sourceKey || '').trim()) {
        notice.byError(`规则「${target}」为复制变量模式，请选择来源变量`); return;
      }
      if (rule.mode === 'TPL' && !(rule.tpl || '').trim()) {
        notice.byError(`规则「${target}」为模板模式，请填写模板内容`); return;
      }
      if (rule.mode === 'CONST' && !(rule.value || '').trim()) {
        notice.byError(`规则「${target}」为常量模式，请填写常量值`); return;
      }
    }
  }
  if (nodetype.value === 'AI_NODE') {
    //形态与必填项
    if (localParas.aiMode !== 'APP' && localParas.aiMode !== 'CHAT') {
      notice.byError('请选择节点类型（智能应用/简单问答）'); return;
    }
    if (localParas.aiMode === 'APP' && !localParas.appId) {
      notice.byError('请选择智能应用'); return;
    }
    //APP 槽位模板：内容清空即删除条目（updateSlotTpl 保证），无必填项需要校验
    if (localParas.aiMode === 'CHAT') {
      if (!localParas.llmClientId) { notice.byError('请选择模型客户端'); return; }
      if (!(localParas.userPrompt || '').trim()) {
        notice.byError('请填写用户提示词'); return;
      }
    }
    //输出模式与内容
    if (localParas.outputMode !== 'TEXT' && localParas.outputMode !== 'JSON') {
      notice.byError('请选择输出模式（纯文本/JSON）'); return;
    }
    if (localParas.outputMode === 'TEXT') {
      const outs = localParas.outputs || [];
      if (!outs.length) { notice.byError('请至少声明一个输出'); return; }
      const names: string[] = [];
      for (const o of outs) {
        const n = (o.name || '').trim();
        if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(n)) {
          notice.byError('输出名须为合法标识符：' + (o.name || '(空)')); return;
        }
        if (names.includes(n)) { notice.byError('输出名重复：' + n); return; }
        names.push(n);
      }
    } else {
      let tpl: unknown;
      try {
        tpl = JSON.parse(localParas.jsonTemplate || '');
      } catch {
        notice.byError('JSON 模板不是合法 JSON'); return;
      }
      if (typeof tpl !== 'object' || tpl === null || Array.isArray(tpl)) {
        notice.byError('JSON 模板必须是 JSON 对象（{...}）'); return;
      }
      const keys = Object.keys(tpl as Record<string, unknown>);
      if (!keys.length) { notice.byError('JSON 模板未声明任何 key'); return; }
      for (const k of keys) {
        if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(k)) {
          notice.byError('JSON 模板存在非法 key：' + k); return;
        }
        const v = (tpl as Record<string, unknown>)[k];
        if (typeof v !== 'string' && typeof v !== 'number' && typeof v !== 'boolean') {
          notice.byError('JSON 模板 key「' + k + '」样例值仅支持字符串/数字/布尔'); return;
        }
      }
    }
    //高级覆盖值合法性（与后端 B.5 口径一致）
    const timeoutT = (localParas.nodeTimeout || '').trim();
    if (timeoutT) {
      if (!/^\d+$/.test(timeoutT) || Number(timeoutT) <= 0) {
        notice.byError('节点超时须为正整数秒'); return;
      }
    }
    const toleranceT = (localParas.tolerance || '').trim();
    if (toleranceT && !['strict', 'standard', 'lenient'].includes(toleranceT)) {
      notice.byError('容错档非法（strict/standard/lenient）'); return;
    }
  }
  if (currentNode) {
    //属性级回写（aiflow 蓝本同款）：整对象替换 node.data 在 vue-flow 内部节点上不一定触发画布重渲染，
    //属性赋值走 store 深度响应，标题/副标题即时回显
    currentNode.data.title = localTitle.value.trim();
    currentNode.data.paras = { ...localParas };
  }
  isOpen.value = false;
};

defineExpose({ openWin });
</script>
<style scoped>
/* 高级折叠区（会签/允许转办/SLA）：居中胶囊按钮（hover 主题蓝），点按钮切换 */
.advanced-toggle {
  display: flex;
  justify-content: center;
  margin: 6px 0 14px;
  cursor: pointer;
  user-select: none;
}

.advanced-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  padding: 4px 40px;
  border-radius: 14px;
  border: 1px solid var(--el-color-primary-light-7);
  background-color: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  transition: background-color 0.2s, border-color 0.2s, color 0.2s;
}

.advanced-toggle:hover .advanced-pill {
  background-color: var(--el-color-primary);
  border-color: var(--el-color-primary);
  color: #fff;
}

.advanced-arrow {
  transition: transform 0.2s;
}

.advanced-arrow.is-open {
  transform: rotate(90deg);
}

.preview-head-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.preview-key {
  font-size: 11px;
  opacity: 0.85;
  font-family: ui-monospace, Consolas, monospace;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.preview-ops {
  display: flex;
  gap: 8px;
  padding: 8px 10px;
  border-top: 1px solid var(--el-border-color-lighter);
  flex-shrink: 0;
}

.preview-op-btn {
  flex: 1;
  margin-left: 0 !important;
}

.actions-editor {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.actions-tpl {
  margin-bottom: 2px;
}

.action-row {
  display: flex;
  gap: 8px;
  align-items: center;
}

.action-label-input {
  width: 140px;
  flex-shrink: 0;
}

.action-value-input {
  flex: 1;
  font-family: ui-monospace, Consolas, monospace;
}

/*会签：按钮归类下拉*/
.action-vote-select {
  width: 96px;
}
.cs-ratio-input {
  width: 160px;
}
/*CUSTOM 表达式编辑行*/
.cs-expr-block {
  width: 100%;
}
.cs-expr-row {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-bottom: 8px;
}
.cs-expr-label {
  line-height: 32px;
  white-space: nowrap;
}
.cs-expr-row .el-textarea {
  flex: 1;
}

.field-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-left: 4px;
}

.field-tip {
  line-height: 1.4;
  margin-top: 2px;
}

.timer-seconds-tip {
  font-size: 12px;
  line-height: 1.4;
  margin: 3px 0 0 4px;
  color: var(--el-color-warning);
}

.target-choose {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

/*业务动作选择行（只读名+选择按钮）*/
.biz-action-pick {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}
.biz-action-input {
  flex: 1;
  min-width: 0;
}
/*延时行单位下拉：固定宽度不收缩（el-select 默认 100% 会把数值输入框挤没）*/
.timer-unit-select {
  width: 78px;
  flex: 0 0 auto;
}
/*指定日期时间/每日时刻选择器：默认 222px 足够，配置窗内正常显示*/
.timer-datetime-pick,
.timer-daily-pick {
  width: 222px;
}

/*业务动作参数映射行（窄窗适配）*/
.biz-param-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
}

.biz-param-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.biz-param-name {
  width: 190px;
  flex-shrink: 0;
  font-size: 13px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

/*参数中文名（主文字）*/
.biz-param-label {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/*类型小标签*/
.biz-param-vtype {
  flex-shrink: 0;
  font-family: ui-monospace, Consolas, monospace;
}

/*描述图标：小号灰，悬停转主色提示可点*/
.biz-param-info {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  cursor: pointer;
  flex-shrink: 0;
}
.biz-param-info:hover {
  color: var(--el-color-primary);
}

/*描述弹窗*/
.param-info-pop p {
  margin: 0 0 6px;
  font-size: 12.5px;
  line-height: 1.5;
}
.param-info-key {
  font-family: ui-monospace, Consolas, monospace;
  color: var(--el-text-color-secondary);
}

.required-star {
  color: var(--el-color-danger);
  font-size: 10px;
}

/*操作人 label：文字与说明图标在同一水平中线上（inline-flex 居中，避免基线错位）*/
.op-label {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}
/*操作人标签旁说明图标：小号灰色，悬浮转主色提示可点*/
.op-info-icon {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.op-info-icon:hover {
  color: var(--el-color-primary);
}

/*会签完成条件选项内问号：比文字略小、弱色，悬停转主色（同 .op-info-icon）*/
.cs-mode-info {
  margin-left: 2px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.cs-mode-info:hover {
  color: var(--el-color-primary);
}

/*事件参数绑定行：中文名+类型 tag 比动作参数名更宽*/
.event-param-row .biz-param-name {
  width: 170px;
}
.event-param-type {
  margin-left: 2px;
}

.biz-param-choose {
  flex: 1;
  min-width: 0;
  height: 32px;
  padding: 0 8px;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  display: flex;
  align-items: center;
  cursor: pointer;
  font-size: 12px;
  background: var(--el-fill-color-blank);
}

.biz-param-choose:hover {
  border-color: var(--el-color-primary);
}

/*动态字段映射行（字段下拉 + 来源变量 + 模式 + 空值开关） */
.biz-dyn-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.biz-dyn-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.biz-dyn-target {
  width: 210px;
  flex-shrink: 0;
}
.biz-dyn-source {
  flex: 1;
  min-width: 0;
  height: 32px;
  padding: 0 8px;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  display: flex;
  align-items: center;
  cursor: pointer;
}
.biz-dyn-source:hover {
  border-color: var(--el-color-primary);
}
.biz-dyn-mode {
  width: 86px;
  flex-shrink: 0;
}
.biz-dyn-abort {
  flex-shrink: 0;
  margin-right: 0;
}

/*输出声明列表（只读）*/
.biz-output-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.biz-output-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.biz-output-type {
  width: 40px;
  flex-shrink: 0;
  justify-content: center;
}
.biz-output-name {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.biz-output-note {
  flex: 0 0 150px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space:nowrap;
}
/*模板输入框 + 右侧"插入变量"按钮（单行 input / textarea 通用；按钮与输入框第一行齐平，
  比按钮独占一行更省高度；尺寸与操作人按钮统一）*/
.tpl-inline {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  width: 100%;
}
.tpl-inline__input {
  flex: 1;
  min-width: 0;
}
.tpl-inline__btn {
  flex-shrink: 0;
  margin: 0;
}

.result-tpl-ops {
  margin: 8px 0 2px;
}

/*弹窗双栏：左配置区 + 右节点专属表单预览*/
.param-body {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

/*启动节点：左栏仅节点标题，改单列竖排+预览通栏（弹窗宽度同步收窄）*/
.param-body-start {
  flex-direction: column;
}

.param-body-start .param-config {
  width: 100%;
}

.param-body-start .form-preview {
  width: 100%;
}

.param-config {
  flex: 1;
  min-width: 0;
}

.form-preview {
  width: 450px;
  flex-shrink: 0;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  max-height: 62vh;
  background-color: #ffffff;
}

.preview-head {
  display: flex;
  align-items: center;
  gap: 6px;
  background-color: var(--el-skc-theme-color);
  color: #ffffff;
  font-size: 13px;
  padding: 8px 12px;
  flex-shrink: 0;
}

.preview-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.preview-refresh {
  cursor: pointer;
  flex-shrink: 0;
}

.preview-body {
  padding: 10px;
  overflow-y: auto;
  min-height: 220px;
}

/*变量工具节点：规则块*/
.var-rule-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
}
.var-rule {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background-color: #eeeeee;
}
.var-rule__row {
  display: flex;
  gap: 6px;
  align-items: center;
}
.var-rule__target {
  flex: 1;
  min-width: 0;
}
.var-rule__mode {
  width: 104px;
  flex-shrink: 0;
}
.var-rule__vtype {
  width: 90px;
  flex-shrink: 0;
}
/*目标输入框 append 图标：与输入框等高，可点击（替代会撑高行高的 el-button）*/
.var-rule__target-search {
  cursor: pointer;
  color: var(--el-text-color-regular);
}
.var-rule__target-search:hover {
  color: var(--el-color-primary);
}
.var-rule__val {
  flex: 1;
  min-width: 0;
}
.var-rule__op {
  margin-left: 0;
}
.var-rule__add {
  margin: 8px 0 0;
}

/*AI 节点：TEXT 输出声明可编辑行*/
.ai-output-edit {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
  margin-bottom: 8px;
}
.ai-output-edit-row {
  display: flex;
  align-items: center;
  gap: 6px;
}
.ai-out-name {
  width: 150px;
  flex-shrink: 0;
}
.ai-out-vtype {
  width: 100px;
  flex-shrink: 0;
}
.ai-out-note {
  flex: 1;
  min-width: 60px;
}

/*AI 节点：高级覆盖行*/
.ai-advanced {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.ai-adv-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.ai-adv-label {
  width: 64px;
  flex-shrink: 0;
  font-size: 13px;
}
.ai-adv-control {
  flex: 1;
  min-width: 0;
}
</style>
