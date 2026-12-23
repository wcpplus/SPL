<template>
  <!--周期详情右侧抽屉（P4-F1-5/F2b）：完整屏高+90% 屏宽承载多页签宽表格；
      灰底白卡沿用原详情视觉，页签栏/工具条固定，表格表体独立滚动-->
  <el-drawer v-model="visible" :title="`周期详情 · ${detail?.cycle.name ?? ''}`"
    direction="rtl" size="90%" append-to-body :close-on-click-modal="true" class="pd-drawer"
    @opened="onDrawerOpened" @closed="onDrawerClosed">
    <!--抽屉打开动画结束后再挂载表格树，规避隐藏容器内 el-table 有数据但不渲染行-->
    <div v-if="tableReady" v-loading="detailLoading" class="pd-body">
      <!--R2c 阶段状态卡：七段步骤条+阶段信息（确认期目标确认、评价期收口护栏、校准期开始公示），常驻 tabs 上方-->
      <Perfcycle_stage_card ref="stageCardRef" :detail="detail ?? null" :can-advance="canAdvance"
        :can-close-eval="canCloseEval"
        :can-complete-calibration="canCompleteCalibration"
        :eval-rate="submitRate"
        @drill="openConfirmDrill" @changed="onConfirmChanged"
        @calibration-refresh="onCalibrationRefresh"
        @goto-tab="(tab: string) => (activeTab = tab)" />
      <Perfcycle_publish_card v-if="detail && detail.cycle.cstate === '6'"
        :cycle-id="detail.cycle.id" :cycle-name="detail.cycle.name" :cstate="detail.cycle.cstate"
        @published="onPublished" />
      <el-tabs v-model="activeTab" class="pd-tabs" @tab-change="(name: string | number) => onTabChange(String(name))">
        <!--==================== 区1 评价窗口（原"周期管理"；周期信息/确认卡已上收阶段卡） ====================-->
        <el-tab-pane name="overview">
          <template #label>
            <span class="pd-tab-label">
              评价窗口
              <el-tooltip v-if="windowCloseRate !== null" effect="light" placement="top">
                <template #content>
                  <div>关窗率 = 已关窗定格的评价人单元 ÷ 评价人单元总数</div>
                  <div>关窗=窗口生命周期终态（无后续）；仅计 1~6 型，数据提取型（7 型）无人工窗口不计入</div>
                  <div>与评价进度的交卷率对照：差值即关窗定格的未交票，走任务纠错处置</div>
                </template>
                <el-tag size="small" effect="plain" :type="windowCloseRateTagType">{{ windowCloseRate }}%</el-tag>
              </el-tooltip>
            </span>
          </template>
          <!--周期信息、考核表进度与目标确认操作区均已上收至顶部阶段状态卡；本页签聚焦评价窗口操作-->
          <div class="pd-pane-card">
            <!--工具条：左=说明，右=批量操作（无 083 点码整个右侧隐藏）-->
            <div class="pd-toolbar">
              <div class="pd-toolbar-info">
                <span>每评价人单元一窗；无配置单元可手动建行</span>
                <el-tooltip placement="top" effect="light">
                  <template #content>
                    <div>待开行可点「开窗」按七型规则物化评价任务；</div>
                    <div>开窗中点「关窗」收卷定格，关窗不可撤销；</div>
                    <div>待开/已开行可「改期」调整起止且不影响任务；同组单元互不影响。</div>
                  </template>
                  <el-icon class="pd-title-icon">
                    <InfoFilled />
                  </el-icon>
                </el-tooltip>
              </div>
              <!--批量工具条常驻；未勾选时点按钮默认作用全表可用单元（按钮显「全部 N」），勾选后只作用勾选项。
                  全表无对应状态行才置灰。关窗保持单个（定格不可撤销，不宜批量误触）-->
              <div v-if="canAdvance" class="pd-toolbar-actions">
                <span class="pd-win-batch-tip">
                  {{ windowSelection.length ? `已选 ${windowSelection.length} 个单元` : '未勾选时默认对全部可用单元生效' }}
                </span>
                <el-button size="small" type="primary" plain :disabled="!batchCreateRows.length"
                  @click="openBatchWindowForm()">
                  {{ batchBtnLabel('批量建窗', batchCreateRows.length) }}
                </el-button>
                <el-button size="small" type="success" plain :disabled="!batchOpenRows.length"
                  @click="batchOpenWindow()">
                  {{ batchBtnLabel('批量开窗', batchOpenRows.length) }}
                </el-button>
                <el-button size="small" plain :disabled="!batchRescheduleRows.length"
                  @click="openBatchRescheduleForm()">
                  {{ batchBtnLabel('批量改期', batchRescheduleRows.length) }}
                </el-button>
              </div>
            </div>
            <div class="pd-table-wrap">
              <el-table :data="detail?.windows ?? []" stripe class="pd-table" row-key="unitId"
                height="100%" @selection-change="onWindowSelection">
                <el-table-column v-if="canAdvance" type="selection" width="48"
                  :selectable="windowSelectable" />
                <el-table-column label="评价组" min-width="130" show-overflow-tooltip>
                  <template #default="{ row }">{{ row.groupName || row.groupId }}</template>
                </el-table-column>
                <el-table-column label="评价人单元" min-width="170">
                  <template #default="{ row }">
                    <span>{{ row.unitName || row.unitId }}</span>
                    <span v-if="row.prereqReady === false && row.prereqNames?.length" class="pd-prereq-wrap">
                      <el-tooltip v-for="tag in prereqTags(row)" :key="tag.kind" placement="top" effect="light">
                        <template #content>
                          <div>前置窗口尚未全部关窗定格，此时开窗可能读到仍在变动的数据（软提醒不阻断）</div>
                          <div>{{ tag.detail }}</div>
                        </template>
                        <el-tag size="small" effect="plain" type="info" class="pd-prereq-tag">{{ tag.label }}</el-tag>
                      </el-tooltip>
                    </span>
                  </template>
                </el-table-column>
                <el-table-column label="来源" width="100" align="center">
                  <template #default="{ row }">
                    <el-tag v-if="row.configured" size="small" effect="plain" type="info">方案配置</el-tag>
                    <el-tag v-else size="small" effect="plain" type="warning">需手动</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="窗口起止" min-width="200">
                  <template #default="{ row }">
                    <span v-if="row.wstate">{{ fmtDay(row.winbegin) }} 至 {{ fmtDay(row.winend) }}</span>
                    <span v-else class="pd-none">待建</span>
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="96" align="center">
                  <template #default="{ row }">
                    <el-tag v-if="row.wstate" size="small" effect="plain" :type="WSTATE_DICT[row.wstate]?.type ?? 'info'">
                      {{ WSTATE_DICT[row.wstate]?.label ?? row.wstate }}
                    </el-tag>
                    <!--无窗口行（WINDJSON 未配置）：与评价进度 tab 统一显「待建」，补齐四态生命周期-->
                    <el-tag v-else size="small" effect="plain" type="info">待建</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="132" align="center" fixed="right">
                  <template #default="{ row }">
                    <el-button v-if="!row.wstate && canAdvance" type="primary" link
                      @click="openWindowForm(row)">建窗</el-button>
                    <template v-else-if="row.wstate === '1' && canAdvance">
                      <el-button type="success" link :loading="windowOpening"
                        @click="openWindow(row)">开窗</el-button>
                      <el-button type="primary" link @click="openRescheduleForm(row)">改期</el-button>
                    </template>
                    <template v-else-if="row.wstate === '2' && canAdvance">
                      <el-button type="warning" link :loading="windowClosing"
                        @click="closeWindow(row)">关窗</el-button>
                      <el-button type="primary" link @click="openRescheduleForm(row)">改期</el-button>
                    </template>
                    <span v-else class="pd-none">—</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>
        </el-tab-pane>

        <!--==================== 评价进度（F2a-3 看板独立页签） ====================-->
        <el-tab-pane name="progress">
          <template #label>
            <span class="pd-tab-label">
              评价进度
              <el-tooltip v-if="submitRate !== null" effect="light" placement="top">
                <template #content>
                  <div>交卷率 = 已交评价任务 ÷ 应评真人任务</div>
                  <div>跳过（NONE 占位）不计入；关窗未交的关闭任务计入分母</div>
                </template>
                <el-tag size="small" effect="plain" :type="rateTagType">{{ submitRate }}%</el-tag>
              </el-tooltip>
            </span>
          </template>
          <div class="pd-pane-card">
            <div class="pd-toolbar">
              <div class="pd-toolbar-info">
                <span>评价组×评价人单元；人工单元看应评/待评/已交，数据提取单元（7 型）看采集状态四态：已采/缺采/默认值/跳过</span>
              </div>
            </div>
            <div class="pd-table-wrap">
            <el-table :data="detail?.progress ?? []" stripe class="pd-table"
              height="100%">
              <el-table-column label="评价组" min-width="120" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.groupName || row.groupId }}</template>
              </el-table-column>
              <el-table-column label="评价人单元" min-width="120" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">
                  {{ row.unitName || row.unitId }}
                  <el-tag v-if="row.anonymous === '1'" size="small" effect="plain" type="info">匿名</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="型" width="100" align="center">
                <template #default="{ row }">{{ EVALTYPE_DICT[row.evaltype] ?? row.evaltype }}</template>
              </el-table-column>
              <!--F3-4 窗口状态：与窗口管理 tab 同字典（待建/待开灰/已开蓝/已关绿）；
                  无窗口行=WINDJSON 未配置的需手动单元，显「待建」，两 tab 文案统一；
                  F6-5：7 型数据提取无人工窗口，显横杠避免「待建」误导-->
              <el-table-column label="窗口状态" width="80" align="center">
                <template #default="{ row }">
                  <span v-if="row.evaltype === '7'" class="pd-none">—</span>
                  <el-tag v-else-if="windowStateOf(row)" size="small" effect="plain"
                    :type="WSTATE_DICT[windowStateOf(row)]?.type ?? 'info'">
                    {{ WSTATE_DICT[windowStateOf(row)]?.label ?? windowStateOf(row) }}
                  </el-tag>
                  <el-tag v-else size="small" effect="plain" type="info">待建</el-tag>
                </template>
              </el-table-column>
              <!--D-52 五列数字下钻：0 值留灰色占位不可点；有权限且 >0 时可点，弹同构任务列表并锁定本组/单元-->
              <el-table-column label="应评" width="60" align="center">
                <template #default="{ row }">
                  <span v-if="canDrill(row.expected)" class="pd-drill" @click="openExpectedDrill(row)">
                    {{ row.expected }}
                  </span>
                  <span v-else class="pd-none">{{ row.expected }}</span>
                </template>
              </el-table-column>
              <!--待评=未完成红、已交=完成绿；0 走占位灰，避免无任务行满屏红（同待处理台账列范式）-->
              <el-table-column label="待评" width="60" align="center">
                <template #default="{ row }">
                  <span v-if="canDrill(row.pending)" class="pd-num-danger pd-drill"
                    @click="openDrill(row, '待评', '1')">{{ row.pending }}</span>
                  <span v-else class="pd-none">{{ row.pending }}</span>
                </template>
              </el-table-column>
              <el-table-column label="已交" width="60" align="center">
                <template #default="{ row }">
                  <span v-if="canDrill(row.submitted)" class="pd-num-success pd-drill"
                    @click="openDrill(row, '已交', '2')">{{ row.submitted }}</span>
                  <span v-else class="pd-none">{{ row.submitted }}</span>
                </template>
              </el-table-column>
              <el-table-column label="关闭" width="60" align="center">
                <template #default="{ row }">
                  <span v-if="canDrill(row.closed)" class="pd-drill" @click="openDrill(row, '关闭', '4')">
                    {{ row.closed }}
                  </span>
                  <span v-else class="pd-none">{{ row.closed }}</span>
                </template>
              </el-table-column>
              <el-table-column label="跳过" width="60" align="center">
                <template #default="{ row }">
                  <span v-if="canDrill(row.exempt)" class="pd-drill" @click="openDrill(row, '跳过', '3')">
                    {{ row.exempt }}
                  </span>
                  <span v-else class="pd-none">{{ row.exempt }}</span>
                </template>
              </el-table-column>
              <!--F3-4 D-61 待再关闭：重开特许且仍待评的任务数，0 不显色；>0 红字可点，钻取固定 REOPENFLAG=1-->
              <el-table-column label="待关闭" title="已经关闭的窗口需要手动关闭任务" width="80" align="center">
                <template #default="{ row }">
                  <span v-if="canDrill(row.reopenCnt)" class="pd-num-danger pd-drill"
                    @click="openReopenDrill(row)">{{ row.reopenCnt }}</span>
                  <span v-else class="pd-none">0</span>
                </template>
              </el-table-column>
              <el-table-column label="待处理" title="待处理台账" width="80" align="center">
                <template #default="{ row }">
                  <el-tag v-if="row.pendingFails > 0" size="small" effect="plain" type="danger">{{ row.pendingFails
                    }}</el-tag>
                  <span v-else class="pd-none">0</span>
                </template>
              </el-table-column>
              <!--F6-5 采集状态（7 型专用，人工行显横杠）：已采绿/缺采红（悬浮明细到人·指标）/默认值灰/跳过灰/定格来源失效橙色 icon-->
              <el-table-column label="采集状态" min-width="210">
                <template #default="{ row }">
                  <div v-if="row.evaltype === '7'" class="pd-ex-tags">
                    <el-tag v-if="row.extractedTickets > 0" size="small" type="success" effect="plain">
                      已采 {{ row.extractedTickets }}
                    </el-tag>
                    <el-tooltip v-if="row.blockedTickets > 0" effect="light" placement="top" :show-after="150"
                      popper-class="pd-blocked-tip">
                      <template #content>
                        <div class="pd-tip-line" v-for="(d, i) in row.blockedDetails.slice(0, 10)" :key="i">
                          {{ d.sheetName }}：{{ d.indname || d.indkey }}
                        </div>
                        <div v-if="row.blockedDetails.length > 10" class="pd-tip-line">
                          ……共 {{ row.blockedDetails.length }} 条
                        </div>
                      </template>
                      <el-tag size="small" type="danger" effect="plain">缺采 {{ row.blockedTickets }}</el-tag>
                    </el-tooltip>
                    <el-tag v-if="row.defvalTickets > 0" size="small" type="info" effect="plain">
                      默认值 {{ row.defvalTickets }}
                    </el-tag>
                    <el-tag v-if="row.skippedLedgers > 0" size="small" type="info" effect="plain">
                      跳过 {{ row.skippedLedgers }}
                    </el-tag>
                    <el-tooltip v-if="row.manualOverrideTickets > 0" effect="light" placement="top" :show-after="150">
                      <template #content>
                        <div>{{ row.manualOverrideTickets }} 个系统接管槽当前是人工值（修正或缺采救场）；</div>
                        <div>自动取数不会覆盖，管理员「立即取数」可按数据池当前值全量刷新</div>
                      </template>
                      <el-tag size="small" type="warning" effect="plain">人工覆盖 {{ row.manualOverrideTickets }}</el-tag>
                    </el-tooltip>
                    <el-tooltip v-if="row.staleFrozenTickets > 0" effect="light" placement="top">
                      <template #content>
                        <div>{{ row.staleFrozenTickets }} 张定格票的来源数据已作废或被清理，分数未动；</div>
                        <div>需要纠正时点「立即取数」破除定格后按当前数据池重取</div>
                      </template>
                      <el-icon class="pd-stale-icon"><WarningFilled /></el-icon>
                    </el-tooltip>
                    <span v-if="row.lastExtractTime" class="pd-ex-time">
                      最近取数 {{ fmtDateTime14(row.lastExtractTime) }}
                    </span>
                    <span v-if="!hasExtractSignal(row)" class="pd-none">待开窗取数</span>
                  </div>
                  <span v-else class="pd-none">—</span>
                </template>
              </el-table-column>
              <!--F6-5 重新采集（116 点码）：仅 7 型行显，弹窗内框定考核对象批量逐人重采-->
              <el-table-column label="操作" width="96" align="center" fixed="right">
                <template #default="{ row }">
                  <el-button v-if="row.evaltype === '7' && canRefetch" link type="primary"
                    @click="openRefetch(row)">
                    立即取数
                  </el-button>
                  <span v-else class="pd-none">—</span>
                </template>
              </el-table-column>
            </el-table>
            </div>
          </div>
        </el-tab-pane>

        <!--==================== P5 考核结果（121/122/123 点码；评价收口与版本工作台；R2c 页签改名，name 不变） ====================-->
        <el-tab-pane v-if="canQueryCalibration && ['4', '5', '6', '7', '8'].includes(detail?.cycle.cstate ?? '')"
          label="考核结果" name="calibration">
          <Perfcycle_calibration_tab :key="cycleId" ref="calibrationTabRef" :cycle-id="cycleId"
            :cstate="detail?.cycle.cstate ?? ''" @changed="onCalibrationChanged" />
        </el-tab-pane>

        <!--==================== 评价任务钻取（F3-2b M4；093 点码门控，无权限整个页签不渲染） ====================-->
        <el-tab-pane v-if="canQueryEtask" label="评价任务" name="etask">
          <Perfcycle_etask_tab ref="etaskTabRef" :cycle-id="cycleId"
            :cycle-name="detail?.cycle?.name ?? ''"
            :group-names="detail?.groupNames ?? {}" :unit-names="detail?.unitNames ?? {}"
            :windows="detail?.windows ?? []" @changed="onEtaskChanged" />
        </el-tab-pane>

        <!--==================== 区2 花名册 ====================-->
        <el-tab-pane label="花名册" name="roster">
          <div class="pd-pane-card">
            <!--工具条：左=人数与系数说明，右=操作按钮+检索控件（统一贴右）-->
            <div class="pd-toolbar">
              <div class="pd-toolbar-info">
                <span>考核对象 {{ sheetsResult.totalSize }} 人</span>
                <el-tooltip placement="top" effect="light">
                  <template #content>
                    <div class="pd-tip">负荷与价值系数 COEF：按人调节总分的旋钮，默认 1.0000。</div>
                    <div class="pd-tip">总分默认聚合时系统自动乘一次系数（公式模式需在公式中显式引用 {sheet.coef}）；放大后仍受根组上限钳制。</div>
                  </template>
                  <el-icon class="pd-title-icon">
                    <InfoFilled />
                  </el-icon>
                </el-tooltip>
              </div>
              <div class="pd-toolbar-actions">
                <el-button v-if="canEditSheet" type="primary" icon="Plus" plain @click="openSheetAdd()">补建</el-button>
                <el-button v-if="canEditSheet" type="danger" icon="Remove" plain :disabled="!sheetSelection.length"
                  @click="removeSheets()">移除所选（{{
                  sheetSelection.length }}）</el-button>
                <el-button v-if="canEditSheet" icon="EditPen" plain :disabled="!sheetSelection.length"
                  @click="batchCoef()">批量改系数</el-button>
                <el-input v-model="sheetKeyword" placeholder="姓名/登录名" clearable class="pd-search"
                  @keyup.enter="reloadSheets()" @clear="reloadSheets()" />
                <el-select v-model="sheetSstateFilter" placeholder="表态" clearable class="pd-filter"
                  @change="reloadSheets()">
                  <el-option v-for="(v, k) in SSTATE_DICT" :key="k" :label="v.label" :value="k" />
                </el-select>
                <el-select v-model="sheetExemptFilter" placeholder="特殊处理" clearable class="pd-filter"
                  @change="reloadSheets()">
                  <el-option label="仅特殊处理" value="1" />
                </el-select>
                <el-button icon="Search" type="info" plain @click="reloadSheets()">查询</el-button>
              </div>
            </div>
            <div class="pd-table-wrap">
            <el-table v-loading="sheetsLoading" :data="sheetsResult.data as SheetRow[]" stripe class="pd-table"
              row-key="ID" height="100%" @selection-change="onSheetSelection">
              <!--勾选=页内语义（无 reserve-selection）：翻页/重查清勾选，视觉与按钮计数天然一致（审查 M2）-->
              <el-table-column type="selection" width="50" :selectable="sheetRemovable" />
              <el-table-column label="姓名" min-width="110" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.OBJNAME || row.OBJKEY }}</template>
              </el-table-column>
              <el-table-column prop="OBJKEY" label="登录名" min-width="110" show-overflow-tooltip />
              <el-table-column label="机构" min-width="130" show-overflow-tooltip>
                <template #default="{ row }">{{ row.ORGNAME ?? '—' }}</template>
              </el-table-column>
              <el-table-column label="主岗" min-width="120" show-overflow-tooltip>
                <template #default="{ row }">{{ row.POSTNAME ?? '—' }}</template>
              </el-table-column>
              <el-table-column label="表态" width="110" align="center">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain" :type="SSTATE_DICT[row.SSTATE]?.type ?? 'info'">
                    {{ SSTATE_DICT[row.SSTATE]?.label ?? row.SSTATE }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="系数" width="120" align="center">
                <template #default="{ row }">
                  <el-button v-if="canEditSheet" type="primary" link @click="editCoef(row)">
                    {{ Number(row.COEF).toFixed(4) }}
                  </el-button>
                  <span v-else>{{ Number(row.COEF).toFixed(4) }}</span>
                </template>
              </el-table-column>
              <el-table-column width="150" align="center">
                <template #header>
                  <span class="pd-head-tip">
                    特殊处理
                    <el-tooltip placement="top" effect="light">
                      <template #content>
                        <div class="pd-tip">标记本期不按正常流程定档的人，例如试用期不定档、病事假超半年、立案未结等（默认可配原因，完整清单以数据字典为准）。</div>
                        <div class="pd-tip">标记后不参与排名、不占优秀等次名额、不发最终等次；已收评价照常算分并展示。</div>
                        <div class="pd-tip">可随时改回「正常」，人员按周期阶段回流常规流程。</div>
                        <div class="pd-tip">原因清单在「系统管理 → 数据字典」中维护，字典实体标识为
                          PERF_EXEMPT_TYPE（缺失时按此标识新建实体、其下添加字典项即可被识别），可按需新增或停用；「正常」「其他」为系统内置项。</div>
                      </template>
                      <el-icon class="pd-head-icon">
                        <InfoFilled />
                      </el-icon>
                    </el-tooltip>
                  </span>
                </template>
                <template #default="{ row }">
                  <el-select v-if="canEditSheet" :model-value="row.EXEMPTTYPE" size="small" class="pd-exempt"
                    @change="(v: string) => setExempt(row, v)">
                    <!--9 态只能取消（服务端闸：置≠0 要求 SSTATE 1~4），非 0 选项禁用防必败提交（审查 L1）-->
                    <el-option v-for="o in exemptOptions" :key="o.keyid" :label="o.name" :value="o.keyid"
                      :disabled="row.SSTATE === '9' && o.keyid !== '0'" />
                  </el-select>
                  <span v-else>{{ exemptNameMap[row.EXEMPTTYPE] ?? exemptFallbackName(row.EXEMPTTYPE) }}</span>
                </template>
              </el-table-column>
              <!--单行省略+原生 title 全文提示（不依赖 show-overflow-tooltip）；可点文本用 inline-block span-->
              <el-table-column label="说明" min-width="150">
                <template #default="{ row }">
                  <span v-if="canEditSheet" class="pd-note-link pd-note-ellipsis" :title="row.NOTE || ''"
                    @click="editNote(row)">{{ row.NOTE || '添加说明' }}</span>
                  <span v-else class="pd-note-ellipsis" :title="row.NOTE || ''">{{ row.NOTE || '—' }}</span>
                </template>
              </el-table-column>
              <!--F3-4 手动关闭考核表（090 reclose，评价中 4→待校准 5；首次收口与重开返工后再关闭同入口）：
                  仅评价中(4)考核表显；原子硬校仍有待评任务时服务端点名。F4 过程数据入口（105/106 任一即可见）-->
              <el-table-column label="操作" width="190" align="center" fixed="right">
                <template #default="{ row }">
                  <span class="pd-op-cell">
                    <el-button v-if="canQueryProcess" link type="primary" @click="openProcessDrawer(row)">
                      过程数据
                    </el-button>
                    <el-button v-if="canCorrect && row.SSTATE === '4'" link type="warning"
                      @click="recloseSheet(row)">
                      关闭
                    </el-button>
                    <span v-if="!canQueryProcess && !(canCorrect && row.SSTATE === '4')" class="pd-none">—</span>
                  </span>
                </template>
              </el-table-column>
            </el-table>
            </div>
            <div class="pd-pager">
              <el-pagination layout="total, prev, pager, next" :total="sheetsResult.totalSize"
                v-model:current-page="sheetPage" :page-size="sheetPageSize" @current-change="loadSheets()" />
            </div>
          </div>
        </el-tab-pane>

        <!--==================== 区3 360互评设置（F2b：无 360 组时整个页签不渲染；内层 card 页签每组一个工作台） ====================-->
        <el-tab-pane v-if="detail?.raterStats.length" name="pick">
          <template #label>
            <span class="pd-tab-label">
              360互评设置
              <el-tooltip v-if="nonCompliantCount > 0" effect="light" placement="top">
                <template #content>
                  <div>未达配置下限的被评人数（各 360 组合计）</div>
                  <div>合规为管理预警，不阻断开窗：不足部分按「解析失败」策略跳过或转人工</div>
                </template>
                <el-tag size="small" type="warning" effect="dark">不合规 {{ nonCompliantCount }}</el-tag>
              </el-tooltip>
            </span>
          </template>
          <div class="pd-pane-card">
            <el-tabs v-model="activeRaterGroup" type="card" class="pd-rater-tabs">
              <el-tab-pane v-for="rs in detail?.raterStats ?? []" :key="rs.groupId" :name="rs.groupId">
                <template #label>
                  <span class="pd-rater-label">
                    {{ rs.groupName }}
                    <span class="pd-rater-mode">{{ rs.pickmode === '2' ? '圈定档' : '直发档' }}</span>
                    <span class="pd-rater-count" :class="{ 'is-warn': (rs.readyCount ?? 0) < (rs.sheetCount ?? 0) }"
                      :title="(rs.readyCount ?? 0) < (rs.sheetCount ?? 0)
                        ? `未达标被评人：${rs.unreadyNames?.join('、') ?? ''}` : ''">
                      被评 {{ rs.sheetCount ?? 0 }} · 合规 {{ rs.readyCount ?? 0 }}
                    </span>
                    <span v-if="rs.disabledNames?.length" class="pd-rater-disabled"
                      :title="`有效名单中当前停用/离职：${rs.disabledNames.join('、')}`">
                      停用 {{ rs.disabledNames.length }}
                    </span>
                  </span>
                </template>
                <!--v-if 激活才渲染：切走即销毁，组内状态天然重置且只保留当前组请求；
                    paneRefreshKey 变化（花名册补建/移除）强制重建-->
                <Perfcycle_rater_group_pane v-if="activeRaterGroup === rs.groupId"
                  :key="`${rs.groupId}-${paneRefreshKey}`" :cycle-id="cycleId" :stat="rs" :can-pick="canPick"
                  :sheet-options="raterSheetOptions" @changed="onRaterChanged" />
              </el-tab-pane>
            </el-tabs>
          </div>
        </el-tab-pane>

        <!--==================== 区4 失败台账（F2a-3 起可人工处置） ====================-->
        <el-tab-pane name="fails">
          <template #label>
            <span class="pd-tab-label">
              失败台账
              <el-tag v-if="(detail?.failStats.pending ?? 0) > 0" size="small" type="danger" effect="dark">待处理 {{
                detail?.failStats.pending }}</el-tag>
            </span>
          </template>
          <div class="pd-pane-card">
            <div class="pd-toolbar">
              <div class="pd-toolbar-info">
                <span>待处理 {{ detail?.failStats.pending ?? 0 }} · 已结案 {{ detail?.failStats.closed ?? 0 }}</span>
                <el-tooltip placement="top" effect="light">
                  <template #content>仅开窗中评价组可处置；系统自动跳过（SYSTEM）不支持人工恢复</template>
                  <el-icon class="pd-title-icon"><InfoFilled /></el-icon>
                </el-tooltip>
              </div>
              <div class="pd-toolbar-actions">
                <!--状态筛选优先：选了具体处置态时开关置灰（精确过滤本身就能看到结案态）-->
                <el-tooltip placement="top" effect="light"
                  :disabled="!failFstateFilter" content="状态筛选中，先清空处置态下拉再用本开关">
                  <el-checkbox v-model="showClosed" :disabled="!!failFstateFilter" class="pd-closed-check"
                    @change="reloadFails()">显示已结案</el-checkbox>
                </el-tooltip>
                <el-select v-model="failFstateFilter" placeholder="处置态" clearable class="pd-filter"
                  @change="reloadFails()">
                  <el-option v-for="(v, k) in FSTATE_DICT" :key="k" :label="v.label" :value="k" />
                </el-select>
                <el-button icon="Search" plain @click="reloadFails()">查询</el-button>
              </div>
            </div>
            <div class="pd-table-wrap">
            <el-table v-loading="failsLoading" :data="failResult.data as FailRow[]" stripe class="pd-table"
              height="100%">
              <el-table-column fixed="left" label="被评人" min-width="100" show-overflow-tooltip>
                <template #default="{ row }">{{ row.OBJNAME || row.SHEETID }}</template>
              </el-table-column>
              <el-table-column label="评价组" min-width="120" show-overflow-tooltip>
                <template #default="{ row }">{{ detail?.groupNames[row.GROUPID] ?? row.GROUPID }}</template>
              </el-table-column>
              <el-table-column label="评分单元" min-width="120" show-overflow-tooltip>
                <template #default="{ row }">{{ detail?.unitNames[row.UNITID] ?? row.UNITID }}</template>
              </el-table-column>
              <el-table-column label="评价人型" width="100" align="center">
                <template #default="{ row }">{{ EVALTYPE_DICT[row.EVALTYPE] ?? row.EVALTYPE }}</template>
              </el-table-column>
              <el-table-column label="失败类型" width="140" align="center">
                <template #default="{ row }">
                  <span class="pd-failtype">
                    {{ FAILTYPE_DICT[row.FAILTYPE] ?? row.FAILTYPE }}
                    <!--v-if 挂外层 tooltip，el-icon 作唯一稳定触发节点（EP OnlyChild 坑）；show-after 防划行乱闪-->
                    <el-tooltip v-if="row.REASON" effect="light" placement="top" :show-after="200"
                      popper-class="pd-reason-popper">
                      <template #content>{{ row.REASON }}</template>
                      <el-icon class="pd-reason-icon"><InfoFilled /></el-icon>
                    </el-tooltip>
                  </span>
                </template>
              </el-table-column>
              <el-table-column label="处理时间" width="160">
                <template #default="{ row }">{{ fmtDateTime14(row.HANDLETIME) || '—' }}</template>
              </el-table-column>
              <el-table-column label="处置态" width="110" fixed="right" align="center">
                <template #default="{ row }">
                  <!--单行胶囊：人数/自动语义并作文案，完整评价人名单降级为悬停浮层；
                      v-if 挂外层 tooltip、el-tag 作唯一稳定触发节点（EP OnlyChild 坑）-->
                  <el-tooltip v-if="row.FSTATE === '2' && assigneeList(row).length" effect="light" placement="top"
                    popper-class="pd-assignees-popper">
                    <template #content>
                      <div v-for="a in assigneeList(row)" :key="a.login || a.name" class="pd-assignee-line">
                        {{ a.login ? `${a.name}（${a.login}）` : a.name }}
                      </div>
                    </template>
                    <el-tag size="small" effect="plain" :type="FSTATE_DICT[row.FSTATE]?.type ?? 'info'">
                      {{ fstateTagText(row) }}
                    </el-tag>
                  </el-tooltip>
                  <el-tag v-else size="small" effect="plain" :type="FSTATE_DICT[row.FSTATE]?.type ?? 'info'">
                    {{ fstateTagText(row) }}
                  </el-tag>
                </template>
              </el-table-column>

              <el-table-column v-if="canHandle" label="操作" width="120" align="center" fixed="right">
                <template #default="{ row }">
                  <template v-if="unitWindowOpen(row.UNITID)">
                    <el-button v-if="row.FSTATE === '1' || row.FSTATE === '2'" type="primary" link
                      @click="openAssign(row)">指派</el-button>
                    <el-button v-if="row.FSTATE === '1' || row.FSTATE === '2'" type="warning" link
                      @click="skipFail(row)">跳过</el-button>
                    <el-button v-if="row.FSTATE === '3' && row.HANDLERKEY !== 'SYSTEM'" type="success" link
                      @click="reviveFail(row)">恢复</el-button>
                    <span v-if="row.FSTATE === '4' || (row.FSTATE === '3' && row.HANDLERKEY === 'SYSTEM')"
                      class="pd-none">—</span>
                  </template>
                  <span v-else class="pd-none" title="待开窗由开窗执行物化，已关窗定格不可处置">未开窗</span>
                </template>
              </el-table-column>
            </el-table>
            </div>
            <div class="pd-pager">
              <el-pagination layout="total, prev, pager, next" :total="failResult.totalSize"
                v-model:current-page="failPage" :page-size="failPageSize" @current-change="loadFails()" />
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>
    <template #footer>
      <el-button @click="visible = false">关闭</el-button>
    </template>
  </el-drawer>

  <!--建窗/批量建窗/改期小窗（嵌套白底，同表单三模式）-->
  <el-dialog v-model="winFormVisible" :title="winFormTitle"
    width="min(480px, 100vw - 16px)" append-to-body :close-on-click-modal="false">
    <el-form label-width="110px">
      <el-form-item label="评价人单元">
        <template v-if="winFormMode === 'batchCreate' || winFormMode === 'batchReschedule'">
          <div class="pd-win-batch-units">
            <el-tag v-for="r in (winFormMode === 'batchCreate' ? batchCreateRows : batchRescheduleRows)"
              :key="r.unitId" size="small" effect="plain" class="pd-win-batch-tag">
              {{ r.groupName }} / {{ r.unitName }}
            </el-tag>
          </div>
        </template>
        <span v-else>{{ winFormRow?.groupName }} / {{ winFormRow?.unitName }}</span>
      </el-form-item>
      <el-form-item label="窗口起止日" required>
        <el-date-picker v-model="winDateRange" type="daterange" value-format="YYYYMMDD" range-separator="至"
          start-placeholder="起" end-placeholder="止" style="width: 100%" popper-class="pd-win-calendar">
          <template #default="cell">
            <div class="pd-win-cell" :class="cellClasses(cell)">
              <span>{{ cell.text }}</span>
            </div>
          </template>
        </el-date-picker>
        <div class="pd-win-cycle-hint">
          考核期间：{{ fmtDate8(detail?.cycle.begindate) }} 至 {{ fmtDate8(detail?.cycle.enddate) }}
          （淡蓝=考核期间参考带，深蓝=已选窗口范围；窗口可超出期间，期外日期照常点选）
        </div>
      </el-form-item>
    </el-form>
    <div class="pd-hint pd-win-hint">
      <template v-if="winFormMode === 'create'">
        保存后建出「待开」窗口行；到点自动开窗/立即开窗执行随 F2a 上线后生效。
      </template>
      <template v-else-if="winFormMode === 'batchCreate'">
        本次 {{ batchCreateRows.length }} 个单元共用同一组起止日期，逐单元独立建「待开」窗口行；
        已存在窗口行的单元会在结果中单独报错，不影响其余单元。
      </template>
      <template v-else-if="winFormMode === 'batchReschedule'">
        本次 {{ batchRescheduleRows.length }} 个单元共用同一组起止日期，逐单元独立改期；
        只调整窗口起止，窗口状态与已物化任务、已交评价单不受影响；已关定格单元会在结果中单独报错。
      </template>
      <template v-else>
        改期只调整窗口起止，窗口状态不变、已物化的评价任务和已交评价单不受影响；
        将来评分面填写门禁与到点自动关窗按新时间生效。已关定格的窗口不能改期。
      </template>
    </div>
    <template #footer>
      <el-button @click="winFormVisible = false">取消</el-button>
      <el-button type="primary" :loading="winSaving" :disabled="!winDateRange || winDateRange.length !== 2"
        @click="saveWindow()">{{ winFormMode === 'reschedule' ? '保存改期'
          : winFormMode === 'batchReschedule' ? `改期（${batchRescheduleRows.length} 个单元）`
          : `建窗（${winFormMode === 'batchCreate' ? batchCreateRows.length : 1} 个单元）` }}</el-button>
    </template>
  </el-dialog>

  <!--补建小窗（F1-5）-->
  <Perfcycle_sheet_add_win ref="sheetAddRef" @created="onSheetsChanged()" />

  <!--F4 过程数据人员抽屉（两条时间线各自按 105/106 读点码整区显隐）-->
  <Perfprocess_person_drawer v-model="processDrawerOpen" :sheet="processSheet"
    :cycle-name="detail?.cycle.name" :cycle-begin="detail?.cycle.begindate"
    :cycle-end="detail?.cycle.enddate" />


  <!--F2a-3 台账指派小窗-->
  <Perfcycle_fail_assign_win v-model="assignVisible" :fail-row="assignRow" :unit-name="assignUnitName"
    @saved="onFailHandled" />

  <!--F6-5 数据提取重新采集（116 点码；框定考核对象逐人串行，破定格+审计在后端收口）-->
  <Perfcycle_refetch_dialog v-model="refetchOpen" :cycle-id="cycleId"
    :group-id="refetchScope.groupId" :unit-id="refetchScope.unitId" :unit-name="refetchScope.unitName"
    :abnormal-sheet-ids="refetchScope.abnormalSheetIds" @refetched="onRefetched" />

  <!--D-52 进度看板数字下钻窗（组/单元锁定+状态预设，窗内写操作联动本窗看板刷新）-->
  <Perfcycle_etask_drill_win v-model="drillOpen" :scope="drillScope" :cycle-id="cycleId"
    :cycle-name="detail?.cycle?.name ?? ''"
    :group-names="detail?.groupNames ?? {}" :unit-names="detail?.unitNames ?? {}"
    :windows="detail?.windows ?? []" @changed="onEtaskChanged" />

  <!--F1b 确认下钻窗（v-if 重建：每次开窗预设/分页/勾选零残留；非确认中周期只读）-->
  <Perfcycle_confirm_drill_win v-if="confirmDrillOpen" v-model="confirmDrillOpen" :cycle-id="cycleId"
    :initial-filter="confirmDrillFilter"
    :need-mgr-confirm="detail?.cycle.needMgrConfirm !== false"
    :readonly="detail?.cycle.cstate !== '2'" @changed="onConfirmChanged" />
</template>

<script setup lang="ts">
//周期详情四区（P4-F1-5）：GET api/perfcycle/{id} + 花名册/名单/台账三路分页 + 五个维护动作。
//只读区（圈定/台账）不放处置按钮（F2a/F2b 接通后点亮）；冻结名映射缺失时退化为显示 ID。
import { computed, nextTick, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { InfoFilled, WarningFilled } from '@element-plus/icons-vue';
import dayjs from 'dayjs';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import QueryUtils from '@/hook/farmQueryUtils';
import Perfcycle_sheet_add_win from './perfcycle_sheet_add_win.vue';
import Perfcycle_rater_group_pane from './perfcycle_rater_group_pane.vue';
import Perfcycle_fail_assign_win from './perfcycle_fail_assign_win.vue';
import Perfcycle_etask_tab from './perfcycle_etask_tab.vue';
import Perfcycle_etask_drill_win from './perfcycle_etask_drill_win.vue';
import Perfcycle_confirm_drill_win from './perfcycle_confirm_drill_win.vue';
import Perfcycle_refetch_dialog from './perfcycle_refetch_dialog.vue';
import Perfcycle_calibration_tab from './perfcycle_calibration_tab.vue';
import Perfcycle_stage_card from './perfcycle_stage_card.vue';
import Perfcycle_publish_card from './perfcycle_publish_card.vue';
type StageCardInstance = InstanceType<typeof Perfcycle_stage_card>;
import Perfprocess_person_drawer from '../../perfprocess/components/perfprocess_person_drawer.vue';
import type { ProcessSheetRow } from '../../perfprocess/utils/perfprocess';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import {
  SSTATE_DICT, WSTATE_DICT, FSTATE_DICT,
  FAILTYPE_DICT, EVALTYPE_DICT, fmtDate8, fmtDateTime14, fmtDay,
  FALLBACK_EXEMPT_OPTIONS, loadExemptOptions, exemptFallbackName,
} from '../utils/perfcycle';
import type {
  CycleDetailView, DetailWindowRow, SheetRow, FailRow, ExemptOption, WindowOpenResult,
  WindowCloseResult, FailHandleResult, BatchResult, ProgressRow, ConfirmFilter,
} from '../utils/perfcycle';
import type { EtaskDrillScope } from '../../perfetask/utils/perfetask';

const emit = defineEmits<{ (e: 'changed'): void }>();
const { hasPerm } = usePermission();
const canEditSheet = computed(() => hasPerm('perfSheet.edit')
  && ['1', '2', '3', '4'].includes(detail.value?.cycle.cstate ?? '1'));
const canAdvance = computed(() => hasPerm('perfCycle.advance')
  && ['2', '3', '4'].includes(detail.value?.cycle.cstate ?? ''));
const canPick = computed(() => hasPerm('perfEtask.pick'));
/** F2a-3 台账人工处置（指派/跳过/恢复，点码 086） */
const canHandle = computed(() => hasPerm('perfEtask.handle'));
/** F3-2b M4 评价任务钻取 tab（093 管理员查询；ROLE-EMP 不授，员工默认角色看不到本页签） */
const canQueryEtask = computed(() => hasPerm('perfEtask.query'));
/** F3-4 任务纠错套件（090：统一重开/任务改派/人工关闭/考核表关闭 reclose） */
const canCorrect = computed(() => hasPerm('perfEtask.correct')
  && ['2', '3', '4'].includes(detail.value?.cycle.cstate ?? ''));
/** F4 过程数据人员抽屉（105/106 任一读点码即可见入口；抽屉内两条时间线各自再按点码整区显隐） */
const canQueryProcess = computed(() =>
  hasPerm('perfCheckin.query') || hasPerm('perfKeyevent.query'));
/** F6-5 重新采集（116：破定格高风险动作，独立点码半权限授权） */
const canRefetch = computed(() => hasPerm('perfSheet.refetch')
  && ['2', '3', '4'].includes(detail.value?.cycle.cstate ?? ''));
const canQueryCalibration = computed(() => hasPerm('perfCalibration.query'));
const calibrationTabRef = ref<InstanceType<typeof Perfcycle_calibration_tab>>();
function onCalibrationChanged() {
  loadDetail();
  emit('changed');
}
/** 评价收口按钮与护栏查询同源：121 查护栏 + 122 执行，避免半权限角色打开即收到 403。 */
const canEditCalibration = computed(() => hasPerm('perfCalibration.edit'));
const canCloseEval = computed(() => canQueryCalibration.value && canEditCalibration.value);
/** 完成校准并公示的后端组合门：123 完成校准 + 124 公示管理，前端逐项对齐。 */
const canCompleteCalibration = computed(() => hasPerm('perfCalibration.complete') && hasPerm('perfPublic.manage'));
const stageCardRef = ref<StageCardInstance>();
/** 阶段卡刷新：详情与考核结果表同时重载（表未激活时后台预取，切过去即最新） */
function onCalibrationRefresh() {
  loadDetail();
  calibrationTabRef.value?.reload();
}
/** R4e 正式发布成功：详情驱动阶段卡进入已发布，同时刷新宿主周期列表与结果页。 */
function onPublished() {
  loadDetail();
  calibrationTabRef.value?.reload();
  emit('changed');
}
const processDrawerOpen = ref(false);
const processSheet = ref<ProcessSheetRow | null>(null);
const openProcessDrawer = (row: SheetRow): void => {
  processSheet.value = { ID: row.ID, OBJKEY: row.OBJKEY, OBJNAME: row.OBJNAME };
  processDrawerOpen.value = true;
};
const etaskTabRef = ref<InstanceType<typeof Perfcycle_etask_tab>>();

/**
 * 评价任务写动作（退回/强制放行/指定改派，含钻取窗内发起）后：
 * 刷详情（进度看板计数）+ 通知宿主周期列表 + 让已激活的评价任务 tab 常驻实例重载（M1 单审项，
 * 否则该 tab 保持陈旧 TSTATE，切回后可对必败操作发起点击）；子表自身已自行重载。
 */
function onEtaskChanged() {
  loadDetail();
  etaskTabRef.value?.reloadIfLoaded();
  emit('changed');
}

/** D-52 进度看板数字下钻：0 值不可点（无任务可看），且与评价任务 tab 同走 093 权限门 */
const drillOpen = ref(false);
const drillScope = ref<EtaskDrillScope | null>(null);
function canDrill(count: number): boolean {
  return canQueryEtask.value && count > 0;
}
/** 单态列（待评 1/已交 2/关闭 4/跳过 3） */
function openDrill(row: ProgressRow, metric: string, tstate: string) {
  drillScope.value = { groupId: row.groupId, unitId: row.unitId, metric, tstate };
  drillOpen.value = true;
}
/** 应评列：待评+已交+关闭三态合集，跳过票 3 不入（与 expected 计数严格同口径） */
function openExpectedDrill(row: ProgressRow) {
  drillScope.value = {
    groupId: row.groupId, unitId: row.unitId, metric: '应评', tstates: ['1', '2', '4'],
  };
  drillOpen.value = true;
}
/** F3-4 D-61 待再关闭列：组/单元锁定 + REOPENFLAG=1 固定过滤（核心件透传服务端白名单规则） */
function openReopenDrill(row: ProgressRow) {
  drillScope.value = {
    groupId: row.groupId, unitId: row.unitId, metric: '待再关闭', reopenFlag: '1',
  };
  drillOpen.value = true;
}

/*---------------- F6-5 数据提取（7 型）采集状态与重新采集 ----------------*/
const refetchOpen = ref(false);
const refetchScope = ref<{ groupId: string; unitId: string; unitName: string; abnormalSheetIds: string[] }>({
  groupId: '', unitId: '', unitName: '', abnormalSheetIds: [],
});
function openRefetch(row: ProgressRow) {
  refetchScope.value = {
    groupId: row.groupId,
    unitId: row.unitId,
    unitName: row.unitName,
    //默认勾选集=缺采明细涉及的考核对象（异常驱动；定格失效/跳过是单元级聚合无到人明细）
    abnormalSheetIds: (row.blockedDetails ?? []).map((d) => d.sheetId),
  };
  refetchOpen.value = true;
}
/** 重采成功后：看板四态重算 + 宿主周期列表刷新 */
function onRefetched() {
  loadDetail();
  emit('changed');
}
/** 7 型行采集信号全 0=尚未开窗取数，显占位文案而非一串空标签（F7-S4 人工覆盖也算信号） */
function hasExtractSignal(row: ProgressRow): boolean {
  return row.extractedTickets + row.blockedTickets + row.defvalTickets
    + row.skippedLedgers + row.staleFrozenTickets + (row.manualOverrideTickets ?? 0) > 0;
}

/*---------------- F1b 目标确认卡片/下钻 ----------------*/
const confirmDrillOpen = ref(false);
const confirmDrillFilter = ref<ConfirmFilter>('pending');
/** 卡片胶囊点击：带预设口径开下钻（窗内可改选，v-if 重建保证零残留） */
function openConfirmDrill(filter: ConfirmFilter) {
  confirmDrillFilter.value = filter;
  confirmDrillOpen.value = true;
}
/** 确认写操作（改期/强制/强制推进）后：详情统计+花名册+宿主周期列表三路刷新 */
function onConfirmChanged() {
  //阶段变化由 syncStageDefaultTab 在详情返回后统一激活并刷新目标页签，避免旧阶段 props 挡住加载
  loadDetail();
  reloadSheets();
  emit('changed');
}

/**
 * 看板行→窗口态映射（键=groupId|unitId，与 PerfProgressBoardBuilder 的 GID|UID 同构）。
 * 评价进度 tab 复用窗口管理 tab 的 WSTATE_DICT 口径；无窗口行（WINDJSON 未配置）Map 中缺键，列内显「待建」。
 */
const windowStateMap = computed<Map<string, string>>(() => {
  const map = new Map<string, string>();
  for (const w of detail.value?.windows ?? []) {
    if (w.wstate) {
      map.set(`${w.groupId}|${w.unitId}`, w.wstate);
    }
  }
  return map;
});

/** 看板行查窗口态：待开/已开/已关；无窗口行（WINDJSON 未配置）返回空串，模板显「待建」 */
function windowStateOf(row: ProgressRow): string {
  return windowStateMap.value.get(`${row.groupId}|${row.unitId}`) ?? '';
}

/**
 * 交卷率（评价进度页签胶囊）= 已交真人任务 ÷ 应评真人任务（拍板口径）。
 * 跳过（NONE 占位）不参与；关闭（TSTATE=4，关窗未交）留在 expected 分母里如实拉低；
 * 7 型数据提取行无真人任务（expected 恒 0）显式过滤，口径不依赖巧合；
 * 无真人任务（应评为 0）返回 null，不显示胶囊避免 0/0 假象。
 */
const submitRate = computed<number | null>(() => {
  const rows = (detail.value?.progress ?? []).filter((r) => r.evaltype !== '7');
  let expected = 0;
  let submitted = 0;
  for (const r of rows) {
    expected += r.expected;
    submitted += r.submitted;
  }
  if (expected === 0) { return null; }
  return Math.round((submitted / expected) * 100);
});
/** 100% 绿、0% 灰、进行中蓝 */
const rateTagType = computed<'success' | 'info' | 'primary'>(() => {
  const r = submitRate.value;
  if (r === null || r === 0) { return 'info'; }
  return r >= 100 ? 'success' : 'primary';
});

/**
 * 关窗率（周期管理页签胶囊）= 已关窗定格（WSTATE=3）的评价人单元 ÷ 评价人单元总数。
 * 关窗是窗口生命周期终态，100% 即全部窗口定格、窗口阶段无后续（区别于把"进行中已开"也算分子的开窗率）。
 * 分母取 progress 的 1~6 型 unitId 去重集合：F6-5 起 progress 含 7 型行，必须显式排除
 * 无人工窗口的数据提取单元，否则分母被撑大、关窗率虚低；
 * 与交卷率对照可暴露关窗定格的未交票。无评价单元返 null 不显示胶囊，避免 0/0 假象。
 */
const windowCloseRate = computed<number | null>(() => {
  const evalUnitIds = new Set(
    (detail.value?.progress ?? []).filter((r) => r.evaltype !== '7').map((r) => r.unitId));
  if (evalUnitIds.size === 0) { return null; }
  const closed = (detail.value?.windows ?? [])
    .filter((w) => evalUnitIds.has(w.unitId) && w.wstate === '3').length;
  return Math.round((closed / evalUnitIds.size) * 100);
});
/** 与交卷率胶囊同色规：100% 绿（全部定格）、0% 灰、进行中蓝 */
const windowCloseRateTagType = computed<'success' | 'info' | 'primary'>(() => {
  const r = windowCloseRate.value;
  if (r === null || r === 0) { return 'info'; }
  return r >= 100 ? 'success' : 'primary';
});

/**
 * 不合规被评人合计（360 互评设置页签胶囊）：各 360 组 被评人数−合规人数 之和，
 * 与内层组页签 is-warn 判定同口径；全合规为 0 时不渲染胶囊（无问题不打扰）。
 */
const nonCompliantCount = computed(() => {
  const stats = detail.value?.raterStats ?? [];
  return stats.reduce((sum, s) =>
    sum + Math.max(0, (s.sheetCount ?? 0) - (s.readyCount ?? 0)), 0);
});

const visible = ref(false);
const tableReady = ref(false);
const detailLoading = ref(false);
const activeTab = ref('overview');
const detail = ref<CycleDetailView>();

/** 首次打开与阶段真实变化时进入当前阶段主工作区；普通详情刷新不抢夺用户手动选择的页签 */
const STAGE_DEFAULT_TABS: Record<string, string> = {
  '1': 'roster',
  '2': 'roster',
  '3': 'overview',
  '4': 'progress',
  '5': 'calibration',
  '6': 'calibration',
  '7': 'calibration',
  '8': 'roster',
};
let lastStageCstate = '';
function syncStageDefaultTab(cstate: string) {
  if (!cstate || cstate === lastStageCstate) { return; }
  lastStageCstate = cstate;
  const preferred = STAGE_DEFAULT_TABS[cstate] ?? 'roster';
  //考核结果页签同时受查询点码门控；无权限时回退到始终可见的花名册，避免空白工作区
  const target = preferred === 'calibration' && !canQueryCalibration.value ? 'roster' : preferred;
  //阶段变化后即使目标页签曾加载过也要刷新；若 EP 已发 tab-change，这里的二次激活会被 loadedTabs 去重
  loadedTabs.delete(target);
  activeTab.value = target;
  nextTick(() => {
    //等待 v-if 页签及子组件真实挂载，且用户没有在这一拍内手动切走，再显式走统一加载入口
    if (activeTab.value === target) { onTabChange(target); }
  });
}

/*---------------- 区2 花名册 ----------------*/
const sheetsResult: DataResult = reactive(QueryUtils.getDefaultResult());
const sheetsLoading = ref(false);
const sheetPage = ref(1);
const sheetPageSize = 20;
const sheetKeyword = ref('');
const sheetSstateFilter = ref('');
const sheetExemptFilter = ref('');
const sheetSelection = ref<SheetRow[]>([]);
const sheetAddRef = ref<InstanceType<typeof Perfcycle_sheet_add_win>>();
/** 特殊处理原因：初始内置两项（正常/其他），字典到达后合并；失败永不白屏 */
const exemptOptions = ref<ExemptOption[]>(FALLBACK_EXEMPT_OPTIONS.map((o) => ({ ...o })));
const exemptNameMap = computed<Record<string, string>>(() =>
  Object.fromEntries(exemptOptions.value.map((o) => [o.keyid, o.name])));
let cycleId = '';
/**每次 openWin 递增：跨周期旧响应一律失效；各资源序号另防同周期筛选/翻页乱序覆盖。 */
let detailSessionSeq = 0;
let detailRequestSeq = 0;
let sheetsRequestSeq = 0;
let raterOptionsRequestSeq = 0;
let failsRequestSeq = 0;
function isCurrentCycle(session: number, requestCycleId: string): boolean {
  return session === detailSessionSeq && requestCycleId === cycleId;
}

/*---------------- 区3 圈定工作台（F2b；单组工作台下沉 perfcycle_rater_group_pane） ----------------*/
/** 当前激活的 360 组页签；pane 激活才渲染，切走即销毁、组内状态天然重置 */
const activeRaterGroup = ref('');
/** 被评人下拉：周期内全量考核表简表，各组页签共享，父级 detail 到位后拉一次 */
const raterSheetOptions = ref<SheetRow[]>([]);
/** 花名册结构变动（补建/移除）后强制重建当前 pane：人员集合已变，组内筛选状态同步重置 */
const paneRefreshKey = ref(0);

/*---------------- 区4 台账 ----------------*/
const failResult: DataResult = reactive(QueryUtils.getDefaultResult());
const failsLoading = ref(false);
const failPage = ref(1);
const failPageSize = 20;
const failFstateFilter = ref('');
/** 结案行（已废弃/系统自动跳过）默认隐藏，勾选后全量展开；选了具体处置态时本开关让位 */
const showClosed = ref(false);
/** F2a-3 指派小窗 */
const assignVisible = ref(false);
const assignRow = ref<FailRow>();
const assignUnitName = computed(() =>
  (assignRow.value && detail.value?.unitNames[assignRow.value.UNITID]) || assignRow.value?.UNITID || '');

/** 台账行所属评价人单元窗口是否开窗中（F2c-2：按单元 WSTATE=2 才允许处置；待开/已关均只读） */
function unitWindowOpen(unitId: string): boolean {
  return detail.value?.windows.some((w) => w.unitId === unitId && w.wstate === '2') ?? false;
}

/**
 * 已指派行的完整评价人名单：优先用后端富化的 ASSIGNEES（同键在评真人任务派生），
 * 富化缺失的老数据回退台账首指派人列（ASSIGNKEY/ASSIGNNAME）。
 */
function assigneeList(row: FailRow): { login: string; name: string }[] {
  if (row.ASSIGNEES?.length) {
    return row.ASSIGNEES;
  }
  if (row.ASSIGNNAME) {
    return [{ login: row.ASSIGNKEY && row.ASSIGNKEY !== 'NONE' ? row.ASSIGNKEY : '', name: row.ASSIGNNAME }];
  }
  return [];
}

/**
 * 处置态单行胶囊文案（不再两行展示）：
 * 已指派并人数「已指派N人」（富化名单缺失的防御场景回退纯状态名）；
 * 系统自动跳过显「已跳过-自动」；其余状态走字典原名。
 */
function fstateTagText(row: FailRow): string {
  const base = FSTATE_DICT[row.FSTATE]?.label ?? row.FSTATE;
  if (row.FSTATE === '2') {
    const n = assigneeList(row).length;
    return n > 0 ? `${base}${n}人` : base;
  }
  if (row.FSTATE === '3' && row.HANDLERKEY === 'SYSTEM') {
    return `${base}-自动`;
  }
  return base;
}

/** 处置后统一刷新：台账分页 + 详情（看板/概览计数）+ 宿主周期列表 */
function onFailHandled() {
  reloadFails();
  loadDetail();
  emit('changed');
}

function openAssign(row: FailRow) {
  assignRow.value = row;
  assignVisible.value = true;
}

function skipFail(row: FailRow) {
  const name = row.OBJNAME || row.SHEETID;
  const unit = detail.value?.unitNames[row.UNITID] ?? row.UNITID;
  ElMessageBox.confirm(
    `确认人工跳过「${name}」的单元「${unit}」？`,
    '人工跳过', { type: 'warning', confirmButtonText: '确认跳过' })
    .then(() => submitFailHandle('skip', row)).catch(() => { /*取消*/ });
}

function reviveFail(row: FailRow) {
  const name = row.OBJNAME || row.SHEETID;
  ElMessageBox.confirm(
    `确认恢复「${name}」的跳过台账？`,
    '恢复台账', { type: 'info', confirmButtonText: '确认恢复' })
    .then(() => submitFailHandle('revive', row)).catch(() => { /*取消*/ });
}

function submitFailHandle(action: 'skip' | 'revive', row: FailRow) {
  farm2Request.submit(`api/perfcycle/fails/${action}`, RequestTypeEnum.post, failsLoading,
    { failid: row.ID }, 0)
    .then((resp: unknown) => {
      const r = (resp as { data?: FailHandleResult }).data;
      notice.bySuccess(action === 'skip'
        ? `已跳过（撤任务 ${r?.etaskRemoved ?? 0}、补占位 ${r?.placeholderAdded ?? 0}）`
        : `已恢复并回到待处理（撤占位 ${r?.etaskRemoved ?? 0}）`);
      onFailHandled();
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

/*---------------- 手动建窗 / 窗口改期（同表单双模式） ----------------*/
const winFormVisible = ref(false);
const winFormRow = ref<DetailWindowRow>();
const winDateRange = ref<string[]>([]);
const winSaving = ref(false);
/** create=无行建待开行；reschedule=已建（待开/已开）行改起止，已关定格无入口 */
const winFormMode = ref<'create' | 'batchCreate' | 'reschedule' | 'batchReschedule'>('create');

/**
 * 日历参考带判定：只看真实日期是否落在考核期间内，与格子所在面板/是否补位日无关——
 * 期内补位日（如 11 月面板里的 12/1~5）同样染带，保证"属不属于考核期"的表达跨面板一致。
 * 周期起止为 yyyyMMdd 定长串可直接字典序比较；无日期对象（周次/空格）不染。
 */
function inCycleSpan(d?: dayjs.Dayjs): boolean {
  if (!d) return false;
  const b = detail.value?.cycle.begindate;
  const e = detail.value?.cycle.enddate;
  if (!b || !e) return false;
  const cur = d.format('YYYYMMDD');
  return cur >= b && cur <= e;
}
/**
 * 选中范围态：EP 对补位日（prev/next-month）不打 in-range/start/end 类（getCellClasses 的
 * isNormalDay 闸），跨面板选中带会在补位格断裂。这里直接按选择器值自行判断，补位/本月同口径。
 */
function selectionState(cell: { dayjs?: dayjs.Dayjs }): '' | 'start' | 'end' | 'in' {
  if (!cell.dayjs || winDateRange.value.length !== 2) return '';
  const cur = cell.dayjs.format('YYYYMMDD');
  const [start, end] = winDateRange.value;
  if (cur === start) return 'start';
  if (cur === end) return 'end';
  if (cur > start && cur < end) return 'in';
  return '';
}
/** 日历格子 class：参考带 + 手动选中态（与 EP 原生 td 范围类同色共存） */
function cellClasses(cell: { dayjs?: dayjs.Dayjs }): Record<string, boolean> {
  const sel = selectionState(cell);
  return {
    'is-in': inCycleSpan(cell.dayjs),
    'is-sel-in': sel === 'in',
    'is-sel-start': sel === 'start',
    'is-sel-end': sel === 'end',
  };
}
/** F2a-2 开窗执行 loading（按行触发，loading 挂按钮自身） */
const windowOpening = ref(false);
/** F2a-3 B刀 关窗定格 loading（按行触发，挂关窗按钮自身） */
const windowClosing = ref(false);

function openWin(id: string) {
  tableReady.value = false;
  cycleId = id;
  detailSessionSeq++;
  //先撤下上一周期详情、分页结果和勾选，加载期间绝不用新周期标题搭配旧周期数据
  detail.value = undefined;
  Object.assign(sheetsResult, QueryUtils.getDefaultResult());
  Object.assign(failResult, QueryUtils.getDefaultResult());
  sheetSelection.value = [];
  detailLoading.value = false;
  sheetsLoading.value = false;
  failsLoading.value = false;
  activeTab.value = 'overview';
  lastStageCstate = '';
  loadedTabs.clear();
  sheetKeyword.value = '';
  sheetSstateFilter.value = '';
  sheetExemptFilter.value = '';
  sheetPage.value = 1;
  failFstateFilter.value = '';
  showClosed.value = false;
  failPage.value = 1;
  activeRaterGroup.value = '';
  raterSheetOptions.value = [];
  paneRefreshKey.value++;
  //评价任务钻取 tab 状态下沉在子组件，须同步复位（防跨周期/重开看到陈旧任务行，审查 M1）
  etaskTabRef.value?.reset();
  //窗口批量勾选随重开清空（详情重载后行引用已变，双保险）
  windowSelection.value = [];
  //F1b 确认下钻窗随重开关闭（v-if 重建，状态复位防跨周期残留）
  confirmDrillOpen.value = false;
  visible.value = true;
  loadDetail();
  loadSheets();
  //评价期周期：详情就绪后由阶段卡自行装载收口护栏（nextTick 保证 ref 与 detail 已渲染）
  nextTick(() => stageCardRef.value?.activate());
  //字典选项（模块缓存；失败回退内置 正常/其他，不阻塞开窗）
  loadExemptOptions().then((opts) => { exemptOptions.value = opts; });
}

function onDrawerOpened() {
  tableReady.value = true;
  nextTick(() => {
    stageCardRef.value?.activate();
    //详情可能在动画期间先返回并改了默认页签；主体刚挂载时补一次激活，防懒加载页签 ref 尚未存在
    loadedTabs.delete(activeTab.value);
    onTabChange(activeTab.value);
  });
}

function onDrawerClosed() {
  tableReady.value = false;
}

/*---------------- 装载 ----------------*/

function loadDetail() {
  const session = detailSessionSeq;
  const requestCycleId = cycleId;
  const requestSeq = ++detailRequestSeq;
  detailLoading.value = true;
  farm2Request.submit(`api/perfcycle/${requestCycleId}`, RequestTypeEnum.get, undefined)
    .then((resp) => {
      if (requestSeq !== detailRequestSeq || !isCurrentCycle(session, requestCycleId)) { return; }
      detail.value = resp.data as CycleDetailView;
      syncStageDefaultTab(detail.value?.cycle.cstate ?? '');
      //区3 默认选中第一个 360 组；pane 激活即渲染并在 onMounted 自装载，
      //用户先切 tab 的竞态由 v-if+默认组赋值自然解决，无需补装载标记
      if (detail.value?.raterStats.length && !activeRaterGroup.value) {
        activeRaterGroup.value = detail.value.raterStats[0].groupId;
        loadRaterSheetOptions();
      }
    })
    .catch((msg: Error) => {
      if (requestSeq === detailRequestSeq && isCurrentCycle(session, requestCycleId)) {
        notice.byError(msg.message);
      }
    })
    .finally(() => {
      if (requestSeq === detailRequestSeq && isCurrentCycle(session, requestCycleId)) {
        detailLoading.value = false;
      }
    });
}

function loadSheets() {
  const session = detailSessionSeq;
  const requestCycleId = cycleId;
  const requestSeq = ++sheetsRequestSeq;
  sheetsLoading.value = true;
  //自定义查询包（cycleid/keyword/sstate/exempt）非标准 DataQuery 形状，运行期按 POST 体透传；
  //页内勾选语义下翻页/重查由表格自动清勾选（selection-change 归零），无需手工裁剪
  farm2Request.search('api/perfsheet/query', {
    cycleid: requestCycleId,
    keyword: sheetKeyword.value || undefined,
    sstate: sheetSstateFilter.value || undefined,
    exempt: sheetExemptFilter.value || undefined,
    page: sheetPage.value,
    pagesize: sheetPageSize,
  } as unknown as DataQuery)
    .then((remote: DataResult) => {
      if (requestSeq === sheetsRequestSeq && isCurrentCycle(session, requestCycleId)) {
        Object.assign(sheetsResult, remote);
      }
    })
    .catch((msg: Error) => {
      if (requestSeq === sheetsRequestSeq && isCurrentCycle(session, requestCycleId)) {
        notice.byError(msg.message);
      }
    })
    .finally(() => {
      if (requestSeq === sheetsRequestSeq && isCurrentCycle(session, requestCycleId)) {
        sheetsLoading.value = false;
      }
    });
}

function reloadSheets() {
  sheetPage.value = 1;
  loadSheets();
}

/** 被评人下拉：周期内全量考核表简表（与花名册同源），各组页签共享 */
function loadRaterSheetOptions() {
  const session = detailSessionSeq;
  const requestCycleId = cycleId;
  const requestSeq = ++raterOptionsRequestSeq;
  farm2Request.search('api/perfsheet/query', {
    cycleid: requestCycleId, page: 1, pagesize: 500,
  } as unknown as DataQuery)
    .then((remote: DataResult) => {
      if (requestSeq === raterOptionsRequestSeq && isCurrentCycle(session, requestCycleId)) {
        raterSheetOptions.value = remote.data as SheetRow[];
      }
    })
    .catch((msg: Error) => {
      if (requestSeq === raterOptionsRequestSeq && isCurrentCycle(session, requestCycleId)) {
        notice.byError(msg.message);
      }
    });
}

/** 子页签名单变更后：刷新详情（页签计数 raterStats）+ 宿主周期列表 */
function onRaterChanged() {
  loadDetail();
  emit('changed');
}

function loadFails() {
  const session = detailSessionSeq;
  const requestCycleId = cycleId;
  const requestSeq = ++failsRequestSeq;
  failsLoading.value = true;
  farm2Request.search('api/perfcycle/fails', {
    cycleid: requestCycleId,
    fstate: failFstateFilter.value || undefined,
    includeClosed: failFstateFilter.value ? undefined : showClosed.value,
    page: failPage.value,
    pagesize: failPageSize,
  } as unknown as DataQuery)
    .then((remote: DataResult) => {
      if (requestSeq === failsRequestSeq && isCurrentCycle(session, requestCycleId)) {
        Object.assign(failResult, remote);
      }
    })
    .catch((msg: Error) => {
      if (requestSeq === failsRequestSeq && isCurrentCycle(session, requestCycleId)) {
        notice.byError(msg.message);
      }
    })
    .finally(() => {
      if (requestSeq === failsRequestSeq && isCurrentCycle(session, requestCycleId)) {
        failsLoading.value = false;
      }
    });
}

function reloadFails() {
  failPage.value = 1;
  loadFails();
}

/** tab 首次切入时装载对应数据（区3 需 detail 就绪） */
const loadedTabs = new Set<string>();
function onTabChange(tab: string) {
  if (loadedTabs.has(tab)) {
    return;
  }
  loadedTabs.add(tab);
  if (tab === 'pick') {
    //pane 激活即 onMounted 自装载；被评人下拉做个兜底
    if (!raterSheetOptions.value.length) {
      loadRaterSheetOptions();
    }
  } else if (tab === 'fails') {
    loadFails();
  } else if (tab === 'calibration') {
    calibrationTabRef.value?.activate();
  } else if (tab === 'etask') {
    //懒加载：首次切入才查 093 与被评人简表，切走保留过滤/分页状态
    etaskTabRef.value?.activate();
  }
}

/*---------------- 花名册维护 ----------------*/

function onSheetSelection(rows: SheetRow[]) {
  sheetSelection.value = rows;
}

/** 可勾选=可移除口径与服务端一致：仅特殊处理(9)或早期态；终态行不可移除（服务端零score/状态闸兜底） */
function sheetRemovable(row: SheetRow): boolean {
  return canEditSheet.value && ['1', '2', '3', '4', '9'].includes(row.SSTATE);
}

function editCoef(row: SheetRow) {
  ElMessageBox.prompt(
    `「${row.OBJNAME || row.OBJKEY}」的负荷与价值系数（非负，不超过 99999.9999，4 位小数）`,
    '调整系数', {
    inputValue: String(Number(row.COEF).toFixed(4)),
    inputPattern: /^\d+(\.\d{1,4})?$/,
    inputErrorMessage: '请输入非负数字（最多 4 位小数）',
  }).then(({ value }) => {
    submitCoef([{ sheetid: row.ID, coef: Number(value) }], row.OBJNAME || row.OBJKEY);
  }).catch(() => { /*取消*/ });
}

function batchCoef() {
  ElMessageBox.prompt(
    `应用到所选 ${sheetSelection.value.length} 人的系数 COEF（非负，不超过 99999.9999，4 位小数）`,
    '批量改系数', {
    inputPattern: /^\d+(\.\d{1,4})?$/,
    inputErrorMessage: '请输入非负数字（最多 4 位小数）',
  }).then(({ value }) => {
    const items = sheetSelection.value.map((s) => ({ sheetid: s.ID, coef: Number(value) }));
    submitCoef(items, `所选 ${items.length} 人`);
  }).catch(() => { /*取消*/ });
}

function submitCoef(items: { sheetid: string; coef: number }[], label: string) {
  farm2Request.submit('api/perfsheet/coef', RequestTypeEnum.post, sheetsLoading,
    { cycleid: cycleId, items }, 0)
    .then(() => {
      notice.bySuccess(`已调整 ${label} 的系数（记入审计）`);
      loadSheets();
      emit('changed');
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

function setExempt(row: SheetRow, value: string) {
  farm2Request.submit('api/perfsheet/exempt', RequestTypeEnum.post, sheetsLoading,
    { sheetid: row.ID, exempttype: value }, 0)
    .then(() => {
      notice.bySuccess(value === '0' ? '已取消特殊处理，按周期阶段回流常规流程' : '已标记特殊处理');
      loadSheets();
      loadDetail();
      emit('changed');
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
      //失败回刷：:model-value 单向绑定，不回刷会留下"下拉显示了新值但库里还是旧值"的假象（审查 L1）
      loadSheets();
    });
}

function editNote(row: SheetRow) {
  ElMessageBox.prompt(
    `「${row.OBJNAME || row.OBJKEY}」的个人说明（≤512 字；仅本期有效，启动向导同名口径）`,
    '个人说明', {
    inputValue: row.NOTE ?? '',
    inputType: 'textarea',
    inputValidator: (v: string) => !v || v.length <= 512 || '不能超过 512 字',
  }).then(({ value }) => {
    farm2Request.submit('api/perfsheet/note', RequestTypeEnum.post, sheetsLoading,
      { sheetid: row.ID, note: (value ?? '').trim() }, 0)
      .then(() => {
        notice.bySuccess('个人说明已保存');
        loadSheets();
      })
      .catch((msg: Error) => notice.byError(msg.message));
  }).catch(() => { /*取消*/ });
}

function removeSheets() {
  const rows = sheetSelection.value;
  const names = rows.map((r) => r.OBJNAME || r.OBJKEY).slice(0, 5).join('、')
    + (rows.length > 5 ? ` 等 ${rows.length} 人` : '');
  ElMessageBox.confirm(
    `确认移除 ${names}？其本人考核表及附属数据将物理删除，不可恢复。`,
    '移除考核对象', { type: 'warning', confirmButtonText: '确认移除' })
    .then(() => {
      farm2Request.submit('api/perfsheet/remove', RequestTypeEnum.post, sheetsLoading,
        { cycleid: cycleId, sheetids: rows.map((r) => r.ID) }, 0)
        .then(() => {
          notice.bySuccess(`已移除 ${rows.length} 人（本人数据已清理，其评价人侧任务保留）`);
          sheetSelection.value = [];
          onSheetsChanged();
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { /*取消*/ });
}

function openSheetAdd() {
  sheetAddRef.value?.openWin(cycleId);
}

/** F3-4 手动关闭考核表（090 reclose）：清重开标记+原子推进 SSTATE 4→5，有待评任务时服务端点名 */
function recloseSheet(row: SheetRow) {
  ElMessageBox.confirm(
    `确认将「${row.OBJNAME || row.OBJKEY}」的考核表关闭并转入待校准？`,
    '关闭考核表', { type: 'warning', confirmButtonText: '确认关闭' })
    .then(() => {
      farm2Request.submit(`api/perfsheet/${encodeURIComponent(row.ID)}/reclose`,
        RequestTypeEnum.post, sheetsLoading)
        .then(() => {
          notice.bySuccess('已关闭，考核表转入待校准（记入审计）');
          loadDetail();
          reloadSheets();
          emit('changed');
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { /*取消*/ });
}

/** 花名册变化后刷新（补建/移除都影响进度统计与名单分布） */
function onSheetsChanged() {
  loadDetail();
  reloadSheets();
  //花名册结构变了：被评人下拉重拉 + 强制重建圈定 pane（人员集合变化，组内筛选状态一并重置）
  loadRaterSheetOptions();
  paneRefreshKey.value++;
  emit('changed');
}

/*---------------- 手动建窗 ----------------*/

function openWindowForm(row: DetailWindowRow) {
  winFormMode.value = 'create';
  winFormRow.value = row;
  winDateRange.value = [];
  winFormVisible.value = true;
}

/*---------------- 评价窗口批量建窗/批量开窗（M4 优化轮） ----------------*/
/** 页内勾选（无 reserve-selection：详情重载后行引用全变，选择自然清空，与花名册同语义） */
const windowSelection = ref<DetailWindowRow[]>([]);
/** 可选=无窗口行（可建窗）/待开（可开窗/改期）/已开（可改期）；已关定格不可选，关窗不提供批量 */
function windowSelectable(row: DetailWindowRow): boolean {
  return canAdvance.value && (!row.wstate || row.wstate === '1' || row.wstate === '2');
}
function onWindowSelection(rows: DetailWindowRow[]) {
  windowSelection.value = rows;
}
/** 全表可选行：未勾选时批量按钮的回退作用域（表格不分页，全量单元本就在页内） */
const allWindowRows = computed(() => (detail.value?.windows ?? []).filter((r) => windowSelectable(r)));
/** 批量作用域：勾了行只动勾选的；一行没勾默认全表可用单元（各按钮再按窗口状态过滤自己的子集） */
const batchScopeRows = computed(() =>
  windowSelection.value.length ? windowSelection.value : allWindowRows.value);
/** 批量建窗子集：无窗口行 */
const batchCreateRows = computed(() => batchScopeRows.value.filter((r) => !r.wstate));
/** 批量开窗子集：待开行 */
const batchOpenRows = computed(() => batchScopeRows.value.filter((r) => r.wstate === '1'));
/** 批量改期子集：待开+已开行（无窗口行不能改期，已关行不可选） */
const batchRescheduleRows = computed(() =>
  batchScopeRows.value.filter((r) => r.wstate === '1' || r.wstate === '2'));
/** 批量按钮文案：勾选时显已选数量；未勾选回退全表时标「全部 N」，点之前就知道作用范围 */
function batchBtnLabel(label: string, count: number): string {
  if (!count) {
    return label;
  }
  return `${label}（${windowSelection.value.length ? count : `全部 ${count}`}）`;
}
const winFormTitle = computed(() => {
  if (winFormMode.value === 'reschedule') {
    return '窗口改期';
  }
  if (winFormMode.value === 'batchCreate') {
    return `批量建窗（${batchCreateRows.value.length} 个单元）`;
  }
  if (winFormMode.value === 'batchReschedule') {
    return `批量改期（${batchRescheduleRows.value.length} 个单元）`;
  }
  return '手动建窗（建待开行）';
});

function openBatchWindowForm() {
  if (!batchCreateRows.value.length) {
    return;
  }
  winFormMode.value = 'batchCreate';
  winFormRow.value = undefined;
  winDateRange.value = [];
  winFormVisible.value = true;
}

function openBatchRescheduleForm() {
  if (!batchRescheduleRows.value.length) {
    return;
  }
  winFormMode.value = 'batchReschedule';
  winFormRow.value = undefined;
  winDateRange.value = [];
  winFormVisible.value = true;
}

/** 批量改期提交：含已开行时先二次确认（不影响已交单的口径同单改期），再逐单元独立事务提交 */
function submitBatchReschedule() {
  const rows = batchRescheduleRows.value;
  const doSubmit = () => farm2Request.submit('api/perfcycle/window/reschedule/batch',
    RequestTypeEnum.post, winSaving, {
      cycleid: cycleId,
      unitids: rows.map((r) => r.unitId),
      winbegin: winDateRange.value[0],
      winend: winDateRange.value[1],
    }, 0)
    .then((resp: unknown) => {
      const result = (resp as { data?: BatchResult }).data;
      winFormVisible.value = false;
      if (result) {
        reportBatch('批量改期', result);
      }
      windowSelection.value = [];
      loadDetail();
      emit('changed');
    })
    .catch((msg: Error) => notice.byError(msg.message));
  if (rows.some((r) => r.wstate === '2')) {
    ElMessageBox.confirm(
      `确认对所选 ${rows.length} 个单元批量改期？`,
      '批量改期确认', { type: 'warning', confirmButtonText: '确认改期' })
      .then(doSubmit).catch(() => { /*取消*/ });
  } else {
    doSubmit();
  }
}

/** 批量结果汇总：全成功显通知，含失败弹 alert 列原因 */
function reportBatch(title: string, result: BatchResult) {
  const failed = result.items.filter((i) => !i.success);
  if (!failed.length) {
    notice.bySuccess(`${title}：全部 ${result.succeeded} 个单元成功`);
    return;
  }
  const lines = failed.map((i) => `· ${i.unitName || i.unitId}：${i.error ?? '未知错误'}`).join('\n');
  ElMessageBox.alert(
    `成功 ${result.succeeded} 个、失败 ${failed.length} 个（成功的已生效，失败的不影响其余单元）：\n${lines}`,
    `${title}·部分失败`, { type: 'warning', confirmButtonText: '知道了' })
    .catch(() => { /*关闭*/ });
}

/** 批量开窗：聚合各单元软提醒→一次确认→逐单元结果汇总 */
function batchOpenWindow() {
  const rows = batchOpenRows.value;
  if (!rows.length) {
    return;
  }
  const notes: string[] = [];
  const underMin = rows.filter((r) => r.pickReady === false && r.unreadyNames?.length);
  if (underMin.length) {
    notes.push(`360 互评人数未达配置下限：${underMin.map((r) => r.unitName).join('、')}`
      + '（不足部分按各单元「解析失败」策略跳过或转人工）');
  }
  const echoUnits = rows.flatMap((r) => r.prereqEchoNames ?? []);
  if (echoUnits.length) {
    notes.push(`回显前置窗未关：${[...new Set(echoUnits)].join('、')}（开窗后可能读到未完成数据）`);
  }
  const refGroups = rows.flatMap((r) => r.prereqRefGroupNames ?? []);
  if (refGroups.length) {
    notes.push(`引用前置组尚有单元窗未关：${[...new Set(refGroups)].join('、')}（开窗后可能读到未完成数据）`);
  }
  const unitText = rows.map((r) => r.unitName || r.unitId).join('、');
  const confirmText = `确认对以下 ${rows.length} 个评价人单元批量开窗？\n${unitText}`
    + `${notes.length ? `\n\n开窗前提醒：\n${notes.join('\n')}` : ''}`;
  ElMessageBox.confirm(confirmText, '批量开窗确认',
    { type: 'info', confirmButtonText: '确认开窗', customClass: 'pd-batch-confirm' })
    .then(() => {
      farm2Request.submit('api/perfcycle/advance/batch', RequestTypeEnum.post, windowOpening,
        { cycleid: cycleId, unitids: rows.map((r) => r.unitId) }, 0)
        .then((resp: unknown) => {
          const result = (resp as { data?: BatchResult<WindowOpenResult> }).data;
          if (!result) {
            return;
          }
          //全成功时累加各单元物化计数，给一条总览通知；含失败走 alert 清单
          if (result.items.every((i) => i.success)) {
            const sum = result.items.reduce((acc, i) => {
              const d = i.data;
              if (d) {
                acc.etask += d.etaskCount ?? 0;
                acc.skip += d.skipCount ?? 0;
                acc.manual += d.manualCount ?? 0;
                acc.extract += d.extractCount ?? 0;
                acc.sheets += d.advancedSheets ?? 0;
              }
              return acc;
            }, { etask: 0, skip: 0, manual: 0, extract: 0, sheets: 0 });
            notice.bySuccess(`批量开窗完成：物化任务 ${sum.etask}（跳过 ${sum.skip}、转人工 ${sum.manual}、`
              + `数据提取单元 ${sum.extract}），推进考核表 ${sum.sheets} 张`);
          } else {
            reportBatch('批量开窗', result);
          }
          windowSelection.value = [];
          loadDetail();
          emit('changed');
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { /*取消*/ });
}

/** 改期入口：仅待开（1）/已开（2）行有按钮；带出原起止（14 位存储截前 8 位回填日期选择器） */
function openRescheduleForm(row: DetailWindowRow) {
  if (!row.winbegin || !row.winend) {
    return;
  }
  winFormMode.value = 'reschedule';
  winFormRow.value = row;
  winDateRange.value = [row.winbegin.slice(0, 8), row.winend.slice(0, 8)];
  winFormVisible.value = true;
}

/**
 * 前置依赖灰标签：每种边只出一个两字标签（回显/引用），具体对象收进悬停气泡。
 * 回显气泡显同组单元短名（组内唯一无歧义），引用气泡显组名；单元级全限定明细走 prereqNames。
 */
function prereqTags(row: DetailWindowRow): Array<{ kind: string; label: string; detail: string }> {
  const tags: Array<{ kind: string; label: string; detail: string }> = [];
  if (row.prereqEchoNames?.length) {
    tags.push({ kind: 'echo', label: '回显', detail: `回显源单元窗未关：${row.prereqEchoNames.join('、')}` });
  }
  if (row.prereqRefGroupNames?.length) {
    tags.push({ kind: 'ref', label: '引用', detail: `引用组尚有单元窗未关：${row.prereqRefGroupNames.join('、')}` });
  }
  return tags;
}

/** F2c-2 开窗执行：按评价人单元条件认领+七型解析物化，结果计数弹窗告知；窗口已开走幂等提示。
 *  360 名单未达标/前置窗未关均为软提醒（只提醒不硬拦），确认后再走开窗确认 */
function openWindow(row: DetailWindowRow) {
  const doAdvance = () => {
    ElMessageBox.confirm(
      `确认对评价人单元「${row.unitName || row.unitId}」开窗？`,
      '开窗确认', { type: 'info', confirmButtonText: '确认开窗' })
      .then(() => {
        farm2Request.submit('api/perfcycle/advance', RequestTypeEnum.post, windowOpening,
          { cycleid: cycleId, unitid: row.unitId }, 0)
          .then((resp: unknown) => {
            const r = (resp as { data?: WindowOpenResult }).data;
            if (!r) {
              return;
            }
            if (!r.opened) {
              notice.byInfo('该窗口已处于开窗状态，未重复物化任务');
            } else {
              const warn = r.warnings?.length ? `；提示：${r.warnings.join('；')}` : '';
              notice.bySuccess(`开窗完成：物化任务 ${r.etaskCount}（跳过 ${r.skipCount}、转人工 ${r.manualCount}、`
                + `数据提取单元 ${r.extractCount}），推进考核表 ${r.advancedSheets} 张${warn}`);
            }
            loadDetail();
            emit('changed');
          })
          .catch((msg: Error) => notice.byError(msg.message));
      }).catch(() => { /*取消*/ });
  };

  //软提醒合并：360 合规 + 前置窗未关（F2c-2）；有任一提醒先弹，确认后再开窗
  const notes: string[] = [];
  if (row.pickReady === false && row.unreadyNames?.length) {
    notes.push(`360 互评人数未达配置下限：${row.unreadyNames.join('、')}`
      + `（不足部分按本单元「解析失败」策略跳过或转人工）`);
  }
  //前置按依赖边分行：回显边显单元名、引用边显组名，与表格灰标签口径一致
  if (row.prereqEchoNames?.length) {
    notes.push(`回显前置窗未关：${row.prereqEchoNames.join('、')}（开窗后可能读到未完成数据）`);
  }
  if (row.prereqRefGroupNames?.length) {
    notes.push(`引用前置组尚有单元窗未关：${row.prereqRefGroupNames.join('、')}（开窗后可能读到未完成数据）`);
  }
  if (notes.length > 0) {
    ElMessageBox.confirm(
      `${notes.join('\n')}\n仍可开窗，是否继续？`,
      '开窗前提醒', { type: 'warning', confirmButtonText: '继续开窗' })
      .then(doAdvance).catch(() => { /*取消*/ });
  } else {
    doAdvance();
  }
}

/** F2c-2 关窗定格（单元维度）：未交任务关闭、活跃台账系统跳过收口、系统票定格；关窗不可撤销，强确认 */
function closeWindow(row: DetailWindowRow) {
  ElMessageBox.confirm(
    `确认对评价人单元「${row.unitName || row.unitId}」关窗定格？关窗不可撤销，如需重开须强停后重启周期。`,
    '关窗确认', { type: 'warning', confirmButtonText: '确认关窗' })
    .then(() => {
      farm2Request.submit('api/perfcycle/window/close', RequestTypeEnum.post, windowClosing,
        { cycleid: cycleId, unitid: row.unitId }, 0)
        .then((resp: unknown) => {
          const r = (resp as { data?: WindowCloseResult }).data;
          if (!r) {
            return;
          }
          if (!r.closed) {
            notice.byInfo('该窗口已关闭，未重复执行');
          } else {
            notice.bySuccess(`关窗完成：关闭未交任务 ${r.closedTasks}、台账收口 ${r.failsClosed}`
              + `（补占位 ${r.placeholdersAdded}）、定格系统票 ${r.frozenScores}、推进考核表 ${r.advancedSheets} 张`);
          }
          loadDetail();
          emit('changed');
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { /*取消*/ });
}

function saveWindow() {
  if (!winDateRange.value || winDateRange.value.length !== 2) {
    return;
  }
  //批量建窗：多单元共用起止，走独立端点与逐单元结果汇总
  if (winFormMode.value === 'batchCreate') {
    if (!batchCreateRows.value.length) {
      return;
    }
    farm2Request.submit('api/perfcycle/window/batch', RequestTypeEnum.post, winSaving, {
      cycleid: cycleId,
      unitids: batchCreateRows.value.map((r) => r.unitId),
      winbegin: winDateRange.value[0],
      winend: winDateRange.value[1],
    }, 0)
      .then((resp: unknown) => {
        const result = (resp as { data?: BatchResult }).data;
        winFormVisible.value = false;
        if (result) {
          reportBatch('批量建窗', result);
        }
        windowSelection.value = [];
        loadDetail();
        emit('changed');
      })
      .catch((msg: Error) => notice.byError(msg.message));
    return;
  }
  //批量改期：含已开行时二次确认在 submitBatchReschedule 内处理
  if (winFormMode.value === 'batchReschedule') {
    if (!batchRescheduleRows.value.length) {
      return;
    }
    submitBatchReschedule();
    return;
  }
  if (!winFormRow.value) {
    return;
  }
  const payload = {
    cycleid: cycleId,
    unitid: winFormRow.value.unitId,
    winbegin: winDateRange.value[0],
    winend: winDateRange.value[1],
  };
  if (winFormMode.value === 'create') {
    submitWindow('api/perfcycle/window', payload,
      `已为单元「${winFormRow.value?.unitName}」建待开窗口行`);
    return;
  }
  //改期：已开行（wstate=2）二次确认——讲透"只改计划表、任务与已交单不动"，待开行无任务直接改
  const doReschedule = () => submitWindow('api/perfcycle/window/reschedule', payload,
    `单元「${winFormRow.value?.unitName}」窗口起止已更新`);
  if (winFormRow.value.wstate === '2') {
    ElMessageBox.confirm(
      `确认修改评价人单元「${winFormRow.value.unitName || winFormRow.value.unitId}」的窗口起止？`,
      '改期确认', { type: 'warning', confirmButtonText: '确认改期' })
      .then(doReschedule).catch(() => { /*取消*/ });
  } else {
    doReschedule();
  }
}

/** 建窗/改期共用提交：成功后关弹窗、刷详情、通知列表页 */
function submitWindow(url: string, payload: { cycleid: string; unitid: string; winbegin: string; winend: string },
  okText: string) {
  farm2Request.submit(url, RequestTypeEnum.post, winSaving, payload, 0)
    .then(() => {
      notice.bySuccess(okText);
      winFormVisible.value = false;
      loadDetail();
      emit('changed');
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

defineExpose({ openWin });
</script>

<style>
/*teleport 抽屉：非 scoped + 唯一类名限定，避免样式丢失或串到其他页面*/
.pd-drawer.el-drawer {
  background: var(--el-skc-theme-body-back-c, #f4f6f9);
}
.pd-drawer .el-drawer__header {
  margin: 0;
  padding: 18px 24px 14px;
  color: var(--el-text-color-primary);
}
.pd-drawer .el-drawer__title {
  font-weight: 600;
}
.pd-drawer .el-drawer__body {
  padding: 0 20px;
  overflow: hidden;
  display: flex;
}
.pd-drawer .el-drawer__footer {
  padding: 14px 24px 18px;
  text-align: right;
}

/*页签栏恒定可见：滚动职责沿 el-drawer__body→pd-body→pd-tabs 下移到表格表体；
  完整屏高替代原 64vh 弹窗，各页签工具条、表头与分页保持现有固定布局。*/
.pd-drawer .pd-body {
  flex: 1;
  min-height: 0;
  /*min-width:0 放开 flex 子项的最小宽度限制：否则宽表格会沿 flex 链把容器撑大，
    被外壳 overflow:hidden 裁切且 el-table 测不到真实宽度、横向滚动条消失*/
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.pd-drawer .pd-tabs {
  flex: 1;
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.pd-tabs .el-tabs__header {
  flex: 0 0 auto;
  margin-bottom: 12px;
  /*与灰画布同色，防止内容滚动时从页签栏背后穿透*/
  background: var(--el-skc-theme-body-back-c, #f4f6f9);
  position: relative;
  z-index: 1;
}

.pd-tabs .el-tabs__content {
  flex: 1;
  min-height: 0;
  min-width: 0;
  /*R2c 布局规范：内容区不再整体滚动，滚动职责下放到各表格表体（表头/工具条/分页恒定可视）*/
  overflow: hidden;
}

/*页签纵向 flex 链（EP 用 v-show 内联 display 切换，无 is-active 类，不能靠它选择）：
  隐藏 pane 由内联 display:none 兜底；显示时本规则生效，高度链一路约束到表格包裹层*/
.pd-tabs .el-tab-pane {
  min-width: 0;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
}

/*页签内全高白卡：替代带 title 栏的 Farm_dialog_section，无头部、自身纵向 flex*/
.pd-pane-card {
  flex: 1;
  min-height: 0;
  min-width: 0;
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
}
/*工具条：左侧上下文信息，右侧功能按钮+检索控件（用户拍板的统一行）*/
.pd-pane-card .pd-toolbar {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 12px;
  margin-bottom: 12px;
}
.pd-pane-card .pd-toolbar-info {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  min-width: 0;
}
.pd-pane-card .pd-toolbar-actions {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-left: auto;
}
/*表格包裹层：吃掉剩余高度，el-table height=100% 后表头吸顶、仅表体内滚*/
.pd-pane-card .pd-table-wrap {
  flex: 1;
  min-height: 0;
  min-width: 0;
}
.pd-pane-card .pd-pager {
  flex: 0 0 auto;
  display: flex;
  justify-content: flex-end;
  padding-top: 10px;
}
/*360 互评内层 card 页签：同样走纵向 flex，组内表格内滚*/
.pd-pane-card .pd-rater-tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.pd-rater-tabs .el-tabs__header { flex: 0 0 auto; margin-bottom: 10px; }
.pd-rater-tabs .el-tabs__content {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

/*批量开窗确认框：teleport 到 body，多行文案按 \n 换行（非 scoped+唯一类名）；全表默认时名单长，限高滚动*/
.pd-batch-confirm .el-message-box__message {
  white-space: pre-line;
  line-height: 1.7;
  max-height: 50vh;
  overflow-y: auto;
}

/*失败台账已指派行多人名单悬停浮层：teleport 出组件树，必须放非 scoped 区并以唯一类名限定*/
.pd-assignees-popper {
  max-width: 260px;
}

.pd-assignees-popper .pd-assignee-line {
  line-height: 1.7;
}
/*失败类型列原因浮层：teleport 出组件树，必须放非 scoped 区并以唯一类名限定；限宽容纳长句*/
.pd-reason-popper {
  max-width: 320px;
  line-height: 1.6;
}

/*F6-5 缺采明细浮层：人·指标逐行，限高滚动防超长周期撑屏*/
.pd-blocked-tip {
  max-width: 300px;
  max-height: 260px;
  overflow-y: auto;
}

.pd-blocked-tip .pd-tip-line {
  line-height: 1.7;
}

/*手动建窗日历（teleport 到 body）：考核期间参考带（仅染未选中格）+ 窗口选中态统一蓝。
  窗口允许超出考核期间（如 D+N 补评缓冲、手动预留），期外日期保持默认白底、选中后与期内同蓝——
  参考带是背景提示层，选中是前景操作层，前景压过背景，跨期间选择保持连续不断色。
  自定义 cell 替换了 EP 默认 .el-date-table-cell，EP 自带范围背景选不中，须在此自行覆盖 td 状态类*/
.pd-win-calendar .pd-win-cell {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 30px;
}
/*考核期间内·未选中：最淡参考带；期外未选中无 class=默认白底黑字*/
.pd-win-calendar .pd-win-cell.is-in {
  background: var(--el-color-primary-light-9);
}
/*今天高亮：自定义 cell 插槽替换了原生 .el-date-table-cell，EP 默认 td.today 加粗规则选不中，手动补回。
  用户拍板用警告橙（非主色蓝）：本日历有淡蓝参考带，蓝高亮在浅蓝底上辨识度不足；
  写在选中端点白字规则之前，today 被选中时白字优先；today 恒为本月真实日，不涉补位格*/
.pd-win-calendar td.today .pd-win-cell span {
  color: var(--el-color-warning);
  font-weight: bold;
}
/*窗口选中段：中蓝压过参考带（EP 把 in-range 类加在 td 上，特异性高于 .is-in），不分期内期外*/
.pd-win-calendar td.in-range .pd-win-cell {
  background: var(--el-color-primary-light-7);
}
/*窗口起止端点/选中日：实蓝白字，最强视觉*/
.pd-win-calendar td.selected .pd-win-cell,
.pd-win-calendar td.start-date .pd-win-cell,
.pd-win-calendar td.end-date .pd-win-cell {
  background: var(--el-color-primary);
  border-radius: 4px;
}
.pd-win-calendar td.selected .pd-win-cell span,
.pd-win-calendar td.start-date .pd-win-cell span,
.pd-win-calendar td.end-date .pd-win-cell span {
  color: var(--el-color-white);
}
/*补位日选中态：EP 的 isNormalDay 闸不给 prev/next-month 格打范围类，按选择器值手动补同色，
  保证跨面板选中带连续（类挂在 cell 自身，写在 .is-in 之后同特异性覆盖参考带）*/
.pd-win-calendar .pd-win-cell.is-sel-in {
  background: var(--el-color-primary-light-7);
}
.pd-win-calendar .pd-win-cell.is-sel-start,
.pd-win-calendar .pd-win-cell.is-sel-end {
  background: var(--el-color-primary);
  border-radius: 4px;
}
.pd-win-calendar .pd-win-cell.is-sel-start span,
.pd-win-calendar .pd-win-cell.is-sel-end span {
  color: var(--el-color-white);
}
/*悬停反馈：自定义 cell 插槽替换了 EP 原生 .el-date-table-cell，原生 hover 背景规则选不中，自行补色。
  EP 的 available 类同样过 isNormalDay 闸、不给 prev/next-month 补位格（与范围类同坑），
  故本月格走 td.available:hover、补位格显式列 prev-month/next-month，两类同色同口径。
  light-8 介于参考带(light-9)与选中段(light-7)之间，白底/参考带上都有可感知变化。*/
.pd-win-calendar td.available:hover .pd-win-cell,
.pd-win-calendar td.prev-month:hover .pd-win-cell,
.pd-win-calendar td.next-month:hover .pd-win-cell {
  background: var(--el-color-primary-light-8);
}
/*选中端点悬停不褪色：EP 端点类（本月格）与基础悬停同为 (0,3,1) 特异性，靠源码顺序在后保实蓝，勿调换两块先后*/
.pd-win-calendar td.selected:hover .pd-win-cell,
.pd-win-calendar td.start-date:hover .pd-win-cell,
.pd-win-calendar td.end-date:hover .pd-win-cell {
  background: var(--el-color-primary);
}
/*补位端点拿不到 EP 的 selected/start/end 类（isNormalDay 闸），用手动 is-sel-* 保实蓝；
  选择器 (0,4,1) 比基础悬停 (0,3,1) 多一个类，靠特异性压过，不依赖顺序*/
.pd-win-calendar td.available:hover .pd-win-cell.is-sel-start,
.pd-win-calendar td.available:hover .pd-win-cell.is-sel-end,
.pd-win-calendar td.prev-month:hover .pd-win-cell.is-sel-start,
.pd-win-calendar td.prev-month:hover .pd-win-cell.is-sel-end,
.pd-win-calendar td.next-month:hover .pd-win-cell.is-sel-start,
.pd-win-calendar td.next-month:hover .pd-win-cell.is-sel-end {
  background: var(--el-color-primary);
}
</style>

<style scoped>
/*卡片下内边距：规范件默认 2px（预设内容自带底距，如表单项 margin），纯标签/表格卡会压到
  下边框（2026-11-05 用户实测反馈）；本窗局部补足 14px（与折叠态节奏一致），不动全局规范件*/
.pd-body .farm-dialog-section {
  padding-bottom: 14px;
}

.pd-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  row-gap: 8px;
}

.pd-hint {
  margin-top: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}

.pd-win-batch-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/*批量建窗小窗：多单元标签自动换行；未勾选默认全表时单元可能很多，限高滚动防撑屏*/
.pd-win-batch-units {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  max-height: 180px;
  overflow-y: auto;
}

.pd-win-batch-tag {
  max-width: 100%;
}

/*失败台账页签标题：文字+红色待处理胶囊（有待处理才渲染）*/
.pd-tab-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

/*失败类型列：类型文案 + 原因信息图标（完整原因走悬停浮层，原独立详情列已收编）*/
.pd-failtype {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
}
.pd-reason-icon {
  color: var(--el-color-info);
  cursor: help;
  font-size: 14px;
}

.pd-title-icon {
  margin-left: 6px;
  color: var(--el-color-info);
  cursor: help;
  font-size: 15px;
}

.pd-tip {
  max-width: 320px;
  line-height: 1.6;
}

/*F6-5 采集状态列：四态胶囊换行排布，橙色警示图标与标签同基线*/
.pd-ex-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: center;
}

.pd-stale-icon {
  color: var(--el-color-warning);
  font-size: 16px;
  cursor: help;
}

/*F7-S4 最近取数时间：次要灰文，与标签同基线*/
.pd-ex-time {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  white-space: nowrap;
}

/*表头内联说明图标（特殊处理列）*/
.pd-head-tip {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.pd-head-icon {
  color: var(--el-color-info);
  cursor: help;
  font-size: 14px;
}

.pd-table {
  width: 100%;
}

.pd-none {
  color: var(--el-text-color-placeholder);
}

/*评价进度看板计数：待评红（未完成警示）、已交绿（完成）*/
.pd-num-danger {
  color: var(--el-color-danger);
}

.pd-num-success {
  color: var(--el-color-success);
}

/*D-52 看板可下钻数字：常态即带下划线+手型（下划线留 2px 间距不贴字），
  hover 转主色蓝——红/绿语义色在悬停瞬间让位于统一链接反馈色，移开恢复*/
.pd-drill {
  cursor: pointer;
  text-decoration: underline;
  text-underline-offset: 2px;
  transition: color .15s;
}

.pd-drill:hover {
  color: var(--el-color-primary);
}
/*F2c-2 前置依赖灰标签（等待态属性标注，非待办；悬停看未关前置明细）*/
.pd-prereq-wrap {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-left: 6px;
  vertical-align: middle;
}
.pd-prereq-tag {
  cursor: help;
}

.pd-ops {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

/**功能按钮组：贴卡片左缘；查询组：靠右（无功能组时独占右侧）*/
.pd-ops-acts,
.pd-ops-query {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.pd-ops-query {
  margin-left: auto;
}

.pd-search {
  width: 180px;
}

.pd-filter {
  width: 130px;
}

/*结案开关：flex gap 容器内清零 EP 默认右外边距，文案不换行*/
.pd-closed-check {
  margin-right: 0;
  white-space: nowrap;
}

.pd-exempt {
  width: 120px;
}

/*说明列单行省略：inline-block + max-width:100% 在 .cell 内容盒内截断，悬停走原生 title*/
.pd-note-ellipsis {
  display: inline-block;
  max-width: 100%;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  vertical-align: bottom;
}

/*说明列可点文本*/
.pd-note-link {
  color: var(--el-color-primary);
  cursor: pointer;
}

.pd-note-link:hover {
  text-decoration: underline;
}

.pd-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}

.pd-win-hint {
  margin-top: 0;
}
/*手动建窗：日期选择器下的考核期间参考行*/
.pd-win-cycle-hint {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

/*---------------- F2b 内层组页签（分段胶囊：浅灰槽随内容收缩，白胶囊+轻阴影浮起） ----------------*/
.pd-rater-tabs {
  margin-top: 2px;
}

/*槽：fit-content 宽度杜绝右侧悬空灰带；浅灰圆角槽承托两个胶囊*/
.pd-rater-tabs :deep(.el-tabs__header) {
  display: inline-flex;
  width: fit-content;
  margin: 2px 0 14px;
  padding: 4px;
  background: #f0f2f5;
  border-radius: 8px;
  border-bottom: none;
}

.pd-rater-tabs :deep(.el-tabs__nav-wrap)::after {
  display: none;
}

.pd-rater-tabs :deep(.el-tabs__nav) {
  display: flex;
  gap: 4px;
  border: none;
  background: transparent;
}

.pd-rater-tabs :deep(.el-tabs__item) {
  height: 36px;
  line-height: 36px;
  margin-left: 0 !important;
  padding: 0 18px;
  border: none !important;
  border-radius: 6px;
  background: transparent;
  color: var(--el-text-color-regular);
  transition: color .2s, background .2s, box-shadow .2s;
}

.pd-rater-tabs :deep(.el-tabs__item:hover) {
  color: var(--el-color-primary);
}

/*激活项：白胶囊+轻阴影在灰槽内浮起，主题蓝字加粗*/
.pd-rater-tabs :deep(.el-tabs__item.is-active) {
  background: #fff;
  color: var(--el-color-primary);
  font-weight: 600;
  box-shadow: 0 1px 4px rgba(31, 45, 61, .12);
}

.pd-rater-label {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
}

.pd-rater-mode {
  font-size: 12px;
  color: var(--el-color-primary);
}

.pd-rater-count {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}

/*未达标红色警示（合规数<被评人数）；悬停 title 列未达标被评人名单*/
.pd-rater-count.is-warn {
  color: var(--el-color-danger);
}

/*F2b-2 有效名单中的停用/离职评价人标记（橙警示，悬停列名）*/
.pd-rater-disabled {
  font-size: 11px;
  color: var(--el-color-warning);
}
</style>
