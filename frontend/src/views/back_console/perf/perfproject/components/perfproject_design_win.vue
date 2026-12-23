<template>
  <!--方案设计器（95% 无头大抽屉，蓝本 flowdesign_win：列表页不卸载、不进顶部页签）-->
  <el-drawer v-model="isOpen" :with-header="false" size="95%" :before-close="onBeforeClose"
    :destroy-on-close="true" class="perf-design-drawer" @closed="onClosed">
    <div class="designer" v-loading="loadingFlag">
      <!--左边框关闭把手（贴边竖向拉片，点击走脏检查；R31 文案"关闭设计页"）-->
      <button class="drawer-pull" title="关闭设计页" @click="requestClose">
        <el-icon><ArrowRight /></el-icon>
        <span class="drawer-pull__text">关闭设计页</span>
      </button>

      <!--顶部条：项目身份 + 规则三窗（R34：等次/结果规则/周期定义；复制 F6 再放入右侧）-->
      <header class="designer-header">
        <div class="proj-title">
          <span class="proj-name">
            <template v-if="project?.name"><span class="proj-prefix">考核项目设计-</span>{{ project.name }}</template>
            <template v-else>考核项目设计</template>
          </span>
          <el-tag v-if="project" size="small" effect="plain" type="info">{{ project.prokey }}</el-tag>
          <el-tag v-if="project?.nograde === '1'" size="small" type="info" effect="plain">不定档</el-tag>
          <!--PUB-1：发布状态签，草稿灰、已发布主色-->
          <el-tag v-if="project" size="small" effect="plain"
            :type="project.pubstate === '1' ? 'primary' : 'info'">
            {{ project.pubstate === '1' ? '已发布' : '草稿' }}
          </el-tag>
        </div>
        <div class="proj-actions">
          <!--发布：服务端强制校验，失败自动开校验报告窗定位；仅已发布可启动周期-->
          <el-button v-if="hasPerm('perfProject.publish')" type="primary"
            :icon="project?.pubstate === '1' ? 'RefreshLeft' : 'Promotion'"
            :loading="publishingFlag" @click="doPublish()">
            {{ project?.pubstate === '1' ? '重新发布' : '发布' }}
          </el-button>
          <!--R34 三窗分立：等次/结果规则/周期定义直改直测（改完重跑运算与校验即取新值）；
              修订=主色蓝 plain（同左树工具条按钮语言）+图标（奖牌/滑杆/日历）-->
          <template v-if="hasPerm('perfProject.edit')">
            <el-button type="primary" plain icon="Medal" @click="gradeWinRef?.openWin(projectId)">等次规则</el-button>
            <el-button type="primary" plain icon="Operation" @click="rruleWinRef?.openWin()">结果规则</el-button>
            <el-button type="primary" plain icon="Calendar" @click="cycleWinRef?.openWin(projectId)">周期定义</el-button>
            <el-button type="primary" plain icon="User" @click="raterGroupWinRef?.openWin(projectId)">360评价组</el-button>
          </template>
        </div>
      </header>

      <div v-if="loadError" class="designer-error">
        <el-empty :description="loadError">
          <el-button type="primary" @click="closeDirectly">关闭</el-button>
        </el-empty>
      </div>

      <!--主体：左树自适应（灰底卡片导航） | 固定分隔线 | 右表单 520px-->
      <div v-else ref="bodyRef" class="designer-body">
        <!--左：组树（吃剩余宽度）。R35：树工具条撤除，组操作收进每张卡片的 ⋯ 下拉（卡即目标）-->
        <aside class="tree-panel">
          <div class="tree-scroll">
            <el-tree :key="treeReloadKey" ref="treeRef" :data="treeData" node-key="nodeKey"
              :props="{ label: 'name' }" :default-expanded-keys="expandedKeys" :indent="28"
              :expand-on-click-node="false" highlight-current class="group-tree" @node-click="onNodeClick">
              <template #default="{ data }">
                <!--树只放分组（评分单元归右侧评价组面板列表，避免两处编辑/树过乱）-->
                <div class="group-node-card">
                  <!--2026-12：徽标由图标改类型单字（根/聚/环/引/共），底色字色仍走 badgeClass 五套主题色；
                      组名旁不再放重复类型注脚，全名靠悬停 title；顺带清掉无样式的 is-eval 死 class-->
                  <span class="node-badge" :class="badgeClass(data)"
                    :title="data.isRoot ? '根组' : GROUP_TYPE_NAME[data.grouptype]">{{ groupTypeShort(data) }}</span>
                  <span class="node-main">
                    <span class="node-line1">
                      <span class="node-name" :title="data.name">{{ data.name }}</span>
                    </span>
                    <span class="node-line2">
                      <span class="node-key">{{ data.grpkey }}</span>
                      <span class="node-meta-sep">·</span>
                      <span v-if="data.grouptype === '1'">
                        {{ aggChildCount(data) }} 个子组
                      </span>
                      <span v-else-if="isEvalLikeGroup(data.grouptype)">
                        {{ isSharedGroup(data.grouptype) ? '评价人' : '单元' }}
                        {{ unitChildCount(data) }} · 指标 {{ gitemChildCount(data) }}
                      </span>
                      <span v-else>
                        引用 {{ refChildCount(data) }} 项
                      </span>
                    </span>
                  </span>
                  <span class="node-side">
                    <span v-if="data.weight != null" class="weight-chip">权重 {{ data.weight }}%</span>
                    <span v-else-if="!data.isRoot" class="weight-chip weight-chip--empty">权重未配</span>
                  </span>
                  <!--R35 组操作⋯菜单：卡即目标（悬停显现/选中卡常显；聚合/根组才有添加三项；根组无移动删除）-->
                  <el-dropdown class="node-actions" trigger="click" popper-class="perf-card-menu"
                    @command="(cmd: string) => onCardCommand(cmd, data)">
                    <el-button class="node-more" circle plain size="small" title="组操作"
                      @click.stop>
                      <el-icon><MoreFilled /></el-icon>
                    </el-button>
                    <template #dropdown>
                      <el-dropdown-menu>
                        <template v-if="data.grouptype === '1'">
                          <el-dropdown-item command="addAgg">
                            <el-icon class="pcm-blue"><FolderAdd /></el-icon>添加聚合组
                          </el-dropdown-item>
                          <el-dropdown-item command="addShared">
                            <el-icon class="pcm-green"><DocumentAdd /></el-icon>添加共评组
                          </el-dropdown-item>
                          <el-dropdown-item command="addEval">
                            <el-icon class="pcm-green"><DocumentAdd /></el-icon>添加环评组
                          </el-dropdown-item>
                          <!--引用组不常用：分隔线与常用三组视觉隔开（2026-11-19 真机走查调整）-->
                          <el-dropdown-item command="addRef" divided>
                            <el-icon class="pcm-orange"><Link /></el-icon>添加引用组
                          </el-dropdown-item>
                        </template>
                        <el-dropdown-item v-if="hasPerm('perfGroup.edit')"
                          :divided="data.grouptype === '1'" command="rename">
                          <el-icon><EditPen /></el-icon>重命名
                        </el-dropdown-item>
                        <el-dropdown-item v-if="hasPerm('perfGroup.edit') && !data.isRoot && siblingIndex(data) > 0"
                          command="up">
                          <el-icon><Top /></el-icon>上移
                        </el-dropdown-item>
                        <el-dropdown-item v-if="hasPerm('perfGroup.edit') && !data.isRoot
                          && siblingIndex(data) < siblingCount(data) - 1" command="down">
                          <el-icon><Bottom /></el-icon>下移
                        </el-dropdown-item>
                        <el-dropdown-item v-if="hasPerm('perfGroup.move') && !data.isRoot" command="move">
                          <el-icon><Rank /></el-icon>移动到其他分组
                        </el-dropdown-item>
                        <el-dropdown-item v-if="hasPerm('perfGroup.del') && !data.isRoot"
                          command="del" class="pcm-del">
                          <el-icon><Delete /></el-icon>删除
                        </el-dropdown-item>
                      </el-dropdown-menu>
                    </template>
                  </el-dropdown>
                </div>
              </template>
            </el-tree>
          </div>
        </aside>

        <!--右：固定宽白色属性面板（左边框即分隔线，不可拖）-->
        <section class="prop-panel">
          <div v-if="!selected" class="prop-empty">
            <el-icon class="empty-icon"><Aim /></el-icon>
            <div class="empty-title">选择分组查看属性</div>
            <div class="empty-hint">在左侧选中根组 / 聚合组 / 评价组<br />组的新建/重命名/移动/删除在卡片右侧 ⋯ 菜单；评价人单元在评价组面板中维护</div>
          </div>

          <!--评价类叶组（环评组 2/共评组 4）：三分区白卡（基本信息/评分单元/指标项），与大弹窗规范件同语言。
              F7 共评组复用同一面板，通道窗内按组型显隐；后端白名单对共评组隐藏字段强制中性值兜底。
              条件保留 selectedGroup 真值判断以触发 TS 非空收窄-->
          <template v-else-if="selectedGroup && isEvalLikeGroup(selectedGroup.grouptype)">
            <Farm_dialog_section>
              <template #title>
                <span class="fds-title-text">指标项（{{ gitemsOfGroup(selectedGroup.id).length }}）</span>
                <!--权重合计 chip（P2-29；P4-F0 票内汇总下沉单元：组内有按权重合计的单元才显示）-->
                <span v-if="groupHasWeightedItem(selectedGroup.id)" class="weight-total-chip"
                  :class="gitemWeightTotal === 100 ? 'is-full' : 'is-lack'">
                  权重合计 {{ gitemWeightTotal }}/100
                </span>
                <el-button v-if="hasPerm('perfGitem.add')" class="fds-title-action" type="primary"
                  plain icon="View" :disabled="gitemsOfGroup(selectedGroup.id).length === 0"
                  @click="openGroupPreview">预览</el-button>
                <el-dropdown v-if="hasPerm('perfGitem.add')" class="fds-title-action" trigger="click">
                  <el-button type="primary" plain icon="Plus">添加指标</el-button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item icon="Collection" @click="addGitem">指标库引用</el-dropdown-item>
                      <el-dropdown-item v-if="hasPerm('perfIndicator.add')" icon="EditPen"
                        @click="createIndicator">新建指标项</el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </template>
              <div v-if="gitemsOfGroup(selectedGroup.id).length > 0" class="unit-cards">
                <div v-for="(row, idx) in gitemsOfGroup(selectedGroup.id)" :key="row.id"
                  :id="'loc-gitem-' + row.id" class="unit-card">
                  <div class="unit-card__main" title="配置本指标项" @click="openGitemEdit(row)">
                    <div class="unit-card__line1">
                      <span class="unit-card__name">{{ row.indname }}</span>
                      <span class="gitem-key" :title="row.indkey">{{ row.indkey }}</span>
                    </div>
                    <div class="unit-card__line2">
                      <span class="unit-card__weight"
                        :class="{ 'is-empty': row.weight == null }">
                        权重 {{ row.weight == null ? '未配' : row.weight + '%' }}
                      </span>
                      <template v-if="row.dynamicadd === '1'">
                        <span class="unit-card__sep">·</span>
                        <span>动态行·{{ AGGR_FUNC_NAME[row.aggrfunc || ''] || row.aggrfunc }}</span>
                      </template>
                      <template v-if="row.mapjson">
                        <span class="unit-card__sep">·</span>
                        <span>档分覆盖</span>
                      </template>
                      <span class="unit-card__sep">·</span>
                      <span>{{ row.veto === '1' ? '带加减分' : '无加减分' }}</span>
                    </div>
                  </div>
                  <div class="unit-card__ops">
                    <el-tooltip v-if="hasPerm('perfGitem.edit')" content="上移" placement="top" effect="light">
                      <el-button link icon="Top" :disabled="idx === 0" @click="moveGitem(row, -1)" />
                    </el-tooltip>
                    <el-tooltip v-if="hasPerm('perfGitem.edit')" content="下移" placement="top" effect="light">
                      <el-button link icon="Bottom"
                        :disabled="idx >= gitemsOfGroup(selectedGroup.id).length - 1"
                        @click="moveGitem(row, 1)" />
                    </el-tooltip>
                    <el-tooltip v-if="hasPerm('perfGitem.edit')" content="配置" placement="top" effect="light">
                      <el-button link icon="Edit" @click="openGitemEdit(row)" />
                    </el-tooltip>
                    <el-tooltip v-if="hasPerm('perfGitem.del')" content="删除挂接" placement="top" effect="light">
                      <el-button link type="danger" icon="Delete" @click="removeGitem(row)" />
                    </el-tooltip>
                  </div>
                </div>
              </div>
              <div v-else class="unit-empty-hint">尚未挂接指标，点右上角添加（可单选直配或勾选批量挂接）</div>
              <!--P4-F0：票内汇总（指标→票）已下沉到各评分单元的"指标汇总到本单元"卡，本卡只管指标挂接-->

              <!--F7 共评组（4）：无单元层，指标项分一次汇总到组（ITEM 域）。
                  独立保存域 saveSharedItemPhase；childaggr/formula 复用 panel，fillPanel 已按持久态回填-->
              <div v-if="isSharedGroup(selectedGroup?.grouptype)" class="child-aggr shared-item-aggr">
                <div class="child-aggr__title">指标项汇总到组</div>
                <el-select :model-value="panel.childaggr" class="full" @change="onChildAggrChange">
                  <el-option value="weighted_sum" label="按权重合计（指标权重生效）" />
                  <el-option value="avg" label="取平均（指标权重不参与）" />
                  <el-option value="sum" label="累加（指标分直接相加，可为负）" />
                  <el-option value="formula" label="公式（自定义指标项汇总表达式）" />
                </el-select>
                <!--F7 共评 ITEM 公式：变量树=本组挂接指标 {ind.*}/{weight.*}，无组坐标/单元-->
                <PerfFormulaEditor v-if="panel.childaggr === 'formula'" ref="sharedItemFormulaRef"
                  style="margin-top: 6px;" v-model="panel.formula" scope="ITEM" :self="selectedGroup"
                  :child-groups="[]" :units="[]"
                  :gitems="gitemsOfSelected" :param-keys="projectParamKeys" />
                <div class="save-row">
                  <el-button type="primary" :loading="savingFlag" :disabled="!dirtySharedItem"
                    @click="saveSharedItemPhase">保存修改</el-button>
                  <span v-if="dirtySharedItem" class="dirty-tip">● 有未保存修改</span>
                </div>
              </div>
            </Farm_dialog_section>

            <Farm_dialog_section>
              <template #title>
                <span class="fds-title-text">{{ isSharedGroup(selectedGroup.grouptype) ? '评价人' : '评价人单元' }}
                  （{{ unitsOfGroup(selectedGroup.id).length }}）</span>
                <el-button v-if="hasPerm('perfEunit.add')" type="primary" plain icon="Plus"
                  class="fds-title-action" @click="addUnit">
                  {{ isSharedGroup(selectedGroup.grouptype) ? '添加评价人' : '添加评价人单元' }}</el-button>
              </template>
              <div v-if="unitsOfGroup(selectedGroup.id).length > 0" class="unit-cards">
                <div v-for="(row, idx) in unitsOfGroup(selectedGroup.id)" :key="row.id"
                  :id="'loc-unit-' + row.id" class="unit-card">
                  <div class="unit-card__main" title="编辑本单元" @click="openUnitEdit(row)">
                    <div class="unit-card__line1">
                      <span class="unit-card__name">{{ row.name }}</span>
                      <span class="gitem-key"
                        :title="isSharedGroup(selectedGroup?.grouptype) ? '评价人标识'
                          : '公式变量引用：{grp.' + row.unitkey + '.total}'">{{
                        row.unitkey }}</span>
                      <el-icon v-if="row.anonymous === '1'" class="anon-eye" title="匿名评价"><Hide /></el-icon>
                      <!--F2c-1：窗口配置可视化（已配=蓝标人话区间；未配=灰标，提示运行期手动建窗）-->
                      <el-tag v-if="formatWindjson(row.windjson)" size="small" type="primary" effect="plain" round
                        class="unit-wind-tag" title="评价窗口（相对考核结束日的偏移区间）">
                        <el-icon><Clock /></el-icon>{{ formatWindjson(row.windjson) }}
                      </el-tag>
                      <el-tag v-else size="small" type="info" effect="plain" round class="unit-wind-tag"
                        title="未配置评价窗口：不自动建行，运行期由管理员手动建窗">
                        <el-icon><Clock /></el-icon>未配窗
                      </el-tag>
                    </div>
                    <div class="unit-card__line2">
                      <!--F7 共评组无单元权重、无票间聚合（后端钉 NULL/avg），隐藏两块；评价人解析与填写模式保留-->
                      <template v-if="!isSharedSelected">
                        <span class="unit-card__weight"
                          :class="{ 'is-empty': row.weight == null,
                            'is-off': panel.childaggr === 'avg' }">
                          权重 {{ row.weight == null ? '未配' : row.weight + '%' }}
                        </span>
                        <span class="unit-card__sep">·</span>
                      </template>
                      <span>{{ formatUnitRef(row) }}</span>
                      <template v-if="!isSharedSelected">
                        <span class="unit-card__sep">·</span>
                        <span>{{ formatUnitAggr(row.unitaggr) }}</span>
                      </template>
                      <template v-if="ratableCountOf(row) > 0">
                        <span class="unit-card__sep">·</span>
                        <span>填写模式 {{ ratableCountOf(row) }} 项</span>
                      </template>
                      <template v-if="showUnitLabels(row).length > 0">
                        <span class="unit-card__sep">·</span>
                        <span>回显：{{ showUnitLabels(row).join('、') }}</span>
                      </template>
                    </div>
                  </div>
                  <div class="unit-card__ops">
                    <el-tooltip v-if="hasPerm('perfEunit.edit')" content="上移" placement="top" effect="light">
                      <el-button link icon="Top" :disabled="idx === 0" @click="moveUnit(row, -1)" />
                    </el-tooltip>
                    <el-tooltip v-if="hasPerm('perfEunit.edit')" content="下移" placement="top" effect="light">
                      <el-button link icon="Bottom" :disabled="idx >= unitsOfGroup(selectedGroup.id).length - 1"
                        @click="moveUnit(row, 1)" />
                    </el-tooltip>
                    <el-tooltip v-if="hasPerm('perfEunit.edit')" content="编辑" placement="top" effect="light">
                      <el-button link icon="Edit" @click="openUnitEdit(row)" />
                    </el-tooltip>
                    <el-tooltip v-if="hasPerm('perfEunit.del')" content="删除" placement="top" effect="light">
                      <el-button link type="danger" icon="Delete" @click="removeUnit(row)" />
                    </el-tooltip>
                  </div>
                </div>
              </div>
              <div v-else class="unit-empty-hint">
                {{ isSharedGroup(selectedGroup.grouptype) ? '尚未配置评价人，点右上角添加' : '尚未配置评价人单元，点右上角添加' }}
              </div>
              <!--单元→组 下级汇总方式（P2-16：加权合计/取平均已开放；公式随 F5）；
                  独立保存域 saveEvalPhase（只读引用已拆入高级设置）。
                  F7 共评组（4）无单元层 CHILD 汇总（项分一次汇总到组，S1 走默认 weighted_sum；
                  自定义 ITEM 公式器收尾补），整卡隐藏避免配出后端拒收的 {grp.*}-->
              <div v-if="!isSharedGroup(selectedGroup?.grouptype)" class="child-aggr">
                <div class="child-aggr__title">单元汇总到评价组</div>
                <el-select :model-value="panel.childaggr" class="full" @change="onChildAggrChange">
                  <el-option value="weighted_sum" label="按权重合计（单元权重生效）" />
                  <el-option value="avg" label="取平均（单元权重不参与）" />
                  <el-option value="sum" label="累加（单元分直接相加，可为负；配合起始分扣减）" />
                  <el-option value="formula" label="公式（自定义单元汇总表达式）" />
                </el-select>
                <!--F5：评价组 CHILDAGGR 公式（变量=本组单元合计）-->
                <PerfFormulaEditor style="margin-top: 6px;" v-if="panel.childaggr === 'formula'" ref="evalFormulaRef"
                  v-model="panel.formula" scope="CHILD" :self="selectedGroup"
                  :child-groups="childGroupsOfSelected" :units="unitsOfSelected"
                  :gitems="gitemsOfSelected" :param-keys="projectParamKeys"
                  :non-scorable-child-keys="nonScorableKeysOfSelected" />
                <div class="save-row">
                  <el-button type="primary" :loading="savingFlag" :disabled="!dirtyEval"
                    @click="saveEvalPhase">保存修改</el-button>
                  <span v-if="dirtyEval" class="dirty-tip">● 有未保存修改</span>
                </div>
              </div>
            </Farm_dialog_section>

            <!--基本信息（2026-12 界面简化：低频折叠卡沉底，排常用展开卡之后；淡化样式见样式段 is-closed）-->
            <Farm_dialog_section collapsible v-model:open="basicOpen" hide-arrow>
              <template #title>
                <span class="fds-title-text">基本信息</span>
                <!--2026-12：组类型 tag 从卡头撤除（左树节点已带同色类型文字，卡头重复）；摘要/脏标记保留-->
                <el-tag v-if="basicSummary" size="small" type="info" effect="plain" round>{{ basicSummary }}</el-tag>
                <el-tag v-if="!basicOpen && dirtyBasic" size="small" type="danger" effect="plain" round>有未保存修改</el-tag>
                <el-link class="fds-toggle" type="primary" :underline="'never'"
                  @click.stop="basicOpen = !basicOpen">
                  {{ basicOpen ? '收起' : '展开' }}
                </el-link>
              </template>
              <el-form label-width="auto" class="prop-form">
                <el-form-item label="名称">
                  <el-input v-model="panel.name" maxlength="256" placeholder="分组显示名" />
                </el-form-item>
                <el-form-item label="标识">
                  <div class="key-weight">
                    <el-input :model-value="selectedGroup?.grpkey" disabled class="kw-key">
                      <template #append><el-icon><Lock /></el-icon></template>
                    </el-input>
                    <template v-if="!isRoot">
                      <span class="pair-label">权重</span>
                      <el-input-number v-model="panel.weight" :precision="2" :step="1" :min="0" :max="100"
                        controls-position="right" placeholder="未配（按0）" class="pair-input" />
                      <span class="num-unit">%</span>
                    </template>
                  </div>
                  <div v-if="!isRoot" class="field-hint">在上级聚合组眼中的权重；空＝未配，按 0 计入并在方案校验时提示</div>
                </el-form-item>
                <el-form-item label="上限分">
                  <el-input-number v-model="panel.maxscore" :precision="2" :step="1" :min="0"
                    controls-position="right" placeholder="不限" class="limit-input" />
                  <span class="num-unit">分，空＝不限上界</span>
                </el-form-item>
                <el-form-item label="下限分">
                  <el-input-number v-model="panel.minscore" :precision="2" :step="1" :min="-999999"
                    controls-position="right" placeholder="0" class="limit-input" />
                  <span class="num-unit">分；默认 0 不倒扣，配负数＝允许组分扣到该分</span>
                </el-form-item>
                <el-form-item label="起始分">
                  <el-input-number v-model="panel.initscore" :precision="2" :step="1" :min="0"
                    controls-position="right" placeholder="0" class="limit-input" />
                  <span class="num-unit">分，先聚子组再加（如基础分 100）</span>
                </el-form-item>
                <el-form-item class="save-row">
                  <el-button type="primary" :loading="savingFlag" :disabled="!dirtyBasic" @click="savePanel">保存修改</el-button>
                  <el-button :disabled="!dirtyBasic" @click="resetPanel">重置</el-button>
                  <span v-if="dirtyBasic" class="dirty-tip">● 有未保存修改</span>
                </el-form-item>
              </el-form>
            </Farm_dialog_section>

            <!--高级设置（2026-11-07：只读引用/引用参数/跨级加分限制三块低频设置收拢，默认折叠；
                三个保存域各自独立——只读引用 saveRefGroups、引用参数即时保存、跨级限制 saveCap）-->
            <Farm_dialog_section collapsible v-model:open="advOpen" hide-arrow>
              <template #title>
                <span class="fds-title-text">高级设置</span>
                <el-tag v-if="advSummary" size="small" type="info" effect="plain" round>{{ advSummary }}</el-tag>
                <el-link class="fds-toggle" type="primary" :underline="'never'"
                  @click.stop="advOpen = !advOpen">
                  {{ advOpen ? '收起' : '展开' }}
                </el-link>
              </template>

              <!--子区 1：只读引用（独立保存域 saveRefGroups；F7 共评组不做来源回显，整区隐藏，后端亦强制清空）-->
              <div v-if="!isSharedGroup(selectedGroup?.grouptype)" class="adv-sub">
                <div class="adv-sub__title">
                  <span>只读引用</span>
                  <el-tooltip placement="top" effect="light"
                    content="评价人填表时可只读看到这些分组的结果；被引组须先解除本引用才能删除；组间窗口时序（被引组先关）在各单元配窗时保存期校验">
                    <el-icon class="form-label-info"><InfoFilled /></el-icon>
                  </el-tooltip>
                </div>
                <el-form label-width="auto" class="prop-form">
                  <el-form-item>
                    <el-select v-model="panel.refgroups" multiple filterable collapse-tags
                      collapse-tags-tooltip class="full" placeholder="可只读引用本项目其他分组的结果">
                      <el-option v-for="g in refGroupOptions" :key="g.grpkey" :value="g.grpkey"
                        :label="`${g.name}（${g.grpkey}）`" />
                    </el-select>
                  </el-form-item>
                </el-form>
                <div class="save-row">
                  <el-button type="primary" :loading="savingFlag" :disabled="!dirtyRefGroups"
                    @click="saveRefGroups">保存</el-button>
                  <el-button :disabled="!dirtyRefGroups" @click="resetRefGroups">重置</el-button>
                  <span v-if="dirtyRefGroups" class="dirty-tip">● 有未保存修改</span>
                </div>
              </div>

              <!--子区 2：引用参数（组级 PARAMJSON 即时保存域，项目级命名空间供组/单元公式引用）-->
              <div class="adv-sub">
                <div class="adv-sub__title">
                  <span>引用参数（{{ panel.params.length }}）</span>
                  <el-tooltip placement="top" effect="light">
                    <template #content>
                      <div @click.stop>引用其他项目（或本项目历史周期）的得分作为公式变量；参数 key 自动=项目标识，公式中以 {param.xxx} 引用。与引用组的区别：引用组把项目当子组参与汇总，引用参数只在公式里当变量。参数为项目级命名空间，本项目各组公式均可见</div>
                    </template>
                    <el-icon class="form-label-info" @click.stop><InfoFilled /></el-icon>
                  </el-tooltip>
                  <el-button v-if="hasPerm('perfGroup.edit')" type="primary" plain icon="Plus"
                    :loading="paramSaving" @click="addParam">添加引用项目</el-button>
                </div>
                <div v-if="panel.params.length > 0" class="unit-cards">
                  <div v-for="(p, idx) in panel.params" :key="p.prokey" class="unit-card">
                    <div class="unit-card__main" title="编辑本引用参数" @click="editParam(idx)">
                      <div class="unit-card__line1">
                        <span class="unit-card__name">{{ paramProjectName(p.refprojectid) }}</span>
                        <el-tag v-if="p.refprojectid === projectId" size="small" type="success" effect="plain" round>
                          本人历史周期
                        </el-tag>
                        <el-tag v-else size="small" type="info" effect="plain" round>{{ p.prokey }}</el-tag>
                      </div>
                      <div class="unit-card__line2">
                        <span class="unit-card__weight">{{ REF_INST_AGGR_NAME[p.instaggr] || p.instaggr }}</span>
                        <template v-if="p.instaggr !== 'grade'">
                          <span class="unit-card__sep">·</span>
                          <span>缺失{{ REF_MISSING_NAME[p.missingpolicy] || p.missingpolicy }}</span>
                        </template>
                        <span class="unit-card__sep">·</span>
                        <span>公式变量 {{ paramVarText(p.prokey) }}</span>
                      </div>
                    </div>
                    <div class="unit-card__ops">
                      <el-tooltip v-if="hasPerm('perfGroup.edit')" content="编辑" placement="top" effect="light">
                        <el-button link icon="Edit" :disabled="paramSaving" @click="editParam(idx)" />
                      </el-tooltip>
                      <el-tooltip v-if="hasPerm('perfGroup.edit')" content="删除（即时保存）" placement="top" effect="light">
                        <el-button link type="danger" icon="Delete" :disabled="paramSaving" @click="removeParam(idx)" />
                      </el-tooltip>
                    </div>
                  </div>
                </div>
                <div v-else class="unit-empty-hint">尚未引用外部项目，点右上角添加（纯内部加权方案无需配置）</div>
              </div>

              <!--子区 3：R43 跨级加分限制（独立保存域 saveCap；多规则双线累计封顶）-->
              <div class="adv-sub">
                <div class="adv-sub__title">
                  <span>跨级加分限制</span>
                  <el-tag v-if="hasCapLimit" size="small" type="warning" effect="plain" round>已配置</el-tag>
                  <el-tooltip placement="top" effect="light">
                    <template #content>
                      <div class="score-tip">作用于本组的「跨级加减分」规则多条同时命中时：</div>
                      <div class="score-tip">奖励加分合计不超过累计加分上限，扣分合计不超过累计扣分上限，两线独立、互不抵消。</div>
                      <div class="score-tip">留空＝不限。如制度规定"加分合计不超过 5 分、扣分合计不超过 5 分"。</div>
                    </template>
                    <el-icon class="form-label-info" @click.stop><InfoFilled /></el-icon>
                  </el-tooltip>
                </div>
                <el-form label-width="auto" @submit.prevent>
                  <el-form-item label="累计加分上限">
                    <div class="cap-pair">
                      <el-input-number v-model="panel.capplus" :precision="2" :step="1" :min="0"
                        controls-position="right" placeholder="不限" class="cap-input" />
                      <span class="num-unit">分</span>
                    </div>
                  </el-form-item>
                  <el-form-item label="累计扣分上限">
                    <div class="cap-pair">
                      <el-input-number v-model="panel.capminus" :precision="2" :step="1" :min="0"
                        controls-position="right" placeholder="不限" class="cap-input" />
                      <span class="num-unit">分</span>
                    </div>
                  </el-form-item>
                  <el-form-item class="save-row">
                    <el-button type="primary" :loading="capSaving" :disabled="!dirtyCap" @click="saveCap">保存</el-button>
                    <el-button :disabled="!dirtyCap" @click="resetCap">重置</el-button>
                  </el-form-item>
                </el-form>
              </div>
            </Farm_dialog_section>
          </template>

          <!--引用组（F3.5）：引用项目卡在前、折叠的基本信息卡沉底（2026-12 界面简化）-->
          <template v-else-if="selectedGroup?.grouptype === '3'">
            <Farm_dialog_section>
              <template #title>
                <span class="fds-title-text">引用项目（{{ refsOfGroup(selectedGroup.id).length }}）</span>
                <el-button v-if="hasPerm('perfGroup.add')" type="primary" plain icon="Plus"
                  class="fds-title-action" @click="addRefRow">添加项目</el-button>
              </template>
              <div v-if="refsOfGroup(selectedGroup.id).length > 0" class="unit-cards">
                <div v-for="(row, idx) in refsOfGroup(selectedGroup.id)" :key="row.id"
                  :id="'loc-ref-' + row.id" class="unit-card">
                  <div class="unit-card__main" title="编辑本引用" @click="openRefEdit(row)">
                    <div class="unit-card__line1">
                      <span class="unit-card__name">{{ projectLabel(row.refprojectid) }}</span>
                      <el-tag size="small" type="warning" effect="plain" round>
                        {{ projectMap.get(row.refprojectid)?.prokey || '' }}
                      </el-tag>
                    </div>
                    <div class="unit-card__line2">
                      <span class="unit-card__weight"
                        :class="{ 'is-empty': row.weight == null, 'is-off': panel.childaggr !== 'weighted_sum' }">
                        权重 {{ row.weight == null ? '未配' : row.weight + '%' }}
                      </span>
                      <span class="unit-card__sep">·</span>
                      <span>{{ REF_INST_AGGR_NAME[row.instaggr] || row.instaggr }}</span>
                      <span class="unit-card__sep">·</span>
                      <span>缺失{{ REF_MISSING_NAME[row.missingpolicy] || row.missingpolicy }}</span>
                    </div>
                  </div>
                  <div class="unit-card__ops">
                    <el-tooltip v-if="hasPerm('perfGroup.edit')" content="上移" placement="top" effect="light">
                      <el-button link icon="Top" :disabled="idx === 0" @click="moveRef(row, -1)" />
                    </el-tooltip>
                    <el-tooltip v-if="hasPerm('perfGroup.edit')" content="下移" placement="top" effect="light">
                      <el-button link icon="Bottom"
                        :disabled="idx >= refsOfGroup(selectedGroup.id).length - 1" @click="moveRef(row, 1)" />
                    </el-tooltip>
                    <el-tooltip v-if="hasPerm('perfGroup.edit')" content="编辑" placement="top" effect="light">
                      <el-button link icon="Edit" @click="openRefEdit(row)" />
                    </el-tooltip>
                    <el-tooltip v-if="hasPerm('perfGroup.del')" content="删除" placement="top" effect="light">
                      <el-button link type="danger" icon="Delete" @click="removeRefRow(row)" />
                    </el-tooltip>
                  </div>
                </div>
              </div>
              <div v-else class="unit-empty-hint">尚未引用其他项目，点右上角添加</div>
              <!--引用行→本组 汇总方式（与单元汇总同一套枚举；公式坐标锚=被引项目 PROKEY，2026-10-29 拍板；
                  同日拍板独立保存域：随本卡按钮保存，不再挂基本信息卡）-->
              <div class="child-aggr">
                <div class="child-aggr__title">引用汇总到本组</div>
                <el-select :model-value="panel.childaggr" class="full" @change="onChildAggrChange">
                  <el-option value="weighted_sum" label="按权重合计（行权重生效）" />
                  <el-option value="avg" label="取平均（行权重不参与）" />
                  <el-option value="sum" label="累加（行分直接相加，可为负；配合起始分扣减）" />
                  <el-option value="formula" label="公式（自定义引用汇总表达式）" />
                </el-select>
                <!--F5：引用组 CHILDAGGR 公式（变量=各被引项目 total/maxscore/initscore）-->
                <PerfFormulaEditor style="margin-top: 6px;" v-if="panel.childaggr === 'formula'" ref="aggFormulaRef"
                  v-model="panel.formula" scope="CHILD" :self="selectedGroup"
                  :child-groups="childGroupsOfSelected" :units="unitsOfSelected"
                  :gitems="gitemsOfSelected" :param-keys="projectParamKeys"
                  :non-scorable-child-keys="nonScorableKeysOfSelected" />
                <div class="save-row">
                  <el-button type="primary" :loading="savingFlag" :disabled="!dirtyRef"
                    @click="saveRefAggr">保存修改</el-button>
                  <el-button :disabled="!dirtyRef" @click="resetRefAggr">重置</el-button>
                  <span v-if="dirtyRef" class="dirty-tip">● 有未保存修改</span>
                </div>
              </div>
            </Farm_dialog_section>

            <!--基本信息（折叠低频卡沉底；淡化样式见样式段 is-closed）-->
            <Farm_dialog_section collapsible v-model:open="basicOpen" hide-arrow>
              <template #title>
                <span class="fds-title-text">基本信息</span>
                <el-tag size="small" type="warning" effect="plain">引用组</el-tag>
                <el-tag v-if="basicSummary" size="small" type="info" effect="plain" round>{{ basicSummary }}</el-tag>
                <el-tag v-if="!basicOpen && dirtyBasic" size="small" type="danger" effect="plain" round>有未保存修改</el-tag>
                <el-link class="fds-toggle" type="primary" :underline="'never'"
                  @click.stop="basicOpen = !basicOpen">
                  {{ basicOpen ? '收起' : '展开' }}
                </el-link>
              </template>
              <el-form label-width="auto" class="prop-form">
                <el-form-item label="名称">
                  <el-input v-model="panel.name" maxlength="256" placeholder="引用组显示名" />
                </el-form-item>
                <el-form-item label="标识">
                  <div class="key-weight">
                    <el-input :model-value="selectedGroup?.grpkey" disabled class="kw-key">
                      <template #append><el-icon><Lock /></el-icon></template>
                    </el-input>
                    <span class="pair-label">权重</span>
                    <el-input-number v-model="panel.weight" :precision="2" :step="1" :min="0" :max="100"
                      controls-position="right" placeholder="未配（按0）" class="pair-input" />
                    <span class="num-unit">%</span>
                  </div>
                  <div class="field-hint">在上级聚合组眼中的权重；空＝未配，按 0 计入并在方案校验时提示</div>
                </el-form-item>
                <el-form-item label="上限分">
                  <el-input-number v-model="panel.maxscore" :precision="2" :step="1" :min="0"
                    controls-position="right" placeholder="不限" class="limit-input" />
                  <span class="num-unit">分，空＝不限上界</span>
                </el-form-item>
                <el-form-item label="下限分">
                  <el-input-number v-model="panel.minscore" :precision="2" :step="1" :min="-999999"
                    controls-position="right" placeholder="0" class="limit-input" />
                  <span class="num-unit">分；默认 0 不倒扣，配负数＝允许组分扣到该分</span>
                </el-form-item>
                <el-form-item label="起始分">
                  <el-input-number v-model="panel.initscore" :precision="2" :step="1" :min="0"
                    controls-position="right" placeholder="0" class="limit-input" />
                  <span class="num-unit">分，先聚子组再加（如基础分 100）</span>
                </el-form-item>
                <el-form-item class="save-row">
                  <el-button type="primary" :loading="savingFlag" :disabled="!dirtyBasic" @click="savePanel">保存修改</el-button>
                  <el-button :disabled="!dirtyBasic" @click="resetPanel">重置</el-button>
                  <span v-if="dirtyBasic" class="dirty-tip">● 有未保存修改</span>
                </el-form-item>
              </el-form>
            </Farm_dialog_section>
          </template>

          <!--根组/聚合组：与评价组/引用组统一为白卡分区（顶部「基本信息」蓝条卡）-->
          <template v-else>
            <Farm_dialog_section collapsible v-model:open="basicOpen" hide-arrow>
              <template #title>
                <span class="fds-title-text">基本信息</span>
                <el-tag size="small" :type="isRoot ? 'warning' : 'primary'" effect="plain">
                  {{ isRoot ? '根组 · 锁定' : GROUP_TYPE_NAME[selectedGroup?.grouptype ?? '1'] }}
                </el-tag>
                <el-tag v-if="basicSummary" size="small" type="info" effect="plain" round>{{ basicSummary }}</el-tag>
                <el-tag v-if="!basicOpen && dirtyBasic" size="small" type="danger" effect="plain" round>有未保存修改</el-tag>
                <el-link class="fds-toggle" type="primary" :underline="'never'"
                  @click.stop="basicOpen = !basicOpen">
                  {{ basicOpen ? '收起' : '展开' }}
                </el-link>
              </template>
              <el-form label-width="auto" class="prop-form">
                <el-form-item label="名称">
                  <el-input v-model="panel.name" maxlength="256" placeholder="分组显示名" />
                </el-form-item>
                <el-form-item label="标识">
                  <div class="key-weight">
                    <el-input :model-value="selectedGroup?.grpkey" disabled class="kw-key">
                      <template #append><el-icon><Lock /></el-icon></template>
                    </el-input>
                    <template v-if="!isRoot">
                      <span class="pair-label">权重</span>
                      <el-input-number v-model="panel.weight" :precision="2" :step="1" :min="0" :max="100"
                        controls-position="right" placeholder="未配（按0）" class="pair-input" />
                      <span class="num-unit">%</span>
                    </template>
                  </div>
                  <div v-if="!isRoot" class="field-hint">在上级聚合组眼中的权重；空＝未配，按 0 计入并在方案校验时提示</div>
                </el-form-item>
                <el-form-item label="上限分">
                  <el-input-number v-model="panel.maxscore" :precision="2" :step="1" :min="0"
                    controls-position="right" placeholder="不限" class="limit-input" />
                  <span class="num-unit">分，空＝不限上界</span>
                </el-form-item>
                <el-form-item label="下限分">
                  <el-input-number v-model="panel.minscore" :precision="2" :step="1" :min="-999999"
                    controls-position="right" placeholder="0" class="limit-input" />
                  <span class="num-unit">分；默认 0 不倒扣，配负数＝允许组分扣到该分</span>
                </el-form-item>
                <el-form-item label="起始分">
                  <el-input-number v-model="panel.initscore" :precision="2" :step="1" :min="0"
                    controls-position="right" placeholder="0" class="limit-input" />
                  <span class="num-unit">分，先聚子组再加（如基础分 100）</span>
                </el-form-item>
                <el-form-item label="汇总">
                  <el-select :model-value="panel.childaggr" class="full" @change="onChildAggrChange">
                    <el-option value="weighted_sum" label="按权重合计（子组权重生效）" />
                    <el-option value="avg" label="取平均（子组权重不参与）" />
                    <el-option value="sum" label="累加（子组分直接相加，可为负；配合起始分扣减）" />
                    <el-option value="formula" label="公式（自定义子组汇总表达式）" />
                  </el-select>
                </el-form-item>
                <!--F5：聚合/根组 CHILDAGGR 公式（变量=直接子组 total/maxscore/initscore）-->
                <el-form-item v-if="panel.childaggr === 'formula'" label="公式"
                  class="formula-block-item">
                  <PerfFormulaEditor ref="aggFormulaRef" v-model="panel.formula" scope="CHILD"
                    :self="selectedGroup" :child-groups="childGroupsOfSelected"
                    :units="unitsOfSelected" :gitems="gitemsOfSelected"
                    :param-keys="projectParamKeys"
                    :non-scorable-child-keys="nonScorableKeysOfSelected" />
                </el-form-item>
                <el-form-item class="save-row">
                  <el-button type="primary" :loading="savingFlag" :disabled="!dirtyBasic" @click="savePanel">保存修改</el-button>
                  <el-button :disabled="!dirtyBasic" @click="resetPanel">重置</el-button>
                  <span v-if="dirtyBasic" class="dirty-tip">● 有未保存修改</span>
                </el-form-item>
              </el-form>
            </Farm_dialog_section>

            <!--R43 跨级加分限制（独立卡：与评价组卡同形，默认折叠，有配置展开+徽标）-->
            <Farm_dialog_section collapsible v-model:open="capOpen" hide-arrow>
              <template #title>
                <span class="fds-title-text">跨级加分限制</span>
                <el-tag v-if="hasCapLimit" size="small" type="warning" effect="plain" round>已配置</el-tag>
                <el-tooltip placement="top" effect="light">
                  <template #content>
                    <div class="score-tip">作用于本组的「跨级加减分」规则多条同时命中时：</div>
                    <div class="score-tip">奖励加分合计不超过累计加分上限，扣分合计不超过累计扣分上限，两线独立、互不抵消。</div>
                    <div class="score-tip">留空＝不限。如制度规定"加分合计不超过 5 分、扣分合计不超过 5 分"。</div>
                  </template>
                  <el-icon class="fds-title-info" @click.stop><InfoFilled /></el-icon>
                </el-tooltip>
                <el-link class="fds-toggle" type="primary" :underline="'never'"
                  @click.stop="capOpen = !capOpen">
                  {{ capOpen ? '收起' : '展开' }}
                </el-link>
              </template>
              <el-form label-width="auto" @submit.prevent>
                <el-form-item label="累计加分上限">
                  <div class="cap-pair">
                    <el-input-number v-model="panel.capplus" :precision="2" :step="1" :min="0"
                      controls-position="right" placeholder="不限" class="cap-input" />
                    <span class="num-unit">分</span>
                  </div>
                </el-form-item>
                <el-form-item label="累计扣分上限">
                  <div class="cap-pair">
                    <el-input-number v-model="panel.capminus" :precision="2" :step="1" :min="0"
                      controls-position="right" placeholder="不限" class="cap-input" />
                    <span class="num-unit">分</span>
                  </div>
                </el-form-item>
                <el-form-item class="save-row">
                  <el-button type="primary" :loading="capSaving" :disabled="!dirtyCap" @click="saveCap">保存</el-button>
                  <el-button :disabled="!dirtyCap" @click="resetCap">重置</el-button>
                </el-form-item>
              </el-form>
            </Farm_dialog_section>
          </template>

        </section>


      </div>
      <!--F6a/R21 测试抽屉：贴右border把手组（无遮罩，与设计同屏边配边测；蓝本=流程试运行面板）。
          R30 把手=图标+竖字（收起显展开箭头/展开显收起箭头），样式对齐设计抽屉"关闭"把手；
          R31 校验把手叠测试上方（弹窗意象图标+竖字"校验"，主色蓝；随抽屉开合同进出、收起时同露右border）-->
      <div class="perf-test-drawer" :class="{ 'is-open': testDrawerOpen }">
        <div class="ptd-handles">
          <el-tooltip v-if="hasPerm('perfProject.edit')"
            content="对整个方案做发布前体检（错误+提醒），P2 期不阻断保存" placement="left" effect="light">
            <button type="button" class="ptd-vhandle" title="校验方案" @click="runValidate()">
              <el-icon v-if="validatingFlag" class="is-spin"><Loading /></el-icon>
              <el-icon v-else><CopyDocument /></el-icon>
              <span class="ptd-handle-text">校验</span>
            </button>
          </el-tooltip>
          <button type="button" class="ptd-handle"
            :title="testDrawerOpen ? '关闭测试页' : '展开测试抽屉'" @click="toggleTestDrawer">
            <el-icon v-if="testDrawerOpen"><ArrowRight /></el-icon>
            <el-icon v-else><ArrowLeft /></el-icon>
            <span class="ptd-handle-text">{{ testDrawerOpen ? '关闭测试页' : '测试' }}</span>
          </button>
        </div>
        <div class="ptd-panel">
          <div class="ptd-head">
            <span class="ptd-title">测试</span>
            <span class="ptd-sub">正在测：{{ selectedGroup?.name }}（{{ GROUP_TYPE_NAME[selectedGroup?.grouptype ?? '1'] }}）</span>
          </div>
          <div class="ptd-body">
            <PerfTestCard v-if="selectedGroup" :project-id="projectId" :group="selectedGroup"
              :groups="groups" :units="units" :gitems="gitems"
              :ref-lines-map="refLinesByGroup" :param-defs="projectParamDefs"
              :nograde="project?.nograde ?? '0'" />
            <div v-else class="ptd-empty">
              左侧选中分组后在此测试{{ project?.nograde === '0' ? '；项目级等次定档请选中根组（总分）后点「运算定档」' : '' }}
            </div>
          </div>
        </div>
      </div>
    </div>

    <!--未保存修改：面板是显式保存，关闭即丢弃（蓝本 flowdesign before-close）-->
    <el-dialog v-model="confirmVisible" title="有未保存的修改" width="430px" append-to-body
      :close-on-click-modal="false">
      <p class="confirm-text">当前分组属性有未保存修改，关闭抽屉将丢弃这些修改。</p>
      <template #footer>
        <el-button type="primary" @click="closeDirectly">直接关闭</el-button>
        <el-button plain @click="confirmVisible = false">继续编辑</el-button>
      </template>
    </el-dialog>

    <!--建组/重命名小窗、移动目标树小窗、单元新建/编辑弹窗（destroy-on-close 时随抽屉销毁）-->
    <Perfgroup_form_win ref="groupFormRef" @saved="onStructureSaved" />
    <Perfgroup_move_win ref="moveWinRef" @saved="onStructureSaved" />
    <Perfeunit_edit_win ref="unitEditRef" @saved="onUnitSaved" />
    <Perfrefproject_edit_win ref="refEditRef" @saved="onRefSaved" />
    <!--R34 规则三窗：等次/周期本地编辑保存后轻刷项目头；结果规则即时落库无 saved 事件-->
    <Perfgrade_rule_win ref="gradeWinRef" @saved="refreshProject" />
    <Perfcycle_rule_win ref="cycleWinRef" @saved="refreshProject" />
    <Perfrater_group_win ref="raterGroupWinRef" @saved="refreshProject" />
    <Perfrrule_win ref="rruleWinRef" :project-id="projectId" :nograde="project?.nograde ?? '0'"
      :grades="projectGrades" @saved="refreshProject" />
    <!--F4：挂接选择大抽屉（单选直配/多选批量挂）+ 配置抽屉-->
    <Perfgitem_choose_win ref="gitemChooseRef" :existingIndids="selectedGroupExistingIndids"
      @pick="onGitemPick" @attached="onGitemAttached" />
    <Perfgitem_edit_win ref="gitemEditRef" @saved="onGitemSaved" @indChanged="onIndChanged" />
    <!--评价表预览（指标项卡「预览」：整组挂接按行式原型被动渲染）-->
    <Perfgroup_preview_win ref="groupPreviewRef" />
    <!--F4a：设计器内直接创建指标（perfIndicator.add 权限显隐；建完自动挂接当前组并开配置抽屉）-->
    <Perfindicator_form_data ref="indFormRef" @saved="onIndicatorSaved" />
    <!--F5 引用参数编辑窗（对齐引用项目窗；选当前项目=本人历史周期）-->
    <PerfParamEditWin ref="paramEditRef"
      :project-options="paramProjectOptions"
      :current-project="currentParamProject"
      @ok="onParamOk" />
    <!--F6-1 发布前校验报告（错误/提醒+定位）-->
    <PerfValidateWin ref="validateWinRef" @locate="locateFinding" @rerun="runValidate()" />
  </el-drawer>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//方案设计器（P2-F2）：95% 无头大抽屉。左组树即时 CRUD（根组锁形）+右属性面板显式保存。
//组节点 node-key 加 g: 前缀（树只放分组；挂接不上树，i: 前缀留给 F5 变量树再议）；
//结构变更重拉 /design 保展开/选中，单元/引用行/挂接增删改走局部刷新（不重拉 /design）。
import { computed, nextTick, reactive, ref, watch } from 'vue';
import {
  Lock, Aim, Hide, Link, InfoFilled, Clock,
} from '@element-plus/icons-vue';
import { ElMessageBox, ElNotification } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import type { DataResponse } from '@/types/commons/DataResponse';
import {
  GROUP_TYPE_NAME, isEvalLikeGroup, isSharedGroup,
  formatUnitAggr, formatUnitRef, formatWindjson, parseRatablejson,
  REF_INST_AGGR_NAME, REF_MISSING_NAME, AGGR_FUNC_NAME, fetchWindowWarnings,
  type DesignData, type GitemNode, type GitemValueView, type GroupNode, type ParamDecl,
  type ProjectRow,
  type ScopeChainItem,
  type RefProjectRow, type UnitNode, type ValidateLoc, type ValidateReport,
  type GradeEnvelope, type GradeItem, type ProjectDetail,
} from '../utils/perfproject';
import { collectParamKeys, computeNonScorableChildKeys, validateParams } from '../utils/perfformula';
import PerfFormulaEditor from '../designer/perf_formula_editor.vue';
import PerfParamEditWin from '../designer/perf_param_edit_win.vue';
import Perfgroup_form_win from '../designer/perfgroup_form_win.vue';
import Perfgroup_move_win from '../designer/perfgroup_move_win.vue';
import Perfeunit_edit_win from '../designer/perfeunit_edit_win.vue';
import Perfrefproject_edit_win from '../designer/perfrefproject_edit_win.vue';
import Perfgitem_choose_win from '../designer/perfgitem_choose_win.vue';
import Perfgitem_edit_win, { type GitemPickRow } from '../designer/perfgitem_edit_win.vue';
import Perfgroup_preview_win from '../designer/perfgroup_preview_win.vue';
import PerfTestCard from '../designer/perf_test_card.vue';
import PerfValidateWin from '../designer/perf_validate_win.vue';
import Perfgrade_rule_win from '../designer/perfgrade_rule_win.vue';
import Perfcycle_rule_win from '../designer/perfcycle_rule_win.vue';
import Perfrrule_win from '../designer/perfrrule_win.vue';
import Perfrater_group_win from '../designer/perfrater_group_win.vue';
import Perfindicator_form_data from '../../perfindicator/components/perfindicator_form_data.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';

/**组树节点（树只放分组；评分单元不上树，归评价组面板列表+弹窗）*/
interface GroupTreeNode extends GroupNode {
  nodeKey: string;
  children: GroupTreeNode[];
  isRoot: boolean;
}
/**只读联动下拉选项（同项目他单元）*/
interface ShowUnitOption { value: string; label: string }

const emit = defineEmits<{ (e: 'closed'): void }>();
const { hasPerm } = usePermission();

const isOpen = ref(false);
const projectId = ref('');
const loadingFlag = ref(false);
const savingFlag = ref(false);
const loadError = ref('');
const project = ref<DesignData['project'] | null>(null);
const groups = ref<GroupNode[]>([]);
const units = ref<UnitNode[]>([]);
const refs = ref<RefProjectRow[]>([]);
/**挂接指标行（/design 快照；增删改后按组局部刷新替换）*/
const gitems = ref<GitemNode[]>([]);
/**指标信息快照（indid→标识/名称/值定义）：局部刷新 /query 行不带合并字段，卡片渲染靠它补齐*/
const indicatorMap = ref(new Map<string,
  { indkey: string; indname: string; values: GitemValueView[] }>());
const treeData = ref<GroupTreeNode[]>([]);
const treeRef = ref();
const bodyRef = ref<HTMLElement>();
const groupFormRef = ref<InstanceType<typeof Perfgroup_form_win>>();
const moveWinRef = ref<InstanceType<typeof Perfgroup_move_win>>();
const unitEditRef = ref<InstanceType<typeof Perfeunit_edit_win>>();
const refEditRef = ref<InstanceType<typeof Perfrefproject_edit_win>>();
const gitemChooseRef = ref<InstanceType<typeof Perfgitem_choose_win>>();
const gitemEditRef = ref<InstanceType<typeof Perfgitem_edit_win>>();
const groupPreviewRef = ref<InstanceType<typeof Perfgroup_preview_win>>();
const validateWinRef = ref<InstanceType<typeof PerfValidateWin>>();
/**R34 三窗：等次规则/结果规则/周期定义（头部直改直测）*/
const gradeWinRef = ref<InstanceType<typeof Perfgrade_rule_win>>();
const rruleWinRef = ref<InstanceType<typeof Perfrrule_win>>();
const cycleWinRef = ref<InstanceType<typeof Perfcycle_rule_win>>();
const raterGroupWinRef = ref<InstanceType<typeof Perfrater_group_win>>();
/**校验中（F6-1）*/
const validatingFlag = ref(false);
const indFormRef = ref<InstanceType<typeof Perfindicator_form_data>>();

const selected = ref<GroupTreeNode | null>(null);
const expandedKeys = ref<string[]>([]);
/**树重挂载 key（结构重拉后 default-expanded-keys 才稳定生效）*/
const treeReloadKey = ref(0);
const confirmVisible = ref(false);
const panel = reactive({ name: '', weight: null as number | null, maxscore: null as number | null,
  minscore: 0 as number | null,
  initscore: 0 as number | null,
  //R43：跨级加减分累计上限（空=不限；后端 CAPPLUS/CAPMINUS F3 已备，输入位本批补齐）
  capplus: null as number | null, capminus: null as number | null,
  childaggr: 'weighted_sum',
  refgroups: [] as string[],
  //F5：CHILD 公式；FORMULAITEM 已于 P4-F0 下沉到评分单元
  formula: '',
  params: [] as ParamDecl[] });
/**脏数据分区跟踪：基本信息区 / 评价人单元区（childaggr 单元汇总）/ 只读引用（高级设置）/
 * 引用组引用汇总区（childaggr+formula，随引用项目卡按钮）各自独立保存*/
const dirtyBasic = ref(false);
const dirtyEval = ref(false);
const dirtyRef = ref(false);
/**只读引用独立脏标记（2026-11-07 从评价人单元卡拆入高级设置）*/
const dirtyRefGroups = ref(false);
/**F7 共评组“指标项汇总到组”（ITEM 域 childaggr/formula）独立脏标记*/
const dirtySharedItem = ref(false);
const dirty = computed(() => dirtyBasic.value || dirtyEval.value || dirtyRef.value
  || dirtyRefGroups.value || dirtySharedItem.value);
/**高级设置折叠态（默认收起；引用参数首次添加时自动展开，手动开合不持久化）。
 * capOpen 仅聚合/根组面板的独立跨级卡使用，评价组面板已并入高级设置*/
const advOpen = ref(false);
const capOpen = ref(false);
/**基本信息折叠态（2026-11-19 真机走查：默认收起简化界面；切组重置，与高级设置同纪律，不持久化）*/
const basicOpen = ref(false);
/**下级汇总方式中文名（与聚合组卡内 el-select 选项同源）*/
const CHILDAGGR_TEXT: Record<string, string> = {
  weighted_sum: '加权和',
  avg: '平均',
  sum: '累加',
  formula: '公式',
};
/**基本信息标题摘要：非根显权重（未配如实标）、聚合组显汇总方式，分值边界只在非默认/已配时出现*/
const basicSummary = computed(() => {
  const parts: string[] = [];
  if (!isRoot.value) {
    parts.push(panel.weight == null ? '权重未配' : `权重${panel.weight}%`);
  }
  if (selectedGroup.value?.grouptype === '1') {
    parts.push(CHILDAGGR_TEXT[panel.childaggr] ?? panel.childaggr);
  }
  if (panel.maxscore != null) { parts.push(`上限${panel.maxscore}`); }
  if (panel.minscore != null && panel.minscore !== 0) { parts.push(`下限${panel.minscore}`); }
  if (panel.initscore != null && panel.initscore !== 0) { parts.push(`起始${panel.initscore}`); }
  return parts.join(' · ');
});
/**跨级加分限制是否已配置（折叠态标题徽标，区分"不限"与"已配"）*/
const hasCapLimit = computed(() => panel.capplus != null || panel.capminus != null);
/**高级设置标题摘要：只读引用/引用参数/加分上限的配置概况，无配置返回空串*/
const advSummary = computed(() => {
  const parts: string[] = [];
  if (panel.refgroups.length > 0) { parts.push(`引用${panel.refgroups.length}组`); }
  if (panel.params.length > 0) { parts.push(`参数${panel.params.length}`); }
  if (hasCapLimit.value) { parts.push('加分上限'); }
  return parts.join(' · ');
});

/**只读引用候选：本项目其他分组（排除自身；评价组面板用）*/
const refGroupOptions = computed(() => groups.value
  .filter((g) => g.id !== selectedGroup.value?.id));

/*-------------------------------- F5：组公式/外部参数 --------------------------------*/
/**公式编辑器 refs（两处：评价组单元汇总 CHILD / 聚合根组汇总 CHILD；
 * 指标汇总 ITEM 自 P4-F0 起在评分单元窗 perf_eunit_edit_win 内）*/
const evalFormulaRef = ref<InstanceType<typeof PerfFormulaEditor>>();
const aggFormulaRef = ref<InstanceType<typeof PerfFormulaEditor>>();
/**F7 共评组指标项汇总到组（ITEM 域）公式编辑器*/
const sharedItemFormulaRef = ref<InstanceType<typeof PerfFormulaEditor>>();

/**直接子组（聚合/根组 CHILD 公式变量）*/
/**直接子组（聚合/根组 CHILD 公式变量）；引用组（GROUPTYPE=3）的"直接下级"=引用行——
 * 映射为伪 GroupNode（grpkey=被引项目 PROKEY=公式坐标锚，name=项目名；2026-10-29 拍板方案 A），
 * 编辑器变量树与校验器零改动复用 CHILD 通道 */
const childGroupsOfSelected = computed<GroupNode[]>(() => {
  const g = selectedGroup.value;
  if (!g) { return []; }
  if (g.grouptype === '3') {
    return refsOfGroup(g.id).map((r) => {
      const p = projectMap.value.get(r.refprojectid);
      const proj = p ?? null;
      //被引项目不在启用清单（停用）时回退显示 ID——伪 key 可点插但后端按真实 PROKEY 校验必拒，
      //名称标注停用提醒（审查 L6：不静默产出必拒坐标的误导展示）
      const prokey = proj?.prokey ?? `prokey_${r.refprojectid}`;
      const fallbackName = proj?.name ?? r.refprojectid;
      return {
        id: r.id, projectid: g.projectid, parentid: g.id, treecode: '',
        sortcode: r.sortcode, grpkey: prokey,
        name: proj ? fallbackName : `${fallbackName}（项目已停用）`,
        grouptype: '3', weight: r.weight, maxscore: null, minscore: 0,
        capplus: null, capminus: null, initscore: null,
        formula: null, childaggr: 'weighted_sum',
        refgroups: null, paramjson: null,
      } as GroupNode;
    });
  }
  return groups.value.filter((x) => x.parentid === g.id);
});
/**选中组的纯收集子组 grpkey 集（结构上永不出分；公式编辑器灰化禁插+保存校验，与后端 E5 同口径）*/
const nonScorableKeysOfSelected = computed<Set<string>>(() => !selectedGroup.value
  ? new Set<string>()
  : computeNonScorableChildKeys(selectedGroup.value, groups.value, gitems.value));
/**本组挂接（ITEM 公式变量）*/
const gitemsOfSelected = computed<GitemNode[]>(() => !selectedGroup.value ? []
  : gitemsOfGroup(selectedGroup.value.id));
/**本组单元（CHILD 评价组/ITEM 公式变量）*/
const unitsOfSelected = computed<UnitNode[]>(() => !selectedGroup.value ? []
  : unitsOfGroup(selectedGroup.value.id));
/**项目参数声明 key 集（全项目评价组 PARAMJSON；本组取面板编辑态，其他组取持久态）*/
const projectParamKeys = computed<Set<string>>(() => {
  const others = groups.value
    .filter((g) => g.grouptype === '2' && g.id !== selectedGroup.value?.id)
    .map((g) => g.paramjson ?? '');
  const keys = collectParamKeys(others);
  panel.params.forEach((p) => keys.add(p.key));
  return keys;
});
/**F6a 测试卡·项目级参数声明汇总（参数值编辑窗用；key=被引项目 PROKEY，name=项目名）*/
const projectParamDefs = computed(() => {
  const out = new Map<string, { key: string; name: string; instaggr: string; missingpolicy: string }>();
  const push = (d: ParamDecl) => {
    if (!d?.key || out.has(d.key)) { return; }
    const proj = projectMap.value.get(d.refprojectid);
    out.set(d.key, {
      key: d.key,
      name: proj?.name || d.prokey || d.key,
      instaggr: d.instaggr || 'avg',
      missingpolicy: d.missingpolicy || 'zero',
    });
  };
  for (const g of groups.value) {
    if (!isEvalLikeGroup(g.grouptype) || !g.paramjson) { continue; }
    try { (JSON.parse(g.paramjson) as ParamDecl[]).forEach(push); } catch { /*坏串忽略*/ }
  }
  panel.params.forEach(push);
  return [...out.values()];
});
/**F6a/R38 测试卡·引用行按组解析（refprojectid→prokey/项目名解析；聚合组 tab 模式要全子树引用组）*/
const refLinesByGroup = computed<Record<string, { prokey: string; name: string; instaggr: string }[]>>(() => {
  const map: Record<string, { prokey: string; name: string; instaggr: string }[]> = {};
  for (const r of refs.value) {
    const proj = projectMap.value.get(r.refprojectid);
    (map[r.groupid] ||= []).push({
      prokey: proj?.prokey || r.refprojectid,
      name: proj?.name || r.refprojectid,
      instaggr: r.instaggr || 'avg',
    });
  }
  return map;
});
/**childaggr 管 formula，切回枚举清空（指标→票的 ITEM 公式 P4-F0 起在评分单元窗配置）*/
const onChildAggrChange = (v: string) => {
  panel.childaggr = v;
  if (v !== 'formula') { panel.formula = ''; }
};
/*---- 引用参数（对齐引用组交互；key 自动=项目 PROKEY，随基本信息卡保存） ----*/
const paramEditRef = ref<InstanceType<typeof PerfParamEditWin>>();
/**弹窗项目下拉：已加载的启用项目 + 当前项目（置顶历史语义由弹窗处理）*/
const paramProjectOptions = computed(() => {
  const list = Array.from(projectMap.value.entries()).map(([id, p]) => ({
    id, name: p.name, prokey: p.prokey, cycletype: p.cycletype,
  }));
  if (project.value) {
    list.unshift({
      id: project.value.id, name: project.value.name,
      prokey: project.value.prokey, cycletype: project.value.cycletype,
    });
  }
  return list.filter((o, i, arr) => arr.findIndex((x) => x.id === o.id) === i);
});
/**当前项目选项（弹窗置顶项）*/
const currentParamProject = computed(() =>
  paramProjectOptions.value.find((o) => o.id === projectId.value) ?? null);
const paramProjectName = (refProjectId: string): string => {
  if (refProjectId === projectId.value) { return project.value?.name ?? '本项目'; }
  return projectMap.value.get(refProjectId)?.name ?? refProjectId;
};
/**公式变量显示文本 {param.xxx}*/
const paramVarText = (prokey: string): string => `{param.${prokey}}`;
const addParam = () => paramEditRef.value?.openAdd();
const editParam = (idx: number) =>
  paramEditRef.value?.openEdit(idx, panel.params[idx]);
/**引用参数=即时保存域（同指标项：增删改直接落库，不挂基本信息保存按钮）*/
const paramSaving = ref(false);
const removeParam = (idx: number) => {
  const p = panel.params[idx];
  ElMessageBox.confirm(`确认删除引用参数「${paramProjectName(p.refprojectid)}」（${paramVarText(p.prokey)}）？`,
    '删除引用参数', { type: 'warning', confirmButtonText: '删除' })
    .then(() => {
      const next = panel.params.filter((_, i) => i !== idx);
      persistParams(next);
    })
    .catch(() => undefined);
};
/**引用参数弹窗回调（新建/编辑同一出口）：改本地行→即时 PUT 持久化*/
const onParamOk = (payload: {
  refprojectid: string; instaggr: string; missingpolicy: string; prokey: string; key: string;
}, mode: string, index: number | null) => {
  const row: ParamDecl = {
    key: payload.key, prokey: payload.prokey, refprojectid: payload.refprojectid,
    instaggr: payload.instaggr, missingpolicy: payload.missingpolicy,
  };
  const next = [...panel.params];
  if (mode === 'edit' && index != null) {
    next.splice(index, 1, row);
  } else {
    next.push(row);
  }
  persistParams(next);
};

/**参数即时持久化：持久态字段垫底（后端动态更新，空名/缺字段会报错或误清），仅 paramjson 为新值*/
const persistParams = async (next: ParamDecl[]): Promise<void> => {
  const node = selectedGroup.value;
  if (!node) { return; }
  const otherKeys = collectParamKeys(groups.value
    .filter((g) => g.grouptype === '2' && g.id !== node.id)
    .map((g) => g.paramjson ?? ''));
  const paramErr = validateParams(next, otherKeys);
  if (paramErr) { notice.byError(paramErr); return; }
  const paramjson = next.length > 0 ? JSON.stringify(next) : '';
  paramSaving.value = true;
  try {
    await farm2Request.submit('api/perfgroup/' + node.id, RequestTypeEnum.put, undefined, {
      name: node.name,
      weight: isRoot.value ? null : node.weight,
      maxscore: node.maxscore ?? null,
      minscore: node.minscore ?? 0,
      capplus: node.capplus ?? null,
      capminus: node.capminus ?? null,
      initscore: node.initscore ?? 0,
      childaggr: node.childaggr ?? 'weighted_sum',
      refgroups: node.refgroups ?? '',
      formula: node.formula ?? '',
      paramjson,
    });
    //成功：本地行替换+源对象回写（参数不进脏标记，无需闸门）
    panel.params = next;
    const g = groups.value.find((x) => x.id === node.id);
    if (g) { g.paramjson = paramjson || null; }
    if (selected.value) { selected.value.paramjson = paramjson || null; }
    if (next.length > 0) { advOpen.value = true; }//首次添加自动展开高级设置
    notice.bySuccess('引用参数已保存');
  } catch (msg) {
    //失败回滚到持久态（后端 M2 拦截/归一错误等），界面不留假成功
    loadPanelParams(node);
    notice.byError((msg as Error).message);
  } finally {
    paramSaving.value = false;
  }
};

const selectedGroup = computed(() => selected.value);
/**F6a/R21 测试抽屉（贴右把手、无遮罩、与设计同屏）；默认收起，不做跨会话记忆
 *（抽屉是"当前组的测试任务"，每次打开设计器都应是干净收起态）*/
const testDrawerOpen = ref(false);
const toggleTestDrawer = () => {
  testDrawerOpen.value = !testDrawerOpen.value;
};
/**R21 追加：切换组=自动收起（抽屉只测当前组；初始默认选中不算切换，不打扰存储的开合偏好）*/
watch(() => selectedGroup.value?.id, (_id, old) => {
  if (old !== undefined && testDrawerOpen.value) {
    testDrawerOpen.value = false;
  }
});
//根组判定按 parentid（重拉恢复选中时对象可能不带树节点派生字段）
const isRoot = computed(() => selected.value?.parentid === 'NONE');
/**当前选中组是否共评组（F7：卡片细节显隐/文案切换用）*/
const isSharedSelected = computed(() => isSharedGroup(selected.value?.grouptype));

const badgeClass = (data: GroupTreeNode) => ({
  'badge-root': data.isRoot,
  'badge-agg': !data.isRoot && data.grouptype === '1',
  'badge-eval': data.grouptype === '2',
  'badge-shared': data.grouptype === '4',
  'badge-ref': data.grouptype === '3',
});

/**左树徽标类型单字（2026-12：图标徽标→单字徽标，根/聚/环/引/共；全名靠徽标悬停 title）*/
const GROUP_TYPE_SHORT: Record<string, string> = { '1': '聚', '2': '环', '3': '引', '4': '共' };
const groupTypeShort = (data: GroupTreeNode): string =>
  data.isRoot ? '根' : (GROUP_TYPE_SHORT[data.grouptype] ?? '');

/**角标计数：聚合组显子组数，评价组显单元数+指标数，引用组显引用行数（按 units/refs/gitems 统计）*/
const aggChildCount = (data: GroupTreeNode) => data.children.length;
const unitChildCount = (data: GroupTreeNode) => unitsOfGroup(data.id).length;
const refChildCount = (data: GroupTreeNode) => refsOfGroup(data.id).length;
const gitemChildCount = (data: GroupTreeNode) => gitemsOfGroup(data.id).length;
const unitsOfGroup = (groupId: string) => units.value
  .filter((u) => u.groupid === groupId).sort((a, b) => a.sortcode - b.sortcode);
const refsOfGroup = (groupId: string) => refs.value
  .filter((r) => r.groupid === groupId).sort((a, b) => a.sortcode - b.sortcode);
const gitemsOfGroup = (groupId: string) => gitems.value
  .filter((g) => g.groupid === groupId).sort((a, b) => a.sortcode - b.sortcode);
/**权重合计（null 按 0，2 位小数防浮点尾巴）：weighted_sum 时满 100 绿不满红的 chip 数据源*/
const gitemWeightTotal = computed(() => !selectedGroup.value ? 0
  : Math.round(gitemsOfGroup(selectedGroup.value.id)
    .reduce((sum, g) => sum + (g.weight ?? 0), 0) * 100) / 100);
/**P4-F0：票内汇总下沉单元后，组内只要有单元按权重合计，权重合计 chip 就有意义*/
const groupHasWeightedItem = (groupId: string) =>
  unitsOfGroup(groupId).some((u) => (u.itemagg || 'weighted_sum') === 'weighted_sum');
/**选择抽屉置灰依据：本组已挂接指标 ID*/
const selectedGroupExistingIndids = computed(() => !selectedGroup.value ? [] as string[]
  : gitemsOfGroup(selectedGroup.value.id).map((g) => g.indid));

/*-------------------------------- 开关 --------------------------------*/
const openWin = (open: boolean, row: Pick<ProjectRow, 'ID' | 'NAME'>) => {
  isOpen.value = open;
  if (open) {
    //R43 修跨项目串扰：切项目立即清选中组（否则新设计加载前测试卡会拿新套+旧组请求，
    //后端报"分组不属于该测试数据套所在项目"），右侧回到"选择分组"空态
    if (projectId.value !== row.ID) {
      selected.value = null;
    }
    projectId.value = row.ID;
  }
};
watch(isOpen, (open) => {
  if (open) {
    loadDesign();
  }
});
const onClosed = () => emit('closed');

/*-------------------------------- R34 规则三窗联动 --------------------------------*/
/**已落库等次清单（结果规则窗选项源；等次窗未保存的修改不混入）*/
const projectGrades = computed<GradeItem[]>(() => {
  if (!project.value || project.value.nograde === '1' || !project.value.gradejson) { return []; }
  try {
    const env = JSON.parse(project.value.gradejson) as GradeEnvelope;
    return env.grades || [];
  } catch {
    return [];
  }
});
/**等次/周期窗保存后轻刷项目头与信封（不定档标签、结果规则窗选项随动）；
 * 测试与校验不做缓存，用户重跑即取新值*/
const refreshProject = async () => {
  try {
    const resp = await farm2Request.submit('api/perfproject/' + projectId.value,
      RequestTypeEnum.get, undefined) as DataResponse;
    if (project.value) { Object.assign(project.value, resp.data as ProjectDetail); }
  } catch {
    //头部展示非关键路径，失败不打断设计页
  }
};

/*-------------------------------- 数据加载/组树 --------------------------------*/
const buildTree = (list: GroupNode[]): GroupTreeNode[] => {
  const map = new Map<string, GroupTreeNode>();
  const nodes: GroupTreeNode[] = list.map((g) => ({
    ...g, kind: 'group' as const, nodeKey: 'g:' + g.id, children: [],
    isRoot: g.parentid === 'NONE',
  }));
  const roots: GroupTreeNode[] = [];
  nodes.forEach((n) => map.set(n.id, n));
  nodes.forEach((n) => {
    if (n.parentid === 'NONE' || !map.has(n.parentid)) {
      roots.push(n);
    } else {
      map.get(n.parentid)!.children.push(n);
    }
  });
  const sortRec = (arr: GroupTreeNode[]) => {
    arr.sort((a, b) => a.sortcode - b.sortcode);
    arr.forEach((n) => sortRec(n.children));
  };
  sortRec(roots);
  return roots;
};

const collectExpanded = (): string[] => {
  const keys: string[] = [];
  const walk = (nodes: GroupTreeNode[]) => nodes.forEach((n) => {
    if (n.children.length > 0) {
      keys.push(n.nodeKey);
      walk(n.children);
    }
  });
  walk(treeData.value);
  return keys;
};

const loadDesign = async (preserveView?: { selectedId?: string }) => {
  loadingFlag.value = true;
  loadError.value = '';
  try {
    const resp = await farm2Request.submit('api/perfproject/' + projectId.value + '/design',
      RequestTypeEnum.get, undefined) as DataResponse;
    const d = resp.data as DesignData;
    project.value = d.project;
    if (projectMap.value.size === 0) { loadProjectMap(); }
    groups.value = d.groups || [];
    units.value = d.units || [];
    refs.value = d.refs || [];
    gitems.value = d.gitems || [];
    //指标信息快照：/perfgitem/query 局部刷新行不带合并字段，靠本表给卡片补 indkey/indname/values
    const map = new Map<string, { indkey: string; indname: string; values: GitemValueView[] }>();
    for (const g of gitems.value) {
      if (!map.has(g.indid)) { map.set(g.indid, { indkey: g.indkey, indname: g.indname, values: g.values }); }
    }
    indicatorMap.value = map;
    treeData.value = buildTree(groups.value);
    expandedKeys.value = collectExpanded();
    treeReloadKey.value++;
    //优先保留当前选中组；首次加载默认选中根组（总分），右侧直接展示根组表单
    const rootId = groups.value.find((g) => g.parentid === 'NONE')?.id;
    const keepId = preserveView?.selectedId ?? selected.value?.id ?? rootId;
    selected.value = null;
    await nextTick();
    if (keepId) {
      const found = groups.value.find((g) => g.id === keepId);
      if (found) {
        selectGroupNode(found, false);
        treeRef.value?.setCurrentKey('g:' + keepId);
      }
    }
  } catch (e) {
    loadError.value = (e as Error).message || '方案加载失败';
  } finally {
    loadingFlag.value = false;
  }
};

/*-------------------------------- 选择/脏数据 --------------------------------*/
/**回填闸门：选中/重置/保存后重拉时程序赋值不得标脏，只有用户编辑才算未保存*/
let fillingPanel = false;
/**参数声明持久态→面板行（fillPanel 与 resetPanel 共用）*/
const loadPanelParams = (node: Pick<GroupNode, 'paramjson'>) => {
  try {
    panel.params = node.paramjson
      ? (JSON.parse(node.paramjson) as ParamDecl[]).map((p) => ({
          key: p.prokey, prokey: p.prokey, refprojectid: p.refprojectid,
          instaggr: p.instaggr || 'avg', missingpolicy: p.missingpolicy || 'skip',
        }))
      : [];
  } catch { panel.params = []; }
};
const fillPanel = (node: GroupTreeNode) => {
  fillingPanel = true;
  panel.name = node.name;
  panel.weight = node.weight;
  panel.maxscore = node.maxscore;
  panel.minscore = node.minscore ?? 0;
  panel.initscore = node.initscore ?? 0;
  panel.capplus = node.capplus ?? null;
  panel.capminus = node.capminus ?? null;
  panel.childaggr = node.childaggr || 'weighted_sum';
  //F2c-1：评价窗口已下沉到评价人单元（单元编辑窗配置），组面板仅保留只读引用
  try { panel.refgroups = node.refgroups ? JSON.parse(node.refgroups) as string[] : []; }
  catch { panel.refgroups = []; }
  panel.formula = node.formula ?? '';
  loadPanelParams(node);
  dirtyBasic.value = false;
  dirtyEval.value = false;
  dirtyRef.value = false;
  dirtyRefGroups.value = false;
  dirtySharedItem.value = false;
  //高级设置切组默认收起（配置概况看标题徽标）；聚合组独立跨级卡仍按有无数据给初态
  advOpen.value = false;
  //基本信息默认态按组型（2026-11-19 真机拍板）：环评/共评叶组收起简化界面，聚合/根/引用组展开
  basicOpen.value = !isEvalLikeGroup(node.grouptype);
  capOpen.value = panel.capplus != null || panel.capminus != null;
  //watch 在 nextTick 前触发，闸门保持到本轮赋值全部派发完
  nextTick(() => { fillingPanel = false; });
};
const selectGroupNode = (node: GroupNode, setKey: boolean) => {
  //树节点是 loadDesign 时的浅拷贝快照（buildTree spread），局部保存（指标汇总/单元汇总/引用汇总）
  //只回写 groups 源对象不重建树——按 id 回源取最新回填，防切组回显旧公式（2026-10-29 真机 bug）
  const src = groups.value.find((g) => g.id === node.id) ?? node;
  selected.value = { ...src, nodeKey: 'g:' + src.id,
    children: [], isRoot: src.parentid === 'NONE' };
  fillPanel(selected.value);
  if (setKey) { treeRef.value?.setCurrentKey('g:' + node.id); }
};
/**树节点点击：树只有组*/
const onNodeClick = (node: GroupTreeNode) => {
  if (selected.value?.id === node.id) { return; }
  if (dirty.value) {
    ElMessageBox.confirm('当前分组有未保存修改，切换将丢弃，确认？', '未保存', { type: 'warning' })
      .then(() => selectGroupNode(node, true))
      .catch(() => treeRef.value?.setCurrentKey(
        selected.value ? 'g:' + selected.value.id : ''));
    return;
  }
  selectGroupNode(node, true);
};

/*-------------------------------- F6-1：发布前校验 --------------------------------*/
/**跑全项目校验并开报告窗（P2 期只报告不阻断）*/
const runValidate = async () => {
  if (!projectId.value) { return; }
  validatingFlag.value = true;
  try {
    const resp = await farm2Request.submit('api/perfproject/' + projectId.value + '/validate',
      RequestTypeEnum.post, undefined) as DataResponse;
    validateWinRef.value?.open(resp.data as ValidateReport);
  } catch (e) {
    notice.byError((e as Error).message || '校验失败');
  } finally {
    validatingFlag.value = false;
  }
};

/*-------------------------------- 发布（PUB-1~PUB-10）--------------------------------*/
const publishingFlag = ref(false);
/**发布：服务端强制校验 error=0 才置已发布；失败自动开校验报告窗，定位修正后再发*/
const doPublish = async () => {
  if (!projectId.value) { return; }
  publishingFlag.value = true;
  try {
    await farm2Request.submit('api/perfproject/' + projectId.value + '/publish',
      RequestTypeEnum.post, undefined);
    notice.bySuccess('方案校验通过，项目已发布');
    //刷新头部状态签（各结构写口本就以 loadDesign 收尾，发布态随之鲜活）
    await loadDesign();
  } catch (e) {
    notice.byError((e as Error).message || '发布失败');
    //有错时自动拉完整报告开窗，省掉用户再点一次"校验"
    runValidate();
  } finally {
    publishingFlag.value = false;
  }
};

/**报告条「定位」：脏改先确认（取消则保留报告窗）→关报告→展开选组→滚到卡片闪烁*/
const locateFinding = async (loc: ValidateLoc) => {
  //project 级配置（等次/适用岗位等）编辑入口在项目列表，设计器抽屉内无落点（L2）
  if (loc.type === 'project' || !loc.groupId) {
    notice.byInfo('该项属于项目级配置（等次/适用岗位等），请到「考核项目」列表的编辑中修改');
    return;
  }
  const group = groups.value.find((g) => g.id === loc.groupId);
  if (!group) {
    notice.byInfo('所属分组已不存在，无法定位');
    return;
  }
  //L4：先确认脏改再关报告窗，取消时报告仍在
  if (selected.value?.id !== group.id && dirty.value) {
    try {
      await ElMessageBox.confirm('当前分组有未保存修改，切换将丢弃，确认？', '未保存', { type: 'warning' });
    } catch {
      return;
    }
  }
  validateWinRef.value?.close();
  expandToGroup(group);
  if (selected.value?.id !== group.id) {
    selectGroupNode(group, true);
  }
  await nextTick();
  if (loc.type === 'group') {
    return; //选中组即定位完成
  }
  const anchor = document.getElementById('loc-' + loc.type + '-' + loc.id);
  if (anchor) {
    anchor.scrollIntoView({ behavior: 'smooth', block: 'center' });
    anchor.classList.add('loc-flash');
    window.setTimeout(() => anchor.classList.remove('loc-flash'), 2200);
  } else {
    //N5：卡片未渲染（挂接挂在非评价组等脏数据场景）要给反馈而非静默
    notice.byInfo('目标卡片当前不可定位，请在分组「' + group.name + '」内查看');
  }
};

/**沿 PARENTID 展开树节点（el-tree 内部 store nodesMap）；guard.add 判环，防脏数据父环死循环（M2）*/
const expandToGroup = (group: GroupNode) => {
  let pid: string | null = group.parentid;
  const guard = new Set<string>();
  while (pid && pid !== 'NONE' && guard.size < 50) {
    if (!guard.add(pid)) { break; } //父链成环即退出（与后端 50 层 guard 同构）
    const node = treeRef.value?.store?.nodesMap?.['g:' + pid];
    if (node) { node.expanded = true; }
    const p = groups.value.find((g) => g.id === pid);
    if (!p) { break; }
    pid = p.parentid;
  }
};

/*-------------------------------- 结构操作（组；R35 起入口=卡片⋯菜单，直接传目标组）--------------------------------*/
const addAgg = (node: GroupTreeNode) =>
  groupFormRef.value?.openAdd(node, '1', groups.value.map((g) => g.grpkey));
const addEval = (node: GroupTreeNode) =>
  groupFormRef.value?.openAdd(node, '2', groups.value.map((g) => g.grpkey));
const addRef = (node: GroupTreeNode) =>
  groupFormRef.value?.openAdd(node, '3', groups.value.map((g) => g.grpkey));
/**F7 共评组（GROUPTYPE=4）：全组共填一张当前表，挂聚合组下 */
const addShared = (node: GroupTreeNode) =>
  groupFormRef.value?.openAdd(node, '4', groups.value.map((g) => g.grpkey));
const openRename = (node: GroupTreeNode) => groupFormRef.value?.openRename(node);
const openMove = (node: GroupTreeNode) => moveWinRef.value?.openWin(groups.value, node);
const onStructureSaved = () => loadDesign({ selectedId: selected.value?.id });

const removeGroup = (node: GroupTreeNode) => {
  if (node.isRoot) { return; }
  //叶子组级联删除（2026-11-03 拍板）：环评/共评组随删单元+挂接，引用组随删引用行；聚合组有子组仍被后端拒绝
  let message = `删除分组「${node.name}」？`;
  if (isEvalLikeGroup(node.grouptype)) {
    const unitCount = units.value.filter((u) => u.groupid === node.id).length;
    const gitemCount = gitems.value.filter((g) => g.groupid === node.id).length;
    const parts: string[] = [];
    if (unitCount > 0) { parts.push(`${unitCount} 个评价人单元`); }
    if (gitemCount > 0) { parts.push(`${gitemCount} 个指标挂接`); }
    message += parts.length > 0
      ? `将同时物理删除其下${parts.join('、')}，不可恢复`
      : '删除后不可恢复';
  } else if (node.grouptype === '3') {
    const refCount = refs.value.filter((r) => r.groupid === node.id).length;
    message += refCount > 0
      ? `将同时物理删除其下 ${refCount} 个引用项目行，不可恢复`
      : '删除后不可恢复';
  }
  ElMessageBox.confirm(message, '确认',
    { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => farm2Request.submit('api/perfgroup/' + node.id, RequestTypeEnum.delete))
    .then(() => {
      notice.bySuccess('已删除');
      if (selected.value?.id === node.id) { selected.value = null; }
      loadDesign();
    })
    .catch((msg: unknown) => {
      if (msg instanceof Error) { notice.byError(msg.message); }
    });
};

/**卡片⋯菜单命令分发（模板 data=GroupTreeNode）*/
const onCardCommand = (cmd: string, node: GroupTreeNode) => {
  if (cmd === 'addAgg') { addAgg(node); }
  else if (cmd === 'addEval') { addEval(node); }
  else if (cmd === 'addShared') { addShared(node); }
  else if (cmd === 'addRef') { addRef(node); }
  else if (cmd === 'rename') { openRename(node); }
  else if (cmd === 'up' || cmd === 'down') { moveGroupSibling(node, cmd); }
  else if (cmd === 'move') { openMove(node); }
  else if (cmd === 'del') { removeGroup(node); }
};

/**同父兄弟（按位次）：上移/下移边界与目标位次*/
const siblingGroups = (node: GroupTreeNode): GroupNode[] =>
  groups.value
    .filter((g) => g.parentid === node.parentid)
    .sort((a, b) => (a.sortcode ?? 0) - (b.sortcode ?? 0));
const siblingIndex = (node: GroupTreeNode): number =>
  siblingGroups(node).findIndex((g) => g.id === node.id);
const siblingCount = (node: GroupTreeNode): number => siblingGroups(node).length;
/**同父内上移/下移：PUT sortcode 走后端 FarmSortUtils 同父重排。
 *  注意后端语义是「目标位次（1 基位置）」不是排序号±1——断号时编号≠位置，
 *  必须按真实兄弟位置算（2026-11-19 真机 bug：末位编号 5 上移发 4=原地，第一次点击无效）*/
const moveGroupSibling = (node: GroupTreeNode, dir: 'up' | 'down') => {
  const pos = siblingIndex(node); //0 基真实位置
  if (pos < 0) { return; }
  const target = pos + 1 + (dir === 'up' ? -1 : 1);
  farm2Request.submit('api/perfgroup/' + node.id, RequestTypeEnum.put, undefined, {
    name: node.name,
    childaggr: node.childaggr || 'weighted_sum',
    sortcode: target,
  }).then(() => loadDesign({ selectedId: node.id }))
    .catch((msg: Error) => notice.byError(msg.message));
};

/*-------------------------------- 引用组：引用项目行（F3.5 骨架）--------------------------------*/
/**项目名/周期映射（refs 只带 refprojectid；设计器打开时一次性加载全部启用项目）*/
const projectMap = ref(new Map<string, { name: string; prokey: string; cycletype: string }>());
const loadProjectMap = async () => {
  const result = await farm2Request.search('api/perfproject/query',
    //PUB-4：引用组只能引用已发布项目（STATE=1 启用且 PUBSTATE=1 已发布）
    {
      page: 1, pageSize: 500,
      rules: [
        { key: 'STATE', value: '1', compara: '=' },
        { key: 'PUBSTATE', value: '1', compara: '=' },
      ],
    });
  const map = new Map<string, { name: string; prokey: string; cycletype: string }>();
  for (const row of result.data as { ID: string; NAME: string; PROKEY: string; CYCLETYPE: string }[]) {
    map.set(row.ID, { name: row.NAME, prokey: row.PROKEY, cycletype: row.CYCLETYPE });
  }
  projectMap.value = map;
};
const projectLabel = (refProjectId: string) => {
  const p = projectMap.value.get(refProjectId);
  return p ? `${p.name}` : refProjectId;
};

/**局部刷新某引用组的引用行*/
const refreshGroupRefs = async (groupId: string) => {
  const resp = await farm2Request.submit('api/perfgroupref/query', RequestTypeEnum.post, undefined,
    { groupid: groupId }) as DataResponse;
  const fresh = (resp.data as RefProjectRow[]) || [];
  refs.value = refs.value.filter((r) => r.groupid !== groupId).concat(fresh);
};

/**上移/下移：持久态 PUT 携带目标位次*/
const refPayload = (row: RefProjectRow, sortcode?: number) => ({
  groupid: row.groupid,
  refprojectid: row.refprojectid,
  instaggr: row.instaggr,
  missingpolicy: row.missingpolicy,
  weight: row.weight,
  ...(sortcode != null ? { sortcode } : {}),
});
const moveRef = (row: RefProjectRow, delta: number) => {
  //位次制：按同组真实位置算目标位次，禁用排序号±1（断号时编号≠位置，2026-11-19 同类修复）
  const siblings = refsOfGroup(row.groupid);
  const pos = siblings.findIndex((r) => r.id === row.id);
  if (pos < 0) { return; }
  farm2Request.submit('api/perfgroupref/' + row.id, RequestTypeEnum.put, undefined,
    refPayload(row, pos + 1 + delta))
    .then(() => refreshGroupRefs(row.groupid))
    .catch((msg: Error) => notice.byError(msg.message));
};
const addRefRow = () => selectedGroup.value
  && refEditRef.value?.openAdd(selectedGroup.value, projectId.value,
    Array.from(projectMap.value.entries()).map(([id, p]) => ({ id, ...p })),
    refsOfGroup(selectedGroup.value.id).map((r) => r.refprojectid));
const openRefEdit = (row: RefProjectRow) =>
  refEditRef.value?.openEdit(row, projectMap.value.get(row.refprojectid)?.name || row.refprojectid);
/**弹窗保存回调：局部刷新本组引用行*/
const onRefSaved = (groupId: string) => {
  refreshGroupRefs(groupId);
  //PUB-2：局部刷新不重拉 /design，头部发布状态签单独轻刷，保存即见回草稿
  refreshProject();
};

const removeRefRow = (row: RefProjectRow) => {
  ElMessageBox.confirm(`删除引用项目「${projectLabel(row.refprojectid)}」？`, '确认',
    { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => farm2Request.submit('api/perfgroupref/' + row.id, RequestTypeEnum.delete))
    .then(() => {
      notice.bySuccess('已删除');
      refreshGroupRefs(row.groupid);
    })
    .catch((msg: unknown) => {
      if (msg instanceof Error) { notice.byError(msg.message); }
    });
};

/*-------------------------------- 评分单元（弹窗创建/编辑，列表局部更新）--------------------------------*/
const addUnit = () => selectedGroup.value
  && unitEditRef.value?.openAdd(selectedGroup.value, buildEarlierUnitOptions(),
    unitsOfGroup(selectedGroup.value.id).length === 0,
    units.value.map((u) => u.unitkey),
    gitemsOfGroup(selectedGroup.value.id),
    projectParamKeys.value);
const openUnitEdit = (row: UnitNode) =>
  unitEditRef.value?.openEdit(row, buildEarlierUnitOptions(row),
    gitemsOfGroup(row.groupid),
    groups.value.find((g) => g.id === row.groupid) ?? null,
    projectParamKeys.value);

/**只读联动摘要：UNITKEY→同项目单元名（多个逗号拼接，卡片第三行展示）*/
const showUnitLabels = (row: UnitNode): string[] => {
  if (!row.showunits) { return []; }
  let keys: string[] = [];
  try { keys = JSON.parse(row.showunits) as string[]; } catch { return []; }
  const keyToName = new Map(units.value.map((u) => [u.unitkey, u.name]));
  return keys.map((k) => keyToName.get(k) || k);
};

/**字段级共填配置条数（卡片摘要徽标；解析失败按 0）*/
const ratableCountOf = (row: UnitNode): number => {
  if (!row.ratablejson || !row.ratablejson.trim().startsWith('{')) { return 0; }
  try { return Object.keys(JSON.parse(row.ratablejson)).length; } catch { return 0; }
};

/**持久态行构造 PUT 全字段（移位额外带 sortcode；不卷入弹窗未保存编辑；
 *  F4b 起含 ratablejson——漏传会被"清空"语义打回/丢失）*/
const unitPayload = (row: UnitNode, sortcode?: number) => ({
  groupid: row.groupid,
  unitkey: row.unitkey,
  name: row.name,
  evaltype: row.evaltype,
  evalref: row.evalref,
  failsafe: row.failsafe,
  showunits: row.showunits || '',
  unitaggr: row.unitaggr,
  anonymous: row.anonymous,
  weight: row.weight,
  ratablejson: row.ratablejson || '',
  //F2c-1：移位保存须持久态回传窗口配置，防止 DTO 缺省被归一清空
  windjson: row.windjson ?? '',
  ...(sortcode != null ? { sortcode } : {}),
});
/**组内上移/下移：成功只刷本组。位次制——按同组真实位置算目标位次（断号防护，2026-11-19）*/
const moveUnit = (row: UnitNode, delta: number) => {
  const siblings = unitsOfGroup(row.groupid);
  const pos = siblings.findIndex((u) => u.id === row.id);
  if (pos < 0) { return; }
  farm2Request.submit('api/perfeunit/' + row.id, RequestTypeEnum.put, undefined,
    unitPayload(row, pos + 1 + delta))
    .then(() => refreshGroupUnits(row.groupid))
    .catch((msg: Error) => notice.byError(msg.message));
};
/**弹窗保存（新建/编辑）回调：只局部刷本组列表与树计数*/
const onUnitSaved = (groupId: string) => {
  refreshGroupUnits(groupId);
  //PUB-2：同上，局部保存后头部发布状态签即时回草稿
  refreshProject();
};

/**DataResult 大写行→UnitNode 小驼峰（实体 JSON 与 DataResult 大小写差异纪律）*/
const toUnitNode = (row: Record<string, unknown>): UnitNode => ({
  id: row.ID as string,
  projectid: row.PROJECTID as string,
  groupid: row.GROUPID as string,
  unitkey: row.UNITKEY as string,
  name: row.NAME as string,
  evaltype: row.EVALTYPE as string,
  evalref: row.EVALREF as string,
  failsafe: row.FAILSAFE as string,
  showunits: (row.SHOWUNITS as string | null) ?? null,
  unitaggr: row.UNITAGGR as string,
  //P4-F0：票内汇总下沉单元
  itemagg: (row.ITEMAGG as string) || 'weighted_sum',
  formulaItem: (row.FORMULAITEM as string | null) ?? null,
  anonymous: row.ANONYMOUS as string,
  weight: row.WEIGHT != null ? Number(row.WEIGHT) : null,
  ratablejson: (row.RATABLEJSON as string | null) ?? null,
  //P4-echo：回显字段+锁行
  showvaluejson: (row.SHOWVALUEJSON as string | null) ?? null,
  showrowlock: (row.SHOWROWLOCK as string | null) ?? '0',
  //F2c-1：评价窗口下沉单元
  windjson: (row.WINDJSON as string | null) ?? null,
  sortcode: Number(row.SORTCODE),
});

/**只重取某评价组的单元并替换本地数组：列表/树计数响应式更新，树与其余内容不动*/
const refreshGroupUnits = async (groupId: string) => {
  const result = await farm2Request.search('api/perfeunit/query',
    { rules: [{ key: 'GROUPID', value: groupId, compara: '=' }] });
  const fresh = (result.data as Record<string, unknown>[]).map(toUnitNode);
  units.value = units.value.filter((u) => u.groupid !== groupId).concat(fresh);
  return fresh;
};

/**只读回显选项：同一评价组、位次在本单元之前的单元（新建时新单元落末位，组内现有单元全在前）；
 *  不跨组（不同评价表无先后顺序）；返回空数组时调用方整项隐藏*/
const buildEarlierUnitOptions = (row?: UnitNode): ShowUnitOption[] => {
  const groupId = selectedGroup.value?.id;
  if (!groupId) { return []; }
  const mySort = row?.sortcode;
  return units.value
    .filter((u) => u.groupid === groupId
      && (row == null || (u.id !== row.id && u.sortcode < mySort!)))
    .sort((a, b) => a.sortcode - b.sortcode)
    .map((u) => ({ value: u.unitkey, label: u.name }));
};

const removeUnit = (row: UnitNode) => {
  ElMessageBox.confirm(`确认删除评价人单元「${row.name}」？`,
    '确认', { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => farm2Request.submit('api/perfeunit/' + row.id, RequestTypeEnum.delete))
    .then(() => {
      notice.bySuccess('已删除');
      //局部刷新同组（服务端删除后位次收编，重取拿准 SORTCODE）；树不动
      refreshGroupUnits(row.groupid);
    })
    .catch((msg: unknown) => {
      if (msg instanceof Error) { notice.byError(msg.message); }
    });
};

/*-------------------------------- 挂接指标（F4a：选择大抽屉→配置抽屉，局部刷新）--------------------------------*/
/**跨级加减分作用域链：组沿 PARENTID 上溯到根组（本组→…→根=总分；guard 防环）*/
const buildScopeChain = (groupId: string): ScopeChainItem[] => {
  const chain: ScopeChainItem[] = [];
  const guard = new Set<string>();
  let cur: GroupNode | undefined = groups.value.find((g) => g.id === groupId);
  while (cur && !guard.has(cur.id)) {
    guard.add(cur.id);
    chain.push({ id: cur.id, name: cur.name, maxscore: cur.maxscore });
    const parent = cur.parentid;
    if (parent === 'NONE') { break; }
    cur = groups.value.find((g) => g.id === parent);
  }
  return chain;
};
/**添加指标：开选择大抽屉（单选直配/勾选批量挂）*/
const addGitem = () => selectedGroup.value
  && gitemChooseRef.value?.openWin(true, selectedGroup.value.id, selectedGroup.value.name);
/**单选直配：开配置抽屉（新建态，拉指标详情取数字值定义；带作用域链）*/
const onGitemPick = (row: GitemPickRow) => {
  if (selectedGroup.value) {
    //同组挂接清单传入，供覆盖公式编辑器的跨指标变量树/存在性校验（数据取现有快照，零新接口）
    gitemEditRef.value?.openAdd(selectedGroup.value, row,
      buildScopeChain(selectedGroup.value.id), gitemsOfGroup(selectedGroup.value.id));
  }
};
/**批量挂接完成：局部刷新本组*/
const onGitemAttached = () => {
  if (selectedGroup.value) { refreshGroupGitems(selectedGroup.value.id); }
};
/**配置抽屉保存（新建/编辑）回调：只局部刷本组挂接与树角标*/
const onGitemSaved = (groupId: string) => {
  refreshGroupGitems(groupId);
  //PUB-2：同上，局部保存后头部发布状态签即时回草稿
  refreshProject();
};
const openGitemEdit = (row: GitemNode) =>
  gitemEditRef.value?.openEdit(row, buildScopeChain(row.groupid), gitemsOfGroup(row.groupid));
/**预览评价表（指标项区「预览」：整组挂接行式原型，数据用本地快照不调接口；
 * P4-F0 票内汇总已按单元配置，预览只展示行式形态不传汇总方式）*/
const openGroupPreview = () => selectedGroup.value
  && groupPreviewRef.value?.openWin(selectedGroup.value.name,
    gitemsOfGroup(selectedGroup.value.id), '');

/**创建指标（F4a 一键到底）：开指标创建表单（权限 perfIndicator.add 显隐按钮）*/
const createIndicator = () => indFormRef.value?.openCreate();
/**指标创建成功：自动按默认配置挂接当前评价组→局部刷新→直接开配置抽屉接着配（方案 A）*/
const onIndicatorSaved = async (payload?: { targetid: string; id?: string }) => {
  const gid = selectedGroup.value?.id;
  if (!gid || !payload?.id) { return; }
  try {
    await farm2Request.submit('api/perfgitem', RequestTypeEnum.post, undefined, {
      groupid: gid, indid: payload.id, dynamicadd: '0',
    });
    notice.bySuccess('已挂接到本组，请继续配置');
    //refreshGroupGitems 自带快照补漏（新指标不在 /design 快照里也会补拉详情）
    const fresh = await refreshGroupGitems(gid);
    const row = fresh.find((g) => g.indid === payload.id);
    if (row) { gitemEditRef.value?.openEdit(row, buildScopeChain(gid), fresh); }
  } catch (msg) {
    notice.byError((msg as Error).message);
  }
};

/**DataResult 大写行→GitemNode（实体 JSON 与 DataResult 大小写差异纪律）；
 *  indkey/indname/values 由 indicatorMap 快照补齐（query 行不带合并字段）*/
const toGitemNode = (row: Record<string, unknown>): GitemNode => {
  const indid = row.INDID as string;
  const info = indicatorMap.value.get(indid);
  return {
    id: row.ID as string,
    projectid: row.PROJECTID as string,
    groupid: row.GROUPID as string,
    indid,
    weight: row.WEIGHT != null ? Number(row.WEIGHT) : null,
    dynamicadd: row.DYNAMICADD as string,
    aggrfunc: (row.AGGRFUNC as string | null) ?? null,
    targetjson: (row.TARGETJSON as string | null) ?? null,
    mapjson: (row.MAPJSON as string | null) ?? null,
    veto: row.VETO as string,
    vetojson: (row.VETOJSON as string | null) ?? null,
    sortcode: Number(row.SORTCODE),
    indkey: info?.indkey ?? '',
    indname: info?.indname ?? indid,
    values: info?.values ?? [],
  };
};

/**只重取某评价组的挂接并替换本地数组（卡片/树角标响应式更新，不重拉 /design）*/
const refreshGroupGitems = async (groupId: string) => {
  const result = await farm2Request.search('api/perfgitem/query',
    { rules: [{ key: 'GROUPID', value: groupId, compara: '=' }] });
  const rawRows = result.data as Record<string, unknown>[];
  //快照补漏：新挂接的指标不在 /design 快照里，缺信息的当场逐个补拉详情
  //（否则卡片 indname 回退显示 ID——2026-10-28 真机实踩）；量小且一次性，可接受
  const missing = [...new Set(rawRows.map((r) => r.INDID as string))]
    .filter((id) => !indicatorMap.value.has(id));
  for (const indid of missing) {
    const resp = await farm2Request.submit('api/perfindicator/' + indid,
      RequestTypeEnum.get, undefined) as DataResponse;
    const ind = resp.data as { indkey: string; name: string;
      values?: Array<GitemValueView & { options?: unknown }> };
    //形态归一（R39 真机修复）：指标详情 DTO 的 options 是对象数组，而 GitemValueView 世界
    //（预览/测试录入/parseOptions）是 JSON 串——不归一直接入 map，下游 JSON.parse(数组)
    // 静默炸空=值槽点开无任何选项（挂接后即看即挂即踩）；串形态原样透传
    indicatorMap.value.set(indid, {
      indkey: ind.indkey, indname: ind.name,
      values: (ind.values ?? []).map((v) => ({
        ...v,
        options: typeof v.options === 'string' ? v.options
          : (v.options ? JSON.stringify(v.options) : null),
      })),
    });
  }
  const fresh = rawRows.map(toGitemNode);
  gitems.value = gitems.value.filter((g) => g.groupid !== groupId).concat(fresh);
  return fresh;
};

/**指标定义在配置抽屉内被编辑保存：失效该指标的快照条目，刷新所有挂了它的组（跨组同指标一并刷）*/
const onIndChanged = async (indid: string) => {
  indicatorMap.value.delete(indid);
  const gids = [...new Set(gitems.value.filter((g) => g.indid === indid).map((g) => g.groupid))];
  for (const gid of gids) { await refreshGroupGitems(gid); }
};

/**持久态行构造 PUT 全字段（移位额外带 sortcode；不卷入配置抽屉未保存编辑；
 *  F4b 起含档分/否决配置——漏传会丢配置）*/
const gitemPayload = (row: GitemNode, sortcode?: number) => ({
  groupid: row.groupid,
  indid: row.indid,
  weight: row.weight,
  dynamicadd: row.dynamicadd,
  aggrfunc: row.aggrfunc,
  targetjson: row.targetjson || '',
  mapjson: row.mapjson || '',
  veto: row.veto || '0',
  vetojson: row.vetojson || '',
  ...(sortcode != null ? { sortcode } : {}),
});
/**组内上移/下移：成功只刷本组。位次制——按同组真实位置算目标位次（断号防护，2026-11-19）*/
const moveGitem = (row: GitemNode, delta: number) => {
  const siblings = gitemsOfGroup(row.groupid);
  const pos = siblings.findIndex((g) => g.id === row.id);
  if (pos < 0) { return; }
  farm2Request.submit('api/perfgitem/' + row.id, RequestTypeEnum.put, undefined,
    gitemPayload(row, pos + 1 + delta))
    .then(() => refreshGroupGitems(row.groupid))
    .catch((msg: Error) => notice.byError(msg.message));
};

const removeGitem = (row: GitemNode) => {
  //P2-22 影响面：同组单元 RATABLEJSON 含本键的将同事务清理（服务端清理，此处明示；
  //按解析后键存在性判定，不用子串包含防撞名——审查 N2）
  const affected = units.value.filter((u) => u.groupid === row.groupid
    && Object.keys(parseRatablejson(u.ratablejson)).includes(row.id));
  const tip = `删除挂接指标「${row.indname}」？（物理删除，指标库中的指标定义不受影响）`
    + (affected.length > 0
      ? `；同组 ${affected.length} 个评价人单元的填写配置中含本指标项，将一并清理` : '');
  ElMessageBox.confirm(tip, '确认', { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => farm2Request.submit('api/perfgitem/' + row.id, RequestTypeEnum.delete))
    .then(() => {
      notice.bySuccess('已删除');
      //挂接删除清理了同组单元的 RATABLEJSON，单元列表一并局部刷新
      refreshGroupUnits(row.groupid);
      refreshGroupGitems(row.groupid);
    })
    .catch((msg: unknown) => {
      if (msg instanceof Error) { notice.byError(msg.message); }
    });
};

/*-------------------------------- 面板保存（基本信息与只读引用分区独立保存）--------------------------------*/
/**基本信息保存：只提交本区字段；只读引用的未保存编辑不卷入（payload 取持久态），先确认丢弃*/
const savePanel = () => {
  const node = selectedGroup.value;
  if (!node) { return; }
  if (!panel.name.trim()) { notice.byError('分组名称不能为空'); return; }
  //引用参数已是即时保存域（persistParams），本按钮只携带持久态防后端清空；环评组/共评组均可声明 PARAMJSON
  const paramjson = isEvalLikeGroup(node.grouptype) ? (node.paramjson ?? '') : '';
  const doSave = () => {
    //FORMULA=单元/子组/引用汇总随本卡；FORMULAITEM（指标→票）P4-F0 起在评分单元窗保存
    let formula: string;
    if (isEvalLikeGroup(node.grouptype) || node.grouptype === '3') {
      //评价类叶组（环评/共评）formula 取持久态：环评 CHILD 公式在评价人单元卡编辑；
      //共评 ITEM 公式器 S1 暂不开放（默认 weighted_sum 即可出分，自定义 ITEM 公式收尾补）；引用组归引用项目卡
      formula = node.formula ?? '';
    } else {
      if (aggFormulaRef.value) {
        const err = aggFormulaRef.value.validate();
        if (err) { notice.byError(err); return; }
      }
      formula = panel.childaggr === 'formula' ? panel.formula : '';
    }
    farm2Request.submit('api/perfgroup/' + node.id, RequestTypeEnum.put, savingFlag, {
      name: panel.name.trim(),
      weight: isRoot.value ? null : panel.weight,
      maxscore: panel.maxscore,
      minscore: panel.minscore ?? 0,
      //R43：跨级加分限制是独立保存卡，基本信息保存取持久态携带防误清
      capplus: node.capplus ?? null,
      capminus: node.capminus ?? null,
      initscore: panel.initscore ?? 0,
      childaggr: node.grouptype === '1' ? panel.childaggr : node.childaggr,
      //评价期字段取持久态（本按钮不保存评价期编辑；未传=通用 update 跳过，语义同持久态）
      refgroups: node.refgroups ?? '',
      formula,
      ...(isEvalLikeGroup(node.grouptype) ? { paramjson } : {}),
    }).then(() => {
      notice.bySuccess('已保存');
      //本地同步参数声明（树/卡片不展示，无需重拉 /design）
      if (isEvalLikeGroup(node.grouptype)) {
        const g = groups.value.find((x) => x.id === node.id);
        if (g) { g.paramjson = paramjson || null; }
        if (selected.value) { selected.value.paramjson = paramjson || null; }
      }
      //他域未保存编辑随本次持久态回写丢弃（重拉后 panel 回持久态）
      dirtyEval.value = false;
      dirtyRef.value = false;
      dirtyRefGroups.value = false;
      loadDesign({ selectedId: node.id });
    }).catch((msg: Error) => notice.byError(msg.message));
  };
  if (dirtyEval.value || dirtyRef.value || dirtyRefGroups.value) {
    ElMessageBox.confirm('「单元汇总/只读引用/引用汇总」有未保存修改，保存基本信息将丢弃这些修改，确认？', '未保存',
      { type: 'warning', confirmButtonText: '仍要保存基本信息' })
      .then(doSave).catch(() => {});
    return;
  }
  doSave();
};

/**只读引用+单元汇总保存（评价人单元卡保存域：refgroups/childaggr）；
 *  只提交本域字段，其余取持久态；保存后本地同步不重拉。
 *  F2c-1：WINDJSON 已下沉评价人单元，组 PUT 仅持久态回传防误清（UI 停写，F2c-2 删列）。
 *  P4-F0：FORMULAITEM 已下沉评分单元，不再经组 PUT 回传*/
/**单元汇总保存（评价人单元卡保存域：childaggr/formula）；
 *  只读引用已拆到高级设置 saveRefGroups，这里取持久态回传防误清。
 *  P4-F0：FORMULAITEM 已下沉评分单元，不再经组 PUT 回传*/
const saveEvalPhase = () => {
  const node = selectedGroup.value;
  if (!node || node.grouptype !== '2') { return; }
  //F5 双公式分列：本域只管 FORMULA（单元汇总）；FORMULAITEM（指标汇总）取持久态回传
  let formula = '';
  if (panel.childaggr === 'formula') {
    const err = evalFormulaRef.value?.validate();
    if (err) { notice.byError(err); return; }
    formula = panel.formula;
  }
  farm2Request.submit('api/perfgroup/' + node.id, RequestTypeEnum.put, savingFlag, {
    name: node.name,
    weight: isRoot.value ? null : node.weight,
    maxscore: node.maxscore,
    minscore: node.minscore ?? 0,
    capplus: node.capplus ?? null,
    capminus: node.capminus ?? null,
    initscore: node.initscore ?? 0,
    childaggr: panel.childaggr,
    //只读引用归高级设置域，持久态原样回传防止通用 update 清空
    refgroups: node.refgroups ?? '',
    formula,
    paramjson: node.paramjson ?? '',
  }).then(() => {
    notice.bySuccess('已保存');
    //本地同步持久态（树/卡片不展示，无需重拉 /design）
    const g = groups.value.find((x) => x.id === node.id);
    if (g) {
      g.childaggr = panel.childaggr;
      g.formula = formula || null;
    }
    if (selected.value) {
      selected.value.childaggr = panel.childaggr;
      selected.value.formula = formula || null;
    }
    dirtyEval.value = false;
  }).catch((msg: Error) => notice.byError(msg.message));
};

/**F7 共评组“指标项汇总到组”保存（ITEM 域 childaggr/formula；独立保存域）。
 *  共评组无单元层，组公式只认 {ind.*}/{weight.*}/{param.*}/{sheet.coef}（后端 Scope.ITEM 校验）。
 *  其余字段全取持久态回传，防通用 update 白名单误清；refgroups 共评组恒空。*/
const saveSharedItemPhase = () => {
  const node = selectedGroup.value;
  if (!node || !isSharedGroup(node.grouptype)) { return; }
  let formula = '';
  if (panel.childaggr === 'formula') {
    const err = sharedItemFormulaRef.value?.validate();
    if (err) { notice.byError(err); return; }
    formula = panel.formula;
  }
  farm2Request.submit('api/perfgroup/' + node.id, RequestTypeEnum.put, savingFlag, {
    name: node.name,
    weight: isRoot.value ? null : node.weight,
    maxscore: node.maxscore,
    minscore: node.minscore ?? 0,
    capplus: node.capplus ?? null,
    capminus: node.capminus ?? null,
    initscore: node.initscore ?? 0,
    childaggr: panel.childaggr,
    refgroups: node.refgroups ?? '',
    formula,
    paramjson: node.paramjson ?? '',
  }).then(() => {
    notice.bySuccess('已保存');
    const g = groups.value.find((x) => x.id === node.id);
    if (g) {
      g.childaggr = panel.childaggr;
      g.formula = formula || null;
    }
    if (selected.value) {
      selected.value.childaggr = panel.childaggr;
      selected.value.formula = formula || null;
    }
    dirtySharedItem.value = false;
  }).catch((msg: Error) => notice.byError(msg.message));
};

/**只读引用保存（高级设置域：仅 refgroups；其余字段持久态回传防误清）*/
const saveRefGroups = () => {
  const node = selectedGroup.value;
  if (!node || node.grouptype !== '2') { return; }
  const refgroups = panel.refgroups.length > 0 ? JSON.stringify(panel.refgroups) : '';
  farm2Request.submit('api/perfgroup/' + node.id, RequestTypeEnum.put, savingFlag, {
    name: node.name,
    weight: isRoot.value ? null : node.weight,
    maxscore: node.maxscore,
    minscore: node.minscore ?? 0,
    capplus: node.capplus ?? null,
    capminus: node.capminus ?? null,
    initscore: node.initscore ?? 0,
    childaggr: node.childaggr ?? 'weighted_sum',
    refgroups,
    formula: node.formula ?? '',
    paramjson: node.paramjson ?? '',
  }).then(() => {
    notice.bySuccess('已保存');
    const savedRefs = refgroups || null;
    const g = groups.value.find((x) => x.id === node.id);
    if (g) { g.refgroups = savedRefs; }
    if (selected.value) { selected.value.refgroups = savedRefs; }
    dirtyRefGroups.value = false;
    //D-25：REFGROUPS 改动可能产生 W14 时序/W15 环警告（不拦保存），保存后静默体检呈现
    notifyWindowWarnings(projectId.value);
  }).catch((msg: Error) => notice.byError(msg.message));
};
/**只读引用重置：回填持久态（不动其他保存域）*/
const resetRefGroups = () => {
  const node = selectedGroup.value;
  if (!node) { return; }
  fillingPanel = true;
  try { panel.refgroups = node.refgroups ? JSON.parse(node.refgroups) as string[] : []; }
  catch { panel.refgroups = []; }
  dirtyRefGroups.value = false;
  nextTick(() => { fillingPanel = false; });
};

/**保存后窗口类警告通知（W14/W15；独立 ElNotification，不挤掉成功提示）*/
const notifyWindowWarnings = async (pid: string) => {
  const warnings = await fetchWindowWarnings(pid);
  if (warnings.length === 0) { return; }
  ElNotification({
    title: `窗口配置提醒（${warnings.length}）`,
    message: warnings.slice(0, 3).map((m) => '· ' + m).join('\n')
      + (warnings.length > 3 ? `\n· 等 ${warnings.length} 条，详见「校验方案」` : ''),
    type: 'warning',
    duration: 6000,
    customClass: 'perf-window-warning',
  });
};

/**引用组·引用汇总保存（引用项目卡保存域：childaggr+formula，2026-10-29 拍板独立）；
 * 只提交本域字段，其余取持久态；保存后本地同步不重拉（仿 saveEvalPhase）*/
const saveRefAggr = () => {
  const node = selectedGroup.value;
  if (!node || node.grouptype !== '3') { return; }
  let formula = '';
  if (panel.childaggr === 'formula') {
    const err = aggFormulaRef.value?.validate();
    if (err) { notice.byError(err); return; }
    formula = panel.formula;
  }
  farm2Request.submit('api/perfgroup/' + node.id, RequestTypeEnum.put, savingFlag, {
    name: node.name,
    weight: node.weight,
    maxscore: node.maxscore,
    minscore: node.minscore ?? 0,
    capplus: node.capplus ?? null,
    capminus: node.capminus ?? null,
    initscore: node.initscore ?? 0,
    childaggr: panel.childaggr,
    refgroups: node.refgroups ?? '',
    formula,
  }).then(() => {
    notice.bySuccess('已保存');
    const g = groups.value.find((x) => x.id === node.id);
    if (g) { g.childaggr = panel.childaggr; g.formula = formula || null; }
    if (selected.value) {
      selected.value.childaggr = panel.childaggr;
      selected.value.formula = formula || null;
    }
    dirtyRef.value = false;
  }).catch((msg: Error) => notice.byError(msg.message));
};

/**引用汇总区重置：childaggr/formula 回持久态（只动本域）*/
const resetRefAggr = () => {
  const node = selectedGroup.value;
  if (!node) { return; }
  fillingPanel = true;
  panel.childaggr = node.childaggr || 'weighted_sum';
  panel.formula = node.formula ?? '';
  dirtyRef.value = false;
  nextTick(() => { fillingPanel = false; });
};
/**基本信息卡重置：只回填本卡保存域，不动评分单元窗（itemagg/FORMULAITEM 已下沉）与评价人单元卡
 *（wind/refgroups/childaggr/其公式）——保存域独立，重置不跨域（2026-10-29 真机反馈）*/
const resetPanel = () => {
  const node = selectedGroup.value;
  if (!node) { return; }
  fillingPanel = true;
  panel.name = node.name;
  panel.weight = node.weight;
  panel.maxscore = node.maxscore;
  panel.minscore = node.minscore ?? 0;
  panel.initscore = node.initscore ?? 0;
  if (isEvalLikeGroup(node.grouptype)) {
    loadPanelParams(node);
  } else if (node.grouptype !== '3') {
    //聚合/根组：下级汇总与公式在本卡保存域；引用组归引用项目卡域（本按钮不重置，防误丢引用汇总编辑）
    panel.childaggr = node.childaggr || 'weighted_sum';
    panel.formula = node.formula ?? '';
  }
  dirtyBasic.value = false;
  nextTick(() => { fillingPanel = false; });
};
//分区脏跟踪：基本信息区 / 指标项区（itemagg）/ 评价人单元区（评价期+childaggr）独立
watch(() => [panel.name, panel.weight, panel.maxscore, panel.minscore, panel.initscore],
  () => { if (!fillingPanel) { dirtyBasic.value = true; } });
/**R43 跨级加分限制独立保存域（不挂基本信息脏标记）*/
const capSaving = ref(false);
const dirtyCap = computed(() => {
  const node = selectedGroup.value;
  if (!node) { return false; }
  return (panel.capplus ?? null) !== (node.capplus ?? null)
    || (panel.capminus ?? null) !== (node.capminus ?? null);
});
const resetCap = () => {
  if (!selectedGroup.value) { return; }
  panel.capplus = selectedGroup.value.capplus ?? null;
  panel.capminus = selectedGroup.value.capminus ?? null;
};
const saveCap = () => {
  const node = selectedGroup.value;
  if (!node) { return; }
  farm2Request.submit('api/perfgroup/' + node.id, RequestTypeEnum.put, capSaving, {
    //白名单全量：除两 cap 外全部取持久态，防误清他域
    name: node.name,
    weight: isRoot.value ? null : node.weight,
    maxscore: node.maxscore ?? null,
    minscore: node.minscore ?? 0,
    capplus: panel.capplus ?? null,
    capminus: panel.capminus ?? null,
    initscore: node.initscore ?? 0,
    childaggr: node.childaggr,
    refgroups: node.refgroups ?? '',
    formula: node.formula ?? '',
    paramjson: node.paramjson ?? '',
  }).then(() => {
    notice.bySuccess('已保存');
    const g = groups.value.find((x) => x.id === node.id);
    if (g) { g.capplus = panel.capplus ?? null; g.capminus = panel.capminus ?? null; }
    if (selected.value) {
      selected.value.capplus = panel.capplus ?? null;
      selected.value.capminus = panel.capminus ?? null;
    }
    node.capplus = panel.capplus ?? null;
    node.capminus = panel.capminus ?? null;
  }).catch((msg: Error) => notice.byError(msg.message));
};
//F5：公式串随聚合方式归域（childaggr：评价组=评价人单元卡；
//引用组=引用项目卡；聚合根组=基本卡。ITEM 公式 P4-F0 起在评分单元窗）
watch(() => panel.formula, () => {
  if (fillingPanel) { return; }
  const t = selectedGroup.value?.grouptype;
  if (t === '2') {
    if (panel.childaggr === 'formula') { dirtyEval.value = true; }
  } else if (t === '3') {
    dirtyRef.value = true;
  } else if (t === '4') {
    if (panel.childaggr === 'formula') { dirtySharedItem.value = true; }
  } else {
    dirtyBasic.value = true;
  }
});
//引用参数=即时保存域（增删改直接 PUT，见 persistParams），不进任何保存修改按钮的脏标记
//只读引用=高级设置独立保存域（saveRefGroups），与单元汇总 dirtyEval 分家
watch(() => [panel.refgroups],
  () => { if (!fillingPanel) { dirtyRefGroups.value = true; } }, { deep: true });
//childaggr 按组型归域：评价组=评价人单元卡保存域；引用组=引用项目卡保存域（2026-10-29 拍板独立）；
//聚合/根组=本卡保存域（随基本信息按钮）
watch(() => panel.childaggr, () => {
  if (fillingPanel) { return; }
  const t = selectedGroup.value?.grouptype;
  if (t === '2') { dirtyEval.value = true; }
  else if (t === '3') { dirtyRef.value = true; }
  else if (t === '4') { dirtySharedItem.value = true; }
  else { dirtyBasic.value = true; }
});

/*-------------------------------- 关闭（脏检查）--------------------------------*/
const requestClose = () => (dirty.value ? (confirmVisible.value = true) : closeDirectly());
const pendingDone = ref<(() => void) | null>(null);
const onBeforeClose = (done: () => void) => {
  if (dirty.value) {
    confirmVisible.value = true;
    pendingDone.value = done;
  } else {
    done();
  }
};
const closeDirectly = () => {
  confirmVisible.value = false;
  const done = pendingDone.value;
  pendingDone.value = null;
  if (done) {
    done();//系统关闭动作（X/遮罩/ESC）
  } else {
    isOpen.value = false;//"返回列表"按钮主动关
  }
};

defineExpose({ openWin });
</script>
<style scoped>
.perf-design-drawer :deep(.el-drawer__body) {
  padding: 0 !important;
  margin: 0;
  overflow: hidden;/*滚动由内部面板承担，避免滚动条槽位产生边距*/
}

.designer {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
  /*整个设计器就是灰色画布，白卡片浮在灰上*/
  background: var(--el-skc-theme-body-back-c);
  border-radius: 20px;
}

/*---------------- 左边框关闭把手 ----------------*/
.drawer-pull {
  position: absolute;
  top: 50%;
  left: 0;
  margin: 0;
  transform: translateY(-50%);
  z-index: 10;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  width: 28px;
  padding: 14px 0;
  border: none;
  border-radius: 0 8px 8px 0;
  background: var(--el-color-primary);
  color: #fff;
  cursor: pointer;
  box-shadow: 2px 2px 8px rgba(31, 45, 61, 0.18);
  transition: width 0.15s, background-color 0.15s;
}

.drawer-pull:hover {
  width: 32px;
  background: var(--el-color-primary-light-3);
}

.drawer-pull .el-icon {
  font-size: 16px;
}

.drawer-pull__text {
  writing-mode: vertical-rl;
  letter-spacing: 2px;
  font-size: 13px;
  line-height: 1;
}

/*---------------- 顶部条 ----------------*/
.designer-header {
  display: flex;
  align-items: center;
  height: 26px;
  padding: 20px 20px;
  /*灰画布上的透明标题条*/
  background: transparent;
  z-index: 2;
}

.proj-actions {
  margin-left: auto;
  flex: none;
  display: flex;
  align-items: center;
  gap: 8px;
}

/*F6-1 校验定位闪烁（卡片锚点 #loc-xxx 由校验报告「定位」按钮触发）*/
.unit-card.loc-flash {
  animation: loc-flash 2.2s ease-out;
}
@keyframes loc-flash {
  0%, 60% {
    background: var(--el-color-warning-light-9);
    box-shadow: 0 0 0 2px var(--el-color-warning-light-5);
  }
  100% {
    background: var(--el-bg-color);
    box-shadow: none;
  }
}

.proj-title {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.proj-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/*前缀弱化，项目名保持主色加粗，两者一眼区分*/
.proj-prefix {
  font-weight: 400;
  color: var(--el-text-color-secondary);
}

/*---------------- 主体分栏 ----------------*/
.designer-body {
  flex: 1;
  display: flex;
  min-height: 0;
  position: relative;
}

/*---------------- F6a/R21 测试抽屉（贴右把手、无遮罩、与设计同屏；蓝本=流程试运行面板） ----------------*/
.perf-test-drawer {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: 520px;/*R25 修订三：400→520（+30%），树形明细含样本/指标项行更宽裕*/
  z-index: 30;
  transform: translateX(100%);
  transition: transform .25s ease;
  pointer-events: none;
}
.perf-test-drawer.is-open {
  transform: translateX(0);
}
/*把手组（R31）：右缘锚定容器左边线，两把手上下叠放、各自 hover 向外(左)加宽；
  抽屉收起时整组露在画布右border，展开时随面板左移*/
.ptd-handles {
  pointer-events: auto;
  position: absolute;
  right: 100%;
  top: 50%;
  transform: translateY(-50%);
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 10px;
}
/*R30 对齐 .drawer-pull 结构：图标上+竖字下，hover 加宽 28→32，圆角/阴影镜像右缘版本*/
.ptd-handle,
.ptd-vhandle {
  margin: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  width: 28px;
  padding: 14px 0;
  border: none;
  border-radius: 8px 0 0 8px;
  color: #fff;
  cursor: pointer;
  box-shadow: -2px 2px 8px rgba(31, 45, 61, .18);
  transition: width .15s, background-color .15s;
}
.ptd-handle { background: var(--el-color-success); }
.ptd-handle:hover { width: 32px; background: var(--el-color-success-light-3); }
.ptd-vhandle { background: var(--el-color-primary); }
.ptd-vhandle:hover { width: 32px; background: var(--el-color-primary-light-3); }
.ptd-handle .el-icon,
.ptd-vhandle .el-icon { font-size: 16px; }
.ptd-handle-text {
  writing-mode: vertical-rl;
  letter-spacing: 2px;
  font-size: 13px;
  line-height: 1;
}
.ptd-vhandle .is-spin { animation: ptd-spin 1s linear infinite; }
@keyframes ptd-spin { to { transform: rotate(360deg); } }
.ptd-panel {
  pointer-events: auto;
  height: 100%;
  background: #fafcff;
  border-left: 1px solid var(--el-color-success-light-6);
  box-shadow: -4px 0 14px rgba(0, 0, 0, .08);
  display: flex;
  flex-direction: column;
}
.ptd-head {
  flex: none;
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 12px 16px 8px;
}
.ptd-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--el-color-success-dark-2);
}
.ptd-sub { font-size: 12px; color: var(--el-text-color-secondary); }
.ptd-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 0 14px 16px;
}
.ptd-empty {
  margin-top: 40px;
  text-align: center;
  font-size: 13px;
  color: var(--el-text-color-placeholder);
}
/*纯浮动：不挤压组属性面板（覆盖其上方，pointer-events 已收窄到面板+把手，点穿无碍）*/

.designer-error {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}

/*---------------- 左树面板 ----------------*/
.tree-panel {
  /*树吃内容宽：卡片固定宽+层级缩进；层级深时整体变宽把右表单顶走，
    超过画布 58% 时由 tree-scroll 内部横向滚动兜底（F3 起右侧承载单元列表，让宽）*/
  flex: none;
  display: flex;
  flex-direction: column;
  width: fit-content;
  min-width: 440px;
  max-width: 58%;
  background: transparent;
}

/*R35：树工具条撤除（组操作收进卡片⋯菜单），树区顶部由 tree-scroll 自带 padding 起始*/

.tree-scroll {
  flex: 1;
  overflow: auto;
  /*左 32：避开贴边关闭把手（竖向居中），防止卡片被压住*/
  padding: 4px 14px 16px 32px;
}

/*树随内容宽（最深层缩进+固定卡宽），让 fit-content 面板获得内在宽度*/
.group-tree {
  width: max-content;
  min-width: 100%;
}

.group-tree {
  background: transparent;
}

.group-tree :deep(.el-tree-node__content) {
  height: auto;
  min-height: 58px;
  border-radius: 10px;
  margin-bottom: 8px;
  padding: 6px 8px;
  background: transparent;
}

.group-tree :deep(.el-tree-node__content:hover) .group-node-card {
  border-color: var(--el-border-color-hover, #b8c0cc);
  box-shadow: 0 2px 8px rgba(31, 45, 61, 0.08);
}

/*选中态：行底压透明（覆盖 el-tree highlight-current 的默认行底色），高亮只在卡片内*/
.group-tree :deep(.el-tree-node.is-current > .el-tree-node__content) {
  background-color: transparent;
}

.group-tree :deep(.el-tree-node.is-current > .el-tree-node__content .group-node-card) {
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary-light-5);
  box-shadow: 0 0 0 1px var(--el-color-primary-light-7),
    0 2px 10px rgba(64, 158, 255, 0.14);
}

.group-tree :deep(.el-tree-node.is-current > .el-tree-node__content .node-name) {
  color: var(--el-color-primary);
}

.anon-eye {
  color: var(--el-color-danger);
  font-size: 14px;
}
/*F2c-1：单元卡窗口标签推至标题行最右（时钟图标+人话区间；未配窗灰色）*/
.unit-wind-tag {
  margin-left: auto;
  flex: none;
  max-width: 46%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.unit-wind-tag .el-icon {
  margin-right: 3px;
  vertical-align: -1px;
}

/*双行信息卡片：固定内容宽（缩进由 el-tree 层级承担，右缘对齐）*/
.group-node-card {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 500px;
  max-width: none;
  min-width: 0;
  padding: 8px 14px;
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  box-shadow: 0 1px 3px rgba(31, 45, 61, 0.05);
  transition: border-color 0.15s, box-shadow 0.15s, background-color 0.15s;
}

.node-badge {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  /*2026-12 图标改单字：字号收小+加粗，颜色继承各 badge-* 主题色（root 白字/余浅底深字）*/
  font-size: 16px;
  font-weight: 600;
  line-height: 1;
}

/*根组：实心蓝底白单字，与浅蓝聚合组区分、突出"总分根"地位（类型色统一蓝）*/
.badge-root {
  color: #fff;
  background: var(--el-color-primary);
}

.badge-agg {
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}

.badge-eval {
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
}

/*共评组 2026-12 视觉归并环评绿（单字"共"已区分类型，颜色不再分两套）；
  class 保留作组型语义锚点，运行期任务列表的青色口径不在本次范围*/
.badge-shared {
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
}

.badge-ref {
  color: var(--el-color-warning);
  background: var(--el-color-warning-light-9);
}

.node-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.node-line1 {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.node-line2 {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.node-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.node-key {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  color: var(--el-text-color-placeholder);
}

.node-meta-sep {
  color: var(--el-border-color);
}

.node-side {
  flex: none;
  display: flex;
  align-items: center;
  gap: 6px;
}

/*权重 chip 中性灰（类型色只留徽标，避免每卡一片蓝）*/
.weight-chip {
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  color: var(--el-text-color-regular);
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
}

.weight-chip--empty {
  color: var(--el-text-color-placeholder);
}

/*R35 卡片⋯菜单触发钮：悬停显现/选中卡常显（占位恒在，不跳动；透明度过渡）*/
.node-actions {
  flex: none;
  opacity: 0;
  transition: opacity 0.15s;
}

.group-node-card:hover .node-actions,
.group-node-card:focus-within .node-actions {
  opacity: 1;
}

/*选中卡的 ⋯ 常显（is-current 挂在 el-tree-node 上）*/
.group-tree :deep(.el-tree-node.is-current) .group-node-card .node-actions {
  opacity: 1;
}

.node-more {
  margin-left: 0;
}

/*---------------- 右属性区（白色面板，表单直铺，左边框分隔）----------------*/
/*右侧：弹性透明区，白卡最大 620（F3 起承载评分单元列表 5 列）；窄屏卡片自适应收窄，表格横向滚动兜底*/
.prop-panel {
  flex: 1 1 auto;
  /*flex 子项默认 min-width:auto=内容最小宽，会被单元表列宽顶住而整体溢出（遮挡/横向滚动条）；
    归 0 后宽度不足时横向滚动只发生在内部，不外溢到面板*/
  min-width: 0;
  max-height: 100%;
  overflow: auto;
  padding: 4px 24px 24px 12px;
}
/*右面板分区白卡：卡内底边距 20px（覆盖组件默认值）+限宽 620
  （三类组面板统一用 Farm_dialog_section 后同口径限宽，防止宽屏下白卡被无限撑开）*/
.prop-panel :deep(.farm-dialog-section) {
  padding-bottom: 20px;
  max-width: 620px;
  box-sizing: border-box;
}
/*折叠卡淡化（2026-12 界面简化）：折叠态灰底+灰竖条+浅标题，与常用展开卡拉开视觉层次；
  展开即恢复白卡蓝条（规则只命中 is-closed）。作用域限本设计器右面板，公共组件与其他页面零波及。
  卡头状态签（红=有未保存修改/黄=已配置/蓝=展开链接）保留原色，状态信号不淡化*/
.prop-panel :deep(.farm-dialog-section.is-closed) {
  background: var(--el-fill-color-light);
  transition: background-color .2s;
}
.prop-panel :deep(.farm-dialog-section.is-closed:hover) {
  background: var(--el-fill-color);
}
.prop-panel :deep(.farm-dialog-section.is-closed .fds-bar) {
  background: var(--el-text-color-disabled);
}
.prop-panel :deep(.farm-dialog-section.is-closed .fds-head),
.prop-panel :deep(.farm-dialog-section.is-closed .fds-title-text) {
  color: var(--el-text-color-secondary);
}
.prop-panel :deep(.farm-dialog-section.is-closed:hover .fds-head),
.prop-panel :deep(.farm-dialog-section.is-closed:hover .fds-title-text) {
  color: var(--el-text-color-primary);
}

.prop-empty {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 0 40px;
}

.empty-icon {
  font-size: 46px;
  color: var(--el-text-color-disabled);
}

.empty-title {
  margin-top: 12px;
  font-size: 15px;
  color: var(--el-text-color-regular);
}

.empty-hint {
  margin-top: 6px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  text-align: center;
  line-height: 1.7;
}

/*（原根/聚合组独立大卡 prop-card/card-head/card-type 已随三类面板统一
  Farm_dialog_section 白卡废弃，2026-10-29 真机批清理）*/

.prop-form {
  max-width: 560px;
}

/*分组标识 + 权重同一行；与上限/起始行共用四列栅格（内容列｜标签｜140输入｜单位），
  保证两行的"权重/起始"列左缘对齐*/
.key-weight {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto 140px auto;
  align-items: center;
  gap: 6px;
  width: 100%;
}
/*标识框与下行上限输入同宽（140px），两行首段视觉对齐*/
.kw-key {
  width: 140px;
  min-width: 0;
}

.pair-label {
  margin-left: 8px;
  font-size: 14px;
  color: var(--el-text-color-regular);
}
.pair-input {
  width: 140px;
}
/*R43 上限/下限/起始分单行输入*/
.limit-input {
  width: 140px;
}
/*R43 跨级加分限制卡：单值输入对齐*/
.cap-input {
  width: 140px;
}

.num-unit {
  margin-left: 8px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}

.field-hint {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}

/*下拉/选择控件占满内容列*/
.full {
  width: 100%;
}

.save-row {
  margin-top: 8px;
  margin-bottom: 0;
}

.dirty-tip {
  margin-left: 12px;
  color: var(--el-color-warning);
  font-size: 12px;
}

/*评价组三分区：评分单元卡头右侧的添加按钮（#title 插槽内靠右）*/
.fds-title-text {
  font-size: 14px;
}
.fds-title-action {
  margin-left: auto;
}

/*评分单元卡片（纵向排列；每评价组单元少，卡片比表格更易承载配置摘要）*/
.unit-cards {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.unit-card {
  display: flex;
  align-items: stretch;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  transition: border-color 0.15s, box-shadow 0.15s;
}
.unit-card:hover {
  border-color: var(--el-color-primary-light-5);
  box-shadow: 0 2px 8px rgba(31, 45, 61, 0.08);
}
.unit-card__main {
  flex: 1;
  min-width: 0;
  padding: 10px 12px;
  cursor: pointer;
}
.unit-card__line1 {
  display: flex;
  align-items: center;
  gap: 8px;
}
.unit-card__name {
  font-size: 14px;
  font-weight: 600;
  color: var(--el-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.unit-card__line2 {
  margin-top: 3px;
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.unit-card__sep {
  color: var(--el-border-color);
}
.unit-card__ops {
  flex: none;
  display: flex;
  align-items: center;
  gap: 2px;
  padding-right: 6px;
}
/*无评价人单元时的纯文本提示（不用 el-empty 图标占位）*/
.unit-empty-hint {
  padding: 14px 0 6px;
  text-align: center;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

/*单元权重摘要（未配弱化）*/
.unit-card__weight {
  color: var(--el-text-color-primary);
  font-weight: 500;
}
.unit-card__weight.is-empty {
  color: var(--el-text-color-placeholder);
  font-weight: 400;
}
/*取平均模式权重不参与，弱化*/
.unit-card__weight.is-off {
  color: var(--el-text-color-placeholder);
  font-weight: 400;
}

/*单元→组 下级汇总方式（P2-16）*/
.child-aggr {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--el-border-color);
}
.child-aggr__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  margin-bottom: 8px;
}
/*高级设置子区（只读引用/引用参数/跨级限制三块在折叠区内平铺，虚线分隔）*/
.adv-sub {
  padding-top: 14px;
  margin-top: 14px;
  border-top: 1px dashed var(--el-border-color);
}
.adv-sub:first-child {
  padding-top: 0;
  margin-top: 0;
  border-top: none;
}
.adv-sub__title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  margin-bottom: 8px;
}
.adv-sub__title .el-button {
  margin-left: auto;
}
/*指标项分区标题的权重合计 chip（P2-29：满 100 绿不满红）*/
.weight-total-chip {
  margin-left: 10px;
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
}
.weight-total-chip.is-full {
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
  border: 1px solid var(--el-color-success-light-5);
}
.weight-total-chip.is-lack {
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
  border: 1px solid var(--el-color-danger-light-5);
}
/*指标项卡片的指标标识（悬停卡片标题有中文名，key 弱化同行展示）*/
.gitem-key {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.confirm-text {
  line-height: 1.7;
  margin: 0;
}

/*label 槽"文字+ⓘ图标"垂直居中（el-form-item label 默认行内基线对齐，图标下沉；F5 外部参数等用）*/
.prop-form :deep(.el-form-item__label) {
  display: inline-flex;
  align-items: center;
}

/*F5 卡标题信息图标（与 fds-title-action 同语言）*/
.fds-title-info {
  margin-left: 6px;
  font-size: 15px;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.fds-title-info:hover {
  color: var(--el-color-primary);
}

/*表单标签内联信息图标（评价期设置等：原常驻 field-hint 说明收进 tooltip）*/
.form-label-info {
  margin-left: 4px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  cursor: help;
  vertical-align: middle;
}
.form-label-info:hover {
  color: var(--el-color-primary);
}

/*聚合/根组公式编辑器吃满右列。el-form-item__content 默认 flex row，
  编辑器根 div 是 flex item 不会自动撑满——改为列向并让唯一子项拉伸*/
.prop-form .formula-block-item {
  margin-bottom: 14px;
}
.prop-form :deep(.formula-block-item .el-form-item__content) {
  flex-direction: column;
  align-items: stretch;
}
</style>

<!--R35 卡片⋯菜单弹层：teleport 到 body，scoped 够不着（EP 弹窗坑），非 scoped+唯一类名限定；
    菜单项图标与原工具条按钮同色语言（聚合蓝/评价绿/引用橙/删除红）-->
<style>
.perf-card-menu .el-dropdown-menu__item {
  display: flex;
  align-items: center;
  gap: 6px;
}

.perf-card-menu .pcm-blue {
  color: var(--el-color-primary);
}

.perf-card-menu .pcm-green {
  color: var(--el-color-success);
}

.perf-card-menu .pcm-orange {
  color: var(--el-color-warning);
}

.perf-card-menu .el-dropdown-menu__item.pcm-del,
.perf-card-menu .el-dropdown-menu__item.pcm-del:hover {
  color: var(--el-color-danger);
}

/*F2c-1/D-25：窗口警告通知挂 body，多行 message 换行*/
.perf-window-warning .el-notification__content {
  white-space: pre-line;
  line-height: 1.6;
}
</style>
