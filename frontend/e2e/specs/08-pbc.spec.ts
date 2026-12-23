import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight,
  runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑧ 华为 PBC（12 号套）：三段承诺书+五级等次+里程碑选项。
 * 半年度五级 A/B+/B/C/D（90/80/70/60）；WIN 业务承诺 40/EXECUTE 执行 30/TEAM 团队 30；
 * 每组双单元（本人自评+直属主管）；KR 数字完成率+选项里程碑态；校验零错误。
 */
test.describe('L3 华为 PBC 真实录入', () => {
  const name = 'PBC半年_L3';
  const prokey = 'l3_pbc';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('三承诺组+五级等次+里程碑选项，校验零错误', async ({ page }) => {
    const kr = [
      { label: '未启动', value: 'opt_aaaaaaaa', score: 0 },
      { label: '进行中', value: 'opt_bbbbbbbb', score: 60 },
      { label: '已达成', value: 'opt_cccccccc', score: 100 },
    ];
    await seedIndicator(page, {
      indkey: 'l3_pbc_win', name: '业务承诺达成_L3',
      values: [{ valuekey: 'vn', name: '完成率', valuetype: '3', scale: 2 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_pbc_exec', name: '执行承诺达成_L3',
      values: [{ valuekey: 'vn', name: '完成率', valuetype: '3', scale: 2 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_pbc_team', name: '团队协作_L3',
      values: [{ valuekey: 'vc', name: '里程碑', valuetype: '11', scale: 2, options: kr }],
    });

    //建项目（半年五级档线）并进设计页
    await createProject(page, {
      name, prokey, cycleLabel: '半年',
      grades: [
        { name: 'A', min: 90 },
        { name: 'B+', min: 85, max: 90 },
        { name: 'B', min: 75, max: 85 },
        { name: 'C', min: 60, max: 75 },
        { key: 'E', name: 'D', max: 60 },
      ],
    });

    const groups: [string, string, string, number][] = [
      ['WIN 业务承诺', 'g_win', '业务承诺达成_L3', 40],
      ['EXECUTE 执行承诺', 'g_exec', '执行承诺达成_L3', 30],
      ['TEAM 团队承诺', 'g_team', '团队协作_L3', 30],
    ];
    for (const [gname, gkey, ind, weight] of groups) {
      await selectTreeNode(page, '总分');
      await addEvalGroup(page, gname, gkey);
      await selectTreeNode(page, gname);
      await setPanelWeight(page, weight);
      await addUnit(page, { name: '自评', key: 'u_s_' + gkey.replace('g_', ''), weight: 40, typeLabel: '本人' });
      await addUnit(page, { name: '主管评', key: 'u_m_' + gkey.replace('g_', ''), weight: 60, typeLabel: '直属上级' });
      await attachIndicator(page, PREFIX + ind);
      await setGitemWeight(page, PREFIX + ind, 100);
    }

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
