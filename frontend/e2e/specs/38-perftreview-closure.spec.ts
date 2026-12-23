import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch } from '../helpers/api';
import { API_BASE, ACCOUNT } from '../helpers/env';
import {
  clearUserMenuCache, createTestUser, deleteTestUser, TEST_USER_PASSWORD,
} from '../helpers/etask';

type TraceRow = {
  stage?: string;
  mechanism?: string;
  groupId?: string;
  gitemId?: string;
  formula?: string | null;
  formulaBound?: string | null;
  formulaTemplate?: string | null;
  expression?: string | null;
  members?: unknown[];
};

type DrillView = {
  projectName?: string;
  cycleName?: string;
  scheme: {
    groups?: Array<{ id: string; name: string }>;
    gitems?: Array<{ id: string; indname?: string; name?: string }>;
  };
  result?: { output?: { traces?: TraceRow[] } };
};

type MatrixMember = {
  memberkey: string;
  name: string;
  missx: string;
  missy: string;
};

type MatrixView = {
  members: MatrixMember[];
  axisX: { bindCycle: boolean };
  axisY: { bindCycle: boolean };
};

type SelectedDrill = {
  member: MatrixMember;
  axis: 'X' | 'Y';
  drill: DrillView;
  sharedTrace?: TraceRow;
  customTrace?: TraceRow;
};

test('P6-1 收尾：真实浏览器回归标签、缺口表格与共评算分留痕', async ({ page }, testInfo) => {
  test.setTimeout(120000);
  const pageErrors: string[] = [];
  page.on('pageerror', (error) => pageErrors.push(error.message));

  await uiLogin(page);
  await page.goto('/system/perftreview');
  await expect(page.getByText('新建盘点项目', { exact: true })).toBeVisible();
  await expect(page.locator('.farm2-data-table tbody tr').first()).toBeVisible();

  const options = await apiFetch<Array<{ keyid: string; name: string }>>(
    page, 'GET', '/perftreview/tag/options');
  expect(options.some((item) => item.keyid === 'CORE_TALENT')).toBeTruthy();

  const projects = await apiFetch<{ data: Array<Record<string, unknown>> }>(
    page, 'POST', '/perftreview/query', { page: 1, pageSize: 100, rules: [] });
  const project = projects.data.find((row) => row.NAME === '测试人才盘点');
  expect(project, '开发库应保留真机验收项目“测试人才盘点”').toBeTruthy();
  const treviewId = String(project!.ID);

  await page.getByRole('button', { name: '查看矩阵', exact: true }).click();
  await expect(page.locator('.mx-name')).toHaveText('测试人才盘点');
  await expect(page.locator('.mx-card-wrap:visible').first()).toBeVisible();

  // 缺口抽屉必须在 opened 后真正渲染人员行，不能只显示顶部统计。
  const gaps = await apiFetch<{ rows: Array<{ name: string }> }>(
    page, 'GET', '/perftreview/matrix/gaps?treviewId=' + treviewId);
  await page.getByRole('button', { name: '缺口清单', exact: true }).click();
  const gapDrawer = page.getByRole('dialog', { name: '缺口与缺数清单', exact: true });
  await expect(gapDrawer.locator('.gp-root .el-table')).toBeVisible();
  const gapRows = gapDrawer.locator('.el-table__body-wrapper tbody tr:visible');
  await expect(gapRows).toHaveCount(gaps.rows.length);
  if (gaps.rows.length > 0) {
    await expect(gapRows.first()).toContainText(gaps.rows[0].name);
  }
  await gapDrawer.screenshot({ path: testInfo.outputPath('gap-drawer.png') });
  await page.keyboard.press('Escape');
  await expect(gapDrawer).toBeHidden();

  // 从真实结果中优先寻找多指标共评组；找不到时也保留一条可钻取样本做页面回归。
  const matrix = await apiFetch<MatrixView>(page, 'GET', '/perftreview/matrix/' + treviewId);
  let selected: SelectedDrill | null = null;
  outer: for (const member of matrix.members) {
    for (const axis of ['X', 'Y'] as const) {
      if (!(axis === 'X' ? matrix.axisX.bindCycle : matrix.axisY.bindCycle)) { continue; }
      if ((axis === 'X' ? member.missx : member.missy) !== '0') { continue; }
      try {
        const drill = await apiFetch<DrillView>(page, 'GET',
          `/perftreview/drill/sheet?treviewId=${treviewId}&memberKey=${member.memberkey}&axis=${axis}`);
        const traces = drill.result?.output?.traces || [];
        const sharedTrace = traces.find((trace) => trace.stage === 'group'
          && trace.formulaTemplate?.includes('{ind.') && (trace.members?.length || 0) > 1);
        if (!selected || sharedTrace) {
          selected = { member, axis, drill, sharedTrace };
        }
        if (sharedTrace) { break outer; }
      } catch {
        // 某个成员在单轴无考核表时尝试下一成员，最终以实际可钻取数据为准。
      }
    }
  }
  expect(selected, '名单中至少应有一条可钻取的已发布结果').toBeTruthy();
  const chosen = selected!;
  expect(chosen.drill.projectName).toBeTruthy();
  expect(chosen.drill.cycleName).toBeTruthy();

  const traces = chosen.drill.result?.output?.traces || [];
  const customFormulaTraces = traces.filter((trace) => trace.mechanism === 'score_formula');
  for (const trace of customFormulaTraces) {
    expect(trace.formulaTemplate ?? null, '自定义公式不得残留直录简单定义式').toBeNull();
    expect(trace.expression ?? null, '自定义公式不得残留直录简单计算式').toBeNull();
  }
  if (chosen.sharedTrace) {
    expect(chosen.sharedTrace.formulaTemplate).toContain('{weight.');
    expect(chosen.sharedTrace.formulaTemplate).not.toContain('×权重');
    expect(chosen.sharedTrace.expression).toMatch(/÷ \([^)]*\+/);
  }
  console.log('BROWSER_DRILL_CHECK', JSON.stringify({
    member: chosen.member.name,
    axis: chosen.axis,
    projectName: chosen.drill.projectName,
    cycleName: chosen.drill.cycleName,
    sharedTemplate: chosen.sharedTrace?.formulaTemplate,
    sharedExpression: chosen.sharedTrace?.expression,
    customFormulaTraceCount: customFormulaTraces.length,
  }));

  // 标签窗只读检查后立即取消，不修改现有贴标。
  await page.locator(`.mx-card-wrap[data-member-key="${chosen.member.memberkey}"]`).click();
  await expect(page.locator('.pd-dialog')).toBeVisible();
  await page.getByRole('button', { name: '编辑标签', exact: true }).click();
  const tagDialog = page.getByRole('dialog', { name: /^编辑人才标签/ });
  await expect(tagDialog.locator('.tt-option')).toHaveCount(options.length);
  await expect(tagDialog.locator('.tt-options')).toContainText('核心人才');
  await tagDialog.getByRole('button', { name: '取消', exact: true }).click();

  const axisRow = page.locator('.pd-drill-row').filter({ hasText: chosen.axis === 'X' ? '横轴' : '纵轴' });
  await axisRow.getByRole('button', { name: '查看得分树', exact: true }).click();
  await expect(page.locator('.pd-drill-source')).toContainText('绩效项目：');
  await expect(page.locator('.pd-drill-source')).toContainText('考核周期：');
  await expect(page.locator('.pd-drill-body .pdt-tree')).toBeVisible();
  await page.locator('.pd-drill-body').getByRole('button', { name: '全展开', exact: true }).click();

  if (chosen.sharedTrace) {
    const groupName = chosen.drill.scheme.groups?.find((group) => group.id === chosen.sharedTrace!.groupId)?.name;
    expect(groupName, '共评组留痕必须能映射回得分树节点').toBeTruthy();
    const groupNode = page.locator('.pd-drill-body .pdt-tree-node').filter({ hasText: groupName! }).first();
    await groupNode.locator('.pdt-line-link').click();
    const traceDialog = page.locator('.pst-dialog:visible');
    await expect(traceDialog).toBeVisible();
    await expect(traceDialog).toContainText('原始公式');
    await expect(traceDialog).toContainText('计算式（代入本次实际取值）');
    expect(await traceDialog.locator('.pst-seg[title^="{weight."]').count()).toBeGreaterThanOrEqual(2);
    const formulaText = await traceDialog.locator('.pst-sec').filter({ hasText: '原始公式' }).innerText();
    expect(formulaText).not.toContain('×权重');
    expect(formulaText).not.toContain('(权重+权重)');
    const expressionText = await traceDialog.locator('.pst-sec')
      .filter({ hasText: '计算式（代入本次实际取值）' }).innerText();
    expect(expressionText).toMatch(/÷ \([^)]*\+/);
    await traceDialog.screenshot({ path: testInfo.outputPath('shared-group-trace.png') });
  } else {
    await page.locator('.pd-drill-body').screenshot({ path: testInfo.outputPath('drill-tree.png') });
    console.log('BROWSER_DRILL_CHECK 未找到多指标共评组，已完成通用钻取页面回归；共评专项由单测覆盖。');
  }

  expect(pageErrors).toEqual([]);
});

test('P6-1 收尾：非空缺口清单真实渲染并在测试后清理', async ({ page }, testInfo) => {
  const projectName = 'e2e_人才盘点缺口回归';
  await uiLogin(page);
  await removeTreviewsByName(page, projectName);

  const axis = JSON.stringify({
    bindCycle: false,
    cycleId: 'NONE',
    gradePool: [],
    bins: [
      { binName: '高', bindGrades: [], quotaType: '0', sortCode: 1 },
      { binName: '低', bindGrades: [], quotaType: '0', sortCode: 2 },
    ],
  });
  let created = false;
  try {
    await apiFetch<string>(page, 'POST', '/perftreview/add', {
      name: projectName,
      note: '浏览器自动化临时夹具，测试后自动清理',
      cyclexid: 'NONE',
      cycleyid: 'NONE',
      axisxjson: axis,
      axisyjson: axis,
      scopesnapjson: JSON.stringify({ orgs: [], posts: [], managers: [], users: ['sysadmin'] }),
      quotajson: '{}',
    });
    created = true;
    const createdProjects = await apiFetch<{ data: Array<Record<string, unknown>> }>(
      page, 'POST', '/perftreview/query', {
        page: 1, pageSize: 10, rules: [{ key: 'NAME', value: projectName, compara: '=' }],
      });
    const treviewId = String(createdProjects.data[0].ID);
    await apiFetch(page, 'POST', '/perftreview/member/save', {
      treviewId, memberKeys: ['sysadmin'], joinSource: 'manual',
    });
    await apiFetch(page, 'POST', '/perftreview/generate', { treviewId });

    await page.goto('/system/perftreview');
    const projectRow = page.locator('.farm2-data-table tbody tr').filter({ hasText: projectName });
    await expect(projectRow).toBeVisible();
    await projectRow.getByRole('button', { name: '查看矩阵', exact: true }).click();
    await expect(page.locator('.mx-name')).toHaveText(projectName);
    await expect(page.locator('.mx-card-wrap:visible')).toHaveCount(1);

    const gaps = await apiFetch<{ rows: Array<{ name: string; issues: string[] }> }>(
      page, 'GET', '/perftreview/matrix/gaps?treviewId=' + treviewId);
    expect(gaps.rows).toHaveLength(1);
    await page.getByRole('button', { name: '缺口清单', exact: true }).click();
    const gapDrawer = page.getByRole('dialog', { name: '缺口与缺数清单', exact: true });
    const tableRows = gapDrawer.locator('.el-table__body-wrapper tbody tr:visible');
    await expect(tableRows).toHaveCount(1);
    await expect(tableRows.first()).toContainText('系统管理员');
    await expect(tableRows.first()).toContainText('未归置');
    await gapDrawer.screenshot({ path: testInfo.outputPath('gap-drawer-nonempty.png') });
  } finally {
    if (created) { await removeTreviewsByName(page, projectName); }
  }
  const remaining = await apiFetch<{ data: Array<Record<string, unknown>> }>(
    page, 'POST', '/perftreview/query', {
      page: 1, pageSize: 10, rules: [{ key: 'NAME', value: projectName, compara: '=' }],
    });
  expect(remaining.data, '临时盘点项目必须物理清理，不能留下测试残留').toHaveLength(0);
});

test('P6-1 收尾：自定义指标公式在真实弹窗中不重复显示直录公式', async ({ page }, testInfo) => {
  test.setTimeout(120000);
  await uiLogin(page);
  const projectId = '01a1970b55087d8a858752ef1951d329';
  const groupId = '01a1f157ec21769b8ac4f56ba2a236b0';
  const tdataId = '01a1970c90da7865a364a5a203c302c9';
  const calc = await apiFetch<{ persons: Array<{ objkey: string; traces?: TraceRow[] }> }>(
    page, 'POST', `/perfproject/${projectId}/trycalc`, { tdataId, groupId, force: false });
  const person = calc.persons.find((row) => row.traces?.some((trace) =>
    trace.mechanism === 'score_formula' && !!trace.formula));
  expect(person, '现有“态度评估”测试数据应产出自定义公式留痕').toBeTruthy();
  const customTrace = person!.traces!.find((trace) => trace.mechanism === 'score_formula' && !!trace.formula)!;
  expect(customTrace.formulaTemplate ?? null).toBeNull();
  expect(customTrace.expression ?? null).toBeNull();
  const design = await apiFetch<{ gitems: Array<{ id: string; indname: string }> }>(
    page, 'GET', `/perfproject/${projectId}/design`);
  const itemName = design.gitems.find((item) => item.id === customTrace.gitemId)?.indname;
  expect(itemName, '自定义公式留痕必须能映射到指标树节点').toBeTruthy();

  await page.goto('/system/perfproject');
  const projectRow = page.locator('.el-table__row').filter({ hasText: '联创新港-绩效考核表-半年度' }).first();
  await projectRow.getByRole('button', { name: '设计', exact: true }).click();
  await page.locator('.perf-design-drawer').waitFor({ state: 'visible' });
  await page.locator('.group-tree .group-node-card').filter({ hasText: '态度评估' }).first().click();
  await page.locator('.ptd-handle').click();
  const card = page.locator('.tdc');
  await card.waitFor({ state: 'visible' });
  await card.getByRole('button', { name: /运 算|运算/ }).click();
  const personCard = card.locator('.tdc-card').filter({ hasText: person!.objkey });
  await expect(personCard.locator('.tdc-score')).toBeVisible();
  await personCard.locator('.tdc-drill-toggle').click();
  await personCard.getByRole('button', { name: '全展开', exact: true }).click();
  const itemNode = personCard.locator('.pdt-tree-node').filter({ hasText: itemName! }).first();
  await itemNode.locator('.pdt-line-link').click();
  const traceDialog = page.locator('.pst-dialog:visible');
  await expect(traceDialog).toBeVisible();
  await expect(traceDialog).toContainText('公式原文');
  await expect(traceDialog).toContainText('实例化公式（占位符已替换为本次实际取值）');
  await expect(traceDialog.getByText('原始公式', { exact: true })).toHaveCount(0);
  await expect(traceDialog.getByText('计算式（代入本次实际取值）', { exact: true })).toHaveCount(0);
  expect(await traceDialog.locator('.pst-code--bound').first().innerText()).not.toContain('{grp.unit.item');
  await traceDialog.screenshot({ path: testInfo.outputPath('custom-formula-trace.png') });
  console.log('BROWSER_CUSTOM_FORMULA', JSON.stringify({
    member: person!.objkey, itemName, formula: customTrace.formula, formulaBound: customTrace.formulaBound,
  }));
});

test('P6-1 收尾：只有查看权限的临时账号不能读取他人盘点项目', async ({ page }, testInfo) => {
  const suffix = Date.now();
  const account = { loginname: `e2e_tr_acl_${suffix}`, name: '盘点隔离临时账号', password: TEST_USER_PASSWORD };
  let roleId = '';
  try {
    await uiLogin(page);
    await createTestUser(page, account);
    roleId = await apiId(page, 'POST', '/role', {
      name: '盘点只读临时角色', keyid: `ROLE-TR-ACL-${suffix}`, state: '1', note: 'spec38 临时角色，测后删除',
    });
    await apiFetch(page, 'POST', '/role/setactions', {
      id: roleId,
      ids: ['pf000000000000000000000000000140', 'pf000000000000000000000000000141'],
    });
    await apiFetch(page, 'POST', '/userrole', { id: roleId, ids: [account.loginname] });
    await clearUserMenuCache(page);

    await uiLogin(page, account);
    await page.goto('/system/perftreview');
    const visibleProjects = await apiFetch<{ data: Array<Record<string, unknown>> }>(
      page, 'POST', '/perftreview/query', { page: 1, pageSize: 100, rules: [] });
    expect(visibleProjects.data, '非管理员不能看到别人创建的项目').toHaveLength(0);
    const spoofedProjects = await apiFetch<{ data: Array<Record<string, unknown>> }>(
      page, 'POST', '/perftreview/query', {
        page: 1, pageSize: 100,
        rules: [{ key: 'CUSERKEY', value: 'sysadmin', compara: '=' }],
      });
    expect(spoofedProjects.data, '前端伪造创建人筛选也不能绕过服务端强制条件').toHaveLength(0);
    await expect(page.locator('.farm2-data-table .el-table__empty-text')).toContainText('暂无数据');
    await page.screenshot({ path: testInfo.outputPath('limited-owner-empty-list.png'), fullPage: true });

    const adminProjects = await uiLogin(page, ACCOUNT).then(() => apiFetch<{ data: Array<Record<string, unknown>> }>(
      page, 'POST', '/perftreview/query', { page: 1, pageSize: 100, rules: [] }));
    const otherId = String(adminProjects.data.find((row) => row.NAME === '测试人才盘点')!.ID);
    await uiLogin(page, account);
    const detailError = await apiFetch(page, 'GET', '/perftreview/' + otherId)
      .then(() => '').catch((error: Error) => error.message);
    expect(detailError).toContain('本人创建');
    const matrixError = await apiFetch(page, 'GET', '/perftreview/matrix/' + otherId)
      .then(() => '').catch((error: Error) => error.message);
    expect(matrixError).toContain('本人创建');
    const tagsError = await apiFetch(page, 'GET', '/perftreview/tag/list?treviewId=' + otherId)
      .then(() => '').catch((error: Error) => error.message);
    expect(tagsError).toContain('本人创建');
    console.log('BROWSER_OWNER_ISOLATION', JSON.stringify({
      listCount: visibleProjects.data.length, spoofedCount: spoofedProjects.data.length,
      detailError, matrixError, tagsError,
    }));
  } finally {
    await uiLogin(page, ACCOUNT).catch(() => undefined);
    await deleteTestUser(page, account.loginname).catch(() => undefined);
    if (roleId) { await apiFetch(page, 'DELETE', '/role/' + roleId).catch(() => undefined); }
    await clearUserMenuCache(page).catch(() => undefined);
  }
});

async function apiId(page: Parameters<typeof uiLogin>[0], method: string, path: string, body?: unknown): Promise<string> {
  const result = await page.evaluate(async ({ base, method, path, body }) => {
    const token = sessionStorage.getItem('jwt') || '';
    const resp = await fetch(base + path, {
      method,
      headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const json = await resp.json().catch(() => ({}));
    return { status: resp.status, json };
  }, { base: API_BASE, method, path, body });
  const envelope = result.json as { code?: number; msg?: string; data?: unknown };
  if (envelope.code !== 1) { throw new Error(`API ${method} ${path} 失败：${result.status} ${envelope.msg || ''}`); }
  const data = envelope.data as { id?: string } | string | null | undefined;
  const id = typeof data === 'string' ? data : data?.id || envelope.msg;
  if (!id) { throw new Error(`API ${method} ${path} 未返回 ID`); }
  return id;
}

async function removeTreviewsByName(page: Parameters<typeof uiLogin>[0], projectName: string): Promise<void> {
  const result = await apiFetch<{ data: Array<Record<string, unknown>> }>(
    page, 'POST', '/perftreview/query', {
      page: 1, pageSize: 100, rules: [{ key: 'NAME', value: projectName, compara: '=' }],
    });
  const ids = result.data.map((row) => String(row.ID)).filter(Boolean);
  if (ids.length === 0) { return; }
  for (const treviewId of ids) {
    const detail = await apiFetch<{ tstate?: string }>(page, 'GET', '/perftreview/' + treviewId);
    if (detail.tstate !== '9') {
      await apiFetch(page, 'POST', '/perftreview/void', { treviewId });
    }
  }
  await apiFetch(page, 'POST', '/perftreview/batch-purge', ids);
}
