<template>
  <!--评价人单元（技术实体 perf_eunit/评分单元）新建/编辑同窗（2026-10-26 真机拍板：创建一步填全）；
      F7 共评组无单元聚合层，界面称“评价人”；大弹窗规范件：灰底白卡-->
  <Farm_section_dialog v-model="isOpen"
    :title="(mode === 'add' ? '新建' : '修改') + (isShared ? '评价人' : '评价人单元')"
    :saving="savingFlag" :before-close="onBeforeClose" @save="saveSubmit">
    <el-form :model="form" label-width="96px" class="unit-form">
      <Farm_dialog_section title="基本信息">
      <el-form-item :label="isShared ? '评价人名称' : '单元名称'" required>
        <el-input v-model="form.name" maxlength="128" placeholder="如：自评、直属领导评" />
      </el-form-item>
      <el-form-item :label="isShared ? '评价人标识' : '单元标识'" required>
        <el-input v-model="form.unitkey" :disabled="mode === 'edit'" maxlength="16"
          placeholder="自动短码 u###；或小写字母开头 2~16 位，项目内唯一">
          <template v-if="mode === 'add'" #append>
            <el-button icon="MagicStick" type="primary" plain title="自动生成（u+3位顺序号）"
              @click="genKey" />
          </template>
          <template v-else #append><el-icon><Lock /></el-icon></template>
        </el-input>
      </el-form-item>
      <el-form-item v-if="!isShared" label="单元权重">
        <el-input-number v-model="form.weight" :precision="2" :step="1" :min="0" :max="100"
          controls-position="right" placeholder="未配（按0）" />
        <span class="num-sep">%</span>
        <div class="field-hint">多个单元加权综合到评价组时生效；单单元组默认 100，留空按 0 并在校验时提示</div>
      </el-form-item>
      <!--F7 共评组无单元权重概念（WEIGHT 后端钉 NULL），整项隐藏-->
      <el-form-item>
        <template #label>
          <span class="wind-label">
            <span>评价窗口</span>
            <el-tooltip placement="top" effect="light"
              content="本单元的评价填写窗口，以考核结束日为第 0 天按天偏移：负数=结束日之前，正数=之后；两格均填正负整数，起偏移不能晚于止偏移，绝对值≤3650 天；两格留空=不配窗（运行期由管理员手动建窗）">
              <el-icon class="form-label-info"><InfoFilled /></el-icon>
            </el-tooltip>
          </span>
        </template>
        <div class="wind-pair">
          <el-input v-model="form.windStart" placeholder="支持正负整数" class="wind-input" maxlength="5" />
          <span class="pair-label">至</span>
          <el-input v-model="form.windEnd" placeholder="支持正负整数" class="wind-input" maxlength="5" />
        </div>
        <div v-if="prereqNames.length > 0" class="field-hint">
          时序约束：只读回显单元（{{ prereqNames.join('、') }}）的窗口须先于本单元关闭（双端配窗时保存期硬校验）
        </div>
      </el-form-item>
      </Farm_dialog_section>

      <Farm_dialog_section title="评价人">
      <el-form-item label="评价人类型" required>
        <el-select v-model="form.evaltype" class="full" @change="onTypeChange">
          <el-option v-for="t in EVAL_TYPE_OPTIONS" :key="t.value" :label="t.label" :value="t.value" />
        </el-select>
      </el-form-item>

      <!--1 本人 / 2 直属上级：系统解析，无配置-->
      <el-form-item v-if="form.evaltype === '1' || form.evaltype === '2'" label="评价人">
        <el-alert :title="form.evaltype === '1' ? '员工本人，系统自动确定' : '按 HR 汇报关系自动解析直属上级'"
          type="info" :closable="false" show-icon class="full" />
      </el-form-item>

      <!--3 上级某岗位-->
      <el-form-item v-if="form.evaltype === '3'" label="上级岗位" required>
        <div class="tag-block">
          <el-tag v-for="p in editRef.posts" :key="p.id" closable disable-transitions
            @close="removeRef('posts', p.id)">{{ p.name }}</el-tag>
          <el-button type="primary" plain icon="Plus" @click="positionChooseRef?.openWin(true)">选择岗位</el-button>
        </div>
      </el-form-item>

      <!--4 上级某职务-->
      <el-form-item v-if="form.evaltype === '4'" label="上级职务" required>
        <div class="tag-block">
          <el-tag v-for="d in editRef.duties" :key="d.id" closable disable-transitions
            @close="removeRef('duties', d.id)">{{ d.name }}</el-tag>
          <el-button type="primary" plain icon="Plus" @click="dutyChooseRef?.openWin(true)">选择职务</el-button>
        </div>
      </el-form-item>

      <!--5 指定人（只存登录名，姓名本地反查）-->
      <el-form-item v-if="form.evaltype === '5'" label="指定人员" required>
        <div class="tag-block">
          <el-tag v-for="login in editRef.users" :key="login" closable disable-transitions
            @close="removeLogin(login)">
            {{ userNameMap[login] ? userNameMap[login] + '（' + login + '）' : login }}
          </el-tag>
          <el-button type="primary" plain icon="Plus" @click="userChooseRef?.openWin(true)">选择人员</el-button>
        </div>
      </el-form-item>

      <!--6 360评价人组（P4-F1：引用项目级组定义；范围/抽签/人数在「360评价组」窗维护）-->
      <template v-if="form.evaltype === '6'">
        <el-form-item label="评价人组" required>
          <el-select v-model="editRef.raterGroupId" class="full" filterable placeholder="选择360评价人组">
            <el-option v-for="rg in raterGroups" :key="rg.id" :value="rg.id" :label="rg.name" />
          </el-select>
          <div v-if="selectedRaterGroup" class="rg-summary">
            范围：{{ formatScope(selectedRaterGroup.scopejson) }}；
            {{ selectedRaterGroup.pickmode === '2' ? 'HR圈定' : '直接发卷' }}；
            {{ selectedRaterGroup.ratercount == null
              ? '全员评价'
              : (selectedRaterGroup.pickmode === '2' ? '建议 ' : '随机抽 ') + selectedRaterGroup.ratercount + ' 人' }}；
            最少有效票 {{ selectedRaterGroup.minrater ?? '不限' }}
          </div>
          <el-alert v-else-if="!raterGroups.length" type="warning" :closable="false" show-icon class="full"
            title="本项目还没有评价人组，请先点设计器顶部「360评价组」按钮新建" />
        </el-form-item>
      </template>

      <!--7 数据提取：无独立"规则名称"输入（F6-5 真机拍板隐藏），保存时 EVALREF.name 自动取单元名称-->

      <!--解析失败：本人/直属上级无需解析整项隐藏；7型为系统取数无此语义整项隐藏；6型无"回退上级"去掉该项-->
      <el-form-item v-if="failsafeVisible && !isShared" label="解析失败">
        <el-select v-model="form.failsafe" class="full">
          <el-option v-for="f in failsafeOptions" :key="f.value" :value="f.value" :label="f.label" />
        </el-select>
        <div class="field-hint">运行时解析不到评价人时的处理；360评价组无"回退上级"语义</div>
      </el-form-item>
      <!--本人/直属上级/指定人身份确定，匿名无意义，整项隐藏（提交后端仍强制 0）；F7 共评组后端恒钉实名 0-->
      <el-form-item v-if="!anonymousForbidden && !isShared" label="匿名评价">
        <el-switch v-model="anonymousModel" />
      </el-form-item>
      </Farm_dialog_section>

      <!--数据提取规则矩阵：每指标一张 etx 子卡，计分值逐行配 数据源/聚合/空值三列-->
      <Farm_dialog_section v-if="form.evaltype === '7'" v-loading="registerLoading">
        <template #title>
          <span class="fds-title-text">数据提取规则</span>
          <el-tooltip placement="top" effect="light">
            <template #content>
              <template v-if="isShared">
                <div>勾选「接管」的计分值由系统按周期自动从数据池取数、写入本组共填当前值表，不产生人工评价任务。</div>
                <div>系统槽与人工槽可重叠：人工在共填窗改值后，自动取数不再覆盖，管理员「立即取数」可显式覆盖人工修正。</div>
                <div>空值处理仅两策：拦住=缺采不出分等补推（人工也可在共填窗救场手填）；给默认值=按默认值出分。</div>
                <div>未接管的值仍留人工填写；整个单元至少接管一个计分值，否则项目校验不通过。</div>
              </template>
              <template v-else>
                <div>勾选「接管」的计分值由系统按周期自动从数据池取数、写系统票（RATERKEY=NONE），不产生人工评价任务。</div>
                <div>数据关键字=该指标值在「数据注册」页登记的数据源；聚合方式决定区间内多条池行如何折叠成一个值。</div>
                <div>空值处理：拦住=缺采不出分等补推；给默认值=按默认值出分；跳过=整单元不计分并把权重分摊给其他单元。</div>
                <div>未接管的值仍留人工评价；整个单元至少接管一个计分值，否则项目校验不通过。</div>
              </template>
            </template>
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip>
        </template>

        <div v-if="extractGitems.length === 0" class="etx-empty">本组指标暂无可配置的计分值</div>

        <div class="etx-card" v-for="g in extractGitems" :key="g.id">
          <div class="etx-card__head">
            <div class="etx-card__head-main">
              <span class="etx-card__name" :title="g.indname">{{ g.indname }}</span>
              <span class="etx-card__key">{{ g.indkey }}</span>
              <el-tag v-if="g.dynamicadd === '1'" size="small" type="info" effect="plain">动态行</el-tag>
              <el-tooltip v-if="dynamicExtractBlocked(g)" placement="top" effect="light">
                <template #content>共评组数据提取首刀不支持动态指标（动态行建行权在第一位人工通道），后续版本支持</template>
                <el-tag size="small" type="warning" effect="plain">取数暂不支持</el-tag>
              </el-tooltip>
            </div>
            <div class="etx-card__head-cell">
              <el-checkbox :model-value="gitemCheckState(g).checked"
                :indeterminate="gitemCheckState(g).indeterminate"
                :disabled="dynamicExtractBlocked(g)"
                @change="setGitemAll(g, !!$event)">
                <span class="etx-matrix__colname">接管</span>
              </el-checkbox>
            </div>
          </div>

          <div v-if="scorableValues(g).length === 0" class="etx-card__novals">该指标暂无可配置的计分值</div>
          <div v-else class="etx-matrix">
            <div class="etx-matrix__row etx-matrix__row--head">
              <div class="etx-matrix__name"><span class="etx-matrix__colname">计分值</span></div>
              <div class="etx-matrix__cell"><span class="etx-matrix__colname">状态</span></div>
              <div class="etx-matrix__cell"><span class="etx-matrix__colname">聚合方式</span></div>
              <div class="etx-matrix__cell"><span class="etx-matrix__colname">空值处理</span></div>
              <div class="etx-matrix__cell"><span class="etx-matrix__colname">默认值</span></div>
            </div>
            <div v-for="v in scorableValues(g)" :key="v.valuekey" class="etx-matrix__row"
              :class="{ 'etx-matrix__row--off': !isManaged(g.id, v.valuekey) }">
              <div class="etx-matrix__name">
                <el-checkbox :model-value="isManaged(g.id, v.valuekey)"
                  :disabled="dynamicExtractBlocked(g)"
                  @change="toggleManaged(g, v, !!$event)">
                  <span class="etx-matrix__vname" :title="v.name">{{ v.name }}</span>
                </el-checkbox>
                <span class="etx-matrix__vkey">{{ v.valuekey }}</span>
              </div>
              <div class="etx-matrix__cell">
                <template v-if="isManaged(g.id, v.valuekey)">
                  <el-tooltip v-if="registerOptions(g.indid, v.valuekey).length > 0"
                    placement="top" effect="light" popper-class="etx-source-tip" :show-after="150">
                    <template #content>
                      <div class="etx-tip-title">数据关键字（同坐标多源系统合并取数）</div>
                      <div v-for="r in registerOptions(g.indid, v.valuekey)" :key="r.ID" class="etx-tip-line">
                        <span>{{ r.REGNAME }}（{{ subjectText(r.SUBJECTTYPE) }}）</span>
                        <el-tag v-if="r.ZOMBIE === '1'" size="small" type="danger" effect="plain">僵尸</el-tag>
                      </div>
                    </template>
                    <el-tag size="small"
                      :type="hasZombieRegister(g.indid, v.valuekey) ? 'warning' : 'success'"
                      effect="plain" class="etx-status-tag">
                      已接入 {{ registerOptions(g.indid, v.valuekey).length }}
                    </el-tag>
                  </el-tooltip>
                  <div v-else class="etx-row-error">无数据源</div>
                </template>
                <span v-else class="etx-off-text">—</span>
              </div>
              <div class="etx-matrix__cell">
                <template v-if="isManaged(g.id, v.valuekey)">
                  <el-select v-model="conf(g.id, v.valuekey).aggrFn" class="etx-select" size="small"
                    @change="onAggrFnChange(g.id, v.valuekey)">
                    <el-option v-for="opt in aggrOptions(v.valuetype)" :key="opt.value"
                      :value="opt.value" :label="opt.label" />
                  </el-select>
                  <div v-if="conf(g.id, v.valuekey).aggrFn === 'trimmean'" class="etx-param-line">
                    <el-input-number v-model="conf(g.id, v.valuekey).trimPct" :min="0" :max="50" :step="5"
                      :precision="0" controls-position="right" size="small" class="etx-param" />
                    <span class="etx-param-unit">%</span>
                  </div>
                  <div v-if="conf(g.id, v.valuekey).aggrFn === 'count_ratio'" class="etx-param-line">
                    <el-input-number v-model="conf(g.id, v.valuekey).ratePct" :min="1" :max="100" :step="10"
                      :precision="0" controls-position="right" size="small" class="etx-param" />
                    <span class="etx-param-unit">%达标</span>
                  </div>
                </template>
                <span v-else class="etx-off-text">—</span>
              </div>
              <div class="etx-matrix__cell">
                <el-select v-if="isManaged(g.id, v.valuekey)"
                  v-model="conf(g.id, v.valuekey).missing" class="etx-select" size="small">
                  <el-option v-for="opt in missingOptions" :key="opt.value" :value="opt.value" :label="opt.label" />
                </el-select>
                <span v-else class="etx-off-text">—</span>
              </div>
              <div class="etx-matrix__cell">
                <template v-if="isManaged(g.id, v.valuekey)">
                  <el-input v-if="conf(g.id, v.valuekey).missing === 'defval' && v.valuetype !== '11'"
                    v-model="conf(g.id, v.valuekey).defval" size="small" class="etx-defval"
                    :placeholder="defvalPlaceholder(v)" />
                  <el-select v-else-if="conf(g.id, v.valuekey).missing === 'defval'"
                    v-model="conf(g.id, v.valuekey).defval" class="etx-defval" size="small"
                    placeholder="选择默认选项">
                    <el-option v-for="o in parseOptionList(v.options)" :key="o.value" :value="o.value"
                      :label="`${o.label}（${o.value}）`" />
                  </el-select>
                  <span v-else class="etx-off-text">—</span>
                  <div v-if="defvalError(g, v)" class="etx-row-error">{{ defvalError(g, v) }}</div>
                </template>
                <span v-else class="etx-off-text">—</span>
              </div>
            </div>
          </div>
        </div>

        <div v-if="extractGitems.length > 0 && managedTotal === 0" class="etx-no-managed">
          至少接管一个计分值，否则项目校验不通过
        </div>
        <div class="etx-legend">
          <span class="etx-legend__item">{{ isShared
            ? '接管=系统按周期自动取数写入共填当前值表；未接管=留人工填写'
            : '接管=系统按周期自动取数写系统票；未接管=留人工评价' }}</span>
          <span class="etx-legend__item">关窗定格后池数据变更不再影响本场，管理员可用「重新采集」破冻结纠错</span>
        </div>
      </Farm_dialog_section>

      <!--指标填写模式（权限矩阵式，2026-11-04 三态+重设计拍板；2026-11-19 列序拍板=展示在前填写在后）：
          顶部=前排回显/锁行设置条；每指标一张子卡，卡内矩阵——左=值名，右两列勾选：
          只读回显（SHOWVALUEJSON 灰勾，选了前排单元才出现列，共评组恒显；默认全勾、空条目剔除无第三态）
          /本单元填写（RATABLEJSON 蓝勾；默认全勾=全值可评，取消部分=白名单，全取消=只看不填空条目），
          两列独立、可重叠；列头全选框带半选态；锁行时动态行不可增删-->
      <Farm_dialog_section
        v-if="form.evaltype !== '7' && (groupGitems.length > 0 || deadRatableKeys.length > 0 || showUnitOptions.length > 0)">
        <template #title>
          <span class="fds-title-text">指标填写模式</span>
          <el-tooltip placement="top" effect="light">
            <template #content>
              <template v-if="isShared">
                <div>共评组全组共填一张表：「填写」勾哪些值，本评价人就能填哪些值；没勾的值不能填。</div>
                <div>「展示」勾哪些值，本评价人填表时就能以灰态看到这些值的<b>当前共填结果</b>（别人已填的最新值），但不能改。</div>
                <div>典型用法：指标含「自评」「点评」两个值时，给领导通道勾“展示=自评、填写=点评”，领导点评时即可看到本人已填的自评。</div>
                <div>两列相互独立、可重叠；某指标填写列全不勾=该指标本评价人只看不填，但整个通道至少要保留一个可填值，否则项目校验不通过。</div>
              </template>
              <template v-else>
                <div>「本单元填写」默认全部勾选=该评价人能填写每个指标的全部值；取消部分勾选=只填勾中的值（如领导只填「评分」，权重等不填）。</div>
                <div>某指标勾选全部取消=该指标本单元只看不填、不录入也不产出指标分（可与「只读回显」配合，边看前排边评其他指标）；但整个单元至少要保留一个可填值，否则项目校验不通过。</div>
                <div>卡内「只读回显」选了前排单元（可多选，全部带回）后，每个指标的矩阵中出现灰色「只读回显」列：</div>
                <div>勾选的值填表时以灰态只读展示前排填写（含动态行，DYNID 同行对齐）；两列勾选相互独立、可重叠（能边看自评分边打自己的分）。</div>
                <div>开启「锁定动态行」后动态行仅由前排带回、不可增删。</div>
              </template>
            </template>
            <el-icon class="field-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip>
          <el-tag v-if="deadRatableKeys.length > 0" size="small" type="danger" effect="plain">
            有失效配置待消解
          </el-tag>
        </template>

        <!--顶部设置条：前排只读回显（名单=同组位次在前的单元）+锁行。F7 共评组不做来源回显，整条隐藏-->
        <div v-if="showUnitOptions.length > 0 && !isShared" class="rt-toolbar">
          <div class="rt-toolbar__row">
            <span class="rt-toolbar__label">只读回显</span>
            <el-select v-model="form.showunits" multiple filterable collapse-tags collapse-tags-tooltip
              class="rt-toolbar__select" placeholder="可只读回显的前面单元（可多选，全部带回）"
              @change="onShowUnitsChange">
              <el-option v-for="o in showUnitOptions" :key="o.value" :value="o.value" :label="o.label" />
            </el-select>
          </div>
          <div class="rt-toolbar__tip">本评价人填表时以只读形式看到前面单元的评价值</div>
          <div v-if="form.showunits.length > 0 && hasDynamicGitem" class="rt-toolbar__row">
            <span class="rt-toolbar__label">锁定动态行</span>
            <el-switch v-model="rowLockModel" />
            <span class="rt-toolbar__tip-inline">开启后本单元不能增删动态指标的行，行由前排回显单元带出</span>
          </div>
        </div>

        <!--F7 共评组：无前排单元概念，只读列恒在，说明其语义=看共填当前值-->
        <el-alert v-if="isShared" type="info" :closable="false" show-icon class="rt-shared-hint"
          title="「展示」勾选的值，本评价人填表时可看到别人已填的当前值（灰态、不可改）；「填写」才是本人能录入的值" />

        <!--指标权限矩阵子卡列表（全选胶囊在卡头，与下方勾选列同构网格对齐）-->
        <div class="rt-card" v-for="g in groupGitems" :key="g.id">
          <div class="rt-card__head" :class="{ 'rt-card__head--echo': hasEchoColumn }">
            <div class="rt-card__head-main">
              <span class="rt-card__name" :title="g.indname">{{ g.indname }}</span>
              <span class="rt-card__key">{{ g.indkey }}</span>
              <el-tag v-if="g.dynamicadd === '1'" size="small" type="info" effect="plain">动态行</el-tag>
            </div>
            <!--列全选胶囊（半选态表达"勾了一部分"）；2026-11-19 拍板展示列前置、填写列后置；
                填写列全空=只看不填，不再另挂标签-->
            <div v-if="hasEchoColumn" class="rt-card__head-cell rt-col--echo"
              :title="!isShared && form.showunits.length > 1 ? `${form.showunits.length} 个前排单元` : ''">
              <el-checkbox :model-value="echoColState(g).checked"
                :indeterminate="echoColState(g).indeterminate"
                @change="setEchoAll(g, !!$event)">
                <span class="rt-matrix__colname">{{ echoColLabel }}</span>
              </el-checkbox>
            </div>
            <div class="rt-card__head-cell rt-col--fill">
              <el-checkbox :model-value="fillColState(g).checked"
                :indeterminate="fillColState(g).indeterminate"
                @change="setFillAll(g, !!$event)">
                <span class="rt-matrix__colname">{{ fillColLabel }}</span>
              </el-checkbox>
            </div>
          </div>

          <div v-if="g.values.length === 0" class="rt-card__novals">该指标暂无可配置的值</div>
          <div v-else class="rt-matrix" :class="{ 'rt-matrix--echo': hasEchoColumn }">
            <!--值行：值名为主、技术 key 灰小字；两列勾选同行对齐（行 div display:contents 参与 grid）-->
            <div v-for="v in g.values" :key="v.valuekey" class="rt-matrix__row">
              <div class="rt-matrix__name">
                <span class="rt-matrix__vname" :title="v.name">{{ v.name }}</span>
                <span class="rt-matrix__vkey">{{ v.valuekey }}</span>
              </div>
              <!--展示列前置、填写列后置（与卡头胶囊同构对齐）-->
              <div v-if="hasEchoColumn" class="rt-matrix__cell rt-col--echo">
                <el-checkbox :model-value="(showvalue[g.id]?.values || []).includes(v.valuekey)"
                  @change="toggleIn(showvalue[g.id].values, v.valuekey, !!$event)" />
              </div>
              <div class="rt-matrix__cell rt-col--fill">
                <el-checkbox :model-value="(ratable[g.id]?.values || []).includes(v.valuekey)"
                  @change="toggleIn(ratable[g.id].values, v.valuekey, !!$event)" />
              </div>
            </div>
          </div>

          <!--失效勾选值（指标值定义已变更）：标签消解后才能保存-->
          <div v-if="deadValueKeysOf(g.id).length > 0 || deadEchoKeysOf(g.id).length > 0"
            class="rt-card__dead">
            <el-tag v-for="k in deadValueKeysOf(g.id)" :key="'f' + k" size="small" type="danger"
              effect="plain" closable @close="removeDeadValue(g.id, k)">
              填写「{{ k }}」已失效
            </el-tag>
            <el-tag v-for="k in deadEchoKeysOf(g.id)" :key="'e' + k" size="small" type="warning"
              effect="plain" closable @close="removeDeadEcho(g.id, k)">
              {{ isShared ? '展示' : '回显' }}「{{ k }}」已失效
            </el-tag>
          </div>
        </div>

        <!--失效挂接行（挂接已被删除；正常由删除挂接同事务清理，此处兜底历史数据）-->
        <div v-for="k in deadRatableKeys" :key="k" class="rt-card rt-card--dead">
          <el-icon class="rt-dead-icon"><WarningFilled /></el-icon>
          <span class="rt-dead-key">挂接 {{ k }}</span>
          <el-tag size="small" type="danger" effect="plain">该挂接已删除</el-tag>
          <el-button link type="danger" icon="Delete" @click="removeDeadGitem(k)">删除配置</el-button>
        </div>

        <!--通道整体无可填值：保存期允许（可配一半），项目校验拦截；即时红字提示-->
        <div v-if="groupGitems.length > 0 && !hasAnyFillable" class="rt-no-fillable">
          {{ isShared ? '本评价人' : '本单元' }}所有指标都被设为只看不填，项目校验将不通过：至少给一个指标保留勾选的可填值
        </div>

        <!--图例：灰=只读（环评=前排票值，共评=共填当前值）在前，蓝=本人填写计分在后，与矩阵列序一致；列出现时才有-->
        <div class="rt-legend" style="margin-bottom: 12px;">
          <span v-if="hasEchoColumn" class="rt-legend__item">
            <i class="rt-legend__box rt-legend__box--echo"></i>
            {{ isShared ? '勾选=灰态只读共填当前值（别人填的），本人不能改' : '勾选=灰态只读前排值，不计本单元分' }}
          </span>
          <span class="rt-legend__item">
            <i class="rt-legend__box rt-legend__box--fill"></i>勾选=本人录入、参与计分与必填校验
          </span>
        </div>
      </Farm_dialog_section>

      <!--③指标→评价人票分（先）：P4-F0 票内汇总，单实例/多评价人都适用，永远显示。
          计算顺序：每个评价人先按此规则把本组指标合成一张票分，再由下方"评价人汇总到单元"把多张票合成单元分。
          F7 共评组无票内层（ITEMAGG 后端钉 weighted_sum、FORMULAITEM 钉 NULL），整卡隐藏-->
      <Farm_dialog_section v-if="!isShared" title="指标汇总到评价人">
        <el-form-item label="汇总方式">
          <el-select v-model="form.itemagg" class="full">
            <el-option value="weighted_sum" label="按权重合计（指标权重生效）" />
            <el-option value="avg" label="取平均分（指标权重不参与）" />
            <el-option value="sum" label="累加（指标分直接相加，可为负）" />
            <el-option value="formula" label="公式（自定义指标汇总表达式）" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.itemagg === 'formula'" label="汇总公式">
          <PerfFormulaEditor ref="itemFormulaRef" v-model="form.formulaItem" scope="ITEM"
            :self="selfGroup" :child-groups="[]" :units="[]"
            :gitems="groupGitems" :param-keys="paramKeys" />
        </el-form-item>
        <div class="field-hint">
          每个评价人打分时，本单元各指标得分先按此规则合成该评价人的票分；
          公式变量只可引用 {ind.指标key}/{param.key}/{sheet.coef}
        </div>
      </Farm_dialog_section>

      <!--④评价人票分→单元分（后）：单实例类型（本人/直属上级/恰好一名指定人）只有一张票，
          聚合无意义，整卡隐藏（提交按 avg 恒等）-->
      <Farm_dialog_section v-if="multiRater" title="评价人汇总到单元">
      <el-form-item label="多人聚合">
        <el-select v-model="aggrConf.fn" class="full">
          <el-option v-for="a in UNIT_AGGR_OPTIONS" :key="a.value" :value="a.value" :label="a.label" />
        </el-select>
        <div class="aggr-params">
          <template v-if="aggrConf.fn === 'trimmean'">
            去掉最高、最低各
            <el-input-number v-model="aggrConf.n" :min="1" :max="2" :step="1"
              controls-position="right" size="small" class="aggr-num" />
            个（评价人数不足时按平均分计）
          </template>
          <template v-else-if="aggrConf.fn === 'count_ratio'">
            达标线：得分率 ≥
            <el-input-number v-model="aggrRatePct" :min="1" :max="100" :step="1" :precision="0"
              controls-position="right" size="small" class="aggr-num" />
            %（选项按档分归约为分数；单元分＝达标票占比×满分）
          </template>
        </div>
        <div class="field-hint">多个评价人的票分如何汇总成单元分（先有各评价人票分，再到此处合成）</div>
      </el-form-item>
      </Farm_dialog_section>
    </el-form>

    <!--三类选择器（岗位大写回调→小写 posts；职务同构；人员回调登录名数组）-->
    <Hrposition_choose_win ref="positionChooseRef" :choosehandle="onPositionsChosen" />
    <Hrduty_choose_win ref="dutyChooseRef" :choosehandle="onDutiesChosen" />
    <Localuser_choose ref="userChooseRef" :chooseHandle="onUsersChosen" />
  </Farm_section_dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//评价人单元新建/修改统一弹窗（P2-F3，2026-10-26 真机拍板）：七型评价人引用+降级/匿名/聚合/只读回显。
//F4b 增"指标填写模式"分区（RATABLEJSON 字段级共填：逐挂接圈定可填值+有前排时勾回显）。
//创建 POST /api/perfeunit 一步填全；编辑 PUT /{id}（unitkey/groupid 锁定）。
import { computed, nextTick, reactive, ref } from 'vue';
import { Lock, WarningFilled, InfoFilled } from '@element-plus/icons-vue';
import { ElMessageBox, ElNotification } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import type { DataQuery } from '@/types/commons/DataQuery';
import { buildWindjson, fetchWindowWarnings, nextShortCode, parseRatablejson, parseWindjson } from '../utils/perfproject';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import Hrduty_choose_win from '@/views/back_console/hr/hrsetting/components/hrduty_choose_win.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import PerfFormulaEditor from './perf_formula_editor.vue';
import {
  EVAL_TYPE_NAME, FAILSAFE_NAME, UNIT_AGGR_NAME, formatScope, isSharedGroup,
  parseUnitAggr, serializeUnitAggr,
  POOL_AGGR_NAME, OPTION_POOL_AGGRS, MISSING_POLICY_NAME,
  DEFAULT_TRIM_PCT, DEFAULT_RATE_PCT,
  parseExtractEvalRef, buildExtractEvalRef, countManagedValues,
  type GitemNode, type GroupNode, type RaterGroupNode, type RefIdName,
  type UnitAggrConf, type UnitNode, type GitemValueView,
  type ExtractItems, type ExtractValueConf,
} from '../utils/perfproject';
import { searchRegisters, type RegisterRow } from '../../perfdataregister/utils/perfdataregister';
import { SUBJECT_MAP } from '../../perfdataregister/utils/dictinarys';

/**只读回显选项（父组件按"同组位次在前"构造；空数组时整项隐藏）*/
interface ShowUnitOption { value: string; label: string }

const emit = defineEmits<{ (e: 'saved', groupId: string): void }>();

/**通道型选项：F7 共评组（宿主 GROUPTYPE=4）支持人工 1~5 与 7 型数据提取（F7-S4 放开）；
 * 6 型 360 角色组永久禁入普通组故不出现。
 * isShared 在 selfGroup 声明后定义（computed 惰性求值，闭包前向引用安全） */
const EVAL_TYPE_OPTIONS = computed(() =>
  Object.entries(EVAL_TYPE_NAME)
    .filter(([value]) => !(isShared.value && value === '6'))
    .map(([value, label]) => ({ value, label })));
const FAILSAFE_OPTIONS = Object.entries(FAILSAFE_NAME).map(([value, label]) => ({ value, label }));
const UNIT_AGGR_OPTIONS = Object.entries(UNIT_AGGR_NAME).map(([value, label]) => ({ value, label }));

const isOpen = ref(false);
const savingFlag = ref(false);
/**脏检查：与打开时的初始快照深比较（不用 watch 标志——弹窗内容首次 open 才挂载，
 * el-select/el-input-number 挂载回写会误判脏；快照法免疫挂载时序）*/
const snapshot = ref('');
const mode = ref<'add' | 'edit'>('add');
/**编辑态单元 id / 新建所挂评价组*/
const groupId = ref('');
/**所属考核项目（保存后静默体检取窗口警告 W14/W15 用）*/
const currentProjectId = ref('');
/**编辑回填的原单元（保存持久态移位等不涉及本弹窗）*/
const editing = ref<UnitNode | null>(null);
const showUnitOptions = ref<ShowUnitOption[]>([]);
/**本组挂接清单（F4b 指标填写模式分区数据源；values 由设计器 indicatorMap 快照补齐）*/
const groupGitems = ref<GitemNode[]>([]);
/**字段级共填编辑态：gitemId→{values}=本单元填写宇宙（RATABLEJSON）*/
const ratable = reactive<Record<string, { values: string[] }>>({});
/**回显字段编辑态：gitemId→{values}=只读看前排（P4-echo SHOWVALUEJSON；与 ratable 独立可重叠）*/
const showvalue = reactive<Record<string, { values: string[] }>>({});
/**动态指标是否存在（锁行开关显隐）*/
const hasDynamicGitem = computed(() => groupGitems.value.some((g) => g.dynamicadd === '1'));
const rowLockModel = computed({
  get: () => form.showrowlock === '1',
  set: (v: boolean) => { form.showrowlock = v ? '1' : '0'; },
});

/*---------------- F6-5 数据提取规则（7 型 EVALREF v3；A12 同构矩阵） ----------------*/
const POOL_AGGR_OPTIONS = Object.entries(POOL_AGGR_NAME).map(([value, label]) => ({ value, label }));
/**F7-S4：共评 7 型无单元权重可分摊，不提供 skip（后端保存/发布双闸同尺硬拦）*/
const missingOptions = computed(() =>
  Object.entries(MISSING_POLICY_NAME)
    .filter(([value]) => !(isShared.value && value === 'skip'))
    .map(([value, label]) => ({ value, label })));
/**gitemId→valuekey→值级配置；未出现在 Map 内=未接管（留人工评价）*/
const extractItems = reactive<ExtractItems>({});
/**坐标键 indid|valuekey → 启用注册行（同坐标多主体注册行由后端合并取数，UI 全量标签展示）*/
const registerCache = reactive<Record<string, RegisterRow[]>>({});
const registerLoading = ref(false);

/**提取卡只处理计分值（佐证值 isassist=1 不参与系统取数）*/
const scorableValues = (g: GitemNode): GitemValueView[] =>
  (g.values ?? []).filter((v) => v.isassist !== '1');
/**有可配置计分值的指标才出卡*/
const extractGitems = computed(() => groupGitems.value.filter((g) => scorableValues(g).length > 0));
/**F7-S4：共评 7 型首刀不接管动态指标（系统取数仅产静态行，动态行建行权在第一位人工通道；后端双闸同拦）*/
const dynamicExtractBlocked = (g: GitemNode): boolean =>
  isShared.value && form.evaltype === '7' && g.dynamicadd === '1';
const coordKey = (indid: string, valuekey: string) => `${indid}|${valuekey}`;
const registerOptions = (indid: string, valuekey: string): RegisterRow[] =>
  registerCache[coordKey(indid, valuekey)] ?? [];
const subjectText = (code: string) => SUBJECT_MAP[code] ?? code;
/**坐标下任一注册行为僵尸（指标值定义已失效）→状态标黄提示，明细在 hover 内红标 */
const hasZombieRegister = (indid: string, vkey: string) =>
  registerOptions(indid, vkey).some((r) => r.ZOMBIE === '1');

const isManaged = (gid: string, vkey: string) => !!extractItems[gid]?.[vkey];
/**仅在已接管行调用（模板 v-if 已护）；惰性建层保响应式*/
const conf = (gid: string, vkey: string): ExtractValueConf => {
  if (!extractItems[gid]) { extractItems[gid] = {}; }
  return extractItems[gid][vkey];
};
const managedTotal = computed(() => countManagedValues(extractItems));

const defaultAggrFn = (valuetype: string) => (valuetype === '11' ? 'last' : 'sum');
const makeConf = (v: GitemValueView, prev?: ExtractValueConf): ExtractValueConf => ({
  aggrFn: prev?.aggrFn ?? defaultAggrFn(v.valuetype),
  trimPct: prev?.aggrFn === 'trimmean' ? (prev.trimPct ?? DEFAULT_TRIM_PCT) : null,
  ratePct: prev?.aggrFn === 'count_ratio' ? (prev.ratePct ?? DEFAULT_RATE_PCT) : null,
  missing: prev?.missing ?? 'block',
  defval: prev?.defval ?? null,
});
const toggleManaged = (g: GitemNode, v: GitemValueView, checked: boolean) => {
  if (!extractItems[g.id]) { extractItems[g.id] = {}; }
  if (checked) {
    extractItems[g.id][v.valuekey] = makeConf(v, extractItems[g.id][v.valuekey]);
  } else {
    delete extractItems[g.id][v.valuekey];
  }
};
const setGitemAll = (g: GitemNode, checked: boolean) => {
  if (!extractItems[g.id]) { extractItems[g.id] = {}; }
  for (const v of scorableValues(g)) {
    if (checked) {
      extractItems[g.id][v.valuekey] = makeConf(v, extractItems[g.id][v.valuekey]);
    } else {
      delete extractItems[g.id][v.valuekey];
    }
  }
};
const gitemCheckState = (g: GitemNode): { checked: boolean; indeterminate: boolean } => {
  const vals = scorableValues(g);
  const managed = vals.filter((v) => isManaged(g.id, v.valuekey)).length;
  return { checked: managed === vals.length, indeterminate: managed > 0 && managed < vals.length };
};
/**选项型仅 last/count_ratio（后端 PerfAggrEnum.OPTION_ALLOWED 同集），其余型给十词*/
const aggrOptions = (valuetype: string) =>
  valuetype === '11' ? POOL_AGGR_OPTIONS.filter((o) => OPTION_POOL_AGGRS.includes(o.value)) : POOL_AGGR_OPTIONS;
const onAggrFnChange = (gid: string, vkey: string) => {
  const c = conf(gid, vkey);
  c.trimPct = c.aggrFn === 'trimmean' ? (c.trimPct ?? DEFAULT_TRIM_PCT) : null;
  c.ratePct = c.aggrFn === 'count_ratio' ? (c.ratePct ?? DEFAULT_RATE_PCT) : null;
};
const parseOptionList = (raw: string | null): { label: string; value: string }[] => {
  if (!raw) { return []; }
  try { return JSON.parse(raw) as { label: string; value: string }[]; } catch { return []; }
};
const defvalPlaceholder = (v: GitemValueView): string => {
  const range = [v.minval != null ? `下限${v.minval}` : '', v.maxval != null ? `上限${v.maxval}` : '']
    .filter(Boolean).join('，');
  return range ? `默认值（${range}）` : '默认值';
};
/**默认值就地校验（与后端 PerfExtractRules.checkDefval 同口径的前端预检）*/
const defvalError = (g: GitemNode, v: GitemValueView): string => {
  if (!isManaged(g.id, v.valuekey)) { return ''; }
  const c = conf(g.id, v.valuekey);
  if (c.missing !== 'defval') { return ''; }
  if (c.defval == null || c.defval === '') { return '默认值必填'; }
  if (v.valuetype !== '11') {
    const n = Number(c.defval);
    if (Number.isNaN(n)) { return '默认值须为数字'; }
    if (v.minval != null && n < v.minval) { return `不能低于下限 ${v.minval}`; }
    if (v.maxval != null && n > v.maxval) { return `不能高于上限 ${v.maxval}`; }
  }
  return '';
};

/**加载本组全部坐标的启用注册行（注册行不进 EVALREF，仅用于数据源存在性校验与标签展示）*/
const loadRegisterCache = async () => {
  const coords = new Set<string>();
  for (const g of extractGitems.value) {
    for (const v of scorableValues(g)) { coords.add(coordKey(g.indid, v.valuekey)); }
  }
  registerLoading.value = true;
  try {
    for (const key of coords) {
      const [indid, valuekey] = key.split('|');
      const query: DataQuery = {
        page: 1,
        pageSize: 100,
        rules: [
          { key: 'INDID', value: indid, compara: '=' },
          { key: 'VALUEKEY', value: valuekey, compara: '=' },
          { key: 'STATE', value: '1', compara: '=' },
        ],
      };
      try {
        const res = await searchRegisters(query);
        registerCache[key] = (res?.data ?? []) as RegisterRow[];
      } catch {
        registerCache[key] = [];
      }
    }
  } finally {
    registerLoading.value = false;
  }
};
const resetExtractState = () => {
  Object.keys(extractItems).forEach((k) => delete extractItems[k]);
  Object.keys(registerCache).forEach((k) => delete registerCache[k]);
};

const positionChooseRef = ref<InstanceType<typeof Hrposition_choose_win>>();
const dutyChooseRef = ref<InstanceType<typeof Hrduty_choose_win>>();
const userChooseRef = ref<InstanceType<typeof Localuser_choose>>();

const form = reactive({
  name: '',
  unitkey: '',
  evaltype: '1',
  failsafe: '2',
  anonymous: '0',
  weight: null as number | null,
  showunits: [] as string[],
  //P4-F0：票内汇总（指标→本单元票），从评价组下沉
  itemagg: 'weighted_sum',
  formulaItem: '' as string,
  //P4-echo：锁行（动态指标禁增删，仅回显行）
  showrowlock: '0',
  //F2c-1：评价窗口两格（编辑态正负整数，提交时归 D±N；两空=不配窗）
  windStart: '',
  windEnd: '',
});
/**只读回显选中的前排单元名（定义期前置约束预览，D-23）*/
const prereqNames = computed(() =>
  form.showunits
    .map((k) => showUnitOptions.value.find((o) => o.value === k)?.label)
    .filter((n): n is string => !!n));
/**ITEM 公式编辑器引用（formula 时校验）*/
const itemFormulaRef = ref<InstanceType<typeof PerfFormulaEditor>>();
/**公式编辑器 self（所属评价组节点；ITEM 场景仅取其挂接，给最小节点即可）*/
const selfGroup = ref<GroupNode | null>(null);
/**F7 共评组（宿主 GROUPTYPE=4）：限人工通道 1~5、隐藏票内/回显字段，后端白名单兜底中性值 */
const isShared = computed(() => isSharedGroup(selfGroup.value?.grouptype));
/**只读列是否出现：环评组=选了前排回显单元（SHOWUNITS）；共评组=恒出现，语义为“看共填当前值”（N19 只读展示槽） */
const hasEchoColumn = computed(() => isShared.value || form.showunits.length > 0);
/**共评组无“单元”概念，列名精简为 填写/展示；环评组保留 本单元填写/只读回显 */
const fillColLabel = computed(() => (isShared.value ? '填写' : '本单元填写'));
const echoColLabel = computed(() => (isShared.value ? '展示' : '只读回显'));
/**项目参数声明 key 集（由设计器传入，公式 {param.x} 校验用）*/
const paramKeys = ref<Set<string>>(new Set());
/**多人聚合配置（P2-15：trimmean 带 N、count_ratio 带得分率阈值）*/
const aggrConf = reactive<UnitAggrConf>({ fn: 'avg', n: 1, rate: 0.8 });
/**达标率阈值的百分数编辑态（1~100；存储 rate=百分数/100）*/
const aggrRatePct = computed({
  get: () => Math.round((aggrConf.rate ?? 0.8) * 100),
  set: (v: number) => { aggrConf.rate = (v || 80) / 100; },
});
/**按型解析的 EVALREF 编辑态（切型时各自独立，只提交当前型那一份；
 * 6 型 raterGroupId 引用项目级360组；7 型规则矩阵在 extractItems，无独立名称字段）*/
const editRef = reactive({
  posts: [] as RefIdName[],
  duties: [] as RefIdName[],
  users: [] as string[],
  raterGroupId: '',
});
const userNameMap = reactive<Record<string, string>>({});

/**项目内360评价人组（6 型选择数据源；打开弹窗时按项目加载）*/
const raterGroups = ref<RaterGroupNode[]>([]);
const selectedRaterGroup = computed(() =>
  raterGroups.value.find((rg) => rg.id === editRef.raterGroupId) || null);
const loadRaterGroups = async (pid: string) => {
  if (!pid) { raterGroups.value = []; return; }
  try {
    const resp = await farm2Request.submit('api/perfratergroup/query',
      RequestTypeEnum.post, undefined, { projectid: pid });
    raterGroups.value = (resp.data as RaterGroupNode[]) || [];
  } catch {
    raterGroups.value = [];
  }
};

/**1/2/5 身份确定禁匿名；7 数据提取是系统票，匿名词义无意义同样隐藏*/
const anonymousForbidden = computed(() => ['1', '2', '5', '7'].includes(form.evaltype));
const anonymousModel = computed({
  get: () => form.anonymous === '1',
  set: (v: boolean) => { form.anonymous = v ? '1' : '0'; },
});
/**解析失败显隐：本人/直属上级无需解析（隐藏）；7型系统取数无此语义（隐藏）；其余型显示*/
const failsafeVisible = computed(() => ['3', '4', '5', '6'].includes(form.evaltype));
/**是否可能多评价人：本人/直属上级恒 1 人；指定人恰好选 1 人也算单实例；
 *  岗位/职务可能多人任职、360组天然多人；7型单系统票无多票聚合*/
const multiRater = computed(() => {
  if (form.evaltype === '1' || form.evaltype === '2' || form.evaltype === '7') { return false; }
  if (form.evaltype === '5') { return editRef.users.length !== 1; }
  return true;
});
/**失败选项：360组无"回退上级"语义，只给跳过/转人工；3/4/5 型三项全有*/
const failsafeOptions = computed(() =>
  form.evaltype === '6'
    ? FAILSAFE_OPTIONS.filter((f) => f.value !== '2')
    : FAILSAFE_OPTIONS);

/**当前全部可编辑状态的序列化（脏检查唯一依据）*/
const stateJson = () => JSON.stringify({
  f: {
    name: form.name, unitkey: form.unitkey, evaltype: form.evaltype, failsafe: form.failsafe,
    anonymous: form.anonymous, weight: form.weight, showunits: form.showunits,
    itemagg: form.itemagg, formulaItem: form.formulaItem,
    showrowlock: form.showrowlock, windStart: form.windStart, windEnd: form.windEnd,
  },
  a: { fn: aggrConf.fn, n: aggrConf.n, rate: aggrConf.rate },
  r: {
    posts: editRef.posts, duties: editRef.duties, users: editRef.users,
    raterGroupId: editRef.raterGroupId,
  },
  e: { name: form.name, items: extractItems },
  t: ratable,
  sv: showvalue,
});
const captureSnapshot = () => { snapshot.value = stateJson(); };
const dirty = computed(() => isOpen.value && stateJson() !== snapshot.value);

/*-------------------------------- 开关/回填 --------------------------------*/
/**项目内现有全部单元 key（短码 u### 生成用，R28）*/
const projectUnitKeys = ref<string[]>([]);

/**新建：group=所挂评价组；otherUnits=同组现有单元（新单元落末位，它们都在前）；
   firstInGroup=组内首个单元（默认权重 100）；unitKeys=项目内全部 UNITKEY；
   gitems=本组挂接清单（F4b 指标填写模式分区）*/
const openAdd = (group: GroupNode, otherUnits: ShowUnitOption[], firstInGroup: boolean,
  unitKeys: string[], gitems: GitemNode[], projectParamKeys: Set<string> = new Set()) => {
  mode.value = 'add';
  groupId.value = group.id;
  currentProjectId.value = group.projectid;
  editing.value = null;
  showUnitOptions.value = otherUnits;
  projectUnitKeys.value = unitKeys;
  groupGitems.value = gitems;
  selfGroup.value = group;
  paramKeys.value = projectParamKeys;
  initRatable(null);
  initShowvalue(null, false);
  resetForm({
    name: '', unitkey: nextShortCode(unitKeys, 'u'), evaltype: '1', failsafe: '2', anonymous: '0',
    //F7 共评组无单元权重，WEIGHT 恒 null，不套环评组“首单元默认 100”
    weight: !isSharedGroup(group.grouptype) && firstInGroup ? 100 : null,
    showunits: [],
    itemagg: 'weighted_sum', formulaItem: '', showrowlock: '0', windStart: '', windEnd: '',
  } as typeof form);
  Object.assign(aggrConf, { fn: 'avg', n: 1, rate: 0.8 });
  loadRaterGroups(group.projectid);
  loadRegisterCache();//7 型提取卡数据源（切到 7 型时 onTypeChange 也会补拉）
  isOpen.value = true;
  captureSnapshot();
  nextTick(captureSnapshot);//子组件挂载可能规范化值，以挂载后为准
};

/**编辑：unit=已存单元；otherUnits=同组位次在本单元之前的单元；gitems=本组挂接清单（F4b）；
   owner=所属评价组节点（P4-F0 ITEM 公式 self）；projectParamKeys=项目参数 key 集*/
const openEdit = (unit: UnitNode, otherUnits: ShowUnitOption[], gitems: GitemNode[],
  owner: GroupNode | null = null, projectParamKeys: Set<string> = new Set()) => {
  mode.value = 'edit';
  groupId.value = unit.groupid;
  currentProjectId.value = unit.projectid;
  editing.value = unit;
  showUnitOptions.value = otherUnits;
  groupGitems.value = gitems;
  selfGroup.value = owner;
  paramKeys.value = projectParamKeys;
  initRatable(unit.ratablejson);
  const editShowUnits = unit.showunits ? (JSON.parse(unit.showunits) as string[]) : [];
  initShowvalue(unit.showvaluejson, editShowUnits.length > 0);
  const wind = parseWindjson(unit.windjson);
  resetForm({
    name: unit.name, unitkey: unit.unitkey, evaltype: unit.evaltype, failsafe: unit.failsafe,
    anonymous: unit.anonymous, weight: unit.weight,
    showunits: editShowUnits,
    itemagg: unit.itemagg || 'weighted_sum', formulaItem: unit.formulaItem ?? '',
    showrowlock: unit.showrowlock === '1' ? '1' : '0', windStart: wind.start, windEnd: wind.end,
  });
  loadRaterGroups(unit.projectid);
  loadRegisterCache();//7 型提取卡数据源（编辑态回填后即可展示标签）
  //聚合参数回填（裸值或 JSON）
  const aggr = parseUnitAggr(unit.unitaggr);
  Object.assign(aggrConf, { fn: aggr.fn, n: aggr.n ?? 1, rate: aggr.rate ?? 0.8 });
  //当前型 EVALREF 回填
  if (unit.evalref && unit.evalref !== 'NONE') {
    try {
      const o = JSON.parse(unit.evalref);
      if (unit.evaltype === '3') { editRef.posts = o.posts || []; }
      if (unit.evaltype === '4') { editRef.duties = o.duties || []; }
      if (unit.evaltype === '5') {
        editRef.users = o.users || [];
        loadUserNames(editRef.users);
      }
      if (unit.evaltype === '6') {
        editRef.raterGroupId = o.raterGroupId || '';
      }
      if (unit.evaltype === '7') {
        //F6-5：v3 形态回填接管矩阵；旧 {name} 注记形态由 parse 宽容回空 items。
        //name 不再有独立编辑态，保存时统一取单元名称（parseExtractEvalRef 仅留作工具兼容）
        const parsed = parseExtractEvalRef(unit.evalref);
        Object.assign(extractItems, parsed.items);
      }
    } catch (e) {
      notice.byError('评价人配置解析失败：' + (e as Error).message);
    }
  }
  isOpen.value = true;
  captureSnapshot();
  nextTick(captureSnapshot);//子组件挂载可能规范化值，以挂载后为准
};

const resetForm = (vals: typeof form) => {
  Object.assign(form, vals);
  editRef.posts = []; editRef.duties = []; editRef.users = [];
  editRef.raterGroupId = '';
  resetExtractState();
};

/*---------------- F4b：字段级共填编辑态 ----------------*/
/**失效挂接键（ratable 有、本组挂接清单无；红行消解后才能保存）*/
const deadRatableKeys = computed(() => Object.keys(ratable)
  .filter((k) => !groupGitems.value.some((g) => g.id === k)));
/**某挂接下失效勾选值（指标值定义已变更）*/
const deadValueKeysOf = (gitemId: string): string[] => {
  const g = groupGitems.value.find((x) => x.id === gitemId);
  if (!g) { return []; }
  return (ratable[gitemId]?.values || [])
    .filter((k) => !g.values.some((v) => v.valuekey === k));
};
const removeDeadValue = (gitemId: string, vkey: string) => {
  const entry = ratable[gitemId];
  if (!entry) { return; }
  entry.values = entry.values.filter((k) => k !== vkey);
};
/**回显排的失效勾选（值定义已删）*/
const deadEchoKeysOf = (gitemId: string): string[] => {
  const g = groupGitems.value.find((x) => x.id === gitemId);
  if (!g) { return []; }
  return (showvalue[gitemId]?.values || [])
    .filter((k) => !g.values.some((v) => v.valuekey === k));
};
const removeDeadEcho = (gitemId: string, vkey: string) => {
  const entry = showvalue[gitemId];
  if (!entry) { return; }
  entry.values = entry.values.filter((k) => k !== vkey);
};
const removeDeadGitem = (gitemId: string) => { delete ratable[gitemId]; };

/**初始化共填编辑态（2026-11-04 三态拍板，勾选说实话）：
 *  存量有键=按存量回填（空数组=只看不填，渲染全不勾）；存量缺键=未配置限制=默认全勾；
 *  失效挂接键（存量有、本组清单无）保留红行待消解。旧数据里的 echo 键忽略（回显归 SHOWUNITS）。*/
const initRatable = (ratablejson: string | null) => {
  storedRatableRaw.value = ratablejson || '';
  Object.keys(ratable).forEach((k) => delete ratable[k]);
  const stored = parseRatablejson(ratablejson);
  for (const g of groupGitems.value) {
    const hit = stored[g.id];
    ratable[g.id] = {
      values: hit ? [...hit.values] : g.values.map((v) => v.valuekey),
    };
  }
  for (const k of Object.keys(stored)) {
    if (!groupGitems.value.some((g) => g.id === k)) {
      ratable[k] = { values: [...stored[k].values] };
    }
  }
};

/**该挂接当前勾选的活值 key（失效红值不计入）*/
const liveSelectedOf = (g: GitemNode): string[] => {
  const selected = ratable[g.id]?.values || [];
  return g.values.map((v) => v.valuekey).filter((k) => selected.includes(k));
};
/**只看不填：指标有值定义，但填写排一个活值都没勾（引擎空集合=不产出项分）*/
const isViewOnly = (g: GitemNode): boolean =>
  g.values.length > 0 && liveSelectedOf(g).length === 0;
/**单元整体是否还有可填值（与 F6 同口径；任一指标非只看不填即可）*/
const hasAnyFillable = computed(() => groupGitems.value.some((g) => !isViewOnly(g)));

/*---------------- 权限矩阵：列全选态（含半选）/一键全选/单值切换 ----------------*/
/**勾选数组通用增删*/
const toggleIn = (arr: string[], key: string, on: boolean) => {
  const idx = arr.indexOf(key);
  if (on && idx < 0) { arr.push(key); }
  if (!on && idx >= 0) { arr.splice(idx, 1); }
};
/**列全选三态：全勾/半选/全不勾（只数活值；失效值不影响列头态）*/
const colState = (allKeys: string[], picked: string[]) => {
  const hit = allKeys.filter((k) => picked.includes(k)).length;
  return { checked: allKeys.length > 0 && hit === allKeys.length, indeterminate: hit > 0 && hit < allKeys.length };
};
const fillColState = (g: GitemNode) =>
  colState(g.values.map((v) => v.valuekey), ratable[g.id]?.values || []);
const echoColState = (g: GitemNode) =>
  colState(g.values.map((v) => v.valuekey), showvalue[g.id]?.values || []);
/**列头一键全选/全不勾：全选=活值全勾（顺带消解失效勾选）；全不勾=清空（填写列即只看不填）*/
const setFillAll = (g: GitemNode, on: boolean) => {
  const entry = ratable[g.id];
  if (entry) { entry.values = on ? g.values.map((v) => v.valuekey) : []; }
};
const setEchoAll = (g: GitemNode, on: boolean) => {
  const entry = showvalue[g.id];
  if (entry) { entry.values = on ? g.values.map((v) => v.valuekey) : []; }
};
/**开窗时的存量配置原串（宿主未传挂接清单时原样回传防静默清空，审查 L4）*/
const storedRatableRaw = ref('');

/**
 * 初始化回显字段编辑态（P4-echo）：本组全部挂接建条目；已配回填；
 * 已配回显单元但某挂接无存量条目=默认全勾（拍板：勾上前排即默认全部字段回显）。
 */
const initShowvalue = (raw: string | null, hasShowUnits: boolean) => {
  Object.keys(showvalue).forEach((k) => delete showvalue[k]);
  const stored = parseRatablejson(raw);
  for (const g of groupGitems.value) {
    const hit = stored[g.id];
    showvalue[g.id] = {
      values: hit ? [...hit.values]
        : (hasShowUnits ? g.values.map((v) => v.valuekey) : []),
    };
  }
};

/**勾选/取消前排单元：空→非空的瞬间，未手动配过的挂接默认全勾（全默认拍板）*/
const onShowUnitsChange = (keys: string[]) => {
  if (keys.length > 0) {
    for (const g of groupGitems.value) {
      const entry = showvalue[g.id];
      if (!entry || entry.values.length === 0) {
        showvalue[g.id] = { values: g.values.map((v) => v.valuekey) };
      }
    }
  } else {
    //取消全部前排：锁行必须关（后端也硬校）；回显勾选保留不清空，由后端归一为 null
    form.showrowlock = '0';
  }
};

/**序列化 SHOWVALUEJSON：形态同 RATABLEJSON；空返回空串（=清空）。
 * 环评组须先选前排单元（SHOWUNITS）才有回显；共评组无前排概念，只读展示槽独立生效（N19），不看 showunits*/
const buildShowvaluejson = (): string => {
  if (groupGitems.value.length === 0) { return ''; }
  if (!isShared.value && form.showunits.length === 0) { return ''; }
  const out: Record<string, { values: string[] }> = {};
  for (const g of groupGitems.value) {
    const entry = showvalue[g.id];
    if (entry && entry.values.length > 0) {
      out[g.id] = { values: [...entry.values] };
    }
  }
  return Object.keys(out).length > 0 ? JSON.stringify(out) : '';
};

/**序列化 RATABLEJSON（2026-11-04 三态拍板）：
 *  全勾（含无值定义指标）=未配置限制，折叠不输出；部分勾=白名单；全不勾=输出空数组（只看不填）。
 *  全组皆折叠→空串（=未配置=全值可评）。失效值不输出（validate 已拦红行，双保险）。
 *  宿主传空挂接清单且存量非空=数据链路异常，原样回传存量（不静默清空）*/
const buildRatablejson = (): string => {
  if (groupGitems.value.length === 0) {
    //纯宿主未传挂接清单（编辑态无失效键）=数据链路异常，原样回传不静默清空；
    //若红行已被用户全部「删除配置」消解（ratable 已空），输出空串放行，避免死循环
    return Object.keys(ratable).length === 0 ? '' : storedRatableRaw.value;
  }
  const out: Record<string, { values: string[] }> = {};
  for (const g of groupGitems.value) {
    const entry = ratable[g.id];
    if (!entry) { continue; }
    const allKeys = g.values.map((v) => v.valuekey);
    const selected = allKeys.filter((k) => entry.values.includes(k));
    if (selected.length === allKeys.length) { continue; }//全勾=缺省=全值可评，折叠
    out[g.id] = { values: selected };//部分勾=白名单；空=只看不填（空条目合法化存储）
  }
  return Object.keys(out).length > 0 ? JSON.stringify(out) : '';
};

/*-------------------------------- 选择器回调 --------------------------------*/
const onPositionsChosen = (rows: { ID: string; NAME: string }[]) => {
  for (const r of rows) {
    if (!editRef.posts.some((p) => p.id === r.ID)) {
      editRef.posts.push({ id: r.ID, name: r.NAME });
    }
  }
};
const onDutiesChosen = (rows: RefIdName[]) => {
  for (const r of rows) {
    if (!editRef.duties.some((d) => d.id === r.id)) {
      editRef.duties.push({ id: r.id, name: r.name });
    }
  }
};
const onUsersChosen = (logins: string[]) => {
  for (const login of logins) {
    if (!editRef.users.includes(login)) { editRef.users.push(login); }
  }
  loadUserNames(logins);
};
const removeRef = (key: 'posts' | 'duties', id: string) => {
  const list = editRef[key];
  const idx = list.findIndex((x) => x.id === id);
  if (idx >= 0) { list.splice(idx, 1); }
};
const removeLogin = (login: string) => {
  const idx = editRef.users.indexOf(login);
  if (idx >= 0) { editRef.users.splice(idx, 1); }
};

/**指定人姓名反查（人数少逐个等值查；查不到回退登录名）*/
const loadUserNames = (logins: string[]) => {
  for (const login of logins) {
    if (userNameMap[login]) { continue; }
    farm2Request.search('api/localuser/query',
      { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: login, compara: '=' }] }, undefined)
      .then((result: DataResult) => {
        const row = (result.data as { NAME?: string }[])[0];
        if (row?.NAME) { userNameMap[login] = row.NAME; }
      }).catch(() => { /*回退登录名*/ });
  }
};

/*-------------------------------- 类型切换/校验/保存 --------------------------------*/
const onTypeChange = (v: string) => {
  //不相容项即时归一（最终以后端同口径校验为准）
  if (v === '6' && form.failsafe === '2') { form.failsafe = '1'; }
  if (v === '7') {
    form.failsafe = '1'; form.anonymous = '0';//7型无解析失败/匿名语义，隐藏项落默认
    loadRegisterCache();//首次切到 7 型补拉数据源
  }
  if (['1', '2'].includes(v)) { form.failsafe = '2'; }//隐藏项落默认值（回退直属上级对本人/上级型无作用）
  if (['1', '2', '5'].includes(v)) { form.anonymous = '0'; }
};

const genKey = () => { form.unitkey = nextShortCode(projectUnitKeys.value, 'u'); };

const buildEvalRef = (): string => {
  switch (form.evaltype) {
    case '1':
    case '2':
      return 'NONE';
    case '3':
      return JSON.stringify({ posts: editRef.posts });
    case '4':
      return JSON.stringify({ duties: editRef.duties });
    case '5':
      return JSON.stringify({ users: editRef.users });
    case '6':
      //组名冗余取自项目组列表（编辑态旧引用组被删时兜底引用 id，保存会被后端勾稽拦截）
      return JSON.stringify({
        raterGroupId: editRef.raterGroupId,
        name: selectedRaterGroup.value?.name || '',
      });
    case '7':
      //F6-5：EVALREF v3（name 自动取单元名称+items 值级配置）；数字型 defval 输出数字、选项型输出 opt 值
      return buildExtractEvalRef(form.name, extractItems, (gid, vkey) => {
        const v = groupGitems.value.find((g) => g.id === gid)?.values
          .find((x) => x.valuekey === vkey);
        return v?.valuetype !== '11';
      });
    default:
      return 'NONE';
  }
};

const validate = (): boolean => {
  if (!form.name.trim()) { notice.byError((isShared.value ? '评价人名称' : '单元名称') + '不能为空'); return false; }
  if (form.weight != null && (form.weight < 0 || form.weight > 100)) {
    notice.byError('单元权重须在 0~100 之间'); return false;
  }
  if (mode.value === 'add' && !/^[a-z][a-z0-9_]{1,15}$/.test(form.unitkey)) {
    notice.byError((isShared.value ? '评价人标识' : '单元标识') + '须小写字母开头的小写字母/数字/下划线（2~16位）');
    return false;
  }
  switch (form.evaltype) {
    case '3':
      if (editRef.posts.length === 0) { notice.byError('请至少选择 1 个上级岗位'); return false; }
      break;
    case '4':
      if (editRef.duties.length === 0) { notice.byError('请至少选择 1 个上级职务'); return false; }
      break;
    case '5':
      if (editRef.users.length === 0) { notice.byError('请至少选择 1 名指定人员'); return false; }
      break;
    case '6':
      if (!editRef.raterGroupId) { notice.byError('请选择一个360评价人组'); return false; }
      break;
    case '7':
      //规则名称已隐藏（真机拍板）：name 保存时自动取单元名称，这里只校验接管矩阵
      if (managedTotal.value === 0) {
        notice.byError('请至少接管一个计分值，否则项目校验不通过'); return false;
      }
      for (const g of extractGitems.value) {
        for (const v of scorableValues(g)) {
          if (!isManaged(g.id, v.valuekey)) { continue; }
          //F7-S4：共评 7 型两道限制与后端双闸同尺（动态指标/skip 策略）
          if (isShared.value && g.dynamicadd === '1') {
            notice.byError(`共评组数据提取暂不支持动态指标「${g.indname}」，请取消接管`); return false;
          }
          if (isShared.value && conf(g.id, v.valuekey).missing === 'skip') {
            notice.byError(`共评组数据提取不支持「跳过」策略，指标「${g.indname}」请改用拦住或给默认值`);
            return false;
          }
          if (registerOptions(g.indid, v.valuekey).length === 0) {
            notice.byError(`指标「${g.indname}」的值「${v.name}」尚无数据源，请先到数据注册页登记`);
            return false;
          }
          const c = conf(g.id, v.valuekey);
          if (c.aggrFn === 'trimmean' && (c.trimPct == null || c.trimPct < 0 || c.trimPct > 50)) {
            notice.byError(`指标「${g.indname}」去头尾百分比须在 0~50 之间`); return false;
          }
          if (c.aggrFn === 'count_ratio' && (c.ratePct == null || c.ratePct < 1 || c.ratePct > 100)) {
            notice.byError(`指标「${g.indname}」达标线须在 1~100 之间`); return false;
          }
          const dvErr = defvalError(g, v);
          if (dvErr) { notice.byError(`指标「${g.indname}」：${dvErr}`); return false; }
        }
      }
      break;
  }
  if (form.evaltype === '6' && form.failsafe === '2') {
    notice.byError('360评价人组不能回退直属上级'); return false;
  }
  if (anonymousForbidden.value && form.anonymous === '1') {
    notice.byError('本人/直属上级/指定人评价不能匿名'); return false;
  }
  if (!Object.keys(UNIT_AGGR_NAME).includes(aggrConf.fn)) {
    notice.byError('聚合方式非法'); return false;
  }
  if (aggrConf.fn === 'trimmean' && ![1, 2].includes(aggrConf.n ?? 1)) {
    notice.byError('去极值个数只允许 1 或 2'); return false;
  }
  if (aggrConf.fn === 'count_ratio'
    && (!(aggrConf.rate ?? 0.8) || (aggrConf.rate ?? 0.8) <= 0 || (aggrConf.rate ?? 0.8) > 1)) {
    notice.byError('达标率阈值须在 1%~100% 之间'); return false;
  }
  if (form.showunits.some((k) => !showUnitOptions.value.some((o) => o.value === k))) {
    notice.byError('只读回显只能选择本组中排在前面的单元'); return false;
  }
  if (form.showrowlock === '1' && form.showunits.length === 0) {
    notice.byError('「锁定动态行」必须先选择只读回显单元'); return false;
  }
  //F2c-1：评价窗口两格（同空=不配窗；同填且起≤止才合法，后端保存期还有全图依赖校验）
  if (buildWindjson(form.windStart, form.windEnd) === null) {
    notice.byError('评价窗口起止须为正负整数（相对考核结束日的天数偏移，两格同填或同空，且起偏移不能晚于止偏移）');
    return false;
  }
  //P4-F0：票内汇总枚举+公式校验
  if (!['weighted_sum', 'avg', 'sum', 'formula'].includes(form.itemagg)) {
    notice.byError('指标汇总方式非法'); return false;
  }
  if (form.itemagg === 'formula') {
    const ferr = itemFormulaRef.value?.validate();
    if (ferr) { notice.byError(ferr); return false; }
  }
  //F4b：字段级共填失效配置须消解后才能保存（同 E6/E7 红行口径）
  if (deadRatableKeys.value.length > 0) {
    notice.byError('指标填写模式存在已删除挂接的配置，请先删除红行再保存');
    return false;
  }
  for (const g of groupGitems.value) {
    if (deadValueKeysOf(g.id).length > 0) {
      notice.byError(`指标「${g.indname}」的填写配置含已失效的值，请先删除红标签再保存`);
      return false;
    }
    //回显勾选失效值（指标值定义已变更）同样拦保存
    const deadEcho = (showvalue[g.id]?.values || [])
      .filter((k) => !g.values.some((v) => v.valuekey === k));
    if (deadEcho.length > 0) {
      notice.byError(`指标「${g.indname}」的回显配置含已失效的值（${deadEcho.join('、')}），请先取消勾选`);
      return false;
    }
  }
  return true;
};

const saveSubmit = () => {
  if (!validate()) { return; }
  const payload = {
    groupid: groupId.value,
    unitkey: form.unitkey,
    name: form.name.trim(),
    evaltype: form.evaltype,
    evalref: buildEvalRef(),
    failsafe: form.failsafe,
    showunits: form.showunits.length > 0 ? JSON.stringify(form.showunits) : '',
    //单实例/数据提取类型没有聚合语义：隐藏时按 avg 恒等提交，避免库里残留 trimmean 等无意义配置
    unitaggr: multiRater.value ? serializeUnitAggr(aggrConf) : 'avg',
    //P4-F0：票内汇总下沉本单元
    itemagg: form.itemagg,
    formulaItem: form.itemagg === 'formula' ? form.formulaItem : '',
    anonymous: form.anonymous,
    weight: form.weight,
    //F4b 字段级共填（无有意义条目时提交空串=清空）
    ratablejson: buildRatablejson(),
    //P4-echo：回显字段+锁行
    showvaluejson: buildShowvaluejson(),
    showrowlock: form.showrowlock,
    //F2c-1：评价窗口（两空=空串，后端归一 NULL=不配窗）
    windjson: buildWindjson(form.windStart, form.windEnd) ?? '',
  };
  //F7 共评组（4）：隐藏字段后端白名单钉中性值/NULL，前端同口径覆盖防绕传（双保险）
  if (isShared.value) {
    payload.failsafe = '1';
    payload.anonymous = '0';
    payload.unitaggr = 'avg';
    payload.itemagg = 'weighted_sum';
    payload.formulaItem = '';
    payload.weight = null;
    payload.showunits = '';
    payload.showrowlock = '0';
  }
  const url = mode.value === 'add'
    ? 'api/perfeunit'
    : 'api/perfeunit/' + (editing.value?.id ?? '');
  const type = mode.value === 'add' ? RequestTypeEnum.post : RequestTypeEnum.put;
  farm2Request.submit(url, type, savingFlag, payload).then(async () => {
    notice.bySuccess(mode.value === 'add' ? '创建成功' : '已保存');
    const savedGroup = groupId.value;
    isOpen.value = false;
    emit('saved', savedGroup);
    //D-25：时序冲突/循环依赖不拦保存，保存后静默体检并以警告通知呈现（独立通知，不挤掉成功提示）
    const warnings = await fetchWindowWarnings(currentProjectId.value);
    if (warnings.length > 0) {
      ElNotification({
        title: `窗口配置提醒（${warnings.length}）`,
        message: warnings.slice(0, 3).map((m) => '· ' + m).join('\n')
          + (warnings.length > 3 ? `\n· 等 ${warnings.length} 条，详见「校验方案」` : ''),
        type: 'warning',
        duration: 6000,
        customClass: 'perf-window-warning',
      });
    }
  }).catch((msg: Error) => notice.byError(msg.message));
};

/*-------------------------------- 关闭（脏检查，规范件透传）--------------------------------*/
//受控源头 isOpen 自己置 false 保证必关（element 异步 done 在受控模式下不可靠），再调 done 走协议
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
.tag-block {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.num-sep {
  margin: 0 8px;
  color: var(--el-text-color-secondary);
}
.field-hint {
  width: 100%;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
  margin-top: 2px;
}
.field-hint-inline {
  margin-left: 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
/*F2c-1：评价窗口 D±N 两输入位（与设计器组面板旧样式同构，随窗口下沉搬入本组件）*/
.wind-pair {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}
.wind-input {
  flex: 1;
  min-width: 0;
}
.pair-label {
  flex: none;
  color: var(--el-text-color-secondary);
}
/*label 文字与信息图标垂直居中对齐（el-icon 为 inline svg，基线与文字不齐）*/
.wind-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.form-label-info {
  font-size: 13px;
  cursor: help;
  color: var(--el-text-color-secondary);
}
.form-label-info:hover {
  color: var(--el-color-primary);
}
.aggr-params {
  width: 100%;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.aggr-num {
  width: 110px;
}
/*---------------- 指标填写模式·权限矩阵（2026-11-04 重设计） ----------------*/
/*顶部设置条：回显单元选择+锁行*/
.rt-toolbar {
  background: var(--el-fill-color-light);
  border-radius: 8px;
  padding: 10px 12px 8px;
  margin-bottom: 12px;
}
.rt-shared-hint {
  margin-bottom: 12px;
}
.rt-toolbar__row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.rt-toolbar__label {
  flex: none;
  width: 72px;
  text-align: right;
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.rt-toolbar__select {
  flex: 1;
  min-width: 0;
}
.rt-toolbar__tip {
  margin: 4px 0 0 82px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.rt-toolbar__tip-inline {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/*指标子卡*/
.rt-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: #fff;
  margin-bottom: 10px;
  overflow: hidden;
}
/*卡头=与矩阵同构的网格（左信息+右 1~2 个 96px 全选胶囊列；无列间距），胶囊正对下方勾选列*/
.rt-card__head {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 96px;
  align-items: center;
  padding: 6px 12px;
  background: var(--el-fill-color-lighter);
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.rt-card__head--echo {
  grid-template-columns: minmax(0, 1fr) 96px 96px;
}
.rt-card__head-main {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
/*列全选胶囊：贴住的表头*/
.rt-card__head-cell {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 30px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
}
.rt-card__name {
  font-weight: 600;
  font-size: 13.5px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rt-card__key {
  flex: none;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
.rt-card__novals {
  padding: 10px 12px 12px;
  font-size: 12.5px;
  color: var(--el-text-color-placeholder);
}

/*权限矩阵：左值名自适应，右侧 1~2 个 96px 勾选列（列头在卡头）；
  不列间距，斑马纹整行贯通（间距留白靠值名格右内边距+勾选列宽）*/
.rt-matrix {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 96px;
  padding: 4px 12px 8px;
}
.rt-matrix--echo {
  grid-template-columns: minmax(0, 1fr) 96px 96px;
}
.rt-matrix__colname {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}
/*值行（display:contents 让单元格直接参与 grid；斑马纹铺该行全部格子，复选框列不断纹）*/
.rt-matrix__row {
  display: contents;
}
.rt-matrix__row:nth-child(odd) > * {
  background: var(--el-fill-color-lighter);
}
.rt-matrix__name {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
  padding: 6px 10px;
}
.rt-matrix__vname {
  font-size: 13px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rt-matrix__vkey {
  flex: none;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 11.5px;
  color: var(--el-text-color-placeholder);
}
.rt-matrix__cell {
  display: flex;
  align-items: center;
  justify-content: center;
}

/*只读回显列=灰勾（区别于本单元填写的主蓝勾）*/
.rt-col--echo :deep(.el-checkbox__input.is-checked .el-checkbox__inner),
.rt-col--echo :deep(.el-checkbox__input.is-indeterminate .el-checkbox__inner) {
  background-color: #909399;
  border-color: #909399;
}
.rt-col--echo :deep(.el-checkbox__input.is-focus .el-checkbox__inner),
.rt-col--echo :deep(.el-checkbox__inner:hover) {
  border-color: #a6a9ad;
}
.rt-col--echo :deep(.el-checkbox.is-checked .el-checkbox__label),
.rt-col--echo :deep(.el-checkbox.is-indeterminate .el-checkbox__label) {
  color: var(--el-text-color-regular);
}

/*失效值标签区*/
.rt-card__dead {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding: 8px 12px;
  border-top: 1px dashed var(--el-color-danger-light-5);
}
.rt-card--dead {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: var(--el-color-danger-light-9);
  border-color: var(--el-color-danger-light-5);
}
.rt-dead-icon {
  color: var(--el-color-danger);
}
.rt-dead-key {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
}
.rt-card--dead .el-button {
  margin-left: auto;
}

/*单元整体无可填值红字*/
.rt-no-fillable {
  margin: 0 2px 8px;
  font-size: 12.5px;
  color: var(--el-color-danger);
}

/*图例*/
.rt-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 20px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.rt-legend__item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.rt-legend__box {
  flex: none;
  width: 13px;
  height: 13px;
  border-radius: 3px;
}
.rt-legend__box--fill {
  background: var(--el-color-primary);
}
.rt-legend__box--echo {
  background: #909399;
}

/*---------------- F6-5 数据提取规则矩阵（etx- 前缀独立样式，视觉同构 rt-card） ----------------*/
.etx-empty {
  padding: 12px 4px;
  font-size: 12.5px;
  color: var(--el-text-color-placeholder);
}
.etx-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: #fff;
  margin-bottom: 10px;
  overflow: hidden;
}
.etx-card__head {
  display: grid;
  /*与矩阵同构 5 列：名称跨前 4 列，接管胶囊落第 5 列与默认值列对齐；状态/聚合/空值收窄，默认值留足*/
  grid-template-columns: minmax(150px, 1.2fr) minmax(80px, 0.5fr) minmax(132px, 0.9fr) minmax(124px, 0.9fr) minmax(150px, 1.15fr);
  align-items: center;
  padding: 6px 12px;
  background: var(--el-fill-color-lighter);
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.etx-card__head-main {
  grid-column: 1 / 5;
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.etx-card__head-cell {
  grid-column: 5;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 30px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
}
.etx-card__name {
  font-weight: 600;
  font-size: 13.5px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.etx-card__key {
  flex: none;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
.etx-card__novals {
  padding: 10px 12px 12px;
  font-size: 12.5px;
  color: var(--el-text-color-placeholder);
}
/*五列网格：计分值+状态（窄）+聚合+空值+默认值；行用 display:contents 参与网格，斑马纹整行贯通*/
.etx-matrix {
  display: grid;
  grid-template-columns: minmax(150px, 1.2fr) minmax(80px, 0.5fr) minmax(132px, 0.9fr) minmax(124px, 0.9fr) minmax(150px, 1.15fr);
  padding: 4px 12px 8px;
}
.etx-matrix__row {
  display: contents;
}
.etx-matrix__row--head > * {
  padding: 4px 8px;
}
.etx-matrix__row:nth-child(even) > * {
  background: var(--el-fill-color-lighter);
}
.etx-matrix__row--off .etx-matrix__name {
  opacity: 0.55;
}
.etx-matrix__name {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  padding: 6px 8px;
}
.etx-matrix__vname {
  font-size: 13px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.etx-matrix__vkey {
  flex: none;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 11.5px;
  color: var(--el-text-color-placeholder);
}
/*单元格内控件一律纵向排列（select 与参数/默认值/红字上下排，杜绝横向叠压）*/
.etx-matrix__cell {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  justify-content: center;
  gap: 4px;
  padding: 4px 8px;
  min-width: 0;
}
.etx-matrix__colname {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}
.etx-select {
  width: 100%;
  min-width: 0;
}
.etx-param-line {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  min-width: 0;
}
.etx-param {
  width: 92px;
  flex: none;
}
.etx-param-unit {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.etx-defval {
  width: 100%;
  min-width: 0;
}
/*状态标签：单行短胶囊，明细走 hover tooltip*/
.etx-status-tag {
  flex: none;
  cursor: help;
}
.etx-off-text {
  font-size: 12.5px;
  color: var(--el-text-color-placeholder);
}
.etx-row-error {
  width: 100%;
  font-size: 12px;
  line-height: 1.4;
  color: var(--el-color-danger);
}
.etx-no-managed {
  margin: 0 2px 8px;
  font-size: 12.5px;
  color: var(--el-color-danger);
}
.etx-legend {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>

<!--非 scoped：ElNotification/ElTooltip 挂载在 body，customClass/popperClass 不受 scoped 约束-->
<style>
.perf-window-warning .el-notification__content {
  white-space: pre-line;
  line-height: 1.6;
}
/*F6-5 数据关键字 hover 明细（el-tooltip teleport 到 body）*/
.etx-source-tip {
  max-width: 360px;
}
.etx-source-tip .etx-tip-title {
  font-weight: 600;
  margin-bottom: 4px;
}
.etx-source-tip .etx-tip-line {
  display: flex;
  align-items: center;
  gap: 6px;
  line-height: 1.6;
}
</style>

